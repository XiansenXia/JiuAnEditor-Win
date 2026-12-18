package com.miyoshi.editor.run

import com.miyoshi.editor.LanguageRunner
import com.miyoshi.editor.doc.ApiDocStore
import org.luaj.vm2.Globals
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.DebugLib
import org.luaj.vm2.lib.VarArgFunction
import org.luaj.vm2.lib.jse.JsePlatform

/**
 * 内置 Lua 运行器：LuaJ 3.0.1（纯 Java 实现的 Lua 5.2）。
 *
 * 为什么不用设备上的 lua 可执行文件：
 *   本机与用户手机都没有稳定的 lua 命令（Termux 源还坏着），
 *   而 LuaJ 是 jar 依赖，离线即可打包，也不要求 root。
 *
 * 能力边界（如实告知用户，不假装跑通）：
 *   - 纯 Lua 逻辑（变量、表、函数、字符串/数学库、协程）全部可执行；
 *   - `gg.*` 是 GameGuardian 注入的 API，本地没有，调用时给出明确报错并终止脚本；
 *   - 不加载 LuajavaLib，脚本无法反射调用 Android/Java 类。
 */
class LuaRunner : LanguageRunner {

    override val extensions = listOf("lua", "gglua")

    override val displayName = "Lua 解释器（LuaJ 5.2 · 本地）"

    @Volatile
    private var cancelled = false

    @Volatile
    private var worker: Thread? = null

    override fun run(source: String, fileName: String, callback: LanguageRunner.Callback) {
        cancelled = false
        // Windows 记事本等编辑器保存的文件可能带 UTF-8 BOM，LuaJ 会报 "unexpected symbol 239"
        val chunkSource = source.removePrefix("\uFEFF")
        val sink = Sink(callback)
        val thread = Thread({
            try {
                val globals = createGlobals(sink)
                val chunk = globals.load(chunkSource, "@$fileName")
                chunk.call()
                sink.flush()
                callback.onExit(0)
            } catch (e: LuaError) {
                sink.flush()
                if (cancelled) {
                    callback.onExit(STOP_CODE)
                } else {
                    callback.onError(formatLuaError(e))
                    callback.onExit(1)
                }
            } catch (e: Throwable) {
                sink.flush()
                if (cancelled) {
                    callback.onExit(STOP_CODE)
                } else {
                    callback.onError("${e.javaClass.simpleName}: ${e.message.orEmpty()}")
                    callback.onExit(1)
                }
            } finally {
                worker = null
            }
        }, "lua-runner")
        thread.isDaemon = true
        worker = thread
        thread.start()
    }

    /**
     * LuaJ 没法安全地强制中止解释器（强杀线程会破坏 JVM 状态），
     * 所以停止靠 [cancelled] 标记：下一次 print/io.write 时立刻抛出并退出。
     * 完全没有输出的死循环（while true do end）停不下来，界面上会如实提示。
     */
    override fun stop() {
        cancelled = true
        worker?.interrupt()
    }

    private fun createGlobals(sink: Sink): Globals {
        // 必须用 JsePlatform.standardGlobals()：裸 Globals() 没有安装 LuaC 编译器，
        // globals.load(source) 会直接报 "No compiler."（上一版就是这么挂的）。
        // standardGlobals 已包含 BaseLib/PackageLib/TableLib/StringLib/CoroutineLib/
        // MathLib/Bit32Lib/JseIoLib/JseOsLib + LoadState + LuaC。
        val g = JsePlatform.standardGlobals()
        g.load(DebugLib())

        // print：Lua 语义是多个参数用 \t 连接、行尾换行
        g.set("print", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                checkCancelled()
                val sb = StringBuilder()
                for (i in 1..args.narg()) {
                    if (i > 1) sb.append('\t')
                    sb.append(args.arg(i).tojstring())
                }
                sb.append('\n')
                sink.write(sb.toString())
                return LuaValue.NONE
            }
        })

        // io.write 不换行，先进缓冲，遇到 \n 才输出整行
        g.get("io").set("write", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                checkCancelled()
                val sb = StringBuilder()
                for (i in 1..args.narg()) sb.append(args.arg(i).tojstring())
                sink.write(sb.toString())
                return LuaValue.NONE
            }
        })

        installGgStub(g)
        return g
    }

    /**
     * gg.* 全部注册成「会报错」的空实现，报错信息直接说明需要 GameGuardian 环境。
     * 名字取自接口文档表（api_docs/gg_api.json），不涉及任何 GameGuardian 实现逻辑。
     */
    private fun installGgStub(g: Globals) {
        val gg = LuaTable()
        ApiDocStore.builtin.map { it.name }
            .distinct()
            .forEach { name ->
                gg.set(name, object : VarArgFunction() {
                    override fun invoke(args: Varargs): Varargs =
                        throw LuaError(
                            "gg.$name 属于 GameGuardian 注入的 API，本地 Lua 解释器没有该环境。" +
                                "纯 Lua 逻辑可以正常运行，需要 gg.* 的脚本请在 GameGuardian 内执行。"
                        )
                })
            }
        g.set("gg", gg)
    }

    private fun checkCancelled() {
        if (cancelled) throw LuaError("脚本已停止")
    }

    private fun formatLuaError(e: LuaError): String {
        val msg = e.message ?: "Lua 运行时错误"
        // LuaJ 的 message 已带 "chunk:line: ..." 前缀，直接透出即可
        return msg.lines().firstOrNull().orEmpty().ifBlank { "Lua 运行时错误" }
    }

    /** 把脚本输出按行切给界面，避免 io.write 拼出半行 */
    private class Sink(private val callback: LanguageRunner.Callback) {
        private val buffer = StringBuilder()

        fun write(text: String) {
            buffer.append(text)
            while (true) {
                val idx = buffer.indexOf("\n")
                if (idx < 0) break
                callback.onOutput(buffer.substring(0, idx))
                buffer.delete(0, idx + 1)
            }
        }

        fun flush() {
            if (buffer.isNotEmpty()) {
                callback.onOutput(buffer.toString())
                buffer.setLength(0)
            }
        }
    }

    companion object {
        /** 被用户停止时的退出码，与 shell 的 SIGTERM 约定一致 */
        const val STOP_CODE = 130
    }
}
