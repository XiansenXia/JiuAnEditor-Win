package com.miyoshi.editor.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.miyoshi.editor.EditorLanguage

/**
 * 桌面版语法高亮（纯 Kotlin 扫描器，算法移植自 Android 版 BuiltinHighlighter.kt）。
 *
 * Android 版正常情况下用 Sora + TextMate，内置扫描器只做兜底；桌面版没有 Sora，
 * 直接把这套「整篇扫描 → Span」的扫描器作为正式高亮引擎（关键字表与规则保持一致）。
 */
private data class LangRules(
    val keywords: Set<String>,
    val lineComment: String,
    val blockCommentStart: String?,
    val blockCommentEnd: String?,
    /** Python 的三引号字符串 */
    val tripleQuoted: Boolean,
    /** Lua 的 [[ ... ]] 长字符串与 --[[ ... ]] 长注释 */
    val longBracket: Boolean,
    /** C/C++ 的 #include / #define 等预处理行 */
    val hashPreprocessor: Boolean = false
)

private object LangRulesets {

    private val LUA_KEYWORDS = setOf(
        "and", "break", "do", "else", "elseif", "end", "false", "for", "function",
        "goto", "if", "in", "local", "nil", "not", "or", "repeat", "return",
        "then", "true", "until", "while"
    )

    private val PYTHON_KEYWORDS = setOf(
        "and", "as", "assert", "async", "await", "break", "class", "continue", "def",
        "del", "elif", "else", "except", "False", "finally", "for", "from", "global",
        "if", "import", "in", "is", "lambda", "None", "nonlocal", "not", "or", "pass",
        "raise", "return", "True", "try", "while", "with", "yield"
    )

    private val JAVA_KEYWORDS = setOf(
        "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char",
        "class", "const", "continue", "default", "do", "double", "else", "enum",
        "extends", "final", "finally", "float", "for", "goto", "if", "implements",
        "import", "instanceof", "int", "interface", "long", "native", "new", "package",
        "private", "protected", "public", "return", "short", "static", "strictfp",
        "super", "switch", "synchronized", "this", "throw", "throws", "transient",
        "try", "void", "volatile", "while", "true", "false", "null"
    )

    private val CPP_KEYWORDS = setOf(
        "alignas", "alignof", "and", "and_eq", "asm", "auto", "bitand", "bitor",
        "bool", "break", "case", "catch", "char", "char8_t", "char16_t", "char32_t",
        "class", "co_await", "co_return", "co_yield", "compl", "concept", "const",
        "consteval", "constexpr", "constinit", "const_cast", "continue", "decltype",
        "default", "delete", "do", "double", "dynamic_cast", "else", "enum", "explicit",
        "export", "extern", "false", "final", "float", "for", "friend", "goto", "if",
        "inline", "int", "long", "mutable", "namespace", "new", "noexcept", "not",
        "not_eq", "nullptr", "operator", "or", "or_eq", "override", "private",
        "protected", "public", "register", "reinterpret_cast", "requires", "return",
        "short", "signed", "sizeof", "static", "static_assert", "static_cast", "struct",
        "switch", "template", "this", "thread_local", "throw", "true", "try", "typedef",
        "typeid", "typename", "union", "unsigned", "using", "virtual", "void", "volatile",
        "wchar_t", "while", "xor", "xor_eq", "import", "module", "NULL", "std",
        "size_t", "uint8_t", "uint16_t", "uint32_t", "uint64_t", "int8_t", "int16_t",
        "int32_t", "int64_t", "string", "vector"
    )

    private val C_KEYWORDS = setOf(
        "auto", "break", "case", "char", "const", "continue", "default", "do",
        "double", "else", "enum", "extern", "float", "for", "goto", "if", "inline",
        "int", "long", "register", "restrict", "return", "short", "signed", "sizeof",
        "static", "struct", "switch", "typedef", "union", "unsigned", "void",
        "volatile", "while", "_Bool", "_Complex", "_Imaginary", "_Alignas",
        "_Alignof", "_Atomic", "_Generic", "_Noreturn", "_Static_assert",
        "_Thread_local", "true", "false", "NULL", "size_t", "uint8_t", "uint16_t",
        "uint32_t", "uint64_t", "int8_t", "int16_t", "int32_t", "int64_t", "ssize_t"
    )

    private val LUA = LangRules(LUA_KEYWORDS, "--", null, null, false, true)
    private val PYTHON = LangRules(PYTHON_KEYWORDS, "#", null, null, true, false)
    private val JAVA = LangRules(JAVA_KEYWORDS, "//", "/*", "*/", false, false)
    private val CPP = LangRules(CPP_KEYWORDS, "//", "/*", "*/", false, false, true)
    private val C = LangRules(C_KEYWORDS, "//", "/*", "*/", false, false, true)

    fun of(language: EditorLanguage): LangRules = when (language) {
        EditorLanguage.PYTHON -> PYTHON
        EditorLanguage.JAVA -> JAVA
        EditorLanguage.CPP -> CPP
        EditorLanguage.C -> C
        EditorLanguage.GGLUA -> LUA
    }
}

