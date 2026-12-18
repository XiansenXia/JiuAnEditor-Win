package com.miyoshi.editor

import com.miyoshi.editor.format.LanguageFormatter

/** 支持的编辑语言（与 Android 版 EditorLanguage 一致） */
enum class EditorLanguage(val label: String, val ext: String, val exts: Set<String> = setOf(ext)) {
    // 「lua」与「gglua」都归 GGLUA：用户脚本几乎全是 .lua，语义上就是 GameGuardian Lua。
    // 界面上统一显示为 Lua，不显示 .gglua 扩展名；新建/默认保存扩展名使用 .lua，旧 .gglua 文件仍可正常识别。
    GGLUA("Lua", "lua", setOf("lua", "gglua")),
    /** 纯 C：独立语法、独立编译器模式（gcc driver）、不链 libc++ */
    C("C", "c", setOf("c")),
    CPP("C++", "cpp", setOf("cpp", "cc", "cxx", "c++", "h", "hh", "hpp", "hxx", "ipp", "inl")),
    PYTHON("Python", "py"),
    JAVA("Java", "java");

    /** 该语言是否有格式化器 */
    val hasFormatter: Boolean
        get() = LanguageFormatter.of(name) != null

    /** C / C++ 都属于「编译-执行」家族 */
    val isCppFamily: Boolean get() = this == C || this == CPP

    companion object {
        fun fromExt(ext: String): EditorLanguage =
            entries.firstOrNull { ext.lowercase() in it.exts } ?: GGLUA

        fun fromName(name: String?): EditorLanguage =
            entries.firstOrNull { it.name == name } ?: GGLUA
    }
}