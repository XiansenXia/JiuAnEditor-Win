package com.miyoshi.editor.translate

import org.json.JSONObject
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * 中译英：自建 LibreTranslate 服务优先，失败时回退到内置词库。
 *
 * 服务端是自己部署的 LibreTranslate（见工作汇总里的部署步骤），接口为
 * `POST /translate`，请求体 `{"q":"...","source":"zh","target":"en","format":"text"}`，
 * 成功返回 `{"translatedText":"..."}`。
 *
 * 自建的原因：公共接口（MyMemory / 有道 / 谷歌）在国内要么被墙、要么改版返回 HTML，
 * 要么需要申请 key，只有自己的服务是稳定可达的。
 *
 * 本地回退是逐词映射：把输入按中文标点切分，词典里有的词替换成英文，没有的保留原文。
 * 断网或服务没起来时至少能翻出常用编程词汇。
 */
object Translator {

    /** 自建服务地址（Cloudflare Tunnel 暴露的域名） */
    private const val ENDPOINT = "https://translate.mishiyo.xyz/translate"

    /** 翻译结果：文本 + 是否走了本地回退（界面上要如实标注来源） */
    data class Result(val text: String, val online: Boolean, val note: String = "")

    /** 测试连接结果：成功时带耗时与示例译文，失败时带可读的失败类型 */
    data class TestResult(val ok: Boolean, val detail: String)

    /** 服务返回非 200 时抛这个，便于把状态码原样显示到界面上 */
    private class HttpError(val code: Int) : Exception("HTTP $code")

    /** 服务返回 200 但 body 里带 error 字段 */
    private class ApiError(message: String) : Exception(message)

    /**
     * 翻译入口。必须在子线程调用（内部是阻塞的网络请求）。
     *
     * @param identifierMode 为 true 时把结果转成合法的标识符（空格→下划线、去掉非法符号）
     */
    fun translate(text: String, identifierMode: Boolean): Result {
        val src = text.trim()
        if (src.isEmpty()) return Result("", true)
        // 全是 ASCII 说明本来就是英文，原样返回，不打网络请求
        if (src.all { it.code < 128 }) {
            return Result(if (identifierMode) toIdentifier(src) else src, true, "原文已是英文")
        }

        val attempt = runCatching { requestOnline(src) }
        val online = attempt.getOrNull()
        if (!online.isNullOrBlank()) {
            return Result(if (identifierMode) toIdentifier(online) else online, true)
        }

        val reason = attempt.exceptionOrNull()?.let { describe(it) } ?: "返回为空"
        val local = offline(src)
        val untranslated = local.any { it.code in 0x4E00..0x9FFF }
        return Result(
            if (identifierMode) toIdentifier(local) else local,
            false,
            "翻译服务不可用（$reason）" +
                if (untranslated) "，本地词库只译出了一部分，其余保留原文"
                else "，已用本地词库逐词替换"
        )
    }

    /**
     * 连通性自测：打一句「你好」，返回成功/失败与耗时。
     * 用于部署完当场确认 APK 到服务的链路是否通。必须在子线程调用。
     */
    fun test(): TestResult {
        val start = System.currentTimeMillis()
        val attempt = runCatching { requestOnline("你好") }
        val ms = System.currentTimeMillis() - start
        val err = attempt.exceptionOrNull()
        return if (err == null) {
            TestResult(true, "连接正常 · ${ms}ms · ${attempt.getOrNull().orEmpty()}")
        } else {
            TestResult(false, "连接失败 · ${ms}ms · ${describe(err)}")
        }
    }

    /** 把异常翻译成界面上能看懂的原因，方便判断是隧道没生效还是服务没起来 */
    private fun describe(e: Throwable): String = when (e) {
        is HttpError -> "HTTP ${e.code}"
        is ApiError -> "服务返回错误：${e.message}"
        is UnknownHostException -> "域名解析失败"
        is SocketTimeoutException -> "请求超时"
        is ConnectException -> "无法连接服务器"
        is SSLException -> "HTTPS 握手失败"
        else -> e.message?.let { "${e.javaClass.simpleName}：$it" } ?: e.javaClass.simpleName
    }

    /** 请求自建服务；连接失败、非 200、返回体带 error 都抛异常，由调用方回退 */
    private fun requestOnline(text: String): String {
        val conn = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 6000
            readTimeout = 10000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
        }
        try {
            val body = JSONObject().apply {
                put("q", text)
                put("source", "zh")
                put("target", "en")
                put("format", "text")
            }.toString()
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }

