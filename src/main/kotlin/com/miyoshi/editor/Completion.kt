package com.miyoshi.editor

import com.miyoshi.editor.cpp.CppOutline
import com.miyoshi.editor.doc.ApiDocStore
import com.miyoshi.editor.doc.GROUP_AGG
import com.miyoshi.editor.doc.GROUP_CUSTOM

/**
 * 代码自动补全引擎（桌面版，移植并扩展自 Android 版 GgLuaCompletion / CppCompletion）。
 *
 * 按语言提供候选：
 *  - GG Lua：gg.*（来自 ApiDocStore，含官方 GG / AGG 扩展 / 用户自定义）、
 *            gg.composeUi 的 composeType 组件名、Lua 关键字、全局函数、
 *            string/table/math/os/io 成员、本文件函数与变量；
 *  - C / C++：C 与 C++ 各一份关键字、标准库函数、std:: 成员、本文件函数/类型/变量；
 *  - Python：关键字、内置函数、常用模块与对象方法、本文件 def/class/变量；
 *  - Java：关键字、常用类、System/Math/String/集合等成员、本文件类型与方法。
 *
 * 只替换光标前最后一个标识符段：输入 `gg.se` 补全后仍是 `gg.searchNumber()`。
 */
enum class CompletionKind(val badge: String, val label: String) {
    FUNCTION("函", "函数"),
    KEYWORD("关", "关键字"),
    FIELD("常", "常量"),
    VARIABLE("变", "变量"),
    MODULE("模", "模块"),
    CLASS("类", "类型"),
    MEMBER("员", "成员")
}

data class CompletionCandidate(
    val name: String,
    val signature: String = name,
    val detail: String = "",
    val kind: CompletionKind = CompletionKind.VARIABLE,
    /** 函数/方法补全时追加 `()` 并把光标停在括号内 */
    val call: Boolean = false,
    /** 排序权重：越小越靠前（本文件符号 < 语言内置 < 文档标识符） */
    val rank: Int = 0
)

data class CompletionResult(
    val items: List<CompletionCandidate>,
    /** 替换区间 [replaceStart, replaceEnd)，replaceEnd 即当前光标 */
    val replaceStart: Int,
    val replaceEnd: Int,
    /** 当前已输入的前缀段（用于“完全匹配则不再弹窗”的判断与调试） */
    val segment: String
)

object CompletionEngine {

    private const val MAX_ITEMS = 80
    private const val SCAN_LIMIT = 120_000

    fun complete(
        text: String,
        cursorRaw: Int,
        language: EditorLanguage,
        manual: Boolean = false
    ): CompletionResult? {
        val cursor = cursorRaw.coerceIn(0, text.length)
        val lineStart = if (cursor == 0) 0 else text.lastIndexOf('\n', cursor - 1) + 1
        val before = text.substring(lineStart, cursor)
        return when (language) {
            EditorLanguage.GGLUA -> completeGgLua(text, cursor, before, manual)
            EditorLanguage.C -> completeCpp(text, cursor, before, manual, cMode = true)
            EditorLanguage.CPP -> completeCpp(text, cursor, before, manual, cMode = false)
            EditorLanguage.PYTHON -> completePython(text, cursor, before, manual)
            EditorLanguage.JAVA -> completeJava(text, cursor, before, manual)
        }
    }

    // ======================== 公共工具 ========================

    private fun fn(name: String, signature: String, detail: String = "", rank: Int = 0) =
        CompletionCandidate(name, signature, detail, CompletionKind.FUNCTION, call = true, rank = rank)

    private fun field(name: String, signature: String, detail: String = "", rank: Int = 0) =
        CompletionCandidate(name, signature, detail, CompletionKind.FIELD, call = false, rank = rank)

    private fun keyword(name: String, detail: String, rank: Int = 1) =
        CompletionCandidate(name, name, detail, CompletionKind.KEYWORD, call = false, rank = rank)

    /**
     * 过滤 + 排序 + 截断。
     * 自动触发时：前缀段非空且候选名与已输入内容完全相同时会被剔除——输入 `end` / `gg.searchNumber`
     * 这类完整词时不会只剩一条“自己补自己”的列表；手动触发（Ctrl+Space）时保留全部。
     */
    private fun finish(
        candidates: List<CompletionCandidate>,
        segment: String,
        cursor: Int,
        manual: Boolean
    ): CompletionResult? {
        var list = candidates.filter { it.name.startsWith(segment, ignoreCase = true) }
        if (!manual && segment.isNotEmpty()) {
            list = list.filter { !it.name.equals(segment, ignoreCase = true) }
        }
        if (list.isEmpty()) return null
        val sorted = list
            .sortedWith(compareBy({ it.rank }, { it.name.length }, { it.name.lowercase() }))
            .distinctBy { it.name.lowercase() }
            .take(MAX_ITEMS)
        return CompletionResult(sorted, cursor - segment.length, cursor, segment)
    }

    /** 大文件只扫描光标附近窗口，避免每次按键全文正则 */
    private fun scanWindow(text: String, cursor: Int): String {
        if (text.length <= SCAN_LIMIT) return text
        val from = (cursor - SCAN_LIMIT / 2).coerceAtLeast(0)
        val to = (cursor + SCAN_LIMIT / 2).coerceAtMost(text.length)
        return text.substring(from, to)
    }

    private val WORD_REGEX = Regex("[A-Za-z_][A-Za-z0-9_]{2,}")

    /** 从当前文档里收集标识符作为低优先级候选（变量、参数、表字段等） */
    private fun docWords(
        text: String,
        cursor: Int,
        excludeLower: Set<String>,
        detail: String = "本文件标识符"
    ): List<CompletionCandidate> {
        val src = scanWindow(text, cursor)
        val counts = LinkedHashMap<String, Int>()
        for (m in WORD_REGEX.findAll(src)) {
            val w = m.value
            if (w.lowercase() in excludeLower) continue
            if (w !in counts && counts.size >= 160) continue
            counts[w] = (counts[w] ?: 0) + 1
        }
        return counts.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
            .take(60)
            .map { CompletionCandidate(it.key, it.key, detail, CompletionKind.VARIABLE, call = false, rank = 3) }
    }

    // ======================== GG Lua ========================

    private val LUA_IDENT_REGEX = Regex("[A-Za-z0-9_.:]*$")
    private val COMPOSE_TYPE_REGEX = Regex("composeType\\s*=\\s*\"([^\"]*)$")

