package com.nejuni.umeos

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.automirrored.filled.FormatIndentDecrease
import androidx.compose.material.icons.automirrored.filled.FormatIndentIncrease
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.StrikethroughS
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun EditorView(
    value: TextFieldValue,
    onChange: (TextFieldValue) -> Unit,
    scroll: ScrollState,
    focus: FocusRequester,
    layout: TextLayoutResult?,
    onLayout: (TextLayoutResult) -> Unit
) {
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val minH = maxHeight
        val viewportPx = with(density) { maxHeight.toPx() }
        val padPx = with(density) { 16.dp.toPx() }

        // keep the caret visible while typing
        LaunchedEffect(value.selection, layout) {
            val l = layout ?: return@LaunchedEffect
            runCatching {
                val off = value.selection.start.coerceIn(0, l.layoutInput.text.length)
                val r = l.getCursorRect(off)
                val top = r.top + padPx
                val bottom = r.bottom + padPx
                val cur = scroll.value
                if (top < cur) {
                    scroll.scrollTo((top - 8f).toInt().coerceAtLeast(0))
                } else if (bottom > cur + viewportPx) {
                    scroll.scrollTo((bottom - viewportPx + 8f).toInt())
                }
            }
        }

        Box(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
        ) {
            BasicTextField(
                value = value,
                onValueChange = onChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = minH)
                    .padding(16.dp)
                    .focusRequester(focus)
                    .pointerInput(layout, value.text, value.selection, scroll.value) {
                        detectTapGestures { position ->
                            val textLayout = layout ?: return@detectTapGestures
                            val lastLine = (textLayout.lineCount - 1).coerceAtLeast(0)
                            val belowText = position.y > textLayout.getLineBottom(lastLine)
                            val currentLine = textLayout.getLineForOffset(value.selection.start.coerceIn(0, value.text.length))
                            if (belowText && currentLine >= lastLine) {
                                val updated = if (value.text.isNotEmpty() && !value.text.endsWith('\n')) value.text + "\n" else value.text
                                onChange(value.copy(text = updated, selection = androidx.compose.ui.text.TextRange(updated.length), composition = null))
                                return@detectTapGestures
                            }
                            val offset = if (belowText) textLayout.getLineEnd(lastLine, visibleEnd = true)
                                else textLayout.getOffsetForPosition(Offset(position.x, position.y))
                            onChange(value.copy(selection = androidx.compose.ui.text.TextRange(offset.coerceIn(0, value.text.length)), composition = null))
                        }
                    },
                textStyle = TextStyle(
                    color = G.fg,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 15.sp,
                    lineHeight = 23.sp
                ),
                cursorBrush = SolidColor(G.yellow),
                onTextLayout = { onLayout(it) },
                decorationBox = { inner ->
                    Box {
                        if (value.text.isEmpty()) {
                            Text(
                                "Type or paste markdown\u2026",
                                color = G.gray,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 15.sp,
                                lineHeight = 23.sp
                            )
                        }
                        inner()
                    }
                }
            )
        }
    }
}

internal class Tool(
    val id: String,
    val label: String?,
    val icon: ImageVector?,
    val desc: String,
    val res: Int? = null,
    val edit: (TextFieldValue) -> TextFieldValue
) {
    val name: String get() = desc.substringBefore(" (")
}

/** Default toolbar order. Users can reorder it from Settings. */
internal val tools = listOf(
    Tool("anchor", "U", null, "Link to heading (caret in label)") { Fmt.anchorLink(it) },
    Tool("codeblock", null, null, "Code block", R.drawable.ic_code_slash) { Fmt.codeBlock(it) },
    Tool("heading", null, null, "Heading (tap again for ##, ###...)", R.drawable.ic_heading_h) { Fmt.heading(it) },
    Tool("inlinecode", null, Icons.Filled.Code, "Inline code") { Fmt.wrap(it, "`") },
    Tool("todo", null, null, "To-do", R.drawable.ic_check_square) { Fmt.todo(it) },
    Tool("divider", null, Icons.Filled.HorizontalRule, "Divider") { Fmt.rule(it) },
    Tool("quote", null, Icons.Filled.FormatQuote, "Quote") { Fmt.quote(it) },
    Tool("numbered", null, Icons.Filled.FormatListNumbered, "Numbered list") { Fmt.numbered(it) },
    Tool("bullet", "-", null, "Bullet list") { Fmt.bullet(it) },
    Tool("bold", null, Icons.Filled.FormatBold, "Bold") { Fmt.wrap(it, "**") },
    Tool("italic", null, Icons.Filled.FormatItalic, "Italic") { Fmt.wrap(it, "*") },
    Tool("strike", null, Icons.Filled.StrikethroughS, "Strikethrough") { Fmt.wrap(it, "~~") },
    Tool("link", null, Icons.Filled.Link, "Link") { Fmt.link(it) },
    Tool("image", null, Icons.Filled.Image, "Image") { Fmt.link(it, image = true) },
    Tool("table", null, Icons.Filled.TableChart, "Table") { Fmt.table(it) },
    Tool("indent", null, Icons.AutoMirrored.Filled.FormatIndentIncrease, "Indent") { Fmt.indent(it) },
    Tool("outdent", null, Icons.AutoMirrored.Filled.FormatIndentDecrease, "Outdent") { Fmt.outdent(it) }
)

/** Tools in the user's saved order; anything not listed (for example a newly added tool) is appended. */
internal fun orderedTools(): List<Tool> {
    val byId = tools.associateBy { it.id }
    val first = G.toolbarOrder.mapNotNull { byId[it] }.distinct()
    return first + tools.filter { it !in first }
}

/** The tools the editor toolbar actually shows: saved order minus the ones hidden in Settings. */
internal fun visibleTools(): List<Tool> =
    orderedTools().filter { it.id !in G.hiddenTools }.ifEmpty { orderedTools().take(1) }

@Composable
internal fun ToolGlyph(t: Tool, tint: Color, size: Dp = 22.dp) {
    if (t.label != null) {
        Text(
            t.label,
            color = tint,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    } else if (t.icon != null) {
        Icon(t.icon, t.desc, tint = tint, modifier = Modifier.size(size))
    } else if (t.res != null) {
        Icon(painter = painterResource(t.res), contentDescription = t.desc, tint = tint, modifier = Modifier.size(size))
    }
}

/** How many tools fit across the bar. More than this scroll, in slots of the same width. */
private const val TOOLBAR_SLOTS = 7

@Composable
fun FormatBar(onEdit: ((TextFieldValue) -> TextFieldValue) -> Unit) {
    val list = visibleTools()
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .glass(Glass.card, strength = 0.8f)
    ) {
        val slot = maxWidth / TOOLBAR_SLOTS
        if (list.size <= TOOLBAR_SLOTS) {
            Row(Modifier.fillMaxWidth()) {
                list.forEach { t -> ToolButton(t, Modifier.weight(1f)) { onEdit(t.edit) } }
            }
        } else {
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                list.forEach { t -> ToolButton(t, Modifier.width(slot)) { onEdit(t.edit) } }
            }
        }
    }
}

@Composable
private fun ToolButton(t: Tool, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(44.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        ToolGlyph(t, G.fg)
    }
}
