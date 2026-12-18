package com.miyoshi.editor

/**
 * 自动补全引擎无界面自检：gradle completionCheck
 * 覆盖 GG Lua / C / C++ / Python / Java 的触发条件、候选内容与替换区间。
 */
private var passed = 0
private var failed = 0

private fun expect(label: String, cond: Boolean, info: String = "") {
    if (cond) {
        passed++
        println("  PASS  $label")
    } else {
        failed++
        println("  FAIL  $label  $info")
    }
}

private fun at(text: String, lang: EditorLanguage, manual: Boolean = false): CompletionResult? =
    CompletionEngine.complete(text, text.length, lang, manual)

private fun names(r: CompletionResult?): List<String> = r?.items?.map { it.name } ?: emptyList()

fun main() {
    println("== GG Lua ==")
    run {
        val text = "local a = gg."
        val r = at(text, EditorLanguage.GGLUA)
        expect("输入 gg. 弹出候选", r != null && r.items.size > 20, "size=${r?.items?.size}")
        expect("包含 searchNumber / alert", names(r).contains("searchNumber") && names(r).contains("alert"))
        expect("替换区间从点后开始", r?.replaceStart == text.length && r?.segment == "")
        expect("函数标记 call=true", r?.items?.firstOrNull { it.name == "searchNumber" }?.call == true)
        expect("常量标记 call=false", r?.items?.firstOrNull { it.name == "TYPE_DWORD" }?.call == false)
    }
    run {
        val text = "gg.se"
        val r = at(text, EditorLanguage.GGLUA)
        expect("输入 gg.se 过滤候选", names(r).contains("searchNumber") && names(r).contains("searchAddress"), "${names(r).take(6)}")
        expect("只替换 se 段（保留 gg.）", r?.replaceStart == 3 && r?.replaceEnd == 5)
        expect("searchNumber 签名可用", r?.items?.firstOrNull { it.name == "searchNumber" }?.signature?.startsWith("gg.searchNumber") == true)
    }
    run {
        val r = at("pri", EditorLanguage.GGLUA)
        expect("输入 pri 补全 print", names(r).contains("print"), "${names(r)}")
        expect("print 为函数", r?.items?.firstOrNull { it.name == "print" }?.call == true)
    }
    expect("完整词 print 自动触发不弹窗", at("print", EditorLanguage.GGLUA) == null)
    expect("Ctrl+Space 手动触发保留完整词", names(at("print", EditorLanguage.GGLUA, manual = true)).contains("print"))
    expect("关键字 function", names(at("fun", EditorLanguage.GGLUA)).contains("function"))
    expect("关键字局部过滤 end", names(at("en", EditorLanguage.GGLUA)).contains("end"))
    run {
        val text = "string.fo"
        val r = at(text, EditorLanguage.GGLUA)
        expect("string.fo 补全 format", names(r).contains("format"), "${names(r)}")
        expect("成员补全替换区间", r?.replaceStart == 7 && r?.replaceEnd == 9)
    }
    run {
        val text = "gg.composeUi({composeType = \"Te"
        val r = at(text, EditorLanguage.GGLUA)
        expect("composeType 补全 Text", names(r).contains("Text"), "${names(r)}")
        expect("composeType 替换区间", r?.replaceStart == text.length - 2 && r?.replaceEnd == text.length)
    }
    run {
        val text = "local myVar = 1\nmyV"
        val r = at(text, EditorLanguage.GGLUA)
        val c = r?.items?.firstOrNull { it.name == "myVar" }
        expect("本文件变量 myVar 补全", c != null && !c.call, "${names(r)}")
        expect("本文件符号优先", r?.items?.firstOrNull()?.name == "myVar", "first=${r?.items?.firstOrNull()?.name}")
    }
    expect("空前缀自动不触发", at("", EditorLanguage.GGLUA) == null)
    expect("手动触发空前缀给全量候选", (at("", EditorLanguage.GGLUA, manual = true)?.items?.size ?: 0) > 20)

    println("== C / C++ ==")
    run {
        val text = "std::ve"
        val r = at(text, EditorLanguage.CPP)
        expect("C++ std::ve 补全 vector", names(r).contains("vector"), "${names(r)}")
        expect("std:: 补全只替换 ve", r?.replaceStart == 5 && r?.replaceEnd == 7)
        expect("std::vector 不追加括号", r?.items?.firstOrNull { it.name == "vector" }?.call == false)
        expect("std::cout 不追加括号", at("std::co", EditorLanguage.CPP)?.items?.firstOrNull { it.name == "cout" }?.call == false)
    }
    expect("C 模式没有 std:: 补全", at("std::ve", EditorLanguage.C) == null)
    expect("C 关键字 clas 不出现 class", !names(at("clas", EditorLanguage.C)).contains("class"), "${names(at("clas", EditorLanguage.C))}")
    expect("C++ 关键字 clas 出现 class", names(at("clas", EditorLanguage.CPP)).contains("class"))
    expect("C 标准库 strlen", names(at("str", EditorLanguage.C)).contains("strlen"))
    expect("C 标准库字段 NULL", names(at("NU", EditorLanguage.C)).contains("NULL"))
    run {
        val text = "int counter = 0;\nint c"
        val r = at(text, EditorLanguage.C)
        expect("C 本文件变量 counter", r?.items?.firstOrNull { it.name == "counter" }?.detail == "本文件变量", "${names(r).take(5)}")
    }
    run {
        val text = "#include <cstdio>\nint add(int a, int b) {\n    return a + b;\n}\nint main() {\n    ad"
        val r = at(text, EditorLanguage.CPP)
        val c = r?.items?.firstOrNull { it.name == "add" }
        expect("C++ 本文件函数 add", c != null && c.call, "${names(r).take(6)}")
    }

    println("== Python ==")
    expect("Python 关键字 def", names(at("de", EditorLanguage.PYTHON)).contains("def"))
    expect("Python 内置函数 print", names(at("pri", EditorLanguage.PYTHON)).contains("print"))
    run {
        val text = "import os\nos.pa"
        val r = at(text, EditorLanguage.PYTHON)
        expect("os.pa 补全 path", names(r).contains("path"), "${names(r)}")
        expect("替换区间保留 os.", r?.replaceStart == text.length - 2 && r?.replaceEnd == text.length)
    }
    run {
        val text = "def helper(x):\n    return x\nhelp"
        val r = at(text, EditorLanguage.PYTHON)
        val c = r?.items?.firstOrNull { it.name == "helper" }
        expect("Python 本文件 def", c != null && c.call, "${names(r).take(6)}")
    }
    expect("Python 对象方法 .append", names(at("items.ap", EditorLanguage.PYTHON)).contains("append"))

    println("== Java ==")
    expect("Java 关键字 class", names(at("clas", EditorLanguage.JAVA)).contains("class"))
    run {
        val r = at("System.out.pri", EditorLanguage.JAVA)
        expect("System.out.pri 补全 println", names(r).contains("println"), "${names(r)}")
    }
    run {
        val r = at("String s = \"\";\ns.sub", EditorLanguage.JAVA)
        expect("s.sub 补全 substring", names(r).contains("substring"), "${names(r)}")
    }
    run {
        val text = "public class Demo {\n    public static void main(String[] args) {\n        int total = 0;\n        tot"
        val r = at(text, EditorLanguage.JAVA)
        expect("Java 本文件变量 total", names(r).contains("total"), "${names(r).take(6)}")
        expect("Java 本文件类型 Demo", names(at("class Main {\n}\nMai", EditorLanguage.JAVA)).contains("Main"))
    }

    println("RESULT: passed=$passed failed=$failed")
    if (failed > 0) kotlin.system.exitProcess(1)
}