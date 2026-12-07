package com.nejuni.umeos

import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.AudioAttributes
import android.media.ExifInterface
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.MotionPhotosOn
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

/** What a memo attachment can be played as inside the app. */
enum class MediaKind { IMAGE, VIDEO, AUDIO }

fun mediaKindOf(attachment: Attachment): MediaKind? = when (attachment.kind()) {
    AttachmentKind.IMAGE -> MediaKind.IMAGE
    AttachmentKind.VIDEO -> MediaKind.VIDEO
    AttachmentKind.AUDIO -> MediaKind.AUDIO
    else -> null
}

class MediaStream(val url: String, val headers: Map<String, String>)

/** Hooks the viewer uses to reach the server without knowing about the API class. */
class MediaLoader(
    val cached: (Attachment) -> File?,
    val stream: (Attachment) -> MediaStream,
    val downloadTracked: suspend (Attachment, (Long, Long) -> Unit) -> File,
    val thumbnail: suspend (Attachment) -> Bitmap? = { null },
    val motionStream: ((Attachment) -> MediaStream)? = null,
    val downloadMotion: (suspend (Attachment) -> File)? = null
) {
    suspend fun download(attachment: Attachment): File = downloadTracked(attachment) { _, _ -> }
}

/** Opens a downloaded attachment in another app (view for media/pdf/text, share for other files). */
fun openAttachmentExternally(context: Context, attachment: Attachment, file: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val kind = attachment.kind()
    val mime = attachment.type.lowercase().ifBlank { "*/*" }
    val canView = kind in setOf(
        AttachmentKind.IMAGE, AttachmentKind.VIDEO, AttachmentKind.AUDIO,
        AttachmentKind.PDF, AttachmentKind.TEXT, AttachmentKind.CODE
    )
    val intent = if (canView) Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
    else Intent(Intent.ACTION_SEND).setType("*/*").putExtra(Intent.EXTRA_STREAM, uri)
    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    intent.clipData = android.content.ClipData.newUri(context.contentResolver, attachment.filename, uri)
    val title = when (kind) {
        AttachmentKind.IMAGE -> "View image"
        AttachmentKind.VIDEO -> "Play video"
        AttachmentKind.AUDIO -> "Play audio"
        AttachmentKind.PDF -> "Open PDF"
        AttachmentKind.TEXT, AttachmentKind.CODE -> "Open text"
        else -> "Share file"
    }
    context.startActivity(Intent.createChooser(intent, title))
}

private fun safeFileName(attachment: Attachment): String =
    attachment.filename.substringAfterLast('/').substringAfterLast('\\').ifBlank { "attachment" }

/** Copies [file] into the public Downloads folder (Android 10+ via MediaStore, or public Downloads dir on 8-9). */
@Suppress("DEPRECATION")
internal fun saveToDownloads(context: Context, file: File, name: String, mime: String): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "umeos")
        if (!dir.exists() && !dir.mkdirs()) return false
        val dst = File(dir, name)
        return runCatching { file.copyTo(dst, overwrite = true); true }.getOrDefault(false)
    }
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, name)
        put(MediaStore.Downloads.MIME_TYPE, mime.ifBlank { "application/octet-stream" })
        put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/umeos")
        put(MediaStore.Downloads.IS_PENDING, 1)
    }
    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
    try {
        val out = resolver.openOutputStream(uri) ?: error("Cannot write to Downloads")
        out.use { o -> file.inputStream().use { it.copyTo(o) } }
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return true
    } catch (e: Exception) {
        resolver.delete(uri, null, null)
        throw e
    }
}

private fun Context.findActivity(): ComponentActivity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is ComponentActivity) return c
        c = c.baseContext
    }
    return null
}

private fun formatTime(ms: Int): String {
    val total = (ms.coerceAtLeast(0) / 1000)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** Pauses playback whenever the app leaves the foreground. */
@Composable
private fun PauseOnStop(onStop: () -> Unit) {
    val activity = LocalContext.current.findActivity() ?: return
    val current by rememberUpdatedState(onStop)
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) current() }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }
}

