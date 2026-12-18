package com.miyoshi.editor.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * 一套完整的编辑器配色（预设主题）——直接移植自 Android 版 EditorTheme.kt。
 *
 * 分两段：
 *  - 界面段：顶部工具栏 / 标签栏 / 快捷符号栏 / 弹窗（background、surface、accent…）
 *  - 编辑区段：正文底色、正文色、行号、当前行、选区
 */
data class EditorPalette(
    val id: String,
    val label: String,
    val dark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val onBackground: Color,
    val onSurfaceVariant: Color,
    val outline: Color,
    val accent: Color,
    val editorBackground: Color,
    val editorText: Color,
    val editorGutter: Color,
    val currentLine: Color,
    val selection: Color
)

/** 预设主题表。新增主题只加一条 + 不用改任何界面代码。 */
object EditorThemes {

    const val DEFAULT_ID = "argus"

    val ALL: List<EditorPalette> = listOf(
        // 参考 Argus / Windows 11 浅色：灰蓝底 + 纯白卡片 + 天蓝强调色
        EditorPalette(
            id = "argus", label = "晴空蓝（默认）", dark = false,
            background = Color(0xFFF1F4F9), surface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFFF3F5F9), onBackground = Color(0xFF1F2430),
            onSurfaceVariant = Color(0xFF6B7280), outline = Color(0xFFD7DDE8),
            accent = Color(0xFF2563EB),
            editorBackground = Color(0xFFFFFFFF), editorText = Color(0xFF1F2430),
            editorGutter = Color(0xFF9AA4B2), currentLine = Color(0xFFF0F5FF),
            selection = Color(0xFFD6E4FF)
        ),
        EditorPalette(
            id = "midnight", label = "暗夜紫", dark = true,
            background = Color(0xFF1E1E2E), surface = Color(0xFF252538),
            surfaceVariant = Color(0xFF2E2E45), onBackground = Color(0xFFCDD6F4),
            onSurfaceVariant = Color(0xFFA9A3CE), outline = Color(0xFF4A4568),
            accent = Color(0xFF8B5CF6),
            editorBackground = Color(0xFF1E1E2E), editorText = Color(0xFFCDD6F4),
            editorGutter = Color(0xFF6C6A8A), currentLine = Color(0xFF2A2A40),
            selection = Color(0xFF3B2E63)
        ),
        EditorPalette(
            id = "oled", label = "纯黑 OLED", dark = true,
            background = Color(0xFF000000), surface = Color(0xFF0A0A0A),
            surfaceVariant = Color(0xFF141414), onBackground = Color(0xFFE6E6E6),
            onSurfaceVariant = Color(0xFF9A9A9A), outline = Color(0xFF2A2A2A),
            accent = Color(0xFF3DDC84),
            editorBackground = Color(0xFF000000), editorText = Color(0xFFE6E6E6),
            editorGutter = Color(0xFF5A5A5A), currentLine = Color(0xFF141414),
            selection = Color(0xFF1F3D2B)
        ),
        EditorPalette(
            id = "ocean", label = "深海蓝", dark = true,
            background = Color(0xFF0B1B2B), surface = Color(0xFF10263A),
            surfaceVariant = Color(0xFF16324A), onBackground = Color(0xFFC7D7E5),
            onSurfaceVariant = Color(0xFF8FA6BA), outline = Color(0xFF27455E),
            accent = Color(0xFF4C8DFF),
            editorBackground = Color(0xFF0E2233), editorText = Color(0xFFC7D7E5),
            editorGutter = Color(0xFF5E7B93), currentLine = Color(0xFF14304A),
            selection = Color(0xFF1D4B7A)
        ),
        EditorPalette(
            id = "forest", label = "森林绿", dark = true,
            background = Color(0xFF16211B), surface = Color(0xFF1B2A22),
            surfaceVariant = Color(0xFF22362B), onBackground = Color(0xFFC9E3CE),
            onSurfaceVariant = Color(0xFF8FAF96), outline = Color(0xFF35543D),
            accent = Color(0xFF7FD18A),
            editorBackground = Color(0xFF1B2A22), editorText = Color(0xFFC9E3CE),
            editorGutter = Color(0xFF5E7F66), currentLine = Color(0xFF25392C),
            selection = Color(0xFF2F5C3B)
        ),
        EditorPalette(
            id = "slate", label = "石板灰", dark = true,
            background = Color(0xFF17181A), surface = Color(0xFF1E1F22),
            surfaceVariant = Color(0xFF26272B), onBackground = Color(0xFFD8D9DC),
            onSurfaceVariant = Color(0xFF9A9CA1), outline = Color(0xFF35373C),
            accent = Color(0xFFE8B84B),
            editorBackground = Color(0xFF1B1C1E), editorText = Color(0xFFD8D9DC),
            editorGutter = Color(0xFF6E7175), currentLine = Color(0xFF232427),
            selection = Color(0xFF3B3524)
        ),
        EditorPalette(
            id = "paper", label = "米黄纸", dark = false,
            background = Color(0xFFEFE7D6), surface = Color(0xFFFAF4E6),
            surfaceVariant = Color(0xFFE6DCC6), onBackground = Color(0xFF3A3325),
            onSurfaceVariant = Color(0xFF6E6450), outline = Color(0xFFCFC2A6),
            accent = Color(0xFFB07D3A),
            editorBackground = Color(0xFFFAF4E6), editorText = Color(0xFF3A3325),
            editorGutter = Color(0xFFA3957B), currentLine = Color(0xFFF0E7D2),
            selection = Color(0xFFE6D3A8)
        ),
        EditorPalette(
            id = "gray", label = "浅灰", dark = false,
            background = Color(0xFFF5F5F7), surface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFFECECF0), onBackground = Color(0xFF23242A),
            onSurfaceVariant = Color(0xFF6A6A75), outline = Color(0xFFD0D0D8),
            accent = Color(0xFF6D28D9),
            editorBackground = Color(0xFFFFFFFF), editorText = Color(0xFF23242A),
            editorGutter = Color(0xFF9A9AA5), currentLine = Color(0xFFF3F2F8),
            selection = Color(0xFFDCD3F7)
        ),
        EditorPalette(
            id = "rose", label = "樱花粉", dark = false,
            background = Color(0xFFFBEEF2), surface = Color(0xFFFFF9FB),
            surfaceVariant = Color(0xFFF5E3E9), onBackground = Color(0xFF3B2A31),
            onSurfaceVariant = Color(0xFF7A5C66), outline = Color(0xFFE3C6D0),
            accent = Color(0xFFD6688A),
            editorBackground = Color(0xFFFFF9FB), editorText = Color(0xFF3B2A31),
            editorGutter = Color(0xFFB08E99), currentLine = Color(0xFFF9EEF2),
            selection = Color(0xFFF4CEDA)
        )
    )

    fun of(id: String?, customCsv: String = ""): EditorPalette =
        if (id == CUSTOM_ID) custom(customCsv)
        else ALL.firstOrNull { it.id == id } ?: ALL.first()

    /** 自定义主题的 id（不进入 [ALL]，因为它依赖用户选择的颜色） */
    const val CUSTOM_ID = "custom"

    /** 自定义主题默认配色（背景, 正文, 强调色，不含 #） */
    const val DEFAULT_CUSTOM = "1E1E2E,CDD6F4,8B5CF6"

    /** 由「背景 / 正文 / 强调色」三个颜色派生出完整配色 */
    fun custom(csv: String): EditorPalette {
        val parts = csv.split(',')
        val bg = parseHex(parts.getOrNull(0)) ?: Color(0xFF1E1E2E)
        val fg = parseHex(parts.getOrNull(1)) ?: Color(0xFFCDD6F4)
        val accent = parseHex(parts.getOrNull(2)) ?: Color(0xFF8B5CF6)
        val dark = bg.luminance() < 0.5f
        val toLight = Color.White
        val toDark = Color.Black
        return EditorPalette(
            id = CUSTOM_ID, label = "自定义", dark = dark,
            background = bg,
            surface = if (dark) mix(bg, toLight, 0.06f) else mix(bg, toLight, 0.55f),
            surfaceVariant = if (dark) mix(bg, toLight, 0.12f) else mix(bg, toDark, 0.06f),
            onBackground = fg,
            onSurfaceVariant = mix(fg, bg, 0.35f),
            outline = if (dark) mix(bg, toLight, 0.22f) else mix(bg, toDark, 0.16f),
            accent = accent,
            editorBackground = bg,
            editorText = fg,
            editorGutter = mix(fg, bg, 0.45f),
            currentLine = if (dark) mix(bg, toLight, 0.05f) else mix(bg, toDark, 0.035f),
            selection = mix(bg, accent, 0.30f)
        )
    }

    /** 解析 RRGGBB / #RRGGBB；非法输入返回 null（调用方用默认色兜底） */
    fun parseHex(value: String?): Color? {
        val v = value?.trim()?.removePrefix("#") ?: return null
        if (v.length != 6) return null
        val rgb = v.toLongOrNull(16) ?: return null
        return Color(0xFF000000 or rgb)
    }

    /** 转成不带 # 的 RRGGBB，供持久化与输入框回显 */
    fun toHex(color: Color): String =
        String.format("%02X%02X%02X", (color.red * 255).toInt(), (color.green * 255).toInt(), (color.blue * 255).toInt())

    private fun mix(base: Color, other: Color, fraction: Float): Color = Color(
        red = base.red + (other.red - base.red) * fraction,
        green = base.green + (other.green - base.green) * fraction,
        blue = base.blue + (other.blue - base.blue) * fraction,
        alpha = 1f
    )
}

