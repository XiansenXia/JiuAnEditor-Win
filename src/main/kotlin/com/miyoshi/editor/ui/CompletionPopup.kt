package com.miyoshi.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.miyoshi.editor.CompletionCandidate
import com.miyoshi.editor.CompletionKind
import com.miyoshi.editor.CompletionPopupState

/** 补全浮层尺寸常量（CodeEditorView 计算锚点与翻转时共用） */
val COMPLETION_POPUP_WIDTH = 372.dp
val COMPLETION_ROW_HEIGHT = 46.dp
val COMPLETION_MAX_ROWS = 7
val COMPLETION_FOOTER_HEIGHT = 26.dp

private fun kindColor(palette: EditorPalette, kind: CompletionKind): Color = when (kind) {
    CompletionKind.FUNCTION -> palette.accent
    CompletionKind.KEYWORD -> palette.accentAlt
    CompletionKind.FIELD -> if (palette.dark) Color(0xFFFBBF24) else Color(0xFFD97706)
    CompletionKind.VARIABLE -> if (palette.dark) Color(0xFF38BDF8) else Color(0xFF0284C7)
    CompletionKind.MODULE -> if (palette.dark) Color(0xFFF472B6) else Color(0xFFDB2777)
    CompletionKind.CLASS -> palette.successColor
    CompletionKind.MEMBER -> palette.onSurfaceVariant
}

private fun subtitleOf(item: CompletionCandidate): String {
    val sb = StringBuilder()
    val sig = item.signature.trim()
    if (sig.isNotEmpty() && sig != item.name && sig != "${item.name}()" && sig != ".${item.name}") {
        sb.append(sig)
    }
    if (item.detail.isNotBlank()) {
        if (sb.isNotEmpty()) sb.append("  ·  ")
        sb.append(item.detail)
    }
    return sb.toString()
}

/**
 * 自动补全浮层：圆角卡片 + 类型徽标 + 名称/签名两行列表 + 底部快捷键提示。
 * 纯指针事件（pointerInput + detectTapGestures）不会抢走输入框焦点。
 */
@Composable
fun CompletionPopup(
    completion: CompletionPopupState,
    palette: EditorPalette,
    onPick: (Int) -> Unit,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    val listState = rememberLazyListState()
    val rows = minOf(completion.items.size, COMPLETION_MAX_ROWS)
    // 浮层刚弹出时鼠标可能恰好静止在其范围内：只有检测到指针真实位移后，悬停才切换选中项
    val hoverSelectEnabled = remember { mutableStateOf(false) }
    val lastPointerPos = remember { mutableStateOf<Offset?>(null) }
    val rootHoverTracker: Modifier = Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val ev = awaitPointerEvent(PointerEventPass.Initial)
                if (ev.type == PointerEventType.Move) {
                    val p = ev.changes.firstOrNull()?.position ?: continue
                    val prev = lastPointerPos.value
                    if (prev != null && (p - prev).getDistance() > 0.5f) hoverSelectEnabled.value = true
                    lastPointerPos.value = p
                }
            }
        }
    }

    LaunchedEffect(completion.selected, completion.items.size) {
        val sel = completion.selected
        if (sel !in completion.items.indices) return@LaunchedEffect
        // 只在选中项不在可视范围内时滚动：鼠标悬停选中已可见行时不再滚动，
        // 避免“滚动 → 指针落到新行 → 悬停改选中 → 再滚动”的连锁跳选。
        val info = listState.layoutInfo
        val selVisible = info.visibleItemsInfo.any { it.index == sel && it.offset >= 0 && it.offset + it.size <= info.viewportEndOffset }
        if (!selVisible) {
            listState.animateScrollToItem((sel - 2).coerceAtLeast(0))
        }
    }

    Column(
        modifier
            .then(rootHoverTracker)
            .width(COMPLETION_POPUP_WIDTH)
            .shadow(18.dp, shape, clip = false)
            .background(palette.surface, shape)
            .border(1.dp, palette.accentBorder.copy(alpha = 0.55f), shape)
            .clip(shape)
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth().height(COMPLETION_ROW_HEIGHT * rows)
        ) {
            itemsIndexed(completion.items) { index, item ->
                val selected = index == completion.selected
                val interaction = remember(index, item.name) { MutableInteractionSource() }
                val hovered by interaction.collectIsHoveredAsState()
                val currentOnSelect by rememberUpdatedState(onSelect)
                val currentOnPick by rememberUpdatedState(onPick)
                val kc = kindColor(palette, item.kind)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(COMPLETION_ROW_HEIGHT)
                        .background(
                            when {
                                selected -> palette.accentSoft
                                hovered -> palette.hoverBg
                                else -> Color.Transparent
                            }
                        )
                        .hoverable(interaction)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .pointerInput(index, completion.replaceStart, completion.items.size) {
                            detectTapGestures(onTap = { currentOnPick(index) })
                        }
                        // 只有指针真正移动过且继续悬停时才切换选中项
                        .pointerInput(index, completion.replaceStart, completion.items.size) {
                            awaitPointerEventScope {
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    if (ev.type == PointerEventType.Move && hoverSelectEnabled.value) currentOnSelect(index)
                                }
                            }
                        },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .width(2.5.dp)
                            .fillMaxHeight()
                            .background(if (selected) palette.accent else Color.Transparent)
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier
                            .size(24.dp)
                            .background(kc.copy(alpha = if (selected) 0.24f else 0.13f), RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(item.kind.badge, color = kc, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(9.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                item.name,
                                color = if (selected) palette.accent else palette.onBackground,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (item.call) {
                                Text(
                                    "()",
                                    color = palette.onSurfaceVariant.copy(alpha = 0.7f),
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                        val sub = subtitleOf(item)
                        if (sub.isNotEmpty()) {
                            Text(
                                sub,
                                color = palette.onSurfaceVariant.copy(alpha = if (selected) 0.95f else 0.8f),
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        item.kind.label,
                        color = kc.copy(alpha = if (selected) 1f else 0.75f),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                    Spacer(Modifier.width(10.dp))
                }
            }
        }
        HorizontalDivider(color = palette.hairlineSoft)
        Row(
            Modifier
                .fillMaxWidth()
                .height(COMPLETION_FOOTER_HEIGHT)
                .background(palette.surfaceVariant.copy(alpha = 0.35f))
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "↑↓ 选择 · Enter / Tab 补全 · Esc 关闭",
                color = palette.onSurfaceVariant.copy(alpha = 0.85f),
                fontSize = 9.5.sp,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            Text(
                "${completion.selected + 1} / ${completion.items.size}",
                color = palette.onSurfaceVariant.copy(alpha = 0.85f),
                fontSize = 9.5.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1
            )
        }
    }
}