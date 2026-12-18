package com.miyoshi.editor

import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowDecoration
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.miyoshi.editor.ui.EditorApp

/**
 * 久安编辑器 · Windows 桌面版入口。
 * 由 Android 工程 code-editor 移植：Jetpack Compose → Compose Multiplatform Desktop。
 */
@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val app = AppState()
    app.init()

    application {
        val windowState = rememberWindowState(
            width = 1280.dp,
            height = 820.dp,
            position = WindowPosition(Alignment.Center)
        )
        val active = app.active
        val title = buildString {
            append("久安编辑器 — ")
            append(active?.fileName ?: "无文件")
            if (active?.dirty == true) append(" *")
            append(" · Windows 版")
        }
        val closeApp: () -> Unit = {
            runCatching { app.flushAutoSaveNow() }
            runCatching { app.saveSession() }
            runCatching { app.persistSettings() }
            exitApplication()
        }
        // 去掉系统白色标题栏：使用无边框窗口 + 编辑器内置的窗口控制按钮；保留四边拖拽缩放
        // transparent = true 让窗口透明，配合编辑器根容器 16dp 圆角裁剪实现四角 R 角弧
        // 图标：任务栏 / Alt+Tab / 无边框窗口都用这张（资源来自 src/main/resources/icons/app.png）
        val windowIcon = runCatching { painterResource("icons/app.png") }.getOrNull()
        Window(
            onCloseRequest = closeApp,
            state = windowState,
            title = title,
            icon = windowIcon,
            transparent = true,
            decoration = WindowDecoration.Undecorated()
        ) {
            EditorApp(window, app, windowState, closeApp)
        }
    }
}