            if (conn.responseCode != 200) throw HttpError(conn.responseCode)
            val resp = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            resp.optString("error").takeIf { it.isNotEmpty() }?.let { throw ApiError(it) }
            return resp.optString("translatedText")
        } finally {
            conn.disconnect()
        }
    }

    /** 本地逐词替换：最长匹配优先，避免"变量"被"变"先吃掉 */
    private fun offline(text: String): String {
        val keys = DICT.keys.sortedByDescending { it.length }
        val sb = StringBuilder()
        var i = 0
        while (i < text.length) {
            val hit = keys.firstOrNull { text.startsWith(it, i) }
            if (hit != null) {
                // 词与词之间补空格，英文排版需要
                if (sb.isNotEmpty() && !sb.last().isWhitespace()) sb.append(' ')
                sb.append(DICT[hit])
                sb.append(' ')
                i += hit.length
            } else {
                sb.append(text[i])
                i++
            }
        }
        return sb.toString().trim().replace(Regex("\\s+"), " ")
    }

    /** 转成合法标识符：非字母数字下划线一律转下划线，且不以数字开头 */
    fun toIdentifier(text: String): String {
        val cleaned = text.trim()
            .replace(Regex("[^A-Za-z0-9_]+"), "_")
            .trim('_')
        if (cleaned.isEmpty()) return ""
        return if (cleaned[0].isDigit()) "_$cleaned" else cleaned
    }

    /**
     * 内置词库：编程场景高频词 + 常见动词/名词。
     * 只做机械映射，不追求语义通顺——本地回退的定位是"能用就行"。
     */
    private val DICT: Map<String, String> = mapOf(
        // 数据类型
        "整数" to "int", "浮点数" to "float", "字符串" to "string", "布尔" to "bool",
        "数组" to "array", "列表" to "list", "字典" to "dict", "表" to "table",
        "对象" to "object", "变量" to "variable", "常量" to "constant", "参数" to "param",
        "函数" to "function", "方法" to "method", "类" to "class", "接口" to "interface",
        "指针" to "pointer", "索引" to "index", "下标" to "index", "长度" to "length",
        "大小" to "size", "数量" to "count", "总数" to "total", "编号" to "id",
        "标识" to "id", "名称" to "name", "值" to "value", "结果" to "result",
        "地址" to "address", "偏移" to "offset", "范围" to "range", "区间" to "range",
        "类型" to "type", "状态" to "state", "标志" to "flag", "标记" to "flag",
        // 常见动作
        "获取" to "get", "设置" to "set", "添加" to "add", "删除" to "delete",
        "移除" to "remove", "修改" to "modify", "更新" to "update", "创建" to "create",
        "初始化" to "init", "开始" to "start", "停止" to "stop", "结束" to "end",
        "打开" to "open", "关闭" to "close", "读取" to "read", "写入" to "write",
        "保存" to "save", "加载" to "load", "清空" to "clear", "重置" to "reset",
        "搜索" to "search", "查找" to "find", "过滤" to "filter", "排序" to "sort",
        "判断" to "check", "检查" to "check", "计算" to "calculate", "转换" to "convert",
        "执行" to "run", "运行" to "run", "返回" to "return", "调用" to "call",
        "发送" to "send", "接收" to "receive", "解析" to "parse", "格式化" to "format",
        "复制" to "copy", "粘贴" to "paste", "选择" to "select", "点击" to "click",
        "显示" to "show", "隐藏" to "hide", "打印" to "print", "输入" to "input",
        "输出" to "output", "编辑" to "edit", "编译" to "compile", "运行脚本" to "runScript",
        // 游戏/内存相关（GG 脚本常用）
        "内存" to "memory", "进程" to "process", "地址列表" to "addressList",
        "搜索地址" to "searchAddress", "搜索结果" to "searchResult",
        "数值" to "value", "冻结" to "freeze", "编辑数值" to "editValue",
        "脚本" to "script", "游戏" to "game", "金币" to "coin", "等级" to "level",
        "血量" to "hp", "生命" to "health", "伤害" to "damage", "速度" to "speed",
        "数量修改" to "modifyCount", "物品" to "item", "背包" to "bag",
        // 界面
        "按钮" to "button", "窗口" to "window", "对话框" to "dialog", "菜单" to "menu",
        "标题" to "title", "内容" to "content", "文本" to "text", "颜色" to "color",
        "背景" to "background", "图标" to "icon", "图片" to "image", "页面" to "page",
        "列表项" to "item", "提示" to "tip", "消息" to "message", "错误" to "error",
        "警告" to "warning", "成功" to "success", "失败" to "fail", "进度" to "progress",
        // 时间与逻辑
        "时间" to "time", "日期" to "date", "间隔" to "interval", "延迟" to "delay",
        "循环" to "loop", "条件" to "condition", "真" to "true", "假" to "false",
        "是" to "is", "否" to "not", "并且" to "and", "或者" to "or", "如果" to "if",
        "否则" to "else", "然后" to "then", "当" to "while", "对于" to "for",
        "用户" to "user", "管理员" to "admin", "账号" to "account", "密码" to "password",
        "登录" to "login", "退出" to "logout", "权限" to "permission", "配置" to "config",
        "文件" to "file", "目录" to "directory", "路径" to "path", "网络" to "network",
        "请求" to "request", "响应" to "response", "数据" to "data", "数据库" to "database",
        "临时" to "temp", "默认" to "default", "当前" to "current", "全部" to "all",
        "第一" to "first", "最后" to "last", "上一个" to "prev", "下一个" to "next"
    )
}
