package com.miyoshi.editor

import java.io.File

/**
 * Windows 版数据目录与默认工作区（替代 Android 的 Context.filesDir / /storage/emulated/0）。
 *
 *  - 设置 / 会话 / 最近打开 / 自定义 API：%APPDATA%\JiuanEditor
 *  - 默认工作区：%USERPROFILE%\Documents\你的代码（与 Android 版「你的代码」对应）
 */
object AppPaths {

    val dataDir: File by lazy {
        val base = System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
            ?.let { File(it, "JiuanEditor") }
            ?: File(System.getProperty("user.home"), ".jiuan-editor")
        base.apply { mkdirs() }
    }

    val settingsFile: File get() = File(dataDir, "settings.json")
    val sessionFile: File get() = File(dataDir, "session.json")
    val recentFile: File get() = File(dataDir, "recent.json")
    val customApiFile: File get() = File(dataDir, "api_custom.json")
    val tmpDir: File by lazy { File(dataDir, "tmp").apply { mkdirs() } }
    val runTmpDir: File by lazy { File(tmpDir, "run").apply { mkdirs() } }

    /** 默认工作区根目录：文档\你的代码 */
    val defaultWorkspace: File
        get() = File(System.getProperty("user.home"), "Documents").resolve("你的代码")

    const val FIRST_FILE = "第一行代码.lua"

    /** 与 Android 版 DefaultWorkspace.TEMPLATE 一致的入门模板 */
    const val TEMPLATE: String = """-- 第一行代码：GameGuardian Lua 入门
gg.toast("Hello, GameGuardian!")
local value = gg.prompt({"请输入一个数值"}, nil, {"number"})
if value ~= nil then
    gg.alert("你输入的是：" .. tostring(value[1]))
end
"""
}