    private val LUA_KEYWORDS: List<CompletionCandidate> = listOf(
        "and", "break", "do", "else", "elseif", "end", "false", "for", "function",
        "goto", "if", "in", "local", "nil", "not", "or", "repeat", "return",
        "then", "true", "until", "while"
    ).map { keyword(it, "Lua 关键字") }

    private val LUA_KEYWORD_SET: Set<String> = LUA_KEYWORDS.map { it.name.lowercase() }.toSet()

    private val LUA_GLOBALS: List<CompletionCandidate> = listOf(
        fn("print", "print(...)", "输出到控制台"),
        fn("type", "type(value)", "返回值的类型名"),
        fn("tostring", "tostring(value)", "转为字符串"),
        fn("tonumber", "tonumber(value[, base])", "转为数字，失败返回 nil"),
        fn("pairs", "pairs(table)", "遍历 table 的键值对"),
        fn("ipairs", "ipairs(table)", "按数组顺序遍历"),
        fn("next", "next(table[, key])", "取下一个键值对"),
        fn("select", "select(index, ...)", "选择参数或返回参数个数"),
        fn("assert", "assert(value[, message])", "断言，失败抛错"),
        fn("error", "error(message[, level])", "抛出错误"),
        fn("pcall", "pcall(func, ...)", "保护调用，返回 pcall 状态与结果"),
        fn("xpcall", "xpcall(func, handler, ...)", "带错误处理的保护调用"),
        fn("setmetatable", "setmetatable(table, metatable)", "设置元表"),
        fn("getmetatable", "getmetatable(table)", "读取元表"),
        fn("rawget", "rawget(table, key)", "绕过元表读取"),
        fn("rawset", "rawset(table, key, value)", "绕过元表写入"),
        fn("unpack", "unpack(table[, i[, j]])", "把数组展开为参数"),
        fn("require", "require(module)", "加载模块"),
        fn("load", "load(chunk)", "把字符串编译为函数"),
        fn("collectgarbage", "collectgarbage([option])", "垃圾回收控制")
    )

    private val LUA_MEMBERS: Map<String, List<CompletionCandidate>> = mapOf(
        "string" to listOf(
            fn("format", "string.format(fmt, ...)", "格式化字符串"),
            fn("gsub", "string.gsub(s, pattern, repl[, n])", "全局替换"),
            fn("find", "string.find(s, pattern[, init[, plain]])", "查找子串位置"),
            fn("match", "string.match(s, pattern[, init])", "匹配并返回捕获"),
            fn("gmatch", "string.gmatch(s, pattern)", "迭代所有匹配"),
            fn("sub", "string.sub(s, i[, j])", "截取子串"),
            fn("rep", "string.rep(s, n)", "重复字符串"),
            fn("len", "string.len(s)", "字符串长度"),
            fn("upper", "string.upper(s)", "转大写"),
            fn("lower", "string.lower(s)", "转小写"),
            fn("byte", "string.byte(s[, i[, j]])", "取字符编码"),
            fn("char", "string.char(...)", "编码转字符"),
            fn("reverse", "string.reverse(s)", "反转字符串")
        ),
        "table" to listOf(
            fn("insert", "table.insert(t, [pos,] value)", "插入元素"),
            fn("remove", "table.remove(t[, pos])", "移除元素"),
            fn("concat", "table.concat(t[, sep[, i[, j]]])", "拼接为字符串"),
            fn("sort", "table.sort(t[, comp])", "排序"),
            fn("unpack", "table.unpack(t[, i[, j]])", "展开为参数"),
            fn("pack", "table.pack(...)", "参数打包为表")
        ),
        "math" to listOf(
            fn("abs", "math.abs(x)", "绝对值"),
            fn("ceil", "math.ceil(x)", "向上取整"),
            fn("floor", "math.floor(x)", "向下取整"),
            fn("max", "math.max(a, b, ...)", "最大值"),
            fn("min", "math.min(a, b, ...)", "最小值"),
            fn("random", "math.random([m[, n]])", "随机数"),
            fn("randomseed", "math.randomseed(x)", "随机种子"),
            fn("sqrt", "math.sqrt(x)", "平方根"),
            fn("fmod", "math.fmod(x, y)", "取余"),
            fn("pow", "math.pow(x, y)", "幂运算"),
            fn("log", "math.log(x[, base])", "对数"),
            fn("exp", "math.exp(x)", "e 的幂")
        ),
        "os" to listOf(
            fn("time", "os.time([table])", "当前时间戳"),
            fn("date", "os.date([fmt[, time]])", "格式化时间"),
            fn("clock", "os.clock()", "CPU 时间"),
            fn("difftime", "os.difftime(t2, t1)", "时间差"),
            fn("remove", "os.remove(path)", "删除文件"),
            fn("rename", "os.rename(old, new)", "重命名文件"),
            fn("getenv", "os.getenv(name)", "读取环境变量"),
            fn("exit", "os.exit([code])", "退出脚本")
        ),
        "io" to listOf(
            fn("open", "io.open(path[, mode])", "打开文件"),
            fn("read", "io.read(...)", "读文件"),
            fn("write", "io.write(...)", "写文件"),
            fn("lines", "io.lines(path)", "按行迭代文件"),
            fn("close", "io.close([file])", "关闭文件"),
            fn("flush", "io.flush()", "刷新缓冲")
        )
    )

    /** gg.* 候选：内置 GG / AGG + 用户自定义，实时取自 ApiDocStore */
    private fun ggEntries(): List<CompletionCandidate> = ApiDocStore.all().map {
        val detail = when (it.group) {
            GROUP_AGG -> "AGG 扩展"
            GROUP_CUSTOM -> if (it.desc.isEmpty()) "自定义" else "自定义 · ${it.desc}"
            else -> if (it.desc.isEmpty()) "GameGuardian 官方 API" else it.desc
        }
        CompletionCandidate(
            name = it.name,
            signature = it.signature.ifBlank { "gg.${it.name}" },
            detail = detail,
            kind = if (it.isFunction) CompletionKind.FUNCTION else CompletionKind.FIELD,
            call = it.isFunction,
            rank = it.rank
        )
    }

