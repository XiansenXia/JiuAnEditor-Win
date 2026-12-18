package com.miyoshi.editor.doc

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.miyoshi.editor.AppPaths
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

const val GROUP_GG = "gg"
const val GROUP_AGG = "agg"
const val GROUP_CUSTOM = "custom"

/**
 * 一条 API 文档（移植自 Android 版 ApiDocStore）。
 *  - group = gg / agg → 内置，来自资源文件 api_docs/gg_api.json，不可编辑、不可删除
 *  - group = custom  → 用户自建，可自由编辑、删除（存到 %APPDATA%\JiuanEditor\api_custom.json）
 */
data class ApiDocEntry(
    val id: String,
    val name: String,
    val signature: String,
    val desc: String,
    val isFunction: Boolean,
    val group: String
) {
    val builtin: Boolean get() = group != GROUP_CUSTOM
    val rank: Int get() = when (group) {
        GROUP_GG -> 0
        GROUP_AGG -> 1
        else -> 2
    }
}

/**
 * 单个 API 的说明（可选资源 `api_docs/api_notes.json`）。
 *
 * 该资源属于「本地专用」：不进公开仓库，缺失时文档中心只显示接口名与调用写法。
 */
data class ApiDocNote(
    val name: String = "",
    val desc: String = "",
    val params: String = "",
    val returns: String = "",
    val example: String = ""
)

/**
 * API 文档中心：内置 gg / agg 条目 + 用户自定义条目。
 *
 * 内置条目只从资源目录的 JSON 文档读取（接口名 + 调用写法 + 入参规则），
 * 编辑器内不保存、也不参与任何 gg.* 的实现或注册逻辑；
 * 参数语义与行为说明不内置，界面只提示查阅 GameGuardian 官方文档。
 */
object ApiDocStore {

    /** 内置条目：懒加载自 api_docs/gg_api.json */
    val builtin: List<ApiDocEntry> by lazy { buildBuiltin() }

    /** gg.composeUi 的 composeType 组件名（同源文档） */
    val composeTypes: List<String> by lazy { loadGgApi()?.composeTypes.orEmpty() }

    private val _custom = mutableStateListOf<ApiDocEntry>()
    val custom: List<ApiDocEntry> get() = _custom

    private var loaded = false

    /**
     * 可选说明：只有本地存在 `api_docs/api_notes.json` 时才有内容；
     * 公开仓库不含该文件，此时为空表，界面退化为「名称 + 调用写法 + 提示查阅官方文档」。
     */
    var notes by mutableStateOf<Map<String, ApiDocNote>>(emptyMap())
        private set

    fun init() {
        if (loaded) return
        loaded = true
        runCatching { _custom.clear(); _custom.addAll(loadCustom()) }
        runCatching { notes = loadNotes() }
    }

    fun all(): List<ApiDocEntry> = builtin + _custom

    fun add(name: String, signature: String, desc: String, isFunction: Boolean) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val now = System.currentTimeMillis()
        _custom.add(
            ApiDocEntry(
                id = "u_${now}_${(0..999).random()}",
                name = clean,
                signature = signature.trim(),
                desc = desc.trim(),
                isFunction = isFunction,
                group = GROUP_CUSTOM
            )
        )
        persist()
    }

    fun remove(id: String) {
        _custom.removeAll { it.id == id }
        persist()
    }

    // ==================== 文档资源读取 ====================

    private fun readResource(path: String): String? = runCatching {
        javaClass.classLoader.getResourceAsStream(path)
            ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
    }.getOrNull()

    private class GgApiDoc(
        val functions: List<JSONObject>,
        val constants: List<JSONObject>,
        val composeTypes: List<String>
    )

    private fun loadGgApi(): GgApiDoc? {
        val text = readResource("api_docs/gg_api.json") ?: return null
        return runCatching {
            val root = JSONObject(text)
            GgApiDoc(
                functions = root.optJSONArray("functions").toObjectList(),
                constants = root.optJSONArray("constants").toObjectList(),
                composeTypes = root.optJSONArray("composeTypes").toTextList()
            )
        }.getOrNull()
    }

    private fun JSONArray?.toObjectList(): List<JSONObject> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { optJSONObject(it) }
    }

    private fun JSONArray?.toTextList(): List<String> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { optString(it).ifBlank { null } }
    }

    private fun buildBuiltin(): List<ApiDocEntry> {
        val doc = loadGgApi() ?: return emptyList()
        val aggDesc = "AGG 扩展（GameGuardian 官方不支持）"
        val ggDesc = "GameGuardian 官方接口"

        fun entry(o: JSONObject, isFunction: Boolean): ApiDocEntry? {
            val name = o.optString("name").ifBlank { null } ?: return null
            val ext = o.optBoolean("ext", false)
            val group = if (ext) GROUP_AGG else GROUP_GG
            return ApiDocEntry(
                id = "builtin:$group:$name",
                name = name,
                signature = o.optString("usage").ifBlank { "gg.$name" },
                desc = if (ext) aggDesc else ggDesc,
                isFunction = isFunction,
                group = group
            )
        }

        val funcs = doc.functions.mapNotNull { entry(it, true) }
        val constants = doc.constants.mapNotNull { entry(it, false) }
        return funcs + constants
    }

    private fun loadNotes(): Map<String, ApiDocNote> {
        val text = readResource("api_docs/api_notes.json") ?: return emptyMap()
        return runCatching {
            val arr = JSONArray(text)
            val map = HashMap<String, ApiDocNote>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = o.optString("name")
                if (name.isEmpty()) continue
                map[name] = ApiDocNote(
                    name = name,
                    desc = o.optString("desc"),
                    params = o.optString("params"),
                    returns = o.optString("returns"),
                    example = o.optString("example")
                )
            }
            map
        }.getOrDefault(emptyMap())
    }

    private fun persist() {
        runCatching {
            val arr = JSONArray()
            _custom.forEach { e ->
                arr.put(JSONObject().apply {
                    put("id", e.id)
                    put("name", e.name)
                    put("signature", e.signature)
                    put("desc", e.desc)
                    put("fn", e.isFunction)
                })
            }
            File(AppPaths.customApiFile.parentFile, AppPaths.customApiFile.name).writeText(arr.toString(), Charsets.UTF_8)
        }
    }

    private fun loadCustom(): List<ApiDocEntry> {
        val f = AppPaths.customApiFile
        if (!f.isFile) return emptyList()
        return runCatching {
            val arr = JSONArray(f.readText(Charsets.UTF_8))
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val name = o.optString("name")
                if (name.isEmpty()) return@mapNotNull null
                ApiDocEntry(
                    id = o.optString("id").ifEmpty { "u_${i}_$name" },
                    name = name,
                    signature = o.optString("signature"),
                    desc = o.optString("desc"),
                    isFunction = o.optBoolean("fn", true),
                    group = GROUP_CUSTOM
                )
            }
        }.getOrDefault(emptyList())
    }
}
