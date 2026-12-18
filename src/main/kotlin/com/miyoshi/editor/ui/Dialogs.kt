package com.miyoshi.editor.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.miyoshi.editor.AppState
import com.miyoshi.editor.EditorLanguage
import com.miyoshi.editor.TabState
import com.miyoshi.editor.cpp.CppOutline
import com.miyoshi.editor.lua.LuaBlockParser
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import kotlinx.coroutines.delay

/** 复制文本到系统剪贴板（AWT） */
fun copyToClipboard(text: String) {
    runCatching {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
    }
}

/** 通用单行输入弹窗（新建文件 / 新建文件夹 / 重命名 / 跳转行 / 运行参数共用） */
@Composable
fun InputDialog(
    title: String,
    palette: EditorPalette,
    initial: String = "",
    placeholder: String = "",
    hint: String? = null,
    confirmText: String = "确定",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember(initial) { mutableStateOf(initial) }
    val inputFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(120)
        runCatching { inputFocus.requestFocus() }
    }
    fun submit() {
        onConfirm(value)
    }
    AppDialog(
        title, palette, onDismiss, width = 440.dp,
        footer = {
            DialogButtons {
                GhostButton("取消", palette, onDismiss)
                DialogPrimaryButton(confirmText, palette, { submit() })
            }
        }
    ) {
        CompactTextField(
            value = value,
            onValueChange = { value = it },
            palette = palette,
            modifier = Modifier.fillMaxWidth(),
            placeholder = placeholder,
            focusRequester = inputFocus,
            fontSize = 14,
            onKeyEvent = { e ->
                when {
                    e.type == KeyEventType.KeyDown && e.key == Key.Enter -> { submit(); true }
                    e.type == KeyEventType.KeyDown && e.key == Key.Escape -> { onDismiss(); true }
                    else -> false
                }
            }
        )
        if (hint != null) {
            Spacer(Modifier.height(10.dp))
            Text(hint, color = palette.onSurfaceVariant, fontSize = 12.sp, lineHeight = 18.sp)
        }
    }
}

/** 关闭未保存标签的确认框（保存 / 不保存 / 取消） */
@Composable
fun CloseConfirmDialog(
    tab: TabState,
    palette: EditorPalette,
    onCancel: () -> Unit,
    onDiscard: () -> Unit,
    onSave: () -> Unit
) {
    AppDialog(
        "未保存的更改", palette, onCancel, width = 450.dp,
        footer = {
            DialogButtons {
                GhostButton("取消", palette, onCancel)
                GhostButton("不保存", palette, onDiscard, danger = true)
                DialogPrimaryButton("保存", palette, onSave)
            }
        }
    ) {
        Text(
            "「${tab.fileName}」有未保存的修改，关闭前要保存吗？",
            color = palette.onBackground,
            fontSize = 14.sp,
            lineHeight = 21.sp
        )
    }
}

/** 通用确认框（删除文件等） */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmText: String,
    palette: EditorPalette,
    onCancel: () -> Unit,
    onConfirm: () -> Unit
) {
    AppDialog(
        title, palette, onCancel, width = 440.dp,
        footer = {
            DialogButtons {
                GhostButton("取消", palette, onCancel)
                DialogPrimaryButton(confirmText, palette, onConfirm, danger = true)
            }
        }
    ) {
        Text(message, color = palette.onBackground, fontSize = 14.sp, lineHeight = 21.sp)
    }
}