private class Span(val start: Int, val end: Int, val style: SpanStyle)

private class LongBracket(val openLen: Int, val endMark: String)

private fun matchesAt(text: CharSequence, index: Int, s: String): Boolean {
    if (index < 0 || index + s.length > text.length) return false
    for (k in s.indices) {
        if (text[index + k] != s[k]) return false
    }
    return true
}

/** 解析 Lua 长括号：[[ ]] / [=[ ]=] / [==[ ]==] */
private fun longBracketAt(text: CharSequence, start: Int): LongBracket? {
    if (start >= text.length || text[start] != '[') return null
    var k = start + 1
    while (k < text.length && text[k] == '=') k++
    if (k >= text.length || text[k] != '[') return null
    val eq = "=".repeat(k - start - 1)
    return LongBracket(k - start + 1, "]" + eq + "]")
}

/**
 * 整篇扫描生成带语法着色的 AnnotatedString。
 *
 * @param matches 搜索命中的区段（闭区间下标），用浅底色标出
 * @param currentMatch 当前命中的区段，用更亮的底色标出
 */
fun highlightCode(
    text: String,
    language: EditorLanguage,
    palette: EditorPalette,
    matches: List<IntRange> = emptyList(),
    currentMatch: IntRange? = null
): AnnotatedString {
    if (text.isEmpty()) return AnnotatedString("")
    val rules = LangRulesets.of(language)
    val sc: SyntaxColors = syntaxColorsOf(palette)

    val normal = SpanStyle(color = palette.editorText)
    val keywordStyle = SpanStyle(color = sc.keyword, fontWeight = FontWeight.SemiBold)
    val commentStyle = SpanStyle(color = sc.comment, fontStyle = FontStyle.Italic)
    val stringStyle = SpanStyle(color = sc.string)
    val numberStyle = SpanStyle(color = sc.number)
    val funcStyle = SpanStyle(color = sc.function)
    val preStyle = SpanStyle(color = sc.preprocessor)

    val n = text.length
    val spans = ArrayList<Span>(maxOf(16, n / 16))
    var i = 0
    var mode = 0 // 0 普通 1 块注释 2 跨行字符串
    var endMark: String? = null
    var cur: SpanStyle? = null
    var spanStart = 0

    fun switchTo(style: SpanStyle?, at: Int) {
        if (style == cur) return
        val old = cur
        if (old != null && at > spanStart) spans.add(Span(spanStart, minOf(at, n), old))
        cur = style
        spanStart = at
    }

    while (i < n) {
        val c = text[i]

        if (mode == 1) {
            val em = endMark
            if (em != null && matchesAt(text, i, em)) {
                i += em.length
                mode = 0
                endMark = null
                switchTo(normal, i)
            } else {
                i++
            }
            continue
        }

        if (mode == 2) {
            val em = endMark ?: ""
            if (em.isNotEmpty() && matchesAt(text, i, em)) {
                i += em.length
                mode = 0
                endMark = null
                switchTo(normal, i)
            } else {
                i++
            }
            continue
        }

        // ---- 注释 ----
        if (matchesAt(text, i, rules.lineComment)) {
            if (rules.longBracket && matchesAt(text, i + rules.lineComment.length, "[")) {
                val long = longBracketAt(text, i + rules.lineComment.length)
                if (long != null) {
                    switchTo(commentStyle, i)
                    mode = 1
                    endMark = long.endMark
                    i += rules.lineComment.length + long.openLen
                    continue
                }
            }
            switchTo(commentStyle, i)
            while (i < n && text[i] != '\n') i++
            switchTo(normal, i)
            continue
        }

        val bcs = rules.blockCommentStart
        if (bcs != null && matchesAt(text, i, bcs)) {
            switchTo(commentStyle, i)
            mode = 1
            endMark = rules.blockCommentEnd
            i += bcs.length
            continue
        }

        // ---- 预处理指令（C/C++）：整行着色，醒目且不会把 #define 宏名误判成函数名 ----
        if (rules.hashPreprocessor && c == '#') {
            val lineStart = i
            while (i < n && text[i] != '\n') i++
            spans.add(Span(lineStart, i, preStyle))
            switchTo(normal, i)
            continue
        }

        // ---- 跨行字符串 ----
        if (rules.longBracket && c == '[') {
            val long = longBracketAt(text, i)
            if (long != null) {
                switchTo(stringStyle, i)
                mode = 2
                endMark = long.endMark
                i += long.openLen
                continue
            }
        }
        if (rules.tripleQuoted && (c == '"' || c == '\'') && matchesAt(text, i, "$c$c$c")) {
            switchTo(stringStyle, i)
            mode = 2
            endMark = "$c$c$c"
            i += 3
            continue
        }

        // ---- 单行字符串 ----
        if (c == '"' || c == '\'') {
            switchTo(stringStyle, i)
            i++
            while (i < n && text[i] != '\n') {
                val d = text[i]
                if (d == '\\' && i + 1 < n && text[i + 1] != '\n') {
                    i += 2
                    continue
                }
                i++
                if (d == c) break
            }
            switchTo(normal, i)
            continue
        }

        // ---- 数字 ----
        if (c.isDigit()) {
            switchTo(numberStyle, i)
            i++
            while (i < n && (text[i].isLetterOrDigit() || text[i] == '.' || text[i] == '_')) i++
            switchTo(normal, i)
            continue
        }

        // ---- 标识符 / 关键字 / 函数名 ----
        if (c.isLetter() || c == '_') {
            var j = i
            while (j < n && (text[j].isLetterOrDigit() || text[j] == '_')) j++
            val word = text.substring(i, j)
            if (word in rules.keywords) {
                switchTo(keywordStyle, i)
                i = j
                switchTo(normal, i)
            } else {
                var k = j
                while (k < n && (text[k] == ' ' || text[k] == '\t')) k++
                if (k < n && text[k] == '(') {
                    switchTo(funcStyle, i)
                    i = j
                    switchTo(normal, i)
                } else {
                    i = j
                }
            }
            continue
        }

        i++
    }
    cur?.let { if (n > spanStart) spans.add(Span(spanStart, n, it)) }

    val builder = AnnotatedString.Builder(text)
    for (s in spans) {
        val end = s.end.coerceAtMost(n)
        if (s.start < end && s.style != normal) builder.addStyle(s.style, s.start, end)
    }

    // 搜索命中高亮（后加的 SpanStyle 覆盖在先加的背景之上）
    if (matches.isNotEmpty()) {
        val matchBg = SpanStyle(background = palette.accent.copy(alpha = 0.26f))
        for (m in matches) {
            val a = m.first.coerceIn(0, n)
            val b = (m.last + 1).coerceIn(0, n)
            if (a < b) builder.addStyle(matchBg, a, b)
        }
    }
    if (currentMatch != null) {
        val a = currentMatch.first.coerceIn(0, n)
        val b = (currentMatch.last + 1).coerceIn(0, n)
        if (a < b) {
            builder.addStyle(
                SpanStyle(background = palette.accent.copy(alpha = 0.55f), color = Color.White),
                a, b
            )
        }
    }

    return builder.toAnnotatedString()
}

