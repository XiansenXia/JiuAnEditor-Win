package com.miyoshi.editor.run

import com.miyoshi.editor.AppPaths
import com.miyoshi.editor.EditorLanguage
import com.miyoshi.editor.LanguageRunner
import java.io.File
import java.io.InputStream

/** 运行选项（替代 Android 版的 CppRunOptions） */
object CppRunOptions {
    @Volatile var multiFile: Boolean = false
    @Volatile var runArgs: String = ""
    /** 激活标签的磁盘路径（用于找同目录源文件 / 头文件 / 作为运行目录） */
    @Volatile var sourcePath: String? = null
}

/** 命令行参数解析：空格分隔，支持 "双引号" 与 '单引号' 包住含空格的参数（与 Android 版一致） */
fun splitArgsStatic(raw: String): List<String> {
    if (raw.isBlank()) return emptyList()
    val out = ArrayList<String>()
    val cur = StringBuilder()
    var quote = ' '
    var i = 0
    while (i < raw.length) {
        val c = raw[i]
        when {
            quote != ' ' -> {
                if (c == quote) quote = ' ' else cur.append(c)
            }
            c == '"' || c == '\'' -> quote = c
            c == ' ' || c == '\t' || c == '\n' -> {
                if (cur.isNotEmpty()) { out.add(cur.toString()); cur.clear() }
            }
            else -> cur.append(c)
        }
        i++
    }
    if (cur.isNotEmpty()) out.add(cur.toString())
    return out
}

/** 在 PATH / JAVA_HOME 里找可执行文件 */
object Executables {
    fun find(name: String): String? {
        val direct = File(name)
        if (direct.isAbsolute && direct.isFile) return direct.absolutePath
        val path = System.getenv("PATH") ?: return null
        val exts = listOf("", ".exe", ".bat", ".cmd", ".com")
        for (dir in path.split(File.pathSeparatorChar)) {
            if (dir.isBlank()) continue
            for (ext in exts) {
                val c = File(dir, name + ext)
                if (c.isFile) return c.absolutePath
            }
        }
        return null
    }

    fun javaTool(name: String): String? {
        val jh = System.getenv("JAVA_HOME")?.takeIf { it.isNotBlank() }
        if (jh != null) {
            for (n in listOf("$name.exe", name)) {
                val c = File(File(jh, "bin"), n)
                if (c.isFile) return c.absolutePath
            }
        }
        return find(name)
    }
}

/**
 * Windows 本地进程运行器基类：起子进程 → 按行泵出 stdout/stderr → 等退出码。
 * 与 Android 版不同：Android 走内置 clang（arm64）+ sh，Windows 直接调用本机工具链。
 */
abstract class WinProcessRunner : LanguageRunner {

    @Volatile protected var process: Process? = null

    @Volatile protected var cancelled = false

    override fun stop() {
        cancelled = true
        runCatching { process?.destroyForcibly() }
    }

    protected fun begin() {
        cancelled = false
        process = null
    }

    protected fun startWorker(tag: String, block: () -> Unit) {
        Thread({
            try {
                block()
            } catch (e: Throwable) {
                process = null
                onWorkerCrash(e)
            }
        }, tag).apply {
            isDaemon = true
            start()
        }
    }

    /** 子类在 run 里先保存 callback，崩溃时回吐错误 */
    @Volatile protected var lastCallback: LanguageRunner.Callback? = null

    private fun onWorkerCrash(e: Throwable) {
        val cb = lastCallback
        if (cb != null) {
            cb.onError("${e.javaClass.simpleName}: ${e.message.orEmpty()}")
            cb.onExit(if (cancelled) STOP_CODE else 1)
        }
    }

    /**
     * 同步执行子进程，stdout/stderr 按行喂给回调；返回退出码（被 stop 时返回 STOP_CODE）。
     */
    protected fun exec(
        cmd: List<String>,
        workDir: File?,
        callback: LanguageRunner.Callback,
        extraEnv: Map<String, String> = emptyMap()
    ): Int {
        if (cancelled) return STOP_CODE
        val pb = ProcessBuilder(cmd)
        if (workDir != null && workDir.isDirectory) pb.directory(workDir)
        if (extraEnv.isNotEmpty()) pb.environment().putAll(extraEnv)
        val p = pb.start()
        process = p
        if (cancelled) runCatching { p.destroyForcibly() }
        val outT = pump(p.inputStream) { callback.onOutput(it) }
        val errT = pump(p.errorStream) { callback.onError(it) }
        val code = p.waitFor()
        outT.join(2000)
        errT.join(2000)
        process = null
        return if (cancelled) STOP_CODE else code
    }

