package com.nejuni.umeos

import android.os.Bundle
import android.net.Uri
import android.widget.Toast
import android.content.ClipData
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Toc
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.border
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.material3.TextButton
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        G.palette = Themes.byId(getSharedPreferences("umeos_ui", MODE_PRIVATE).getString("theme", null))
        UiPrefs.load(this)
        setContent {
            val palette = G.palette
            LaunchedEffect(palette) {
                val transparent = android.graphics.Color.TRANSPARENT
                val style = if (palette.light) SystemBarStyle.light(transparent, transparent) else SystemBarStyle.dark(transparent)
                this@MainActivity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            GruvboxTheme { MemosApp() }
        }
    }
}

@Serializable data class UserEnvelope(val user: User)
@Serializable data class User(val username: String, val displayName: String = "")
@Serializable data class Memo(
    val name: String = "", val content: String = "", val snippet: String = "",
    val visibility: String = "PRIVATE", val state: String = "NORMAL", val createTime: String = "",
    val updateTime: String = "", val tags: List<String> = emptyList(),
    val attachments: List<Attachment> = emptyList(), val parent: String = "",
    @Transient val offlineId: String? = null,
    @Transient val offlineOnly: Boolean = false,
    @Transient val neverSync: Boolean = false
)
@Serializable data class Attachment(
    val name: String = "", val filename: String = "attachment", val type: String = "application/octet-stream",
    val externalLink: String = "", val size: Long = 0L
)
@Serializable data class AttachmentList(val attachments: List<Attachment> = emptyList(), val nextPageToken: String = "")
@Serializable data class UserStats(val tagCounts: Map<String, Int> = emptyMap())
@Serializable data class MemoList(val memos: List<Memo> = emptyList(), val nextPageToken: String = "")
@Serializable data class ApiError(val code: Int = 0, val message: String = "Request failed")
private const val MAX_REMOTE_NOTE_BYTES = 9 * 1024

private fun isServerOfflineFailure(error: Throwable): Boolean {
    val status = Regex("\\(HTTP (\\d{3})\\)")
        .find(error.message.orEmpty())?.groupValues?.getOrNull(1)?.toIntOrNull()
    return status == null || status == 408 || status >= 500
}

private fun isParentFilterUnsupported(error: Throwable): Boolean =
    error.message.orEmpty().contains("undeclared reference to 'parent'", ignoreCase = true) ||
        error.message.orEmpty().contains("undeclared reference to parent", ignoreCase = true)

@Serializable private data class OfflineMemoRecord(
    val id: String,
    val content: String,
    val targetName: String? = null,
    val savedAt: String,
    val neverSync: Boolean = false,
    val createdAt: String = ""
)
@Serializable private data class StoredFeatureIndex(
    val createdAtByMemo: Map<String, String> = emptyMap(),
    val tagCounts: Map<String, Int> = emptyMap()
)
@Serializable private data class OfflineExportIndex(
    val id: String,
    val file: String,
    val targetName: String? = null,
    val savedAt: String,
    val neverSync: Boolean
)

private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }

private class OfflineMemoStore(context: android.content.Context) {
    private val directory = File(context.filesDir, "pending_memos")

    suspend fun all(): List<OfflineMemoRecord> = withContext(Dispatchers.IO) {
        val records = directory.listFiles { file -> file.extension == "json" }
            .orEmpty().mapNotNull { file -> runCatching { json.decodeFromString<OfflineMemoRecord>(file.readText()) }.getOrNull() }
            .sortedBy { it.savedAt }
        records.map { record ->
            if (!record.neverSync && record.content.toByteArray(Charsets.UTF_8).size >= MAX_REMOTE_NOTE_BYTES) {
                put(record.content, record.targetName, record.id, neverSync = true)
            } else record
        }
    }

    suspend fun find(id: String): OfflineMemoRecord? = all().firstOrNull { it.id == id }

    suspend fun put(content: String, targetName: String?, id: String? = null, neverSync: Boolean = false, createdAt: String = ""): OfflineMemoRecord = withContext(Dispatchers.IO) {
        if (!directory.exists() && !directory.mkdirs()) error("Cannot create private offline notes folder")
        val permanentLocal = neverSync || content.toByteArray(Charsets.UTF_8).size >= MAX_REMOTE_NOTE_BYTES
        val recordId = id ?: UUID.randomUUID().toString()
        val previous = runCatching { json.decodeFromString<OfflineMemoRecord>(File(directory, "$recordId.json").readText()) }.getOrNull()
        val record = OfflineMemoRecord(recordId, content, targetName, System.currentTimeMillis().toString(), permanentLocal,
            createdAt.ifBlank { previous?.createdAt?.takeIf(String::isNotBlank) ?: Instant.now().toString() })
        val file = File(directory, "${record.id}.json")
        val temp = File(directory, "${record.id}.tmp")
        temp.writeText(json.encodeToString(record))
        if (!temp.renameTo(file)) {
            temp.copyTo(file, overwrite = true)
            temp.delete()
        }
        record
    }

    suspend fun remove(id: String) = withContext(Dispatchers.IO) {
        File(directory, "$id.json").delete()
        Unit
    }

