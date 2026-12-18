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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.miyoshi.editor.AppState
import com.miyoshi.editor.doc.ApiDocEntry
import com.miyoshi.editor.doc.ApiDocStore
import com.miyoshi.editor.doc.GROUP_AGG
import com.miyoshi.editor.doc.GROUP_CUSTOM
import com.miyoshi.editor.doc.GROUP_GG
import com.miyoshi.editor.translate.Translator
import javax.swing.SwingUtilities

/** 中译英弹窗（移植自 Android TranslateDialog） */
@Composable
fun TranslateDialog(palette: EditorPalette, onDismiss: () -> Unit) {
    var source by remember { mutableStateOf("") }
    var identifier by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Translator.Result?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun startTranslate() {
        if (busy || source.isBlank()) return
        busy = true
        error = null
        result = null
        val text = source
        val ident = identifier
        Thread({
            val r = runCatching { Translator.translate(text, ident) }
            SwingUtilities.invokeLater {
                busy = false
                r.onSuccess { result = it }.onFailure { error = it.message ?: it.javaClass.simpleName }
            }
        }, "translate").start()
    }

    AppDialog(
        "中译英（变量 / 函数命名）", palette, onDismiss, width = 580.dp,
        footer = { DialogButtons { DialogPrimaryButton("关闭", palette, onDismiss) } }
    ) {
        Text(
            "把中文描述翻译成英文，用于变量名 / 函数名 / 注释。优先走自建 LibreTranslate，不可用时回退内置词库。",
            color = palette.onSurfaceVariant, fontSize = 12.sp, lineHeight = 18.sp
        )
        Spacer(Modifier.height(10.dp))
        CompactTextField(
            value = source,
            onValueChange = { source = it },
            palette = palette,
            modifier = Modifier.fillMaxWidth().height(92.dp),
            placeholder = "输入中文，例如：获取用户金币数量",
            singleLine = false
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.clickable { identifier = !identifier }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = identifier,
                    onCheckedChange = { identifier = it },
                    colors = CheckboxDefaults.colors(checkedColor = palette.accent)
                )
                Text("标识符模式（转成合法变量名）", color = palette.onBackground, fontSize = 13.sp)
            }
            Spacer(Modifier.weight(1f))
            PrimaryButton("翻译", palette, { startTranslate() }, enabled = !busy && source.isNotBlank(), height = 34.dp)
        }
        Spacer(Modifier.height(8.dp))
        if (busy) {
            Text("翻译中…", color = palette.onSurfaceVariant, fontSize = 13.sp)
        }
        error?.let {
            Text("翻译失败：$it", color = palette.dangerColor, fontSize = 13.sp)
        }
        result?.let { r ->
            Surface(
                color = palette.surfaceVariant.copy(alpha = 0.55f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, palette.hairlineSoft),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(if (r.online) palette.successColor else palette.accent, size = 6.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (r.online) "联机翻译" else "本地词库",
                            color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        BarButton("复制", palette, { copyToClipboard(r.text) }, compact = true)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(r.text, color = palette.onBackground, fontSize = 14.sp, fontFamily = FontFamily.Monospace)
                    if (r.note.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(r.note, color = palette.onSurfaceVariant, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

/** API 文档中心：内置 gg / agg 函数与常量 + 用法说明 + 用户自定义条目 */
@Composable
fun ApiDocDialog(app: AppState, palette: EditorPalette, onDismiss: () -> Unit) {
    var filter by remember { mutableStateOf("") }
    var group by remember { mutableStateOf("all") }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }

    var newName by remember { mutableStateOf("") }
    var newSig by remember { mutableStateOf("") }
    var newDesc by remember { mutableStateOf("") }
    var newFn by remember { mutableStateOf(true) }

    val customList = ApiDocStore.custom.toList()
    val all: List<ApiDocEntry> = ApiDocStore.builtin + customList
    val f = filter.trim().lowercase()
    val filtered = all.filter { e ->
        (group == "all" || e.group == group) &&
            (f.isEmpty() || e.name.lowercase().contains(f) || e.signature.lowercase().contains(f) || e.desc.lowercase().contains(f))
    }.sortedWith(compareBy({ it.rank }, { it.name.lowercase() }))

    val selected: ApiDocEntry? = all.firstOrNull { it.id == selectedId } ?: filtered.firstOrNull()

    AppDialog(
        "API 文档 · GameGuardian Lua", palette, onDismiss, width = 800.dp, maxHeight = 690.dp,
        footer = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("共 ${all.size} 项（官方 + AGG + 自定义）", color = palette.onSurfaceVariant, fontSize = 11.sp, modifier = Modifier.weight(1f))
                DialogPrimaryButton("关闭", palette, onDismiss)
            }
        }
    ) {
        // 过滤栏
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CompactTextField(
                value = filter,
                onValueChange = { filter = it },
                palette = palette,
                modifier = Modifier.weight(1f),
                placeholder = "搜索函数 / 常量，例如 toast、内存、searchNumber"
            )
            BarButton("全部", palette, { group = "all" }, compact = true, filled = group == "all")
            BarButton("官方 gg", palette, { group = GROUP_GG }, compact = true, filled = group == GROUP_GG)
            BarButton("AGG 扩展", palette, { group = GROUP_AGG }, compact = true, filled = group == GROUP_AGG)
            BarButton("自定义", palette, { group = GROUP_CUSTOM }, compact = true, filled = group == GROUP_CUSTOM)
            BarButton("＋ 新增", palette, { adding = !adding }, compact = true, filled = adding)
        }
        Spacer(Modifier.height(10.dp))

        // 新增自定义表单
        if (adding) {
            Surface(
                color = palette.surfaceVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, palette.accentBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("新增自定义 API", color = palette.onBackground, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CompactTextField(newName, { newName = it }, palette, Modifier.weight(1f), placeholder = "名称，如 myFunc")
                        CompactTextField(newSig, { newSig = it }, palette, Modifier.weight(2f), placeholder = "签名，如 gg.myFunc(value)")
                    }
                    CompactTextField(newDesc, { newDesc = it }, palette, Modifier.fillMaxWidth(), placeholder = "说明")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = newFn,
                            onCheckedChange = { newFn = it },
                            colors = CheckboxDefaults.colors(checkedColor = palette.accent)
                        )
                        Text("是函数（取消勾选表示常量）", color = palette.onSurfaceVariant, fontSize = 12.sp)
                        Spacer(Modifier.weight(1f))
                        GhostButton("取消", palette, { adding = false })
                        Spacer(Modifier.width(8.dp))
                        DialogPrimaryButton("保存", palette, onClick = {
                            if (newName.isBlank()) {
                                app.toast("名称不能为空", true)
                            } else {
                                ApiDocStore.add(newName, newSig, newDesc, newFn)
                                newName = ""; newSig = ""; newDesc = ""; adding = false
                                app.toast("已保存到自定义 API")
                            }
                        })
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        Row(Modifier.fillMaxWidth().height(420.dp)) {
            // 左侧列表
            Column(
                Modifier
                    .width(292.dp)
                    .fillMaxHeight()
                    .background(palette.background, RoundedCornerShape(12.dp))
                    .border(1.dp, palette.hairlineSoft, RoundedCornerShape(12.dp))
            ) {
                if (filtered.isEmpty()) {
                    Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        Text("没有匹配的 API", color = palette.onSurfaceVariant, fontSize = 12.sp)
                    }
                } else {
                    LazyColumn(Modifier.fillMaxWidth().padding(6.dp)) {
                        items(filtered, key = { it.id }) { e ->
                            val isSel = selected?.id == e.id
                            val interaction = remember(e.id) { MutableInteractionSource() }
                            val hovered by interaction.collectIsHoveredAsState()
                            val name = if (e.builtin) "gg.${e.name}" else e.name
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .background(
                                        when {
                                            isSel -> palette.accentSoft
                                            hovered -> palette.hoverBg
                                            else -> Color.Transparent
                                        },
                                        RoundedCornerShape(8.dp)
                                    )
                                    .hoverable(interaction)
                                    .clickable(interactionSource = interaction, indication = null) { selectedId = e.id }
                                    .padding(horizontal = 10.dp, vertical = 7.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        name,
                                        color = if (isSel) palette.accent else palette.onBackground,
                                        fontSize = 13.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1
                                    )
                                    if (e.group == GROUP_AGG) Pill("AGG", palette)
                                    if (e.group == GROUP_CUSTOM) Pill("自定义", palette, accent = true)
                                }
                                if (e.isFunction && e.signature.isNotBlank() && e.signature != name) {
                                    Text(
                                        e.signature,
                                        color = palette.onSurfaceVariant,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.width(12.dp))

            // 右侧详情
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(palette.background, RoundedCornerShape(12.dp))
                    .border(1.dp, palette.hairlineSoft, RoundedCornerShape(12.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp)
            ) {
                if (selected == null) {
                    Text("在左侧选择一个 API 查看详情", color = palette.onSurfaceVariant, fontSize = 13.sp)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (selected.builtin) "gg.${selected.name}" else selected.name,
                            color = palette.onBackground, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f)
                        )
                        Pill(
                            when (selected.group) {
                                GROUP_GG -> if (selected.isFunction) "官方函数" else "官方常量"
                                GROUP_AGG -> "AGG 扩展"
                                else -> if (selected.isFunction) "自定义函数" else "自定义常量"
                            },
                            palette,
                            accent = selected.group == GROUP_CUSTOM
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        color = palette.editorBackground,
                        shape = RoundedCornerShape(9.dp),
                        border = BorderStroke(1.dp, palette.hairlineSoft),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            selected.signature.ifBlank { selected.name },
                            color = palette.editorText, fontSize = 13.sp, fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    val key = selected.name.removePrefix("gg.")
                    val note = if (selected.builtin) ApiDocStore.notes[key] else null
                    Text(
                        note?.desc?.takeIf { it.isNotBlank() } ?: selected.desc.ifBlank { "（暂无说明）" },
                        color = palette.onBackground, fontSize = 13.sp, lineHeight = 21.sp
                    )
                    if (note != null && note.params.isNotBlank()) {
                        Spacer(Modifier.height(12.dp))
                        SectionTitle("参数", palette)
                        Spacer(Modifier.height(4.dp))
                        Text(note.params, color = palette.onBackground, fontSize = 12.sp, lineHeight = 20.sp)
                    }
                    if (note != null && note.returns.isNotBlank()) {
                        Spacer(Modifier.height(12.dp))
                        SectionTitle("返回", palette)
                        Spacer(Modifier.height(4.dp))
                        Text(note.returns, color = palette.onBackground, fontSize = 12.sp, lineHeight = 20.sp)
                    }
                    if (note != null && note.example.isNotBlank()) {
                        Spacer(Modifier.height(12.dp))
                        SectionTitle("示例", palette)
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            color = palette.editorBackground,
                            shape = RoundedCornerShape(9.dp),
                            border = BorderStroke(1.dp, palette.hairlineSoft),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                note.example.trim(),
                                color = palette.editorText, fontSize = 12.sp, fontFamily = FontFamily.Monospace,
                                lineHeight = 19.sp, modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    if (selected.builtin && note == null) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "本项目只收录接口名与调用写法；参数细节与行为说明请查阅 GameGuardian 官方文档。",
                            color = palette.onSurfaceVariant, fontSize = 12.sp, lineHeight = 19.sp
                        )
                    }
                    if (selected.group == GROUP_CUSTOM) {
                        Spacer(Modifier.height(14.dp))
                        GhostButton("删除这条自定义 API", palette, {
                            ApiDocStore.remove(selected.id)
                            selectedId = null
                            app.toast("已删除")
                        }, danger = true)
                    }
                }
            }
        }
    }
}