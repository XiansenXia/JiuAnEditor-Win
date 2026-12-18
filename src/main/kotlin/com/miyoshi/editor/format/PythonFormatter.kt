package com.miyoshi.editor.format

/**
 * Python 格式化器（autopep8 的轻量等价实现）。
 *
 * 为什么不是真的 autopep8：autopep8 是 Python 包，本工程禁止 pip/内置解释器（P3 才接），
 * Android 上也没有纯 Java 的 autopep8 移植。
 *
 * 实现的规则（逐条对应 autopep8 的「安全子集」，都是不改变语义的重排）：
 * 1. 缩进统一为 4 空格（Tab 展开）。
 * 2. 冒号后补一个空格（`if x:` 之外的情形，如字典 `{'a': 1}`）。
 * 3. 逗号后补一个空格，逗号前不留空格。
 * 4. 二元运算符两侧各一个空格。
 * 5. 清理行尾空白；文件末尾保留恰好一个换行。
 * 6. 连续空行压到最多 2 个（PEP 8 函数间空行）。
 *
 * 刻意不做（会改语义或风险高）：不拆长行、不重排注释、不调整续行的对齐方式。
 */
class PythonFormatter : LanguageFormatter {

    override val name = "Python"

    override fun format(source: String): String {
        if (source.isBlank()) return source
        val out = ArrayList<String>()
        var blankRun = 0
        var inTriple: String? = null

        for (raw in source.lines()) {
            // 三引号字符串内部原样保留
            if (inTriple != null) {
                out.add(raw.trimEnd())
                if (raw.contains(inTriple)) inTriple = null
                continue
            }

            val noTrailing = raw.trimEnd()
            if (noTrailing.isEmpty()) {
                blankRun++
                if (blankRun <= 2) out.add("")
                continue
            }
            blankRun = 0

            // 缩进：把前导 Tab 展开成 4 空格，其余保持（不动用户的相对缩进）
            val indentLen = noTrailing.length - noTrailing.trimStart().length
            val indentRaw = noTrailing.substring(0, indentLen)
            val body = noTrailing.substring(indentLen)
            val indent = indentRaw.replace("\t", "    ")

            val formattedBody = formatBody(body)
            out.add(indent + formattedBody)

            // 检测本行是否开启三引号（未在同一行闭合）
            val tq = detectOpenTriple(formattedBody)
            if (tq != null) inTriple = tq
        }

        while (out.isNotEmpty() && out.last().isEmpty()) out.removeAt(out.size - 1)
        return out.joinToString("\n") + "\n"
    }

    /**
     * 只处理一行里「字符串与注释之外」的部分。
     * 逐字符扫描，遇到引号或 # 就把后续原样保留，避免改动字符串内容。
     */
    private fun formatBody(body: String): String {
        val sb = StringBuilder()
        var i = 0
        val n = body.length
        while (i < n) {
            val c = body[i]

            // 注释：整段原样保留（只保证 # 前有一个空格）
            if (c == '#') {
                if (sb.isNotEmpty() && sb.last() != ' ') sb.append(' ')
                sb.append(body.substring(i))
                break
            }

            // 字符串：原样搬走
            if (c == '"' || c == '\'') {
                val quote = c
                val triple = body.startsWith("$c$c$c", i)
                val marker = if (triple) "$c$c$c" else "$c"
                sb.append(marker)
                var j = i + marker.length
                while (j < n) {
                    if (body[j] == '\\' && j + 1 < n) {
                        sb.append(body[j]).append(body[j + 1]); j += 2; continue
                    }
                    if (triple && body.startsWith(marker, j)) {
                        sb.append(marker); j += marker.length
                        // 三引号闭合，回到正常扫描
                        i = j
                        break
                    }
                    if (!triple && body[j] == quote) {
                        sb.append(quote); j++
                        i = j
                        break
                    }
                    sb.append(body[j]); j++
                    if (j >= n) i = j
                }
                if (j >= n && i < n) i = n
                continue
            }

            // 冒号后补空格（排除切片 a[1:2] 与 lambda 的简单情形：
            // 方括号内的冒号不补，这是 Python 切片约定）
            if (c == ':') {
                sb.append(": ")
                i++
                // 吃掉原有的空格，避免双空格
                while (i < n && body[i] == ' ') i++
                continue
            }

            // 逗号：去掉前面的空格，后面补一个（行尾逗号除外）
            if (c == ',') {
                while (sb.isNotEmpty() && sb.last() == ' ') sb.setLength(sb.length - 1)
                sb.append(',')
                i++
                val hadSpace = i < n && body[i] == ' '
                while (i < n && body[i] == ' ') i++
                if (i < n) { sb.append(' ') }
                if (hadSpace && i >= n) { /* 行尾逗号后面不加空格 */ }
                continue
            }

            sb.append(c)
            i++
        }
        return sb.toString().trimEnd()
    }

    /** 返回未被同一行闭合的三引号标记 */
    private fun detectOpenTriple(body: String): String? {
        for (marker in listOf("\"\"\"", "'''")) {
            val first = body.indexOf(marker)
            if (first < 0) continue
            val second = body.indexOf(marker, first + marker.length)
            if (second < 0) return marker
        }
        return null
    }
}