    /** 按行读取流（UTF-8；Windows 下由各运行器给子进程强制 UTF-8 输出） */
    private fun pump(stream: InputStream, sink: (String) -> Unit): Thread {
        val t = Thread {
            try {
                stream.bufferedReader(Charsets.UTF_8).use { r ->
                    val buf = StringBuilder()
                    val chunk = CharArray(1024)
                    while (true) {
                        val n = r.read(chunk)
                        if (n < 0) break
                        for (k in 0 until n) {
                            val ch = chunk[k]
                            if (ch == '\n') {
                                sink(buf.toString().trimEnd('\r'))
                                buf.setLength(0)
                            } else {
                                buf.append(ch)
                            }
                        }
                    }
                    if (buf.isNotEmpty()) sink(buf.toString().trimEnd('\r'))
                }
            } catch (_: Throwable) {
            }
        }
        t.isDaemon = true
        t.start()
        return t
    }

    /** 把当前编辑器正文落到临时目录（UTF-8 无 BOM），返回文件 */
    protected fun materialize(source: String, fileName: String, ext: String, subDir: String = "src"): File {
        val dir = File(AppPaths.runTmpDir, subDir).apply { mkdirs() }
        var name = fileName.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "main$ext" }
        if (!name.contains('.')) name = name + ext
        val f = File(dir, name)
        f.writeText(source.removePrefix("\uFEFF"), Charsets.UTF_8)
        return f
    }

    protected fun sanitizeBase(fileName: String, fallback: String = "main"): String =
        fileName.substringBeforeLast('.')
            .replace(Regex("[^A-Za-z0-9_\\u4e00-\\u9fa5]"), "_")
            .ifBlank { fallback }

    companion object {
        const val STOP_CODE = 130
    }
}

/** Python 运行器：优先 py 启动器，其次 python / python3 */
class WinPythonRunner : WinProcessRunner() {

    override val extensions = listOf("py")
    override val displayName = "Python（本机解释器）"

    override fun run(source: String, fileName: String, callback: LanguageRunner.Callback) {
        runAs(source, fileName, "PYTHON", callback)
    }

    override fun runAs(source: String, fileName: String, languageName: String, callback: LanguageRunner.Callback) {
        begin()
        lastCallback = callback
        startWorker("python-runner") {
            val py = Executables.find("py") ?: Executables.find("python") ?: Executables.find("python3")
            if (py == null) {
                callback.onError("[执行] 未找到 Python 解释器：请安装 Python 3 并勾选 Add to PATH，然后重新运行。")
                callback.onExit(1)
                return@startWorker
            }
            val file = materialize(source, fileName, ".py", "python")
            val cmd = if (File(py).nameWithoutExtension.equals("py", ignoreCase = true))
                listOf(py, "-3", "-u", file.absolutePath)
            else listOf(py, "-u", file.absolutePath)
            val code = exec(cmd, file.parentFile, callback, mapOf("PYTHONIOENCODING" to "utf-8", "PYTHONUTF8" to "1"))
            callback.onExit(code)
        }
    }
}

/** Java 运行器：javac 编译到临时目录 → java 运行（类名取文件名，public class 需与文件名同名） */
class WinJavaRunner : WinProcessRunner() {

    override val extensions = listOf("java")
    override val displayName = "Java（本机 javac / java）"

    override fun run(source: String, fileName: String, callback: LanguageRunner.Callback) {
        runAs(source, fileName, "JAVA", callback)
    }

    override fun runAs(source: String, fileName: String, languageName: String, callback: LanguageRunner.Callback) {
        begin()
        lastCallback = callback
        startWorker("java-runner") {
            val javac = Executables.javaTool("javac")
            val java = Executables.javaTool("java")
            if (javac == null || java == null) {
                callback.onError("[执行] 未找到 JDK（javac / java）：请安装 JDK 17+ 并把 bin 加入 PATH 或设置 JAVA_HOME。")
                callback.onExit(1)
                return@startWorker
            }
            val file = materialize(source, fileName, ".java", "java")
            val outDir = File(AppPaths.runTmpDir, "java-out").apply { runCatching { deleteRecursively() }; mkdirs() }
            val rc = exec(
                listOf(javac, "-encoding", "UTF-8", "-d", outDir.absolutePath, file.absolutePath),
                file.parentFile, callback
            )
            if (rc != 0) {
                callback.onExit(rc)
                return@startWorker
            }
            val className = file.nameWithoutExtension
            val cmd = listOf(
                java,
                "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
                "-cp", outDir.absolutePath, className
            ) + splitArgsStatic(CppRunOptions.runArgs)
            val code = exec(cmd, file.parentFile, callback)
            callback.onExit(code)
        }
    }
}