    private val LUA_FUNC_DEF = Regex("\\bfunction\\s+([A-Za-z_][A-Za-z0-9_.:]*)")
    private val LUA_LOCAL_DECL = Regex("\\blocal\\s+(?:function\\s+)?([A-Za-z_][A-Za-z0-9_]*)")
    private val LUA_ASSIGN = Regex("(?m)^[ \\t]*([A-Za-z_][A-Za-z0-9_]*)\\s*=(?!=)")

    private fun luaLocalSymbols(text: String, cursor: Int): List<CompletionCandidate> {
        val src = scanWindow(text, cursor)
        val out = LinkedHashMap<String, CompletionCandidate>()
        for (m in LUA_FUNC_DEF.findAll(src)) {
            val full = m.groupValues[1]
            val n = full.substringAfterLast('.').substringAfterLast(':')
            if (n.isNotEmpty() && n.lowercase() !in LUA_KEYWORD_SET && n !in out) {
                out[n] = CompletionCandidate(
                    n, "$full()", "本文件函数", CompletionKind.FUNCTION, call = true, rank = -2
                )
            }
        }
        for (m in LUA_LOCAL_DECL.findAll(src)) {
            val n = m.groupValues[1]
            if (n.isNotEmpty() && n.lowercase() !in LUA_KEYWORD_SET && n !in out) {
                out[n] = CompletionCandidate(
                    n, n, "本文件变量", CompletionKind.VARIABLE, call = false, rank = -2
                )
            }
        }
        for (m in LUA_ASSIGN.findAll(src)) {
            val n = m.groupValues[1]
            if (n.isNotEmpty() && n.lowercase() !in LUA_KEYWORD_SET && n !in out) {
                out[n] = CompletionCandidate(
                    n, n, "本文件变量", CompletionKind.VARIABLE, call = false, rank = -2
                )
            }
        }
        return out.values.toList()
    }

    private val LUA_DOC_EXCLUDE: Set<String> =
        LUA_KEYWORD_SET + LUA_GLOBALS.map { it.name.lowercase() }.toSet() + setOf("gg", "true", "false", "nil")

    private fun completeGgLua(
        text: String,
        cursor: Int,
        before: String,
        manual: Boolean
    ): CompletionResult? {
        // gg.composeUi 的组件类型：composeType = "Te|
        val compose = COMPOSE_TYPE_REGEX.find(before)
        if (compose != null) {
            val segment = compose.groupValues[1]
            if (manual || segment.isNotEmpty()) {
                val items = ApiDocStore.composeTypes
                    .filter { segment.isEmpty() || it.startsWith(segment, ignoreCase = true) }
                    .map {
                        CompletionCandidate(
                            it, "composeType = \"$it\"", "AGG 组合组件",
                            CompletionKind.FIELD, call = false, rank = 1
                        )
                    }
                if (items.isNotEmpty()) {
                    return CompletionResult(items, cursor - segment.length, cursor, segment)
                }
            }
            return null
        }

        val prefix = LUA_IDENT_REGEX.find(before)?.value ?: ""
        if (prefix.isEmpty() && !manual) return null
        val dot = prefix.lastIndexOfAny(charArrayOf('.', ':'))
        val segment: String
        val owner: String?
        if (dot >= 0) {
            segment = prefix.substring(dot + 1)
            owner = prefix.substring(0, dot)
        } else {
            segment = prefix
            owner = null
        }

        val candidates: List<CompletionCandidate> = when {
            owner != null -> when {
                owner == "gg" -> ggEntries()
                LUA_MEMBERS.containsKey(owner) -> LUA_MEMBERS[owner].orEmpty()
                else -> emptyList()
            }
            else -> buildList {
                addAll(luaLocalSymbols(text, cursor))
                addAll(LUA_KEYWORDS)
                addAll(LUA_GLOBALS)
                add(
                    CompletionCandidate(
                        "gg", "gg", "GameGuardian API 模块",
                        CompletionKind.MODULE, call = false, rank = 0
                    )
                )
                addAll(docWords(text, cursor, LUA_DOC_EXCLUDE))
            }
        }
        return finish(candidates, segment, cursor, manual)
    }

    // ======================== C / C++ ========================

    private val CPP_IDENT_REGEX = Regex("[A-Za-z_][A-Za-z0-9_]*$")
    private val STD_OWNER_REGEX = Regex("std::([A-Za-z0-9_]*)$")

    private val C_KEYWORDS = listOf(
        "auto", "break", "case", "char", "const", "continue", "default", "do",
        "double", "else", "enum", "extern", "float", "for", "goto", "if",
        "inline", "int", "long", "register", "restrict", "return", "short",
        "signed", "sizeof", "static", "struct", "switch", "typedef", "union",
        "unsigned", "void", "volatile", "while"
    )

    private val CPP_KEYWORDS = listOf(
        "alignas", "alignof", "auto", "bool", "break", "case", "catch", "char",
        "char16_t", "char32_t", "char8_t", "class", "const", "constexpr",
        "const_cast", "continue", "decltype", "default", "delete", "do",
        "double", "dynamic_cast", "else", "enum", "explicit", "export", "extern",
        "false", "float", "for", "friend", "goto", "if", "inline", "int", "long",
        "mutable", "namespace", "new", "noexcept", "nullptr", "operator", "private",
        "protected", "public", "register", "reinterpret_cast", "return", "short",
        "signed", "sizeof", "static", "static_assert", "static_cast", "struct",
        "switch", "template", "this", "throw", "true", "try", "typedef", "typeid",
        "typename", "union", "unsigned", "using", "virtual", "void", "volatile",
        "wchar_t", "while"
    )