    suspend fun exportTo(context: android.content.Context, uri: Uri) = withContext(Dispatchers.IO) {
        val records = all()
        val output = context.contentResolver.openOutputStream(uri)
            ?: error("Could not open the selected ZIP destination")
        ZipOutputStream(output.buffered()).use { zip ->
            val index = records.mapIndexed { position, record ->
                val title = record.content.lineSequence().firstOrNull { it.isNotBlank() }
                    .orEmpty().take(40).replace(Regex("[^A-Za-z0-9._-]+"), "_").trim('_').ifBlank { "note" }
                val filename = "notes/%04d_%s_%s.md".format(position + 1, title, record.id.take(8))
                zip.putNextEntry(ZipEntry(filename))
                zip.write(record.content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                OfflineExportIndex(record.id, filename, record.targetName, record.savedAt, record.neverSync)
            }
            zip.putNextEntry(ZipEntry("index.json"))
            zip.write(json.encodeToString(index).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
    }
}

private class PrivateFeatureIndex(context: android.content.Context) {
    private val file = File(context.filesDir, "memo_features.json")
    fun read(): PrivateFeatureIndexData = runCatching {
        val stored = json.decodeFromString<StoredFeatureIndex>(file.readText())
        PrivateFeatureIndexData(stored.createdAtByMemo, stored.tagCounts)
    }.getOrDefault(PrivateFeatureIndexData())

    suspend fun save(memos: List<Memo>, tags: Map<String, Int>? = null) = withContext(Dispatchers.IO) {
        val prior = read()
        val times = memos.asSequence().filter { !it.offlineOnly && it.name.isNotBlank() && it.createTime.isNotBlank() }
            .associate { it.name to it.createTime }
        val value = StoredFeatureIndex(times, tags ?: prior.tagCounts)
        if (!file.parentFile!!.exists()) file.parentFile!!.mkdirs()
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeText(json.encodeToString(value))
        if (!temp.renameTo(file)) { temp.copyTo(file, overwrite = true); temp.delete() }
    }
}

private data class PrivateFeatureIndexData(
    val createdAtByMemo: Map<String, String> = emptyMap(),
    val tagCounts: Map<String, Int> = emptyMap()
)

private fun OfflineMemoRecord.toMemo() = Memo(
    name = targetName ?: "offline/$id",
    content = content,
    snippet = content.lineSequence().firstOrNull { it.isNotBlank() }?.take(240).orEmpty(),
    createTime = createdAt,
    offlineId = id,
    offlineOnly = true,
    neverSync = neverSync
)

private fun mergeMemos(remote: List<Memo>, pending: List<OfflineMemoRecord>): List<Memo> {
    val pendingTargets = pending.mapNotNull { it.targetName }.toSet()
    val localIds = pending.map { it.id }.toSet()
    val local = pending.map { it.toMemo() }
    val server = remote.filterNot { memo ->
        memo.offlineOnly || memo.name in pendingTargets || (memo.offlineId != null && memo.offlineId in localIds)
    }
    return (local + server).distinctBy { memo ->
        if (memo.offlineOnly) "offline:${memo.offlineId ?: memo.name}" else "server:${memo.name}"
    }
}

private fun memoCreationDate(memo: Memo, cached: Map<String, String> = emptyMap()): LocalDate? {
    val raw = if (memo.offlineOnly) memo.createTime else cached[memo.name] ?: memo.createTime
    if (raw.isBlank()) return null
    return runCatching { Instant.parse(raw).atZone(ZoneId.systemDefault()).toLocalDate() }.getOrNull()
        ?: runCatching { LocalDateTime.parse(raw).toLocalDate() }.getOrNull()
        ?: runCatching { LocalDate.parse(raw.take(10)) }.getOrNull()
}

private class SecureSettings(context: android.content.Context) {
    private val key = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
    private val prefs = EncryptedSharedPreferences.create(context, "memos_settings", key,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
    fun read(): Pair<String, String> = (prefs.getString("url", "") ?: "") to (prefs.getString("pat", "") ?: "")
    fun save(url: String, pat: String) { prefs.edit().putString("url", url).putString("pat", pat).apply() }
    fun isLocalMode(): Boolean = prefs.getBoolean("local_mode", false)
    fun setLocalMode(enabled: Boolean) { prefs.edit().putBoolean("local_mode", enabled).apply() }
    fun deferNetworkUntilRefresh(): Boolean = prefs.getBoolean("offline_deferred", false)
    fun setDeferNetworkUntilRefresh(enabled: Boolean) { prefs.edit().putBoolean("offline_deferred", enabled).apply() }
    fun clear() { prefs.edit().clear().apply() }
}

@Serializable private data class PinnedRecord(
    val key: String,
    val content: String,
    val pinnedAt: String,
    val createTime: String = "",
    val visibility: String = "PRIVATE"
)

private fun memoKey(memo: Memo): String = memo.offlineId?.let { "offline:$it" } ?: memo.name

private fun PinnedRecord.toMemo() = Memo(
    name = key,
    content = content,
    snippet = content.lineSequence().firstOrNull { it.isNotBlank() }?.take(240).orEmpty(),
    visibility = visibility,
    createTime = createTime
)

/** Pinned copies live in app-private storage (filesDir/pinned_notes), never uploaded. */
private class PinnedStore(context: android.content.Context) {
    private val directory = File(context.filesDir, "pinned_notes")
    private fun fileFor(key: String) = File(directory, key.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".json")

    suspend fun all(): List<PinnedRecord> = withContext(Dispatchers.IO) {
        directory.listFiles { file -> file.extension == "json" }.orEmpty()
            .mapNotNull { file -> runCatching { json.decodeFromString<PinnedRecord>(file.readText()) }.getOrNull() }
            .sortedByDescending { it.pinnedAt }
    }

    suspend fun pin(record: PinnedRecord) = withContext(Dispatchers.IO) {
        if (!directory.exists() && !directory.mkdirs()) error("Cannot create private pinned notes folder")
        val file = fileFor(record.key)
        val temp = File(directory, "${file.name}.tmp")
        temp.writeText(json.encodeToString(record))
        if (!temp.renameTo(file)) { temp.copyTo(file, overwrite = true); temp.delete() }
    }

    suspend fun unpin(key: String) = withContext(Dispatchers.IO) { fileFor(key).delete(); Unit }
}

private class MemosApi(private val base: String, private val pat: String) {
    private val client = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).writeTimeout(30, TimeUnit.SECONDS).build()
    private val uploadClient = client.newBuilder().readTimeout(120, TimeUnit.SECONDS).writeTimeout(120, TimeUnit.SECONDS).build()
    private fun request(path: String, method: String = "GET", body: String? = null, http: OkHttpClient = client): String {
        val targetUrl = if (path.startsWith("http://") || path.startsWith("https://")) path else base.trimEnd('/') + path
        val builder = Request.Builder().url(targetUrl.toHttpUrl())
            .header("Authorization", "Bearer $pat").header("Accept", "application/json")
        if (body != null) builder.header("Content-Type", "application/json").method(method, body.toRequestBody("application/json".toMediaType()))
        else builder.method(method, null)
        http.newCall(builder.build()).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val message = runCatching { json.decodeFromString<ApiError>(text).message }.getOrDefault("HTTP ${response.code}")
                throw IOException("$message (HTTP ${response.code})")
            }
            return text
        }
    }
    suspend fun verify() = withContext(Dispatchers.IO) { json.decodeFromString<UserEnvelope>(request("/api/auth/me")).user }
    suspend fun list(): List<Memo> = withContext(Dispatchers.IO) {
        suspend fun fetch(excludeComments: Boolean): List<Memo> {
            val results = linkedMapOf<String, Memo>()
            val seen = mutableSetOf<String>()
            var token: String? = null
            do {
                val url = base.trimEnd('/').plus("/api/memos").toHttpUrl().newBuilder()
                    .addQueryParameter("pageSize", "1000")
                    .addQueryParameter("orderBy", "create_time desc")
                    .addQueryParameter("state", "NORMAL")
                if (excludeComments) url.addQueryParameter("filter", "parent == null")
                token?.let { url.addQueryParameter("pageToken", it) }
                val page = json.decodeFromString<MemoList>(request(url.build().toString()))
                page.memos.forEach { results[it.name] = it }
                token = page.nextPageToken.takeIf { it.isNotBlank() && seen.add(it) }
            } while (token != null)
            return results.values.toList()
        }
        try { fetch(excludeComments = true) } catch (e: Exception) {
            if (isParentFilterUnsupported(e)) fetch(excludeComments = false) else throw e
        }
    }
    suspend fun tagCounts(username: String): Map<String, Int> = withContext(Dispatchers.IO) {
        val endpoint = base.trimEnd('/') + "/api/users/${username}:getStats"
        try {
            val url = endpoint.toHttpUrl().newBuilder().addQueryParameter("filter", "parent == null").build()
            json.decodeFromString<UserStats>(request(url.toString())).tagCounts
        } catch (e: Exception) {
            if (!isParentFilterUnsupported(e)) throw e
            json.decodeFromString<UserStats>(request(endpoint)).tagCounts
        }
    }
    suspend fun search(query: String): List<Memo> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext emptyList()
        val tag = trimmed.takeIf { it.startsWith('#') }?.drop(1)?.trim()?.takeIf { it.isNotEmpty() }
        val value = tag ?: trimmed
        val escaped = value.replace("\\", "\\\\").replace("\"", "\\\"")
            .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t")
        val predicate = if (tag != null) "\"$escaped\" in tags" else "content.contains(\"$escaped\")"
        suspend fun fetch(excludeComments: Boolean): List<Memo> {
            val filter = if (excludeComments) "($predicate) && parent == null" else predicate
            require(filter.toByteArray(Charsets.UTF_8).size <= 8 * 1024) { "Search query is too long." }
            val results = linkedMapOf<String, Memo>()
            val seenTokens = mutableSetOf<String>()
            var pageToken: String? = null
            do {
                val urlBuilder = (base.trimEnd('/') + "/api/memos").toHttpUrl().newBuilder()
                    .addQueryParameter("pageSize", "100")
                    .addQueryParameter("state", "NORMAL")
                    .addQueryParameter("filter", filter)
                pageToken?.let { urlBuilder.addQueryParameter("pageToken", it) }
                val page = json.decodeFromString<MemoList>(request(urlBuilder.build().toString()))
                page.memos.forEach { results[it.name] = it }
                pageToken = page.nextPageToken.takeIf { it.isNotBlank() && seenTokens.add(it) }
            } while (pageToken != null)
            return results.values.toList()
        }
        try { fetch(excludeComments = true) } catch (e: Exception) {
            if (isParentFilterUnsupported(e)) fetch(excludeComments = false) else throw e
        }
    }
    suspend fun attachments(memoName: String): List<Attachment> = withContext(Dispatchers.IO) {
        val results = mutableListOf<Attachment>()
        val seen = mutableSetOf<String>()
        var token: String? = null
        do {
            val url = (base.trimEnd('/') + "/api/$memoName/attachments").toHttpUrl().newBuilder().addQueryParameter("pageSize", "100")
            token?.let { url.addQueryParameter("pageToken", it) }
            val page = json.decodeFromString<AttachmentList>(request(url.build().toString()))
            results += page.attachments
            token = page.nextPageToken.takeIf { it.isNotBlank() && seen.add(it) }
        } while (token != null)
        results
    }
    private fun attachmentUid(attachment: Attachment) =
        attachment.name.substringAfterLast('/').replace(Regex("[^A-Za-z0-9_-]"), "_")
    private fun attachmentCacheFile(attachment: Attachment, outputDir: File): File {
        val safeName = attachment.filename.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "attachment" }
        val uid = attachmentUid(attachment).ifBlank { "x" + attachment.filename.hashCode().toUInt() }
        return File(outputDir, "${uid}_$safeName")
    }
    private fun attachmentUrl(attachment: Attachment): String =
        attachment.externalLink.takeIf { it.startsWith("https://") || it.startsWith("http://") }
            ?: (base.trimEnd('/') + "/file/attachments/${attachmentUid(attachment)}")
    /** Already-downloaded copy of the attachment, if it is complete. */
    fun cachedAttachment(attachment: Attachment, outputDir: File): File? =
        attachmentCacheFile(attachment, outputDir).takeIf { it.isFile && it.length() > 0 && (attachment.size <= 0 || it.length() == attachment.size) }
    /** URL and headers for streaming straight from the server (video and audio start before the download ends). */
    fun attachmentStream(attachment: Attachment): MediaStream = MediaStream(
        attachmentUrl(attachment),
        if (attachment.externalLink.isBlank()) mapOf("Authorization" to "Bearer $pat") else emptyMap()
    )
    suspend fun downloadAttachment(attachment: Attachment, outputDir: File, onProgress: ((Long, Long) -> Unit)? = null): File = withContext(Dispatchers.IO) {
        if (!outputDir.exists() && !outputDir.mkdirs()) error("Cannot create attachment cache")
        cachedAttachment(attachment, outputDir)?.let { return@withContext it }
        val output = attachmentCacheFile(attachment, outputDir)
        val request = Request.Builder().url(attachmentUrl(attachment)).apply {
            if (attachment.externalLink.isBlank()) header("Authorization", "Bearer $pat")
        }.build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("Attachment download failed (HTTP ${response.code})")
            val body = response.body ?: error("Attachment response was empty")
            val temp = File(outputDir, "${output.name}.tmp")
            val total = body.contentLength().takeIf { it > 0 } ?: attachment.size
            body.byteStream().use { input ->
                temp.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    var lastReport = 0L
                    onProgress?.invoke(0L, total)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        done += read
                        val now = System.nanoTime()
                        if (onProgress != null && now - lastReport > 80_000_000L) { lastReport = now; onProgress(done, total) }
                    }
                    onProgress?.invoke(done, total)
                }
            }
            if (!temp.renameTo(output)) { temp.copyTo(output, overwrite = true); temp.delete() }
        }
        output
    }
    /** Chunked upload (docs/06 section 6.8). Returns the new, still unlinked attachment. */
    suspend fun uploadAttachment(context: android.content.Context, item: UploadItem, onProgress: (Long, Long) -> Unit): Attachment = withContext(Dispatchers.IO) {
        val total = item.size.takeIf { it > 0 } ?: 0L
        val input = context.contentResolver.openInputStream(item.uri) ?: error("Cannot read ${item.filename}")
        input.use { stream ->
            fun readChunk(size: Int): ByteArray {
                val buffer = ByteArray(size)
                var n = 0
                while (n < size) {
                    val r = stream.read(buffer, n, size - n)
                    if (r < 0) break
                    n += r
                }
                return if (n == size) buffer else buffer.copyOf(n)
            }
            var chunkSize = 1 shl 20
            var current = readChunk(chunkSize)
            var uploadId = ""
            var offset = 0L
            var first = true
            onProgress(0L, total)
            while (true) {
                val next = readChunk(chunkSize)
                val finish = next.isEmpty()
                val body = buildJsonObject {
                    if (first) {
                        putJsonObject("spec") {
                            putJsonObject("attachment") { put("filename", item.filename); put("type", item.mime) }
                            if (total > 0) put("totalSize", total)
                        }
                    } else put("uploadId", uploadId)
                    put("writeOffset", offset)
                    if (current.isNotEmpty()) put("data", android.util.Base64.encodeToString(current, android.util.Base64.NO_WRAP))
                    put("finishWrite", finish)
                }
                val reply = json.parseToJsonElement(request("/api/attachments:upload", "POST", body.toString(), uploadClient)).jsonObject
                uploadId = reply["uploadId"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: uploadId
                reply["maxChunkSize"]?.jsonPrimitive?.content?.toLongOrNull()?.let { max ->
                    if (max > 0) chunkSize = minOf(max, 2L * 1024 * 1024).toInt()
                }
                offset += current.size
                onProgress(offset, total)
                if (finish) {
                    val attachment = reply["attachment"] as? JsonObject ?: error("Upload finished without an attachment")
                    return@withContext json.decodeFromJsonElement(Attachment.serializer(), attachment)
                }
                current = next
                first = false
            }
            @Suppress("UNREACHABLE_CODE")
            error("unreachable")
        }
    }
    /** Renames an attachment (docs/06 section 6.6). Only `filename` can change. */
    suspend fun renameAttachment(attachment: Attachment, filename: String): Attachment = withContext(Dispatchers.IO) {
        val body = buildJsonObject { put("name", attachment.name); put("filename", filename) }
        json.decodeFromString<Attachment>(request("/api/${attachment.name}?update_mask=filename", "PATCH", body.toString()))
    }
    /** Deletes one attachment, or many at once (docs/06 section 6.7; the batch call takes at most 100 names). */
    suspend fun deleteAttachments(names: List<String>) = withContext(Dispatchers.IO) {
        names.distinct().chunked(100).forEach { chunk ->
            if (chunk.size == 1) request("/api/${chunk[0]}", "DELETE")
            else request("/api/attachments:batchDelete", "POST", buildJsonObject {
                putJsonArray("names") { chunk.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
            }.toString())
        }
    }
    /** Drops downloaded copies of attachments that were renamed or deleted. */
    fun forgetCached(attachments: List<Attachment>, outputDir: File) {
        attachments.forEach { runCatching { attachmentCacheFile(it, outputDir).delete() } }
    }
    /** Replaces the memo's attachment set (docs/05 section 5.8.2). */
    suspend fun setAttachments(memoName: String, names: List<String>) = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("name", memoName)
            putJsonArray("attachments") { names.forEach { n -> add(buildJsonObject { put("name", n) }) } }
        }
        request("/api/$memoName/attachments", "PATCH", body.toString())
    }
    suspend fun create(content: String, memoId: String? = null) = withContext(Dispatchers.IO) {
        val path = "/api/memos" + (memoId?.let { "?memoId=$it" } ?: "")
        request(path, "POST", json.encodeToString(mapOf("content" to content, "visibility" to "PRIVATE")))
    }
    suspend fun update(memo: Memo, content: String) = withContext(Dispatchers.IO) {
        // Keep output-only and default-empty fields (especially createTime/updateTime)
        // out of PATCH requests. The server validates timestamps even when they are
        // not included in update_mask, so serializing Memo's empty defaults is invalid.
        val encoded = json.encodeToString(mapOf("name" to memo.name, "content" to content))
        request("/api/${memo.name}?update_mask=content", "PATCH", encoded)
    }
    suspend fun deleteMemo(name: String) = withContext(Dispatchers.IO) { request("/api/$name", "DELETE") }

    /** Comments are memos whose `parent` is [parentName] (see docs/16, section 11). Oldest first. */
    suspend fun comments(parentName: String): List<Memo> = withContext(Dispatchers.IO) {
        val results = linkedMapOf<String, Memo>()
        val seen = mutableSetOf<String>()
        var token: String? = null
        do {
            val url = (base.trimEnd('/') + "/api/memos").toHttpUrl().newBuilder()
                .addQueryParameter("pageSize", "100")
                .addQueryParameter("orderBy", "create_time asc")
                .addQueryParameter("state", "NORMAL")
                .addQueryParameter("filter", "parent == \"$parentName\"")
            token?.let { url.addQueryParameter("pageToken", it) }
            val page = json.decodeFromString<MemoList>(request(url.build().toString()))
            page.memos.forEach { results[it.name] = it }
            token = page.nextPageToken.takeIf { it.isNotBlank() && seen.add(it) }
        } while (token != null)
        results.values.toList()
    }

    suspend fun addComment(parentName: String, content: String, visibility: String): Memo = withContext(Dispatchers.IO) {
        val body = json.encodeToString(mapOf("parent" to parentName, "content" to content, "visibility" to visibility))
        json.decodeFromString<Memo>(request("/api/memos", "POST", body))
    }
}