/**
 * 在 text 中查找匹配区段（用于查找/替换）。
 *
 * @param regex 正则模式（非法正则返回 null，由界面提示）
 * @param ignoreCase 忽略大小写
 * @param wholeWord 仅整词匹配
 */
fun findMatches(
    text: String,
    query: String,
    regex: Boolean,
    ignoreCase: Boolean,
    wholeWord: Boolean
): List<IntRange>? {
    if (query.isEmpty() || text.isEmpty()) return emptyList()
    val out = ArrayList<IntRange>()
    if (regex) {
        return try {
            val opts = if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
            val pattern = if (wholeWord) "(?<![A-Za-z0-9_])($query)(?![A-Za-z0-9_])" else query
            for (m in Regex(pattern, opts).findAll(text)) {
                if (m.range.isEmpty()) continue
                out.add(m.range)
                if (out.size >= 20000) break
            }
            out
        } catch (e: Throwable) {
            null
        }
    }
    val haystack = if (ignoreCase) text.lowercase() else text
    val needle = if (ignoreCase) query.lowercase() else query
    if (needle.isEmpty()) return emptyList()
    var from = 0
    while (from <= haystack.length - needle.length) {
        val idx = haystack.indexOf(needle, from)
        if (idx < 0) break
        val end = idx + needle.length // exclusive
        val ok = if (!wholeWord) true else {
            val leftOk = idx == 0 || !isWordChar(text[idx - 1])
            val rightOk = end >= text.length || !isWordChar(text[end])
            leftOk && rightOk
        }
        if (ok) out.add(idx until end)
        from = if (ok) end else idx + 1
        if (out.size >= 20000) break
    }
    return out
}

private fun isWordChar(c: Char): Boolean = c.isLetterOrDigit() || c == '_'

/** 把 `\n` 行号换算成字符偏移（1 基行号；越界时夹到合法范围） */
fun offsetOfLine(text: String, line1: Int): Int {
    if (line1 <= 1) return 0
    var line = 1
    var i = 0
    while (i < text.length) {
        if (text[i] == '\n') {
            line++
            if (line == line1) return i + 1
        }
        i++
    }
    return text.length
}

/** 字符偏移对应的 1 基行列（列按 UTF-16 单元计） */
fun lineColOf(text: String, offset: Int): Pair<Int, Int> {
    val limit = offset.coerceIn(0, text.length)
    var line = 1
    var col = 1
    var i = 0
    while (i < limit) {
        if (text[i] == '\n') {
            line++
            col = 1
        } else {
            col++
        }
        i++
    }
    return line to col
}