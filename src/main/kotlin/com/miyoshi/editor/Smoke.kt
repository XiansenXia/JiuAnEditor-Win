package com.miyoshi.editor

import com.miyoshi.editor.format.LanguageFormatter
import com.miyoshi.editor.run.WinRunners
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 冒烟自检（开发用）：gradle smoke
 * 逐个验证格式化器与各语言运行器（不启动界面）。
 */
fun main() {
    for (lang in listOf("GGLUA", "C", "CPP", "PYTHON", "JAVA")) {
        val f = LanguageFormatter.of(lang)!!
        val src = when (lang) {
            "PYTHON" -> "def f(x):\n  if x:\n    return 1\n  return 0"
            "JAVA" -> "class A{public static void main(String[] a){int x=1+2;System.out.println(x);}}"
            "C" -> "int main(){int a=1;if(a){return 0;}}"
            "CPP" -> "#include <iostream>\nint main(){std::cout<<\"hi\";return 0;}"
            else -> "local a=1\nif a>0 then\nprint( 'hi' )\nend"
        }
        val out = runCatching { f.format(src) }
        println("[formatter $lang] " + (if (out.isSuccess) "OK, ${out.getOrThrow().length} chars" else "FAIL: ${out.exceptionOrNull()?.message}"))
    }

    runCase("LUA", "GGLUA", "t.lua", "local s=0\nfor i=1,10 do s=s+i end\nprint('lua sum', s)\nprint('中文测试')")
    runCase("LUA-gg", "GGLUA", "t2.lua", "gg.toast('x')")
    runCase("PYTHON", "PYTHON", "t.py", "import sys\nprint('py hello', sys.version.split()[0])\nprint('中文', sum(range(11)))")
    runCase(
        "JAVA", "JAVA", "Hello.java",
        "public class Hello {\n    public static void main(String[] args) {\n        System.out.println(\"java hello 中文 \" + (1 + 2));\n    }\n}"
    )
    runCase("CPP", "CPP", "t.cpp", "#include <cstdio>\nint main(){printf(\"cpp hi\\n\");return 0;}")
    println("SMOKE DONE")
    Thread.sleep(400)
}

fun runCase(tag: String, lang: String, name: String, src: String) {
    val latch = CountDownLatch(1)
    println("=== $tag: $name")
    WinRunners.forLanguage(EditorLanguage.fromName(lang))!!.runAs(src, name, lang, object : LanguageRunner.Callback {
        override fun onOutput(text: String) { println("  out: $text") }
        override fun onError(text: String) { println("  err: $text") }
        override fun onExit(exitCode: Int) { println("  exit: $exitCode"); latch.countDown() }
    })
    if (!latch.await(90, TimeUnit.SECONDS)) println("  TIMEOUT")
}