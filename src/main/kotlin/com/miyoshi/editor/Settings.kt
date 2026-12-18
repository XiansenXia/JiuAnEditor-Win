package com.miyoshi.editor

import com.miyoshi.editor.ui.EditorThemes
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** 快捷符号栏默认符号（与 Android 版 DEFAULT_SYMBOLS 一致） */
const val DEFAULT_SYMBOLS = "{} () [] = + - * / \" ' : ; , . < > _ #"

/** 自动保存间隔选项（与 Android 版 AutoSaver.Interval 一致：停止输入后按所选间隔写盘） */
val AUTO_SAVE_INTERVALS: List<Pair<Long, String>> = listOf(
    200L to "0.2 秒",
    1000L to "1 秒",
    3000L to "3 秒"
)

fun normalizeAutoSaveInterval(ms: Long): Long =
    AUTO_SAVE_INTERVALS.firstOrNull { it.first == ms }?.first ?: 1000L

/** 跨重启保存的设置（对应 Android 的 EditorSettings） */
data class EditorSettings(
    val language: String = EditorLanguage.GGLUA.name,
    val fontSizeSp: Int = 14,
    val themeId: String = EditorThemes.DEFAULT_ID,
    val customTheme: String = EditorThemes.DEFAULT_CUSTOM,
    val showLineNumbers: Boolean = true,
    val wordWrap: Boolean = false,
    val autocompleteEnabled: Boolean = true,
    val autoSaveEnabled: Boolean = true,
    val autoSaveIntervalMs: Long = 1000L,
    val liquidMotionEnabled: Boolean = true,
    val showSymbolBar: Boolean = false,
    val symbols: String = DEFAULT_SYMBOLS,
    val multiFileCompile: Boolean = false,
    val runArgs: String = "",
    val sidebarOpen: Boolean = true,
    val lastWorkspace: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("language", language)
        put("fontSizeSp", fontSizeSp)
        put("themeId", themeId)
        put("customTheme", customTheme)
        put("showLineNumbers", showLineNumbers)
        put("wordWrap", wordWrap)
        put("autocompleteEnabled", autocompleteEnabled)
        put("autoSaveEnabled", autoSaveEnabled)
        put("autoSaveIntervalMs", autoSaveIntervalMs)
        put("liquidMotionEnabled", liquidMotionEnabled)
        put("showSymbolBar", showSymbolBar)
        put("symbols", symbols)
        put("multiFileCompile", multiFileCompile)
        put("runArgs", runArgs)
        put("sidebarOpen", sidebarOpen)
        put("lastWorkspace", lastWorkspace)
    }

    companion object {
        fun fromJson(o: JSONObject): EditorSettings {
            val d = EditorSettings()
            // 旧版本没有 liquidMotionEnabled 字段：升级到全新「晴空蓝」界面时切到新默认主题一次
            val legacySettings = !o.has("liquidMotionEnabled")
            return EditorSettings(
                language = o.optString("language", d.language),
                fontSizeSp = o.optInt("fontSizeSp", d.fontSizeSp).coerceIn(8, 40),
                themeId = if (legacySettings) EditorThemes.DEFAULT_ID else o.optString("themeId", d.themeId),
                customTheme = o.optString("customTheme", d.customTheme),
                showLineNumbers = o.optBoolean("showLineNumbers", d.showLineNumbers),
                wordWrap = o.optBoolean("wordWrap", d.wordWrap),
                autocompleteEnabled = o.optBoolean("autocompleteEnabled", d.autocompleteEnabled),
                autoSaveEnabled = o.optBoolean("autoSaveEnabled", d.autoSaveEnabled),
                autoSaveIntervalMs = normalizeAutoSaveInterval(o.optLong("autoSaveIntervalMs", d.autoSaveIntervalMs)),
                liquidMotionEnabled = o.optBoolean("liquidMotionEnabled", d.liquidMotionEnabled),
                showSymbolBar = o.optBoolean("showSymbolBar", d.showSymbolBar),
                symbols = o.optString("symbols", d.symbols),
                multiFileCompile = o.optBoolean("multiFileCompile", d.multiFileCompile),
                runArgs = o.optString("runArgs", d.runArgs),
                sidebarOpen = o.optBoolean("sidebarOpen", d.sidebarOpen),
                lastWorkspace = o.optString("lastWorkspace", d.lastWorkspace)
            )
        }
    }
}

/** 设置 / 最近打开 的本地 JSON 持久化（替代 Android 的 DataStore） */
object LocalStore {

    fun loadSettings(): EditorSettings = runCatching {
        val f = AppPaths.settingsFile
        if (!f.isFile) return@runCatching EditorSettings()
        EditorSettings.fromJson(JSONObject(f.readText(Charsets.UTF_8)))
    }.getOrDefault(EditorSettings())

    fun saveSettings(s: EditorSettings) {
        runCatching {
            AppPaths.settingsFile.writeText(s.toJson().toString(2), Charsets.UTF_8)
        }
    }

    fun loadRecent(): List<String> = runCatching {
        val f = AppPaths.recentFile
        if (!f.isFile) return@runCatching emptyList()
        val arr = JSONArray(f.readText(Charsets.UTF_8))
        (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() && File(it).exists() }
    }.getOrDefault(emptyList())

    fun saveRecent(list: List<String>) {
        runCatching {
            AppPaths.recentFile.writeText(JSONArray(list).toString(), Charsets.UTF_8)
        }
    }

    /** 会话：打开的标签（含未命名标签正文）与激活标签序号 */
    data class SessionData(val tabs: List<SessionTab>, val activeIndex: Int)
    data class SessionTab(val path: String?, val fileName: String, val language: String, val content: String)

    fun saveSession(data: SessionData) {
        runCatching {
            val o = JSONObject().apply {
                put("active", data.activeIndex)
                put("tabs", JSONArray().apply {
                    data.tabs.forEach { t ->
                        put(JSONObject().apply {
                            put("path", t.path ?: JSONObject.NULL)
                            put("fileName", t.fileName)
                            put("language", t.language)
                            put("content", t.content)
                        })
                    }
                })
            }
            AppPaths.sessionFile.writeText(o.toString(), Charsets.UTF_8)
        }
    }

    fun loadSession(): SessionData? = runCatching {
        val f = AppPaths.sessionFile
        if (!f.isFile) return@runCatching null
        val o = JSONObject(f.readText(Charsets.UTF_8))
        val arr = o.optJSONArray("tabs") ?: return@runCatching null
        val tabs = ArrayList<SessionTab>()
        for (i in 0 until arr.length()) {
            val t = arr.optJSONObject(i) ?: continue
            val path = if (t.isNull("path")) null else t.optString("path").takeIf { it.isNotBlank() }
            tabs.add(
                SessionTab(
                    path = path,
                    fileName = t.optString("fileName", "未命名.gglua"),
                    language = t.optString("language", "GGLUA"),
                    content = t.optString("content", "")
                )
            )
        }
        SessionData(tabs, o.optInt("active", 0))
    }.getOrNull()
}