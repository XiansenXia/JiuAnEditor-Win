package com.miyoshi.editor.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 文件选择弹窗的三种模式 */
enum class FilePickerMode { OPEN, SAVE, DIR }

/** 一次文件/文件夹选择请求（由 MainScreen 状态驱动，避免阻塞 AWT/Swing 原生对话框） */
class FilePickerRequest(
    val mode: FilePickerMode,
    val title: String,
    val startDir: File?,
    val defaultName: String = "",
    val shortcuts: List<Pair<String, File>> = emptyList(),
    val onResult: (File?) -> Unit
)

private val CODE_EXTS = setOf(
    "gglua", "lua", "c", "h", "cpp", "cc", "cxx", "hpp", "hh", "py", "java",
    "txt", "md", "json", "js", "ts", "kt", "xml", "sh", "bat", "cfg", "ini"
)

private fun isCodeFile(f: File): Boolean = f.extension.lowercase() in CODE_EXTS

private fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}

private fun formatTime(ms: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(ms))

/**
 * 现代风格的文件 / 文件夹选择弹窗（替代原先的 Swing JFileChooser 与 AWT FileDialog）。
 *  - 左侧快速访问：常用位置 + 工作区 + 磁盘分区；
 *  - 顶部可编辑路径栏 + 上一级 / 刷新 / 新建文件夹；
 *  - 双击文件夹进入，双击文件直接确认；单击选中；
 *  - OPEN / SAVE / DIR 三种模式共用同一个外观。
 */