/**
 * Full-screen glass viewer for a memo's attachments. Swipe left/right (or use the arrows) to move
 * between them. Images (with motion photo support), video, audio, PDFs, and text/code preview inline;
 * other files show a typed card with download and external open.
 */
@Composable
fun MediaViewer(
    items: List<Attachment>,
    startIndex: Int,
    loader: MediaLoader,
    onExternal: (Attachment) -> Unit,
    onClose: () -> Unit
) {
    if (items.isEmpty()) { LaunchedEffect(Unit) { onClose() }; return }
    val pager = rememberPagerState(initialPage = startIndex.coerceIn(0, items.lastIndex)) { items.size }
    val item = items[pager.currentPage.coerceIn(0, items.lastIndex)]
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var pendingFile by remember { mutableStateOf<File?>(null) }
    val transfer = remember { mutableStateOf<Transfer?>(null) }
    val tracked = remember(loader) {
        MediaLoader(
            cached = loader.cached,
            stream = loader.stream,
            downloadTracked = { a, _ ->
                val t = Transfer(a.filename, false, a.size)
                transfer.value = t
                try {
                    loader.downloadTracked(a) { done, total -> t.done = done; if (total > 0) t.total = total }
                } finally {
                    if (transfer.value === t) transfer.value = null
                }
            },
            thumbnail = loader.thumbnail,
            motionStream = loader.motionStream,
            downloadMotion = loader.downloadMotion
        )
    }
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(item.type.ifBlank { "application/octet-stream" })
    ) { target ->
        val src = pendingFile
        pendingFile = null
        if (target != null && src != null) scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(target)?.use { o -> src.inputStream().use { it.copyTo(o) } }
                }
                Toast.makeText(context, "Saved", Toast.LENGTH_SHORT).show()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, e.message ?: "Could not save file", Toast.LENGTH_LONG).show()
            }
        }
    }
    val download: () -> Unit = {
        val current = items[pager.currentPage.coerceIn(0, items.lastIndex)]
        if (!saving) scope.launch {
            saving = true
            try {
                val file = tracked.download(current)
                val name = safeFileName(current)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val mime = current.type.ifBlank { "application/octet-stream" }
                    val ok = withContext(Dispatchers.IO) { saveToDownloads(context, file, name, mime) }
                    Toast.makeText(context, if (ok) "Saved to Downloads: $name" else "Could not save file", Toast.LENGTH_LONG).show()
                } else {
                    pendingFile = file
                    picker.launch(name)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, e.message ?: "Download failed", Toast.LENGTH_LONG).show()
            } finally {
                saving = false
            }
        }
    }
    val go: (Int) -> Unit = { delta ->
        scope.launch { pager.animateScrollToPage((pager.currentPage + delta + items.size) % items.size) }
    }
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.95f))) {
            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), key = { items[it].name + it }) { page ->
                val att = items[page]
                if (pager.settledPage == page) {
                    when (att.kind()) {
                        AttachmentKind.IMAGE -> ImagePane(att, tracked)
                        AttachmentKind.VIDEO -> VideoPane(att, tracked)
                        AttachmentKind.AUDIO -> AudioPane(att, tracked)
                        AttachmentKind.PDF -> PdfPane(att, tracked)
                        AttachmentKind.TEXT, AttachmentKind.CODE -> TextPane(att, tracked)
                        else -> FilePane(att)
                    }
                } else Box(Modifier.fillMaxSize())
            }
            Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding().padding(horizontal = 10.dp, vertical = 8.dp)) {
                Row(
                    Modifier.fillMaxWidth()
                        .clip(Glass.bar).background(Color.Black.copy(alpha = 0.6f)).glass(Glass.bar)
                        .padding(horizontal = 2.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.size(42.dp)) { Icon(Icons.Filled.Close, "Close", tint = G.fg) }
                    Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                        Text(item.filename, color = G.fg, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            if (items.size > 1) "${pager.currentPage + 1} / ${items.size} · ${item.type}" else item.type,
                            color = G.gray, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall
                        )
                    }
                    if (items.size > 1) {
                        IconButton(onClick = { go(-1) }, modifier = Modifier.size(42.dp)) { Icon(Icons.Filled.ChevronLeft, "Previous", tint = G.fg) }
                        IconButton(onClick = { go(1) }, modifier = Modifier.size(42.dp)) { Icon(Icons.Filled.ChevronRight, "Next", tint = G.fg) }
                    }
                    IconButton(onClick = download, enabled = !saving, modifier = Modifier.size(42.dp)) {
                        if (saving) CircularProgressIndicator(color = G.yellow, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                        else Icon(Icons.Filled.FileDownload, "Download", tint = G.yellow)
                    }
                    IconButton(onClick = { onExternal(item) }, modifier = Modifier.size(42.dp)) { Icon(Icons.AutoMirrored.Filled.OpenInNew, "Open with another app", tint = G.fg) }
                }
                transfer.value?.takeIf { it.total >= 1_048_576L || it.total <= 0L }?.let {
                    TransferBar(it, Modifier.padding(top = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun Centered(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally, content = content)
}

@Composable
private fun Loading() = Centered { CircularProgressIndicator(color = G.yellow, strokeWidth = 3.dp) }

@Composable
private fun ErrorNote(message: String) = Centered {
    Icon(Icons.Filled.BrokenImage, null, tint = G.gray, modifier = Modifier.size(48.dp))
    Spacer(Modifier.height(8.dp))
    Text(message, color = G.fg4, textAlign = TextAlign.Center)
}

/** Glass transport bar: play/pause, ±10 s, seek slider and time. */
@Composable
private fun TransportBar(
    modifier: Modifier,
    playing: Boolean,
    position: Int,
    duration: Int,
    enabled: Boolean,
    onToggle: () -> Unit,
    onSeek: (Int) -> Unit
) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    Column(modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp).navigationBarsPadding().clip(Glass.card).background(Color.Black.copy(alpha = 0.5f)).glass(Glass.card).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Slider(
            value = (dragging ?: position.toFloat()).coerceIn(0f, max(duration, 1).toFloat()),
            onValueChange = { dragging = it },
            onValueChangeFinished = { dragging?.let { onSeek(it.toInt()) }; dragging = null },
            valueRange = 0f..max(duration, 1).toFloat(),
            enabled = enabled,
            colors = SliderDefaults.colors(
                thumbColor = G.yellow, activeTrackColor = G.yellow,
                inactiveTrackColor = G.fg.copy(alpha = 0.2f),
                disabledThumbColor = G.gray, disabledActiveTrackColor = G.gray
            )
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(formatTime((dragging ?: position.toFloat()).toInt()), color = G.fg4, style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(56.dp))
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { onSeek((position - 10_000).coerceAtLeast(0)) }, enabled = enabled) { Icon(Icons.Filled.Replay10, "Back 10 seconds", tint = G.fg) }
            IconButton(
                onClick = onToggle, enabled = enabled,
                modifier = Modifier.size(52.dp).glass(Glass.pill, tint = G.yellow, strength = 1.6f)
            ) { Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause" else "Play", tint = G.yellow, modifier = Modifier.size(30.dp)) }
            IconButton(onClick = { onSeek((position + 10_000).coerceAtMost(max(duration, 1))) }, enabled = enabled) { Icon(Icons.Filled.Forward10, "Forward 10 seconds", tint = G.fg) }
            Spacer(Modifier.weight(1f))
            Text(formatTime(duration), color = G.fg4, style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(56.dp), textAlign = TextAlign.End)
        }
    }
}

// ---------------------------------------------------------------- PDF, Text/Code, and Other files

@Composable
private fun PdfPane(item: Attachment, loader: MediaLoader) {
    var pages by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(item.name) {
        try {
            val file = loader.download(item)
            val rendered = withContext(Dispatchers.IO) {
                val out = mutableListOf<Bitmap>()
                val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                pfd.use { fd ->
                    PdfRenderer(fd).use { renderer ->
                        val count = minOf(renderer.pageCount, 30)
                        for (i in 0 until count) {
                            renderer.openPage(i).use { page ->
                                val w = (page.width * 2).coerceIn(600, 1600)
                                val h = (page.height * (w.toFloat() / page.width.coerceAtLeast(1))).toInt().coerceAtLeast(1)
                                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                bmp.eraseColor(android.graphics.Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                out += bmp
                            }
                        }
                    }
                }
                out
            }
            pages = rendered
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = e.message ?: "Could not render PDF"
        }
    }
    DisposableEffect(item.name) {
        onDispose { pages = emptyList() }
    }

    when {
        error != null -> ErrorNote(error!!)
        pages.isEmpty() -> Loading()
        else -> LazyColumn(
            Modifier.fillMaxSize().padding(top = 80.dp, bottom = 20.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(pages) { idx, bmp ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Page ${idx + 1}",
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    )
                    Text("Page ${idx + 1} / ${pages.size}", color = G.gray, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun TextPane(item: Attachment, loader: MediaLoader) {
    val clip = LocalClipboardManager.current
    var text by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(item.name) {
        try {
            val file = loader.download(item)
            text = withContext(Dispatchers.IO) {
                val maxRead = 256 * 1024
                if (file.length() > maxRead) file.inputStream().use { it.readNBytes(maxRead).toString(Charsets.UTF_8) + "\n… (truncated)" }
                else file.readText()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = e.message ?: "Could not read file"
        }
    }

    when {
        error != null -> ErrorNote(error!!)
        text == null -> Loading()
        else -> Column(
            Modifier.fillMaxSize().padding(top = 84.dp, bottom = 16.dp, start = 12.dp, end = 12.dp)
                .glass(Glass.card).padding(14.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${item.kind().name} · ${formatAttachmentSize(item.size)}", color = G.yellow, fontSize = 12.sp, modifier = Modifier.weight(1f))
                GlassPillButton("Copy", { clip.setText(AnnotatedString(text.orEmpty())) }, color = G.yellow, icon = Icons.Outlined.ContentCopy, height = 34.dp)
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.weight(1f).verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState())) {
                Text(
                    text = text.orEmpty(),
                    color = G.fg,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    lineHeight = 20.sp
                )
            }
        }
    }
}

@Composable
private fun FilePane(item: Attachment) {
    val kind = item.kind()
    Centered {
        Column(
            Modifier.glass(Glass.card).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.size(96.dp).glass(Glass.pill, tint = G.yellow, strength = 1.4f), contentAlignment = Alignment.Center) {
                Icon(attachmentKindIcon(kind), null, tint = G.yellow, modifier = Modifier.size(48.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text(kind.name, color = G.yellow, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(item.filename, color = G.fg, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text("${item.type} · ${formatAttachmentSize(item.size)}", color = G.gray, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Text("Use the buttons at the top to download or open in another app.", color = G.fg4, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
        }
    }
}

// ---------------------------------------------------------------- Image (+ Motion Photo)

private fun decodeImage(file: File, maxEdge: Int = 2560): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (max(bounds.outWidth, bounds.outHeight) / sample > maxEdge) sample *= 2
    val bitmap = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    val degrees = runCatching {
        when (ExifInterface(file.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    }.getOrDefault(0f)
    if (degrees == 0f) return bitmap
    val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(degrees) }, true)
    if (rotated !== bitmap) bitmap.recycle()
    return rotated
}

@Composable
private fun ImagePane(item: Attachment, loader: MediaLoader) {
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var showMotion by remember { mutableStateOf(false) }
    var motionFile by remember { mutableStateOf<File?>(null) }
    var motionError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(item.name) {
        try {
            bitmap = withContext(Dispatchers.IO) { decodeImage(loader.download(item)) }
            if (bitmap == null) error = "This image format can't be shown here. Use “Open with” at the top."
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = e.message ?: "Could not load image"
        }
    }
    LaunchedEffect(showMotion, item.name) {
        if (showMotion && motionFile == null && loader.downloadMotion != null) {
            motionError = null
            try {
                motionFile = loader.downloadMotion.invoke(item)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                motionError = e.message ?: "Could not load motion clip"
            }
        }
    }
    DisposableEffect(item.name) { onDispose { bitmap = null } }
    val shown = bitmap

    Box(Modifier.fillMaxSize()) {
        if (showMotion && motionFile != null) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    VideoView(ctx).apply {
                        setVideoURI(Uri.fromFile(motionFile))
                        setOnPreparedListener { mp -> mp.isLooping = true; start() }
                    }
                }
            )
        } else {
            when {
                error != null -> ErrorNote(error!!)
                shown == null -> Loading()
                else -> {
                    var scale by remember { mutableFloatStateOf(1f) }
                    var offset by remember { mutableStateOf(Offset.Zero) }
                    var box by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
                    fun clamp(o: Offset, s: Float): Offset {
                        val mx = box.width * (s - 1f) / 2f
                        val my = box.height * (s - 1f) / 2f
                        return Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my))
                    }
                    Image(
                        bitmap = shown.asImageBitmap(),
                        contentDescription = item.filename,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                            .onSizeChanged { box = it }
                            .pointerInput(Unit) {
                                detectTapGestures(onDoubleTap = {
                                    if (scale > 1f) { scale = 1f; offset = Offset.Zero } else scale = 2.5f
                                })
                            }
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    do {
                                        val event = awaitPointerEvent()
                                        if (event.changes.size > 1 || scale > 1f) {
                                            val zoom = event.calculateZoom()
                                            val pan = event.calculatePan()
                                            scale = (scale * zoom).coerceIn(1f, 6f)
                                            offset = if (scale <= 1f) Offset.Zero else clamp(offset + pan, scale)
                                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                                        }
                                    } while (event.changes.any { it.pressed })
                                }
                            }
                            .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y)
                    )
                }
            }
        }

        if (item.isMotionPhoto()) {
            Column(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                motionError?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
                GlassPillButton(
                    text = if (showMotion) "Show Photo" else "Play Live Motion",
                    icon = Icons.Filled.MotionPhotosOn,
                    color = G.yellow,
                    onClick = { showMotion = !showMotion }
                )
            }
        }
    }
}

// ---------------------------------------------------------------- Video

@Composable
private fun VideoPane(item: Attachment, loader: MediaLoader) {
    val context = LocalContext.current
    var file by remember { mutableStateOf(loader.cached(item)) }
    var view by remember { mutableStateOf<VideoView?>(null) }
    var ready by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableIntStateOf(0) }
    var duration by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var fallback by remember { mutableStateOf(false) }

    LaunchedEffect(fallback) {
        if (fallback && file == null) {
            try { file = loader.download(item) }
            catch (e: CancellationException) { throw e }
            catch (e: Throwable) { error = e.message ?: "Could not load video" }
        }
    }
    LaunchedEffect(view, ready) {
        while (ready) {
            view?.let { v -> runCatching { position = v.currentPosition; playing = v.isPlaying } }
            delay(250)
        }
    }
    PauseOnStop { view?.let { v -> runCatching { if (v.isPlaying) v.pause(); playing = false } } }
    DisposableEffect(Unit) { onDispose { runCatching { view?.stopPlayback() }; view = null } }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val frame = FrameLayout(ctx)
                val v = VideoView(ctx)
                v.setOnPreparedListener { mp ->
                    duration = mp.duration
                    ready = true
                    v.start()
                    playing = true
                }
                v.setOnCompletionListener { playing = false; position = duration }
                v.setOnErrorListener { _, _, _ ->
                    ready = false
                    if (file == null && !fallback) fallback = true else error = "This video can't be played. Use “Open with” at the top."
                    true
                }
                frame.addView(v, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER))
                view = v
                frame
            },
            update = {
                val v = view ?: return@AndroidView
                val f = file
                val key = f?.absolutePath ?: "stream"
                if (v.tag != key && (f != null || !fallback)) {
                    v.tag = key
                    ready = false
                    if (f != null) v.setVideoURI(Uri.fromFile(f))
                    else {
                        val s = loader.stream(item)
                        v.setVideoURI(Uri.parse(s.url), s.headers)
                    }
                }
            }
        )
        if (error != null) ErrorNote(error!!)
        else if (!ready) Loading()
        TransportBar(
            Modifier.align(Alignment.BottomCenter), playing, position, duration, ready,
            onToggle = { view?.let { v -> if (v.isPlaying) { v.pause(); playing = false } else { v.start(); playing = true } } },
            onSeek = { ms -> view?.seekTo(ms); position = ms }
        )
    }
}

