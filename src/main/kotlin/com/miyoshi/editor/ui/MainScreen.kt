package com.miyoshi.editor.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FormatAlignLeft
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.List
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Redo
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WrapText
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import com.miyoshi.editor.AUTO_SAVE_INTERVALS
import com.miyoshi.editor.AppState
import com.miyoshi.editor.EditorLanguage
import com.miyoshi.editor.TabState
import com.miyoshi.editor.doc.CodeSamples
import java.awt.Dimension
import java.io.File
import kotlinx.coroutines.delay

/**
 * 桌面版主界面（对应 Android 版 EditorScreen.kt）：
 *   顶栏（品牌 + 菜单 + 视图开关 + 语言 + 运行） → 标签栏 → [资源管理器 | 代码编辑区] → 输出面板 → 快捷符号栏 → 状态栏
 * 所有弹窗以独立浮动窗口（Compose Dialog）呈现；文件/文件夹选择使用自绘的 FileBrowserDialog。
 */
@Composable
fun EditorApp(
    window: java.awt.Frame,
    app: AppState,
    windowState: WindowState,
    onCloseWindow: () -> Unit
) {
    val palette = app.palette
    val focusRequester = remember { FocusRequester() }

    // 当前打开的弹窗标识：null 表示没有
    var dialog by remember { mutableStateOf<String?>(null) }
    var closeTarget by remember { mutableStateOf<TabState?>(null) }
    var deleteTarget by remember { mutableStateOf<File?>(null) }
    var filePicker by remember { mutableStateOf<FilePickerRequest?>(null) }

    fun targetDir(): File =
        app.selectedDir?.let { File(it) }?.takeIf { it.isDirectory } ?: app.workspaceRoot

    fun saveAsActive() {
        val tab = app.active ?: return
        filePicker = FilePickerRequest(FilePickerMode.SAVE, "另存为", targetDir(), tab.fileName) { f ->
            if (f != null) app.saveTabTo(tab, f)
        }
    }

    fun saveActive() {
        val tab = app.active ?: return
        if (tab.path != null) app.saveTabTo(tab, File(tab.path!!)) else saveAsActive()
    }

    fun openFileDialog() {
        val start = app.active?.path?.let { File(it).parentFile }?.takeIf { it.isDirectory } ?: app.workspaceRoot
        filePicker = FilePickerRequest(FilePickerMode.OPEN, "打开文件", start) { f ->
            if (f != null) app.openFile(f)
        }
    }

    fun openFolderDialog() {
        filePicker = FilePickerRequest(
            FilePickerMode.DIR, "选择工作区文件夹", app.workspaceRoot,
            shortcuts = listOf("当前工作区" to app.workspaceRoot)
        ) { f -> if (f != null) app.setWorkspace(f) }
    }

    fun requestClose(tab: TabState) {
        if (tab.dirty) closeTarget = tab else app.closeTab(tab.id)
    }

    fun requestDeleteActive() {
        val tab = app.active ?: return
        val p = tab.path ?: return
        val f = File(p)
        if (f.exists()) deleteTarget = f
    }

    /** 全局快捷键：根节点预览拦截（对话框在独立窗口里，不经过这里） */
    fun onGlobalKey(e: KeyEvent): Boolean {
        if (e.type != KeyEventType.KeyDown) return false
        val ctrl = e.isCtrlPressed
        val shift = e.isShiftPressed
        // 补全浮层可见时优先接管导航键
        if (app.completion != null) {
            when (e.key) {
                Key.DirectionDown -> { app.moveCompletion(1); return true }
                Key.DirectionUp -> { app.moveCompletion(-1); return true }
                Key.Enter, Key.NumPadEnter -> { app.acceptCompletion(); return true }
                Key.Tab -> { app.acceptCompletion(); return true }
                Key.Escape -> { app.dismissCompletion(); return true }
            }
        }
        if (ctrl && e.key == Key.Spacebar) { app.triggerCompletion(); return true }
        // Ctrl+Space 常被中文输入法占用，提供 Alt+/ 作为备用触发键
        if (e.isAltPressed && e.key == Key.Slash) { app.triggerCompletion(); return true }
        return when {
            e.key == Key.Tab && !ctrl && !e.isAltPressed -> { app.insertText("    "); true }
            ctrl && shift && e.key == Key.S -> { saveAsActive(); true }
            ctrl && e.key == Key.S -> { saveActive(); true }
            ctrl && e.key == Key.N -> { app.newTab(); true }
            ctrl && e.key == Key.O -> { openFileDialog(); true }
            ctrl && e.key == Key.W -> { app.active?.let { requestClose(it) }; true }
            ctrl && e.key == Key.F -> { app.openSearch(); true }
            ctrl && e.key == Key.G -> { dialog = "goto"; true }
            ctrl && e.key == Key.D -> { app.duplicateLine(); true }
            ctrl && e.key == Key.Slash -> { app.toggleComment(); true }
            ctrl && shift && e.key == Key.Z -> { app.redo(); true }
            ctrl && e.key == Key.Y -> { app.redo(); true }
            ctrl && e.key == Key.Z -> { app.undo(); true }
            ctrl && e.key == Key.A -> { app.selectAll(); true }
            ctrl && shift && e.key == Key.O -> { dialog = "outline"; true }
            e.isAltPressed && shift && e.key == Key.F -> { app.formatActive(); true }
            shift && e.key == Key.F3 -> { app.prevMatch(); true }
            e.key == Key.F3 -> { app.nextMatch(); true }
            e.key == Key.F5 -> { app.runActive(); true }
            e.key == Key.Escape && app.searchOpen -> { app.closeSearch(); true }
            else -> false
        }
    }

    LaunchedEffect(app.activeId) {
        delay(60)
        runCatching { focusRequester.requestFocus() }
    }
    LaunchedEffect(app.searchOpen) {
        if (!app.searchOpen) {
            delay(50)
            runCatching { focusRequester.requestFocus() }
        }
    }
    LaunchedEffect(Unit) {
        runCatching { window.minimumSize = Dimension(1060, 680) }
    }
    LaunchedEffect(Unit) {
        // 每 5 秒自动保存会话（标签列表 / 未命名标签正文 / 活动标签）
        while (true) {
            delay(5000)
            runCatching { app.saveSession() }
        }
    }
    LaunchedEffect(app.autoSaveEnabled, app.autoSaveIntervalMs) {
        // 自动保存：停止输入超过所选间隔后，把已命名的未保存标签写回磁盘
        if (!app.autoSaveEnabled) return@LaunchedEffect
        while (true) {
            delay(100)
            runCatching { app.autoSaveTick() }
        }
    }

    CompositionLocalProvider(LocalLiquidMotion provides app.liquidMotionEnabled) {
    EditorTheme(palette) {
        // 无边框窗口的四角 R 角弧：窗口透明，根容器按 16dp 圆角裁剪并加一圈细描边
        val windowShape = RoundedCornerShape(16.dp)
        Surface(
            Modifier.fillMaxSize().clip(windowShape),
            color = palette.background,
            shape = windowShape,
            border = BorderStroke(1.dp, palette.hairline)
        ) {
            Box(Modifier.fillMaxSize().onPreviewKeyEvent { onGlobalKey(it) }) {
                Column(Modifier.fillMaxSize()) {
                    HeaderBar(
                        app = app,
                        palette = palette,
                        window = window,
                        windowState = windowState,
                        onCloseWindow = onCloseWindow,
                        onOpenFile = { openFileDialog() },
                        onOpenFolder = { openFolderDialog() },
                        onSave = { saveActive() },
                        onSaveAs = { saveAsActive() },
                        onOpenDialog = { dialog = it },
                        onRun = { app.runActive() },
                        onCloseTab = { app.active?.let { requestClose(it) } },
                        onDeleteActive = { requestDeleteActive() },
                        onRequestCompletion = {
                            app.triggerCompletion()
                            runCatching { focusRequester.requestFocus() }
                        }
                    )

                    TabBar(app, palette, onRequestClose = { requestClose(it) })

                    // 主编辑区做成圆角卡片（参考 Argus 的卡片式内容布局）
                    Box(Modifier.weight(1f).fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 8.dp)) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = palette.editorBackground,
                            border = BorderStroke(1.dp, palette.hairlineSoft),
                            shadowElevation = if (palette.dark) 0.dp else 2.dp,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Row(Modifier.fillMaxSize()) {
                                AnimatedVisibility(
                                    visible = app.sidebarOpen,
                                    enter = expandHorizontally(spring(dampingRatio = 0.72f, stiffness = 500f)) + fadeIn(),
                                    exit = shrinkHorizontally(spring(dampingRatio = 0.85f, stiffness = 600f)) + fadeOut()
                                ) {
                                    Sidebar(
                                        app = app,
                                        palette = palette,
                                        onNewFile = { dialog = "newFile" },
                                        onNewFolder = { dialog = "newFolder" },
                                        onOpenFolder = { openFolderDialog() }
                                    )
                                }
                                if (app.sidebarOpen) {
                                    Box(Modifier.width(1.dp).fillMaxHeight().background(palette.hairlineSoft))
                                }
                                Box(Modifier.weight(1f).fillMaxHeight()) {
                                    EditorArea(
                                        app, palette, focusRequester,
                                        onOpenFile = { openFileDialog() },
                                        onOpenFolder = { openFolderDialog() }
                                    )
                                    if (app.searchOpen) {
                                        EditorSearchBar(
                                            app, palette,
                                            Modifier.align(Alignment.TopEnd).padding(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = app.showOutput,
                        enter = expandVertically(spring(dampingRatio = 0.75f, stiffness = 500f)) + fadeIn(),
                        exit = shrinkVertically(spring(dampingRatio = 0.9f, stiffness = 600f)) + fadeOut()
                    ) {
                        OutputPanel(app, palette)
                    }
                    if (app.showSymbolBar) SymbolBar(app, palette)
                    StatusBar(app, palette)
                }

                ToastHost(app, palette)

                // ================= 弹窗 =================
                when (dialog) {
                    "theme" -> ThemePickerDialog(app, palette) { dialog = null }
                    "newFile" -> {
                        val dir = targetDir()
                        InputDialog(
                            title = "新建文件",
                            palette = palette,
                            placeholder = "文件名，如 test.lua",
                            hint = "保存到：${dir.absolutePath}\n不写扩展名时按当前语言补全（.lua .c .cpp .py .java）",
                            onDismiss = { dialog = null },
                            confirmText = "新建"
                        ) { name ->
                            dialog = null
                            if (name.isNotBlank()) {
                                var n = name.trim()
                                if (!n.contains('.')) n += "." + (app.active?.language?.ext ?: "lua")
                                app.createFile(dir, n)
                            }
                        }
                    }
                    "newFolder" -> {
                        val dir = targetDir()
                        InputDialog(
                            title = "新建文件夹",
                            palette = palette,
                            placeholder = "文件夹名",
                            hint = "创建位置：${dir.absolutePath}",
                            onDismiss = { dialog = null },
                            confirmText = "新建"
                        ) { name ->
                            dialog = null
                            if (name.isNotBlank()) app.createFolder(dir, name)
                        }
                    }
                    "rename" -> {
                        val tab = app.active
                        val p = tab?.path
                        if (tab != null && p != null) {
                            InputDialog(
                                title = "重命名",
                                palette = palette,
                                initial = tab.fileName,
                                onDismiss = { dialog = null },
                                confirmText = "重命名"
                            ) { name ->
                                dialog = null
                                if (name.isNotBlank()) app.renameFile(File(p), name)
                            }
                        }
                    }
                    "goto" -> {
                        val maxLine = (app.active?.text?.count { it == '\n' } ?: 0) + 1
                        InputDialog(
                            title = "跳转到行",
                            palette = palette,
                            placeholder = "行号（1 - $maxLine）",
                            hint = "当前文件共 $maxLine 行",
                            onDismiss = { dialog = null },
                            confirmText = "跳转"
                        ) { v ->
                            dialog = null
                            val n = v.trim().toIntOrNull()
                            if (n == null) app.toast("请输入数字行号", true)
                            else {
                                app.gotoLine(n)
                                app.toast("已跳转到第 ${n.coerceIn(1, maxLine)} 行")
                            }
                        }
                    }
                    "runArgs" -> {
                        InputDialog(
                            title = "运行参数",
                            palette = palette,
                            initial = app.runArgs,
                            placeholder = "例如 --port 8080 \"hello world\"",
                            hint = "Java / C / C++ 运行时附加的命令行参数；空格分隔，支持用引号包住含空格的参数。",
                            onDismiss = { dialog = null },
                            confirmText = "确定"
                        ) { v ->
                            dialog = null
                            app.updateSetting { runArgs = v.trim() }
                            app.toast("运行参数已保存")
                        }
                    }
                    "symbols" -> {
                        InputDialog(
                            title = "编辑快捷符号",
                            palette = palette,
                            initial = app.symbols,
                            hint = "用空格分隔各个符号，例如：{} () [] = + - * /",
                            onDismiss = { dialog = null },
                            confirmText = "保存"
                        ) { v ->
                            dialog = null
                            app.updateSetting { symbols = v.trim() }
                            app.toast("快捷符号已保存")
                        }
                    }
                    "converter" -> NumConverterDialog(palette) { dialog = null }
                    "translate" -> TranslateDialog(palette) { dialog = null }
                    "apidoc" -> ApiDocDialog(app, palette) { dialog = null }
                    "outline" -> OutlineDialog(app, palette) { dialog = null }
                    "about" -> AboutDialog(palette) { dialog = null }
                }

                val ct = closeTarget
                if (ct != null) {
                    CloseConfirmDialog(
                        tab = ct,
                        palette = palette,
                        onCancel = { closeTarget = null },
                        onDiscard = {
                            closeTarget = null
                            app.closeTab(ct.id)
                        },
                        onSave = {
                            closeTarget = null
                            if (ct.path != null) {
                                if (app.saveTabTo(ct, File(ct.path!!))) app.closeTab(ct.id)
                            } else {
                                filePicker = FilePickerRequest(FilePickerMode.SAVE, "保存 ${ct.fileName}", targetDir(), ct.fileName) { f ->
                                    if (f != null && app.saveTabTo(ct, f)) app.closeTab(ct.id)
                                }
                            }
                        }
                    )
                }

                val dt = deleteTarget
                if (dt != null) {
                    ConfirmDialog(
                        title = if (dt.isDirectory) "删除文件夹" else "删除文件",
                        message = "确定要删除「${dt.name}」吗？" +
                            (if (dt.isDirectory) "文件夹内的所有内容都会被一并删除。" else "") +
                            "此操作不可恢复。",
                        confirmText = "删除",
                        palette = palette,
                        onCancel = { deleteTarget = null },
                        onConfirm = {
                            deleteTarget = null
                            app.deleteFile(dt)
                        }
                    )
                }

                val req = filePicker
                if (req != null) {
                    FileBrowserDialog(
                        palette = palette,
                        request = req,
                        onDismiss = { filePicker = null },
                        onConfirm = { picked ->
                            filePicker = null
                            req.onResult(picked)
                        }
                    )
                }
            }
        }
    }
    }
}

// ======================== 顶栏 ========================

@Composable
private fun ThemedMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    palette: EditorPalette,
    content: @Composable ColumnScope.() -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier
            .background(palette.surface, RoundedCornerShape(14.dp))
            .border(1.dp, palette.accentBorder.copy(alpha = 0.32f), RoundedCornerShape(14.dp)),
        shape = RoundedCornerShape(14.dp),
        containerColor = palette.surface,
        tonalElevation = 0.dp,
        shadowElevation = if (palette.dark) 20.dp else 18.dp
    ) {
        // 液态生长：从菜单锚点纵向弹性展开 + 顶部流动高光
        LiquidMenuBody(palette, Modifier.padding(vertical = 6.dp)) {
            Column(Modifier.padding(vertical = 0.dp), content = content)
        }
    }
}

@Composable
private fun MenuButton(label: String, palette: EditorPalette, active: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val scale = rememberLiquidScale(interaction, hoverScale = 1.045f, pressScale = 0.93f)
    val bg by animateColorAsState(
        when {
            active -> palette.accentSoft
            hovered -> palette.hoverBg
            else -> Color.Transparent
        },
        label = "menuBtnBg"
    )
    Box(
        Modifier
            .height(32.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .background(bg, RoundedCornerShape(8.dp))
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (active) palette.accent else palette.onBackground,
            fontSize = 13.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
        )
        // 选中菜单底部的液态指示条
        val indicator by animateFloatAsState(
            if (active) 1f else 0f,
            spring(dampingRatio = 0.5f, stiffness = 520f),
            label = "menuIndicator"
        )
        if (indicator > 0.01f) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 3.dp)
                    .width(16.dp * indicator)
                    .height(2.dp)
                    .background(palette.accent, RoundedCornerShape(50))
            )
        }
    }
}

