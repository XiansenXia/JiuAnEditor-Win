package com.miyoshi.editor.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.miyoshi.editor.EditorLanguage

/* ============================================================================
 * 设计系统扩展：从主题的 3 个基础色派生出一整套界面色板与通用控件。
 * 不修改 EditorPalette 的数据结构（保证主题持久化与 Android 版兼容），
 * 只通过扩展属性计算派生色，让 8 套预设 + 自定义主题都自动获得统一的现代外观。
 * ========================================================================== */

/** 渐变第二色（强调色的邻近色） */
val EditorPalette.accentAlt: Color
    get() = if (dark) lerp(accent, Color(0xFF38BDF8), 0.45f) else lerp(accent, Color(0xFF2563EB), 0.40f)

/** 强调渐变（Logo、主按钮、选中指示条） */
val EditorPalette.accentGradient: Brush
    get() = Brush.linearGradient(listOf(accent, accentAlt))

/** 强调色的柔和底（选中行、标签、开关态） */
val EditorPalette.accentSoft: Color
    get() = accent.copy(alpha = if (dark) 0.18f else 0.13f)

val EditorPalette.accentBorder: Color
    get() = accent.copy(alpha = 0.42f)

/** 主分割线 */
val EditorPalette.hairline: Color
    get() = outline.copy(alpha = if (dark) 0.55f else 0.78f)

/** 次要分割线 / 卡片描边 */
val EditorPalette.hairlineSoft: Color
    get() = outline.copy(alpha = if (dark) 0.32f else 0.5f)

/** 悬停底色 */
val EditorPalette.hoverBg: Color
    get() = onBackground.copy(alpha = if (dark) 0.075f else 0.055f)

val EditorPalette.dangerColor: Color
    get() = if (dark) Color(0xFFF87171) else Color(0xFFDC2626)

val EditorPalette.successColor: Color
    get() = if (dark) Color(0xFF4ADE80) else Color(0xFF16A34A)

/** 强调色上的文字色（浅色强调色用深色字，其余用白字） */
val EditorPalette.onAccentColor: Color
    get() = if (accent.luminance() > 0.55f) Color(0xFF0B1220) else Color.White

/** 文件类型对应的标识色 */
fun EditorPalette.languageColor(lang: EditorLanguage): Color = when (lang) {
    EditorLanguage.GGLUA -> accent
    EditorLanguage.PYTHON -> if (dark) Color(0xFF60A5FA) else Color(0xFF2563EB)
    EditorLanguage.JAVA -> if (dark) Color(0xFFFBBF24) else Color(0xFFD97706)
    EditorLanguage.C -> if (dark) Color(0xFF38BDF8) else Color(0xFF0284C7)
    EditorLanguage.CPP -> if (dark) Color(0xFFF472B6) else Color(0xFFDB2777)
}

/** 由文件名推断文件图标色 */
fun EditorPalette.fileTint(name: String): Color {
    val ext = name.substringAfterLast('.', "").lowercase()
    val lang = when (ext) {
        "gglua", "lua" -> EditorLanguage.GGLUA
        "py" -> EditorLanguage.PYTHON
        "java" -> EditorLanguage.JAVA
        "c", "h" -> EditorLanguage.C
        "cpp", "cc", "cxx", "hpp" -> EditorLanguage.CPP
        else -> return onSurfaceVariant
    }
    return languageColor(lang)
}

/** 品牌 Logo：渐变圆角方块 + </> */
@Composable
fun LogoMark(size: Dp, palette: EditorPalette, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(size * 0.28f)
    Box(
        modifier
            .size(size)
            .shadow(10.dp, shape, clip = false)
            .clip(shape)
            .background(palette.accentGradient, shape)
            .border(1.dp, Color.White.copy(alpha = 0.22f), shape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            "</>",
            color = palette.onAccentColor,
            fontSize = (size.value * 0.33f).sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.6).sp
        )
    }
}