private suspend fun syncPending(api: MemosApi, store: OfflineMemoStore) {
    for (pending in store.all()) {
        if (pending.neverSync || pending.content.toByteArray(Charsets.UTF_8).size >= MAX_REMOTE_NOTE_BYTES) continue
        try {
            if (pending.targetName.isNullOrBlank()) {
                try {
                    api.create(pending.content, pending.id)
                } catch (e: Exception) {
                    // An earlier request may have reached the server but timed out before its reply.
                    if (e.message?.contains("HTTP 409") == true) api.update(Memo(name = "memos/${pending.id}"), pending.content)
                    else throw e
                }
            }
            else api.update(Memo(name = pending.targetName), pending.content)
            store.remove(pending.id)
        } catch (_: Exception) {
            // Keep the item in app-private storage and retry on the next successful refresh.
            break
        }
    }
}

@Composable private fun MemosApp() {
    val context = LocalContext.current
    val settings = remember { SecureSettings(context) }
    val offlineStore = remember { OfflineMemoStore(context) }
    val pinnedStore = remember { PinnedStore(context) }
    var pinned by remember { mutableStateOf<List<PinnedRecord>>(emptyList()) }
    val featureIndex = remember { PrivateFeatureIndex(context) }
    var uploadTransfer by remember { mutableStateOf<Transfer?>(null) }
    var stagedAttachments by remember { mutableStateOf<List<Attachment>>(emptyList()) }
    val cachedFeatureIndex = remember { featureIndex.read() }
    val saved = remember { settings.read() }
    val hasSavedConfig = saved.first.isNotBlank() && saved.second.isNotBlank()
    var localMode by remember { mutableStateOf(settings.isLocalMode()) }
    var base by remember { mutableStateOf(saved.first.ifBlank { "http://localhost:5230/" }) }
    var pat by remember { mutableStateOf(saved.second) }
    var rememberedPat by remember { mutableStateOf(saved.second) }
    var user by remember { mutableStateOf<User?>(null) }
    var memos by remember { mutableStateOf<List<Memo>>(emptyList()) }
    var createdAtByMemo by remember { mutableStateOf(cachedFeatureIndex.createdAtByMemo) }
    var tagCounts by remember { mutableStateOf(cachedFeatureIndex.tagCounts) }
    var searchQuery by remember { mutableStateOf("") }
    var onlineSearchResults by remember { mutableStateOf<List<Memo>?>(null) }
    var onlineSearchBusy by remember { mutableStateOf(false) }
    var onlineSearchError by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Memo?>(null) }
    var draft by remember { mutableStateOf(TextFieldValue("")) }
    var editing by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(hasSavedConfig) }
    var offlineMode by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { offlineStore.exportTo(context, uri) }
                    .onSuccess { Toast.makeText(context, "Offline notes exported", Toast.LENGTH_SHORT).show() }
                    .onFailure { Toast.makeText(context, "Export failed: ${it.message ?: "could not write ZIP"}", Toast.LENGTH_LONG).show() }
            }
        }
    }
    fun run(action: suspend () -> Unit) {
        scope.launch {
            busy = true; error = ""
            try { action() } catch (e: Exception) { error = e.message ?: "Request failed" } finally { busy = false }
        }
    }
    LaunchedEffect(selected == null) { if (selected == null) stagedAttachments = emptyList() }
    LaunchedEffect(Unit) {
        pinned = runCatching { pinnedStore.all() }.getOrDefault(emptyList())
    }
    LaunchedEffect(Unit) {
        val pending = offlineStore.all()
        if (localMode) {
            memos = pending.map { it.toMemo() }
            user = User("Local", "On this device")
            offlineMode = true
            busy = false
        }
        if (pending.isNotEmpty()) {
            memos = pending.map { it.toMemo() }
            if (hasSavedConfig && !localMode) user = User("Offline")
            offlineMode = true
            busy = false
        }
        if (hasSavedConfig && !localMode && (pending.isNotEmpty() || settings.deferNetworkUntilRefresh())) {
            // Once offline is known, stay local until the user taps Refresh.
            user = User("Offline")
            offlineMode = true
            busy = false
        } else if (hasSavedConfig && !localMode) {
            try {
                val api = MemosApi(saved.first, saved.second)
                val verified = api.verify()
                user = verified
                val remote = api.list()
                memos = mergeMemos(remote, offlineStore.all())
                createdAtByMemo = remote.filter { it.name.isNotBlank() && it.createTime.isNotBlank() }.associate { it.name to it.createTime }
                tagCounts = runCatching { api.tagCounts(verified.username) }.getOrDefault(tagCounts)
                featureIndex.save(remote, tagCounts)
                offlineMode = false
                settings.setDeferNetworkUntilRefresh(false)
            } catch (e: Exception) {
                error = if (pending.isNotEmpty()) "Server unavailable. Device-saved notes are shown here. Tap Refresh when you want to sync notes under 9 KiB."
                    else e.message ?: "Could not reconnect to Memos"
                user = User("Offline")
                offlineMode = true
                if (isServerOfflineFailure(e)) settings.setDeferNetworkUntilRefresh(true)
            } finally {
                busy = false
            }
        }
    }
    LaunchedEffect(searchQuery, user?.username, base, pat, localMode, offlineMode) {
        val query = searchQuery.trim()
        onlineSearchResults = null
        onlineSearchError = ""
        if (query.isBlank() || user == null || localMode || offlineMode) {
            onlineSearchBusy = false
        } else {
            delay(400)
            onlineSearchBusy = true
            try {
                onlineSearchResults = MemosApi(base, pat).search(query)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (searchQuery.trim() == query) {
                    onlineSearchError = "Online search unavailable; showing local matches. ${e.message.orEmpty()}".trim()
                    if (isServerOfflineFailure(e)) {
                        offlineMode = true
                        settings.setDeferNetworkUntilRefresh(true)
                    }
                }
            } finally {
                onlineSearchBusy = false
            }
        }
    }
    var comments by remember { mutableStateOf<List<Memo>>(emptyList()) }
    var commentsOpen by remember { mutableStateOf(false) }
    var commentsBusy by remember { mutableStateOf(false) }
    var commentsError by remember { mutableStateOf("") }
    val commentsEnabled = selected?.let { it.name.startsWith("memos/") && !it.offlineOnly } == true && !localMode && !offlineMode
    LaunchedEffect(selected?.name) {
        comments = emptyList(); commentsOpen = false; commentsError = ""
    }
    LaunchedEffect(commentsOpen, selected?.name, commentsEnabled) {
        val parent = selected?.name
        if (commentsOpen && commentsEnabled && parent != null) {
            commentsBusy = true; commentsError = ""
            try {
                comments = MemosApi(base, pat).comments(parent)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                commentsError = e.message ?: "Could not load comments"
            } finally {
                commentsBusy = false
            }
        }
    }
    BackHandler(enabled = selected != null) {
        selected = null
        error = ""
    }
    Surface(Modifier.fillMaxSize(), color = Color.Transparent, contentColor = G.fg) {
      GlassBackdrop {
        when {
            user == null && busy -> ConnectingScreen()
            user == null -> ConnectScreen(
                base = base,
                onBase = { base = it },
                pat = pat,
                onPat = { pat = it },
                hasSavedToken = rememberedPat.isNotBlank(),
                busy = busy,
                error = error,
                onLocal = {
                    scope.launch {
                        settings.setLocalMode(true)
                        localMode = true
                        memos = offlineStore.all().map { it.toMemo() }
                        user = User("Local", "On this device")
                        offlineMode = true
                        error = ""
                    }
                },
                onConnect = {
                    run {
                        val cleanUrl = base.trim().trimEnd('/')
                        val cleanPat = pat.trim().ifBlank { rememberedPat }
                        val api = MemosApi(cleanUrl, cleanPat)
                        val verified = api.verify()
                        settings.save(cleanUrl, cleanPat)
                        rememberedPat = cleanPat
                        settings.setDeferNetworkUntilRefresh(false)
                        base = cleanUrl
                        pat = cleanPat
                        user = verified
                        settings.setLocalMode(false)
                        localMode = false
                        val remote = api.list()
                        memos = mergeMemos(remote, offlineStore.all())
                        createdAtByMemo = remote.filter { it.name.isNotBlank() && it.createTime.isNotBlank() }.associate { it.name to it.createTime }
                        tagCounts = runCatching { api.tagCounts(verified.username) }.getOrDefault(tagCounts)
                        featureIndex.save(remote, tagCounts)
                        offlineMode = false
                    }
                }
            )
            selected != null -> MemoEditorScreen(
                draft = draft,
                onDraft = { old, next -> draft = Fmt.autoContinue(old, next) ?: next },
                editing = editing,
                onToggle = { editing = !editing },
                busy = busy,
                error = error,
                attachments = (selected?.attachments.orEmpty() + stagedAttachments).distinctBy { it.name },
                transfer = uploadTransfer,
                onUpload = { items ->
                    if (localMode || offlineMode) {
                        Toast.makeText(context, "Attachments need a server connection.", Toast.LENGTH_LONG).show()
                    } else scope.launch {
                        val api = MemosApi(base, pat)
                        for (item in items) {
                            val t = Transfer(item.filename, true, item.size.coerceAtLeast(0L))
                            uploadTransfer = t
                            try {
                                val uploaded = api.uploadAttachment(context, item) { done, total -> t.done = done; if (total > 0) t.total = total }
                                val cur = selected
                                val linkNow = cur != null && cur.name.startsWith("memos/") && !cur.offlineOnly && cur.offlineId == null
                                if (linkNow && cur != null) {
                                    val existing = api.attachments(cur.name)
                                    val all = (existing + uploaded).distinctBy { it.name }
                                    api.setAttachments(cur.name, all.map { it.name })
                                    selected = cur.copy(attachments = all)
                                    memos = memos.map { if (it.name == cur.name) it.copy(attachments = all) else it }
                                } else {
                                    stagedAttachments = stagedAttachments + uploaded
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Toast.makeText(context, "Upload failed: ${e.message ?: item.filename}", Toast.LENGTH_LONG).show()
                            } finally {
                                uploadTransfer = null
                            }
                        }
                    }
                },
                onRenameAttachment = { att, newName ->
                    if (localMode || offlineMode) {
                        Toast.makeText(context, "Renaming attachments needs a server connection.", Toast.LENGTH_LONG).show()
                    } else scope.launch {
                        try {
                            val api = MemosApi(base, pat)
                            val updated = api.renameAttachment(att, newName)
                            val renamed = att.copy(filename = updated.filename.ifBlank { newName })
                            val swap: (Attachment) -> Attachment = { if (it.name == att.name) renamed else it }
                            api.forgetCached(listOf(att), File(context.cacheDir, "attachments"))
                            selected = selected?.let { it.copy(attachments = it.attachments.map(swap)) }
                            memos = memos.map { m -> if (m.attachments.any { it.name == att.name }) m.copy(attachments = m.attachments.map(swap)) else m }
                            stagedAttachments = stagedAttachments.map(swap)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Toast.makeText(context, "Rename failed: ${e.message ?: att.filename}", Toast.LENGTH_LONG).show()
                        }
                    }
                },
                onDeleteAttachments = { doomed ->
                    if (localMode || offlineMode) {
                        Toast.makeText(context, "Deleting attachments needs a server connection.", Toast.LENGTH_LONG).show()
                    } else scope.launch {
                        try {
                            val api = MemosApi(base, pat)
                            api.deleteAttachments(doomed.map { it.name })
                            val gone = doomed.map { it.name }.toSet()
                            api.forgetCached(doomed, File(context.cacheDir, "attachments"))
                            selected = selected?.let { it.copy(attachments = it.attachments.filter { a -> a.name !in gone }) }
                            memos = memos.map { m -> if (m.attachments.any { it.name in gone }) m.copy(attachments = m.attachments.filter { a -> a.name !in gone }) else m }
                            stagedAttachments = stagedAttachments.filter { it.name !in gone }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Toast.makeText(context, "Delete failed: ${e.message ?: "attachment"}", Toast.LENGTH_LONG).show()
                        }
                    }
                },
                comments = CommentsUi(
                    enabled = commentsEnabled,
                    open = commentsOpen,
                    items = comments,
                    busy = commentsBusy,
                    error = commentsError,
                    onToggle = { commentsOpen = !commentsOpen },
                    onAdd = { text, onDone ->
                        val parent = selected
                        if (parent != null) scope.launch {
                            commentsBusy = true; commentsError = ""
                            try {
                                val created = MemosApi(base, pat).addComment(parent.name, text, parent.visibility)
                                comments = comments + created
                                onDone()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                commentsError = e.message ?: "Could not add comment"
                            } finally {
                                commentsBusy = false
                            }
                        }
                    },
                    onDelete = { comment ->
                        val before = comments
                        comments = comments.filter { it.name != comment.name }
                        commentsError = ""
                        scope.launch {
                            try {
                                MemosApi(base, pat).deleteMemo(comment.name)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                comments = before
                                commentsError = e.message ?: "Could not delete comment"
                            }
                        }
                    }
                ),
                media = remember(base, pat) {
                    val api = MemosApi(base, pat)
                    val dir = File(context.cacheDir, "attachments")
                    MediaLoader(
                        cached = { api.cachedAttachment(it, dir) },
                        stream = { api.attachmentStream(it) },
                        downloadTracked = { a, progress -> api.downloadAttachment(a, dir, progress) }
                    )
                },
                onBack = { selected = null; error = "" },
                onSave = {
                    run {
                        val current = selected
                        val existingPending = current?.offlineId?.let { offlineStore.find(it) }
                        val targetName = existingPending?.targetName
                            ?: current?.takeIf { !it.offlineOnly && it.name.startsWith("memos/") }?.name
                        val neverSync = existingPending?.neverSync == true || current?.neverSync == true ||
                            draft.text.toByteArray(Charsets.UTF_8).size >= MAX_REMOTE_NOTE_BYTES
                        if (localMode || offlineMode) {
                            offlineStore.put(draft.text, targetName, current?.offlineId, neverSync = neverSync,
                                createdAt = existingPending?.createdAt ?: current?.createTime.orEmpty())
                            memos = mergeMemos(memos, offlineStore.all())
                            selected = null
                            error = when {
                                neverSync -> "Saved locally. This note is 9 KiB or larger and will never be sent to the server."
                    localMode -> "Saved locally. Sign in, then tap Refresh to sync notes up to 9 KiB."
                    else -> "Saved locally. Tap Refresh when the server is online to sync notes up to 9 KiB."
                            }
                        } else if (neverSync) {
                            offlineStore.put(draft.text, targetName, current?.offlineId, neverSync = true,
                                createdAt = existingPending?.createdAt ?: current?.createTime.orEmpty())
                            memos = mergeMemos(memos, offlineStore.all())
                            selected = null
                            error = "Saved locally. This note is 9 KiB or larger and will never be sent to the server."
                        } else {
                            val api = MemosApi(base, pat)
                            val localId = current?.offlineId ?: if (targetName == null) offlineStore.put(draft.text, null).id else null
                            val staged = offlineStore.put(draft.text, targetName, localId,
                                createdAt = existingPending?.createdAt ?: current?.createTime.orEmpty())
                            var saveFailure: Exception? = null
                            var serverCreateTime = ""
                            var linkedAttachments: List<Attachment>? = null
                            try {
                                val response = if (targetName == null) api.create(draft.text, localId)
                                    else api.update(Memo(name = targetName, visibility = current?.visibility ?: "PRIVATE"), draft.text)
                                serverCreateTime = runCatching { json.decodeFromString<Memo>(response).createTime }.getOrDefault("")
                                if (stagedAttachments.isNotEmpty()) {
                                    val memoName = targetName ?: "memos/$localId"
                                    try {
                                        val existing = if (targetName != null) runCatching { api.attachments(memoName) }.getOrDefault(current?.attachments.orEmpty()) else emptyList()
                                        val all = (existing + stagedAttachments).distinctBy { it.name }
                                        api.setAttachments(memoName, all.map { it.name })
                                        linkedAttachments = all
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        Toast.makeText(context, "Saved, but attaching files failed: ${e.message}", Toast.LENGTH_LONG).show()
                                    }
                                }
                                offlineStore.remove(staged.id)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                saveFailure = e
                            }
                            selected = null
                            if (saveFailure != null) {
                                memos = mergeMemos(memos, offlineStore.all())
                                offlineMode = isServerOfflineFailure(saveFailure)
                                if (offlineMode) settings.setDeferNetworkUntilRefresh(true)
                                error = if (offlineMode) {
                                    "Saved locally. Tap Refresh when the server is online to sync notes up to 9 KiB. (${saveFailure.message})"
                                } else {
                                    "The server rejected the save; the note is retained locally. Tap Refresh to retry. (${saveFailure.message})"
                                }
                            } else {
                                val savedMemo = (current ?: Memo()).copy(
                                    name = targetName ?: "memos/$localId",
                                    content = draft.text,
                                    snippet = draft.text.lineSequence().firstOrNull { it.isNotBlank() }?.take(240).orEmpty(),
                                    offlineId = null,
                                    offlineOnly = false,
                                    neverSync = false,
                                    attachments = linkedAttachments ?: current?.attachments.orEmpty()
                                )
                                memos = listOf(savedMemo) + memos.filterNot { it.name == savedMemo.name }
                                val updatedCreated = serverCreateTime.ifBlank { savedMemo.createTime.ifBlank { Instant.now().toString() } }
                                val withSavedDate = savedMemo.copy(createTime = updatedCreated)
                                memos = listOf(withSavedDate) + memos.filterNot { it.name == withSavedDate.name }
                                if (targetName != null) createdAtByMemo = createdAtByMemo + (targetName to updatedCreated)
                                else createdAtByMemo = createdAtByMemo + (withSavedDate.name to updatedCreated)
                                featureIndex.save(memos.filterNot { it.offlineOnly }, tagCounts)
                                onlineSearchResults = null
                                error = ""
                            }
                        }
                        val pinKey = current?.let { memoKey(it) }
                        if (pinKey != null && pinned.any { it.key == pinKey }) {
                            val old = pinned.first { it.key == pinKey }
                            runCatching { pinnedStore.pin(old.copy(content = draft.text)) }
                            pinned = pinnedStore.all()
                        }
                    }
                }
            )
            else -> MemoListScreen(
                user = user!!,
                memos = if (offlineMode || localMode) memos + pinned.filter { p -> p.key.startsWith("memos/") && memos.none { memoKey(it) == p.key } }.map { it.toMemo() } else memos,
                pinnedKeys = pinned.map { it.key }.toSet(),
                onTheme = { palette ->
                    G.palette = palette
                    context.getSharedPreferences("umeos_ui", android.content.Context.MODE_PRIVATE).edit().putString("theme", palette.id).apply()
                },
                onTogglePin = { memo ->
                    scope.launch {
                        val key = memoKey(memo)
                        runCatching {
                            if (pinned.any { it.key == key }) {
                                pinnedStore.unpin(key)
                            } else {
                                pinnedStore.pin(PinnedRecord(key, memo.content, System.currentTimeMillis().toString(), memo.createTime, memo.visibility))
                            }
                            pinned = pinnedStore.all()
                        }.onFailure { Toast.makeText(context, "Pin failed: ${it.message}", Toast.LENGTH_LONG).show() }
                    }
                }, busy = busy, error = error,
                searchQuery = searchQuery, onlineSearchResults = onlineSearchResults,
                onlineSearchBusy = onlineSearchBusy, onlineSearchError = onlineSearchError,
                onSearchQuery = { searchQuery = it },
                tagCounts = tagCounts,
                createdAtByMemo = createdAtByMemo,
                onExport = { exportLauncher.launch("umeos-offline-notes.zip") },
                onNew = { selected = Memo(); draft = TextFieldValue(""); editing = true; error = "" },
                onOpen = { memo -> selected = memo; draft = TextFieldValue(memo.content, TextRange(memo.content.length)); editing = false; error = "" },
                offlineMode = offlineMode,
                onRefresh = {
                    if (localMode) {
                        run { memos = offlineStore.all().map { it.toMemo() }; offlineMode = true }
                    } else run {
                        val api = MemosApi(base, pat)
                        try {
                            val verified = api.verify()
                            syncPending(api, offlineStore)
                            val remote = api.list()
                            memos = mergeMemos(remote, offlineStore.all())
                            createdAtByMemo = remote.filter { it.name.isNotBlank() && it.createTime.isNotBlank() }.associate { it.name to it.createTime }
                            tagCounts = runCatching { api.tagCounts(verified.username) }.getOrDefault(tagCounts)
                            featureIndex.save(remote, tagCounts)
                            if (searchQuery.isNotBlank()) onlineSearchResults = api.search(searchQuery)
                            offlineMode = false
                            settings.setDeferNetworkUntilRefresh(false)
                        } catch (e: Exception) {
                            offlineMode = isServerOfflineFailure(e)
                            if (offlineMode) settings.setDeferNetworkUntilRefresh(true)
                            throw e
                        }
                    }
                },
                onDelete = { memo ->
                    run {
                        if (localMode && memo.offlineOnly) {
                            memo.offlineId?.let { offlineStore.remove(it) }
                            memos = offlineStore.all().map { it.toMemo() }
                        } else if (memo.offlineOnly) {
                            val pending = memo.offlineId?.let { offlineStore.find(it) }
                            if (pending?.neverSync == true) {
                                memo.offlineId?.let { offlineStore.remove(it) }
                                memos = memos.filterNot { it.offlineId == memo.offlineId }
                            } else if (pending?.targetName != null) {
                                val api = MemosApi(base, pat)
                                api.deleteMemo(pending.targetName)
                                memo.offlineId?.let { offlineStore.remove(it) }
                                memos = mergeMemos(api.list(), offlineStore.all())
                                if (searchQuery.isNotBlank()) onlineSearchResults = api.search(searchQuery)
                            } else {
                                memo.offlineId?.let { offlineStore.remove(it) }
                                memos = memos.filterNot { it.offlineId == memo.offlineId }
                            }
                        } else {
                            val api = MemosApi(base, pat)
                            api.deleteMemo(memo.name)
                            memos = mergeMemos(api.list(), offlineStore.all())
                            if (searchQuery.isNotBlank()) onlineSearchResults = api.search(searchQuery)
                        }
                        runCatching { pinnedStore.unpin(memoKey(memo)) }
                        pinned = pinnedStore.all()
                    }
                },
                accountActionLabel = if (localMode || offlineMode) "Sign in" else "Sign out",
                onAccountAction = {
                    if (localMode || offlineMode) {
                        settings.setLocalMode(false)
                        localMode = false
                        // Keep the saved token encrypted for reconnect, but never prefill it
                        // into the password field after returning to the connection screen.
                        pat = ""
                        user = null
                        error = ""
                    } else {
                        settings.clear(); user = null; memos = emptyList(); searchQuery = ""; pat = ""; rememberedPat = ""; offlineMode = false
                    }
                }
            )
        }
      }
    }
}