@Composable
fun FileBrowserDialog(
    palette: EditorPalette,
    request: FilePickerRequest,
    onDismiss: () -> Unit,
    onConfirm: (File) -> Unit
) {
    val home = File(System.getProperty("user.home") ?: "C:\\")
    fun existingDir(f: File?): File? = f?.takeIf { it.isDirectory }
    var currentDir by remember {
        mutableStateOf(
            existingDir(request.startDir)
                ?: existingDir(home)
                ?: File.listRoots().firstOrNull()
                ?: home
        )
    }
    var pathText by remember { mutableStateOf(currentDir.absolutePath) }
    var pathError by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<File?>(null) }
    var fileName by remember { mutableStateOf(request.defaultName) }
    var refreshTick by remember { mutableStateOf(0) }
    var codeOnly by remember { mutableStateOf(request.mode != FilePickerMode.DIR) }

    fun navigateTo(dir: File) {
        if (!dir.isDirectory) return
        currentDir = dir
        pathText = dir.absolutePath
        pathError = false
        selected = null
        refreshTick++
    }

    fun createFolder() {
        var i = 1
        var name = "新建文件夹"
        while (File(currentDir, name).exists()) {
            i++
            name = "新建文件夹 ($i)"
        }
        runCatching { File(currentDir, name).mkdirs() }
        refreshTick++
        selected = File(currentDir, name)
    }

    // ---------- 数据 ----------
    val places: List<Triple<String, ImageVector, File>> = remember(request) {
        val out = ArrayList<Triple<String, ImageVector, File>>()
        val seen = HashSet<String>()
        fun add(label: String, icon: ImageVector, dir: File?) {
            if (dir == null || !dir.isDirectory) return
            val key = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
            if (seen.add(key)) out.add(Triple(label, icon, dir))
        }
        request.shortcuts.forEach { (label, dir) -> add(label, Icons.Rounded.FolderOpen, dir) }
        add("主目录", Icons.Rounded.Home, home)
        add("桌面", Icons.Rounded.Computer, File(home, "Desktop"))
        add("文档", Icons.Rounded.Description, File(home, "Documents"))
        add("下载", Icons.Rounded.Download, File(home, "Downloads"))
        out
    }
    val roots: List<File> = remember { File.listRoots()?.toList() ?: emptyList() }

    val entries: List<FileEntryData> = remember(currentDir, refreshTick, codeOnly, request.mode) {
        val list = runCatching { currentDir.listFiles()?.toList() }.getOrNull() ?: emptyList()
        val dirs = list.filter { it.isDirectory }.sortedBy { it.name.lowercase() }.map { FileEntryData(it, true) }
        val files = if (request.mode == FilePickerMode.DIR) emptyList() else {
            list.filter { it.isFile && (!codeOnly || isCodeFile(it)) }
                .sortedBy { it.name.lowercase() }
                .map { FileEntryData(it, false) }
        }
        dirs + files
    }
    val dirCount = entries.count { it.isDir }
    val fileCount = entries.count { !it.isDir }

    Dialog(onDismissRequest = onDismiss) {
        LiquidEntrance(animationKey = Unit, scaleFrom = 0.88f, translateYFrom = 20f) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.hairline),
            shadowElevation = 24.dp,
            modifier = Modifier.width(800.dp).height(580.dp)
        ) {
            Column(Modifier.fillMaxSize()) {
                // ---------- 标题栏 ----------
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 16.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.width(4.dp).height(18.dp).background(palette.accentGradient, RoundedCornerShape(50)))
                    Spacer(Modifier.width(10.dp))
                    Icon(
                        when (request.mode) {
                            FilePickerMode.DIR -> Icons.Rounded.FolderOpen
                            FilePickerMode.SAVE -> Icons.Rounded.Description
                            FilePickerMode.OPEN -> Icons.Rounded.Folder
                        },
                        null, tint = palette.accent, modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(request.title, color = palette.onBackground, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    CloseCircleButton(palette, onDismiss)
                }
                HorizontalDivider(color = palette.hairlineSoft)

                Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp)) {
                    // ---------- 路径栏 ----------
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BarButton(
                            "", palette,
                            onClick = { currentDir.parentFile?.let { navigateTo(it) } },
                            icon = Icons.Rounded.ArrowUpward,
                            enabled = currentDir.parentFile != null,
                            modifier = Modifier.border(1.dp, palette.hairline, RoundedCornerShape(8.dp))
                        )
                        CompactTextField(
                            value = pathText,
                            onValueChange = { pathText = it; pathError = false },
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            placeholder = "输入路径后回车跳转",
                            fontSize = 12,
                            leadingIcon = Icons.Rounded.FolderOpen,
                            onKeyEvent = { e ->
                                if (e.type == KeyEventType.KeyDown && e.key == Key.Enter) {
                                    val f = File(pathText.trim().trim('"'))
                                    if (f.isDirectory) navigateTo(f) else pathError = true
                                    true
                                } else false
                            }
                        )
                        BarButton("", palette, { refreshTick++ }, icon = Icons.Rounded.Refresh, modifier = Modifier.border(1.dp, palette.hairline, RoundedCornerShape(8.dp)))
                        BarButton("新建文件夹", palette, { createFolder() }, icon = Icons.Rounded.CreateNewFolder, compact = true, modifier = Modifier.border(1.dp, palette.hairline, RoundedCornerShape(8.dp)))
                    }
                    Spacer(Modifier.height(10.dp))

                    // ---------- 主体：快速访问 + 文件列表 ----------
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        // 左侧位置
                        Column(
                            Modifier
                                .width(170.dp)
                                .fillMaxHeight()
                                .background(palette.background, RoundedCornerShape(12.dp))
                                .border(1.dp, palette.hairlineSoft, RoundedCornerShape(12.dp))
                                .verticalScroll(rememberScrollState())
                                .padding(8.dp)
                        ) {
                            SectionTitle("快速访问", palette, Modifier.padding(start = 6.dp, top = 2.dp, bottom = 4.dp))
                            places.forEach { (label, icon, dir) ->
                                PlaceRow(icon, label, isActive = samePath(dir, currentDir), palette) { navigateTo(dir) }
                            }
                            if (roots.isNotEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                SectionTitle("磁盘", palette, Modifier.padding(start = 6.dp, top = 2.dp, bottom = 4.dp))
                                roots.forEach { root ->
                                    val label = root.path.trimEnd('\\', '/').ifBlank { root.path }
                                    PlaceRow(Icons.Rounded.Computer, label, isActive = samePath(root, currentDir), palette) { navigateTo(root) }
                                }
                            }
                        }

                        // 右侧文件列表
                        Column(Modifier.weight(1f).fillMaxHeight()) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    if (pathError) "路径不存在或无法访问：$pathText"
                                    else "当前目录：${currentDir.name.ifBlank { currentDir.absolutePath }}  ·  $dirCount 个文件夹，$fileCount 个文件",
                                    color = if (pathError) palette.dangerColor else palette.onSurfaceVariant,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (request.mode != FilePickerMode.DIR) {
                                    BarButton("仅代码文件", palette, { codeOnly = !codeOnly }, compact = true, filled = codeOnly)
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Column(
                                Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .background(palette.background, RoundedCornerShape(12.dp))
                                    .border(1.dp, palette.hairlineSoft, RoundedCornerShape(12.dp))
                            ) {
                                if (entries.isEmpty()) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Text("此文件夹为空", color = palette.onSurfaceVariant.copy(alpha = 0.7f), fontSize = 12.sp)
                                    }
                                } else {
                                    LazyColumn(Modifier.fillMaxSize().padding(6.dp)) {
                                        items(entries, key = { it.file.absolutePath }) { entry ->
                                            FileEntryRow(
                                                palette = palette,
                                                entry = entry,
                                                selected = selected?.absolutePath == entry.file.absolutePath,
                                                onClick = {
                                                    selected = entry.file
                                                    if (!entry.isDir && request.mode == FilePickerMode.SAVE) fileName = entry.file.name
                                                },
                                                onDoubleClick = {
                                                    if (entry.isDir) navigateTo(entry.file)
                                                    else when (request.mode) {
                                                        FilePickerMode.OPEN -> onConfirm(entry.file)
                                                        FilePickerMode.SAVE -> { fileName = entry.file.name; selected = entry.file }
                                                        else -> {}
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    // ---------- 底部操作栏 ----------
                    when (request.mode) {
                        FilePickerMode.SAVE -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("文件名", color = palette.onSurfaceVariant, fontSize = 12.sp)
                            CompactTextField(
                                value = fileName,
                                onValueChange = { fileName = it },
                                palette = palette,
                                modifier = Modifier.weight(1f),
                                placeholder = "输入文件名，例如 test.lua",
                                fontSize = 13,
                                onKeyEvent = { e ->
                                    if (e.type == KeyEventType.KeyDown && e.key == Key.Enter) {
                                        val raw = fileName.trim()
                                        if (raw.isNotEmpty()) {
                                            val f = File(raw)
                                            onConfirm(if (f.isAbsolute) f else File(currentDir, raw))
                                        }
                                        true
                                    } else false
                                }
                            )
                            GhostButton("取消", palette, onDismiss)
                            DialogPrimaryButton("保存", palette, onClick = {
                                val raw = fileName.trim()
                                if (raw.isEmpty()) {
                                    // 没有输入文件名时，把焦点引导回文件名：用选中项或提示
                                } else {
                                    val f = File(raw)
                                    onConfirm(if (f.isAbsolute) f else File(currentDir, raw))
                                }
                            }, enabled = fileName.isNotBlank())
                        }
                        FilePickerMode.OPEN -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            val sel = selected
                            Text(
                                if (sel != null && sel.isFile) "已选择：${sel.absolutePath}" else "单击选中文件，双击直接打开",
                                color = palette.onSurfaceVariant, fontSize = 11.sp, maxLines = 1,
                                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                            )
                            GhostButton("取消", palette, onDismiss)
                            DialogPrimaryButton("打开", palette, onClick = { selected?.takeIf { it.isFile }?.let(onConfirm) }, enabled = selected?.isFile == true)
                        }
                        FilePickerMode.DIR -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "将使用：${currentDir.absolutePath}",
                                color = palette.onSurfaceVariant, fontSize = 11.sp, maxLines = 1,
                                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                            )
                            GhostButton("取消", palette, onDismiss)
                            DialogPrimaryButton("选择此文件夹", palette, onClick = { onConfirm(currentDir) })
                        }
                    }
                }
            }
        }
        }
    }
}

