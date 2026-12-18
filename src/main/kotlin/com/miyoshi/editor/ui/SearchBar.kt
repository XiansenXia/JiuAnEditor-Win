package com.miyoshi.editor.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.miyoshi.editor.AppState
import kotlinx.coroutines.delay

/**
 * 查找 / 替换浮条（替代 Android 版的 SearchBar）。
 * 悬浮在编辑区右上角：查找输入、命中计数、忽略大小写 / 整词 / 正则开关、上一个 / 下一个、替换 / 全部替换。
 */
@Composable
fun EditorSearchBar(app: AppState, palette: EditorPalette, modifier: Modifier = Modifier) {
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(120)
        runCatching { searchFocus.requestFocus() }
    }

    fun applyQuery(newQuery: String) {
        app.searchQuery = newQuery
        app.recomputeSearch(resetIndex = true)
        if (app.searchMatches.isNotEmpty()) app.jumpToMatch(0)
    }

    fun toggleAndRefresh(block: () -> Unit) {
        block()
        app.recomputeSearch(resetIndex = true)
        if (app.searchMatches.isNotEmpty()) app.jumpToMatch(0)
    }

    val hasMatches = app.searchMatches.isNotEmpty()
    Surface(
        color = palette.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, palette.accentBorder),
        shadowElevation = 12.dp,
        modifier = modifier.width(480.dp)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // 第一行：查找 + 计数 + 选项 + 导航 + 关闭
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                CompactTextField(
                    value = app.searchQuery,
                    onValueChange = { applyQuery(it) },
                    palette = palette,
                    modifier = Modifier.weight(1f),
                    placeholder = "查找",
                    focusRequester = searchFocus,
                    leadingIcon = Icons.Rounded.Search,
                    fontSize = 13,
                    onKeyEvent = { e ->
                        when {
                            e.type == KeyEventType.KeyDown && e.key == Key.Enter -> {
                                if (e.isShiftPressed) app.prevMatch() else app.nextMatch()
                                true
                            }
                            e.type == KeyEventType.KeyDown && e.key == Key.Escape -> {
                                app.closeSearch(); true
                            }
                            else -> false
                        }
                    }
                )
                val countText = when {
                    app.searchError != null -> app.searchError!!
                    app.searchQuery.isEmpty() -> ""
                    app.searchMatches.isEmpty() -> "无匹配"
                    else -> "${app.searchIndex + 1}/${app.searchMatches.size}"
                }
                if (countText.isNotEmpty()) {
                    Surface(
                        color = when {
                            app.searchError != null || app.searchQuery.isNotEmpty() && !hasMatches -> palette.dangerColor.copy(alpha = 0.14f)
                            else -> palette.accentSoft
                        },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.widthIn(min = 44.dp)
                    ) {
                        Text(
                            countText,
                            color = when {
                                app.searchError != null || app.searchQuery.isNotEmpty() && !hasMatches -> palette.dangerColor
                                else -> palette.accent
                            },
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                BarButton("Aa", palette, { toggleAndRefresh { app.searchCaseInsensitive = !app.searchCaseInsensitive } }, compact = true, filled = app.searchCaseInsensitive)
                BarButton("整词", palette, { toggleAndRefresh { app.searchWholeWord = !app.searchWholeWord } }, compact = true, filled = app.searchWholeWord)
                BarButton(".*", palette, { toggleAndRefresh { app.searchRegex = !app.searchRegex } }, compact = true, filled = app.searchRegex)
                CloseCircleButton(palette, { app.closeSearch() })
            }
            // 第二行：替换
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                CompactTextField(
                    value = app.replaceQuery,
                    onValueChange = { app.replaceQuery = it },
                    palette = palette,
                    modifier = Modifier.weight(1f),
                    placeholder = "替换为",
                    fontSize = 13
                )
                BarButton("", palette, { app.prevMatch() }, icon = Icons.Rounded.KeyboardArrowUp, compact = true, enabled = hasMatches)
                BarButton("", palette, { app.nextMatch() }, icon = Icons.Rounded.KeyboardArrowDown, compact = true, enabled = hasMatches)
                Spacer(Modifier.width(2.dp))
                BarButton("替换", palette, { app.replaceOne() }, compact = true, enabled = hasMatches)
                BarButton("全部替换", palette, { app.replaceAll() }, compact = true, enabled = hasMatches)
            }
        }
    }
}