/** 主题选择（8 套预设 + 自定义三色，移植自 Android ThemePickerDialog） */
@Composable
fun ThemePickerDialog(app: AppState, palette: EditorPalette, onDismiss: () -> Unit) {
    var customInput by remember { mutableStateOf(app.customTheme) }
    AppDialog(
        "主题", palette, onDismiss, width = 620.dp,
        footer = { DialogButtons { DialogPrimaryButton("完成", palette, onDismiss) } }
    ) {
        EditorThemes.ALL.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { p ->
                    val selected = app.themeId == p.id
                    val interaction = remember { MutableInteractionSource() }
                    val hovered by interaction.collectIsHoveredAsState()
                    val shape = RoundedCornerShape(12.dp)
                    Surface(
                        color = p.background,
                        shape = shape,
                        border = BorderStroke(
                            if (selected) 2.dp else 1.dp,
                            if (selected) palette.accent else p.outline.copy(alpha = if (hovered) 0.9f else 0.55f)
                        ),
                        modifier = Modifier.weight(1f).hoverable(interaction).clickable(interactionSource = interaction, indication = null) {
                            app.updateSetting { themeId = p.id }
                        }
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            // 迷你代码预览
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                                    .background(p.editorBackground, RoundedCornerShape(8.dp))
                                    .border(1.dp, p.outline.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    highlightCode("local n = 42 -- 预览\nprint(\"Hi\")", EditorLanguage.GGLUA, p),
                                    fontSize = 10.sp,
                                    lineHeight = 16.sp,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 2
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    p.label,
                                    color = p.onBackground,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Box(Modifier.size(11.dp).background(p.accent, RoundedCornerShape(3.dp)))
                                    Box(Modifier.size(11.dp).background(p.onBackground, RoundedCornerShape(3.dp)))
                                    Box(Modifier.size(11.dp).background(p.surfaceVariant, RoundedCornerShape(3.dp)))
                                    Box(Modifier.size(11.dp).background(p.editorGutter, RoundedCornerShape(3.dp)))
                                }
                                if (selected) {
                                    Spacer(Modifier.width(6.dp))
                                    Box(
                                        Modifier.size(18.dp).background(p.accent, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.Check, null, tint = p.editorBackground, modifier = Modifier.size(12.dp))
                                    }
                                }
                            }
                        }
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text("自定义主题：背景, 正文, 强调色（RRGGBB，逗号分隔）", color = palette.onSurfaceVariant, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CompactTextField(
                value = customInput,
                onValueChange = { customInput = it },
                palette = palette,
                modifier = Modifier.weight(1f),
                placeholder = EditorThemes.DEFAULT_CUSTOM
            )
            BarButton("应用自定义", palette, {
                if (EditorThemes.parseHex(customInput.split(',').getOrNull(0)) != null) {
                    app.updateSetting {
                        themeId = EditorThemes.CUSTOM_ID
                        customTheme = customInput.trim()
                    }
                } else {
                    app.toast("自定义配色格式不对：应为 背景,正文,强调色 三个 RRGGBB", true)
                }
            }, filled = app.themeId == EditorThemes.CUSTOM_ID)
        }
    }
}

/** 进制转换（移植自 Android NumConverterDialog：10 ↔ 16，扩展支持二进制/八进制） */
private fun parseNumberInput(raw: String): Long? {
    var s = raw.trim().replace("_", "").replace(" ", "")
    if (s.isEmpty()) return null
    var neg = false
    if (s.startsWith("-")) { neg = true; s = s.substring(1) }
    if (s.isEmpty()) return null
    val v = runCatching {
        when {
            s.startsWith("0x", true) -> s.substring(2).toLong(16)
            s.startsWith("0b", true) -> s.substring(2).toLong(2)
            s.startsWith("0o", true) -> s.substring(2).toLong(8)
            else -> s.toLong(10)
        }
    }.getOrNull() ?: return null
    return if (neg) -v else v
}