@Composable private fun ConnectScreen(
    base: String,
    onBase: (String) -> Unit,
    pat: String,
    onPat: (String) -> Unit,
    hasSavedToken: Boolean,
    busy: Boolean,
    error: String,
    onLocal: () -> Unit,
    onConnect: () -> Unit
) {
    Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(18.dp), contentAlignment = Alignment.Center) {
    Column(Modifier.glass().verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Connect to Memos", style = MaterialTheme.typography.headlineMedium, color = G.yellow)
        Text("Enter your server URL and Personal Access Token.", color = G.fg4)
        OutlinedTextField(base, onBase, label = { Text("Server URL") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            pat,
            onPat,
            label = { Text("Personal Access Token") },
            placeholder = { Text("Change password") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            shape = Glass.small,
            colors = glassFieldColors(),
            modifier = Modifier.fillMaxWidth()
        )
        Button(enabled = !busy && base.isNotBlank() && (pat.isNotBlank() || hasSavedToken), onClick = onConnect, shape = Glass.pill, colors = accentButtonColors(), modifier = Modifier.fillMaxWidth()) {
            Text(if (busy) "Connecting…" else "Verify and connect")
        }
        Button(enabled = !busy, onClick = onLocal, shape = Glass.pill, colors = glassButtonColors(), border = Glass.border, modifier = Modifier.fillMaxWidth()) { Text("Continue with local notes") }
        Text("Local notes are stored only in this app. When you sign in, notes up to 9 KiB will sync to Memos; larger notes stay on this device.", color = G.gray, style = MaterialTheme.typography.bodySmall)
        Text("Default: http://localhost:5230/. On an emulator reaching your computer, use http://10.0.2.2:5230. On a phone, use your server LAN URL or HTTPS.", color = G.gray, style = MaterialTheme.typography.bodySmall)
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
    }
    }
}

@Composable private fun ConnectingScreen() {
    Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.glass().padding(24.dp)) {
            Text("Reconnecting to Memos…", style = MaterialTheme.typography.headlineSmall, color = G.yellow)
            Spacer(Modifier.height(16.dp))
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = G.yellow, trackColor = G.fg.copy(alpha = 0.12f))
        }
    }
}

