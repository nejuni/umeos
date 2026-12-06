package com.nejuni.umeos

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A file chosen (or recorded) on the device that is waiting to be uploaded. */
class UploadItem(val uri: Uri, val filename: String, val mime: String, val size: Long)

/** Progress of one upload or download, observed by [TransferBar]. */
class Transfer(val title: String, val upload: Boolean, total: Long) {
    var done by mutableLongStateOf(0L)
    var total by mutableLongStateOf(total)
}

fun resolveUpload(context: Context, uri: Uri): UploadItem {
    var name = ""
    var size = -1L
    if (uri.scheme == "content") {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { name = c.getString(it).orEmpty() }
                    c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { size = c.getLong(it) }
                }
            }
        }
    } else if (uri.scheme == "file") {
        uri.path?.let { File(it).let { f -> name = f.name; size = f.length() } }
    }
    if (name.isBlank()) name = uri.lastPathSegment?.substringAfterLast('/').orEmpty().ifBlank { "attachment" }
    val ext = name.substringAfterLast('.', "").lowercase()
    val mime = context.contentResolver.getType(uri)?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
        ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        ?: "application/octet-stream"
    return UploadItem(uri, name, mime, size)
}

/** Liquid glass progress bar: gradient fill with a wet highlight and a moving sheen. */
@Composable
fun LiquidProgress(fraction: Float, indeterminate: Boolean, modifier: Modifier = Modifier) {
    val animated by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(300), label = "progress")
    val transition = rememberInfiniteTransition(label = "liquid")
    val phase by transition.animateFloat(
        0f, 1f, infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Restart), label = "phase"
    )
    Box(
        modifier.height(14.dp).clip(Glass.pill)
            .background(G.fg.copy(alpha = 0.10f))
            .border(1.dp, Glass.edge, Glass.pill)
            .drawBehind {
                val w = size.width
                val h = size.height
                val fillW = if (indeterminate) w * 0.35f else w * animated
                val start = if (indeterminate) (w + fillW) * phase - fillW else 0f
                val x0 = start.coerceAtLeast(0f)
                val x1 = (start + fillW).coerceAtMost(w)
                if (x1 - x0 > 1f) {
                    val corner = CornerRadius(h / 2f)
                    drawRoundRect(
                        brush = Brush.horizontalGradient(listOf(G.yellow, G.aqua), startX = x0, endX = x1),
                        topLeft = Offset(x0, 0f), size = Size(x1 - x0, h), cornerRadius = corner
                    )
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.32f),
                        topLeft = Offset(x0 + h * 0.4f, h * 0.15f),
                        size = Size((x1 - x0 - h * 0.8f).coerceAtLeast(0f), h * 0.28f),
                        cornerRadius = CornerRadius(h * 0.14f)
                    )
                    val sx = x0 + (x1 - x0) * phase
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            listOf(Color.Transparent, Color.White.copy(alpha = 0.35f), Color.Transparent),
                            startX = sx - h * 2f, endX = sx + h * 2f
                        ),
                        topLeft = Offset(x0, 0f), size = Size(x1 - x0, h), cornerRadius = corner
                    )
                }
            }
    )
}

/** Glass card showing an upload or download in flight. */
@Composable
fun TransferBar(transfer: Transfer, modifier: Modifier = Modifier) {
    val total = transfer.total
    val done = transfer.done
    val known = total > 0
    val fraction = if (known) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
    Column(modifier.fillMaxWidth().clip(Glass.card).background(Color.Black.copy(alpha = 0.35f)).glass(Glass.card).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(if (transfer.upload) Icons.Filled.FileUpload else Icons.Filled.FileDownload, null, tint = G.yellow, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                (if (transfer.upload) "Uploading " else "Downloading ") + transfer.title,
                color = G.fg, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f)
            )
            if (known) Text("${(fraction * 100).toInt()}%", color = G.yellow, style = MaterialTheme.typography.labelMedium)
        }
        Spacer(Modifier.height(8.dp))
        LiquidProgress(fraction, indeterminate = !known, modifier = Modifier.fillMaxWidth())
        if (known) {
            Spacer(Modifier.height(4.dp))
            Text("${formatAttachmentSize(done)} / ${formatAttachmentSize(total)}", color = G.gray, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun SheetRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(Glass.small).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(42.dp).glass(Glass.pill, tint = G.yellow, strength = 1.2f), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = G.yellow, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, color = G.fg)
            Text(subtitle, color = G.gray, style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** "Add attachment" glass menu: photo/video, audio file, any file, or record audio. */
@Composable
fun AddAttachmentDialog(onDismiss: () -> Unit, onPicked: (List<UploadItem>) -> Unit) {
    val context = LocalContext.current
    var recording by remember { mutableStateOf(false) }
    val handle: (List<Uri>) -> Unit = { uris ->
        if (uris.isNotEmpty()) onPicked(uris.map { resolveUpload(context, it) })
        onDismiss()
    }
    val media = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { handle(it) }
    val docs = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { handle(it) }

    if (recording) {
        RecorderDialog(
            onDismiss = onDismiss,
            onRecorded = { onPicked(listOf(it)); onDismiss() }
        )
        return
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().clip(Glass.card).background(G.bg1.copy(alpha = 0.92f)).glass(Glass.card).padding(14.dp)) {
            Text("Add attachment", color = G.fg, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 10.dp, bottom = 8.dp))
            SheetRow(Icons.Filled.PhotoLibrary, "Photo or video", "Pick from your gallery") {
                media.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            }
            SheetRow(Icons.Filled.AudioFile, "Audio file", "mp3, m4a, webm, wav…") { docs.launch(arrayOf("audio/*")) }
            SheetRow(Icons.Filled.Mic, "Record audio", "Use the microphone") { recording = true }
            SheetRow(Icons.Filled.AttachFile, "Any file", "PDF, documents, archives…") { docs.launch(arrayOf("*/*")) }
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text("Cancel", color = G.yellow) }
        }
    }
}

