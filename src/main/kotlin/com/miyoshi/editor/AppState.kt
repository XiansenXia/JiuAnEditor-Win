package com.miyoshi.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.miyoshi.editor.doc.ApiDocStore
import com.miyoshi.editor.format.FormatterException
import com.miyoshi.editor.format.LanguageFormatter
import com.miyoshi.editor.run.CppRunOptions
import com.miyoshi.editor.run.WinRunners
import com.miyoshi.editor.ui.EditorThemes
import com.miyoshi.editor.ui.findMatches
import com.miyoshi.editor.ui.lineColOf
import com.miyoshi.editor.ui.offsetOfLine
import java.io.File
import javax.swing.SwingUtilities

/** 一行输出；isError 决定颜色（stderr 用醒目色，不混在正常输出里） */
data class OutputLine(val text: String, val isError: Boolean = false)

/** 撤销栈快照 */
data class EditSnapshot(val text: String, val start: Int, val end: Int)

/** 一个编辑器标签（对应 Android 版 EditorTab + Sora 控制器合并） */
class TabState(
    val id: Long,
    path: String?,
    fileName: String,
    language: EditorLanguage,
    initialText: String
) {
    var path by mutableStateOf(path)
    var fileName by mutableStateOf(fileName)
    var language by mutableStateOf(language)
    var text by mutableStateOf(initialText)
    /** 上次保存 / 加载时的正文；与 [text] 不同即为未保存 */
    var savedText by mutableStateOf(initialText)
    var selStart by mutableStateOf(initialText.length)
    var selEnd by mutableStateOf(initialText.length)

    val dirty: Boolean get() = text != savedText
    val untitled: Boolean get() = path == null

    /** 最近一次正文修改时间（自动保存防抖用） */
    @Volatile var lastEditAtMs: Long = 0L
    /** 中文输入法正在合成拼音时暂不写盘，避免半成品拼音进文件 */
    @Volatile var imeComposing: Boolean = false
    /** 上次自动保存失败提示时间（限流，避免每次重试都弹错） */
    @Volatile var autoSaveErrorAt: Long = 0L

    private val undoStack = ArrayDeque<EditSnapshot>()
    private val redoStack = ArrayDeque<EditSnapshot>()
    private var lastEditAt = 0L

    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    private fun refresh() {
        canUndo = undoStack.isNotEmpty()
        canRedo = redoStack.isNotEmpty()
    }

    /** 记录一次编辑前的现场（600ms 内的连续输入合并为一步撤销） */
    fun recordEdit(oldText: String, oldSel: TextRange) {
        val now = System.currentTimeMillis()
        if (undoStack.isEmpty() || now - lastEditAt > 600L) {
            undoStack.addLast(EditSnapshot(oldText, oldSel.start, oldSel.end))
            while (undoStack.size > 200) undoStack.removeFirst()
        }
        lastEditAt = now
        redoStack.clear()
        refresh()
    }

    fun undo(curText: String, curStart: Int, curEnd: Int): EditSnapshot? {
        val s = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(EditSnapshot(curText, curStart, curEnd))
        lastEditAt = 0L
        refresh()
        return s
    }

    fun redo(curText: String, curStart: Int, curEnd: Int): EditSnapshot? {
        val s = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(EditSnapshot(curText, curStart, curEnd))
        lastEditAt = 0L
        refresh()
        return s
    }
}

/** 自动补全浮层状态（列表 + 当前选中 + 替换区间） */
data class CompletionPopupState(
    val items: List<CompletionCandidate>,
    val selected: Int = 0,
    val replaceStart: Int = 0,
    val replaceEnd: Int = 0
)

/**
 * 桌面版全局状态（对应 Android 版 EditorViewModel + 各 Store）。
 * 所有可变 UI 状态都集中在这里，Composable 直接读取即可触发重组。
 */
class AppState {

    // ================= 设置 =================
    var fontSizeSp by mutableStateOf(14)
    var themeId by mutableStateOf(EditorThemes.DEFAULT_ID)
    var customTheme by mutableStateOf(EditorThemes.DEFAULT_CUSTOM)
    var showLineNumbers by mutableStateOf(true)
    var wordWrap by mutableStateOf(false)
    var autocompleteEnabled by mutableStateOf(true)
    var autoSaveEnabled by mutableStateOf(true)
    var autoSaveIntervalMs by mutableStateOf(1000L)
    /** 全局液态动效开关（菜单液态生长、按钮弹性缩放、光晕/流光等） */
    var liquidMotionEnabled by mutableStateOf(true)
    /** 最近一次自动保存命中的标签与时间（状态栏提示用） */
    var lastAutoSaveTabId by mutableStateOf(-1L)
    var lastAutoSaveTime by mutableStateOf("")
    val autoSaveIntervalLabel: String
        get() = AUTO_SAVE_INTERVALS.firstOrNull { it.first == autoSaveIntervalMs }?.second ?: "1 秒"
    private val autoSaveTimeFmt = java.text.SimpleDateFormat("HH:mm:ss")
    var showSymbolBar by mutableStateOf(false)
    var symbols by mutableStateOf(DEFAULT_SYMBOLS)
    var multiFileCompile by mutableStateOf(false)
    var runArgs by mutableStateOf("")
    var sidebarOpen by mutableStateOf(true)
    var lastWorkspace by mutableStateOf("")

