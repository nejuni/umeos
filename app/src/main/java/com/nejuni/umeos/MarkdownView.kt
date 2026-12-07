package com.nejuni.umeos

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

val LocalBodyColor = compositionLocalOf { Color.Unspecified }

/** Called with the part after '#' of an in-document link. Returns true if it was handled. */
val LocalAnchorHandler = compositionLocalOf<(String) -> Boolean> { { false } }

val LocalTagClickHandler = compositionLocalOf<(String) -> Unit> { {} }
val LocalMentionClickHandler = compositionLocalOf<(String) -> Unit> { {} }
val LocalTaskToggleHandler = compositionLocalOf<(Int) -> Unit> { {} }
val LocalTagRules = compositionLocalOf<Map<String, TagMetadata>> { emptyMap() }
val LocalImageFetcher = compositionLocalOf<(suspend (String) -> Bitmap?)?> { null }
val LocalImageClickHandler = compositionLocalOf<(String) -> Unit> { {} }

private sealed interface PreviewEntry {
    val blockIndex: Int
    data class Single(override val blockIndex: Int, val block: Block) : PreviewEntry
    data class ImageGroup(override val blockIndex: Int, val images: List<Block.ImageBlock>) : PreviewEntry
}

/**
 * Rendered note. [onDoubleTap] receives the index of the block under the finger and how far
 * down that block the tap landed (0..1); the index is -1 when the note has no blocks.
 */
@Composable
fun MarkdownPreview(
    blocks: List<Block>,
    listState: LazyListState,
    modifier: Modifier = Modifier,
    onDoubleTap: ((blockIndex: Int, fraction: Float) -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null
) {
    val latestDoubleTap by rememberUpdatedState(onDoubleTap)
    val entries = remember(blocks) {
        val out = mutableListOf<PreviewEntry>()
        var i = 0
        while (i < blocks.size) {
            val cur = blocks[i]
            if (cur is Block.ImageBlock) {
                val start = i
                val group = mutableListOf<Block.ImageBlock>()
                while (i < blocks.size && blocks[i] is Block.ImageBlock) {
                    group += blocks[i] as Block.ImageBlock
                    i++
                }
                if (group.size == 1) out += PreviewEntry.Single(start, group[0])
                else out += PreviewEntry.ImageGroup(start, group)
            } else {
                out += PreviewEntry.Single(i, cur)
                i++
            }
        }
        out
    }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize().pointerInput(listState, entries) {
            detectTapGestures(onDoubleTap = { pos ->
                val callback = latestDoubleTap ?: return@detectTapGestures
                val info = listState.layoutInfo
                val y = pos.y + info.viewportStartOffset
                val hit = info.visibleItemsInfo.lastOrNull { it.offset <= y } ?: info.visibleItemsInfo.firstOrNull()
                if (hit == null) callback(-1, 1f)
                else {
                    val mappedIdx = entries.getOrNull(hit.index)?.blockIndex ?: hit.index
                    callback(mappedIdx, ((y - hit.offset).toFloat() / hit.size.coerceAtLeast(1)).coerceIn(0f, 1f))
                }
            })
        },
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (blocks.isEmpty()) {
            item {
                Text(
                    "Nothing here yet. Tap the pencil to start writing.",
                    color = G.gray,
                    fontSize = 15.sp
                )
            }
        }
        items(entries) { entry ->
            when (entry) {
                is PreviewEntry.Single -> BlockView(entry.block)
                is PreviewEntry.ImageGroup -> InlineImageGrid(entry.images)
            }
        }
        if (footer != null) {
            item { footer() }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
fun RichText(text: AnnotatedString, style: TextStyle, modifier: Modifier = Modifier) {
    val uri = LocalUriHandler.current
    val anchor = LocalAnchorHandler.current
    val onTag = LocalTagClickHandler.current
    val onMention = LocalMentionClickHandler.current
    val onImage = LocalImageClickHandler.current
    val hasAnnotations = remember(text) {
        text.getStringAnnotations("URL", 0, text.length).isNotEmpty() ||
            text.getStringAnnotations("TAG", 0, text.length).isNotEmpty() ||
            text.getStringAnnotations("MENTION", 0, text.length).isNotEmpty() ||
            text.getStringAnnotations("IMAGE", 0, text.length).isNotEmpty()
    }
    if (!hasAnnotations) {
        Text(text = text, style = style, modifier = modifier)
    } else {
        ClickableText(text = text, modifier = modifier, style = style) { off ->
            text.getStringAnnotations("TAG", off, off).firstOrNull()?.let {
                onTag(it.item)
                return@ClickableText
            }
            text.getStringAnnotations("MENTION", off, off).firstOrNull()?.let {
                onMention(it.item)
                return@ClickableText
            }
            text.getStringAnnotations("IMAGE", off, off).firstOrNull()?.let {
                onImage(it.item)
                return@ClickableText
            }
            val a = text.getStringAnnotations("URL", off, off).firstOrNull()
            if (a != null) {
                if (a.item.startsWith("#")) anchor(a.item.drop(1))
                else runCatching { uri.openUri(a.item) }
            }
        }
    }
}

@Composable
fun BlockView(b: Block) {
    val tagRules = LocalTagRules.current
    when (b) {
        is Block.Heading -> HeadingView(b, tagRules)
        is Block.Paragraph -> RichText(
            Markdown.inline(b.text, tagRules),
            TextStyle(color = LocalBodyColor.current.takeOrElse { G.fg }, fontSize = 16.sp, lineHeight = 25.sp)
        )
        is Block.Code -> CodeView(b)
        is Block.MathBlock -> MathBlockView(b)
        is Block.ImageBlock -> InlineImageView(b.alt, b.url)
        is Block.Quote -> Row(Modifier.height(IntrinsicSize.Min)) {
            Box(
                Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(G.gray)
            )
            Spacer(Modifier.width(12.dp))
            CompositionLocalProvider(LocalBodyColor provides G.fg4) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    b.blocks.forEach { BlockView(it) }
                }
            }
        }
        is Block.Items -> ItemsView(b, tagRules)
        Block.Rule -> Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(G.bg2)
        )
        is Block.Table -> TableView(b, tagRules)
    }
}

