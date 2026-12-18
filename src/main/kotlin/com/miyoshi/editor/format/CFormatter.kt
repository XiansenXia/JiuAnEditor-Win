package com.miyoshi.editor.format

/**
 * 纯 C 的缩进整理器。
 *
 * 引擎与 [CppFormatter] 完全相同（只动行首缩进、不碰字符串/注释/预处理行），
 * 单独成类是为了两件事：
 * 1. 输出面板的日志能明确写出是「C 缩进整理」，用户看得出选的语言生效了；
 * 2. 以后要给 C 加专属规则（比如 K&R 花括号、`#define` 续行对齐）时，
 *    不会改到 C++ 的行为。
 */
class CFormatter : CppFormatter("C 缩进整理")