// ---------------------------------------------------------------- Audio

@Composable
private fun AudioPane(item: Attachment, loader: MediaLoader) {
    val context = LocalContext.current
    var file by remember { mutableStateOf(loader.cached(item)) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var ready by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableIntStateOf(0) }
    var duration by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var fallback by remember { mutableStateOf(false) }

    DisposableEffect(file) {
        val mp = MediaPlayer()
        ready = false
        try {
            mp.setAudioAttributes(AudioAttributes.Builder().setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).setUsage(AudioAttributes.USAGE_MEDIA).build())
            val f = file
            if (f != null) mp.setDataSource(f.absolutePath)
            else {
                val s = loader.stream(item)
                mp.setDataSource(context, Uri.parse(s.url), s.headers)
            }
            mp.setOnPreparedListener { duration = it.duration; ready = true; it.start(); playing = true }
            mp.setOnCompletionListener { playing = false; position = duration }
            mp.setOnErrorListener { _, _, _ ->
                ready = false
                if (file == null && !fallback) fallback = true else error = "This audio can't be played. Use “Open with” at the top."
                true
            }
            mp.prepareAsync()
        } catch (e: Exception) {
            if (file == null && !fallback) fallback = true else error = e.message ?: "Could not play audio"
        }
        player = mp
        onDispose { player = null; ready = false; runCatching { mp.release() } }
    }
    LaunchedEffect(fallback) {
        if (fallback && file == null) {
            try { file = loader.download(item) }
            catch (e: CancellationException) { throw e }
            catch (e: Throwable) { error = e.message ?: "Could not load audio" }
        }
    }
    LaunchedEffect(player, ready) {
        val mp = player
        while (ready && mp != null) {
            runCatching { position = mp.currentPosition; playing = mp.isPlaying }
            delay(250)
        }
    }
    PauseOnStop { player?.let { mp -> runCatching { if (mp.isPlaying) mp.pause(); playing = false } } }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.align(Alignment.Center).padding(horizontal = 28.dp).glass(Glass.card).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.size(96.dp).glass(Glass.pill, tint = G.yellow, strength = 1.4f), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.MusicNote, null, tint = G.yellow, modifier = Modifier.size(48.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text(item.filename, color = G.fg, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (error != null) { Spacer(Modifier.height(8.dp)); Text(error!!, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall) }
            else if (!ready) { Spacer(Modifier.height(12.dp)); CircularProgressIndicator(color = G.yellow, strokeWidth = 2.dp, modifier = Modifier.size(22.dp)) }
        }
        TransportBar(
            Modifier.align(Alignment.BottomCenter), playing, position, duration, ready,
            onToggle = { player?.let { mp -> runCatching { if (mp.isPlaying) { mp.pause(); playing = false } else { mp.start(); playing = true } } } },
            onSeek = { ms -> player?.let { runCatching { it.seekTo(ms) } }; position = ms }
        )
    }
}
