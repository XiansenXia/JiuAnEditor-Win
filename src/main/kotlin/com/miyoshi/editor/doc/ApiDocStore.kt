package com.miyoshi.editor.doc

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.miyoshi.editor.AppPaths
import com.miyoshi.editor.GgLuaApi
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

const val GROUP_GG = "gg"
const val GROUP_AGG = "agg"
const val GROUP_CUSTOM = "custom"

/**
 * 一条 API 文档（移植自 Android 版 ApiDocStore）。
 *  - group = gg / agg → 内置，来自 [GgLuaApi]，不可编辑、不可删除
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

/** 单个 API 的详细说明（assets/api_docs/api_notes.json） */
data class ApiDocNote(
    val name: String = "",
    val desc: String = "",
    val params: String = "",
    val returns: String = "",
    val example: String = ""
)

/** API 文档中心：内置 gg / agg 条目 + 用户自定义条目 + 详细说明 */
object ApiDocStore {

    val builtin: List<ApiDocEntry> = buildBuiltin()

    private val _custom = mutableStateListOf<ApiDocEntry>()
    val custom: List<ApiDocEntry> get() = _custom

    var notes by mutableStateOf<Map<String, ApiDocNote>>(emptyMap())
        private set

    private var loaded = false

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

    private fun loadNotes(): Map<String, ApiDocNote> {
        val text = runCatching {
            javaClass.classLoader.getResourceAsStream("api_docs/api_notes.json")
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        }.getOrNull() ?: return emptyMap()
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

    private fun buildBuiltin(): List<ApiDocEntry> {
        val aggDesc = "AGG 扩展（GameGuardian 官方不支持）"
        val funcs = GgLuaApi.FUNCTIONS.map {
            ApiDocEntry(
                id = "builtin:${if (it.agg) GROUP_AGG else GROUP_GG}:${it.name}",
                name = it.name,
                signature = it.signature,
                desc = if (it.agg) aggDesc else "",
                isFunction = true,
                group = if (it.agg) GROUP_AGG else GROUP_GG
            )
        }
        val constants = GgLuaApi.CONSTANTS.map {
            ApiDocEntry(
                id = "builtin:${if (it.agg) GROUP_AGG else GROUP_GG}:${it.name}",
                name = it.name,
                signature = it.signature,
                desc = if (it.agg) aggDesc else "",
                isFunction = false,
                group = if (it.agg) GROUP_AGG else GROUP_GG
            )
        }
        return funcs + constants
    }
}