    private val C_STD: List<CompletionCandidate> = listOf(
        fn("printf", "printf(fmt, ...)", "stdio.h · 格式化输出", 2),
        fn("fprintf", "fprintf(stream, fmt, ...)", "stdio.h · 输出到文件", 2),
        fn("sprintf", "sprintf(buf, fmt, ...)", "stdio.h · 格式化到缓冲区", 2),
        fn("snprintf", "snprintf(buf, size, fmt, ...)", "stdio.h · 定长格式化", 2),
        fn("scanf", "scanf(fmt, ...)", "stdio.h · 格式化输入", 2),
        fn("fopen", "fopen(path, mode)", "stdio.h · 打开文件", 2),
        fn("fclose", "fclose(fp)", "stdio.h · 关闭文件", 2),
        fn("fgets", "fgets(buf, size, fp)", "stdio.h · 读一行", 2),
        fn("fputs", "fputs(s, fp)", "stdio.h · 写一行", 2),
        fn("fread", "fread(ptr, size, n, fp)", "stdio.h · 块读", 2),
        fn("fwrite", "fwrite(ptr, size, n, fp)", "stdio.h · 块写", 2),
        fn("puts", "puts(s)", "stdio.h · 输出并换行", 2),
        fn("putchar", "putchar(c)", "stdio.h · 输出一个字符", 2),
        fn("getchar", "getchar()", "stdio.h · 读一个字符", 2),
        fn("malloc", "malloc(size)", "stdlib.h · 申请堆内存", 2),
        fn("calloc", "calloc(n, size)", "stdlib.h · 申请并清零", 2),
        fn("realloc", "realloc(ptr, size)", "stdlib.h · 调整堆内存", 2),
        fn("free", "free(ptr)", "stdlib.h · 释放堆内存", 2),
        fn("atoi", "atoi(s)", "stdlib.h · 字符串转 int", 2),
        fn("atof", "atof(s)", "stdlib.h · 字符串转 double", 2),
        fn("strtol", "strtol(s, end, base)", "stdlib.h · 字符串转 long", 2),
        fn("qsort", "qsort(base, n, size, cmp)", "stdlib.h · 快速排序", 2),
        fn("exit", "exit(code)", "stdlib.h · 结束进程", 2),
        fn("abs", "abs(x)", "stdlib.h · 整数绝对值", 2),
        fn("strlen", "strlen(s)", "string.h · 字符串长度", 2),
        fn("strcmp", "strcmp(a, b)", "string.h · 比较字符串", 2),
        fn("strncmp", "strncmp(a, b, n)", "string.h · 比较前 n 个字符", 2),
        fn("strcpy", "strcpy(dst, src)", "string.h · 复制字符串", 2),
        fn("strncpy", "strncpy(dst, src, n)", "string.h · 定长复制", 2),
        fn("strcat", "strcat(dst, src)", "string.h · 拼接字符串", 2),
        fn("strstr", "strstr(s, sub)", "string.h · 查找子串", 2),
        fn("strchr", "strchr(s, c)", "string.h · 查找字符", 2),
        fn("memset", "memset(ptr, value, n)", "string.h · 批量置值", 2),
        fn("memcpy", "memcpy(dst, src, n)", "string.h · 内存拷贝", 2),
        fn("memmove", "memmove(dst, src, n)", "string.h · 可重叠拷贝", 2),
        fn("sqrt", "sqrt(x)", "math.h · 平方根", 2),
        fn("pow", "pow(x, y)", "math.h · 幂运算", 2),
        fn("fabs", "fabs(x)", "math.h · 浮点绝对值", 2),
        fn("floor", "floor(x)", "math.h · 向下取整", 2),
        fn("ceil", "ceil(x)", "math.h · 向上取整", 2),
        fn("sin", "sin(x)", "math.h · 正弦", 2),
        fn("cos", "cos(x)", "math.h · 余弦", 2),
        field("NULL", "NULL", "stddef.h · 空指针", 2),
        field("EOF", "EOF", "stdio.h · 文件结束标记", 2),
        field("size_t", "size_t", "stddef.h · 无符号大小类型", 2),
        field("stdout", "stdout", "stdio.h · 标准输出流", 2),
        field("stdin", "stdin", "stdio.h · 标准输入流", 2),
        field("stderr", "stderr", "stdio.h · 标准错误流", 2)
    )

    /** C++ 额外提供的 std:: 成员（字段不加括号，函数/方法补 `()`） */
    private val STD_MEMBERS: List<CompletionCandidate> = listOf(
        field("cout", "std::cout << ...", "输出流（<< 链式写入）", 2),
        field("cin", "std::cin >> ...", "输入流（>> 链式读取）", 2),
        field("cerr", "std::cerr << ...", "错误输出流", 2),
        field("endl", "std::endl", "换行并刷新", 2),
        field("string", "std::string(s)", "可变长字符串", 2),
        field("vector", "std::vector<T> v", "动态数组", 2),
        field("map", "std::map<K, V> m", "有序字典", 2),
        field("set", "std::set<T> s", "有序集合", 2),
        field("unordered_map", "std::unordered_map<K, V> m", "哈希字典", 2),
        field("pair", "std::pair<A, B>", "二元组", 2),
        fn("make_pair", "std::make_pair(a, b)", "构造二元组", 2),
        fn("sort", "std::sort(begin, end)", "排序区间", 2),
        fn("reverse", "std::reverse(begin, end)", "反转区间", 2),
        fn("min", "std::min(a, b)", "较小值", 2),
        fn("max", "std::max(a, b)", "较大值", 2),
        fn("swap", "std::swap(a, b)", "交换两个值", 2),
        fn("to_string", "std::to_string(v)", "数值转字符串", 2),
        fn("abs", "std::abs(x)", "绝对值", 2),
        fn("sqrt", "std::sqrt(x)", "平方根", 2),
        fn("pow", "std::pow(x, y)", "幂运算", 2),
        fn("move", "std::move(v)", "转成右值引用", 2),
        fn("size", "v.size()", "元素个数", 2),
        fn("push_back", "v.push_back(x)", "尾部追加", 2),
        fn("begin", "v.begin()", "起始迭代器", 2),
        fn("end", "v.end()", "末尾迭代器", 2),
        field("first", "p.first", "二元组第一个", 2),
        field("second", "p.second", "二元组第二个", 2),
        fn("c_str", "s.c_str()", "取 C 字符串", 2),
        fn("data", "v.data()", "取底层指针", 2),
        fn("empty", "v.empty()", "是否为空", 2)
    )

    private val CPP_DOC_EXCLUDE: Set<String> =
        (C_KEYWORDS + CPP_KEYWORDS).map { it.lowercase() }.toSet() +
            (C_STD + STD_MEMBERS).map { it.name.lowercase() }

