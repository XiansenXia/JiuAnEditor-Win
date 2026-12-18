package com.miyoshi.editor.format

/**
 * 单语言格式化器（移植自 Android 版）。
 *
 * 实现只做「全文字符串进、全文字符串出」的纯计算，不碰编辑器。
 * 契约：
 * 1. 同步返回。
 * 2. 任何失败都抛 [FormatterException]，绝不「静默返回原文」。
 * 3. 不得修改语义：只调整空白与缩进，不重排语句顺序、不删注释。
 */
interface LanguageFormatter {

    /** 格式化整段源码。返回新文本。 */
    @Throws(FormatterException::class)
    fun format(source: String): String

    /** 格式化器名字，用于输出面板日志 */
    val name: String

    companion object {
        /** 按语言取格式化器；返回 null 表示该语言没有格式化器。 */
        fun of(language: String): LanguageFormatter? = when (language) {
            "GGLUA" -> LuaFormatter()
            "PYTHON" -> PythonFormatter()
            "JAVA" -> JavaFormatter()
            "CPP" -> CppFormatter()
            "C" -> CFormatter()
            else -> null
        }
    }
}

/** 格式化失败。message 是给用户看的中文说明。 */
class FormatterException(
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)