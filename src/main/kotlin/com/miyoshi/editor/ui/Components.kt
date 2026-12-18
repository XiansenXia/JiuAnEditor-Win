package com.miyoshi.editor.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.miyoshi.editor.AppState
import kotlinx.coroutines.delay

/** 紧凑输入框（工具栏 / 搜索条 / 对话框通用）：聚焦时描边变为强调色 */
@Composable
fun CompactTextField(
    value: String,
    onValueChange: (String) -> Unit,
    palette: EditorPalette,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = true,
    onKeyEvent: ((KeyEvent) -> Boolean)? = null,
    fontSize: Int = 13,
    focusRequester: FocusRequester? = null,
    leadingIcon: ImageVector? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(9.dp)
    val borderColor by animateColorAsState(if (focused) palette.accent else palette.hairline)
    val bg by animateColorAsState(if (focused) palette.surface else palette.surfaceVariant.copy(alpha = 0.6f))
    Row(
        modifier
            .background(bg, shape)
            .border(if (focused) 1.5.dp else 1.dp, borderColor, shape)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (leadingIcon != null) {
            Icon(leadingIcon, contentDescription = null, tint = if (focused) palette.accent else palette.onSurfaceVariant, modifier = Modifier.size(15.dp))
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty() && placeholder.isNotEmpty()) {
                Text(placeholder, color = palette.onSurfaceVariant.copy(alpha = 0.6f), fontSize = fontSize.sp, maxLines = 1)
            }
            var fieldModifier: Modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp))
            if (focusRequester != null) fieldModifier = fieldModifier.focusRequester(focusRequester)
            if (onKeyEvent != null) fieldModifier = fieldModifier.onPreviewKeyEvent(onKeyEvent)
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                textStyle = TextStyle(color = palette.onBackground, fontSize = fontSize.sp),
                cursorBrush = SolidColor(palette.accent),
                interactionSource = interaction,
                modifier = fieldModifier
            )
        }
    }
}

/** 工具栏 / 菜单里的扁平按钮：悬停有底色动画，filled 为强调色柔和胶囊（开关态） */
@Composable
fun BarButton(
    text: String,
    palette: EditorPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    filled: Boolean = false,
    compact: Boolean = false
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val scale = rememberLiquidScale(interaction, hoverScale = 1.035f, pressScale = 0.93f)
    val shape = RoundedCornerShape(8.dp)
    val bg by animateColorAsState(
        when {
            !enabled -> Color.Transparent
            filled -> palette.accentSoft
            hovered -> palette.hoverBg
            else -> Color.Transparent
        },
        label = "barBtnBg"
    )
    val fg = when {
        !enabled -> palette.onSurfaceVariant.copy(alpha = 0.4f)
        filled -> palette.accent
        else -> palette.onBackground
    }
    Surface(
        color = bg,
        shape = shape,
        border = if (filled && enabled) BorderStroke(1.dp, palette.accentBorder) else null,
        modifier = modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
    ) {
        Row(
            Modifier
                .hoverable(interaction)
                .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
                .padding(horizontal = if (compact) 8.dp else 10.dp, vertical = if (compact) 5.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(if (compact) 15.dp else 16.dp))
            }
            if (text.isNotEmpty()) {
                Text(
                    text,
                    color = fg,
                    fontSize = if (compact) 12.sp else 13.sp,
                    maxLines = 1,
                    fontWeight = if (filled) FontWeight.SemiBold else FontWeight.Medium
                )
            }
        }
    }
}

/** 小标签（状态栏 / 属性 badge） */
@Composable
fun Pill(text: String, palette: EditorPalette, accent: Boolean = false, modifier: Modifier = Modifier) {
    Surface(
        color = if (accent) palette.accentSoft else palette.surfaceVariant.copy(alpha = 0.8f),
        shape = RoundedCornerShape(50),
        border = if (accent) BorderStroke(1.dp, palette.accentBorder) else BorderStroke(1.dp, palette.hairlineSoft),
        modifier = modifier
    ) {
        Text(
            text,
            color = if (accent) palette.accent else palette.onSurfaceVariant,
            fontSize = 10.5.sp,
            fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

/** 统一样式的弹窗容器：渐变强调条 + 标题 + 关闭按钮 + 可滚动内容 */
@Composable
fun AppDialog(
    title: String,
    palette: EditorPalette,
    onDismiss: () -> Unit,
    width: Dp = 480.dp,
    maxHeight: Dp = 640.dp,
    icon: ImageVector? = null,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        // 液态弹性入场：从略小尺寸弹性生长并上浮
        LiquidEntrance(animationKey = Unit, scaleFrom = 0.86f, translateYFrom = 24f) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.hairline),
                shadowElevation = 24.dp,
                modifier = Modifier.width(width)
            ) {
                Column(Modifier.heightIn(max = maxHeight)) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 16.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.width(4.dp).height(18.dp).background(palette.accentGradient, RoundedCornerShape(50))
                    )
                    Spacer(Modifier.width(10.dp))
                    if (icon != null) {
                        Icon(icon, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(7.dp))
                    }
                    Text(
                        title,
                        color = palette.onBackground,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                        maxLines = 1
                    )
                    CloseCircleButton(palette, onDismiss)
                }
                HorizontalDivider(color = palette.hairlineSoft)
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 18.dp),
                    content = content
                )
                if (footer != null) {
                    HorizontalDivider(color = palette.hairlineSoft)
                    Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                        footer()
                    }
                }
                }
            }
        }
    }
}

/** 圆形关闭按钮（弹窗标题栏 / 搜索条） */
@Composable
fun CloseCircleButton(palette: EditorPalette, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val scale = rememberLiquidScale(interaction, hoverScale = 1.1f, pressScale = 0.85f)
    val rotation by animateFloatAsState(
        if (hovered) 90f else 0f,
        spring(dampingRatio = 0.55f, stiffness = 480f),
        label = "closeRotate"
    )
    val bg by animateColorAsState(if (hovered) palette.hoverBg else Color.Transparent, label = "closeBg")
    Box(
        modifier
            .size(28.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                rotationZ = rotation
            }
            .background(bg, RoundedCornerShape(50))
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = palette.onSurfaceVariant, modifier = Modifier.size(16.dp))
    }
}

/** 对话框底部按钮行（右对齐） */
@Composable
fun DialogButtons(content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically
    ) { content() }
}

/** 全局轻提示（Toast 等价）：胶囊样式 + 状态圆点 */
@Composable
fun ToastHost(app: AppState, palette: EditorPalette) {
    val text = app.toastText
    if (text != null) {
        val seq = app.toastSeq
        LaunchedEffect(seq) {
            delay(2800)
            if (app.toastSeq == seq) app.toastText = null
        }
        Box(Modifier.fillMaxSize().padding(bottom = 64.dp), contentAlignment = Alignment.BottomCenter) {
            val isErr = app.toastError
            LiquidEntrance(animationKey = seq, scaleFrom = 0.72f, translateYFrom = 26f) {
            Surface(
                color = if (isErr) Color(0xFF3B1214) else palette.surface,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, if (isErr) Color(0xFFEF4444).copy(alpha = 0.7f) else palette.accentBorder),
                shadowElevation = 14.dp
            ) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusDot(if (isErr) Color(0xFFF87171) else palette.accent, size = 7.dp)
                    Text(
                        text,
                        color = if (isErr) Color(0xFFFFE4E4) else palette.onBackground,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            }
        }
    }
}