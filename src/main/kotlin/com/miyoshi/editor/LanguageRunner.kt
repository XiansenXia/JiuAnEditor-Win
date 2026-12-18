package com.miyoshi.editor

/**
 * 执行层可插拔接口（移植自 Android 版）。
 *
 * 约定：
 * - 实现类不得依赖界面，只通过 [Callback] 回吐信息。
 * - [run] 必须可被打断：[stop] 之后应尽快返回。
 */
interface LanguageRunner {

    /** 该 Runner 支持的文件扩展名（小写、不带点），如 "gglua"、"lua"、"py" */
    val extensions: List<String>

    /** 人类可读的引擎名，用于输出面板的抬头行 */
    val displayName: String

    fun run(
        source: String,
        fileName: String,
        callback: Callback
    )

    /**
     * 带语言信息的执行入口：同样一个 `.cpp` 文件，用户把语言切成「C」时
     * 就应当按 C 编译。默认实现忽略语言信息。
     */
    fun runAs(
        source: String,
        fileName: String,
        languageName: String,
        callback: Callback
    ) = run(source, fileName, callback)

    fun stop()

    interface Callback {
        /** 正常输出（stdout / 日志） */
        fun onOutput(text: String)

        /** 错误输出（stderr / 异常），界面用醒目颜色显示 */
        fun onError(text: String)

        /** 运行结束，exitCode 为 0 表示正常 */
        fun onExit(exitCode: Int)
    }
}