    private fun cppLocalSymbols(text: String, cursor: Int, cMode: Boolean): List<CompletionCandidate> {
        val src = scanWindow(text, cursor)
        val out = LinkedHashMap<String, CompletionCandidate>()
        val keywords = (if (cMode) C_KEYWORDS else CPP_KEYWORDS).toSet()

        CppOutline.parse(src).forEach { f ->
            val n = f.name.substringAfterLast("::")
            if (n.isNotEmpty() && n !in keywords && n !in out) {
                out[n] = CompletionCandidate(n, "${f.name}()", "本文件函数", CompletionKind.FUNCTION, call = true, rank = 0)
            }
        }

        val typeRegex = Regex("\\b(?:struct|union|enum|class)\\s+([A-Za-z_][A-Za-z0-9_]*)")
        val typedefRegex = Regex("\\btypedef\\b[^;{}]*?\\b([A-Za-z_][A-Za-z0-9_]*)\\s*;")
        val varRegex = Regex(
            "^[ \\t]*(?:static[ \\t]+|const[ \\t]+|unsigned[ \\t]+|signed[ \\t]+)*" +
                "(?:int|long|short|char|float|double|void|bool|size_t|FILE|struct[ \\t]+[A-Za-z_]\\w*)" +
                "[ \\t\\*]+([A-Za-z_][A-Za-z0-9_]*)\\s*(?:=|;|\\[|,)"
        )
        var scanned = 0
        src.lineSequence().forEach { raw ->
            if (scanned++ > 1200) return@forEach
            val line = raw.trimEnd()
            typeRegex.find(line)?.let { m ->
                val n = m.groupValues[1]
                if (n.isNotEmpty() && n !in out) {
                    out[n] = CompletionCandidate(n, m.value.trim(), "本文件类型", CompletionKind.CLASS, call = false, rank = 0)
                }
            }
            typedefRegex.find(line)?.let { m ->
                val n = m.groupValues[1]
                if (n.isNotEmpty() && n !in out) {
                    out[n] = CompletionCandidate(n, m.value.trim(), "本文件 typedef", CompletionKind.CLASS, call = false, rank = 0)
                }
            }
            varRegex.find(line)?.let { m ->
                val n = m.groupValues[1]
                if (n.isNotEmpty() && n !in out) {
                    out[n] = CompletionCandidate(n, m.value.trim(), "本文件变量", CompletionKind.VARIABLE, call = false, rank = 0)
                }
            }
        }
        return out.values.toList()
    }

    private fun completeCpp(
        text: String,
        cursor: Int,
        before: String,
        manual: Boolean,
        cMode: Boolean
    ): CompletionResult? {
        // std:: 前缀：C++ 专属
        if (!cMode) {
            val stdMatch = STD_OWNER_REGEX.find(before)
            if (stdMatch != null) {
                val segment = stdMatch.groupValues[1]
                val items = STD_MEMBERS
                    .filter { segment.isEmpty() || it.name.startsWith(segment, ignoreCase = true) }
                    .let { list ->
                        if (!manual && segment.isNotEmpty()) list.filter { !it.name.equals(segment, true) } else list
                    }
                    .sortedWith(compareBy({ it.rank }, { it.name.length }, { it.name.lowercase() }))
                if (items.isNotEmpty()) {
                    // 只替换 std:: 之后的段，std:: 本身保留在正文里
                    return CompletionResult(items, cursor - segment.length, cursor, segment)
                }
                return null
            }
        }

        val prefix = CPP_IDENT_REGEX.find(before)?.value ?: ""
        if (prefix.isEmpty() && !manual) return null

        val keywords = (if (cMode) C_KEYWORDS else CPP_KEYWORDS).map {
            keyword(it, if (cMode) "C 关键字" else "C++ 关键字")
        }
        val stds = if (cMode) C_STD else C_STD + STD_MEMBERS
        val locals = cppLocalSymbols(text, cursor, cMode)
        val words = docWords(text, cursor, CPP_DOC_EXCLUDE)
        return finish(locals + keywords + stds + words, prefix, cursor, manual)
    }

    // ======================== Python ========================

    private val PY_IDENT_REGEX = Regex("[A-Za-z_][A-Za-z0-9_.]*$")

    private val PY_KEYWORDS = listOf(
        "False", "None", "True", "and", "as", "assert", "async", "await", "break",
        "class", "continue", "def", "del", "elif", "else", "except", "finally",
        "for", "from", "global", "if", "import", "in", "is", "lambda", "nonlocal",
        "not", "or", "pass", "raise", "return", "try", "while", "with", "yield"
    )

    private val PY_KEYWORD_SET: Set<String> = PY_KEYWORDS.map { it.lowercase() }.toSet()

    private val PY_BUILTINS: List<CompletionCandidate> = listOf(
        fn("print", "print(*objects, sep=' ', end='\\n')", "输出到控制台", 2),
        fn("len", "len(obj)", "对象长度", 2),
        fn("range", "range([start,] stop[, step])", "整数序列", 2),
        fn("str", "str(object)", "转为字符串", 2),
        fn("int", "int(x[, base])", "转为整数", 2),
        fn("float", "float(x)", "转为浮点数", 2),
        fn("bool", "bool(x)", "布尔值转换", 2),
        fn("list", "list(iterable)", "创建列表", 2),
        fn("dict", "dict(**kwargs)", "创建字典", 2),
        fn("set", "set(iterable)", "创建集合", 2),
        fn("tuple", "tuple(iterable)", "创建元组", 2),
        fn("open", "open(file, mode='r')", "打开文件", 2),
        fn("input", "input(prompt='')", "读取一行输入", 2),
        fn("type", "type(object)", "返回对象类型", 2),
        fn("isinstance", "isinstance(object, classinfo)", "类型判断", 2),
        fn("enumerate", "enumerate(iterable[, start])", "带下标遍历", 2),
        fn("zip", "zip(*iterables)", "并行遍历多个序列", 2),
        fn("map", "map(func, *iterables)", "映射", 2),
        fn("filter", "filter(func, iterable)", "过滤", 2),
        fn("sum", "sum(iterable[, start])", "求和", 2),
        fn("min", "min(iterable[, key])", "最小值", 2),
        fn("max", "max(iterable[, key])", "最大值", 2),
        fn("abs", "abs(x)", "绝对值", 2),
        fn("round", "round(number[, ndigits])", "四舍五入", 2),
        fn("sorted", "sorted(iterable[, key[, reverse]])", "排序并返回新列表", 2),
        fn("reversed", "reversed(seq)", "反向迭代", 2),
        fn("any", "any(iterable)", "是否存在真值", 2),
        fn("all", "all(iterable)", "是否全部为真", 2),
        fn("id", "id(object)", "对象标识", 2),
        fn("ord", "ord(c)", "字符转编码", 2),
        fn("chr", "chr(i)", "编码转字符", 2),
        fn("super", "super([type[, obj]])", "调用父类方法", 2)
    )