    val palette get() = EditorThemes.of(themeId, customTheme)

    // ================= 标签 =================
    val tabs = mutableStateListOf<TabState>()
    var activeId by mutableStateOf(-1L)
    val active: TabState? get() = tabs.firstOrNull { it.id == activeId }
    var fieldValue by mutableStateOf(TextFieldValue(""))
    private var nextTabId = 1L

    // ================= 输出面板 =================
    val output = mutableStateListOf<OutputLine>()
    var showOutput by mutableStateOf(false)
    var isRunning by mutableStateOf(false)
    var outputPanelHeight by mutableStateOf(180f) // dp

    // ================= 搜索替换 =================
    var searchOpen by mutableStateOf(false)
    var searchQuery by mutableStateOf("")
    var replaceQuery by mutableStateOf("")
    var searchRegex by mutableStateOf(false)
    var searchCaseInsensitive by mutableStateOf(true)
    var searchWholeWord by mutableStateOf(false)
    var searchMatches by mutableStateOf<List<IntRange>>(emptyList())
    var searchIndex by mutableStateOf(-1)
    var searchError by mutableStateOf<String?>(null)

    // ================= 工作区 / 资源管理器 =================
    var workspaceRoot by mutableStateOf(AppPaths.defaultWorkspace)
    val expandedDirs = mutableStateMapOf<String, Boolean>()
    var treeVersion by mutableStateOf(0)
    /** 资源管理器里选中的目录（新建文件默认落在这里），null 表示工作区根 */
    var selectedDir by mutableStateOf<String?>(null)

    // ================= 最近打开 =================
    val recentFiles = mutableStateListOf<String>()

    // ================= 轻提示 =================
    var toastText by mutableStateOf<String?>(null)
    var toastError by mutableStateOf(false)
    var toastSeq by mutableStateOf(0)

    // ================= 光标滚动请求 =================
    var scrollTick by mutableStateOf(0)
    var scrollTargetOffset by mutableStateOf(0)

    // ================= 代码自动补全 =================
    var completion by mutableStateOf<CompletionPopupState?>(null)

    // ================= 运行 =================
    private var activeRunner: LanguageRunner? = null

    // ================= 启动初始化 =================

    fun init() {
        ApiDocStore.init()
        val s = LocalStore.loadSettings()
        applySettings(s)
        recentFiles.clear()
        recentFiles.addAll(LocalStore.loadRecent())

        // 工作区：上次打开的目录存在就沿用，否则默认「文档\你的代码」
        val savedRoot = s.lastWorkspace.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.isDirectory }
        workspaceRoot = savedRoot ?: AppPaths.defaultWorkspace
        ensureWorkspace(workspaceRoot)