private class RecState {
    var recorder: MediaRecorder? = null
    var file: File? = null
    var startedAt = 0L
}

private fun mmss(ms: Long): String {
    val s = (ms / 1000).toInt()
    return "%d:%02d".format(s / 60, s % 60)
}

/** Records microphone audio to an m4a file and hands it back as an [UploadItem]. */
@Composable
private fun RecorderDialog(onDismiss: () -> Unit, onRecorded: (UploadItem) -> Unit) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
    var denied by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var elapsed by remember { mutableLongStateOf(0L) }
    val state = remember { RecState() }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> granted = ok; denied = !ok }

    LaunchedEffect(Unit) { if (!granted) permission.launch(Manifest.permission.RECORD_AUDIO) }

    DisposableEffect(granted) {
        if (granted) {
            val file = File(context.cacheDir, "rec_${System.currentTimeMillis()}.m4a")
            try {
                @Suppress("DEPRECATION")
                val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()
                r.setAudioSource(MediaRecorder.AudioSource.MIC)
                r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                r.setAudioEncodingBitRate(96_000)
                r.setAudioSamplingRate(44_100)
                r.setOutputFile(file.absolutePath)
                r.prepare()
                r.start()
                state.recorder = r
                state.file = file
                state.startedAt = SystemClock.elapsedRealtime()
            } catch (e: Exception) {
                failure = e.message ?: "Could not start recording"
                runCatching { state.recorder?.release() }
                state.recorder = null
                file.delete()
            }
        }
        onDispose {
            // Still recording when the dialog closes: discard.
            state.recorder?.let { r -> runCatching { r.stop() }; runCatching { r.release() } }
            state.recorder = null
            state.file?.takeIf { it.exists() && !it.name.startsWith("done_") }?.let { f -> if (state.file != null) f.delete() }
        }
    }
    LaunchedEffect(granted, failure) {
        while (granted && failure == null) {
            if (state.recorder != null) elapsed = SystemClock.elapsedRealtime() - state.startedAt
            kotlinx.coroutines.delay(200)
        }
    }

    val pulse by rememberInfiniteTransition(label = "rec").animateFloat(
        0.35f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pulse"
    )

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().clip(Glass.card).background(G.bg1.copy(alpha = 0.92f)).glass(Glass.card).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Record audio", color = G.fg, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(16.dp))
            when {
                failure != null -> Text(failure!!, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                denied -> Text("Microphone permission was denied. Allow it in system settings to record.", color = G.fg4, textAlign = TextAlign.Center)
                !granted -> Text("Waiting for microphone permission…", color = G.fg4, textAlign = TextAlign.Center)
                else -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(14.dp).clip(CircleShape).background(G.red.copy(alpha = pulse)))
                        Spacer(Modifier.width(10.dp))
                        Text(mmss(elapsed), color = G.fg, style = MaterialTheme.typography.headlineMedium)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("Cancel", color = G.gray) }
                if (granted && failure == null) {
                    TextButton(onClick = {
                        val r = state.recorder
                        val f = state.file
                        if (r != null && f != null) {
                            val ok = runCatching { r.stop() }.isSuccess
                            runCatching { r.release() }
                            state.recorder = null
                            if (ok && f.length() > 0) {
                                val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                                val named = File(f.parentFile, "done_recording-$stamp.m4a")
                                if (f.renameTo(named)) state.file = named
                                val final = state.file ?: f
                                onRecorded(UploadItem(Uri.fromFile(final), "recording-$stamp.m4a", "audio/mp4", final.length()))
                            } else {
                                f.delete()
                                state.file = null
                                failure = "Recording was too short. Try again."
                            }
                        }
                    }) { Text("Attach", color = G.yellow) }
                }
            }
        }
    }
}
