# 17 — Attachment Display Guide (Android / Kotlin + Compose)

How to fetch, classify, and display every kind of attachment Memos supports: images, photos, videos, audio, and any other file type. This guide covers the API calls, URL construction, auth headers, MIME-type classification, and Compose UI patterns.

## 17.1 The `Attachment` resource

Every attachment is returned by the API as:

```json
{
  "name": "attachments/Xy7v9k",
  "creator": "users/steven",
  "filename": "photo.jpg",
  "type": "image/jpeg",
  "externalLink": "",
  "motionMedia": null,
  "mediaMetadata": {
    "width": 1024,
    "height": 768,
    "photo": {
      "captureTime": { "localDateTime": "2026-11-20T08:00:00", "utcOffset": "+08:00" },
      "location": { "latitude": 12.34, "longitude": 56.78 }
    }
  },
  "memo": "memos/AbCdEf",
  "size": 1234567,
  "createTime": "2026-11-20T08:00:00Z"
}
```

Key fields for display:

| Field | Type | What it tells you |
|---|---|---|
| `name` | string | Resource name: `attachments/{uid}`. Build the file URL from this. |
| `filename` | string | The original filename. Use for display and downloads. |
| `type` | string | MIME type (`image/jpeg`, `video/mp4`, `audio/mpeg`, `application/pdf`, etc.). **This is your primary classifier.** |
| `externalLink` | string | Non-empty when the content lives on an external CDN. Load this URL directly (no auth needed). |
| `motionMedia` | object | Non-null for Apple Live Photos and Android motion photos. See §17.8. |
| `mediaMetadata` | object | Photo/video metadata (dimensions, EXIF, capture time, GPS). |
| `size` | int64 | File size in bytes. Show human-readable ("1.2 MB"). |
| `memo` | string | The linked memo (`memos/{uid}`). |

## 17.2 Getting attachments

### From a memo

```kotlin
// List attachments on a memo
GET /api/{parent=memos/*}/attachments
// → { "attachments": [ Attachment, ... ], "nextPageToken": "" }
```

The `Memo` object returned by `ListMemos` / `GetMemo` also has an `attachments` field (populated by the server).

### Standalone list

```kotlin
// List all attachments the caller can read
GET /api/attachments?pageSize=50
// → { "attachments": [ Attachment, ... ], "nextPageToken": "" }
```

Filter by MIME type:

```
GET /api/attachments?filter=mime_type.startsWith("image/")
GET /api/attachments?filter=mime_type == "video/mp4"
```

## 17.3 Building the file URL

### Internal attachments (database, local, S3 storage)

```kotlin
val uid = attachment.name.removePrefix("attachments/")
val baseUrl = "http://10.0.2.2:5230"  // or your configured host

// Full-size content
val fullUrl = "$baseUrl/file/attachments/$uid"

// Thumbnail (JPEG, max 600px, cached server-side)
val thumbUrl = "$baseUrl/file/attachments/$uid?thumbnail=true"

// Motion photo video clip (Apple Live Photo / Android motion photo)
val motionUrl = "$baseUrl/file/attachments/$uid?motion=true"

// With filename (for download-friendly URL)
val downloadUrl = "$baseUrl/file/attachments/$uid/${attachment.filename}"
```

### External attachments

```kotlin
val url = if (attachment.externalLink.isNotEmpty()) {
    attachment.externalLink  // Public CDN URL, no auth needed
} else {
    "$baseUrl/file/attachments/$uid"  // Needs Authorization header
}
```

### Auth header

For internal attachments, every request to `/file/...` needs:

```
Authorization: Bearer <PAT>
```

For external attachments (`externalLink` set), no auth header is needed — the URL is public.

### Range requests

Video and audio support HTTP `Range` headers for seeking:

```kotlin
val req = Request.Builder()
    .url(url)
    .header("Authorization", "Bearer $pat")
    .header("Range", "bytes=0-1048575")  // First 1 MB
    .build()
```

The server responds with `206 Partial Content` and a `Content-Range` header.

## 17.4 MIME type classification

Classify the attachment by its `type` field to choose the right UI component:

```kotlin
enum class AttachmentKind {
    IMAGE,       // image/jpeg, image/png, image/gif, image/webp, image/heic, ...
    VIDEO,       // video/mp4, video/webm, video/quicktime, ...
    AUDIO,       // audio/mpeg, audio/wav, audio/mp4, audio/ogg, ...
    PDF,         // application/pdf
    TEXT,        // text/plain, text/markdown, text/csv, ...
    ARCHIVE,     // application/zip, application/x-tar, ...
    CODE,        // text/x-python, application/json, ...
    SPREADSHEET, // application/vnd.openxmlformats-officedocument.spreadsheetml.sheet, ...
    DOCUMENT,    // application/vnd.openxmlformats-officedocument.wordprocessingml.document, ...
    OTHER        // anything else
}

fun Attachment.kind(): AttachmentKind {
    val mime = type.lowercase()
    return when {
        mime.startsWith("image/") -> AttachmentKind.IMAGE
        mime.startsWith("video/") -> AttachmentKind.VIDEO
        mime.startsWith("audio/") -> AttachmentKind.AUDIO
        mime == "application/pdf" -> AttachmentKind.PDF
        mime.startsWith("text/") -> AttachmentKind.TEXT
        mime == "application/zip" || mime == "application/x-tar"
            || mime == "application/gzip" || mime == "application/x-7z-compressed" -> AttachmentKind.ARCHIVE
        mime.startsWith("text/x-") || mime == "application/json"
            || mime == "application/x-yaml" || mime == "application/x-sh" -> AttachmentKind.CODE
        mime.contains("spreadsheet") || mime.contains("excel") -> AttachmentKind.SPREADSHEET
        mime.contains("officedocument") || mime.contains("msword")
            || mime.contains("opendocument") -> AttachmentKind.DOCUMENT
        else -> AttachmentKind.OTHER
    }
}
```

## 17.5 Displaying images and photos

### Thumbnail in list view

For a grid or list of memos, always request the thumbnail (saves bandwidth and RAM):

```kotlin
@Composable
fun AttachmentThumbnail(attachment: Attachment, baseUrl: String, pat: String, modifier: Modifier) {
    val uid = attachment.name.removePrefix("attachments/")
    val thumbUrl = if (attachment.externalLink.isNotEmpty()) {
        attachment.externalLink  // External: no thumbnail API, use the URL directly
    } else {
        "$baseUrl/file/attachments/$uid?thumbnail=true"
    }

    AsyncImage(
        model = ImageRequest.Builder(LocalContext.current)
            .data(thumbUrl)
            .crossfade(true)
            .build(),
        contentDescription = attachment.filename,
        modifier = modifier
            .size(120.dp)
            .clip(RoundedCornerShape(8.dp)),
        imageLoader = authedImageLoader(pat)  // See §17.9
    )
}
```

### Full-size image in detail view

```kotlin
@Composable
fun FullImage(attachment: Attachment, baseUrl: String, pat: String) {
    val uid = attachment.name.removePrefix("attachments/")
    val url = if (attachment.externalLink.isNotEmpty()) {
        attachment.externalLink
    } else {
        "$baseUrl/file/attachments/$uid"
    }

    AsyncImage(
        model = ImageRequest.Builder(LocalContext.current)
            .data(url)
            .crossfade(true)
            .build(),
        contentDescription = attachment.filename,
        modifier = Modifier.fillMaxWidth(),
        imageLoader = authedImageLoader(pat)
    )
}
```

### Photo grid (multiple images on a memo)

```kotlin
@Composable
fun PhotoGrid(attachments: List<Attachment>, baseUrl: String, pat: String) {
    val images = attachments.filter { it.kind() == AttachmentKind.IMAGE }
    if (images.isEmpty()) return

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = Modifier.fillMaxWidth()
    ) {
        items(images) { attachment ->
            AttachmentThumbnail(attachment, baseUrl, pat, Modifier.fillMaxWidth().aspectRatio(1f))
        }
    }
}
```

### Motion photo badge

If `attachment.motionMedia` is non-null, show a "Live" badge:

```kotlin
if (attachment.motionMedia != null) {
    Badge(
        modifier = Modifier.align(Alignment.TopEnd).padding(4.dp),
        containerColor = MaterialTheme.colorScheme.primary
    ) {
        Text("Live", fontSize = 10.sp)
    }
}
```

Tapping the image can load the motion clip via `?motion=true`.

## 17.6 Displaying videos

### ExoPlayer integration