private fun samePath(a: File, b: File): Boolean = runCatching {
    a.canonicalPath == b.canonicalPath
}.getOrDefault(a.absolutePath == b.absolutePath)

@Composable
private fun PlaceRow(icon: ImageVector, label: String, isActive: Boolean, palette: EditorPalette, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val bg = when {
        isActive -> palette.accentSoft
        hovered -> palette.hoverBg
        else -> Color.Transparent
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp)
            .background(bg, RoundedCornerShape(8.dp))
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, null, tint = if (isActive) palette.accent else palette.onSurfaceVariant, modifier = Modifier.size(15.dp))
        Text(
            label,
            color = if (isActive) palette.accent else palette.onBackground,
            fontSize = 12.sp,
            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileEntryRow(
    palette: EditorPalette,
    entry: FileEntryData,
    selected: Boolean,
    onClick: () -> Unit,
    onDoubleClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val bg = when {
        selected -> palette.accentSoft
        hovered -> palette.hoverBg
        else -> Color.Transparent
    }
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp)
            .background(bg, shape)
            .hoverable(interaction)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick, onDoubleClick = onDoubleClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        val f = entry.file
        if (entry.isDir) {
            Icon(Icons.Rounded.Folder, null, tint = Color(0xFFE8B84B), modifier = Modifier.size(17.dp))
        } else {
            Icon(
                Icons.Rounded.Description, null,
                tint = palette.fileTint(f.name).let { if (it == palette.onSurfaceVariant) palette.onSurfaceVariant else it },
                modifier = Modifier.size(16.dp)
            )
        }
        Text(
            f.name,
            color = if (selected) palette.accent else palette.onBackground,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (entry.isDir) {
            Pill("文件夹", palette)
        } else {
            Text(formatSize(f.length()), color = palette.onSurfaceVariant, fontSize = 10.5.sp)
            Spacer(Modifier.width(4.dp))
            Text(formatTime(f.lastModified()), color = palette.onSurfaceVariant.copy(alpha = 0.75f), fontSize = 10.5.sp)
        }
    }
}

/** 供 FileEntryRow 使用的数据载体（避免在 Composable 签名里直接暴露局部 data class 的泛型问题） */
data class FileEntryData(val file: File, val isDir: Boolean)