package com.miyoshi.editor.cpp

/**
 * C / C++ 函数大纲的轻量结构解析。
 *
 * 不追求完整的 C++ 语法树（手机端跑 clang AST 代价太大），只做一件确定的事：
 * 找出「像函数定义的那一行」，给出名字与起始行，供大纲跳转使用。
 *
 * 判定规则（宁可漏掉，也不要误报，否则大纲里全是 if/for 很吵）：
 * 1. 行内有成对的 `(` `)`，紧跟其后的只能是限定符（const / noexcept / override /
 *    override / -> 返回类型）与 `{`；
 * 2. `{` 必须在本行末尾或下一行行首（Allman 风格也认）；
 * 3. 行首关键字属于控制语句 / 类型声明的一律排除；
 * 4. `=` 出现在函数名之前视为赋值或 lambda，不算函数。
 */
object CppOutline {

    data class CppFunction(
        /** 只显示函数名（含 `Class::` 时保留限定名，方便区分重载所在类） */
        val name: String,
        /** 1 基行号（函数定义行） */
        val startLine: Int,
        /** 闭合花括号所在行；未闭合为 -1 */
        val endLine: Int,
        /** 起始行所在的缩进层级（用于大纲里做视觉嵌套） */
        val indent: Int
    ) {
        val closed: Boolean get() = endLine > 0
    }

    private val CONTROL = setOf(
        "if", "for", "while", "switch", "catch", "else", "do", "return", "throw",
        "case", "sizeof", "decltype", "alignof", "static_assert", "new", "delete",
        "struct", "class", "enum", "union", "namespace", "typedef", "using", "template",
        "extern", "export", "import", "module", "public", "private", "protected",
        "operator\"\"", "typename", "concept", "requires", "noexcept", "and", "or"
    )

    fun parse(source: String): List<CppFunction> {
        val lines = source.split("\n")
        val code = stripCommentsAndStrings(lines)
        val functions = ArrayList<CppFunction>()
        var depth = 0

        var i = 0
        while (i < lines.size) {
            val raw = code[i]
            val trimmed = raw.trim()
            val lineIndent = depth

            // 行首花括号/紧接的 } 影响本级判断：以 } 开头先降
            if (trimmed.isNotEmpty()) {
                if (trimmed.startsWith("#")) {
                    depth += countBraces(trimmed)
                    i++
                    continue
                }
                val startDepth = if (trimmed.startsWith("}")) (depth - 1).coerceAtLeast(0) else depth
                val decl = matchFunction(trimmed, startDepth, code, i)
                if (decl != null) {
                    val end = findEnd(code, i)
                    functions.add(
                        CppFunction(
                            name = decl,
                            startLine = i + 1,
                            endLine = if (end >= 0) end + 1 else -1,
                            indent = startDepth
                        )
                    )
                }
                depth = (depth + countBraces(trimmed)).coerceAtLeast(0)
            }
            i++
        }
        return functions
    }

    /** 判断本行是否是函数定义；是则返回名字，否则返回 null */
    private fun matchFunction(
        trimmed: String,
        indent: Int,
        code: List<String>,
        index: Int
    ): String? {
        if (trimmed.isEmpty() || trimmed.startsWith("//")) return null
        if (trimmed.endsWith(";")) return null
        if (trimmed.startsWith("}")) return null
        // 控制语句与类型声明
        val head = trimmed.takeWhile { it.isLetterOrDigit() || it == '_' || it == ':' }
        if (head in CONTROL) return null
        if (trimmed.startsWith("else") || trimmed.startsWith("do")) return null

        val open = trimmed.indexOf('(')
        if (open <= 0) return null

        // 函数名 = ( 之前最后一个标识符（允许 Class::name、~Class、operator+）
        val before = trimmed.substring(0, open)
        if (before.contains('=') && !before.contains("operator")) return null
        if (before.contains(']')) return null

        val nameMatch = Regex(
            "([~]?[A-Za-z_][A-Za-z0-9_]*(?:::[A-Za-z_~][A-Za-z0-9_]*)*|operator\\s*[^\\s(]+)\\s*$"
        ).find(before.trimEnd()) ?: return null
        val name = nameMatch.value.trim()
        if (name.isEmpty()) return null
        val bare = name.substringAfterLast("::")
        if (bare in CONTROL) return null

        // ( ) 必须在本行闭合
        val close = matchParen(trimmed, open) ?: return null
        if (!tailAcceptable(trimmed.substring(close + 1))) return null

        val hasBraceHere = trimmed.endsWith("{")
        val nextNonEmpty = (index + 1 until code.size).firstOrNull { code[it].trim().isNotEmpty() }
        val nextStartsWithBrace = nextNonEmpty != null && code[nextNonEmpty].trim().startsWith("{")
        if (!hasBraceHere && !nextStartsWithBrace) return null

        return name
    }