@Composable private fun MemoListScreen(
    user: User,
    memos: List<Memo>,
    pinnedKeys: Set<String>,
    onTogglePin: (Memo) -> Unit,
    onTheme: (Palette) -> Unit,
    busy: Boolean,
    error: String,
    offlineMode: Boolean,
    searchQuery: String,
    onlineSearchResults: List<Memo>?,
    onlineSearchBusy: Boolean,
    onlineSearchError: String,
    onExport: () -> Unit,
    accountActionLabel: String,
    onSearchQuery: (String) -> Unit,
    tagCounts: Map<String, Int>,
    createdAtByMemo: Map<String, String>,
    onNew: () -> Unit,
    onOpen: (Memo) -> Unit,
    onRefresh: () -> Unit,
    onDelete: (Memo) -> Unit,
    onAccountAction: () -> Unit
) {
    var deleteTarget by remember { mutableStateOf<Memo?>(null) }
    var searchOpen by remember { mutableStateOf(searchQuery.isNotBlank()) }
    var selectedDate by remember { mutableStateOf<LocalDate?>(null) }
    var displayedMonth by remember { mutableStateOf(YearMonth.now()) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val searchFocusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val searchScope = rememberCoroutineScope()
    val filteredMemos = remember(memos, searchQuery, onlineSearchResults, selectedDate, createdAtByMemo, pinnedKeys) {
        val query = searchQuery.trim()
        val candidates = (memos + onlineSearchResults.orEmpty()).distinctBy {
                if (it.offlineOnly && it.name.startsWith("memos/")) it.name else it.offlineId ?: it.name
            }
        candidates.filter { memo ->
            val matchesText = if (query.isEmpty()) true else {
            val tag = query.takeIf { it.startsWith('#') }?.drop(1)?.trim()
                if (!tag.isNullOrBlank()) {
                    Regex("(?<![\\w])#${Regex.escape(tag)}(?![\\w])", RegexOption.IGNORE_CASE).containsMatchIn(memo.content)
                } else memo.content.contains(query, ignoreCase = true) || memo.snippet.contains(query, ignoreCase = true)
            }
            val matchesDate = selectedDate == null || memoCreationDate(memo, createdAtByMemo) == selectedDate
            matchesText && matchesDate
        }.sortedByDescending { memoKey(it) in pinnedKeys }
    }
    val datesWithMemos = remember(memos, createdAtByMemo) {
        (createdAtByMemo.values.mapNotNull { raw -> memoCreationDate(Memo(createTime = raw)) } +
            memos.mapNotNull { memoCreationDate(it, createdAtByMemo) }).toSet()
    }
    val sidebarTags = remember(tagCounts, memos) {
        val merged = tagCounts.toMutableMap()
        memos.filter { it.offlineOnly }.forEach { memo ->
            Regex("(?<![\\w\\\\])#([\\p{L}\\p{N}_'+/-]+)").findAll(memo.content)
                .map { it.groupValues[1] }.distinct().forEach { tag -> merged[tag] = (merged[tag] ?: 0) + 1 }
        }
        merged
    }
    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier.width(272.dp),
                drawerContainerColor = Color.Transparent,
                drawerContentColor = G.fg,
                drawerShape = androidx.compose.ui.graphics.RectangleShape,
                drawerTonalElevation = 0.dp,
                windowInsets = WindowInsets(0, 0, 0, 0)
            ) {
              Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(10.dp)) {
                CalendarTagSidebar(
                    month = displayedMonth,
                    onMonthChange = { displayedMonth = it },
                    selectedDate = selectedDate,
                    datesWithMemos = datesWithMemos,
                    tags = sidebarTags,
                    onDateClick = { date -> selectedDate = date; onSearchQuery(""); searchScope.launch { drawerState.close() } },
                    onTagClick = { tag -> selectedDate = null; onSearchQuery("#$tag"); searchOpen = true; searchScope.launch { drawerState.close() } },
                    onTheme = onTheme,
                    drawerClosed = drawerState.isClosed
                )
              }
            }
        }
    ) {
    Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(16.dp)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.clickable { searchScope.launch { drawerState.open() } }) {
                    Text("umeos", style = MaterialTheme.typography.headlineMedium, color = G.yellow)
                    Text(user.displayName.ifBlank { user.username }, color = G.fg4)
                }
            }
            Spacer(Modifier.height(6.dp))
            selectedDate?.let { date ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Created ${date}", color = G.yellow)
                    TextButton(onClick = { selectedDate = null }) { Text("Clear") }
                }
            }
            if (searchOpen) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQuery,
                    modifier = Modifier.fillMaxWidth().focusRequester(searchFocusRequester),
                    singleLine = true,
                    shape = Glass.pill,
                    colors = glassFieldColors(),
                    placeholder = { Text("Search notes") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = {
                            onSearchQuery("")
                            searchOpen = false
                            keyboard?.hide()
                            focusManager.clearFocus()
                        }) {
                            Icon(Icons.Filled.Close, contentDescription = "Close search")
                        }
                    }
                )
            }
            if (searchQuery.isNotBlank()) Text("${filteredMemos.size} found", color = G.gray, modifier = Modifier.padding(top = 4.dp))
            if (onlineSearchBusy) Text("Searching server…", color = G.gray, modifier = Modifier.padding(top = 6.dp))
            if (onlineSearchError.isNotBlank()) Text(onlineSearchError, color = G.yellow, modifier = Modifier.padding(top = 6.dp))
            if (offlineMode) Text("Offline", color = G.yellow, modifier = Modifier.padding(top = 8.dp))
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp), color = G.yellow, trackColor = G.fg.copy(alpha = 0.12f))
            Spacer(Modifier.height(12.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(0.dp), contentPadding = PaddingValues(bottom = 110.dp)) {
                items(filteredMemos, key = { if (it.offlineOnly) "offline:${it.offlineId ?: it.name}" else "server:${it.name}" }) { memo ->
                    val isPinned = memoKey(memo) in pinnedKeys
                    val dismissState = rememberSwipeToDismissBoxState(confirmValueChange = { value ->
                        if (value == SwipeToDismissBoxValue.EndToStart) deleteTarget = memo
                        else if (value == SwipeToDismissBoxValue.StartToEnd) onTogglePin(memo)
                        false
                    })
                    val swiping = dismissState.dismissDirection != SwipeToDismissBoxValue.Settled
                    val swipeInset by animateDpAsState(if (swiping) 18.dp else 0.dp, label = "swipeInset")
                    SwipeToDismissBox(
                        state = dismissState,
                        enableDismissFromStartToEnd = true,
                        enableDismissFromEndToStart = true,
                        modifier = Modifier.padding(vertical = 2.dp),
                        backgroundContent = {
                            when (dismissState.dismissDirection) {
                                SwipeToDismissBoxValue.EndToStart ->
                                    SwipeActionPill(dismissState, G.red, Icons.Filled.Delete, "Delete", alignEnd = true)
                                SwipeToDismissBoxValue.StartToEnd ->
                                    SwipeActionPill(dismissState, G.yellow, Icons.Filled.PushPin, if (isPinned) "Unpin" else "Pin", alignEnd = false)
                                else -> Unit
                            }
                        }
                    ) {
                        Column(
                            Modifier.fillMaxWidth()
                                .then(if (swiping) Modifier.glass(Glass.pill, tint = G.bg1, strength = 1.2f) else Modifier)
                        ) {
                            Column(Modifier.fillMaxWidth().clickable { onOpen(memo) }.padding(horizontal = 4.dp + swipeInset, vertical = 12.dp)) {
                                Text(memo.snippet.ifBlank { memo.content }, color = G.fg, maxLines = 2)
                                val status = when {
                                    memo.neverSync -> "Local only"
                                    memo.offlineOnly -> "Saved on this device · waiting to sync"
                                    else -> "${memo.visibility}  ·  ${memo.createTime}"
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (isPinned) Icon(Icons.Filled.PushPin, contentDescription = "Pinned", tint = G.yellow, modifier = Modifier.size(13.dp).padding(end = 3.dp))
                                    Text(status, style = MaterialTheme.typography.labelSmall, color = if (memo.offlineOnly) G.yellow else G.gray)
                                }
                            }
                            HorizontalDivider(color = if (swiping) Color.Transparent else G.fg.copy(alpha = 0.10f))
                        }
                    }
                }
                if (filteredMemos.isEmpty()) item { Text(if (searchQuery.isBlank() && selectedDate == null) "No notes yet." else "No notes match this filter.", color = G.gray, modifier = Modifier.padding(16.dp)) }
            }
        }
        Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp)
                .glass(Glass.pill, strength = 1.5f).padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(enabled = !busy, onClick = onRefresh) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh", tint = if (busy) G.gray else G.fg)
            }
            IconButton(onClick = {
                searchOpen = true
                searchScope.launch {
                    delay(100)
                    runCatching { searchFocusRequester.requestFocus() }
                    keyboard?.show()
                }
            }) {
                Icon(Icons.Filled.Search, contentDescription = "Search notes", tint = G.fg)
            }
            if (offlineMode) {
                IconButton(onClick = onExport) {
                    Icon(Icons.Filled.FileDownload, contentDescription = "Export offline notes", tint = G.fg)
                }
            }
            IconButton(onClick = onAccountAction) {
                Icon(
                    if (accountActionLabel == "Sign in") Icons.AutoMirrored.Filled.Login else Icons.AutoMirrored.Filled.Logout,
                    contentDescription = accountActionLabel, tint = G.fg
                )
            }
            IconButton(onClick = onNew) {
                Icon(Icons.Filled.Add, contentDescription = "New memo", tint = G.yellow)
            }
        }
    }
    }
    deleteTarget?.let { memo ->
        val localOnly = memo.neverSync
        GlassAlert(
            title = "Delete note?",
            message = if (localOnly) "Delete this local-only copy from this device? No server request will be made for the note."
                else "Delete this note? This action cannot be undone.",
            confirmText = "Delete",
            destructive = true,
            confirmEnabled = !busy,
            onConfirm = { deleteTarget = null; onDelete(memo) },
            onDismiss = { deleteTarget = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun CalendarTagSidebar(
    month: YearMonth,
    onMonthChange: (YearMonth) -> Unit,
    selectedDate: LocalDate?,
    datesWithMemos: Set<LocalDate>,
    tags: Map<String, Int>,
    onDateClick: (LocalDate) -> Unit,
    onTagClick: (String) -> Unit,
    onTheme: (Palette) -> Unit,
    drawerClosed: Boolean
) {
    var settingsOpen by remember { mutableStateOf(false) }
    LaunchedEffect(drawerClosed) { if (drawerClosed) settingsOpen = false }
    val monthName = month.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())
    Column(
        Modifier.fillMaxSize().clip(Glass.card).background(G.bg0H).glass(Glass.card, strength = 0.9f)
            .verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      if (settingsOpen) {
        SettingsContent(onBack = { settingsOpen = false }, onTheme = onTheme)
      } else {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("$monthName ${month.year}", color = G.yellow, style = MaterialTheme.typography.titleMedium)
            Row {
                Text("‹", color = G.fg4, style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.clickable { onMonthChange(month.minusMonths(1)) }.padding(horizontal = 10.dp))
                Text("›", color = G.fg4, style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.clickable { onMonthChange(month.plusMonths(1)) }.padding(horizontal = 10.dp))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            listOf("S", "M", "T", "W", "T", "F", "S").forEach { day ->
                Text(day, modifier = Modifier.weight(1f), color = G.gray, style = MaterialTheme.typography.labelSmall,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        val firstOffset = month.atDay(1).dayOfWeek.value % 7
        val weeks = (firstOffset + month.lengthOfMonth() + 6) / 7
        repeat(weeks) { week ->
            Row(Modifier.fillMaxWidth()) {
                repeat(7) { weekday ->
                    val number = week * 7 + weekday - firstOffset + 1
                    if (number in 1..month.lengthOfMonth()) {
                        val date = month.atDay(number)
                        val marked = date in datesWithMemos
                        val selected = date == selectedDate
                        Box(
                            Modifier.weight(1f).aspectRatio(1f).padding(1.5.dp)
                                .clip(MaterialTheme.shapes.small)
                                .background(if (selected) G.yellow.copy(alpha = 0.92f) else if (marked) G.yellow.copy(alpha = 0.16f) else Color.Transparent)
                                .clickable { onDateClick(date) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(number.toString(), fontSize = 12.sp,
                                color = if (selected) G.onAccent else if (marked) G.yellow else G.fg4,
                                fontWeight = if (marked || selected) FontWeight.Bold else FontWeight.Normal)
                        }
                    } else Spacer(Modifier.weight(1f).aspectRatio(1f))
                }
            }
        }
        Text("Tags", color = G.gray, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp))
        if (tags.isEmpty()) {
            Text("No tags available.", color = G.gray, style = MaterialTheme.typography.bodySmall)
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                tags.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).forEach { (tag, count) ->
                    Row(
                        Modifier.clip(Glass.pill).background(G.fg.copy(alpha = 0.07f))
                            .border(1.dp, G.fg.copy(alpha = 0.14f), Glass.pill)
                            .clickable { onTagClick(tag) }.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("#$tag", color = G.fg, fontSize = 13.sp, maxLines = 1)
                        Text(" $count", color = G.yellow, fontSize = 12.sp)
                    }
                }
            }
        }
        Row(
            Modifier.padding(top = 6.dp).clip(Glass.pill)
                .background(G.fg.copy(alpha = 0.07f))
                .border(1.dp, G.fg.copy(alpha = 0.14f), Glass.pill)
                .clickable { settingsOpen = true }.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.Settings, contentDescription = null, tint = G.yellow, modifier = Modifier.size(16.dp))
            Text("  Settings", color = G.fg, fontSize = 13.sp)
        }
      }
    }
}

internal fun formatAttachmentSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
    bytes < 1024L * 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    else -> "%.1f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
}

/** Editor top bar: back, then one glass capsule (top, bottom, headings, edit/preview, comments) and a glass Save pill. All colours come from the active theme. */
@Composable private fun EditorTopBar(
    busy: Boolean,
    editing: Boolean,
    canSave: Boolean,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onTop: () -> Unit,
    onBottom: () -> Unit,
    onHeadings: () -> Unit,
    onToggle: () -> Unit,
    commentsOpen: Boolean,
    onComments: () -> Unit,
    onSave: () -> Unit
) {
    @Composable fun PillIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, active: Boolean = false, onClick: () -> Unit) {
        Box(
            Modifier.size(34.dp).clip(CircleShape)
                .then(if (active) Modifier.background(G.fg.copy(alpha = 0.10f)).border(1.dp, G.fg.copy(alpha = 0.22f), CircleShape) else Modifier)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) { Icon(icon, description, tint = G.fg, modifier = Modifier.size(21.dp)) }
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp).height(52.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "Back", tint = G.fg) }
        Box(Modifier.weight(1f).padding(start = 2.dp, end = 6.dp)) {
            if (busy) Text("Saving…", color = G.gray, fontSize = 12.sp, maxLines = 1)
        }
        Row(
            Modifier.height(44.dp).glass(Glass.pill, tint = G.bg2, strength = 1f).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PillIcon(Icons.Filled.Add, "Add attachment", onClick = onAdd)
            PillIcon(Icons.Filled.VerticalAlignTop, "Go to top of note", onClick = onTop)
            PillIcon(Icons.Filled.VerticalAlignBottom, "Go to end of note", onClick = onBottom)
            PillIcon(Icons.Filled.Toc, "Go to heading", onClick = onHeadings)
            PillIcon(if (editing) Icons.Filled.Visibility else Icons.Filled.Edit, if (editing) "Preview" else "Edit", onClick = onToggle)
            PillIcon(Icons.Filled.ChatBubbleOutline, "Comments", active = commentsOpen, onClick = onComments)
        }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier.height(44.dp).glass(Glass.pill, tint = G.bg2, strength = 1f)
                .clickable(enabled = canSave, onClick = onSave).padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("Save", color = if (canSave) G.fg else G.fg.copy(alpha = 0.4f), fontWeight = FontWeight.Medium, fontSize = 15.sp)
        }
        Spacer(Modifier.width(4.dp))
    }
}