@Composable
private fun InlineImageGrid(images: List<Block.ImageBlock>) {
    val cols = if (images.size == 2 || images.size == 4) 2 else 3
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        images.chunked(cols).forEach { rowItems ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowItems.forEach { img ->
                    InlineImageTile(img.alt, img.url, Modifier.weight(1f).aspectRatio(if (cols == 2) 0.85f else 1f))
                }
                repeat(cols - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun InlineImageTile(alt: String, url: String, modifier: Modifier) {
    val fetcher = LocalImageFetcher.current
    val onImageClick = LocalImageClickHandler.current
    var bitmap by remember(url) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(url) { mutableStateOf(false) }

    LaunchedEffect(url, fetcher) {
        if (fetcher == null) {
            failed = true
            return@LaunchedEffect
        }
        failed = false
        bitmap = fetcher(url)
        if (bitmap == null) failed = true
    }

    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier
            .clip(shape)
            .background(G.bg0H.copy(alpha = 0.45f))
            .border(1.dp, G.fg.copy(alpha = 0.14f), shape)
            .clickable { onImageClick(url) },
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        when {
            bmp != null -> Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = alt.ifBlank { "Image" },
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            failed -> Icon(Icons.Rounded.BrokenImage, alt.ifBlank { "Failed" }, tint = G.gray)
            else -> CircularProgressIndicator(color = G.yellow, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
        }
    }
}

@Composable
private fun InlineImageView(alt: String, url: String) {
    val fetcher = LocalImageFetcher.current
    val onImageClick = LocalImageClickHandler.current
    var bitmap by remember(url) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(url) { mutableStateOf(false) }

    LaunchedEffect(url, fetcher) {
        if (fetcher == null) {
            failed = true
            return@LaunchedEffect
        }
        failed = false
        bitmap = fetcher(url)
        if (bitmap == null) failed = true
    }

    val shape = RoundedCornerShape(14.dp)
    val bmp = bitmap
    if (bmp != null) {
        val ratio = (bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()).coerceIn(0.35f, 3.0f)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = alt.ifBlank { "Image" },
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .then(if (ratio >= 1f) Modifier.fillMaxWidth() else Modifier)
                    .aspectRatio(ratio, matchHeightConstraintsFirst = ratio < 1f)
                    .clip(shape)
                    .border(1.dp, G.fg.copy(alpha = 0.14f), shape)
                    .clickable { onImageClick(url) }
            )
        }
    } else {
        Box(
            Modifier
                .fillMaxWidth()
                .height(96.dp)
                .clip(shape)
                .background(G.bg0H.copy(alpha = 0.45f))
                .border(1.dp, G.fg.copy(alpha = 0.12f), shape)
                .clickable { onImageClick(url) },
            contentAlignment = Alignment.Center
        ) {
            if (failed) {
                Row(
                    Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.BrokenImage, null, tint = G.gray)
                    Text(alt.ifBlank { url }, color = G.fg4, fontSize = 13.sp)
                }
            } else {
                CircularProgressIndicator(color = G.yellow, strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
            }
        }
    }
}

@Composable
private fun MathBlockView(b: Block.MathBlock) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(G.bg0H.copy(alpha = 0.50f))
            .border(1.dp, G.yellow.copy(alpha = 0.28f), shape)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = Markdown.formatMathUnicode(b.expr),
            color = G.yellow,
            fontFamily = FontFamily.Monospace,
            fontStyle = FontStyle.Italic,
            fontSize = 15.sp,
            lineHeight = 22.sp
        )
    }
}