@Composable
fun NumConverterDialog(palette: EditorPalette, onDismiss: () -> Unit) {
    var input by remember { mutableStateOf("") }
    var copied by remember { mutableStateOf<String?>(null) }
    val parsed = remember(input) { parseNumberInput(input) }
    AppDialog(
        "进制转换", palette, onDismiss, width = 500.dp,
        footer = { DialogButtons { DialogPrimaryButton("关闭", palette, onDismiss) } }
    ) {
        Text("输入十进制，或带前缀的数值：0x 十六进制 / 0b 二进制 / 0o 八进制", color = palette.onSurfaceVariant, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        CompactTextField(input, { input = it; copied = null }, palette, Modifier.fillMaxWidth(), placeholder = "例如 255 或 0xFF", fontSize = 14)
        Spacer(Modifier.height(12.dp))
        if (input.isNotBlank() && parsed == null) {
            Text("无法解析：请输入合法整数", color = palette.dangerColor, fontSize = 13.sp)
        } else if (parsed != null) {
            val v = parsed
            val rows = listOf(
                "DEC" to "十进制", "HEX" to "十六进制", "BIN" to "二进制", "OCT" to "八进制"
            )
            val values = listOf(
                v.toString(),
                "0x" + java.lang.Long.toHexString(v).uppercase(),
                "0b" + java.lang.Long.toBinaryString(v),
                "0o" + java.lang.Long.toOctalString(v)
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                rows.forEachIndexed { i, (tag, label) ->
                    val value = values[i]
                    Surface(
                        color = palette.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, palette.hairlineSoft),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Pill(tag, palette, accent = true)
                            Spacer(Modifier.width(8.dp))
                            Text(label, color = palette.onSurfaceVariant, fontSize = 11.sp, modifier = Modifier.width(52.dp))
                            Text(
                                value,
                                color = palette.onBackground,
                                fontSize = 14.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            BarButton(
                                text = if (copied == tag) "已复制" else "复制", palette, {
                                    copyToClipboard(value)
                                    copied = tag
                                },
                                icon = if (copied == tag) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                compact = true
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 函数大纲（Lua 用 LuaBlockParser，C/C++ 用 CppOutline） */
private val EditorLanguage.hasOutline: Boolean
    get() = this == EditorLanguage.GGLUA || isCppFamily

@Composable
fun OutlineDialog(app: AppState, palette: EditorPalette, onDismiss: () -> Unit) {
    val tab = app.active
    val text = tab?.text ?: ""
    val lang = tab?.language ?: EditorLanguage.GGLUA
    data class OutlineItem(val line: Int, val label: String)
    val items: List<OutlineItem> = remember(text, lang) {
        when (lang) {
            EditorLanguage.GGLUA -> LuaBlockParser.parse(text).functions.map { f ->
                OutlineItem(
                    f.startLine,
                    (if (f.isLocal) "local " else "") + "function ${f.name}()" +
                        if (f.closed) "   ·   行 ${f.startLine}–${f.endLine}" else "   ·   未闭合"
                )
            }
            EditorLanguage.C, EditorLanguage.CPP -> CppOutline.parse(text).map { f ->
                OutlineItem(
                    f.startLine,
                    "${f.name}()   ·   行 ${f.startLine}" + if (f.closed) "–${f.endLine}" else " · 未闭合"
                )
            }
            else -> emptyList()
        }
    }
    AppDialog(
        "函数大纲 · ${tab?.fileName ?: "无文件"}", palette, onDismiss, width = 580.dp, maxHeight = 600.dp,
        footer = { DialogButtons { DialogPrimaryButton("关闭", palette, onDismiss) } }
    ) {
        when {
            !lang.hasOutline -> Text(
                "当前语言（${lang.label}）暂不支持函数大纲（支持 Lua / C / C++）。",
                color = palette.onSurfaceVariant, fontSize = 13.sp
            )
            items.isEmpty() -> Text("未找到函数定义。", color = palette.onSurfaceVariant, fontSize = 13.sp)
            else -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items.forEach { item ->
                    val interaction = remember { MutableInteractionSource() }
                    val hovered by interaction.collectIsHoveredAsState()
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(if (hovered) palette.hoverBg else Color.Transparent, RoundedCornerShape(8.dp))
                            .hoverable(interaction)
                            .clickable(interactionSource = interaction, indication = null) { app.gotoLine(item.line); onDismiss() }
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Pill("L${item.line}", palette, accent = true)
                        Spacer(Modifier.width(8.dp))
                        Text(item.label, color = palette.onBackground, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }
    }
}

/** 关于 */
@Composable
fun AboutDialog(palette: EditorPalette, onDismiss: () -> Unit) {
    AppDialog(
        "关于久安编辑器", palette, onDismiss, width = 560.dp,
        footer = { DialogButtons { DialogPrimaryButton("关闭", palette, onDismiss) } }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LogoMark(48.dp, palette)
            Spacer(Modifier.width(14.dp))
            Column {
                Text("久安编辑器", color = palette.onBackground, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill("Windows 桌面版", palette, accent = true)
                    Pill("0.5.120-win", palette)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        val sections = listOf(
            "" to listOf("由 Android 工程 code-editor（0.5.120-cpp）移植到 Compose Multiplatform Desktop。"),
            "已移植" to listOf(
                "多标签代码编辑、语法高亮（Lua / C / C++ / Python / Java）、行号、当前行高亮",
                "文件菜单、资源管理器（文件树）、最近打开、会话恢复、最近标签自动保存",
                "查找替换（忽略大小写 / 整词 / 正则）、跳转行、复制行、注释切换、函数大纲",
                "格式化：Lua、Python、Java（javaparser）、C、C++",
                "运行器：Lua（LuaJ 5.2 内置）、Python（本机 py/python）、Java（本机 javac/java）、C/C++（本机 gcc/g++/clang）",
                "9 套主题（默认晴空蓝）+ 自定义主题、无边框窗口与液态动效、自动补全、自动保存、自绘文件选择器",
                "进制转换、中译英、API 文档中心（内置 gg.* 函数/常量 + 自定义条目）、GG 常驻菜单模板"
            ),
            "Android 专属、桌面版不包含的模块" to listOf(
                "悬浮球 / 悬浮面板（SYSTEM_ALERT_WINDOW 前台服务）",
                "内存工具（/proc/<pid>/mem + root 守护进程）",
                "内置 arm64 clang/lld 与 NDK 下载、APK 打包安装、ELF 清理与混淆",
                "在线更新（APK 下载安装）、云盘、内置 sh 终端"
            ),
            "开源依赖" to listOf("Kotlin、Compose Multiplatform、LuaJ、javaparser、org.json")
        )
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            sections.forEach { (header, lines) ->
                if (header.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    SectionTitle(header, palette)
                    Spacer(Modifier.height(1.dp))
                }
                lines.forEach { line ->
                    Row(verticalAlignment = Alignment.Top) {
                        if (header.isNotEmpty()) {
                            StatusDot(palette.accent, size = 4.dp, modifier = Modifier.padding(top = 7.dp, end = 7.dp))
                        }
                        Text(
                            line,
                            color = palette.onSurfaceVariant,
                            fontSize = 12.sp,
                            lineHeight = 18.sp
                        )
                    }
                }
            }
        }
    }
}