/** 语法高亮用的 5 组颜色（由当前主题派生，暗/亮主题各一套） */
data class SyntaxColors(
    val keyword: Color,
    val string: Color,
    val number: Color,
    val comment: Color,
    val function: Color,
    val preprocessor: Color
)

fun syntaxColorsOf(p: EditorPalette): SyntaxColors {
    // 先按主题的强调色微调关键字色，让每套主题的高亮有自己的气质，同时保证对比度
    return if (p.dark) {
        SyntaxColors(
            keyword = p.accent,
            string = Color(0xFFA6E3A1),
            number = Color(0xFFF9A86C),
            comment = Color(0xFF7F849C),
            function = Color(0xFF82AAFF),
            preprocessor = Color(0xFFF38BA8)
        )
    } else {
        SyntaxColors(
            keyword = p.accent,
            string = Color(0xFF0A7B34),
            number = Color(0xFFB45309),
            comment = Color(0xFF8A8F98),
            function = Color(0xFF1D4ED8),
            preprocessor = Color(0xFFB91C1C)
        )
    }
}

/** 主题由界面状态里的 themeId 决定（不是跟随系统） */
@Composable
fun EditorTheme(palette: EditorPalette, content: @Composable () -> Unit) {
    val onAccent = palette.editorBackground
    val scheme = if (palette.dark) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = onAccent,
            primaryContainer = palette.surfaceVariant,
            onPrimaryContainer = palette.onBackground,
            secondary = palette.accent,
            onSecondary = onAccent,
            background = palette.background,
            onBackground = palette.onBackground,
            surface = palette.surface,
            onSurface = palette.onBackground,
            surfaceVariant = palette.surfaceVariant,
            onSurfaceVariant = palette.onSurfaceVariant,
            outline = palette.outline,
            inverseSurface = palette.onBackground,
            inverseOnSurface = palette.background,
            error = Color(0xFFFF6B6B),
            onError = Color(0xFF1A1010)
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = onAccent,
            primaryContainer = palette.surfaceVariant,
            onPrimaryContainer = palette.onBackground,
            secondary = palette.accent,
            onSecondary = onAccent,
            background = palette.background,
            onBackground = palette.onBackground,
            surface = palette.surface,
            onSurface = palette.onBackground,
            surfaceVariant = palette.surfaceVariant,
            onSurfaceVariant = palette.onSurfaceVariant,
            outline = palette.outline,
            inverseSurface = palette.onBackground,
            inverseOnSurface = palette.background,
            error = Color(0xFFC0392B),
            onError = Color(0xFFFFFFFF)
        )
    }
    MaterialTheme(colorScheme = scheme, content = content)
}