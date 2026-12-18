package com.miyoshi.editor.format

/**
 * Lua / gglua 格式化器。
 *
 * 为什么是 Kotlin 自写 tokenizer，而不是调用 Lua 解释器：
 * 1. 本工程当前没有内置 Lua 运行时（P2 才接），纯 Lua 的格式化器也没有成熟实现
 *    —— lua-format 是 C++、stylua 是 Rust，都带不进 Android 纯 Java 层。
 * 2. 格式化只需要「词法」层级的信息（字符串/注释/括号/关键字），不需要语法树。
 *    自写 tokenizer 约 300 行，零依赖，语法有小错时也能正常格式化。
 *
 * 不做的事（避免改变语义）：不重排语句、不合并行、不删注释、不改字符串内容。
 */
class LuaFormatter : LanguageFormatter {

    override val name = "Lua"

    override fun format(source: String): String {
        if (source.isBlank()) return source
        val lines = source.lines()
        val out = ArrayList<String>(lines.size + 16)

        var blockDepth = 0
        var inLongString = false
        var longTerminator = ""

        for (rawLine in lines) {
            // 长字符串/长注释内部原样保留，只找结束标记
            if (inLongString) {
                out.add(rawLine)
                if (containsTerminator(rawLine, longTerminator)) inLongString = false
                continue
            }

            val trimmed = rawLine.trim()

            if (trimmed.isEmpty()) {
                // 连续空行压成一个，且不留文件开头的空行
                if (out.isNotEmpty() && out.last().isNotEmpty()) out.add("")
                continue
            }

            val tokens = tokenize(trimmed)

            // 本行以闭合关键字/括号开头时先减层
            val dedent = leadingDedent(tokens)
            var indent = blockDepth - dedent
            if (indent < 0) indent = 0

            // 续行：上一行以运算符或逗号结尾，本行多缩进一级
            val prev = out.lastOrNull()
            if (prev != null && prev.isNotEmpty() && endsWithContinuation(prev)) indent += 1

            out.add("    ".repeat(indent) + trimmed)

            // 统计本行的块开合
            var sawForOrWhile = false
            for (t in tokens) {
                if (t.kind != Kind.WORD) continue
                when (t.text) {
                    "for", "while" -> { blockDepth++; sawForOrWhile = true }
                    // `do` 只在独立 do 块时开新层；`for ... do` / `while ... do` 里的 do 不重复计数
                    "do" -> if (!sawForOrWhile) blockDepth++
                    "function", "if", "repeat" -> blockDepth++
                    "end", "until" -> blockDepth--
                    // then / else / elseif / in 不改变深度
                }
            }
            if (blockDepth < 0) blockDepth = 0

            // 本行开启了长字符串/长注释且未在本行结束
            val lb = findLongBracketStart(trimmed)
            if (lb != null && !containsTerminator(trimmed.substring(lb.second + lb.first.length), lb.first)) {
                inLongString = true
                longTerminator = lb.first.replace('[', ']')
            }
        }

        while (out.isNotEmpty() && out.last().isEmpty()) out.removeAt(out.size - 1)
        return out.joinToString("\n")
    }

    // ---------------- 词法 ----------------

    private enum class Kind { WORD, STRING, LONG, SYMBOL }

    private data class Tok(val kind: Kind, val text: String)

    private fun tokenize(line: String): List<Tok> {
        val out = ArrayList<Tok>()
        var i = 0
        val n = line.length
        while (i < n) {
            val c = line[i]

            // 注释：-- 行注释 或 --[[ 长注释
            if (c == '-' && i + 1 < n && line[i + 1] == '-') {
                val lb = matchLongBracketOpen(line, i + 2)
                out.add(Tok(if (lb != null) Kind.LONG else Kind.SYMBOL, line.substring(i)))
                return out
            }

            // 单双引号字符串
            if (c == '"' || c == '\'') {
                var j = i + 1
                val sb = StringBuilder().append(c)
                while (j < n) {
                    val d = line[j]
                    sb.append(d)
                    if (d == '\\' && j + 1 < n) { sb.append(line[j + 1]); j += 2; continue }
                    if (d == c) { j++; break }
                    j++
                }
                out.add(Tok(Kind.STRING, sb.toString()))
                i = j
                continue
            }

            // 长字符串 [[ ]]
            if (c == '[') {
                val lb = matchLongBracketOpen(line, i)
                if (lb != null) {
                    out.add(Tok(Kind.LONG, line.substring(i)))
                    return out
                }
            }

            if (c.isLetter() || c == '_' || c.code > 127) {
                var j = i
                while (j < n && (line[j].isLetterOrDigit() || line[j] == '_' || line[j].code > 127)) j++
                out.add(Tok(Kind.WORD, line.substring(i, j)))
                i = j
                continue
            }

            if (c.isWhitespace()) { i++; continue }

            out.add(Tok(Kind.SYMBOL, c.toString()))
            i++
        }
        return out
    }

    /** 行首闭合结构数量：leading `end`/`until`/`else`/`elseif` 各 1，leading `}`/`)`/`]` 各 1 */
    private fun leadingDedent(tokens: List<Tok>): Int {
        var count = 0
        for (t in tokens) {
            when {
                t.kind == Kind.SYMBOL && (t.text == ")" || t.text == "]" || t.text == "}") -> count++
                t.kind == Kind.WORD && (t.text == "end" || t.text == "until" ||
                    t.text == "else" || t.text == "elseif") -> count++
                else -> return count
            }
        }
        return count
    }

    private fun endsWithContinuation(line: String): Boolean {
        val t = line.trimEnd()
        if (t.isEmpty()) return false
        val last = t.last()
        if (last in ",=+-*/(") return true
        if (last == '[' || last == '{') return true
        if (t.endsWith("..") || t.endsWith("==") || t.endsWith("~=") ||
            t.endsWith("<=") || t.endsWith(">=")
        ) return true
        // and / or 作为独立词结尾
        val tail = t.substringAfterLast(' ').substringAfterLast('(')
        return tail == "and" || tail == "or" || tail == "not"
    }

    private fun matchLongBracketOpen(s: String, start: Int): String? {
        if (start >= s.length || s[start] != '[') return null
        var j = start + 1
        while (j < s.length && s[j] == '=') j++
        if (j >= s.length || s[j] != '[') return null
        return s.substring(start, j + 1)
    }

    /** 找到行内第一个长括号起点，返回 (开括号, 索引) */
    private fun findLongBracketStart(line: String): Pair<String, Int>? {
        var i = 0
        while (i < line.length) {
            if (line[i] == '-' && i + 1 < line.length && line[i + 1] == '-') {
                val lb = matchLongBracketOpen(line, i + 2)
                if (lb != null) return lb to i
                return null
            }
            if (line[i] == '[') {
                val lb = matchLongBracketOpen(line, i)
                if (lb != null) return lb to i
            }
            i++
        }
        return null
    }

    private fun containsTerminator(s: String, terminator: String): Boolean {
        if (terminator.isEmpty()) return true
        return s.contains(terminator)
    }
}