/** 主按钮：渐变底 + 白字，带悬停描边与阴影 */
@Composable
fun PrimaryButton(
    text: String,
    palette: EditorPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    danger: Boolean = false,
    height: Dp = 32.dp,
    compact: Boolean = false
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val scale = rememberLiquidScale(interaction, hoverScale = 1.045f, pressScale = 0.92f)
    val shape = RoundedCornerShape(9.dp)
    val brush: Brush = when {
        !enabled -> SolidColor(palette.onSurfaceVariant.copy(alpha = 0.28f))
        danger -> Brush.linearGradient(listOf(Color(0xFFEF4444), Color(0xFFF97316)))
        else -> palette.accentGradient
    }
    val fg = when {
        !enabled -> palette.onSurfaceVariant.copy(alpha = 0.75f)
        danger -> Color.White
        else -> palette.onAccentColor
    }
    Box(
        modifier
            .height(height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(4.dp, shape, clip = false)
            .clip(shape)
            .background(brush, shape)
            .border(1.dp, Color.White.copy(alpha = if (hovered) 0.42f else 0.16f), shape)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = if (compact) 10.dp else 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(if (compact) 15.dp else 17.dp))
            }
            if (text.isNotEmpty()) {
                Text(text, color = fg, fontSize = if (compact) 12.sp else 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

/** 次级按钮（弹窗/对话框用）：描边 + 悬停底色 */
@Composable
fun GhostButton(
    text: String,
    palette: EditorPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    danger: Boolean = false
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val scale = rememberLiquidScale(interaction, hoverScale = 1.035f, pressScale = 0.93f)
    val shape = RoundedCornerShape(9.dp)
    val fg = when {
        !enabled -> palette.onSurfaceVariant.copy(alpha = 0.4f)
        danger -> palette.dangerColor
        else -> palette.onBackground
    }
    val bg by animateColorAsState(
        if (hovered && enabled) (if (danger) palette.dangerColor.copy(alpha = 0.12f) else palette.hoverBg) else Color.Transparent,
        label = "ghostBg"
    )
    Surface(
        color = bg,
        shape = shape,
        border = BorderStroke(1.dp, if (danger) palette.dangerColor.copy(alpha = 0.35f) else palette.hairline),
        modifier = modifier
            .height(34.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
    ) {
        Row(
            Modifier
                .fillMaxHeight()
                .hoverable(interaction)
                .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(15.dp))
            Text(text, color = fg, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}

/** 弹窗主按钮（34dp 高） */
@Composable
fun DialogPrimaryButton(
    text: String,
    palette: EditorPalette,
    onClick: () -> Unit,
    enabled: Boolean = true,
    danger: Boolean = false
) {
    PrimaryButton(text, palette, onClick, enabled = enabled, danger = danger, height = 34.dp)
}

/** 小标题（分区标签） */
@Composable
fun SectionTitle(text: String, palette: EditorPalette, modifier: Modifier = Modifier) {
    Text(
        text,
        color = palette.onSurfaceVariant.copy(alpha = 0.85f),
        fontSize = 10.5.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.1.sp,
        maxLines = 1,
        modifier = modifier
    )
}

/** 竖向分隔线 */
@Composable
fun VDivider(palette: EditorPalette, height: Dp = 18.dp, modifier: Modifier = Modifier) {
    Box(modifier.width(1.dp).height(height).background(palette.hairlineSoft))
}

/** 状态圆点 */
@Composable
fun StatusDot(color: Color, size: Dp = 7.dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).background(color, RoundedCornerShape(50)))
}

/** 键盘快捷键小标签 */
@Composable
fun Kbd(text: String, palette: EditorPalette, modifier: Modifier = Modifier) {
    Surface(
        color = palette.surfaceVariant.copy(alpha = 0.85f),
        shape = RoundedCornerShape(5.dp),
        border = BorderStroke(1.dp, palette.hairlineSoft),
        modifier = modifier
    ) {
        Text(
            text,
            color = palette.onSurfaceVariant,
            fontSize = 10.sp,
            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
            maxLines = 1
        )
    }
}