```kotlin
@Composable
fun VideoPlayer(attachment: Attachment, baseUrl: String, pat: String, modifier: Modifier) {
    val uid = attachment.name.removePrefix("attachments/")
    val url = if (attachment.externalLink.isNotEmpty()) {
        attachment.externalLink
    } else {
        "$baseUrl/file/attachments/$uid"
    }

    val context = LocalContext.current
    val exoPlayer = remember {
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(
                    DefaultHttpDataSource.Factory()
                        .setUserAgent("MemosAndroid")
                        .setDefaultRequestProperties(
                            if (attachment.externalLink.isEmpty())
                                mapOf("Authorization" to "Bearer $pat")
                            else emptyMap()
                        )
                )
            )
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(url))
                prepare()
            }
    }

    DisposableEffect(Unit) {
        onDispose { exoPlayer.release() }
    }

    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                player = exoPlayer
                useController = true
            }
        },
        modifier = modifier
    )
}
```

### Video thumbnail

Videos don't have server-side thumbnails. Use a frame from ExoPlayer or show a play-button overlay on the first frame:

```kotlin
@Composable
fun VideoThumbnail(attachment: Attachment, onClick: () -> Unit) {
    Box(modifier = Modifier
        .size(120.dp)
        .clip(RoundedCornerShape(8.dp))
        .background(Color.Black)
        .clickable { onClick() }
    ) {
        Icon(
            imageVector = Icons.Filled.PlayCircle,
            contentDescription = "Play video",
            tint = Color.White,
            modifier = Modifier.align(Alignment.Center).size(48.dp)
        )
        Text(
            text = attachment.filename,
            color = Color.White,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).padding(4.dp)
        )
    }
}
```

## 17.7 Displaying audio

### Simple audio player

```kotlin
@Composable
fun AudioPlayer(attachment: Attachment, baseUrl: String, pat: String) {
    val uid = attachment.name.removePrefix("attachments/")
    val url = if (attachment.externalLink.isNotEmpty()) {
        attachment.externalLink
    } else {
        "$baseUrl/file/attachments/$uid"
    }

    val context = LocalContext.current
    val exoPlayer = remember {
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(
                DefaultHttpDataSource.Factory()
                    .setDefaultRequestProperties(
                        if (attachment.externalLink.isEmpty())
                            mapOf("Authorization" to "Bearer $pat")
                        else emptyMap()
                    )
            )
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(url))
                prepare()
            }
    }

    DisposableEffect(Unit) {
        onDispose { exoPlayer.release() }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Filled.MusicNote,
            contentDescription = "Audio",
            modifier = Modifier.size(32.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(attachment.filename, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(formatDuration(attachment.mediaMetadata?.video?.durationSeconds), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // Play/pause button
        val isPlaying = remember { mutableStateOf(false) }
        IconButton(onClick = {
            if (isPlaying.value) exoPlayer.pause() else exoPlayer.play()
            isPlaying.value = !isPlaying.value
        }) {
            Icon(
                imageVector = if (isPlaying.value) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (isPlaying.value) "Pause" else "Play"
            )
        }
    }
}

fun formatDuration(seconds: Double?): String {
    if (seconds == null) return ""
    val mins = (seconds / 60).toInt()
    val secs = (seconds % 60).toInt()
    return "%d:%02d".format(mins, secs)
}
```

## 17.8 Motion photos (Apple Live Photo / Android motion photo)

### Classification

```kotlin
fun Attachment.isMotionPhoto(): Boolean = motionMedia != null

fun Attachment.motionKind(): String? = motionMedia?.let {
    when (it.family) {
        "APPLE_LIVE_PHOTO" -> "live"
        "ANDROID_MOTION_PHOTO" -> "motion"
        else -> null
    }
}
```

### Display

For Apple Live Photos, the still image is one attachment and the video is a separate one (both with the same `groupId`). For Android motion photos, the JPEG contains the embedded video.

```kotlin
@Composable
fun MotionPhotoViewer(attachment: Attachment, baseUrl: String, pat: String) {
    var showVideo by remember { mutableStateOf(false) }
    val uid = attachment.name.removePrefix("attachments/")

    if (showVideo) {
        // Load the motion clip
        VideoPlayer(attachment.copy(
            type = "video/mp4"  // The motion clip is video
        ), baseUrl, pat, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
    } else {
        Box {
            FullImage(attachment, baseUrl, pat)
            // "Live" badge
            Badge(
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                containerColor = MaterialTheme.colorScheme.primary
            ) { Text("Live", fontSize = 10.sp) }
        }
    }

    Button(onClick = { showVideo = !showVideo }) {
        Text(if (showVideo) "Show Photo" else "Play Motion")
    }
}
```