    private val PY_MEMBERS: List<CompletionCandidate> = listOf(
        "append", "extend", "insert", "remove", "pop", "clear", "index", "count",
        "sort", "reverse", "copy", "format", "join", "split", "strip", "lstrip",
        "rstrip", "replace", "lower", "upper", "capitalize", "startswith", "endswith",
        "find", "keys", "values", "items", "get", "update", "add", "discard", "union",
        "read", "readline", "readlines", "write", "writelines", "close"
    ).map { CompletionCandidate(it, "$it(...)", "常用对象方法", CompletionKind.MEMBER, call = true, rank = 2) }

    private val PY_MODULES: Map<String, List<CompletionCandidate>> = mapOf(
        "math" to listOf(
            fn("sqrt", "math.sqrt(x)", "平方根", 2), fn("floor", "math.floor(x)", "向下取整", 2),
            fn("ceil", "math.ceil(x)", "向上取整", 2), fn("sin", "math.sin(x)", "正弦", 2),
            fn("cos", "math.cos(x)", "余弦", 2), fn("tan", "math.tan(x)", "正切", 2),
            fn("log", "math.log(x[, base])", "对数", 2), fn("pow", "math.pow(x, y)", "幂运算", 2),
            field("pi", "math.pi", "圆周率", 2), field("e", "math.e", "自然常数", 2)
        ),
        "os" to listOf(
            fn("getcwd", "os.getcwd()", "当前工作目录", 2), fn("listdir", "os.listdir(path='.')", "列出目录", 2),
            fn("makedirs", "os.makedirs(name[, exist_ok])", "递归创建目录", 2),
            fn("remove", "os.remove(path)", "删除文件", 2), fn("rename", "os.rename(src, dst)", "重命名", 2),
            field("path", "os.path", "路径处理模块", 2), field("environ", "os.environ", "环境变量", 2)
        ),
        "os.path" to listOf(
            fn("join", "os.path.join(path, *paths)", "拼接路径", 2), fn("exists", "os.path.exists(path)", "路径是否存在", 2),
            fn("isfile", "os.path.isfile(path)", "是否为文件", 2), fn("isdir", "os.path.isdir(path)", "是否为目录", 2),
            fn("basename", "os.path.basename(path)", "文件名部分", 2), fn("dirname", "os.path.dirname(path)", "目录部分", 2),
            fn("splitext", "os.path.splitext(path)", "拆分扩展名", 2), fn("abspath", "os.path.abspath(path)", "绝对路径", 2)
        ),
        "sys" to listOf(
            field("argv", "sys.argv", "命令行参数", 2), fn("exit", "sys.exit([arg])", "退出程序", 2),
            field("path", "sys.path", "模块搜索路径", 2), field("version", "sys.version", "Python 版本", 2)
        ),
        "json" to listOf(
            fn("loads", "json.loads(s)", "解析 JSON 字符串", 2), fn("dumps", "json.dumps(obj[, indent])", "序列化为 JSON", 2),
            fn("load", "json.load(fp)", "从文件读取 JSON", 2), fn("dump", "json.dump(obj, fp)", "写入 JSON 文件", 2)
        ),
        "random" to listOf(
            fn("random", "random.random()", "0–1 随机小数", 2), fn("randint", "random.randint(a, b)", "随机整数", 2),
            fn("choice", "random.choice(seq)", "随机选择", 2), fn("shuffle", "random.shuffle(x)", "原地打乱", 2),
            fn("seed", "random.seed(a)", "随机种子", 2)
        ),
        "time" to listOf(
            fn("time", "time.time()", "当前时间戳", 2), fn("sleep", "time.sleep(seconds)", "休眠", 2),
            fn("perf_counter", "time.perf_counter()", "高精度计时", 2), fn("strftime", "time.strftime(fmt[, t])", "格式化时间", 2)
        ),
        "re" to listOf(
            fn("match", "re.match(pattern, string)", "从开头匹配", 2), fn("search", "re.search(pattern, string)", "搜索首个匹配", 2),
            fn("findall", "re.findall(pattern, string)", "查找全部", 2), fn("sub", "re.sub(pattern, repl, string)", "替换", 2),
            fn("split", "re.split(pattern, string)", "按正则分割", 2), fn("compile", "re.compile(pattern)", "编译正则", 2)
        )
    )

    private val PY_DOC_EXCLUDE: Set<String> =
        PY_KEYWORD_SET + PY_BUILTINS.map { it.name.lowercase() }.toSet() + PY_MEMBERS.map { it.name.lowercase() }.toSet()

    private val PY_DEF_REGEX = Regex("(?m)^[ \\t]*(?:async[ \\t]+)?def[ \\t]+([A-Za-z_][A-Za-z0-9_]*)")
    private val PY_CLASS_REGEX = Regex("(?m)^[ \\t]*class[ \\t]+([A-Za-z_][A-Za-z0-9_]*)")
    private val PY_ASSIGN_REGEX = Regex("(?m)^[ \\t]*([A-Za-z_][A-Za-z0-9_]*)[ \\t]*(?::[^=\\n]+)?=(?!=)")

    private fun pyLocalSymbols(text: String, cursor: Int): List<CompletionCandidate> {
        val src = scanWindow(text, cursor)
        val out = LinkedHashMap<String, CompletionCandidate>()
        for (m in PY_DEF_REGEX.findAll(src)) {
            val n = m.groupValues[1]
            if (n.lowercase() !in PY_KEYWORD_SET && n !in out) {
                out[n] = CompletionCandidate(n, "$n()", "本文件函数", CompletionKind.FUNCTION, call = true, rank = 0)
            }
        }
        for (m in PY_CLASS_REGEX.findAll(src)) {
            val n = m.groupValues[1]
            if (n.lowercase() !in PY_KEYWORD_SET && n !in out) {
                out[n] = CompletionCandidate(n, n, "本文件类", CompletionKind.CLASS, call = false, rank = 0)
            }
        }
        for (m in PY_ASSIGN_REGEX.findAll(src)) {
            val n = m.groupValues[1]
            if (n.lowercase() !in PY_KEYWORD_SET && n !in out) {
                out[n] = CompletionCandidate(n, n, "本文件变量", CompletionKind.VARIABLE, call = false, rank = 0)
            }
        }
        return out.values.toList()
    }

