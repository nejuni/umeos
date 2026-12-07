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
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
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

/** Transparent liquid-glass progress bar: no colour of its own, only theme-tinted frosted glass with a moving sheen. */
@Composable
fun LiquidProgress(fraction: Float, indeterminate: Boolean, modifier: Modifier = Modifier) {
    val animated by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(300), label = "progress")
    val transition = rememberInfiniteTransition(label = "liquid")
    val phase by transition.animateFloat(
        0f, 1f, infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Restart), label = "phase"
    )
    Box(
        modifier.height(14.dp).clip(Glass.pill)
            .background(G.bg0H.copy(alpha = 0.22f))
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
                        brush = Brush.verticalGradient(
                            listOf(G.fg.copy(alpha = 0.28f), G.fg.copy(alpha = 0.10f))
                        ),
                        topLeft = Offset(x0, 0f), size = Size(x1 - x0, h), cornerRadius = corner
                    )
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            listOf(G.fg.copy(alpha = 0.55f), G.fg.copy(alpha = 0.12f))
                        ),
                        topLeft = Offset(x0 + 0.5f, 0.5f), size = Size(x1 - x0 - 1f, h - 1f), cornerRadius = corner,
                        style = Stroke(width = 1.dp.toPx())
                    )
                    drawRoundRect(
                        color = G.fg.copy(alpha = 0.30f),
                        topLeft = Offset(x0 + h * 0.4f, h * 0.15f),
                        size = Size((x1 - x0 - h * 0.8f).coerceAtLeast(0f), h * 0.26f),
                        cornerRadius = CornerRadius(h * 0.13f)
                    )
                    val sx = x0 + (x1 - x0) * phase
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            listOf(Color.Transparent, G.fg.copy(alpha = 0.25f), Color.Transparent),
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
    Column(modifier.fillMaxWidth().glass(Glass.card, tint = G.bg1, strength = 1.2f).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(if (transfer.upload) Icons.Rounded.FileUpload else Icons.Rounded.Download, null, tint = G.fg, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                (if (transfer.upload) "Uploading " else "Downloading ") + transfer.title,
                color = G.fg, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f)
            )
            if (known) Text("${(fraction * 100).toInt()}%", color = G.fg, style = MaterialTheme.typography.labelMedium)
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
internal fun SheetRow(icon: ImageVector, title: String, subtitle: String, tint: Color = G.yellow, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(Glass.small).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(40.dp)
                .clip(Glass.pill)
                .background(G.badgeBg(tint))
                .border(0.85.dp, G.pillBorder(tint, active = true), Glass.pill),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = G.pillText(tint, active = true), modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, color = G.fg)
            Text(subtitle, color = G.gray, style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** "Add attachment" glass menu: photo/video, audio file, any file, or record audio (with optional AI transcription). */
@Composable
fun AddAttachmentDialog(
    onDismiss: () -> Unit,
    onPicked: (List<UploadItem>) -> Unit,
    onTranscribe: (suspend (File) -> String)? = null,
    onTranscribedText: ((String) -> Unit)? = null
) {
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
            onRecorded = { onPicked(listOf(it)); onDismiss() },
            onTranscribe = onTranscribe,
            onTranscribedText = { text ->
                onTranscribedText?.invoke(text)
                onDismiss()
            }
        )
        return
    }
    GlassDialog(onDismissRequest = onDismiss) {
        run {
            Text("Add attachment", color = G.fg, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 10.dp, bottom = 8.dp))
            SheetRow(Icons.Rounded.PhotoLibrary, "Photo or video", "Pick from your gallery") {
                media.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            }
            SheetRow(Icons.Rounded.AudioFile, "Audio file", "mp3, m4a, webm, wav…") { docs.launch(arrayOf("audio/*")) }
            SheetRow(Icons.Rounded.Mic, "Record audio", if (onTranscribe != null) "Record or transcribe to text" else "Use the microphone") { recording = true }
            SheetRow(Icons.Rounded.AttachFile, "Any file", "PDF, documents, archives…") { docs.launch(arrayOf("*/*")) }
            GlassPillButton("Cancel", onDismiss, color = G.fg, tint = G.bg3, modifier = Modifier.align(Alignment.End))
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

/** Records microphone audio to an m4a file and hands it back as an [UploadItem] or transcribes it. */
@Composable
private fun RecorderDialog(
    onDismiss: () -> Unit,
    onRecorded: (UploadItem) -> Unit,
    onTranscribe: (suspend (File) -> String)? = null,
    onTranscribedText: ((String) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
    var denied by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var transcribing by remember { mutableStateOf(false) }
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
            state.recorder?.let { r -> runCatching { r.stop() }; runCatching { r.release() } }
            state.recorder = null
            state.file?.takeIf { it.exists() && !it.name.startsWith("done_") }?.let { f -> f.delete() }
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

    fun finishRecording(): File? {
        val r = state.recorder ?: return null
        val f = state.file ?: return null
        val ok = runCatching { r.stop() }.isSuccess
        runCatching { r.release() }
        state.recorder = null
        return if (ok && f.length() > 0) {
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            val named = File(f.parentFile, "done_recording-$stamp.m4a")
            if (f.renameTo(named)) state.file = named
            state.file ?: f
        } else {
            f.delete()
            state.file = null
            failure = "Recording was too short. Try again."
            null
        }
    }

    GlassDialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Record audio", color = G.fg, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(16.dp))
            when {
                failure != null -> Text(failure!!, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                transcribing -> Text("Transcribing audio…", color = G.yellow, textAlign = TextAlign.Center)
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
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                GlassPillButton("Cancel", onDismiss, color = G.fg, tint = G.bg3, enabled = !transcribing)
                if (granted && failure == null && !transcribing) {
                    if (onTranscribe != null && onTranscribedText != null) {
                        GlassPillButton("Transcribe", icon = Icons.Rounded.TextFields, color = G.aqua, onClick = {
                            val final = finishRecording() ?: return@GlassPillButton
                            transcribing = true
                            scope.launch {
                                runCatching { onTranscribe(final) }
                                    .onSuccess { text ->
                                        final.delete()
                                        onTranscribedText(text)
                                    }
                                    .onFailure { err ->
                                        transcribing = false
                                        failure = friendlyMessage(err)
                                    }
                            }
                        })
                    }
                    GlassPillButton("Attach", color = G.yellow, onClick = {
                        val final = finishRecording() ?: return@GlassPillButton
                        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                        onRecorded(UploadItem(Uri.fromFile(final), "recording-$stamp.m4a", "audio/mp4", final.length()))
                    })
                }
            }
        }
    }
}