        // 恢复会话
        val session = LocalStore.loadSession()
        var restoredActiveId = -1L
        if (session != null) {
            session.tabs.forEachIndexed { index, st ->
                if (st.path != null) {
                    val f = File(st.path)
                    if (f.isFile) {
                        val text = runCatching { f.readText(Charsets.UTF_8).removePrefix("\uFEFF") }.getOrNull() ?: return@forEachIndexed
                        val tab = TabState(nextTabId++, f.absolutePath, f.name, EditorLanguage.fromExt(f.extension), text)
                        tabs.add(tab)
                        if (index == session.activeIndex) restoredActiveId = tab.id
                    }
                } else {
                    val tab = TabState(nextTabId++, null, st.fileName, EditorLanguage.fromName(st.language), st.content)
                    tabs.add(tab)
                    if (index == session.activeIndex) restoredActiveId = tab.id
                }
            }
        }
        if (tabs.isEmpty()) {
            val first = File(workspaceRoot, AppPaths.FIRST_FILE)
            if (!first.isFile) runCatching { first.writeText(AppPaths.TEMPLATE, Charsets.UTF_8) }
            if (first.isFile) {
                val text = runCatching { first.readText(Charsets.UTF_8).removePrefix("\uFEFF") }.getOrDefault(AppPaths.TEMPLATE)
                val tab = TabState(nextTabId++, first.absolutePath, first.name, EditorLanguage.GGLUA, text)
                tabs.add(tab)
                restoredActiveId = tab.id
            }
        }
        if (tabs.isNotEmpty()) {
            selectTab(tabs.firstOrNull { it.id == restoredActiveId }?.id ?: tabs.first().id)
        }
        appendOutput("[久安编辑器] Windows 版 0.5.120-win · Compose Desktop")
        appendOutput("[工作区] ${workspaceRoot.absolutePath}")
    }

    // ================= 设置持久化 =================

    fun applySettings(s: EditorSettings) {
        fontSizeSp = s.fontSizeSp
        themeId = s.themeId
        customTheme = s.customTheme
        showLineNumbers = s.showLineNumbers
        wordWrap = s.wordWrap
        autocompleteEnabled = s.autocompleteEnabled
        autoSaveEnabled = s.autoSaveEnabled
        autoSaveIntervalMs = normalizeAutoSaveInterval(s.autoSaveIntervalMs)
        liquidMotionEnabled = s.liquidMotionEnabled
        showSymbolBar = s.showSymbolBar
        symbols = s.symbols
        multiFileCompile = s.multiFileCompile
        runArgs = s.runArgs
        sidebarOpen = s.sidebarOpen
        lastWorkspace = s.lastWorkspace
    }

    fun settingsSnapshot(): EditorSettings = EditorSettings(
        language = active?.language?.name ?: EditorLanguage.GGLUA.name,
        fontSizeSp = fontSizeSp,
        themeId = themeId,
        customTheme = customTheme,
        showLineNumbers = showLineNumbers,
        wordWrap = wordWrap,
        autocompleteEnabled = autocompleteEnabled,
        autoSaveEnabled = autoSaveEnabled,
        autoSaveIntervalMs = autoSaveIntervalMs,
        liquidMotionEnabled = liquidMotionEnabled,
        showSymbolBar = showSymbolBar,
        symbols = symbols,
        multiFileCompile = multiFileCompile,
        runArgs = runArgs,
        sidebarOpen = sidebarOpen,
        lastWorkspace = lastWorkspace
    )

    fun persistSettings() {
        LocalStore.saveSettings(settingsSnapshot())
    }

    /** 设置类状态变更：改完立即落盘 */
    fun updateSetting(block: AppState.() -> Unit) {
        block()
        persistSettings()
    }

    // ================= 轻提示 =================

    fun toast(msg: String, error: Boolean = false) {
        toastText = msg
        toastError = error
        toastSeq++
    }

    // ================= 输出面板 =================

    fun appendOutput(line: String, isError: Boolean = false) {
        runOnUi {
            output.add(OutputLine(line, isError))
            while (output.size > 2000) output.removeAt(0)
        }
    }

    fun clearOutput() {
        output.clear()
    }

    fun runOnUi(block: () -> Unit) {
        if (SwingUtilities.isEventDispatchThread()) block() else SwingUtilities.invokeLater(block)
    }

    // ================= 标签管理 =================

    val MAX_TABS = 16

    fun selectTab(id: Long) {
        val tab = tabs.firstOrNull { it.id == id } ?: return
        dismissCompletion()
        activeId = id
        val t = tab.text
        val s = tab.selStart.coerceIn(0, t.length)
        val e = tab.selEnd.coerceIn(0, t.length)
        fieldValue = TextFieldValue(t, TextRange(s, e))
        recomputeSearch(resetIndex = true)
    }

    fun newTab(
        fileName: String = "未命名." + (active?.language?.ext ?: "lua"),
        language: EditorLanguage? = null,
        content: String = ""
    ): TabState? {
        if (tabs.size >= MAX_TABS) {
            toast("最多同时打开 $MAX_TABS 个文件", true)
            return null
        }
        val lang = language ?: EditorLanguage.fromExt(fileName.substringAfterLast('.', "lua"))
        val tab = TabState(nextTabId++, null, fileName, lang, content)
        tabs.add(tab)
        selectTab(tab.id)
        appendOutput("[新建] $fileName")
        saveSession()
        return tab
    }

    fun isSameFile(a: String, b: File): Boolean = runCatching {
        File(a).canonicalPath == b.canonicalPath
    }.getOrElse { File(a).absolutePath == b.absolutePath }

    /** 打开磁盘文件：已打开则切换过去；未打开则新建标签 */
    fun openFile(file: File, selectLine: Int? = null): Boolean {
        val target = runCatching { file.canonicalFile }.getOrDefault(file.absoluteFile)
        tabs.firstOrNull { it.path != null && isSameFile(it.path!!, target) }?.let {
            selectTab(it.id)
            if (selectLine != null) gotoLine(selectLine)
            return true
        }
        if (tabs.size >= MAX_TABS) {
            toast("最多同时打开 $MAX_TABS 个文件", true)
            return false
        }
        val text = runCatching { target.readText(Charsets.UTF_8) }.getOrNull()
            ?: runCatching { target.readText() }.getOrNull()
        if (text == null) {
            toast("读取失败：${target.absolutePath}", true)
            appendOutput("[打开] 读取失败：${target.absolutePath}", true)
            return false
        }
        val clean = text.removePrefix("\uFEFF")
        val tab = TabState(nextTabId++, target.absolutePath, target.name, EditorLanguage.fromExt(target.extension), clean)
        tabs.add(tab)
        selectTab(tab.id)
        addRecent(target.absolutePath)
        appendOutput("[打开] ${target.name}（${clean.length} 字符）")
        saveSession()
        if (selectLine != null) gotoLine(selectLine)
        return true
    }

    fun closeTab(id: Long) {
        val idx = tabs.indexOfFirst { it.id == id }
        if (idx < 0) return
        tabs.removeAt(idx)
        if (activeId == id) {
            val next = tabs.getOrNull(idx.coerceAtMost(tabs.size - 1)) ?: tabs.lastOrNull()
            if (next != null) {
                selectTab(next.id)
            } else {
                activeId = -1L
                fieldValue = TextFieldValue("")
                dismissCompletion()
            }
        }
        saveSession()
    }

    // ================= 保存 / 另存为 =================

    fun saveTabTo(tab: TabState, target: File): Boolean {
        return runCatching {
            target.parentFile?.mkdirs()
            target.writeText(tab.text, Charsets.UTF_8)
            val abs = runCatching { target.canonicalPath }.getOrDefault(target.absolutePath)
            val firstSave = tab.path == null
            tab.path = abs
            tab.fileName = target.name
            tab.savedText = tab.text
            tab.autoSaveErrorAt = 0L
            if (lastAutoSaveTabId == tab.id) {
                lastAutoSaveTabId = -1L
                lastAutoSaveTime = ""
            }
            tab.language = EditorLanguage.fromExt(target.extension)
            addRecent(abs)
            appendOutput("[保存] ${tab.fileName}（${tab.text.length} 字符）")
            toast("已保存 ${tab.fileName}")
            saveSession()
            if (firstSave) refreshTree()
            true
        }.getOrElse { e ->
            toast("保存失败：${e.message}", true)
            appendOutput("[保存] 写入失败：${e.message}", true)
            false
        }
    }

    // ================= 自动保存 =================

    /** 静默写盘并更新保存基线；失败时限流提示并保持未保存状态等待下次重试 */
    private fun writeTabQuietly(tab: TabState, now: Long): Boolean {
        val path = tab.path ?: return false
        val text = tab.text
        return runCatching {
            val f = File(path)
            f.parentFile?.mkdirs()
            f.writeText(text, Charsets.UTF_8)
            tab.savedText = text
            tab.autoSaveErrorAt = 0L
            lastAutoSaveTabId = tab.id
            lastAutoSaveTime = autoSaveTimeFmt.format(java.util.Date(now))
            true
        }.getOrElse { e ->
            if (now - tab.autoSaveErrorAt > 5000L) {
                tab.autoSaveErrorAt = now
                toast("自动保存失败：${e.message ?: e.javaClass.simpleName}", true)
                appendOutput("[自动保存] ${tab.fileName} 写入失败：${e.message}", true)
            }
            false
        }
    }

    /**
     * 定时检查：对「有磁盘路径、未保存、非输入法合成中、停止输入超过间隔」的标签自动写盘。
     * 未命名标签不落盘，内容仍由会话快照（session.json）每 5 秒保存。
     */
    fun autoSaveTick() {
        if (!autoSaveEnabled) return
        val now = System.currentTimeMillis()
        val interval = normalizeAutoSaveInterval(autoSaveIntervalMs)
        for (tab in tabs) {
            if (!tab.dirty || tab.path == null) continue
            if (tab.imeComposing) continue
            if (tab.lastEditAtMs <= 0L) continue
            if (now - tab.lastEditAtMs < interval) continue
            // 无论成功失败都重置计时：成功后 dirty 变 false；失败则等下一个间隔再重试
            tab.lastEditAtMs = now
            writeTabQuietly(tab, now)
        }
    }

    /** 关闭窗口前立即写盘所有待保存的真实文件（仅在自动保存开启时生效） */
    fun flushAutoSaveNow() {
        if (!autoSaveEnabled) return
        val now = System.currentTimeMillis()
        for (tab in tabs) {
            if (tab.dirty && tab.path != null && !tab.imeComposing) {
                tab.lastEditAtMs = now
                writeTabQuietly(tab, now)
            }
        }
    }

    // ================= 编辑 =================

    private fun clampText(v: TextFieldValue, len: Int): TextFieldValue {
        val s = v.selection.start.coerceIn(0, len)
        val e = v.selection.end.coerceIn(0, len)
        return if (s == v.selection.start && e == v.selection.end) v else TextFieldValue(v.text, TextRange(s, e))
    }

    /** BasicTextField 回调入口：同步到标签、记录撤销、回车自动缩进、刷新搜索、自动补全 */
    fun onEditorValueChange(v: TextFieldValue) {
        val tab = active ?: return
        val old = fieldValue
        var newValue = v
        val now = System.currentTimeMillis()
        val wasComposing = tab.imeComposing
        tab.imeComposing = newValue.composition != null
        if (v.text != old.text) {
            // 回车自动缩进：复制上一行前导空白
            val pos = old.selection.start
            val insertedNewline = v.text.length == old.text.length + 1 &&
                old.selection.collapsed && v.selection.collapsed &&
                pos in 0..old.text.length && v.text.getOrNull(pos) == '\n' &&
                v.selection.start == pos + 1
            if (insertedNewline && pos > 0) {
                val lineStart = old.text.lastIndexOf('\n', pos - 1) + 1
                val indent = old.text.substring(lineStart, pos).takeWhile { it == ' ' || it == '\t' }
                if (indent.isNotEmpty()) {
                    val newText = old.text.substring(0, pos) + "\n" + indent + old.text.substring(pos)
                    newValue = TextFieldValue(newText, TextRange(pos + 1 + indent.length))
                }
            }
            tab.recordEdit(old.text, old.selection)
            tab.text = newValue.text
            tab.lastEditAtMs = now
        } else if (wasComposing && !tab.imeComposing) {
            // 输入法合成结束但正文未变化：重新起算自动保存防抖
            tab.lastEditAtMs = now
        }
        tab.selStart = newValue.selection.start
        tab.selEnd = newValue.selection.end
        fieldValue = newValue
        if (newValue.text != old.text) {
            recomputeSearch(resetIndex = false)
            if (newValue.selection.collapsed) refreshCompletion(auto = true) else dismissCompletion()
        } else if (newValue.selection != old.selection) {
            // 只是移动光标 / 点击选区：关闭补全列表
            dismissCompletion()
        }
    }

    // ================= 自动补全 =================

    fun dismissCompletion() {
        if (completion != null) completion = null
    }

    /** 根据光标上下文刷新补全列表；manual = true 为 Ctrl+Space / 菜单手动触发 */
    fun refreshCompletion(auto: Boolean, manual: Boolean = false) {
        val tab = active
        val cur = fieldValue
        if (tab == null || !cur.selection.collapsed || (!manual && !autocompleteEnabled)) {
            dismissCompletion()
            return
        }
        val result = CompletionEngine.complete(cur.text, cur.selection.start, tab.language, manual)
        if (result == null || result.items.isEmpty()) {
            dismissCompletion()
            return
        }
        completion = CompletionPopupState(result.items, 0, result.replaceStart, result.replaceEnd)
    }

    fun triggerCompletion() {
        refreshCompletion(auto = false, manual = true)
    }

    fun moveCompletion(delta: Int) {
        val c = completion ?: return
        val n = c.items.size
        if (n <= 0) return
        val next = ((c.selected + delta) % n + n) % n
        if (next != c.selected) completion = c.copy(selected = next)
    }

    fun selectCompletion(index: Int) {
        val c = completion ?: return
        if (index in c.items.indices && index != c.selected) completion = c.copy(selected = index)
    }

    /** 接受当前选中的补全项：只替换光标前的前缀段；函数补 name() 并把光标停在括号内 */
    fun acceptCompletion(index: Int? = null) {
        val c = completion ?: return
        val item = c.items.getOrNull(index ?: c.selected) ?: return
        completion = null
        val cur = fieldValue
        val text = cur.text
        val start = c.replaceStart.coerceIn(0, text.length)
        val end = c.replaceEnd.coerceIn(start, text.length)
        val insert = if (item.call) item.name + "()" else item.name
        val newText = text.substring(0, start) + insert + text.substring(end)
        val caret = (start + item.name.length + if (item.call) 1 else 0).coerceIn(0, newText.length)
        applyText(newText, TextRange(caret))
    }

    /** 程序化改正文（格式化 / 替换 / 插入片段 / 符号） */
    fun applyText(newText: String, newSelection: TextRange? = null, recordUndo: Boolean = true) {
        val tab = active ?: return
        dismissCompletion()
        val old = fieldValue
        val changed = newText != old.text
        if (changed && recordUndo) tab.recordEdit(old.text, old.selection)
        val rawSel = newSelection ?: TextRange(
            old.selection.start.coerceAtMost(newText.length),
            old.selection.end.coerceAtMost(newText.length)
        )
        val sel = TextRange(rawSel.start.coerceIn(0, newText.length), rawSel.end.coerceIn(0, newText.length))
        tab.text = newText
        if (changed) {
            tab.lastEditAtMs = System.currentTimeMillis()
            tab.imeComposing = false
        }
        tab.selStart = sel.start
        tab.selEnd = sel.end
        fieldValue = TextFieldValue(newText, sel)
        recomputeSearch(resetIndex = false)
    }

    /** 在光标处插入文本（替换选区） */
    fun insertText(snippet: String) {
        val cur = fieldValue
        val start = cur.selection.min
        val end = cur.selection.max
        val text = cur.text
        val newText = text.substring(0, start) + snippet + text.substring(end)
        applyText(newText, TextRange(start + snippet.length))
    }

    fun undo() {
        val tab = active ?: return
        val cur = fieldValue
        val snap = tab.undo(cur.text, cur.selection.start, cur.selection.end) ?: return
        applyText(snap.text, TextRange(snap.start.coerceIn(0, snap.text.length), snap.end.coerceIn(0, snap.text.length)), recordUndo = false)
    }

    fun redo() {
        val tab = active ?: return
        val cur = fieldValue
        val snap = tab.redo(cur.text, cur.selection.start, cur.selection.end) ?: return
        applyText(snap.text, TextRange(snap.start.coerceIn(0, snap.text.length), snap.end.coerceIn(0, snap.text.length)), recordUndo = false)
    }

    fun selectAll() {
        val tab = active ?: return
        applyText(tab.text, TextRange(0, tab.text.length), recordUndo = false)
    }

    /** 跳转到指定行（1 基）并选中该行 */
    fun gotoLine(line: Int) {
        val tab = active ?: return
        dismissCompletion()
        val text = tab.text
        val off = offsetOfLine(text, line.coerceAtLeast(1))
        val lineEnd = text.indexOf('\n', off).let { if (it < 0) text.length else it }
        fieldValue = fieldValue.copy(selection = TextRange(off, lineEnd))
        tab.selStart = off
        tab.selEnd = lineEnd
        scrollTargetOffset = off
        scrollTick++
    }

    /** 选中并滚动到区段 */
    fun selectRange(start: Int, endExclusive: Int) {
        val tab = active ?: return
        dismissCompletion()
        val t = tab.text
        val s = start.coerceIn(0, t.length)
        val e = endExclusive.coerceIn(0, t.length)
        val a = minOf(s, e)
        val b = maxOf(s, e)
        fieldValue = fieldValue.copy(selection = TextRange(a, b))
        tab.selStart = a
        tab.selEnd = b
        scrollTargetOffset = a
        scrollTick++
    }

    /** 复制当前行到下一行（Ctrl+D） */
    fun duplicateLine() {
        val tab = active ?: return
        val text = tab.text
        val sel = fieldValue.selection
        val lineStart = text.lastIndexOf('\n', (sel.min - 1).coerceAtLeast(0)).let {
            if (sel.min == 0) 0 else if (it < 0) 0 else it + 1
        }
        val nl = text.indexOf('\n', sel.max.coerceAtMost(text.length))
        val lineEnd = if (nl < 0) text.length else nl
        val line = text.substring(lineStart, lineEnd)
        val insertAt = lineEnd
        val newText = text.substring(0, insertAt) + "\n" + line + text.substring(insertAt)
        applyText(newText, TextRange(sel.start + line.length + 1, sel.end + line.length + 1))
    }

    /** 注释 / 取消注释当前行（或选区覆盖的行） */
    fun toggleComment() {
        val tab = active ?: return
        val text = tab.text
        val prefix = when (tab.language) {
            EditorLanguage.GGLUA -> "--"
            EditorLanguage.PYTHON -> "#"
            else -> "//"
        }
        val sel = fieldValue.selection
        val startLine = text.substring(0, sel.min.coerceIn(0, text.length)).count { it == '\n' } + 1
        val endLine = text.substring(0, sel.max.coerceIn(0, text.length)).count { it == '\n' } + 1
        val lines = text.split('\n').toMutableList()
        val from = startLine - 1
        val to = (endLine - 1).coerceAtMost(lines.size - 1)
        val nonBlank = (from..to).filter { lines[it].isNotBlank() }
        if (nonBlank.isEmpty()) return
        val allCommented = nonBlank.all { lines[it].trimStart().startsWith(prefix) }
        for (i in nonBlank) {
            val line = lines[i]
            val indent = line.takeWhile { it == ' ' || it == '\t' }
            val rest = line.substring(indent.length)
            lines[i] = if (allCommented) {
                indent + rest.removePrefix(prefix).let { if (it.startsWith(" ")) it.substring(1) else it }
            } else {
                indent + prefix + " " + rest
            }
        }
        val newText = lines.joinToString("\n")
        if (newText != text) {
            // 保持光标大致位置
            val newSel = TextRange(sel.start.coerceAtMost(newText.length), sel.end.coerceAtMost(newText.length))
            applyText(newText, newSel)
        }
    }

    // ================= 搜索替换 =================

    fun openSearch() {
        dismissCompletion()
        searchOpen = true
        if (searchQuery.isEmpty() && !fieldValue.selection.collapsed) {
            val sel = fieldValue.selection
            val txt = fieldValue.text
            if (sel.max <= txt.length) {
                val s = txt.substring(sel.min, sel.max)
                if (s.isNotEmpty() && !s.contains('\n') && s.length <= 120) searchQuery = s
            }
        }
        recomputeSearch(resetIndex = true)
    }

    fun closeSearch() {
        searchOpen = false
        searchIndex = -1
        searchMatches = emptyList()
        searchError = null
    }

    fun recomputeSearch(resetIndex: Boolean) {
        if (!searchOpen || searchQuery.isEmpty()) {
            searchMatches = emptyList()
            searchIndex = -1
            searchError = null
            return
        }
        val text = active?.text ?: ""
        val m = findMatches(text, searchQuery, searchRegex, searchCaseInsensitive, searchWholeWord)
        if (m == null) {
            searchMatches = emptyList()
            searchIndex = -1
            searchError = "正则表达式无效"
            return
        }
        searchError = null
        searchMatches = m
        if (m.isEmpty()) {
            searchIndex = -1
        } else if (resetIndex || searchIndex !in m.indices) {
            searchIndex = 0
        }
    }

    fun jumpToMatch(index: Int) {
        val m = searchMatches
        if (m.isEmpty()) return
        val i = ((index % m.size) + m.size) % m.size
        searchIndex = i
        val r = m[i]
        selectRange(r.first, r.last + 1)
    }

    fun nextMatch() = jumpToMatch(if (searchMatches.isEmpty()) 0 else searchIndex + 1)

    fun prevMatch() = jumpToMatch(if (searchMatches.isEmpty()) 0 else searchIndex - 1)

    private fun regexOptions(): Set<RegexOption> = if (searchCaseInsensitive) setOf(RegexOption.IGNORE_CASE) else emptySet()

    private fun regexPattern(): String =
        if (searchWholeWord) "(?<![A-Za-z0-9_])($searchQuery)(?![A-Za-z0-9_])" else searchQuery

    fun replaceOne() {
        val tab = active ?: return
        val m = searchMatches
        if (m.isEmpty() || searchIndex !in m.indices) return
        val r = m[searchIndex]
        val text = tab.text
        if (r.last >= text.length) return
        val matched = text.substring(r.first, r.last + 1)
        val replacement = if (searchRegex) {
            runCatching { Regex(regexPattern(), regexOptions()).replaceFirst(matched, replaceQuery) }.getOrDefault(replaceQuery)
        } else replaceQuery
        val newText = text.substring(0, r.first) + replacement + text.substring(r.last + 1)
        applyText(newText, TextRange(r.first + replacement.length))
        val keep = searchIndex
        recomputeSearch(resetIndex = false)
        if (searchMatches.isNotEmpty()) jumpToMatch(keep.coerceIn(0, searchMatches.size - 1))
    }

    fun replaceAll() {
        val tab = active ?: return
        val text = tab.text
        val m = searchMatches
        if (m.isEmpty()) return
        val newText: String
        var count = 0
        if (searchRegex) {
            newText = runCatching {
                Regex(regexPattern(), regexOptions()).replace(text, replaceQuery)
            }.getOrElse { toast("替换失败：${it.message}", true); return }
            count = m.size
        } else {
            val sb = StringBuilder(text)
            // 从后往前替换，避免下标漂移
            for (r in m.asReversed()) {
                if (r.last < sb.length) {
                    sb.replace(r.first, r.last + 1, replaceQuery)
                    count++
                }
            }
            newText = sb.toString()
        }
        if (newText == text) return
        applyText(newText, fieldValue.selection, recordUndo = true)
        recomputeSearch(resetIndex = true)
        toast("已替换 $count 处")
        appendOutput("[替换] ${tab.fileName}：替换 $count 处")
    }

    // ================= 格式化 =================

    fun formatActive() {
        val tab = active ?: return
        val fmt: LanguageFormatter = LanguageFormatter.of(tab.language.name) ?: run {
            toast("当前语言（${tab.language.label}）没有格式化器", true)
            return
        }
        val source = tab.text
        if (source.isBlank()) return
        toast("正在格式化（${fmt.name}）…")
        Thread({
            val result = runCatching { fmt.format(source) }
            runOnUi {
                result.onSuccess { formatted ->
                    if (formatted == source) {
                        toast("已是规范格式，无需改动")
                    } else {
                        val selStart = fieldValue.selection.start.coerceAtMost(formatted.length)
                        applyText(formatted, TextRange(selStart), recordUndo = true)
                        toast("${fmt.name} 格式化完成")
                        appendOutput("[格式化] ${fmt.name} · ${tab.fileName}（${source.length} → ${formatted.length} 字符）")
                    }
                }.onFailure { e ->
                    val msg = when (e) {
                        is FormatterException -> e.message ?: "格式化失败"
                        else -> "格式化失败：${e.javaClass.simpleName} ${e.message.orEmpty()}"
                    }
                    toast(msg, true)
                    appendOutput("[格式化] $msg", true)
                }
            }
        }, "formatter").start()
    }

    // ================= 运行 / 停止 =================

    fun runActive() {
        if (isRunning) {
            stopRunning()
            return
        }
        val tab = active ?: return
        val runner = WinRunners.forLanguage(tab.language)
        if (runner == null) {
            showOutput = true
            appendOutput("[执行] 当前无 ${tab.language.label} 的运行器。", true)
            return
        }
        val source = tab.text
        CppRunOptions.multiFile = multiFileCompile
        CppRunOptions.runArgs = runArgs
        CppRunOptions.sourcePath = tab.path
        isRunning = true
        showOutput = true
        activeRunner = runner
        appendOutput(
            "[执行] ${tab.fileName} · ${runner.displayName}" +
                if (multiFileCompile && tab.language.isCppFamily) " · 多文件编译" else ""
        )
        runner.runAs(source, tab.fileName, tab.language.name, object : LanguageRunner.Callback {
            override fun onOutput(text: String) = runOnUi { appendOutput(text) }
            override fun onError(text: String) = runOnUi { appendOutput(text, true) }
            override fun onExit(exitCode: Int) = runOnUi {
                activeRunner = null
                when (exitCode) {
                    0 -> appendOutput("[执行] 完成")
                    com.miyoshi.editor.run.LuaRunner.STOP_CODE -> appendOutput("[执行] 已停止", true)
                    else -> appendOutput("[执行] 结束，退出码 $exitCode", true)
                }
                isRunning = false
            }
        })
    }

    fun stopRunning() {
        activeRunner?.stop()
        appendOutput("[执行] 已请求停止（没有任何输出的死循环无法被中断）。")
    }

    // ================= 工作区与文件操作 =================

    fun ensureWorkspace(root: File) {
        runCatching {
            if (!root.exists()) root.mkdirs()
            if (root.canonicalPath == AppPaths.defaultWorkspace.canonicalPath) {
                val first = File(root, AppPaths.FIRST_FILE)
                if (!first.exists()) {
                    first.writeText(AppPaths.TEMPLATE, Charsets.UTF_8)
                    appendOutput("[初始化] 已创建 ${first.absolutePath}")
                }
            }
        }
    }

    fun setWorkspace(dir: File) {
        if (!dir.isDirectory) return
        workspaceRoot = dir
        selectedDir = null
        expandedDirs.clear()
        expandedDirs[dir.absolutePath] = true
        lastWorkspace = dir.absolutePath
        persistSettings()
        treeVersion++
        appendOutput("[工作区] ${dir.absolutePath}")
    }

    fun refreshTree() {
        treeVersion++
    }

    fun createFile(dir: File, name: String): File? {
        val clean = name.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
        if (clean.isEmpty()) {
            toast("文件名不能为空", true)
            return null
        }
        val target = File(dir, clean)
        if (target.exists()) {
            toast("${clean} 已存在", true)
            return null
        }
        return runCatching {
            dir.mkdirs()
            target.writeText("", Charsets.UTF_8)
            refreshTree()
            openFile(target)
            toast("已新建 $clean")
            target
        }.getOrElse {
            toast("新建失败：${it.message}", true)
            null
        }
    }

    fun createFolder(dir: File, name: String): File? {
        val clean = name.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
        if (clean.isEmpty()) {
            toast("文件夹名不能为空", true)
            return null
        }
        val target = File(dir, clean)
        if (target.exists()) {
            toast("${clean} 已存在", true)
            return null
        }
        return runCatching {
            dir.mkdirs()
            if (!target.mkdirs()) throw IllegalStateException("无法创建目录")
            expandedDirs[target.absolutePath] = true
            refreshTree()
            toast("已新建文件夹 $clean")
            target
        }.getOrElse {
            toast("新建失败：${it.message}", true)
            null
        }
    }

    fun renameFile(file: File, newName: String): Boolean {
        val clean = newName.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
        if (clean.isEmpty() || clean == file.name) return false
        val target = File(file.parentFile, clean)
        if (target.exists()) {
            toast("${clean} 已存在", true)
            return false
        }
        return runCatching {
            if (!file.renameTo(target)) throw IllegalStateException("重命名失败")
            // 更新已打开标签的路径
            tabs.filter { it.path != null && (it.path == file.absolutePath || it.path == runCatching { file.canonicalPath }.getOrNull()) }
                .forEach { tab ->
                    tab.path = runCatching { target.canonicalPath }.getOrDefault(target.absolutePath)
                    tab.fileName = target.name
                    // 新建的正式文件保持已打开状态；其余按新扩展名刷新语言
                    tab.savedText = tab.savedText
                }
            refreshTree()
            toast("已重命名为 $clean")
            saveSession()
            true
        }.getOrElse {
            toast("重命名失败：${it.message}", true)
            false
        }
    }

    fun deleteFile(file: File) {
        runCatching {
            if (file.isDirectory) file.deleteRecursively() else file.delete()
            // 关闭指向已删除文件（或目录内文件）的标签
            val prefix = file.absolutePath + File.separator
            val toClose = tabs.filter { it.path != null && (it.path == file.absolutePath || it.path!!.startsWith(prefix)) }.map { it.id }
            toClose.forEach { closeTab(it) }
            refreshTree()
            toast("已删除 ${file.name}")
        }.onFailure { toast("删除失败：${it.message}", true) }
    }

    // ================= 最近打开 =================

    fun addRecent(path: String) {
        if (path.isBlank()) return
        recentFiles.remove(path)
        recentFiles.add(0, path)
        while (recentFiles.size > 10) recentFiles.removeAt(recentFiles.size - 1)
        LocalStore.saveRecent(recentFiles.toList())
    }

    // ================= 会话 =================

    fun saveSession() {
        val data = LocalStore.SessionData(
            tabs = tabs.map {
                LocalStore.SessionTab(
                    path = it.path,
                    fileName = it.fileName,
                    language = it.language.name,
                    content = if (it.path == null) it.text else ""
                )
            },
            activeIndex = tabs.indexOfFirst { it.id == activeId }.coerceAtLeast(0)
        )
        LocalStore.saveSession(data)
    }

    // ================= 状态栏用 =================

    fun cursorLineCol(): Pair<Int, Int> {
        val tab = active ?: return 1 to 1
        return lineColOf(tab.text, fieldValue.selection.start)
    }
}