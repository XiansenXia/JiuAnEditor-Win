package com.miyoshi.editor.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import java.awt.Frame
import java.awt.MouseInfo
import java.awt.Window

/* ============================================================================
 * 液态动效系统（参考「液态融合」交互：弹性生长、粘稠回弹）
 * 全局由设置项 liquidMotionEnabled 控制，通过 LocalLiquidMotion 下发到所有控件。
 * 说明：仅保留弹性形变/位移动画，不包含扫光、极光、高光等光效。
 * ========================================================================== */

/** 是否启用液态动效（由 AppState.liquidMotionEnabled 提供） */
val LocalLiquidMotion = compositionLocalOf { true }

/** 按压 / 悬停时的液态弹性缩放（0.42 阻尼比，保留轻微回弹） */
@Composable
fun rememberLiquidScale(
    interaction: InteractionSource,
    hoverScale: Float = 1.04f,
    pressScale: Float = 0.93f,
    enabled: Boolean = LocalLiquidMotion.current
): Float {
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val target = when {
        !enabled -> 1f
        pressed -> pressScale
        hovered -> hoverScale
        else -> 1f
    }
    val scale by animateFloatAsState(
        targetValue = target,
        animationSpec = spring(dampingRatio = 0.42f, stiffness = 600f),
        label = "liquidScale"
    )
    return scale
}

/**
 * 液态入场：从 [scaleFrom] 弹性生长到 1，并带一点向上浮动与透明度渐变。
 * 用于弹窗、Toast、搜索条等浮层出现动画。
 */
@Composable
fun LiquidEntrance(
    modifier: Modifier = Modifier,
    animationKey: Any? = Unit,
    scaleFrom: Float = 0.9f,
    translateYFrom: Float = 16f,
    content: @Composable BoxScope.() -> Unit
) {
    val enabled = LocalLiquidMotion.current
    var shown by remember(animationKey) { mutableStateOf(false) }
    LaunchedEffect(animationKey) { shown = true }
    if (!enabled) {
        Box(modifier, content = content)
        return
    }
    val progress by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 420f),
        label = "liquidEntrance"
    )
    Box(
        modifier.graphicsLayer {
            val c = progress
            val s = c.coerceIn(0f, 1.05f)
            scaleX = scaleFrom + (1f - scaleFrom) * s
            scaleY = scaleFrom + (1f - scaleFrom) * s
            translationY = translateYFrom * (1f - c.coerceIn(0f, 1f))
            alpha = c.coerceIn(0f, 1f)
            transformOrigin = TransformOrigin(0.5f, 0.5f)
        },
        content = content
    )
}

/**
 * 液态菜单主体：从左上锚点弹性纵向生长（粘稠拉伸、回弹），不包含高光/扫光。
 * 配合 ThemedMenu 的 DropdownMenu 使用。
 */
@Composable
fun LiquidMenuBody(
    palette: EditorPalette,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val enabled = LocalLiquidMotion.current
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val progress by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.46f, stiffness = 360f),
        label = "liquidMenuGrow"
    )
    Box(
        modifier.graphicsLayer {
            if (enabled) {
                val c = progress
                // 纵向拉长回弹更明显，模拟液滴从触发点涌出后铺开
                scaleX = 0.84f + 0.16f * c
                scaleY = 0.32f + 0.68f * c
                translationY = -16f * (1f - c.coerceIn(0f, 1f))
                alpha = c.coerceIn(0f, 1f)
                transformOrigin = TransformOrigin(0.06f, 0f)
            }
        },
        content = content
    )
}

/**
 * 无边框窗口的标题栏拖动：按屏幕坐标移动窗口（避免窗口移动后本地坐标漂移）。
 * 仅在指针移动超过系统阈值后才真正拖动，普通点击/子控件点击不受影响。
 */
fun Modifier.windowDrag(window: Window, isMaximized: () -> Boolean = { false }): Modifier = pointerInput(window) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val frame = window as? Frame
        val maximized = isMaximized() ||
            (frame != null && (frame.extendedState and Frame.MAXIMIZED_BOTH) == Frame.MAXIMIZED_BOTH)
        if (maximized) return@awaitEachGesture
        val startMouse = runCatching { MouseInfo.getPointerInfo()?.location }.getOrNull() ?: return@awaitEachGesture
        val startWin = window.location
        var dragging = false
        drag(down.id) { change ->
            if (!dragging) {
                val d = change.position - down.position
                if (d.x * d.x + d.y * d.y > viewConfiguration.touchSlop * viewConfiguration.touchSlop) {
                    dragging = true
                }
            }
            if (dragging) {
                val cur = runCatching { MouseInfo.getPointerInfo()?.location }.getOrNull()
                if (cur != null) {
                    window.setLocation(
                        startWin.x + (cur.x - startMouse.x),
                        startWin.y + (cur.y - startMouse.y)
                    )
                }
                change.consume()
            }
        }
    }
}