The motion clip URL is: `$baseUrl/file/attachments/$uid?motion=true`

## 17.9 Authenticated image loading with Coil

Create a dedicated `ImageLoader` that adds the PAT header:

```kotlin
// In your DI module / Application class
fun createImageLoader(pat: String, cacheDir: File): ImageLoader {
    val authClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            val req = chain.request().newBuilder()
                .header("Authorization", "Bearer $pat")
                .build()
            chain.proceed(req)
        }
        .build()

    return ImageLoader.Builder(cacheDir)
        .okHttpClient(authClient)
        .memoryCache {
            MemoryCache.Builder(cacheDir)
                .maxSizeBytes(32L * 1024 * 1024)  // 32 MB
                .build()
        }
        .crossfade(true)
        .build()
}
```

Use it for all internal attachment images:

```kotlin
AsyncImage(
    model = ImageRequest.Builder(context)
        .data("$baseUrl/file/attachments/$uid?thumbnail=true")
        .build(),
    imageLoader = authedImageLoader,  // The one with the auth interceptor
    contentDescription = attachment.filename,
    modifier = Modifier.size(120.dp)
)
```

For external attachments (`externalLink` set), use a regular `ImageLoader` without auth — the CDN URL is public.

## 17.10 Displaying other attachment types

### PDF

```kotlin
@Composable
fun PdfAttachment(attachment: Attachment, baseUrl: String, pat: String) {
    val uid = attachment.name.removePrefix("attachments/")
    val url = if (attachment.externalLink.isNotEmpty()) {
        attachment.externalLink
    } else {
        "$baseUrl/file/attachments/$uid"
    }

    // Option 1: Open in system PDF viewer via Intent
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(Uri.parse(url), "application/pdf")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(intent)
            }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.PictureAsPdf, "PDF", modifier = Modifier.size(32.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(attachment.filename, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(formatSize(attachment.size), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Filled.Download, "Download")
    }
}

fun formatSize(bytes: Long): String {
    return when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
        bytes < 1024 * 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024))
        else -> "%.1f GB".format(bytes / (1024.0 * 1024 * 1024))
    }
}
```

### Generic file card (for all other types)

```kotlin
@Composable
fun FileCard(attachment: Attachment, baseUrl: String, pat: String, onClick: () -> Unit) {
    val icon = when (attachment.kind()) {
        AttachmentKind.IMAGE -> Icons.Filled.Image
        AttachmentKind.VIDEO -> Icons.Filled.VideoFile
        AttachmentKind.AUDIO -> Icons.Filled.AudioFile
        AttachmentKind.PDF -> Icons.Filled.PictureAsPdf
        AttachmentKind.TEXT -> Icons.Filled.Description
        AttachmentKind.ARCHIVE -> Icons.Filled.FolderZip
        AttachmentKind.CODE -> Icons.Filled.Code
        AttachmentKind.SPREADSHEET -> Icons.Filled.TableChart
        AttachmentKind.DOCUMENT -> Icons.Filled.Article
        AttachmentKind.OTHER -> Icons.Filled.InsertDriveFile
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable { onClick() }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = attachment.filename, modifier = Modifier.size(40.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                attachment.filename,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "${formatSize(attachment.size)} · ${attachment.type}",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(Icons.Filled.Download, "Download", modifier = Modifier.size(24.dp))
    }
}
```

### Download implementation

```kotlin
suspend fun downloadAttachment(
    client: OkHttpClient,
    baseUrl: String,
    pat: String,
    attachment: Attachment,
    outputDir: File
): File {
    val uid = attachment.name.removePrefix("attachments/")
    val url = if (attachment.externalLink.isNotEmpty()) {
        attachment.externalLink
    } else {
        "$baseUrl/file/attachments/$uid/${attachment.filename}"
    }

    val req = Request.Builder()
        .url(url)
        .apply {
            if (attachment.externalLink.isEmpty()) {
                header("Authorization", "Bearer $pat")
            }
        }
        .build()

    val outputFile = File(outputDir, attachment.filename)
    client.newCall(req).execute().use { resp ->
        resp.body?.byteStream()?.use { input ->
            outputFile.outputStream().use { input.copyTo(it) }
        }
    }
    return outputFile
}
```

