package com.miyoshi.editor.lua

import com.miyoshi.editor.highlight.LuaLexer
import com.miyoshi.editor.highlight.LuaType

/** 匿名函数的名字前缀 */
private const val ANON_PREFIX = "<anonymous>@"

/**
 * 一个 Lua 函数的完整范围。行号从 1 开始，与界面一致。
 *
 * [endLine] 为 -1 表示没有找到配对的 end（未闭合），
 * 这种情况下 [bodyEnd] 也是 -1 —— 宁可标未闭合，也不猜一个 end 回来。
 */
data class LuaFunctionRange(
    val name: String,
    val startLine: Int,
    val endLine: Int,
    val bodyStart: Int,
    val bodyEnd: Int,
    /** function 关键字所在行的缩进（前导空白字符数，tab 记 1） */
    val indent: Int,
    val isLocal: Boolean
) {
    val closed: Boolean get() = endLine > 0

    /** 折叠后单行显示的文案，形如 `function 子功能1() ... end` */
    fun foldSummary(): String = if (closed) {
        "function $name() ... end"
    } else {
        "function $name() ... <未闭合>"
    }
}

/** 结构异常：行号 + 原因 */
data class LuaParseIssue(val line: Int, val reason: String)

/** 解析结果 */
class LuaParseResult(
    val functions: List<LuaFunctionRange>,
    val issues: List<LuaParseIssue>
) {
    /**
     * 这一行如果是某个函数的 `function` 行或配对 `end` 行，
     * 返回 (startLine, endLine)，界面据此把两行一起高亮。
     *
     * 只认函数块：`if ... end` 的 end 不会被当成函数 end 返回。
     */
    fun pairForLine(line: Int): Pair<Int, Int>? {
        functions.firstOrNull { it.closed && it.startLine == line }
            ?.let { return it.startLine to it.endLine }
        functions.firstOrNull { it.closed && it.endLine == line }
            ?.let { return it.startLine to it.endLine }
        return null
    }

    /** 包含该行的最内层函数（大纲/跳转用）；没有则返回 null */
    fun innermostAt(line: Int): LuaFunctionRange? = functions
        .filter { it.closed && line >= it.startLine && line <= it.endLine }
        .minByOrNull { it.endLine - it.startLine }

    /** 异常汇总（写日志用）；没有异常返回空串 */
    fun issueReport(): String = issues.joinToString("; ") { "第 ${it.line} 行 ${it.reason}" }
}

/**
 * Lua 块结构解析：用关键字栈把 function / if / for / while / do / repeat
 * 与 end / until 严格配对，得出每个函数的完整范围。
 *
 * 不做「从 function 往下找第一个 end」这种线性搜索 —— 那样遇到 if/for/while
 * 嵌套时一定会配错。
 *
 * 词法层直接复用工程里移植的 JFlex [LuaLexer]：注释（含 `--[==[ ]==]`）、
 * 长字符串 `[[...]]`/`[==[...]==]`、字符串转义都已经按 Lua 规则处理，
 * 字符串里的 end 不会变成关键字，`endpoint` 这种也会被切成 NAME 而不是 END。
 */
object LuaBlockParser {

    /** 压栈的开启关键字 */
    private enum class Open { FUNCTION, IF, FOR, WHILE, DO, REPEAT }

    /**
     * 栈帧。for / while 后面跟的 `do` 属于它自己，不单独压栈，
     * 用 [awaitingDo] 标记「下一个 do 归我」。
     */
    private class Frame(
        val kind: Open,
        val line: Int,
        val name: String?,
        val isLocal: Boolean
    ) {
        var awaitingDo: Boolean = kind == Open.FOR || kind == Open.WHILE
    }

    private data class Tok(val type: LuaType, val text: String, val line: Int)

    /** 这些 token 不参与结构配对，也不影响前后的关键字判断 */
    private fun ignorable(type: LuaType): Boolean = when (type) {
        LuaType.WHITE_SPACE, LuaType.NEW_LINE, LuaType.SHORT_COMMENT,
        LuaType.BLOCK_COMMENT, LuaType.DOC_COMMENT, LuaType.SHEBANG_CONTENT,
        LuaType.BAD_CHARACTER -> true
        else -> false
    }

