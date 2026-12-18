package com.miyoshi.editor.format

/**
 * C / C++ 缩进整理器。
 *
 * 为什么不用 clang-format：它要额外带一个 3.5 MB 的可执行文件 + 进程调用，
 * 在本工程「格式化必须在纯计算里完成」的契约下不划算；而 C/C++ 的格式化
 * 里最值钱的就是缩进，换行/对齐属于风格偏好，强行重排容易改出语义。
 *
 * 严格约束（与 LanguageFormatter 契约一致）：
 * 1. 只改行首缩进与行尾空白，不动任何非空白字符；
 * 2. 字符串 / 字符常量 / 注释内部的行一律原样保留（避免把内容缩进坏）；
 * 3. 预处理指令（#include 等）连同反斜杠续行都固定在第 0 列。
 */
open class CppFormatter(private val label: String = "C/C++ 缩进整理") : LanguageFormatter {

    override val name: String get() = label

    private val unit = "    "

    override fun format(source: String): String {
        if (source.isBlank()) return source
        val lines = source.split("\n")
        // 每次格式化都从零开始：格式化器实例可能被复用，状态必须重置
        lastState = State(0, 0, false, false, false, false, "", '"')

        val out = StringBuilder(source.length + lines.size * 4)
        var depth = 0            // 花括号层级
        var parenDepth = 0       // 圆括号/方括号未闭合层数，用于续行缩进
        var inBlockComment = false
        var inString = false     // 跨行字符串（含反斜杠续行的普通字符串、原始字符串）
        var stringQuote = '"'
        var inRawString = false
        var rawDelim = ""
        var inChar = false
        var preprocContinuation = false

        lines.forEachIndexed { index, raw ->
            if (index > 0) out.append('\n')

            val trimmedStart = raw.trimStart(' ', '\t')

            // 起始就处在跨行构造里：整行原样保留，只推进状态
            if (inBlockComment || inString || inRawString || inChar) {
                scanForState(raw)
                depth = lastState.depth; parenDepth = lastState.parenDepth
                inBlockComment = lastState.inBlockComment; inString = lastState.inString
                inRawString = lastState.inRawString; inChar = lastState.inChar
                rawDelim = lastState.rawDelim; stringQuote = lastState.stringQuote
                val keep = if (inString || inRawString || inBlockComment) raw else raw.trimEnd(' ', '\t')
                out.append(keep)
                preprocContinuation = false
                return@forEachIndexed
            }

            val isPreproc = trimmedStart.startsWith("#") || preprocContinuation
            preprocContinuation = false

            if (isPreproc) {
                val line = raw.trimStart(' ', '\t').trimEnd(' ', '\t')
                out.append(line)
                // 预处理续行：以反斜杠结尾，下一行也固定在第 0 列
                preprocContinuation = line.trimEnd().endsWith("\\")
                scanForState(line)
                depth = lastState.depth; parenDepth = lastState.parenDepth
                inBlockComment = lastState.inBlockComment; inString = lastState.inString
                inRawString = lastState.inRawString; inChar = lastState.inChar
                rawDelim = lastState.rawDelim; stringQuote = lastState.stringQuote
                return@forEachIndexed
            }

            if (raw.isBlank()) {
                out.append(raw.take(raw.length))  // 空行保持原样（可能只含空格）
                return@forEachIndexed
            }

            val body = trimmedStart.trimEnd(' ', '\t')

            // 以 } 开头的行先降一级
            var level = depth
            if (body.startsWith("}")) level = (level - 1).coerceAtLeast(0)
            // 括号未闭合的续行再进一级
            if (parenDepth > 0 && !body.startsWith("}")) level += 1

            out.append(unit.repeat(level.coerceAtLeast(0))).append(body)

            scanForState(body)
            depth = lastState.depth; parenDepth = lastState.parenDepth
            inBlockComment = lastState.inBlockComment; inString = lastState.inString
            inRawString = lastState.inRawString; inChar = lastState.inChar
            rawDelim = lastState.rawDelim; stringQuote = lastState.stringQuote
        }

        return out.toString()
    }

    private data class State(
        var depth: Int,
        var parenDepth: Int,
        var inBlockComment: Boolean,
        var inString: Boolean,
        var inRawString: Boolean,
        var inChar: Boolean,
        var rawDelim: String,
        var stringQuote: Char
    )

    private var lastState = State(0, 0, false, false, false, false, "", '"')

    /** 逐字符推进状态：只在字符串/注释之外统计 {} 与 ()[] */
    private fun scanForState(line: String) {
        val s = lastState
        var i = 0
        val n = line.length
        var escaped = false
        while (i < n) {
            val c = line[i]

            if (s.inBlockComment) {
                if (c == '*' && i + 1 < n && line[i + 1] == '/') {
                    s.inBlockComment = false
                    i += 2
                    continue
                }
                i++
                continue
            }
            if (s.inRawString) {
                if (c == ')' && line.startsWith(")" + s.rawDelim + "\"", i)) {
                    i += s.rawDelim.length + 2
                    s.inRawString = false
                    continue
                }
                i++
                continue
            }
            if (s.inString) {
                if (escaped) {
                    escaped = false
                } else if (c == '\\') {
                    escaped = true
                } else if (c == s.stringQuote) {
                    s.inString = false
                }
                i++
                continue
            }
            if (s.inChar) {
                if (escaped) escaped = false
                else if (c == '\\') escaped = true
                else if (c == '\'') s.inChar = false
                i++
                continue
            }

            when {
                c == '/' && i + 1 < n && line[i + 1] == '/' -> return
                c == '/' && i + 1 < n && line[i + 1] == '*' -> {
                    s.inBlockComment = true
                    i += 2
                    continue
                }
                (c == 'R' || c == 'r') && i + 1 < n && line[i + 1] == '"' -> {
                    // C++11 原始字符串：R"delim( ... )delim"
                    var k = i + 2
                    val d = StringBuilder()
                    while (k < n && line[k] != '(') {
                        d.append(line[k]); k++
                    }
                    s.inRawString = true
                    s.rawDelim = d.toString()
                    i = k + 1
                    continue
                }
                c == '"' || c == '\'' -> {
                    if (c == '"') {
                        s.inString = true
                        s.stringQuote = '"'
                    } else {
                        s.inChar = true
                    }
                    i++
                    continue
                }
                c == '{' -> s.depth++
                c == '}' -> s.depth = (s.depth - 1).coerceAtLeast(0)
                c == '(' || c == '[' -> s.parenDepth++
                c == ')' || c == ']' -> s.parenDepth = (s.parenDepth - 1).coerceAtLeast(0)
            }
            i++
        }
    }
}