## 17.11 Full attachment list in a memo detail

```kotlin
@Composable
fun AttachmentList(
    attachments: List<Attachment>,
    baseUrl: String,
    pat: String
) {
    if (attachments.isEmpty()) return

    // Group by kind
    val images = attachments.filter { it.kind() == AttachmentKind.IMAGE }
    val videos = attachments.filter { it.kind() == AttachmentKind.VIDEO }
    val audio = attachments.filter { it.kind() == AttachmentKind.AUDIO }
    val others = attachments.filter { it.kind() !in listOf(AttachmentKind.IMAGE, AttachmentKind.VIDEO, AttachmentKind.AUDIO) }

    // Image gallery
    if (images.isNotEmpty()) {
        Text("Photos", fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(images) { img ->
                AttachmentThumbnail(img, baseUrl, pat, Modifier.size(100.dp))
            }
        }
    }

    // Video players
    videos.forEach { video ->
        Spacer(Modifier.height(12.dp))
        VideoPlayer(video, baseUrl, pat, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
    }

    // Audio players
    audio.forEach { aud ->
        Spacer(Modifier.height(8.dp))
        AudioPlayer(aud, baseUrl, pat)
    }

    // Other files
    if (others.isNotEmpty()) {
        Spacer(Modifier.height(12.dp))
        Text("Files", fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 4.dp))
        others.forEach { file ->
            FileCard(file, baseUrl, pat) {
                // Launch download or open
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
```

## 17.12 Quick reference: URL construction

| What | URL | Auth header | Range support |
|---|---|---|---|
| Full-size content | `{base}/file/attachments/{uid}` | `Bearer <PAT>` for internal; none for external | Yes (video/audio) |
| With filename | `{base}/file/attachments/{uid}/{filename}` | Same | Yes |
| Thumbnail | `{base}/file/attachments/{uid}?thumbnail=true` | Same | No |
| Motion clip | `{base}/file/attachments/{uid}?motion=true` | Same | Yes |
| External redirect | `{base}/file/attachments/{uid}` → `302` to `externalLink` | Same (auth check before redirect) | N/A (redirect) |

## 17.13 MIME types reference

| Category | Common MIME types |
|---|---|
| **Images** | `image/jpeg`, `image/png`, `image/gif`, `image/webp`, `image/heic`, `image/heif`, `image/svg+xml`, `image/avif`, `image/bmp`, `image/tiff` |
| **Videos** | `video/mp4`, `video/webm`, `video/quicktime`, `video/x-matroska`, `video/x-msvideo`, `video/3gpp` |
| **Audio** | `audio/mpeg`, `audio/wav`, `audio/mp4`, `audio/aac`, `audio/ogg`, `audio/flac`, `audio/x-m4a`, `audio/3gpp` |
| **Documents** | `application/pdf`, `application/msword`, `application/vnd.openxmlformats-officedocument.wordprocessingml.document`, `application/vnd.oasis.opendocument.text` |
| **Spreadsheets** | `application/vnd.ms-excel`, `application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`, `application/vnd.oasis.opendocument.spreadsheet` |
| **Archives** | `application/zip`, `application/x-tar`, `application/gzip`, `application/x-7z-compressed`, `application/x-rar-compressed` |
| **Code/text** | `text/plain`, `text/markdown`, `text/csv`, `text/x-python`, `application/json`, `application/x-yaml`, `text/x-sh` |

## 17.14 Security notes

- The server sets `X-Content-Type-Options: nosniff` on all file responses — the browser/WebView won't sniff MIME types.
- Script-capable MIME types (`text/html`, `application/javascript`, etc.) are rewritten to `application/octet-stream` by the server. You'll never get an HTML file that executes scripts.
- Non-media files get `Content-Disposition: attachment` — they download rather than display inline.
- External attachments only redirect to `http`/`https` URLs — no `javascript:` or `file:` schemes.
- The server enforces access control on `/file/attachments/{uid}` based on the linked memo's visibility and the caller's identity. You can't read attachments from memos you don't have access to.

---

Back to: [README](README.md) · See also: [06 — AttachmentService](06-attachment-service.md) · [16 — API changes](16-api-changes-26.11.2-26.11.3.md)
