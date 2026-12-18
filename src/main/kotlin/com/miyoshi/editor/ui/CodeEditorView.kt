package com.miyoshi.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.zIndex
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.CompositionLocalProvider
import com.miyoshi.editor.CompletionPopupState
import com.miyoshi.editor.EditorLanguage
import kotlin.math.roundToInt

/**
 * 桌面版代码编辑器（替代 Android 的 Sora Editor）。
 *
 * 组成：
 *  - BasicTextField + VisualTransformation：正文与光标、选区、输入法；
 *  - 语法高亮：highlightCode() 生成 AnnotatedString（含搜索命中底色）；
 *  - 左侧行号栏（与正文共用同一个 ScrollState 保持同步滚动，当前行同步高亮）；
 *  - 当前行高亮：基于 TextLayoutResult 的实际行盒（含顶部内边距偏移修正，换行模式同样准确）；
 *  - 关闭自动换行时：按等宽字符估算内容宽度并开启横向滚动。
 */
@Composable
fun CodeEditorView(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    language: EditorLanguage,
    palette: EditorPalette,
    fontSizeSp: Int,
    showLineNumbers: Boolean,
    wordWrap: Boolean,
    searchMatches: List<IntRange>,
    currentMatch: IntRange?,
    scrollRequestTick: Int,
    scrollRequestOffset: Int,
    focusRequester: FocusRequester,
    onPreviewKey: (KeyEvent) -> Boolean,
    completion: CompletionPopupState? = null,
    onCompletionPick: (Int) -> Unit = {},
    onCompletionSelect: (Int) -> Unit = {},
    onEditorFocusLost: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val text = value.text
    val fontSize = fontSizeSp.sp
    val lineHeightSp = (fontSizeSp * 1.5f).sp
    val lineHeightPx = with(density) { lineHeightSp.toPx() }
    val gutterPadEndPx = with(density) { 12.dp.toPx() }
    // 正文内边距（行高亮、滚动定位都以此偏移为基准）
    val textPadTopPx = with(density) { 10.dp.toPx() }
    val textPadStartPx = with(density) { 12.dp.toPx() }

    val textStyle = TextStyle(
        color = palette.editorText,
        fontSize = fontSize,
        lineHeight = lineHeightSp,
        fontFamily = FontFamily.Monospace
    )

    // 语法高亮 + 搜索命中（正文/语言/主题/命中变化才重算）
    val annotated: AnnotatedString = remember(text, language, palette, searchMatches, currentMatch) {
        highlightCode(text, language, palette, searchMatches, currentMatch)
    }
    val transformation = remember(annotated) {
        object : VisualTransformation {
            override fun filter(text: AnnotatedString): TransformedText =
                TransformedText(annotated, OffsetMapping.Identity)
        }
    }

    // 等宽字符宽度（行号栏宽度、非换行模式的横向宽度估算）
    val measurer = rememberTextMeasurer()
    val charWidthPx = remember(fontSizeSp) {
        val w = measurer.measure(AnnotatedString("0000000000"), textStyle).size.width
        if (w > 0) w / 10f else with(density) { (fontSizeSp * 0.6f).dp.toPx() }
    }

    val lineCount = remember(text) { text.count { it == '\n' } + 1 }
    val digits = maxOf(2, lineCount.toString().length)
    val gutterWidth = with(density) { (digits * charWidthPx + gutterPadEndPx * 2 + 8f).toDp() }

    val cursorOffset = value.selection.start.coerceIn(0, text.length)
    val cursorLine = remember(text, cursorOffset) {
        var line = 0
        var i = 0
        while (i < cursorOffset) {
            if (text[i] == '\n') line++
            i++
        }
        line
    }
    val maxLineCols = remember(text) {
        var max = 1
        var cur = 0
        var i = 0
        val n = text.length
        while (i < n) {
            val c = text[i]
            if (c == '\n') {
                if (cur > max) max = cur
                cur = 0
            } else {
                // 中日韩字符按双宽计
                cur += if (c.code > 0x2E7F) 2 else 1
            }
            i++
        }
        if (cur > max) max = cur
        max
    }

    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()
    var lastLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val latestLineHeight by rememberUpdatedState(lineHeightPx)

    // 补全浮层打开时，点击正文下方/右侧空白也能把光标落到对应位置并关闭浮层。
    // 仅在 BasicTextField 未消费点击（即点在文字布局之外）时生效，不干扰正常输入与选择。
    val blankTapHandler by rememberUpdatedState<(Offset) -> Unit> { pos ->
        val lay = lastLayout
        if (lay != null && lay.layoutInput.text.text == text) {
            val lx = (pos.x + hScroll.value - textPadStartPx).coerceAtLeast(0f)
            val ly = (pos.y + vScroll.value - textPadTopPx).coerceAtLeast(0f)
            val off = runCatching { lay.getOffsetForPosition(Offset(lx, ly)) }
                .getOrDefault(text.length)
                .coerceIn(0, text.length)
            runCatching { focusRequester.requestFocus() }
            onValueChange(TextFieldValue(text, TextRange(off)))
            onEditorFocusLost()
        }
    }
    val blankTapModifier = if (completion != null) {
        Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    awaitFirstDown(requireUnconsumed = true)
                    val up = waitForUpOrCancellation() ?: continue
                    blankTapHandler(up.position)
                }
            }
        }
    } else Modifier

    // 跳转行 / 搜索定位：按行号估算滚动目标（3 行留白）
    LaunchedEffect(scrollRequestTick) {
        if (scrollRequestTick > 0) {
            val off = scrollRequestOffset.coerceIn(0, text.length)
            var line = 0
            var i = 0
            while (i < off) {
                if (text[i] == '\n') line++
                i++
            }
            val target = (line * latestLineHeight - latestLineHeight * 3f).toInt().coerceAtLeast(0)
            vScroll.scrollTo(target)
        }
    }

    val selectionColors = TextSelectionColors(handleColor = palette.accent, backgroundColor = palette.selection)
    // 行号栏底色：与编辑区略有区分
    val gutterBg = lerp(palette.editorBackground, palette.surface, 0.45f)
    // 编辑区视口尺寸（补全浮层定位与边界夹取用）
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var hadFocus by remember { mutableStateOf(false) }

    Box(
        modifier
            .background(palette.editorBackground)
            .clipToBounds()
            .onSizeChanged { viewportSize = it }
    ) {
        // 顶部极淡的强调色氛围光（不影响正文可读性）
        Box(
            Modifier.fillMaxSize().drawBehind {
                drawRect(
                    Brush.verticalGradient(
                        listOf(palette.accent.copy(alpha = 0.05f), Color.Transparent),
                        startY = 0f, endY = 220f
                    )
                )
            }
        )
        Row(Modifier.fillMaxSize()) {
            if (showLineNumbers) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .width(gutterWidth)
                        .background(gutterBg)
                        .verticalScroll(vScroll, enabled = false)
                ) {
                    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                        for (i in 0 until lineCount) {
                            val isCurrent = i == cursorLine
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .background(if (isCurrent) palette.currentLine else Color.Transparent)
                                    .padding(end = 12.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                Text(
                                    text = (i + 1).toString(),
                                    color = if (isCurrent) palette.accent else palette.editorGutter,
                                    fontSize = fontSize,
                                    lineHeight = lineHeightSp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                    textAlign = TextAlign.End,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
                Box(Modifier.width(1.dp).fillMaxHeight().background(palette.hairlineSoft))
            }

            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                val viewportWidthPx = constraints.maxWidth.toFloat()
                val horizontalPaddingPx = textPadStartPx * 2f
                val contentWidthPx = if (wordWrap) {
                    viewportWidthPx
                } else {
                    maxOf(viewportWidthPx, maxLineCols * charWidthPx + horizontalPaddingPx + 48f)
                }

                Box(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(vScroll)
                        .horizontalScroll(hScroll, enabled = !wordWrap)
                        .then(blankTapModifier)
                ) {
                    Box(
                        Modifier
                            .width(with(density) { contentWidthPx.toDp() })
                            .drawBehind {
                                // 当前行底色：取 TextLayoutResult 的实际行盒。
                                // 注意：正文在 BasicTextField 内还有 10dp 顶部内边距，
                                // 布局坐标从内边距之后开始，绘制时必须补上 textPadTopPx。
                                val lay = lastLayout
                                val valid = lay != null && lay.layoutInput.text.text == text
                                val lineTop: Float
                                val lineHeight: Float
                                if (valid) {
                                    val l = lay!!
                                    val visLine = runCatching { l.getLineForOffset(cursorOffset) }.getOrDefault(0)
                                    val t = l.getLineTop(visLine)
                                    lineTop = textPadTopPx + t
                                    lineHeight = (l.getLineBottom(visLine) - t).coerceAtLeast(1f)
                                } else {
                                    lineTop = textPadTopPx + cursorLine * lineHeightPx
                                    lineHeight = lineHeightPx
                                }
                                drawRect(
                                    color = palette.currentLine,
                                    topLeft = Offset(0f, lineTop),
                                    size = Size(size.width, lineHeight)
                                )
                                // 当前行左侧强调条（贴着行号栏边界）
                                drawRect(
                                    color = palette.accent,
                                    topLeft = Offset(0f, lineTop),
                                    size = Size(2.5.dp.toPx(), lineHeight)
                                )
                            }
                    ) {
                        CompositionLocalProvider(LocalTextSelectionColors provides selectionColors) {
                            BasicTextField(
                                value = value,
                                onValueChange = onValueChange,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                                    .focusRequester(focusRequester)
                                    .onFocusChanged { state ->
                                        if (state.isFocused) {
                                            hadFocus = true
                                        } else if (hadFocus) {
                                            hadFocus = false
                                            onEditorFocusLost()
                                        }
                                    }
                                    .onPreviewKeyEvent(onPreviewKey),
                                textStyle = textStyle,
                                cursorBrush = SolidColor(palette.accent),
                                visualTransformation = transformation,
                                onTextLayout = { layout -> lastLayout = layout },
                                decorationBox = { innerTextField -> innerTextField() }
                            )
                        }
                    }
                }
            }
        }

        // 自动补全浮层：定位到光标右下（空间不足时翻到上方），并夹在编辑区可见范围内
        completion?.let { c ->
            val lay = lastLayout
            val valid = lay != null && lay.layoutInput.text.text == text
            val rect = if (valid) {
                runCatching { lay!!.getCursorRect(cursorOffset.coerceIn(0, text.length)) }.getOrNull()
            } else null
            val ls = if (cursorOffset <= 0) 0 else text.lastIndexOf('\n', cursorOffset - 1).let { if (it < 0) 0 else it + 1 }
            val fallbackCol = (cursorOffset - ls).coerceAtLeast(0)
            val cx = rect?.left ?: (fallbackCol * charWidthPx)
            val cyTop = rect?.top ?: (cursorLine * lineHeightPx)
            val cyBottom = rect?.bottom ?: ((cursorLine + 1) * lineHeightPx)

            val gutterTotalPx = if (showLineNumbers) with(density) { gutterWidth.toPx() + 1.dp.toPx() } else 0f
            val pad8 = with(density) { 8.dp.toPx() }
            val pad6 = with(density) { 6.dp.toPx() }
            val gap2 = with(density) { 2.dp.toPx() }
            val popupW = with(density) { COMPLETION_POPUP_WIDTH.toPx() }
            val rowH = with(density) { COMPLETION_ROW_HEIGHT.toPx() }
            val footerH = with(density) { COMPLETION_FOOTER_HEIGHT.toPx() }
            val rows = minOf(c.items.size, COMPLETION_MAX_ROWS)
            val popupH = rows * rowH + footerH + with(density) { 2.dp.toPx() }
            val vpW = viewportSize.width.toFloat()
            val vpH = viewportSize.height.toFloat()
            if (vpW > 0f && vpH > 0f) {
                val rawX = gutterTotalPx + textPadStartPx + cx - hScroll.value
                val rawBelow = textPadTopPx + cyBottom - vScroll.value + gap2
                val maxX = (vpW - popupW - pad8).coerceAtLeast(pad6)
                val x = rawX.coerceIn(pad6, maxX)
                val maxY = (vpH - popupH - pad6).coerceAtLeast(pad6)
                val y = if (rawBelow <= maxY) {
                    rawBelow.coerceIn(pad6, maxY)
                } else {
                    val above = textPadTopPx + cyTop - vScroll.value - popupH - gap2
                    above.coerceIn(pad6, maxY)
                }
                CompletionPopup(
                    completion = c,
                    palette = palette,
                    onPick = onCompletionPick,
                    onSelect = onCompletionSelect,
                    modifier = Modifier
                        .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                        .zIndex(3f)
                )
            }
        }
    }
}