@Composable
private fun HeadingView(h: Block.Heading, tagRules: Map<String, TagMetadata>) {
    val size = when (h.level) {
        1 -> 28
        2 -> 24
        3 -> 20
        4 -> 18
        5 -> 16
        else -> 15
    }
    val color = when (h.level) {
        1 -> G.red
        2 -> G.green
        3 -> G.yellow
        4 -> G.blue
        5 -> G.purple
        else -> G.aqua
    }
    Column(Modifier.padding(top = if (h.level <= 2) 8.dp else 4.dp)) {
        RichText(
            Markdown.inline(h.text, tagRules),
            TextStyle(
                color = color,
                fontSize = size.sp,
                lineHeight = (size * 1.3f).sp,
                fontWeight = FontWeight.Bold
            )
        )
        if (h.level <= 2) {
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(G.bg2)
            )
        }
    }
}

@Suppress("DEPRECATION")
@Composable
fun CodeView(b: Block.Code) {
    val clip = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }
    val shell = remember(b, G.palette) { ShellHighlight.isShell(b.lang, b.code) }
    val highlighted = remember(b, G.palette) { if (shell) ShellHighlight.highlight(b.code) else AnnotatedString(b.code) }
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(G.bg0H.copy(alpha = 0.55f))
            .border(1.dp, G.fg.copy(alpha = 0.10f), shape)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                b.lang.ifBlank { if (shell) "sh" else "text" },
                color = G.gray,
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = {
                    clip.setText(AnnotatedString(b.code))
                    copied = true
                },
                modifier = Modifier.size(42.dp)
            ) {
                Icon(
                    imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                    contentDescription = "Copy code",
                    tint = if (copied) G.green else G.fg4,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Text(
            text = highlighted,
            color = G.fg,
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            lineHeight = 20.sp,
            modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp)
        )
    }
}

@Composable
private fun ItemsView(b: Block.Items, tagRules: Map<String, TagMetadata>) {
    val onToggleTask = LocalTaskToggleHandler.current
    val labels = remember(b) {
        val counters = IntArray(12)
        b.items.map { item ->
            val lvl = item.level.coerceIn(0, 11)
            for (k in (lvl + 1)..11) counters[k] = 0
            val mk = item.marker
            if (mk.first().isDigit()) {
                val start = mk.takeWhile { c -> c.isDigit() }.toIntOrNull() ?: 1
                counters[lvl] = if (counters[lvl] == 0) start else counters[lvl] + 1
                counters[lvl].toString() + "."
            } else {
                counters[lvl] = 0
                ""
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        b.items.forEachIndexed { idx, item ->
            val ch = item.checked
            Row(Modifier.padding(start = (item.level * 22).dp)) {
                Box(
                    Modifier
                        .widthIn(min = 24.dp)
                        .padding(end = 6.dp)
                        .then(if (ch != null && item.line >= 0) Modifier.clickable { onToggleTask(item.line) } else Modifier)
                ) {
                    if (ch != null) {
                        Icon(
                            imageVector = if (ch) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                            contentDescription = if (ch) "Completed task" else "Incomplete task",
                            tint = if (ch) G.green else G.gray,
                            modifier = Modifier
                                .padding(top = 3.dp)
                                .size(20.dp)
                        )
                    } else if (labels[idx].isNotEmpty()) {
                        Text(labels[idx], color = G.yellow, fontSize = 16.sp, lineHeight = 25.sp)
                    } else {
                        Text(
                            if (item.level % 2 == 0) "\u2022" else "\u25E6",
                            color = G.orange,
                            fontSize = 16.sp,
                            lineHeight = 25.sp
                        )
                    }
                }
                val done = ch == true
                RichText(
                    Markdown.inline(item.text, tagRules),
                    TextStyle(
                        color = if (done) G.gray else LocalBodyColor.current.takeOrElse { G.fg },
                        fontSize = 16.sp,
                        lineHeight = 25.sp,
                        textDecoration = if (done) TextDecoration.LineThrough else null
                    ),
                    Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun TableView(t: Block.Table, tagRules: Map<String, TagMetadata>) {
    val cols = t.header.size
    val widths = remember(t) {
        (0 until cols).map { c ->
            val m = maxOf(t.header[c].length, t.rows.maxOfOrNull { it[c].length } ?: 0)
            (m * 8 + 28).coerceIn(80, 260).dp
        }
    }
    Column(
        Modifier
            .horizontalScroll(rememberScrollState())
            .border(1.dp, G.bg2)
    ) {
        for (r in -1 until t.rows.size) {
            val header = r == -1
            val row = if (header) t.header else t.rows[r]
            Row(Modifier.height(IntrinsicSize.Min)) {
                row.forEachIndexed { c, cell ->
                    val align = when (t.aligns.getOrElse(c) { 0 }) {
                        1 -> TextAlign.Center
                        2 -> TextAlign.End
                        else -> TextAlign.Start
                    }
                    Box(
                        Modifier
                            .width(widths[c])
                            .fillMaxHeight()
                            .background(if (header) G.bg1 else G.bg0)
                            .border(0.5.dp, G.bg2)
                            .padding(8.dp)
                    ) {
                        RichText(
                            Markdown.inline(cell, tagRules),
                            TextStyle(
                                color = G.fg,
                                fontSize = 14.sp,
                                lineHeight = 21.sp,
                                fontWeight = if (header) FontWeight.Bold else FontWeight.Normal,
                                textAlign = align
                            ),
                            Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}