/**
 * C / C++ 运行器：调用本机 gcc/g++（或 clang/clang++）编译到临时 exe 再运行。
 * Android 版用内置 arm64 clang；Windows 版改为探测 PATH 上的本机编译器。
 */
class WinCppRunner : WinProcessRunner() {

    override val extensions = listOf("c", "cpp", "cc", "cxx", "c++", "h", "hh", "hpp", "hxx", "ipp", "inl")
    override val displayName = "C/C++（本机 gcc / clang）"

    override fun run(source: String, fileName: String, callback: LanguageRunner.Callback) {
        runAs(source, fileName, "CPP", callback)
    }

    override fun runAs(source: String, fileName: String, languageName: String, callback: LanguageRunner.Callback) {
        begin()
        lastCallback = callback
        startWorker("cpp-runner") {
            val isC = languageName == "C"
            val compiler = if (isC) {
                Executables.find("gcc") ?: Executables.find("clang")
            } else {
                Executables.find("g++") ?: Executables.find("clang++")
            }
            if (compiler == null) {
                callback.onError(
                    "[编译] 未找到 C/C++ 编译器（" + (if (isC) "gcc/clang" else "g++/clang++") + "）。" +
                        "请安装 MinGW-w64（或 w64devkit / LLVM）并把 bin 目录加入 PATH 后重试。"
                )
                callback.onExit(1)
                return@startWorker
            }
            // 源码落在独立构建目录；同目录真实源码（多文件编译/头文件）也一并带上
            val buildDir = File(AppPaths.runTmpDir, "cpp_" + sanitizeBase(fileName)).apply { mkdirs() }
            val srcFile = materialize(source, fileName, if (isC) ".c" else ".cpp", "cpp_" + sanitizeBase(fileName))
            val srcs = ArrayList<File>()
            srcs.add(srcFile)

            val realPath = CppRunOptions.sourcePath?.let { File(it) }
            val realDir = realPath?.parentFile?.takeIf { it.isDirectory }
            if (CppRunOptions.multiFile && realDir != null) {
                val exts = if (isC) setOf("c") else setOf("cpp", "cc", "cxx", "c++")
                realDir.listFiles()?.filter { it.isFile && it.extension.lowercase() in exts }
                    ?.sortedBy { it.name }?.forEach { sibling ->
                        if (sibling.name != srcFile.name) {
                            val copy = File(buildDir, sibling.name)
                            runCatching { sibling.copyTo(copy, overwrite = true); srcs.add(copy) }
                        }
                    }
            }

            val base = sanitizeBase(fileName)
            val outExe = File(buildDir, base + ".exe")
            runCatching { outExe.delete() }

            val cmd = ArrayList<String>()
            cmd.add(compiler)
            cmd.addAll(listOf("-O0", "-fdiagnostics-color=never"))
            cmd.addAll(listOf("-o", outExe.absolutePath))
            srcs.forEach { cmd.add(it.absolutePath) }
            if (realDir != null) cmd.add("-I" + realDir.absolutePath)

            val rc = exec(cmd, buildDir, callback, mapOf("LC_ALL" to "C.UTF-8"))
            if (rc != 0 || !outExe.isFile) {
                callback.onExit(if (rc != 0) rc else 1)
                return@startWorker
            }
            val args = splitArgsStatic(CppRunOptions.runArgs)
            val runCode = exec(listOf(outExe.absolutePath) + args, realDir ?: buildDir, callback)
            callback.onExit(runCode)
        }
    }
}

/** 按语言取运行器（与 Android 版 LanguageRunners 对应） */
object WinRunners {
    private val lua = LuaRunner()
    private val python = WinPythonRunner()
    private val java = WinJavaRunner()
    private val cpp = WinCppRunner()

    fun forLanguage(language: EditorLanguage): LanguageRunner? = when (language) {
        EditorLanguage.GGLUA -> lua
        EditorLanguage.PYTHON -> python
        EditorLanguage.JAVA -> java
        EditorLanguage.C, EditorLanguage.CPP -> cpp
    }
}