    private fun completePython(
        text: String,
        cursor: Int,
        before: String,
        manual: Boolean
    ): CompletionResult? {
        val prefix = PY_IDENT_REGEX.find(before)?.value ?: ""
        if (prefix.isEmpty() && !manual) return null
        val dot = prefix.lastIndexOf('.')
        val segment: String
        val owner: String?
        if (dot >= 0) {
            segment = prefix.substring(dot + 1)
            owner = prefix.substring(0, dot)
        } else {
            segment = prefix
            owner = null
        }
        val candidates: List<CompletionCandidate> = when {
            owner != null -> PY_MODULES[owner] ?: PY_MEMBERS
            else -> buildList {
                addAll(pyLocalSymbols(text, cursor))
                addAll(PY_KEYWORDS.map { keyword(it, "Python 关键字") })
                addAll(PY_BUILTINS)
                addAll(docWords(text, cursor, PY_DOC_EXCLUDE))
            }
        }
        return finish(candidates, segment, cursor, manual)
    }

    // ======================== Java ========================

    private val JAVA_IDENT_REGEX = Regex("[A-Za-z_$][A-Za-z0-9_$.]*$")

    private val JAVA_KEYWORDS = listOf(
        "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char",
        "class", "const", "continue", "default", "do", "double", "else", "enum",
        "extends", "final", "finally", "float", "for", "goto", "if", "implements",
        "import", "instanceof", "int", "interface", "long", "native", "new", "package",
        "private", "protected", "public", "return", "short", "static", "strictfp",
        "super", "switch", "synchronized", "this", "throw", "throws", "transient",
        "try", "void", "volatile", "while", "true", "false", "null", "var", "record",
        "sealed", "permits", "yield"
    )

    private val JAVA_KEYWORD_SET: Set<String> = JAVA_KEYWORDS.map { it.lowercase() }.toSet()

    private val JAVA_CLASSES = listOf(
        "String", "System", "Math", "Integer", "Long", "Double", "Float", "Boolean",
        "Character", "Byte", "Short", "List", "ArrayList", "LinkedList", "Map",
        "HashMap", "TreeMap", "Set", "HashSet", "TreeSet", "Scanner", "Arrays",
        "Collections", "StringBuilder", "StringBuffer", "Object", "Exception",
        "RuntimeException", "Thread", "File", "Files", "Paths", "Stream", "Optional",
        "Iterator", "Comparable", "Comparator", "Random", "Pattern", "Matcher",
        "BigDecimal", "BigInteger", "LocalDate", "LocalDateTime"
    ).map { CompletionCandidate(it, it, "Java 常用类", CompletionKind.CLASS, call = false, rank = 2) }

    private fun javaMethods(vararg names: String): List<CompletionCandidate> {
        val sigs = mapOf(
            "length" to "length()", "size" to "size()", "isEmpty" to "isEmpty()",
            "charAt" to "charAt(index)", "substring" to "substring(start[, end])",
            "indexOf" to "indexOf(x)", "lastIndexOf" to "lastIndexOf(x)",
            "equals" to "equals(obj)", "equalsIgnoreCase" to "equalsIgnoreCase(s)",
            "contains" to "contains(x)", "startsWith" to "startsWith(prefix)",
            "endsWith" to "endsWith(suffix)", "toLowerCase" to "toLowerCase()",
            "toUpperCase" to "toUpperCase()", "trim" to "trim()", "split" to "split(regex)",
            "replace" to "replace(old, new)", "toString" to "toString()",
            "get" to "get(index)", "set" to "set(index, value)", "add" to "add(e)",
            "remove" to "remove(x)", "put" to "put(key, value)", "containsKey" to "containsKey(key)",
            "containsValue" to "containsValue(value)", "keySet" to "keySet()",
            "values" to "values()", "entrySet" to "entrySet()", "clear" to "clear()",
            "println" to "println(x)", "print" to "print(x)", "printf" to "printf(fmt, args)",
            "format" to "format(fmt, args)", "parseInt" to "parseInt(s)",
            "parseDouble" to "parseDouble(s)", "valueOf" to "valueOf(x)",
            "append" to "append(x)", "insert" to "insert(index, x)", "delete" to "delete(start, end)",
            "nextLine" to "nextLine()", "nextInt" to "nextInt()", "nextDouble" to "nextDouble()",
            "next" to "next()", "hasNext" to "hasNext()", "close" to "close()",
            "iterator" to "iterator()", "sort" to "sort()", "reverse" to "reverse()",
            "currentTimeMillis" to "currentTimeMillis()", "exit" to "exit(code)",
            "arraycopy" to "arraycopy(src, srcPos, dest, destPos, length)",
            "random" to "random()", "abs" to "abs(x)", "max" to "max(a, b)",
            "min" to "min(a, b)", "sqrt" to "sqrt(x)", "pow" to "pow(a, b)",
            "floor" to "floor(x)", "ceil" to "ceil(x)", "round" to "round(x)"
        )
        return names.map { n ->
            CompletionCandidate(n, sigs[n] ?: "$n()", "常用方法", CompletionKind.MEMBER, call = true, rank = 2)
        }
    }

    private val JAVA_MEMBERS: List<CompletionCandidate> = javaMethods(
        "length", "size", "isEmpty", "charAt", "substring", "indexOf", "lastIndexOf",
        "equals", "equalsIgnoreCase", "contains", "startsWith", "endsWith", "toLowerCase",
        "toUpperCase", "trim", "split", "replace", "toString", "get", "set", "add",
        "remove", "put", "containsKey", "containsValue", "keySet", "values", "entrySet",
        "clear", "println", "print", "printf", "format", "parseInt", "parseDouble",
        "valueOf", "append", "insert", "delete", "nextLine", "nextInt", "nextDouble",
        "close"
    )