    /** 闭括号之后允许：空、限定符、`-> 返回类型`、以及行尾的 `{` */
    private fun tailAcceptable(raw: String): Boolean {
        var rest = raw.trim()
        if (rest.endsWith("{")) rest = rest.dropLast(1).trim()
        for (q in listOf("const", "noexcept", "override", "final", "mutable")) {
            while (true) {
                val m = Regex("^" + q + "\\b").find(rest) ?: break
                rest = rest.substring(m.range.last + 1).trim()
            }
        }
        while (rest.startsWith("&")) rest = rest.removePrefix("&").trim()
        if (rest.startsWith("->")) rest = rest.substringAfter("->").trim()
        if (rest.isEmpty()) return true
        // 箭头返回类型（如 -> std::vector<int>）后可能还有尾随空格
        return rest.matches(Regex("[A-Za-z_:][A-Za-z0-9_:<>,*&\\s]*"))
    }

    /** 返回与 open 配对的右括号位置，找不到返回 null */
    private fun matchParen(s: String, open: Int): Int? {
        var level = 0
        var i = open
        while (i < s.length) {
            when (s[i]) {
                '(' -> level++
                ')' -> {
                    level--
                    if (level == 0) return i
                }
            }
            i++
        }
        return null
    }

    private fun countBraces(s: String): Int {
        var n = 0
        for (c in s) {
            if (c == '{') n++
            else if (c == '}') n--
        }
        return n
    }

    /** 从函数定义行开始统计花括号，返回闭合行（0 基）；未闭合返回 -1 */
    private fun findEnd(code: List<String>, start: Int): Int {
        var level = 0
        var seen = false
        var i = start
        while (i < code.size) {
            for (c in code[i]) {
                if (c == '{') {
                    level++
                    seen = true
                } else if (c == '}') {
                    level--
                    if (seen && level == 0) return i
                }
            }
            i++
        }
        return -1
    }

    /**
     * 把注释与字符串替换成空格（保留长度无关紧要，只要不参与括号统计与正则）。
     * 行注释整段丢弃，块注释与字符串跨行也要正确处理。
     */
    private fun stripCommentsAndStrings(lines: List<String>): List<String> {
        val out = ArrayList<String>(lines.size)
        var inBlock = false
        var inString = false
        var quote = '"'
        for (line in lines) {
            val sb = StringBuilder(line.length)
            var i = 0
            while (i < line.length) {
                val c = line[i]
                if (inBlock) {
                    if (c == '*' && i + 1 < line.length && line[i + 1] == '/') {
                        inBlock = false
                        i += 2
                    } else i++
                    continue
                }
                if (inString) {
                    if (c == '\\' && i + 1 < line.length) {
                        i += 2
                        continue
                    }
                    if (c == quote) inString = false
                    i++
                    continue
                }
                when {
                    c == '/' && i + 1 < line.length && line[i + 1] == '/' -> i = line.length
                    c == '/' && i + 1 < line.length && line[i + 1] == '*' -> {
                        inBlock = true
                        i += 2
                    }
                    c == '"' || c == '\'' -> {
                        inString = true
                        quote = c
                        i++
                    }
                    else -> {
                        sb.append(c)
                        i++
                    }
                }
            }
            out.add(sb.toString())
        }
        return out
    }
}