@Composable private fun MemoEditorScreen(
    draft: TextFieldValue,
    onDraft: (TextFieldValue, TextFieldValue) -> Unit,
    editing: Boolean,
    onToggle: () -> Unit,
    busy: Boolean,
    error: String,
    attachments: List<Attachment>,
    comments: CommentsUi,
    media: MediaLoader,
    transfer: Transfer?,
    onUpload: (List<UploadItem>) -> Unit,
    onRenameAttachment: (Attachment, String) -> Unit,
    onDeleteAttachments: (List<Attachment>) -> Unit,
    onBack: () -> Unit,
    onSave: () -> Unit
) {
    val scroll = rememberScrollState()
    val listState = rememberLazyListState()
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var showHeadings by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var viewerIndex by remember { mutableStateOf<Int?>(null) }
    val playable = attachments
    val openExternally: (Attachment) -> Unit = { attachment ->
        coroutineScope.launch {
            try {
                val file = media.download(attachment)
                openAttachmentExternally(context, attachment, file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, e.message ?: "Could not open attachment", Toast.LENGTH_LONG).show()
            }
        }
    }
    val onAttachmentClick: (Attachment) -> Unit = { attachment ->
        val at = playable.indexOfFirst { it.name == attachment.name && it.filename == attachment.filename }
        viewerIndex = if (at >= 0) at else 0
    }
    val parsed = remember(draft.text, G.palette) { Markdown.parseWithRanges(draft.text) }
    val blocks = parsed.first
    val blockLines = parsed.second
    /** Double tap in view mode: switch to the editor with the caret at the end of the tapped source line. */
    val openEditorAt: (Int, Float) -> Unit = { blockIndex, fraction ->
        val text = draft.text
        val range = blockLines.getOrNull(blockIndex)
        val offset = if (range == null) text.length else {
            val count = (range.last - range.first + 1).coerceAtLeast(1)
            val line = range.first + (fraction * count).toInt().coerceIn(0, count - 1)
            val lines = text.split('\n')
            (lines.take(line).sumOf { it.length + 1 } + lines.getOrElse(line) { "" }.length).coerceIn(0, text.length)
        }
        if (comments.open) comments.onToggle()
        onToggle()
        onDraft(draft, draft.copy(selection = TextRange(offset)))
    }
    LaunchedEffect(editing) {
        if (editing) {
            delay(100)
            runCatching { focus.requestFocus() }
            keyboard?.show()
        }
    }
    Column(
        Modifier.fillMaxSize().imePadding().statusBarsPadding().navigationBarsPadding()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.isCtrlPressed && event.key == Key.S) {
                    onSave()
                    true
                } else false
            }
    ) {
        EditorTopBar(
            busy = busy,
            editing = editing,
            canSave = !busy && draft.text.isNotBlank(),
            onBack = { keyboard?.hide(); onBack() },
            onAdd = { keyboard?.hide(); showAdd = true },
            onTop = {
                if (editing) {
                    onDraft(draft, draft.copy(selection = TextRange(0)))
                    coroutineScope.launch { scroll.animateScrollTo(0) }
                } else coroutineScope.launch { listState.animateScrollToItem(0) }
            },
            onBottom = {
                if (editing) {
                    onDraft(draft, draft.copy(selection = TextRange(draft.text.length)))
                    coroutineScope.launch { scroll.animateScrollTo(scroll.maxValue) }
                } else coroutineScope.launch { listState.animateScrollToItem((listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)) }
            },
            onHeadings = { showHeadings = true },
            onToggle = {
                if (!editing && comments.open) comments.onToggle()
                onToggle()
                if (editing) { focusManager.clearFocus(); keyboard?.hide() }
            },
            commentsOpen = comments.open,
            onComments = {
                if (!comments.open && editing) { focusManager.clearFocus(); keyboard?.hide(); onToggle() }
                comments.onToggle()
            },
            onSave = onSave
        )
        AttachmentStrip(attachments, onAttachmentClick, onRenameAttachment, onDeleteAttachments)
        transfer?.let { TransferBar(it, Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) }
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp).glass(strength = 0.8f)) {
            if (editing) {
                EditorView(draft, { onDraft(draft, it) }, scroll, focus, layout, { layout = it })
            } else if (comments.open) {
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxWidth()) { MarkdownPreview(blocks, listState, onDoubleTap = openEditorAt) }
                    CommentsPanel(comments, Modifier.weight(1.2f))
                }
            } else {
                MarkdownPreview(blocks, listState, onDoubleTap = openEditorAt)
            }
        }
        if (editing) FormatBar { transform -> onDraft(draft, transform(draft)) }
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
    }
    if (showAdd) AddAttachmentDialog(onDismiss = { showAdd = false }, onPicked = onUpload)
    viewerIndex?.let { start ->
        MediaViewer(playable, start, media, onExternal = openExternally, onClose = { viewerIndex = null })
    }
    if (showHeadings) {
        val headings = blocks.withIndex().filter { it.value is Block.Heading }
        GlassDialog(onDismissRequest = { showHeadings = false }) {
            Text("Headings", color = G.fg, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(10.dp))
            run {
                if (headings.isEmpty()) Text("No headings yet. Start a line with #.", color = G.fg4)
                else LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    itemsIndexed(headings) { _, indexed ->
                        val heading = indexed.value as Block.Heading
                        Text(
                            Markdown.plain(heading.text),
                            color = G.yellow,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.fillMaxWidth().clickable {
                                showHeadings = false
                                if (editing) {
                                    val offset = draft.text.lineSequence().take(heading.line).sumOf { it.length + 1 }.coerceIn(0, draft.text.length)
                                    onDraft(draft, draft.copy(selection = TextRange(offset)))
                                    coroutineScope.launch { runCatching { focus.requestFocus() } }
                                } else {
                                    coroutineScope.launch { listState.animateScrollToItem(indexed.index) }
                                }
                            }.padding(start = ((heading.level - 1) * 14).dp, top = 10.dp, bottom = 10.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            GlassPillButton("Close", { showHeadings = false }, color = G.yellow, modifier = Modifier.align(Alignment.End))
        }
    }
}