@Composable
private fun MenuItemRow(
    label: String,
    shortcut: String,
    palette: EditorPalette,
    enabled: Boolean = true,
    checked: Boolean? = null,
    subtitle: String = "",
    icon: ImageVector? = null,
    onClick: () -> Unit
) {
    DropdownMenuItem(
        text = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.widthIn(min = 190.dp, max = 360.dp)
            ) {
                if (checked != null) {
                    Box(Modifier.width(20.dp), contentAlignment = Alignment.CenterStart) {
                        if (checked) Icon(Icons.Rounded.Check, null, tint = palette.accent, modifier = Modifier.size(15.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                } else if (icon != null) {
                    Box(Modifier.width(20.dp), contentAlignment = Alignment.CenterStart) {
                        Icon(
                            icon, null,
                            tint = if (enabled) palette.onSurfaceVariant else palette.onSurfaceVariant.copy(alpha = 0.35f),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                }
                Column {
                    Text(
                        label,
                        color = if (enabled) palette.onBackground else palette.onSurfaceVariant.copy(alpha = 0.45f),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (subtitle.isNotEmpty()) {
                        Text(
                            subtitle,
                            color = palette.onSurfaceVariant,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        },
        trailingIcon = if (shortcut.isNotEmpty()) {
            { Kbd(shortcut, palette) }
        } else null,
        enabled = enabled,
        onClick = onClick,
        modifier = Modifier.height(if (subtitle.isNotEmpty()) 44.dp else 34.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
    )
}

@Composable
private fun MenuDivider(palette: EditorPalette) {
    HorizontalDivider(
        color = palette.hairlineSoft,
        modifier = Modifier.padding(vertical = 4.dp, horizontal = 6.dp)
    )
}

@Composable
private fun MenuLabel(label: String, palette: EditorPalette) {
    SectionTitle(label, palette, Modifier.padding(horizontal = 14.dp, vertical = 5.dp))
}

@Composable
private fun HeaderBar(
    app: AppState,
    palette: EditorPalette,
    window: java.awt.Window,
    windowState: WindowState,
    onCloseWindow: () -> Unit,
    onOpenFile: () -> Unit,
    onOpenFolder: () -> Unit,
    onSave: () -> Unit,
    onSaveAs: () -> Unit,
    onOpenDialog: (String) -> Unit,
    onRun: () -> Unit,
    onCloseTab: () -> Unit,
    onDeleteActive: () -> Unit,
    onRequestCompletion: () -> Unit
) {
    var menu by remember { mutableStateOf<String?>(null) }
    val active = app.active
    val headerBg = Brush.verticalGradient(
        listOf(
            lerp(palette.surface, palette.accent, if (palette.dark) 0.07f else 0.045f),
            palette.surface
        )
    )
    // 自定义最大化：无边框窗口用系统 MAXIMIZED 会铺满整个屏幕（盖住任务栏），这里手动贴合工作区
    var customMaximized by remember { mutableStateOf(false) }
    var restoreBounds by remember { mutableStateOf<java.awt.Rectangle?>(null) }
    val maximized = customMaximized
    val maximizedNow by rememberUpdatedState(maximized)

    Column {
        Box(
            Modifier
                .fillMaxWidth()
                .height(54.dp)
                .background(headerBg)
                .clipToBounds()
        ) {
            // 拖动层放在最底层：只有顶栏空白区域（Logo / 标题 / 菜单之间的留白）响应拖动，
            // 菜单按钮、运行按钮与窗口控制按钮的点击不会被误判成拖窗。
            Box(Modifier.matchParentSize().windowDrag(window) { maximizedNow })
            Row(
                Modifier
                    .fillMaxSize()
                    .padding(start = 12.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
            LogoMark(30.dp, palette)
            Spacer(Modifier.width(8.dp))
            Column {
                Text(
                    "久安编辑器",
                    color = palette.onBackground,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.3.sp
                )
                Text(
                    "WINDOWS EDITION",
                    color = palette.onSurfaceVariant.copy(alpha = 0.8f),
                    fontSize = 8.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.4.sp
                )
            }
            Spacer(Modifier.width(10.dp))
            VDivider(palette, height = 22.dp)
            Spacer(Modifier.width(4.dp))

            // ---------- 文件 ----------
            Box {
                MenuButton("文件", palette, menu == "file") { menu = if (menu == "file") null else "file" }
                ThemedMenu(menu == "file", { menu = null }, palette) {
                    MenuItemRow("新建未命名标签", "Ctrl+N", palette, icon = Icons.Rounded.Add) { menu = null; app.newTab() }
                    MenuItemRow("新建文件到工作区…", "", palette, icon = Icons.Rounded.Description) { menu = null; onOpenDialog("newFile") }
                    MenuItemRow("打开文件…", "Ctrl+O", palette, icon = Icons.Rounded.FolderOpen) { menu = null; onOpenFile() }
                    MenuItemRow("打开文件夹…", "", palette, icon = Icons.Rounded.FolderOpen) { menu = null; onOpenFolder() }
                    MenuDivider(palette)
                    MenuItemRow("保存", "Ctrl+S", palette, enabled = active != null, icon = Icons.Rounded.Save) { menu = null; onSave() }
                    MenuItemRow("另存为…", "Ctrl+Shift+S", palette, enabled = active != null, icon = Icons.Rounded.Edit) { menu = null; onSaveAs() }
                    MenuItemRow("重命名…", "", palette, enabled = active?.path != null, icon = Icons.Rounded.Edit) { menu = null; onOpenDialog("rename") }
                    MenuItemRow("删除文件", "", palette, enabled = active?.path != null, icon = Icons.Rounded.Delete) { menu = null; onDeleteActive() }
                    MenuDivider(palette)
                    MenuItemRow("关闭当前标签", "Ctrl+W", palette, enabled = active != null, icon = Icons.Rounded.Close) { menu = null; onCloseTab() }
                    if (app.recentFiles.isNotEmpty()) {
                        MenuDivider(palette)
                        MenuLabel("最近打开", palette)
                        app.recentFiles.take(8).forEach { path ->
                            val f = File(path)
                            MenuItemRow(f.name, "", palette, subtitle = f.parent ?: "", icon = Icons.Rounded.InsertDriveFile) {
                                menu = null
                                app.openFile(f)
                            }
                        }
                    }
                }
            }

            // ---------- 编辑 ----------
            Box {
                MenuButton("编辑", palette, menu == "edit") { menu = if (menu == "edit") null else "edit" }
                ThemedMenu(menu == "edit", { menu = null }, palette) {
                    MenuItemRow("撤销", "Ctrl+Z", palette, enabled = active?.canUndo == true, icon = Icons.Rounded.Undo) { menu = null; app.undo() }
                    MenuItemRow("重做", "Ctrl+Y", palette, enabled = active?.canRedo == true, icon = Icons.Rounded.Redo) { menu = null; app.redo() }
                    MenuItemRow("全选", "Ctrl+A", palette, enabled = active != null, icon = Icons.Rounded.Check) { menu = null; app.selectAll() }
                    MenuDivider(palette)
                    MenuItemRow("复制当前行到下一行", "Ctrl+D", palette, enabled = active != null, icon = Icons.Rounded.ContentCopy) { menu = null; app.duplicateLine() }
                    MenuItemRow("注释 / 取消注释", "Ctrl+/", palette, enabled = active != null, icon = Icons.Rounded.Code) { menu = null; app.toggleComment() }
                    MenuItemRow("代码补全", "Ctrl+Space", palette, enabled = active != null, icon = Icons.Rounded.AutoAwesome) {
                        menu = null
                        onRequestCompletion()
                    }
                    MenuDivider(palette)
                    MenuItemRow("格式化当前文件", "Shift+Alt+F", palette, enabled = active?.language?.hasFormatter == true, icon = Icons.Rounded.FormatAlignLeft) { menu = null; app.formatActive() }
                }
            }

            // ---------- 搜索 ----------
            Box {
                MenuButton("搜索", palette, menu == "search") { menu = if (menu == "search") null else "search" }
                ThemedMenu(menu == "search", { menu = null }, palette) {
                    MenuItemRow("查找 / 替换", "Ctrl+F", palette, icon = Icons.Rounded.Search) { menu = null; app.openSearch() }
                    MenuItemRow("查找下一个", "F3", palette, enabled = app.searchMatches.isNotEmpty(), icon = Icons.Rounded.KeyboardArrowDown) { menu = null; app.nextMatch() }
                    MenuItemRow("查找上一个", "Shift+F3", palette, enabled = app.searchMatches.isNotEmpty(), icon = Icons.Rounded.KeyboardArrowUp) { menu = null; app.prevMatch() }
                }
            }

            // ---------- 工具 ----------
            Box {
                MenuButton("工具", palette, menu == "tools") { menu = if (menu == "tools") null else "tools" }
                ThemedMenu(menu == "tools", { menu = null }, palette) {
                    MenuItemRow("跳转到行…", "Ctrl+G", palette, enabled = active != null, icon = Icons.Rounded.ArrowUpward) { menu = null; onOpenDialog("goto") }
                    MenuItemRow("函数大纲…", "Ctrl+Shift+O", palette, enabled = active != null, icon = Icons.Rounded.List) { menu = null; onOpenDialog("outline") }
                    MenuDivider(palette)
                    MenuItemRow("进制转换…", "", palette, icon = Icons.Rounded.Tune) { menu = null; onOpenDialog("converter") }
                    MenuItemRow("中译英…", "", palette, icon = Icons.Rounded.Translate) { menu = null; onOpenDialog("translate") }
                    MenuItemRow("API 文档…", "", palette, icon = Icons.Rounded.Description) { menu = null; onOpenDialog("apidoc") }
                    MenuItemRow("插入 GG 常驻菜单示例", "", palette, enabled = active != null, icon = Icons.Rounded.Code) {
                        menu = null
                        app.insertText(CodeSamples.GG_UI_MENU)
                        app.toast("已插入 GG 常驻菜单示例")
                    }
                    MenuDivider(palette)
                    MenuItemRow("新建文件夹…", "", palette, icon = Icons.Rounded.CreateNewFolder) { menu = null; onOpenDialog("newFolder") }
                    MenuItemRow("刷新资源管理器", "", palette, icon = Icons.Rounded.Refresh) { menu = null; app.refreshTree() }
                }
            }

            // ---------- 设置 ----------
            Box {
                MenuButton("设置", palette, menu == "settings") { menu = if (menu == "settings") null else "settings" }
                ThemedMenu(menu == "settings", { menu = null }, palette) {
                    MenuItemRow("主题…", "", palette, icon = Icons.Rounded.Palette) { menu = null; onOpenDialog("theme") }
                    MenuDivider(palette)
                    MenuLabel("字号", palette)
                    listOf(12, 14, 16, 18, 20).forEach { size ->
                        MenuItemRow("字号 $size", "", palette, checked = app.fontSizeSp == size) {
                            menu = null
                            app.updateSetting { fontSizeSp = size }
                        }
                    }
                    MenuDivider(palette)
                    MenuItemRow("显示行号", "", palette, checked = app.showLineNumbers, icon = Icons.Rounded.Code) {
                        app.updateSetting { showLineNumbers = !showLineNumbers }
                    }
                    MenuItemRow("自动换行", "", palette, checked = app.wordWrap, icon = Icons.Rounded.WrapText) {
                        app.updateSetting { wordWrap = !wordWrap }
                    }
                    MenuItemRow("自动补全", "Ctrl+Space", palette, checked = app.autocompleteEnabled, icon = Icons.Rounded.AutoAwesome) {
                        app.updateSetting { autocompleteEnabled = !autocompleteEnabled }
                        if (!app.autocompleteEnabled) app.dismissCompletion()
                    }
                    MenuItemRow("自动保存", "", palette, checked = app.autoSaveEnabled, icon = Icons.Rounded.Save) {
                        app.updateSetting { autoSaveEnabled = !autoSaveEnabled }
                        if (app.autoSaveEnabled) {
                            app.toast("已开启自动保存（停止输入 ${app.autoSaveIntervalLabel} 后写盘）")
                        } else {
                            app.toast("已关闭自动保存")
                        }
                    }
                    MenuItemRow("液态动画", "", palette, checked = app.liquidMotionEnabled, icon = Icons.Rounded.AutoAwesome) {
                        app.updateSetting { liquidMotionEnabled = !liquidMotionEnabled }
                        app.toast(if (app.liquidMotionEnabled) "已开启全局液态动效" else "已关闭全局液态动效")
                    }
                    if (app.autoSaveEnabled) {
                        MenuLabel("自动保存间隔", palette)
                        AUTO_SAVE_INTERVALS.forEach { (ms, label) ->
                            MenuItemRow(label, "", palette, checked = app.autoSaveIntervalMs == ms) {
                                menu = null
                                app.updateSetting { autoSaveIntervalMs = ms }
                                app.toast("自动保存间隔：$label")
                            }
                        }
                    }
                    MenuItemRow("快捷符号栏", "", palette, checked = app.showSymbolBar, icon = Icons.Rounded.FormatAlignLeft) {
                        app.updateSetting { showSymbolBar = !showSymbolBar }
                    }
                    MenuItemRow("多文件编译（C/C++）", "", palette, checked = app.multiFileCompile, icon = Icons.Rounded.List) {
                        app.updateSetting { multiFileCompile = !multiFileCompile }
                    }
                    MenuDivider(palette)
                    MenuItemRow("运行参数…", "", palette, icon = Icons.Rounded.Tune) { menu = null; onOpenDialog("runArgs") }
                    MenuItemRow("编辑快捷符号…", "", palette, icon = Icons.Rounded.Edit) { menu = null; onOpenDialog("symbols") }
                }
            }

            // ---------- 关于 ----------
            MenuButton("关于", palette, menu == "about") { menu = null; onOpenDialog("about") }

            Spacer(Modifier.weight(1f))

            // 视图开关
            BarButton(
                text = "侧栏",
                palette = palette,
                onClick = { app.updateSetting { sidebarOpen = !sidebarOpen } },
                icon = Icons.Rounded.List,
                compact = true,
                filled = app.sidebarOpen
            )
            BarButton(
                text = "输出",
                palette = palette,
                onClick = { app.showOutput = !app.showOutput },
                icon = Icons.Rounded.Terminal,
                compact = true,
                filled = app.showOutput
            )
            Spacer(Modifier.width(2.dp))
            VDivider(palette, height = 20.dp)
            Spacer(Modifier.width(2.dp))

            // 当前语言（下拉切换）
            Box {
                val lang = active?.language
                val interaction = remember { MutableInteractionSource() }
                val hovered by interaction.collectIsHoveredAsState()
                Row(
                    Modifier
                        .height(32.dp)
                        .background(if (hovered) palette.hoverBg else palette.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                        .border(1.dp, palette.hairlineSoft, RoundedCornerShape(8.dp))
                        .hoverable(interaction)
                        .clickable(interactionSource = interaction, indication = null) {
                            menu = if (menu == "lang") null else "lang"
                        }
                        .padding(horizontal = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusDot(lang?.let { palette.languageColor(it) } ?: palette.onSurfaceVariant, size = 7.dp)
                    Text(lang?.label ?: "语言", color = palette.onBackground, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Icon(Icons.Rounded.ExpandMore, null, tint = palette.onSurfaceVariant, modifier = Modifier.size(14.dp))
                }
                ThemedMenu(menu == "lang", { menu = null }, palette) {
                    MenuLabel("编辑语言（仅当前标签）", palette)
                    EditorLanguage.entries.forEach { lang ->
                        MenuItemRow(
                            lang.label,
                            "",
                            palette,
                            checked = active?.language == lang,
                            enabled = active != null
                        ) {
                            menu = null
                            val tab = app.active
                            if (tab != null) {
                                tab.language = lang
                                app.persistSettings()
                                app.saveSession()
                                app.toast("${tab.fileName} 的语言已切换为 ${lang.label}")
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.width(4.dp))
            PrimaryButton(
                text = if (app.isRunning) "停止" else "运行",
                palette = palette,
                onClick = onRun,
                icon = if (app.isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                danger = app.isRunning,
                height = 34.dp
            )
            Spacer(Modifier.width(6.dp))
            VDivider(palette, height = 20.dp)
            Spacer(Modifier.width(2.dp))
            // 无边框窗口的自定义窗口控制按钮（最小化 / 最大化·还原 / 关闭）
            WindowControlButton(WindowControl.Minimize, palette) {
                runCatching { (window as? java.awt.Frame)?.extendedState = java.awt.Frame.ICONIFIED }
            }
            WindowControlButton(
                if (maximized) WindowControl.Restore else WindowControl.Maximize,
                palette
            ) {
                val frame = window as? java.awt.Frame
                if (frame != null) {
                    if (!customMaximized) {
                        restoreBounds = frame.bounds
                        val work = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
                        frame.setBounds(work)
                        customMaximized = true
                    } else {
                        val b = restoreBounds
                        if (b != null) {
                            frame.setBounds(b)
                        } else {
                            frame.setSize(1280, 820)
                            frame.setLocationRelativeTo(null)
                        }
                        customMaximized = false
                    }
                } else {
                    windowState.placement =
                        if (windowState.placement == WindowPlacement.Maximized) WindowPlacement.Floating
                        else WindowPlacement.Maximized
                }
            }
            WindowControlButton(WindowControl.Close, palette, danger = true) { onCloseWindow() }
            }
        }
        HorizontalDivider(color = palette.hairlineSoft)
    }
}

private enum class WindowControl { Minimize, Maximize, Restore, Close }

/** Argus 风格扁平窗口按钮：悬停浅色底、关闭键悬停红底、液态弹性缩放 */
@Composable
private fun WindowControlButton(
    control: WindowControl,
    palette: EditorPalette,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val scale = rememberLiquidScale(interaction, hoverScale = 1.08f, pressScale = 0.86f)
    val bg by animateColorAsState(
        when {
            !hovered -> Color.Transparent
            danger -> Color(0xFFE81123)
            else -> palette.hoverBg
        },
        label = "winBtnBg"
    )
    val fg = when {
        danger && hovered -> Color.White
        hovered -> palette.onBackground
        else -> palette.onSurfaceVariant
    }
    Box(
        Modifier
            .size(34.dp, 32.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .background(bg, RoundedCornerShape(8.dp))
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(14.dp)) {
            val w = size.width
            val h = size.height
            val stroke = 1.35.dp.toPx()
            when (control) {
                WindowControl.Minimize -> drawLine(
                    fg,
                    Offset(1.dp.toPx(), h * 0.55f),
                    Offset(w - 1.dp.toPx(), h * 0.55f),
                    stroke,
                    StrokeCap.Round
                )
                WindowControl.Maximize -> drawRect(
                    fg,
                    topLeft = Offset(w * 0.12f, h * 0.12f),
                    size = androidx.compose.ui.geometry.Size(w * 0.76f, h * 0.76f),
                    style = Stroke(stroke)
                )
                WindowControl.Restore -> {
                    val s = 2.6.dp.toPx()
                    val e = 0.8.dp.toPx()
                    drawRect(
                        fg,
                        topLeft = Offset(s, e),
                        size = androidx.compose.ui.geometry.Size(w - s - e, h - s - e),
                        style = Stroke(stroke)
                    )
                    drawRect(
                        fg,
                        topLeft = Offset(e, s),
                        size = androidx.compose.ui.geometry.Size(w - s - e, h - s - e),
                        style = Stroke(stroke)
                    )
                }
                WindowControl.Close -> {
                    val p = 2.2.dp.toPx()
                    drawLine(fg, Offset(p, p), Offset(w - p, h - p), stroke, StrokeCap.Round)
                    drawLine(fg, Offset(w - p, p), Offset(p, h - p), stroke, StrokeCap.Round)
                }
            }
        }
    }
}

// ======================== 标签栏 ========================

@Composable
private fun TabBar(app: AppState, palette: EditorPalette, onRequestClose: (TabState) -> Unit) {
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .height(40.dp)
                .background(palette.surface)
                .padding(start = 8.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                Modifier.weight(1f).fillMaxHeight().horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.Bottom
            ) {
                app.tabs.forEach { tab ->
                    val isActive = tab.id == app.activeId
                    val interaction = remember(tab.id) { MutableInteractionSource() }
                    val hovered by interaction.collectIsHoveredAsState()
                    val shape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)
                    val bg by animateColorAsState(
                        when {
                            isActive -> palette.editorBackground
                            hovered -> palette.hoverBg
                            else -> Color.Transparent
                        },
                        label = "tabBg"
                    )
                    val tabScale = rememberLiquidScale(interaction, hoverScale = 1.025f, pressScale = 0.96f)
                    Row(
                        Modifier
                            .padding(horizontal = 1.dp)
                            .height(34.dp)
                            .graphicsLayer {
                                scaleX = tabScale
                                scaleY = tabScale
                                transformOrigin = TransformOrigin(0.5f, 1f)
                            }
                            .background(bg, shape)
                            .then(
                                if (isActive) Modifier.border(1.dp, palette.hairlineSoft, shape) else Modifier
                            )
                            .hoverable(interaction)
                            .clickable(interactionSource = interaction, indication = null) { app.selectTab(tab.id) }
                            .padding(start = 11.dp, end = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusDot(palette.languageColor(tab.language), size = 7.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            tab.fileName,
                            color = if (isActive) palette.onBackground else palette.onSurfaceVariant,
                            fontSize = 12.5.sp,
                            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 190.dp)
                        )
                        if (tab.dirty) {
                            Spacer(Modifier.width(5.dp))
                            StatusDot(palette.accent, size = 6.dp)
                        }
                        Spacer(Modifier.width(6.dp))
                        val closeInteraction = remember(tab.id) { MutableInteractionSource() }
                        val closeHovered by closeInteraction.collectIsHoveredAsState()
                        val closeScale = rememberLiquidScale(closeInteraction, hoverScale = 1.12f, pressScale = 0.85f)
                        Box(
                            Modifier
                                .size(19.dp)
                                .graphicsLayer {
                                    scaleX = closeScale
                                    scaleY = closeScale
                                }
                                .background(if (closeHovered) palette.hoverBg else Color.Transparent, RoundedCornerShape(50))
                                .hoverable(closeInteraction)
                                .clip(CircleShape)
                                .clickable(interactionSource = closeInteraction, indication = null) { onRequestClose(tab) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Close, null,
                                tint = if (closeHovered) palette.onBackground else palette.onSurfaceVariant,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
            }
            BarButton("", palette, { app.newTab() }, icon = Icons.Rounded.Add, compact = true)
        }
        HorizontalDivider(color = palette.hairlineSoft)
    }
}

// ======================== 左侧资源管理器 ========================

@Composable
private fun Sidebar(
    app: AppState,
    palette: EditorPalette,
    onNewFile: () -> Unit,
    onNewFolder: () -> Unit,
    onOpenFolder: () -> Unit
) {
    Column(
        Modifier
            .width(248.dp)
            .fillMaxHeight()
            .background(palette.surface)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionTitle("资源管理器", palette, Modifier.weight(1f))
            BarButton("", palette, onNewFile, icon = Icons.Rounded.Add, compact = true)
            BarButton("", palette, onNewFolder, icon = Icons.Rounded.CreateNewFolder, compact = true)
            BarButton("", palette, { app.refreshTree() }, icon = Icons.Rounded.Refresh, compact = true)
        }

        // 工作区卡片（点击切换文件夹）
        val wsInteraction = remember { MutableInteractionSource() }
        val wsHovered by wsInteraction.collectIsHoveredAsState()
        val wsScale = rememberLiquidScale(wsInteraction, hoverScale = 1.015f, pressScale = 0.98f)
        Surface(
            color = if (wsHovered) palette.accentSoft else palette.surfaceVariant.copy(alpha = 0.5f),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, if (wsHovered) palette.accentBorder else palette.hairlineSoft),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp)
                .graphicsLayer {
                    scaleX = wsScale
                    scaleY = wsScale
                }
                .hoverable(wsInteraction)
                .clickable(interactionSource = wsInteraction, indication = null) { onOpenFolder() }
        ) {
            Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(28.dp).background(palette.accentSoft, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.FolderOpen, null, tint = palette.accent, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(9.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        app.workspaceRoot.name.ifBlank { app.workspaceRoot.absolutePath },
                        color = palette.onBackground,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        app.workspaceRoot.absolutePath,
                        color = palette.onSurfaceVariant.copy(alpha = 0.8f),
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(Icons.Rounded.KeyboardArrowDown, null, tint = palette.onSurfaceVariant, modifier = Modifier.size(16.dp))
            }
        }

        Spacer(Modifier.height(10.dp))
        SectionTitle("文件", palette, Modifier.padding(start = 16.dp, bottom = 4.dp))

        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            val root = app.workspaceRoot
            if (!root.isDirectory) {
                Text("工作区目录不存在", color = palette.onSurfaceVariant, fontSize = 12.sp, modifier = Modifier.padding(10.dp))
            } else if ((root.listFiles()?.size ?: 0) == 0) {
                Text("（空目录）", color = palette.onSurfaceVariant, fontSize = 12.sp, modifier = Modifier.padding(10.dp))
            } else {
                FileTreeRows(app, palette, root, depth = 0)
            }
        }

        HorizontalDivider(color = palette.hairlineSoft)
        Box(Modifier.fillMaxWidth().padding(10.dp)) {
            BarButton(
                "打开文件夹…", palette, onOpenFolder,
                icon = Icons.Rounded.FolderOpen,
                filled = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun FileTreeRows(app: AppState, palette: EditorPalette, dir: File, depth: Int) {
    // 读取版本号以在新建/删除/刷新后触发重组
    val version = app.treeVersion
    val children = remember(dir.absolutePath, version) {
        dir.listFiles()
            ?.sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }))
            ?: emptyList()
    }
    children.forEach { f ->
        val isDir = f.isDirectory
        val expanded = app.expandedDirs[f.absolutePath] == true
        val isSelectedDir = isDir && app.selectedDir == f.absolutePath
        val isActiveFile = !isDir && app.active?.path != null && app.isSameFile(app.active!!.path!!, f)
        val interaction = remember(f.absolutePath) { MutableInteractionSource() }
        val hovered by interaction.collectIsHoveredAsState()
        val bg by animateColorAsState(
            when {
                isActiveFile -> palette.accentSoft
                isSelectedDir -> palette.accent.copy(alpha = 0.10f)
                hovered -> palette.hoverBg
                else -> Color.Transparent
            },
            label = "treeRowBg"
        )
        val rowScale = rememberLiquidScale(interaction, hoverScale = 1.012f, pressScale = 0.985f)

        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 1.dp)
                .graphicsLayer {
                    scaleX = rowScale
                    scaleY = rowScale
                }
                .background(bg, RoundedCornerShape(7.dp))
                .hoverable(interaction)
                .clickable(interactionSource = interaction, indication = null) {
                    if (isDir) {
                        app.expandedDirs[f.absolutePath] = !expanded
                        app.selectedDir = f.absolutePath
                    } else {
                        app.openFile(f)
                    }
                }
                .padding(
                    start = (6 + depth * 12).dp,
                    top = 5.dp,
                    bottom = 5.dp,
                    end = 8.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isDir) {
                Icon(
                    if (expanded) Icons.Rounded.ExpandMore else Icons.Rounded.ChevronRight,
                    null,
                    tint = palette.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(1.dp))
                Icon(
                    if (expanded) Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
                    null,
                    tint = if (isSelectedDir) palette.accent else Color(0xFFE8B84B),
                    modifier = Modifier.size(15.dp)
                )
            } else {
                Spacer(Modifier.width(17.dp))
                Icon(
                    Icons.Rounded.Description,
                    null,
                    tint = if (isActiveFile) palette.accent else palette.fileTint(f.name),
                    modifier = Modifier.size(14.dp)
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(
                f.name,
                color = if (isActiveFile) palette.accent else palette.onBackground,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if (isActiveFile) FontWeight.SemiBold else FontWeight.Normal
            )
        }
        if (isDir && expanded) {
            FileTreeRows(app, palette, f, depth + 1)
        }
    }
}

// ======================== 编辑区 ========================

@Composable
private fun EditorArea(
    app: AppState,
    palette: EditorPalette,
    focusRequester: FocusRequester,
    onOpenFile: () -> Unit,
    onOpenFolder: () -> Unit
) {
    val tab = app.active
    if (tab == null) {
        EmptyState(app, palette, onOpenFile, onOpenFolder)
        return
    }
    Column(Modifier.fillMaxSize()) {
        EditorBreadcrumb(app, tab, palette)
        CodeEditorView(
            value = app.fieldValue,
            onValueChange = { app.onEditorValueChange(it) },
            language = tab.language,
            palette = palette,
            fontSizeSp = app.fontSizeSp,
            showLineNumbers = app.showLineNumbers,
            wordWrap = app.wordWrap,
            searchMatches = if (app.searchOpen) app.searchMatches else emptyList(),
            currentMatch = if (app.searchOpen) app.searchMatches.getOrNull(app.searchIndex) else null,
            scrollRequestTick = app.scrollTick,
            scrollRequestOffset = app.scrollTargetOffset,
            focusRequester = focusRequester,
            onPreviewKey = { false },
            completion = app.completion,
            onCompletionPick = { idx -> app.acceptCompletion(idx) },
            onCompletionSelect = { idx -> app.selectCompletion(idx) },
            onEditorFocusLost = { app.dismissCompletion() },
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun EditorBreadcrumb(app: AppState, tab: TabState, palette: EditorPalette) {
    val relPath = remember(tab.path, app.workspaceRoot.absolutePath) {
        val p = tab.path
        if (p == null) "未保存的标签"
        else runCatching {
            val ws = app.workspaceRoot.toPath()
            val tp = File(p).toPath()
            if (tp.startsWith(ws)) ws.relativize(tp).toString() else p
        }.getOrDefault(p)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .height(30.dp)
            .background(palette.editorBackground)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            Icons.Rounded.Description, null,
            tint = palette.languageColor(tab.language),
            modifier = Modifier.size(13.dp)
        )
        Text(
            relPath.replace('\\', '/'),
            color = palette.onSurfaceVariant.copy(alpha = 0.85f),
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (tab.dirty) Pill("未保存", palette, accent = true)
        Pill(tab.language.label, palette)
    }
    HorizontalDivider(color = palette.hairlineSoft)
}

@Composable
private fun EmptyState(app: AppState, palette: EditorPalette, onOpenFile: () -> Unit, onOpenFolder: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            LogoMark(60.dp, palette)
            Spacer(Modifier.height(2.dp))
            Text("久安编辑器", color = palette.onBackground, fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text("Windows 桌面代码编辑器 · Compose Multiplatform", color = palette.onSurfaceVariant, fontSize = 12.5.sp)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                PrimaryButton("新建标签", palette, { app.newTab() }, icon = Icons.Rounded.Add, height = 36.dp)
                GhostButton("打开文件", palette, onOpenFile, icon = Icons.Rounded.FolderOpen)
                GhostButton("打开文件夹", palette, onOpenFolder, icon = Icons.Rounded.Folder)
            }
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Kbd("Ctrl+N", palette); Text("新建", color = palette.onSurfaceVariant, fontSize = 11.sp)
                Spacer(Modifier.width(6.dp))
                Kbd("Ctrl+O", palette); Text("打开", color = palette.onSurfaceVariant, fontSize = 11.sp)
                Spacer(Modifier.width(6.dp))
                Kbd("F5", palette); Text("运行", color = palette.onSurfaceVariant, fontSize = 11.sp)
            }
        }
    }
}

// ======================== 输出面板 ========================

@Composable
private fun OutputPanel(app: AppState, palette: EditorPalette) {
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    LaunchedEffect(app.output.size) {
        if (app.output.isNotEmpty()) {
            runCatching { listState.scrollToItem(app.output.size - 1) }
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .height(app.outputPanelHeight.dp)
            .background(palette.editorBackground)
    ) {
        // 顶部拖动条：上下拖动调整输出面板高度
        Box(
            Modifier
                .fillMaxWidth()
                .height(9.dp)
                .background(palette.surface)
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        app.outputPanelHeight =
                            (app.outputPanelHeight - dragAmount.y / density.density).coerceIn(96f, 560f)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Box(Modifier.width(42.dp).height(3.dp).background(palette.hairline, RoundedCornerShape(50)))
        }
        Row(
            Modifier.fillMaxWidth().height(34.dp).background(palette.surface).padding(start = 14.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Rounded.Terminal, null, tint = palette.accent, modifier = Modifier.size(15.dp))
            Text("输出", color = palette.onBackground, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            Pill("${app.output.size} 行", palette)
            if (app.isRunning) {
                StatusDot(palette.successColor, size = 6.dp)
                Text("运行中…", color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.weight(1f))
            BarButton("清空", palette, { app.clearOutput() }, icon = Icons.Rounded.Delete, compact = true)
            BarButton("隐藏", palette, { app.showOutput = false }, icon = Icons.Rounded.Close, compact = true)
        }
        HorizontalDivider(color = palette.hairlineSoft)
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp),
            state = listState
        ) {
            items(app.output.size) { index ->
                val line = app.output[index]
                Row(verticalAlignment = Alignment.Top) {
                    if (line.isError) {
                        StatusDot(palette.dangerColor, size = 5.dp, modifier = Modifier.padding(top = 7.dp, end = 8.dp))
                    } else {
                        Spacer(Modifier.width(13.dp))
                    }
                    Text(
                        line.text.ifEmpty { " " },
                        color = if (line.isError) palette.dangerColor else palette.onBackground.copy(alpha = 0.92f),
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 19.sp
                    )
                }
            }
        }
    }
}

// ======================== 快捷符号栏 ========================

@Composable
private fun SymbolBar(app: AppState, palette: EditorPalette) {
    val items = app.symbols.split(' ').filter { it.isNotBlank() }
    Column(Modifier.fillMaxWidth()) {
        HorizontalDivider(color = palette.hairlineSoft)
        Row(
            Modifier
                .fillMaxWidth()
                .background(palette.surface)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { s ->
                SymbolChip(palette, s) { app.insertText(s) }
            }
        }
    }
}

@Composable
private fun SymbolChip(palette: EditorPalette, text: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val scale = rememberLiquidScale(interaction, hoverScale = 1.07f, pressScale = 0.9f)
    val bg by animateColorAsState(
        if (hovered) palette.accentSoft else palette.surfaceVariant.copy(alpha = 0.55f),
        label = "chipBg"
    )
    val fg by animateColorAsState(if (hovered) palette.accent else palette.onBackground, label = "chipFg")
    Surface(
        color = bg,
        shape = RoundedCornerShape(7.dp),
        border = BorderStroke(1.dp, if (hovered) palette.accentBorder else palette.hairlineSoft),
        modifier = Modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
    ) {
        Box(
            Modifier
                .hoverable(interaction)
                .clickable(interactionSource = interaction, indication = null, onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(text, color = fg, fontSize = 12.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)
        }
    }
}

// ======================== 状态栏 ========================

@Composable
private fun StatusBar(app: AppState, palette: EditorPalette) {
    val tab = app.active
    val (line, col) = if (tab != null) lineColOf(tab.text, app.fieldValue.selection.start) else (1 to 1)
    Column {
        HorizontalDivider(color = palette.hairlineSoft)
        Row(
            Modifier
                .fillMaxWidth()
                .height(26.dp)
                .background(palette.surface)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val dirty = tab?.dirty == true
            val autoSaved = tab != null && !dirty && app.lastAutoSaveTabId == tab.id && app.lastAutoSaveTime.isNotEmpty()
            StatusDot(
                when {
                    app.isRunning -> palette.successColor
                    dirty -> palette.accent
                    autoSaved -> palette.successColor
                    else -> palette.successColor.copy(alpha = 0.8f)
                },
                size = 6.dp
            )
            Text(
                when {
                    app.isRunning -> "运行中…"
                    dirty -> "未保存"
                    autoSaved -> "已自动保存 ${app.lastAutoSaveTime}"
                    tab != null -> "已保存"
                    else -> "就绪"
                },
                color = when {
                    app.isRunning -> palette.accent
                    dirty -> palette.accent
                    autoSaved -> palette.successColor
                    else -> palette.onSurfaceVariant
                },
                fontSize = 11.sp,
                fontWeight = if (app.isRunning || dirty) FontWeight.SemiBold else FontWeight.Normal
            )
            VDivider(palette, height = 12.dp)
            Text("行 $line，列 $col", color = palette.onSurfaceVariant, fontSize = 11.sp)
            if (tab != null && !app.fieldValue.selection.collapsed) {
                val selLen = app.fieldValue.selection.max - app.fieldValue.selection.min
                Text("已选 $selLen", color = palette.onSurfaceVariant, fontSize = 11.sp)
            }
            Spacer(Modifier.weight(1f))
            Text(tab?.language?.label ?: "—", color = palette.onSurfaceVariant, fontSize = 11.sp)
            VDivider(palette, height = 12.dp)
            Text("UTF-8", color = palette.onSurfaceVariant, fontSize = 11.sp)
            VDivider(palette, height = 12.dp)
            Text("字号 ${app.fontSizeSp}", color = palette.onSurfaceVariant, fontSize = 11.sp)
            VDivider(palette, height = 12.dp)
            Text(
                tab?.path ?: "未保存到磁盘",
                color = palette.onSurfaceVariant,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 380.dp)
            )
        }
    }
}