    private val JAVA_MEMBER_MAP: Map<String, List<CompletionCandidate>> = mapOf(
        "System" to listOf(
            field("out", "System.out", "标准输出流", 2), field("err", "System.err", "标准错误流", 2),
            field("in", "System.in", "标准输入流", 2), fn("currentTimeMillis", "System.currentTimeMillis()", "当前毫秒时间戳", 2),
            fn("nanoTime", "System.nanoTime()", "高精度计时", 2), fn("exit", "System.exit(code)", "退出程序", 2),
            fn("arraycopy", "System.arraycopy(src, srcPos, dest, destPos, length)", "数组拷贝", 2),
            fn("getenv", "System.getenv(name)", "读取环境变量", 2), fn("getProperty", "System.getProperty(key)", "读取系统属性", 2)
        ),
        "System.out" to javaMethods("println", "print", "printf", "format"),
        "Math" to listOf(
            fn("abs", "Math.abs(x)", "绝对值", 2), fn("max", "Math.max(a, b)", "较大值", 2),
            fn("min", "Math.min(a, b)", "较小值", 2), fn("sqrt", "Math.sqrt(x)", "平方根", 2),
            fn("pow", "Math.pow(a, b)", "幂运算", 2), fn("random", "Math.random()", "0–1 随机数", 2),
            fn("floor", "Math.floor(x)", "向下取整", 2), fn("ceil", "Math.ceil(x)", "向上取整", 2),
            fn("round", "Math.round(x)", "四舍五入", 2), field("PI", "Math.PI", "圆周率", 2),
            field("E", "Math.E", "自然常数", 2)
        ),
        "String" to javaMethods(
            "length", "charAt", "substring", "indexOf", "lastIndexOf", "equals", "equalsIgnoreCase",
            "contains", "startsWith", "endsWith", "toLowerCase", "toUpperCase", "trim", "split",
            "replace", "isEmpty", "toString", "valueOf", "format"
        ),
        "List" to javaMethods("add", "get", "set", "remove", "size", "contains", "isEmpty", "clear", "indexOf", "iterator", "sort"),
        "ArrayList" to javaMethods("add", "get", "set", "remove", "size", "contains", "isEmpty", "clear", "indexOf", "iterator", "sort"),
        "LinkedList" to javaMethods("add", "get", "set", "remove", "size", "contains", "isEmpty", "clear", "indexOf", "iterator"),
        "Map" to javaMethods("put", "get", "remove", "containsKey", "containsValue", "keySet", "values", "entrySet", "size", "isEmpty", "clear"),
        "HashMap" to javaMethods("put", "get", "remove", "containsKey", "containsValue", "keySet", "values", "entrySet", "size", "isEmpty", "clear"),
        "TreeMap" to javaMethods("put", "get", "remove", "containsKey", "containsValue", "keySet", "values", "entrySet", "size", "isEmpty", "clear"),
        "Set" to javaMethods("add", "remove", "contains", "size", "isEmpty", "clear", "iterator"),
        "HashSet" to javaMethods("add", "remove", "contains", "size", "isEmpty", "clear", "iterator"),
        "TreeSet" to javaMethods("add", "remove", "contains", "size", "isEmpty", "clear", "iterator"),
        "Scanner" to javaMethods("hasNext", "hasNextInt", "hasNextDouble", "hasNextLine", "next", "nextInt", "nextDouble", "nextLine", "close"),
        "StringBuilder" to javaMethods("append", "insert", "delete", "replace", "reverse", "toString", "length", "charAt"),
        "StringBuffer" to javaMethods("append", "insert", "delete", "replace", "reverse", "toString", "length", "charAt"),
        "Arrays" to javaMethods("sort", "toString", "fill", "copyOf", "asList", "equals", "stream"),
        "Collections" to javaMethods("sort", "reverse", "max", "min", "swap", "emptyList", "singletonList"),
        "Integer" to javaMethods("parseInt", "valueOf", "toString", "max", "min", "compare"),
        "Double" to javaMethods("parseDouble", "valueOf", "toString", "isNaN"),
        "Character" to javaMethods("isDigit", "isLetter", "isWhitespace", "toLowerCase", "toUpperCase")
    )

    private val JAVA_DOC_EXCLUDE: Set<String> =
        JAVA_KEYWORD_SET + JAVA_CLASSES.map { it.name.lowercase() }.toSet() + JAVA_MEMBERS.map { it.name.lowercase() }.toSet()

    private val JAVA_TYPE_REGEX = Regex("\\b(?:class|interface|enum|record)\\s+([A-Za-z_$][A-Za-z0-9_$]*)")
    private val JAVA_METHOD_REGEX = Regex(
        "(?m)^[ \\t]*(?:(?:public|private|protected|static|final|abstract|synchronized|native|default)[ \\t]+)*" +
            "(?:[A-Za-z_$][A-Za-z0-9_$<>\\[\\],.?]*[ \\t]+)+([A-Za-z_$][A-Za-z0-9_$]*)[ \\t]*\\([^;{}]*\\)[ \\t]*(?:throws[^{\\n]+)?\\{"
    )

    private fun javaLocalSymbols(text: String, cursor: Int): List<CompletionCandidate> {
        val src = scanWindow(text, cursor)
        val out = LinkedHashMap<String, CompletionCandidate>()
        for (m in JAVA_TYPE_REGEX.findAll(src)) {
            val n = m.groupValues[1]
            if (n.lowercase() !in JAVA_KEYWORD_SET && n !in out) {
                out[n] = CompletionCandidate(n, n, "本文件类型", CompletionKind.CLASS, call = false, rank = 0)
            }
        }
        for (m in JAVA_METHOD_REGEX.findAll(src)) {
            val n = m.groupValues[1]
            if (n.lowercase() !in JAVA_KEYWORD_SET && n !in out) {
                out[n] = CompletionCandidate(n, "$n()", "本文件方法", CompletionKind.FUNCTION, call = true, rank = 0)
            }
        }
        return out.values.toList()
    }

    private fun completeJava(
        text: String,
        cursor: Int,
        before: String,
        manual: Boolean
    ): CompletionResult? {
        val prefix = JAVA_IDENT_REGEX.find(before)?.value ?: ""
        if (prefix.isEmpty() && !manual) return null
        val dot = prefix.lastIndexOf('.')
        val segment: String
        val owner: String?
        if (dot >= 0) {
            segment = prefix.substring(dot + 1)
            owner = prefix.substring(0, dot)
        } else {
            segment = prefix
            owner = null
        }
        val candidates: List<CompletionCandidate> = when {
            owner != null -> JAVA_MEMBER_MAP[owner] ?: JAVA_MEMBERS
            else -> buildList {
                addAll(javaLocalSymbols(text, cursor))
                addAll(JAVA_KEYWORDS.map { keyword(it, "Java 关键字") })
                addAll(JAVA_CLASSES)
                addAll(docWords(text, cursor, JAVA_DOC_EXCLUDE))
            }
        }
        return finish(candidates, segment, cursor, manual)
    }
}