    fun parse(source: String): LuaParseResult {
        val toks = tokenize(source)
        val srcLines = source.split('\n')

        val stack = ArrayList<Frame>()
        val functions = ArrayList<LuaFunctionRange>()
        val issues = ArrayList<LuaParseIssue>()

        for (i in toks.indices) {
            val t = toks[i]
            when (t.type) {
                LuaType.FUNCTION -> {
                    val name = readFuncName(toks, i + 1)
                    val isLocal = i > 0 && toks[i - 1].type == LuaType.LOCAL
                    stack.add(Frame(Open.FUNCTION, t.line, name ?: "$ANON_PREFIX${t.line}", isLocal))
                }

                LuaType.IF -> stack.add(Frame(Open.IF, t.line, null, false))
                LuaType.FOR -> stack.add(Frame(Open.FOR, t.line, null, false))
                LuaType.WHILE -> stack.add(Frame(Open.WHILE, t.line, null, false))
                LuaType.REPEAT -> stack.add(Frame(Open.REPEAT, t.line, null, false))

                LuaType.DO -> {
                    val top = stack.lastOrNull()
                    if (top != null && top.awaitingDo) {
                        top.awaitingDo = false   // 这是 for / while 自己的 do
                    } else {
                        stack.add(Frame(Open.DO, t.line, null, false))
                    }
                }

                LuaType.END -> {
                    val top = stack.lastOrNull()
                    when {
                        top == null -> issues.add(
                            LuaParseIssue(t.line, "无法配对：多余的 end，当前没有打开的块")
                        )
                        top.kind == Open.REPEAT -> issues.add(
                            LuaParseIssue(
                                t.line,
                                "无法配对：end 不能闭合第 ${top.line} 行的 repeat（repeat 只能用 until）"
                            )
                        )
                        else -> {
                            stack.removeAt(stack.size - 1)
                            if (top.kind == Open.FUNCTION) {
                                functions.add(
                                    LuaFunctionRange(
                                        name = top.name ?: "$ANON_PREFIX${top.line}",
                                        startLine = top.line,
                                        endLine = t.line,
                                        bodyStart = top.line + 1,
                                        bodyEnd = t.line - 1,
                                        indent = indentOf(srcLines, top.line),
                                        isLocal = top.isLocal
                                    )
                                )
                            }
                        }
                    }
                }

                LuaType.UNTIL -> {
                    val top = stack.lastOrNull()
                    if (top != null && top.kind == Open.REPEAT) {
                        stack.removeAt(stack.size - 1)
                    } else {
                        issues.add(LuaParseIssue(t.line, "无法配对：until 找不到对应的 repeat"))
                    }
                }

                else -> Unit
            }
        }

        // 扫到文件末尾还留在栈上的块 = 缺闭合关键字
        for (f in stack) {
            val closer = if (f.kind == Open.REPEAT) "until" else "end"
            issues.add(LuaParseIssue(f.line, "未闭合：${keywordOf(f.kind)} 缺少配对的 $closer"))
            if (f.kind == Open.FUNCTION) {
                functions.add(
                    LuaFunctionRange(
                        name = f.name ?: "$ANON_PREFIX${f.line}",
                        startLine = f.line,
                        endLine = -1,
                        bodyStart = f.line + 1,
                        bodyEnd = -1,
                        indent = indentOf(srcLines, f.line),
                        isLocal = f.isLocal
                    )
                )
            }
        }

        return LuaParseResult(
            functions = functions.sortedBy { it.startLine },
            issues = issues.sortedBy { it.line }
        )
    }

    /** 只要函数范围时的便捷入口 */
    fun functions(source: String): List<LuaFunctionRange> = parse(source).functions

    private fun keywordOf(kind: Open): String = when (kind) {
        Open.FUNCTION -> "function"
        Open.IF -> "if"
        Open.FOR -> "for"
        Open.WHILE -> "while"
        Open.DO -> "do"
        Open.REPEAT -> "repeat"
    }

    /** function 所在行的前导空白字符数 */
    private fun indentOf(lines: List<String>, line: Int): Int {
        val s = lines.getOrNull(line - 1) ?: return 0
        return s.indexOfFirst { it != ' ' && it != '\t' }.let { if (it < 0) s.length else it }
    }

    /**
     * 读函数名：`f` / `a.b.c` / `M.sub:run`。
     * 匿名函数（`function(`）返回 null。
     */
    private fun readFuncName(toks: List<Tok>, from: Int): String? {
        if (from >= toks.size || toks[from].type != LuaType.NAME) return null
        val sb = StringBuilder(toks[from].text)
        var i = from + 1
        while (i + 1 < toks.size) {
            val sep = toks[i].type
            if ((sep == LuaType.DOT || sep == LuaType.COLON) && toks[i + 1].type == LuaType.NAME) {
                sb.append(if (sep == LuaType.COLON) ':' else '.').append(toks[i + 1].text)
                i += 2
            } else {
                break
            }
        }
        return sb.toString()
    }

    /** 切词并丢掉空白/注释，保留行列信息 */
    private fun tokenize(source: String): List<Tok> {
        val out = ArrayList<Tok>(maxOf(32, source.length / 10))
        val lexer = LuaLexer(source)
        var offset = 0
        var line = 1
        while (true) {
            val type = try {
                lexer.advance()
            } catch (e: Exception) {
                null
            } ?: break
            val len = lexer.yylength()
            if (len <= 0) break
            val text = source.substring(offset, minOf(offset + len, source.length))
            if (!ignorable(type)) {
                out.add(Tok(type, text, line))
            }
            for (c in text) if (c == '\n') line++
            offset += len
        }
        return out
    }
}
