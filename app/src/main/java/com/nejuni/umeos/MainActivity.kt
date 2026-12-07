package com.nejuni.umeos

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Toc
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal data class SharedIncomingData(val text: String, val uris: List<Uri>)

class MainActivity : ComponentActivity() {
    private var incomingShareState by mutableStateOf<SharedIncomingData?>(null)
    private var incomingOAuthUriState by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        G.palette = Themes.byId(getSharedPreferences("umeos_ui", MODE_PRIVATE).getString("theme", null))
        UiPrefs.load(this)
        handleIncomingIntent(intent)
        setContent {
            val palette = G.palette
            LaunchedEffect(palette) {
                val transparent = android.graphics.Color.TRANSPARENT
                val style = if (palette.light) SystemBarStyle.light(transparent, transparent) else SystemBarStyle.dark(transparent)
                this@MainActivity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            GruvboxTheme {
                MemosApp(
                    incomingShare = incomingShareState,
                    onConsumeShare = { incomingShareState = null },
                    incomingOAuthUri = incomingOAuthUriState,
                    onConsumeOAuthUri = { incomingOAuthUriState = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    @Suppress("DEPRECATION")
    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_VIEW -> {
                val data = intent.data
                if (data != null && data.scheme == "umeos" && data.host == "oauth") {
                    incomingOAuthUriState = data
                }
            }
            Intent.ACTION_SEND -> {
                val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty()
                val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
                val combined = listOf(subject, text).filter { it.isNotBlank() }.joinToString("\n\n")
                val stream = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                val uris = if (stream != null) listOf(stream) else emptyList()
                if (combined.isNotBlank() || uris.isNotEmpty()) {
                    incomingShareState = SharedIncomingData(combined, uris)
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
                val uris = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.toList().orEmpty()
                if (text.isNotBlank() || uris.isNotEmpty()) {
                    incomingShareState = SharedIncomingData(text, uris)
                }
            }
        }
    }
}

private const val MAX_REMOTE_NOTE_BYTES = 9 * 1024

@Serializable
private data class OfflineMemoRecord(
    val id: String,
    val content: String,
    val targetName: String? = null,
    val savedAt: String,
    val neverSync: Boolean = false,
    val createdAt: String = "",
    val visibility: String = "PRIVATE",
    val space: String? = null,
    val pinned: Boolean = false
)

@Serializable
private data class StoredFeatureIndex(
    val createdAtByMemo: Map<String, String> = emptyMap(),
    val tagCounts: Map<String, Int> = emptyMap()
)

@Serializable
private data class OfflineExportIndex(
    val id: String,
    val file: String,
    val targetName: String? = null,
    val savedAt: String,
    val neverSync: Boolean
)

private val localJson = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }
private val REGEX_SAFE_NOTE_TITLE = Regex("[^A-Za-z0-9._-]+")
private val REGEX_SAFE_SERVER_NAME = Regex("[^A-Za-z0-9_-]")

private fun writeAtomicText(target: File, content: String, lock: Any) {
    synchronized(lock) {
        target.parentFile?.let { if (!it.exists()) it.mkdirs() }
        val temp = File(target.parentFile, "${target.name}.${UUID.randomUUID()}.tmp")
        try {
            temp.writeText(content)
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
            }
        } finally {
            if (temp.exists()) temp.delete()
        }
    }
}

private class OfflineMemoStore(context: Context) {
    private val directory = File(context.filesDir, "pending_memos")
    private val ioLock = Any()

    suspend fun all(): List<OfflineMemoRecord> = withContext(Dispatchers.IO) {
        val records = synchronized(ioLock) {
            directory.listFiles { file -> file.extension == "json" }
                .orEmpty().mapNotNull { file -> runCatching { localJson.decodeFromString<OfflineMemoRecord>(file.readText()) }.getOrNull() }
                .sortedBy { it.savedAt }
        }
        records.map { record ->
            if (!record.neverSync && record.content.toByteArray(Charsets.UTF_8).size >= MAX_REMOTE_NOTE_BYTES) {
                put(record.content, record.targetName, record.id, neverSync = true, createdAt = record.createdAt, visibility = record.visibility, space = record.space)
            } else record
        }
    }

    suspend fun find(id: String): OfflineMemoRecord? = all().firstOrNull { it.id == id }

    suspend fun put(
        content: String,
        targetName: String?,
        id: String? = null,
        neverSync: Boolean = false,
        createdAt: String = "",
        visibility: String = "PRIVATE",
        space: String? = null,
        pinned: Boolean = false
    ): OfflineMemoRecord = withContext(Dispatchers.IO) {
        if (!directory.exists() && !directory.mkdirs()) error("Cannot create private offline notes folder")
        val permanentLocal = neverSync || content.toByteArray(Charsets.UTF_8).size >= MAX_REMOTE_NOTE_BYTES
        val recordId = id ?: UUID.randomUUID().toString()
        val file = File(directory, "$recordId.json")
        val previous = synchronized(ioLock) {
            runCatching { localJson.decodeFromString<OfflineMemoRecord>(file.readText()) }.getOrNull()
        }
        val record = OfflineMemoRecord(
            id = recordId,
            content = content,
            targetName = targetName,
            savedAt = System.currentTimeMillis().toString(),
            neverSync = permanentLocal,
            createdAt = createdAt.ifBlank { previous?.createdAt?.takeIf(String::isNotBlank) ?: Instant.now().toString() },
            visibility = visibility,
            space = space,
            pinned = pinned
        )
        writeAtomicText(file, localJson.encodeToString(record), ioLock)
        record
    }

    suspend fun remove(id: String) = withContext(Dispatchers.IO) {
        synchronized(ioLock) { File(directory, "$id.json").delete() }
        Unit
    }

    suspend fun exportTo(context: Context, uri: Uri) = withContext(Dispatchers.IO) {
        val records = all()
        val output = context.contentResolver.openOutputStream(uri)
            ?: error("Could not open the selected ZIP destination")
        ZipOutputStream(output.buffered()).use { zip ->
            val index = records.mapIndexed { position, record ->
                val title = record.content.lineSequence().firstOrNull { it.isNotBlank() }
                    .orEmpty().take(40).replace(REGEX_SAFE_NOTE_TITLE, "_").trim('_').ifBlank { "note" }
                val filename = "notes/%04d_%s_%s.md".format(position + 1, title, record.id.take(8))
                zip.putNextEntry(ZipEntry(filename))
                zip.write(record.content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                OfflineExportIndex(record.id, filename, record.targetName, record.savedAt, record.neverSync)
            }
            zip.putNextEntry(ZipEntry("index.json"))
            zip.write(localJson.encodeToString(index).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
    }
}

private class PrivateFeatureIndex(context: Context) {
    private val file = File(context.filesDir, "memo_features.json")
    private val ioLock = Any()

    fun read(): PrivateFeatureIndexData = synchronized(ioLock) {
        runCatching {
            val stored = localJson.decodeFromString<StoredFeatureIndex>(file.readText())
            PrivateFeatureIndexData(stored.createdAtByMemo, stored.tagCounts)
        }.getOrDefault(PrivateFeatureIndexData())
    }

    suspend fun save(memos: List<Memo>, tags: Map<String, Int>? = null) = withContext(Dispatchers.IO) {
        val prior = read()
        val times = memos.asSequence().filter { !it.offlineOnly && it.name.isNotBlank() && it.createTime.isNotBlank() }
            .associate { it.name to it.createTime }
        val value = StoredFeatureIndex(times, tags ?: prior.tagCounts)
        writeAtomicText(file, localJson.encodeToString(value), ioLock)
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
    visibility = visibility,
    space = space,
    pinned = pinned,
    createTime = createdAt,
    offlineId = id,
    offlineOnly = true,
    neverSync = neverSync
)

@Serializable
private data class CachedMemoRecord(
    val serverName: String,
    val content: String,
    val snippet: String = "",
    val visibility: String = "PRIVATE",
    val state: String = "NORMAL",
    val space: String? = null,
    val serverPinned: Boolean = false,
    val offlinePinned: Boolean? = null,
    val location: MemoLocation? = null,
    val tags: List<String> = emptyList(),
    val property: MemoProperty? = null,
    val attachments: List<Attachment> = emptyList(),
    val relations: List<MemoRelation> = emptyList(),
    val reactions: List<Reaction> = emptyList(),
    val parent: String = "",
    val commentCount: Int = 0,
    val createTime: String = "",
    val baseUpdateTime: String = "",
    val dirty: Boolean = false,
    val syncConflict: Boolean = false,
    val conflictServerContent: String? = null,
    val conflictServerUpdateTime: String? = null,
    val cachedAt: Long = System.currentTimeMillis()
)

private fun CachedMemoRecord.toMemo(): Memo = Memo(
    name = serverName,
    content = content,
    snippet = snippet.ifBlank { content.lineSequence().firstOrNull { it.isNotBlank() }?.take(240).orEmpty() },
    visibility = visibility,
    state = state,
    space = space,
    pinned = offlinePinned ?: serverPinned,
    location = location,
    tags = tags,
    property = property,
    attachments = attachments,
    relations = relations,
    reactions = reactions,
    parent = parent,
    commentCount = commentCount,
    createTime = createTime,
    updateTime = baseUpdateTime,
    offlineOnly = dirty,
    fromCache = true,
    hasConflict = syncConflict,
    conflictServerContent = conflictServerContent
)

/** Stores opened (or browsed) server memos in app-private filesDir/cached_memos for offline access and safe sync. */
private class CachedMemoStore(context: Context) {
    private val directory = File(context.filesDir, "cached_memos")
    private val ioLock = Any()

    private fun fileFor(serverName: String) =
        File(directory, serverName.replace(REGEX_SAFE_SERVER_NAME, "_") + ".json")

    private fun writeRecord(record: CachedMemoRecord) {
        if (!directory.exists() && !directory.mkdirs()) error("Cannot create cached memos folder")
        writeAtomicText(fileFor(record.serverName), localJson.encodeToString(record), ioLock)
    }

    private fun findLocked(serverName: String): CachedMemoRecord? {
        val f = fileFor(serverName)
        if (!f.isFile) return null
        return runCatching { localJson.decodeFromString<CachedMemoRecord>(f.readText()) }.getOrNull()
    }

    suspend fun all(): List<CachedMemoRecord> = withContext(Dispatchers.IO) {
        synchronized(ioLock) {
            directory.listFiles { file -> file.extension == "json" }.orEmpty()
                .mapNotNull { file -> runCatching { localJson.decodeFromString<CachedMemoRecord>(file.readText()) }.getOrNull() }
                .sortedByDescending { it.createTime.ifBlank { it.cachedAt.toString() } }
        }
    }

    suspend fun find(serverName: String): CachedMemoRecord? = withContext(Dispatchers.IO) {
        synchronized(ioLock) { findLocked(serverName) }
    }

    suspend fun upsertFromServer(memo: Memo) = withContext(Dispatchers.IO) {
        if (!memo.name.startsWith("memos/") || memo.offlineOnly) return@withContext
        synchronized(ioLock) {
            val existing = findLocked(memo.name)
            if (existing != null && (existing.dirty || existing.syncConflict)) return@withContext
            writeRecord(
                CachedMemoRecord(
                    serverName = memo.name,
                    content = memo.content,
                    snippet = memo.snippet,
                    visibility = memo.visibility,
                    state = memo.state,
                    space = memo.space,
                    serverPinned = memo.pinned,
                    offlinePinned = null,
                    location = memo.location,
                    tags = memo.tags,
                    property = memo.property,
                    attachments = memo.attachments,
                    relations = memo.relations,
                    reactions = memo.reactions,
                    parent = memo.parent,
                    commentCount = memo.commentCount,
                    createTime = memo.createTime,
                    baseUpdateTime = memo.updateTime,
                    dirty = false,
                    syncConflict = false,
                    cachedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun upsertAllFromServer(list: List<Memo>) = withContext(Dispatchers.IO) {
        for (m in list) upsertFromServer(m)
    }

    suspend fun saveOfflineEdit(
        memo: Memo,
        content: String,
        visibility: String,
        space: String?,
        location: MemoLocation?
    ): CachedMemoRecord = withContext(Dispatchers.IO) {
        synchronized(ioLock) {
            val existing = findLocked(memo.name)
            val rec = (existing ?: CachedMemoRecord(
                serverName = memo.name,
                content = memo.content,
                snippet = memo.snippet,
                visibility = memo.visibility,
                state = memo.state,
                space = memo.space,
                serverPinned = memo.pinned,
                location = memo.location,
                tags = memo.tags,
                property = memo.property,
                attachments = memo.attachments,
                relations = memo.relations,
                reactions = memo.reactions,
                parent = memo.parent,
                commentCount = memo.commentCount,
                createTime = memo.createTime,
                baseUpdateTime = memo.updateTime
            )).copy(
                content = content,
                snippet = content.lineSequence().firstOrNull { it.isNotBlank() }?.take(240).orEmpty(),
                visibility = visibility,
                space = space,
                location = location,
                tags = extractInlineTags(content).toList(),
                dirty = true,
                cachedAt = System.currentTimeMillis()
            )
            writeRecord(rec)
            rec
        }
    }

    suspend fun toggleOfflinePin(memo: Memo): CachedMemoRecord? = withContext(Dispatchers.IO) {
        if (!memo.name.startsWith("memos/")) return@withContext null
        synchronized(ioLock) {
            val existing = findLocked(memo.name) ?: CachedMemoRecord(
                serverName = memo.name,
                content = memo.content,
                snippet = memo.snippet,
                visibility = memo.visibility,
                state = memo.state,
                space = memo.space,
                serverPinned = memo.pinned,
                location = memo.location,
                tags = memo.tags,
                property = memo.property,
                attachments = memo.attachments,
                relations = memo.relations,
                reactions = memo.reactions,
                parent = memo.parent,
                commentCount = memo.commentCount,
                createTime = memo.createTime,
                baseUpdateTime = memo.updateTime
            )
            val curPinned = existing.offlinePinned ?: existing.serverPinned
            val updated = existing.copy(offlinePinned = !curPinned)
            writeRecord(updated)
            updated
        }
    }

    suspend fun clearAllOfflinePins() = withContext(Dispatchers.IO) {
        synchronized(ioLock) {
            directory.listFiles { file -> file.extension == "json" }.orEmpty()
                .mapNotNull { file -> runCatching { localJson.decodeFromString<CachedMemoRecord>(file.readText()) }.getOrNull() }
                .forEach { rec ->
                    if (rec.offlinePinned != null) writeRecord(rec.copy(offlinePinned = null))
                }
        }
    }

    suspend fun markConflict(serverName: String, serverContent: String, serverUpdateTime: String) = withContext(Dispatchers.IO) {
        synchronized(ioLock) {
            val existing = findLocked(serverName) ?: return@withContext
            writeRecord(
                existing.copy(
                    dirty = false,
                    syncConflict = true,
                    conflictServerContent = serverContent,
                    conflictServerUpdateTime = serverUpdateTime
                )
            )
        }
    }

    suspend fun replaceResolved(memo: Memo) = withContext(Dispatchers.IO) {
        synchronized(ioLock) {
            val f = fileFor(memo.name)
            if (f.exists()) f.delete()
        }
        upsertFromServer(memo.copy(offlineOnly = false))
    }

    suspend fun remove(serverName: String) = withContext(Dispatchers.IO) {
        synchronized(ioLock) { fileFor(serverName).delete() }
        Unit
    }

    suspend fun clearUnmodified() = withContext(Dispatchers.IO) {
        synchronized(ioLock) {
            directory.listFiles { file -> file.extension == "json" }.orEmpty()
                .mapNotNull { file -> runCatching { localJson.decodeFromString<CachedMemoRecord>(file.readText()) }.getOrNull() }
                .forEach { rec ->
                    if (!rec.dirty && !rec.syncConflict) fileFor(rec.serverName).delete()
                }
        }
    }

    suspend fun sizeBytes(): Long = withContext(Dispatchers.IO) {
        synchronized(ioLock) {
            directory.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
        }
    }
}

@Serializable
private data class DraftRecord(
    val key: String,
    val serverName: String? = null,
    val offlineId: String? = null,
    val content: String,
    val visibility: String = "PRIVATE",
    val space: String? = null,
    val location: MemoLocation? = null,
    val baseContent: String = "",
    val savedAt: Long = System.currentTimeMillis()
)

private class DraftStore(context: Context) {
    private val file = File(context.filesDir, "editor_draft.json")
    private val ioLock = Any()

    fun read(): DraftRecord? = synchronized(ioLock) {
        runCatching {
            if (!file.isFile) null else localJson.decodeFromString<DraftRecord>(file.readText())
        }.getOrNull()
    }

    fun save(record: DraftRecord) {
        runCatching {
            writeAtomicText(file, localJson.encodeToString(record), ioLock)
        }
    }

    fun clear() {
        runCatching { synchronized(ioLock) { file.delete() } }
    }
}

private fun mergeMemos(
    remote: List<Memo>,
    pending: List<OfflineMemoRecord>,
    cached: List<CachedMemoRecord> = emptyList(),
    includeCleanCached: Boolean = false,
    archiveState: String = "NORMAL"
): List<Memo> {
    val cachedByName = cached.associateBy { it.serverName }
    val pendingTargets = pending.mapNotNull { it.targetName }.toSet()
    val localIds = pending.map { it.id }.toSet()
    val dirtyOrConflictCached = cached.filter { it.dirty || it.syncConflict }
    val dirtyNames = dirtyOrConflictCached.map { it.serverName }.toSet()

    val dirtyMemos = dirtyOrConflictCached.map { it.toMemo() }
    val pendingMemos = pending.map { it.toMemo() }
    val cleanRemote = remote.filterNot { memo ->
        memo.offlineOnly || memo.name in pendingTargets || memo.name in dirtyNames || (memo.offlineId != null && memo.offlineId in localIds)
    }.map { m ->
        val cachedRec = cachedByName[m.name]
        if (cachedRec?.offlinePinned != null) m.copy(pinned = cachedRec.offlinePinned) else m
    }
    val cleanCached = if (includeCleanCached) {
        val presentNames = dirtyNames + pendingTargets + cleanRemote.map { it.name }
        cached.filter { rec ->
            !rec.dirty && !rec.syncConflict && rec.serverName !in presentNames && rec.state == archiveState
        }.map { it.toMemo() }
    } else emptyList()
    return (dirtyMemos + pendingMemos + cleanRemote + cleanCached).distinctBy { memo ->
        if (memo.offlineOnly && memo.offlineId != null) "offline:${memo.offlineId}"
        else if (memo.name.isNotBlank()) "server:${memo.name}"
        else "offline:${memo.offlineId ?: memo.hashCode()}"
    }
}

private fun memoCreationDate(memo: Memo, cached: Map<String, String> = emptyMap()): LocalDate? {
    val raw = if (memo.offlineOnly) memo.createTime else cached[memo.name] ?: memo.createTime
    if (raw.isBlank()) return null
    return runCatching { Instant.parse(raw).atZone(ZoneId.systemDefault()).toLocalDate() }.getOrNull()
        ?: runCatching { LocalDateTime.parse(raw).toLocalDate() }.getOrNull()
        ?: runCatching { LocalDate.parse(raw.take(10)) }.getOrNull()
}

private fun memoKey(memo: Memo): String = memo.offlineId?.let { "offline:$it" } ?: memo.name.ifBlank { "new" }

private data class SyncSummary(val uploaded: Int = 0, val conflicts: Int = 0)

private suspend fun syncPending(
    api: MemosApi,
    store: OfflineMemoStore,
    cachedStore: CachedMemoStore
): SyncSummary {
    // Clear temporary offline pins before syncing so server's pin state always wins without clash.
    cachedStore.clearAllOfflinePins()

    var uploaded = 0
    var conflicts = 0

    for (pending in store.all()) {
        if (pending.neverSync || pending.content.toByteArray(Charsets.UTF_8).size >= MAX_REMOTE_NOTE_BYTES) continue
        try {
            if (pending.targetName.isNullOrBlank()) {
                try {
                    api.create(
                        content = pending.content,
                        visibility = pending.visibility,
                        space = pending.space,
                        memoId = pending.id
                    )
                } catch (e: MemosException) {
                    if (e.httpCode == 409) {
                        api.update(Memo(name = "memos/${pending.id}", content = pending.content), listOf("content"))
                    } else throw e
                }
            } else {
                api.update(Memo(name = pending.targetName, content = pending.content), listOf("content"))
            }
            store.remove(pending.id)
            uploaded++
        } catch (_: Exception) {
            break
        }
    }

    for (cached in cachedStore.all()) {
        if (!cached.dirty) continue
        if (cached.content.toByteArray(Charsets.UTF_8).size >= MAX_REMOTE_NOTE_BYTES) continue
        try {
            val currentServer = runCatching { api.getMemo(cached.serverName) }.getOrNull()
            if (currentServer != null &&
                cached.baseUpdateTime.isNotBlank() &&
                currentServer.updateTime.isNotBlank() &&
                currentServer.updateTime != cached.baseUpdateTime &&
                currentServer.content != cached.content
            ) {
                cachedStore.markConflict(cached.serverName, currentServer.content, currentServer.updateTime)
                conflicts++
                continue
            }
            val mask = mutableListOf("content", "visibility", "location")
            if (cached.space != currentServer?.space) mask += "space"
            val updated = api.update(
                Memo(
                    name = cached.serverName,
                    content = cached.content,
                    visibility = cached.visibility,
                    space = cached.space,
                    location = cached.location
                ),
                mask
            )
            cachedStore.replaceResolved(updated.copy(attachments = cached.attachments))
            uploaded++
        } catch (_: Exception) {
            break
        }
    }
    return SyncSummary(uploaded, conflicts)
}

@Composable
private fun MemosApp(
    incomingShare: SharedIncomingData?,
    onConsumeShare: () -> Unit,
    incomingOAuthUri: Uri?,
    onConsumeOAuthUri: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = remember { SecureSettings(context) }
    val offlineStore = remember { OfflineMemoStore(context) }
    val cachedStore = remember { CachedMemoStore(context) }
    val draftStore = remember { DraftStore(context) }
    val persistentMediaDir = remember { File(context.filesDir, "cached_media").also { it.mkdirs() } }
    val featureIndex = remember { PrivateFeatureIndex(context) }
    val cachedFeatureIndex = remember { featureIndex.read() }
    val saved = remember { settings.read() }
    val hasSavedConfig = saved.first.isNotBlank() && saved.second.isNotBlank()

    var uploadTransfer by remember { mutableStateOf<Transfer?>(null) }
    var stagedAttachments by remember { mutableStateOf<List<Attachment>>(emptyList()) }
    var localMode by remember { mutableStateOf(settings.isLocalMode()) }
    var base by remember { mutableStateOf(saved.first.ifBlank { "http://localhost:5230/" }) }
    var pat by remember { mutableStateOf(saved.second) }
    var authMode by remember { mutableStateOf(settings.authMode()) }
    var rememberedPat by remember { mutableStateOf(saved.second) }
    var user by remember { mutableStateOf<User?>(null) }
    var memos by remember { mutableStateOf<List<Memo>>(emptyList()) }
    var createdAtByMemo by remember { mutableStateOf(cachedFeatureIndex.createdAtByMemo) }
    var tagCounts by remember { mutableStateOf(cachedFeatureIndex.tagCounts) }

    // Extended API states
    var generalSetting by remember { mutableStateOf(GeneralUserSetting()) }
    var editorSetting by remember { mutableStateOf(EditorUserSetting()) }
    var tagsSetting by remember { mutableStateOf(TagsSetting()) }
    var spaces by remember { mutableStateOf<List<Space>>(emptyList()) }
    var memoViews by remember { mutableStateOf<List<MemoView>>(emptyList()) }
    var aiSetting by remember { mutableStateOf<InstanceAISetting?>(null) }
    var instanceGeneral by remember { mutableStateOf<InstanceGeneralSetting?>(null) }
    var unreadNotificationCount by remember { mutableIntStateOf(0) }

    var activeSpaceFilter by remember { mutableStateOf<String?>(null) } // null = All, "__personal__" = Personal, "spaces/x" = Space
    var archiveState by remember { mutableStateOf("NORMAL") } // "NORMAL" | "ARCHIVED"
    var activeCelFilter by remember { mutableStateOf("") }
    var activeViewTitle by remember { mutableStateOf("") }
    var activeMentionFilter by remember { mutableStateOf("") }

    var searchQuery by remember { mutableStateOf("") }
    var searchRefreshTick by remember { mutableIntStateOf(0) }
    var onlineSearchResults by remember { mutableStateOf<List<Memo>?>(null) }
    var onlineSearchBusy by remember { mutableStateOf(false) }
    var onlineSearchError by remember { mutableStateOf("") }

    var selected by remember { mutableStateOf<Memo?>(null) }
    var draft by remember { mutableStateOf(TextFieldValue("")) }
    var draftVisibility by remember { mutableStateOf("PRIVATE") }
    var draftSpace by remember { mutableStateOf<String?>(null) }
    var draftPinned by remember { mutableStateOf(false) }
    var draftLocation by remember { mutableStateOf<MemoLocation?>(null) }
    var parentMemo by remember { mutableStateOf<Memo?>(null) }
    var linkPreviews by remember { mutableStateOf<List<LinkMetadata>>(emptyList()) }
    var editing by remember { mutableStateOf(true) }
    var pendingDraftPrompt by remember { mutableStateOf<DraftRecord?>(null) }
    var conflictDialogMemo by remember { mutableStateOf<Memo?>(null) }

    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(hasSavedConfig) }
    var offlineMode by remember { mutableStateOf(false) }

    var sseEnabled by remember { mutableStateOf(settings.sseEnabled()) }
    var pollingFallback by remember { mutableStateOf(settings.pollingFallback()) }
    var autoInsertMd by remember { mutableStateOf(settings.autoInsertAttachmentMarkdown()) }
    var autoCacheAllNotes by remember { mutableStateOf(settings.autoCacheAllNotes()) }
    var autoSaveDrafts by remember { mutableStateOf(settings.autoSaveDrafts()) }
    var cachedNoteCount by remember { mutableIntStateOf(0) }
    var pendingEditCount by remember { mutableIntStateOf(0) }
    var conflictCount by remember { mutableIntStateOf(0) }
    var cacheBytes by remember { mutableLongStateOf(0L) }
    var hasSavedDraft by remember { mutableStateOf(draftStore.read() != null) }
    var pendingOAuth by remember { mutableStateOf<PendingOAuthState?>(null) }
    var pendingOAuthForLink by remember { mutableStateOf(false) }
    var sharedMemoPreview by remember { mutableStateOf<Memo?>(null) }

    val handleUnauthenticated: (String) -> Unit = { msg ->
        scope.launch(Dispatchers.Main) {
            settings.clear()
            ThumbnailCache.clear()
            user = null
            memos = emptyList()
            pat = ""
            rememberedPat = ""
            offlineMode = false
            selected = null
            error = msg
        }
    }

    val api = remember(base, pat, authMode, user != null) {
        if (base.isBlank()) null
        else MemosApi(
            base = base,
            initialToken = pat,
            authMode = authMode,
            appVersion = BuildConfig.VERSION_NAME,
            loadRefreshCookie = { settings.refreshCookie() },
            saveRefreshCookie = { settings.saveRefreshCookie(it) },
            onTokenRefreshed = { newToken ->
                pat = newToken
                rememberedPat = newToken
                settings.saveTokenOnly(newToken)
            },
            onUnauthenticated = { msg -> if (user != null) handleUnauthenticated(msg) }
        )
    }

    val mediaLoader = remember(api, base, offlineMode, localMode) {
        val dir = persistentMediaDir
        if (api != null && !offlineMode && !localMode) {
            MediaLoader(
                cached = { api.cachedAttachment(it, dir) },
                stream = { api.attachmentStream(it) },
                downloadTracked = { a, progress ->
                    api.downloadAttachment(a, dir, progress).also { trimMediaCache(dir) }
                },
                thumbnail = { api.fetchThumbnailBitmap(it, dir) },
                motionStream = { api.motionStream(it) },
                downloadMotion = { api.downloadMotionClip(it, dir).also { trimMediaCache(dir) } }
            )
        } else {
            MediaLoader(
                cached = { findCachedAttachmentFile(it, dir) },
                stream = { MediaStream("", emptyMap()) },
                downloadTracked = { a, _ -> findCachedAttachmentFile(a, dir) ?: error("Not cached offline") },
                thumbnail = { loadOfflineCachedThumbnail(it, base, dir) }
            )
        }
    }

    val sseClient = remember(api, base, pat, user?.username) {
        if (api == null || user == null || localMode || offlineMode) null
        else SseClient(api.sseClient, base, { pat }, "umeos/${BuildConfig.VERSION_NAME}")
    }
    val sseConnected by (sseClient?.connected ?: remember { kotlinx.coroutines.flow.MutableStateFlow(false) }).collectAsState()

    fun buildListFilter(): String? {
        val parts = mutableListOf<String>()
        when (activeSpaceFilter) {
            "__personal__" -> user?.username?.let { parts += "space == null && creator == \"users/$it\"" }
            null -> Unit
            else -> parts += "space == \"${escapeCel(activeSpaceFilter!!)}\""
        }
        if (activeMentionFilter.isNotBlank()) parts += "creator == \"users/${escapeCel(activeMentionFilter)}\""
        if (activeCelFilter.isNotBlank()) parts += "(${activeCelFilter})"
        return parts.joinToString(" && ").takeIf { it.isNotBlank() }
    }

    suspend fun refreshCacheStats() {
        val allCached = cachedStore.all()
        val allOffline = offlineStore.all()
        cachedNoteCount = allCached.size
        pendingEditCount = allCached.count { it.dirty } + allOffline.size
        conflictCount = allCached.count { it.syncConflict }
        val mediaBytes = withContext(Dispatchers.IO) {
            persistentMediaDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
        }
        cacheBytes = cachedStore.sizeBytes() + mediaBytes
        hasSavedDraft = draftStore.read() != null
    }

    fun updateMemoInLists(updated: Memo) {
        memos = memos.map { if (it.name == updated.name || (updated.offlineId != null && it.offlineId == updated.offlineId)) updated else it }
        onlineSearchResults = onlineSearchResults?.let { list ->
            list.map { if (it.name == updated.name || (updated.offlineId != null && it.offlineId == updated.offlineId)) updated else it }
        }
        if (searchQuery.isNotBlank()) searchRefreshTick++
    }

    fun removeMemoFromLists(memo: Memo) {
        memos = memos.filterNot {
            (memo.name.isNotBlank() && it.name == memo.name) || (memo.offlineId != null && it.offlineId == memo.offlineId)
        }
        onlineSearchResults = onlineSearchResults?.filterNot {
            (memo.name.isNotBlank() && it.name == memo.name) || (memo.offlineId != null && it.offlineId == memo.offlineId)
        }
        if (searchQuery.isNotBlank()) searchRefreshTick++
    }

    suspend fun loadRemoteState(clientApi: MemosApi, verifiedUser: User) {
        val filter = buildListFilter()
        val remote = clientApi.list(filter = filter, state = archiveState)
        if (autoCacheAllNotes) {
            cachedStore.upsertAllFromServer(remote)
        }
        cachedStore.clearAllOfflinePins()
        val cachedList = cachedStore.all()
        memos = if (archiveState == "NORMAL" && activeSpaceFilter == null && activeCelFilter.isBlank()) {
            mergeMemos(remote, offlineStore.all(), cachedList)
        } else remote
        refreshCacheStats()
        createdAtByMemo = remote.filter { it.name.isNotBlank() && it.createTime.isNotBlank() }.associate { it.name to it.createTime }
        val statsFilter = when (activeSpaceFilter) {
            null, "__personal__" -> "parent == null"
            else -> "space == \"${escapeCel(activeSpaceFilter!!)}\" && parent == null"
        }
        tagCounts = runCatching { clientApi.getUserStats(verifiedUser.username, statsFilter).tagCounts }.getOrDefault(tagCounts)
        featureIndex.save(remote, tagCounts)

        // Hydrate user settings, spaces, saved views, notifications, instance & AI settings
        runCatching { clientApi.getUserSetting(verifiedUser.username, "GENERAL").generalSetting }
            .getOrNull()?.let { generalSetting = it }
        runCatching { clientApi.getUserSetting(verifiedUser.username, "EDITOR").editorSetting }
            .getOrNull()?.let { editorSetting = it }
        runCatching { clientApi.getUserSetting(verifiedUser.username, "TAGS").tagsSetting }
            .getOrNull()?.let { tagsSetting = it }
        runCatching { clientApi.listSpaces() }.getOrNull()?.let { spaces = it }
        runCatching { clientApi.listMemoViews(verifiedUser.username) }.getOrNull()?.let { memoViews = it }
        runCatching {
            val notifs = clientApi.listNotifications(verifiedUser.username).count { it.status == "UNREAD" }
            val invites = runCatching { clientApi.listUserSpaceInvitations(verifiedUser.username).size }.getOrDefault(0)
            notifs + invites
        }.getOrNull()?.let { unreadNotificationCount = it }
        runCatching { clientApi.instanceSetting("AI").aiSetting }.getOrNull()?.let { aiSetting = it }
        runCatching { clientApi.instanceSetting("GENERAL").generalSetting }.getOrNull()?.let { instanceGeneral = it }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { offlineStore.exportTo(context, uri) }
                    .onSuccess { Toast.makeText(context, "Offline notes exported", Toast.LENGTH_SHORT).show() }
                    .onFailure { Toast.makeText(context, "Export failed: ${it.message ?: "could not write ZIP"}", Toast.LENGTH_LONG).show() }
            }
        }
    }
    val exportServerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val clientApi = api
        val currentUser = user
        if (uri != null && clientApi != null && currentUser != null && !localMode) {
            scope.launch {
                runCatching { clientApi.exportUserMemosZip(context, currentUser.username, uri) }
                    .onSuccess { Toast.makeText(context, "Server notes exported", Toast.LENGTH_SHORT).show() }
                    .onFailure { Toast.makeText(context, "Server export failed: ${friendlyMessage(it)}", Toast.LENGTH_LONG).show() }
            }
        }
    }

    fun run(action: suspend () -> Unit) {
        scope.launch {
            busy = true; error = ""
            try { action() } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = friendlyMessage(e) } finally { busy = false }
        }
    }

    fun openEditorForMemo(memo: Memo, startEditing: Boolean) {
        if (memo.hasConflict) {
            conflictDialogMemo = memo
        }
        if (!memo.offlineOnly && memo.name.startsWith("memos/") && !localMode) {
            scope.launch {
                cachedStore.upsertFromServer(memo)
                refreshCacheStats()
            }
        }
        selected = memo
        draft = TextFieldValue(memo.content, TextRange(memo.content.length))
        draftVisibility = memo.visibility.ifBlank { generalSetting.memoVisibility.ifBlank { "PRIVATE" } }
        draftSpace = memo.space ?: activeSpaceFilter?.takeIf { it.startsWith("spaces/") }
        draftPinned = memo.pinned
        draftLocation = memo.location
        editing = startEditing
        error = ""

        val key = if (memo.name.isBlank() && memo.offlineId == null) "new" else memoKey(memo)
        val savedDraft = if (autoSaveDrafts) draftStore.read() else null
        if (savedDraft != null && savedDraft.key == key && savedDraft.content.isNotBlank() && savedDraft.content != memo.content) {
            pendingDraftPrompt = savedDraft
        }
    }

    // Handle OAuth callback redirect
    LaunchedEffect(incomingOAuthUri) {
        val uri = incomingOAuthUri ?: return@LaunchedEffect
        onConsumeOAuthUri()
        val pending = pendingOAuth ?: return@LaunchedEffect
        val code = uri.getQueryParameter("code").orEmpty()
        val state = uri.getQueryParameter("state").orEmpty()
        if (code.isBlank() || state != pending.state) {
            error = "OAuth login cancelled or state mismatch."
            pendingOAuth = null
            return@LaunchedEffect
        }
        pendingOAuth = null
        val isLink = pendingOAuthForLink
        pendingOAuthForLink = false
        run {
            val clientApi = MemosApi(pending.baseUrl, pat, authMode, BuildConfig.VERSION_NAME,
                loadRefreshCookie = { settings.refreshCookie() },
                saveRefreshCookie = { settings.saveRefreshCookie(it) })
            if (isLink && user != null) {
                clientApi.createLinkedIdentity(user!!.username, pending.idpName, code, pending.redirectUri, pending.codeVerifier)
                Toast.makeText(context, "SSO identity linked", Toast.LENGTH_SHORT).show()
            } else {
                val res = clientApi.signInSso(pending.idpName, code, pending.redirectUri, pending.codeVerifier)
                settings.save(pending.baseUrl, res.accessToken, "sso")
                rememberedPat = res.accessToken
                settings.setDeferNetworkUntilRefresh(false)
                settings.setLocalMode(false)
                base = pending.baseUrl
                pat = res.accessToken
                authMode = "sso"
                localMode = false
                user = res.user
                offlineMode = false
                loadRemoteState(clientApi, res.user)
            }
        }
    }

    // Handle incoming Share-to-Memos intent
    LaunchedEffect(incomingShare, user) {
        val share = incomingShare ?: return@LaunchedEffect
        if (user == null) return@LaunchedEffect
        onConsumeShare()
        val defaultVis = generalSetting.memoVisibility.ifBlank { "PRIVATE" }
        val newMemo = Memo(visibility = defaultVis, space = activeSpaceFilter?.takeIf { it.startsWith("spaces/") })
        openEditorForMemo(newMemo.copy(content = share.text), startEditing = true)
        if (share.uris.isNotEmpty() && !localMode && !offlineMode && api != null) {
            val items = share.uris.map { resolveUpload(context, it) }
            for (item in items) {
                val t = Transfer(item.filename, true, item.size.coerceAtLeast(0L))
                uploadTransfer = t
                try {
                    val uploaded = api.uploadAttachment(context, item, generalSetting.saveMediaMetadata) { d, tot ->
                        t.done = d; if (tot > 0) t.total = tot
                    }
                    stagedAttachments = stagedAttachments + uploaded
                    if (autoInsertMd) {
                        val uid = api.attachmentUid(uploaded)
                        val ins = "\n![](file/attachments/$uid)"
                        draft = draft.copy(text = draft.text + ins, selection = TextRange((draft.text + ins).length))
                    }
                } catch (e: Exception) {
                    Toast.makeText(context, "Shared file upload failed: ${friendlyMessage(e)}", Toast.LENGTH_LONG).show()
                } finally {
                    uploadTransfer = null
                }
            }
        }
    }

    LaunchedEffect(selected == null) {
        if (selected == null) {
            stagedAttachments = emptyList()
            parentMemo = null
            linkPreviews = emptyList()
        }
    }

    // Auto-save unsaved typing drafts cleanly
    LaunchedEffect(selected?.name, selected?.offlineId, draft.text, draftVisibility, draftSpace, draftLocation, autoSaveDrafts) {
        val cur = selected ?: return@LaunchedEffect
        if (!autoSaveDrafts) return@LaunchedEffect
        val key = if (cur.name.isBlank() && cur.offlineId == null) "new" else memoKey(cur)
        val changed = draft.text != cur.content || draftVisibility != cur.visibility || draftSpace != cur.space || draftLocation != cur.location
        if (!changed || (cur.name.isBlank() && cur.offlineId == null && draft.text.isBlank())) return@LaunchedEffect
        delay(550)
        draftStore.save(
            DraftRecord(
                key = key,
                serverName = cur.name.takeIf { it.startsWith("memos/") },
                offlineId = cur.offlineId,
                content = draft.text,
                visibility = draftVisibility,
                space = draftSpace,
                location = draftLocation,
                baseContent = cur.content
            )
        )
        hasSavedDraft = true
    }

    // Initial startup sync
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { runCatching { File(context.filesDir, "pinned_notes").deleteRecursively() } }
        val pending = offlineStore.all()
        val cached = cachedStore.all()
        refreshCacheStats()
        if (localMode) {
            memos = pending.map { it.toMemo() }
            user = User(name = "users/local", username = "Local", displayName = "On this device")
            offlineMode = true
            busy = false
        } else if (hasSavedConfig && (pending.isNotEmpty() || cached.any { it.dirty } || settings.deferNetworkUntilRefresh())) {
            memos = mergeMemos(emptyList(), pending, cached, includeCleanCached = true, archiveState = archiveState)
            user = User(username = "Offline")
            offlineMode = true
            busy = false
        } else if (hasSavedConfig && api != null) {
            try {
                val verified = api.verify()
                user = verified
                val sync = syncPending(api, offlineStore, cachedStore)
                loadRemoteState(api, verified)
                offlineMode = false
                settings.setDeferNetworkUntilRefresh(false)
                if (sync.conflicts > 0) {
                    Toast.makeText(context, "${sync.conflicts} cached note conflict(s) need review", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                if (e is MemosException && (e.httpCode == 401 || e.grpcCode == 16)) {
                    handleUnauthenticated(friendlyMessage(e))
                } else {
                    memos = mergeMemos(emptyList(), pending, cached, includeCleanCached = true, archiveState = archiveState)
                    val offlineErr = isServerOfflineFailure(e)
                    error = if (offlineErr) "" else friendlyMessage(e)
                    user = User(username = "Offline")
                    offlineMode = true
                    if (offlineErr) settings.setDeferNetworkUntilRefresh(true)
                }
            } finally {
                busy = false
            }
        }
    }

    // Re-fetch when active filter/space/archive changes while online
    LaunchedEffect(activeSpaceFilter, archiveState, activeCelFilter, activeMentionFilter) {
        val u = user ?: return@LaunchedEffect
        if (localMode) return@LaunchedEffect
        if (api == null || offlineMode) {
            memos = mergeMemos(emptyList(), offlineStore.all(), cachedStore.all(), includeCleanCached = true, archiveState = archiveState)
            return@LaunchedEffect
        }
        busy = true
        runCatching { loadRemoteState(api, u) }
            .onFailure {
                if (isServerOfflineFailure(it)) {
                    offlineMode = true
                    error = ""
                    settings.setDeferNetworkUntilRefresh(true)
                    memos = mergeMemos(emptyList(), offlineStore.all(), cachedStore.all(), includeCleanCached = true, archiveState = archiveState)
                } else {
                    error = friendlyMessage(it)
                }
            }
        busy = false
    }

    // SSE Live Stream + Polling Fallback
    LaunchedEffect(sseClient, sseEnabled, pollingFallback, user?.username, localMode, offlineMode) {
        val u = user
        if (u == null || localMode || offlineMode || api == null) return@LaunchedEffect
        if (sseEnabled && sseClient != null) {
            sseClient.start(this)
            launch {
                sseClient.events.collectLatest { ev ->
                    when (ev.type) {
                        "memo.changed" -> {
                            runCatching { loadRemoteState(api, u) }
                        }
                        "space.changed" -> {
                            runCatching {
                                spaces = api.listSpaces()
                                loadRemoteState(api, u)
                            }
                        }
                    }
                }
            }
        }
        if (pollingFallback) {
            while (true) {
                delay(30_000L)
                if (!sseEnabled || !sseConnected) {
                    runCatching { loadRemoteState(api, u) }
                }
            }
        }
    }
    DisposableEffect(sseClient) { onDispose { sseClient?.stop() } }

    // Online search debounce (re-runs on query/scope changes and searchRefreshTick)
    LaunchedEffect(searchQuery, user?.username, base, pat, localMode, offlineMode, activeSpaceFilter, archiveState, searchRefreshTick) {
        val query = searchQuery.trim()
        if (query.isBlank() || api == null || user == null || localMode || offlineMode) {
            onlineSearchResults = null
            onlineSearchError = ""
            onlineSearchBusy = false
        } else {
            delay(350)
            onlineSearchBusy = true
            onlineSearchError = ""
            try {
                val hits = api.search(query, buildListFilter(), archiveState)
                onlineSearchResults = hits
                if (autoCacheAllNotes) {
                    cachedStore.upsertAllFromServer(hits)
                    refreshCacheStats()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (searchQuery.trim() == query) {
                    onlineSearchResults = null
                    if (isServerOfflineFailure(e)) {
                        offlineMode = true
                        onlineSearchError = ""
                        memos = mergeMemos(emptyList(), offlineStore.all(), cachedStore.all(), includeCleanCached = true, archiveState = archiveState)
                        settings.setDeferNetworkUntilRefresh(true)
                    } else {
                        onlineSearchError = "Online search unavailable; showing local & cached matches. ${friendlyMessage(e)}".trim()
                    }
                }
            } finally {
                onlineSearchBusy = false
            }
        }
    }

    // Comments + Parent memo + Reactions + Link metadata for the currently selected memo
    var comments by remember { mutableStateOf<List<Memo>>(emptyList()) }
    var commentsOpen by remember { mutableStateOf(false) }
    var commentsBusy by remember { mutableStateOf(false) }
    var commentsError by remember { mutableStateOf("") }
    val commentsEnabled = selected?.let { it.name.startsWith("memos/") && !it.offlineOnly } == true && !localMode && !offlineMode

    LaunchedEffect(selected?.name) {
        comments = emptyList(); commentsOpen = false; commentsError = ""; parentMemo = null; linkPreviews = emptyList()
        val cur = selected
        if (cur != null && api != null && !localMode && !offlineMode) {
            if (cur.parent.isNotBlank()) {
                runCatching { parentMemo = api.getMemo(cur.parent) }
            }
            if (cur.name.startsWith("memos/") && !cur.offlineOnly) {
                runCatching {
                    val fresh = api.getMemo(cur.name)
                    val atts = runCatching { api.attachments(cur.name) }.getOrDefault(fresh.attachments)
                    val hydrated = fresh.copy(attachments = atts)
                    cachedStore.upsertFromServer(hydrated)
                    refreshCacheStats()
                    selected = hydrated
                }
            }
        }
    }
    LaunchedEffect(draft.text, editing, api, localMode, offlineMode) {
        if (!editing && api != null && !localMode && !offlineMode) {
            val urls = Markdown.extractPreviewUrls(draft.text)
            if (urls.isNotEmpty()) {
                runCatching { linkPreviews = api.batchGetLinkMetadata(urls) }
            } else {
                linkPreviews = emptyList()
            }
        }
    }
    LaunchedEffect(commentsOpen, selected?.name, commentsEnabled) {
        val parent = selected?.name
        if (commentsOpen && commentsEnabled && parent != null && api != null) {
            commentsBusy = true; commentsError = ""
            try {
                comments = api.comments(parent)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                commentsError = friendlyMessage(e)
            } finally {
                commentsBusy = false
            }
        }
    }

    fun flushDraftBeforeExit() {
        val cur = selected ?: return
        if (!autoSaveDrafts) return
        val key = if (cur.name.isBlank() && cur.offlineId == null) "new" else memoKey(cur)
        val changed = draft.text != cur.content || draftVisibility != cur.visibility || draftSpace != cur.space || draftLocation != cur.location
        if (changed && (draft.text.isNotBlank() || cur.content.isNotBlank())) {
            draftStore.save(
                DraftRecord(
                    key = key,
                    serverName = cur.name.takeIf { it.startsWith("memos/") },
                    offlineId = cur.offlineId,
                    content = draft.text,
                    visibility = draftVisibility,
                    space = draftSpace,
                    location = draftLocation,
                    baseContent = cur.content
                )
            )
            hasSavedDraft = true
        }
    }

    BackHandler(enabled = selected != null) {
        flushDraftBeforeExit()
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
                            user = User(name = "users/local", username = "Local", displayName = "On this device")
                            offlineMode = true
                            error = ""
                        }
                    },
                    onConnectPat = {
                        run {
                            val cleanUrl = base.trim().trimEnd('/')
                            val cleanPat = pat.trim().ifBlank { rememberedPat }
                            val clientApi = MemosApi(cleanUrl, cleanPat, "pat", BuildConfig.VERSION_NAME)
                            val verified = clientApi.verify()
                            settings.save(cleanUrl, cleanPat, "pat")
                            rememberedPat = cleanPat
                            settings.setDeferNetworkUntilRefresh(false)
                            settings.setLocalMode(false)
                            base = cleanUrl
                            pat = cleanPat
                            authMode = "pat"
                            localMode = false
                            user = verified
                            offlineMode = false
                            loadRemoteState(clientApi, verified)
                        }
                    },
                    onConnectPassword = { uname, pwd, register, disp ->
                        run {
                            val cleanUrl = base.trim().trimEnd('/')
                            val clientApi = MemosApi(
                                cleanUrl, "", "password", BuildConfig.VERSION_NAME,
                                loadRefreshCookie = { settings.refreshCookie() },
                                saveRefreshCookie = { settings.saveRefreshCookie(it) }
                            )
                            if (register) clientApi.createUser(uname, pwd, disp)
                            val res = clientApi.signInPassword(uname, pwd)
                            settings.save(cleanUrl, res.accessToken, "password")
                            rememberedPat = res.accessToken
                            settings.setDeferNetworkUntilRefresh(false)
                            settings.setLocalMode(false)
                            base = cleanUrl
                            pat = res.accessToken
                            authMode = "password"
                            localMode = false
                            user = res.user
                            offlineMode = false
                            loadRemoteState(clientApi, res.user)
                        }
                    },
                    onStartSso = { _, pending ->
                        pendingOAuthForLink = false
                        pendingOAuth = pending
                    },
                    onOpenSharedToken = { targetBase, rawToken ->
                        run {
                            val shared = MemosApi(targetBase, "", "pat", BuildConfig.VERSION_NAME).getSharedMemo(rawToken)
                            sharedMemoPreview = shared
                        }
                    }
                )
                selected != null -> MemoEditorScreen(
                    memo = selected!!,
                    draft = draft,
                    onDraft = { old, next -> draft = Fmt.autoContinue(old, next) ?: next },
                    draftVisibility = draftVisibility,
                    onDraftVisibility = { newVis ->
                        draftVisibility = newVis
                        val cur = selected
                        if (cur != null && !cur.offlineOnly && cur.name.startsWith("memos/") && api != null && !localMode && !offlineMode) {
                            scope.launch {
                                runCatching {
                                    val updated = api.update(cur.copy(visibility = newVis), listOf("visibility"))
                                    val hydrated = updated.copy(attachments = cur.attachments)
                                    cachedStore.upsertFromServer(hydrated)
                                    selected = hydrated
                                    updateMemoInLists(hydrated)
                                }.onFailure { Toast.makeText(context, friendlyMessage(it), Toast.LENGTH_LONG).show() }
                            }
                        }
                    },
                    draftSpace = draftSpace,
                    onDraftSpace = { newSpace ->
                        draftSpace = newSpace
                        if (newSpace.isNullOrBlank() && draftVisibility == "SPACE") draftVisibility = "PRIVATE"
                        val cur = selected
                        if (cur != null && !cur.offlineOnly && cur.name.startsWith("memos/") && api != null && !localMode && !offlineMode) {
                            scope.launch {
                                runCatching {
                                    val updated = api.update(cur.copy(space = newSpace, visibility = draftVisibility), listOf("space", "visibility"))
                                    val hydrated = updated.copy(attachments = cur.attachments)
                                    cachedStore.upsertFromServer(hydrated)
                                    selected = hydrated
                                    updateMemoInLists(hydrated)
                                }.onFailure { Toast.makeText(context, friendlyMessage(it), Toast.LENGTH_LONG).show() }
                            }
                        }
                    },
                    draftPinned = draftPinned,
                    onToggleDraftPin = {
                        val next = !draftPinned
                        draftPinned = next
                        val cur = selected
                        if (cur != null && !cur.offlineOnly && cur.name.startsWith("memos/") && api != null && !localMode && !offlineMode) {
                            scope.launch {
                                runCatching {
                                    val updated = api.update(cur.copy(pinned = next), listOf("pinned"))
                                    val hydrated = updated.copy(attachments = cur.attachments)
                                    cachedStore.upsertFromServer(hydrated)
                                    selected = hydrated
                                    updateMemoInLists(hydrated)
                                }.onFailure { Toast.makeText(context, friendlyMessage(it), Toast.LENGTH_LONG).show() }
                            }
                        } else if (cur != null && cur.name.startsWith("memos/") && (offlineMode || cur.fromCache)) {
                            scope.launch {
                                val toggled = cachedStore.toggleOfflinePin(cur)
                                if (toggled != null) {
                                    val m = toggled.toMemo()
                                    selected = m
                                    updateMemoInLists(m)
                                }
                            }
                        }
                    },
                    onToggleArchive = {
                        val cur = selected
                        if (cur != null && !cur.offlineOnly && cur.name.startsWith("memos/") && api != null && !localMode && !offlineMode) {
                            val nextState = if (cur.state == "ARCHIVED") "NORMAL" else "ARCHIVED"
                            scope.launch {
                                runCatching {
                                    api.update(cur.copy(state = nextState), listOf("state"))
                                    cachedStore.remove(cur.name)
                                    removeMemoFromLists(cur)
                                    selected = null
                                    user?.let { loadRemoteState(api, it) }
                                    Toast.makeText(context, if (nextState == "ARCHIVED") "Archived" else "Restored", Toast.LENGTH_SHORT).show()
                                }.onFailure { Toast.makeText(context, friendlyMessage(it), Toast.LENGTH_LONG).show() }
                            }
                        }
                    },
                    draftLocation = draftLocation,
                    onDraftLocation = { newLoc ->
                        draftLocation = newLoc
                        val cur = selected
                        if (cur != null && !cur.offlineOnly && cur.name.startsWith("memos/") && api != null && !localMode && !offlineMode) {
                            scope.launch {
                                runCatching {
                                    val updated = api.update(cur.copy(location = newLoc), listOf("location"))
                                    val hydrated = updated.copy(attachments = cur.attachments)
                                    cachedStore.upsertFromServer(hydrated)
                                    selected = hydrated
                                    updateMemoInLists(hydrated)
                                }.onFailure { Toast.makeText(context, friendlyMessage(it), Toast.LENGTH_LONG).show() }
                            }
                        }
                    },
                    spaces = spaces,
                    allMemos = memos,
                    api = api,
                    baseUrl = base,
                    currentUser = user,
                    parentMemo = parentMemo,
                    onOpenMemo = { m -> openEditorForMemo(m, startEditing = false) },
                    tagRules = tagsSetting.tags,
                    linkPreviews = linkPreviews,
                    onFilterByTag = { tag ->
                        selected = null
                        searchQuery = "#$tag"
                    },
                    onFilterByMention = { uname ->
                        selected = null
                        activeMentionFilter = uname
                    },
                    onToggleTaskLine = { lineIdx ->
                        val updatedText = Markdown.toggleTaskAtLine(draft.text, lineIdx)
                        if (updatedText != draft.text) {
                            draft = draft.copy(text = updatedText, selection = TextRange(updatedText.length.coerceAtMost(draft.selection.start)))
                            val cur = selected
                            if (cur != null && !cur.offlineOnly && cur.name.startsWith("memos/") && api != null && !localMode && !offlineMode) {
                                scope.launch {
                                    runCatching {
                                        val updated = api.update(cur.copy(content = updatedText), listOf("content"))
                                        val hydrated = updated.copy(attachments = cur.attachments)
                                        cachedStore.upsertFromServer(hydrated)
                                        selected = hydrated
                                        updateMemoInLists(hydrated)
                                    }.onFailure { Toast.makeText(context, friendlyMessage(it), Toast.LENGTH_LONG).show() }
                                }
                            }
                        }
                    },
                    onToggleReaction = { emoji ->
                        val cur = selected
                        if (cur != null && !cur.offlineOnly && cur.name.startsWith("memos/") && api != null && !localMode && !offlineMode) {
                            val myName = "users/${user?.username.orEmpty()}"
                            val existing = cur.reactions.firstOrNull { it.creator == myName && it.reactionType == emoji }
                            scope.launch {
                                runCatching {
                                    if (existing != null) api.deleteReaction(existing.name)
                                    else api.upsertReaction(cur.name, emoji)
                                    val freshReactions = api.listReactions(cur.name)
                                    val updatedCur = cur.copy(reactions = freshReactions)
                                    cachedStore.upsertFromServer(updatedCur)
                                    selected = updatedCur
                                    updateMemoInLists(updatedCur)
                                }.onFailure { Toast.makeText(context, friendlyMessage(it), Toast.LENGTH_LONG).show() }
                            }
                        }
                    },
                    onTranscribeAudio = if (aiSetting?.transcription?.providerId?.isNotBlank() == true && api != null && !localMode && !offlineMode) {
                        { audioFile -> api.transcribeAudio(audioFile) }
                    } else null,
                    editing = editing,
                    onToggle = { editing = !editing },
                    busy = busy,
                    error = error,
                    attachments = (selected?.attachments.orEmpty() + stagedAttachments).distinctBy { it.name },
                    transfer = uploadTransfer,
                    onInsertAttachmentMarkdown = { att ->
                        val uid = api?.attachmentUid(att) ?: att.name.substringAfterLast('/')
                        val md = "![](file/attachments/$uid)"
                        val pos = draft.selection.start.coerceIn(0, draft.text.length)
                        val sep = if (pos > 0 && draft.text[pos - 1] != '\n') "\n" else ""
                        val nextText = draft.text.substring(0, pos) + sep + md + "\n" + draft.text.substring(pos)
                        draft = draft.copy(text = nextText, selection = TextRange(pos + sep.length + md.length + 1))
                    },
                    onUpload = { items ->
                        if (localMode || offlineMode || api == null) {
                            Toast.makeText(context, "Attachments need a server connection.", Toast.LENGTH_LONG).show()
                        } else scope.launch {
                            for (item in items) {
                                val t = Transfer(item.filename, true, item.size.coerceAtLeast(0L))
                                uploadTransfer = t
                                try {
                                    val uploaded = api.uploadAttachment(context, item, generalSetting.saveMediaMetadata) { done, total ->
                                        t.done = done; if (total > 0) t.total = total
                                    }
                                    if (autoInsertMd) {
                                        val uid = api.attachmentUid(uploaded)
                                        val md = "![](file/attachments/$uid)"
                                        val pos = draft.selection.start.coerceIn(0, draft.text.length)
                                        val sep = if (pos > 0 && draft.text[pos - 1] != '\n') "\n" else ""
                                        val nextText = draft.text.substring(0, pos) + sep + md + "\n" + draft.text.substring(pos)
                                        draft = draft.copy(text = nextText, selection = TextRange(pos + sep.length + md.length + 1))
                                    }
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
                                    Toast.makeText(context, "Upload failed: ${friendlyMessage(e)}", Toast.LENGTH_LONG).show()
                                } finally {
                                    uploadTransfer = null
                                }
                            }
                        }
                    },
                    onRenameAttachment = { att, newName ->
                        if (localMode || offlineMode || api == null) {
                            Toast.makeText(context, "Renaming attachments needs a server connection.", Toast.LENGTH_LONG).show()
                        } else scope.launch {
                            try {
                                val updated = api.renameAttachment(att, newName)
                                val renamed = att.copy(filename = updated.filename.ifBlank { newName })
                                val swap: (Attachment) -> Attachment = { if (it.name == att.name) renamed else it }
                                api.forgetCached(listOf(att), persistentMediaDir)
                                selected = selected?.let { it.copy(attachments = it.attachments.map(swap)) }
                                memos = memos.map { m -> if (m.attachments.any { it.name == att.name }) m.copy(attachments = m.attachments.map(swap)) else m }
                                stagedAttachments = stagedAttachments.map(swap)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Toast.makeText(context, "Rename failed: ${friendlyMessage(e)}", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    onDeleteAttachments = { doomed ->
                        if (localMode || offlineMode || api == null) {
                            Toast.makeText(context, "Deleting attachments needs a server connection.", Toast.LENGTH_LONG).show()
                        } else scope.launch {
                            try {
                                api.deleteAttachments(doomed.map { it.name })
                                val gone = doomed.map { it.name }.toSet()
                                api.forgetCached(doomed, persistentMediaDir)
                                selected = selected?.let { it.copy(attachments = it.attachments.filter { a -> a.name !in gone }) }
                                memos = memos.map { m -> if (m.attachments.any { it.name in gone }) m.copy(attachments = m.attachments.filter { a -> a.name !in gone }) else m }
                                stagedAttachments = stagedAttachments.filter { it.name !in gone }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Toast.makeText(context, "Delete failed: ${friendlyMessage(e)}", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    onDownloadAttachments = { items ->
                        scope.launch {
                            var savedCount = 0
                            var lastErr = ""
                            for (att in items) {
                                runCatching {
                                    val file = mediaLoader.download(att)
                                    val mime = att.type.ifBlank { "application/octet-stream" }
                                    val ok = withContext(Dispatchers.IO) { saveToDownloads(context, file, att.filename.ifBlank { "attachment" }, mime) }
                                    if (ok) savedCount++
                                }.onFailure { lastErr = friendlyMessage(it) }
                            }
                            val msg = when {
                                savedCount > 0 && lastErr.isBlank() -> "Downloaded $savedCount file(s) to Downloads/umeos"
                                savedCount > 0 -> "Downloaded $savedCount/${items.size} file(s) ($lastErr)"
                                else -> "Download failed: $lastErr"
                            }
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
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
                            if (parent != null && api != null) scope.launch {
                                commentsBusy = true; commentsError = ""
                                try {
                                    val created = api.addComment(parent.name, text, parent.visibility, parent.space)
                                    comments = comments + created
                                    onDone()
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    commentsError = friendlyMessage(e)
                                } finally {
                                    commentsBusy = false
                                }
                            }
                        },
                        onDelete = { comment ->
                            val before = comments
                            comments = comments.filter { it.name != comment.name }
                            commentsError = ""
                            if (api != null) scope.launch {
                                try {
                                    api.deleteMemo(comment.name)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    comments = before
                                    commentsError = friendlyMessage(e)
                                }
                            }
                        }
                    ),
                    media = mediaLoader,
                    mediaCacheDir = persistentMediaDir,
                    isOfflineMedia = offlineMode || localMode || api == null,
                    onBack = { flushDraftBeforeExit(); selected = null; error = "" },
                    onSave = {
                        run {
                            draftStore.clear()
                            hasSavedDraft = false
                            val current = selected
                            val existingPending = current?.offlineId?.let { offlineStore.find(it) }
                            val targetName = existingPending?.targetName
                                ?: current?.takeIf { it.name.startsWith("memos/") }?.name
                            val neverSync = existingPending?.neverSync == true || current?.neverSync == true ||
                                draft.text.toByteArray(Charsets.UTF_8).size >= MAX_REMOTE_NOTE_BYTES
                            if (localMode || offlineMode || api == null) {
                                if (!localMode && targetName != null && targetName.startsWith("memos/") && current != null) {
                                    // Existing cached server memo edited while offline: save back into CachedMemoStore under the same server ID!
                                    val rec = cachedStore.saveOfflineEdit(current, draft.text, draftVisibility, draftSpace, draftLocation)
                                    val edited = rec.toMemo()
                                    memos = mergeMemos(
                                        memos.filterNot { it.name == targetName },
                                        offlineStore.all(),
                                        cachedStore.all(),
                                        includeCleanCached = true,
                                        archiveState = archiveState
                                    )
                                    updateMemoInLists(edited)
                                    refreshCacheStats()
                                    selected = null
                                    error = if (neverSync) "Saved in cache (9 KiB+ notes stay on this device)."
                                    else "Edited offline. Will sync to server ID when back online."
                                } else {
                                    offlineStore.put(
                                        draft.text, targetName, current?.offlineId, neverSync = neverSync,
                                        createdAt = existingPending?.createdAt ?: current?.createTime.orEmpty(),
                                        visibility = draftVisibility, space = draftSpace,
                                        pinned = if (localMode) draftPinned else false
                                    )
                                    val allOff = offlineStore.all()
                                    memos = if (localMode) allOff.map { it.toMemo() }
                                    else mergeMemos(memos, allOff, cachedStore.all(), includeCleanCached = offlineMode, archiveState = archiveState)
                                    refreshCacheStats()
                                    selected = null
                                    error = when {
                                        neverSync -> "Saved locally. This note is 9 KiB or larger and will never be sent to the server."
                                        localMode -> "Saved on this device."
                                        else -> "Saved locally. Tap Refresh when the server is online to sync notes up to 9 KiB."
                                    }
                                }
                            } else if (neverSync) {
                                offlineStore.put(
                                    draft.text, targetName, current?.offlineId, neverSync = true,
                                    createdAt = existingPending?.createdAt ?: current?.createTime.orEmpty(),
                                    visibility = draftVisibility, space = draftSpace
                                )
                                memos = mergeMemos(memos, offlineStore.all(), cachedStore.all(), includeCleanCached = offlineMode, archiveState = archiveState)
                                refreshCacheStats()
                                selected = null
                                error = "Saved locally. This note is 9 KiB or larger and will never be sent to the server."
                            } else {
                                val localId = current?.offlineId ?: if (targetName == null) offlineStore.put(draft.text, null, visibility = draftVisibility, space = draftSpace).id else null
                                val staged = offlineStore.put(
                                    draft.text, targetName, localId,
                                    createdAt = existingPending?.createdAt ?: current?.createTime.orEmpty(),
                                    visibility = draftVisibility, space = draftSpace
                                )
                                var saveFailure: Exception? = null
                                var savedRemote: Memo? = null
                                var linkedAttachments: List<Attachment>? = null
                                try {
                                    if (targetName == null) {
                                        savedRemote = api.create(
                                            content = draft.text,
                                            visibility = draftVisibility,
                                            space = draftSpace,
                                            location = draftLocation,
                                            attachments = stagedAttachments,
                                            memoId = localId,
                                            pinned = draftPinned
                                        )
                                        linkedAttachments = stagedAttachments.ifEmpty { null }
                                    } else {
                                        val mask = mutableListOf("content", "visibility", "pinned", "location", "space")
                                        savedRemote = api.update(
                                            Memo(
                                                name = targetName,
                                                content = draft.text,
                                                visibility = draftVisibility,
                                                space = draftSpace,
                                                pinned = draftPinned,
                                                location = draftLocation
                                            ),
                                            mask
                                        )
                                        if (stagedAttachments.isNotEmpty()) {
                                            val existing = runCatching { api.attachments(targetName) }.getOrDefault(current?.attachments.orEmpty())
                                            val all = (existing + stagedAttachments).distinctBy { it.name }
                                            api.setAttachments(targetName, all.map { it.name })
                                            linkedAttachments = all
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
                                    offlineMode = isServerOfflineFailure(saveFailure)
                                    if (offlineMode) settings.setDeferNetworkUntilRefresh(true)
                                    memos = mergeMemos(
                                        if (offlineMode) emptyList() else memos,
                                        offlineStore.all(),
                                        cachedStore.all(),
                                        includeCleanCached = offlineMode,
                                        archiveState = archiveState
                                    )
                                    refreshCacheStats()
                                    error = if (offlineMode) "" else {
                                        "The server rejected the save; the note is retained locally. Tap Refresh to retry. (${friendlyMessage(saveFailure)})"
                                    }
                                } else if (savedRemote != null) {
                                    val savedMemo = savedRemote.copy(
                                        attachments = linkedAttachments ?: current?.attachments.orEmpty(),
                                        offlineId = null, offlineOnly = false, neverSync = false,
                                        fromCache = true
                                    )
                                    cachedStore.replaceResolved(savedMemo)
                                    val updatedList = listOf(savedMemo) + memos.filterNot { it.name == savedMemo.name }
                                    memos = updatedList
                                    updateMemoInLists(savedMemo)
                                    val updatedCreated = savedMemo.createTime.ifBlank { Instant.now().toString() }
                                    createdAtByMemo = createdAtByMemo + (savedMemo.name to updatedCreated)
                                    user?.let { u ->
                                        tagCounts = runCatching { api.tagCounts(u.username) }.getOrDefault(tagCounts)
                                    }
                                    featureIndex.save(memos.filterNot { it.offlineOnly }, tagCounts)
                                    refreshCacheStats()
                                    error = ""
                                }
                            }
                        }
                    }
                )
                else -> MemoListScreen(
                    user = user!!,
                    baseUrl = base,
                    api = api,
                    media = mediaLoader,
                    localMode = localMode,
                    memos = memos,
                    generalSetting = generalSetting,
                    editorSetting = editorSetting,
                    tagsSetting = tagsSetting,
                    spaces = spaces,
                    memoViews = memoViews,
                    unreadNotificationCount = unreadNotificationCount,
                    weekStartDayOffset = instanceGeneral?.weekStartDayOffset ?: 0,
                    activeSpaceFilter = activeSpaceFilter,
                    onSpaceFilterChange = { activeSpaceFilter = it },
                    archiveState = archiveState,
                    onArchiveStateChange = { archiveState = it },
                    activeCelFilter = activeCelFilter,
                    activeViewTitle = activeViewTitle,
                    activeMentionFilter = activeMentionFilter,
                    onClearMentionFilter = { activeMentionFilter = "" },
                    onApplyCelFilter = { cel, title -> activeCelFilter = cel; activeViewTitle = title },
                    onSaveAsView = { title, cel, emoji ->
                        if (api != null && user != null) scope.launch {
                            runCatching {
                                val created = api.createMemoView(user!!.username, title, cel, emoji.ifBlank { null })
                                memoViews = memoViews + created
                                Toast.makeText(context, "Saved view \"$title\"", Toast.LENGTH_SHORT).show()
                            }.onFailure { Toast.makeText(context, friendlyMessage(it), Toast.LENGTH_LONG).show() }
                        }
                    },
                    sseEnabled = sseEnabled,
                    sseConnected = sseConnected,
                    pollingFallback = pollingFallback,
                    autoInsertAttachmentMd = autoInsertMd,
                    autoCacheAllNotes = autoCacheAllNotes,
                    autoSaveDrafts = autoSaveDrafts,
                    cachedNoteCount = cachedNoteCount,
                    pendingEditCount = pendingEditCount,
                    conflictCount = conflictCount,
                    cacheBytes = cacheBytes,
                    hasSavedDraft = hasSavedDraft,
                    onToggleSse = { enabled -> sseEnabled = enabled; settings.setSseEnabled(enabled) },
                    onTogglePolling = { enabled -> pollingFallback = enabled; settings.setPollingFallback(enabled) },
                    onToggleAutoInsertMd = { enabled -> autoInsertMd = enabled; settings.setAutoInsertAttachmentMarkdown(enabled) },
                    onToggleAutoCacheAllNotes = { enabled -> autoCacheAllNotes = enabled; settings.setAutoCacheAllNotes(enabled) },
                    onToggleAutoSaveDrafts = { enabled -> autoSaveDrafts = enabled; settings.setAutoSaveDrafts(enabled) },
                    onClearUnmodifiedCache = {
                        scope.launch {
                            cachedStore.clearUnmodified()
                            withContext(Dispatchers.IO) {
                                persistentMediaDir.listFiles()?.forEach { it.delete() }
                            }
                            ThumbnailCache.clear()
                            refreshCacheStats()
                            if (offlineMode && !localMode) {
                                memos = mergeMemos(emptyList(), offlineStore.all(), cachedStore.all(), includeCleanCached = true, archiveState = archiveState)
                            }
                            Toast.makeText(context, "Unmodified cache cleared", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onDiscardSavedDraft = {
                        draftStore.clear()
                        hasSavedDraft = false
                        pendingDraftPrompt = null
                        Toast.makeText(context, "Saved draft discarded", Toast.LENGTH_SHORT).show()
                    },
                    onUserUpdated = { user = it },
                    onGeneralSettingUpdated = { generalSetting = it },
                    onEditorSettingUpdated = { editorSetting = it },
                    onTagsSettingUpdated = { tagsSetting = it },
                    onSpacesUpdated = { spaces = it },
                    onViewsUpdated = { memoViews = it },
                    onStartLinkSso = { _, pending ->
                        pendingOAuthForLink = true
                        pendingOAuth = pending
                    },
                    onOpenMemoName = { memoName ->
                        if (api != null && !offlineMode && !localMode) run {
                            val m = api.getMemo(memoName)
                            val atts = runCatching { api.attachments(memoName) }.getOrDefault(m.attachments)
                            openEditorForMemo(m.copy(attachments = atts), startEditing = false)
                        } else {
                            scope.launch {
                                val cached = cachedStore.find(memoName)?.toMemo()
                                if (cached != null) openEditorForMemo(cached, startEditing = false)
                                else Toast.makeText(context, "Memo not in offline cache", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    onOpenSharedToken = { rawToken ->
                        if (api != null) run {
                            sharedMemoPreview = api.getSharedMemo(rawToken)
                        }
                    },
                    onTogglePin = { memo ->
                        scope.launch {
                            if (!memo.offlineOnly && memo.name.startsWith("memos/") && api != null && !localMode && !offlineMode) {
                                runCatching {
                                    val updated = api.update(memo.copy(pinned = !memo.pinned), listOf("pinned"))
                                    val hydrated = updated.copy(attachments = memo.attachments)
                                    cachedStore.upsertFromServer(hydrated)
                                    updateMemoInLists(hydrated)
                                }.onFailure { Toast.makeText(context, "Pin failed: ${friendlyMessage(it)}", Toast.LENGTH_LONG).show() }
                            } else if (memo.name.startsWith("memos/") && !localMode) {
                                val toggled = cachedStore.toggleOfflinePin(memo)
                                if (toggled != null) {
                                    updateMemoInLists(toggled.toMemo())
                                }
                            } else if (localMode && memo.offlineId != null) {
                                val existing = offlineStore.find(memo.offlineId)
                                if (existing != null) {
                                    val savedRec = offlineStore.put(
                                        existing.content, existing.targetName, existing.id,
                                        existing.neverSync, existing.createdAt, existing.visibility, existing.space,
                                        pinned = !existing.pinned
                                    )
                                    updateMemoInLists(savedRec.toMemo())
                                }
                            }
                        }
                    },
                    onToggleArchive = { memo ->
                        if (!memo.offlineOnly && memo.name.startsWith("memos/") && api != null && !localMode && !offlineMode) {
                            val nextState = if (memo.state == "ARCHIVED") "NORMAL" else "ARCHIVED"
                            run {
                                api.update(memo.copy(state = nextState), listOf("state"))
                                cachedStore.remove(memo.name)
                                removeMemoFromLists(memo)
                                user?.let { loadRemoteState(api, it) }
                            }
                        }
                    },
                    onTheme = { palette ->
                        G.palette = palette
                        context.getSharedPreferences("umeos_ui", Context.MODE_PRIVATE).edit().putString("theme", palette.id).apply()
                    },
                    busy = busy,
                    error = error,
                    searchQuery = searchQuery,
                    onlineSearchResults = onlineSearchResults,
                    onlineSearchBusy = onlineSearchBusy,
                    onlineSearchError = onlineSearchError,
                    onSearchQuery = { searchQuery = it },
                    tagCounts = tagCounts,
                    createdAtByMemo = createdAtByMemo,
                    onExport = { exportLauncher.launch("umeos-offline-notes.zip") },
                    onExportServer = { exportServerLauncher.launch("umeos-server-notes.zip") },
                    onNew = {
                        val defaultVis = generalSetting.memoVisibility.ifBlank { "PRIVATE" }
                        val defaultSpace = activeSpaceFilter?.takeIf { it.startsWith("spaces/") }
                        openEditorForMemo(Memo(visibility = defaultVis, space = defaultSpace), startEditing = true)
                    },
                    onOpen = { memo -> openEditorForMemo(memo, startEditing = false) },
                    offlineMode = offlineMode,
                    onRefresh = {
                        if (localMode) {
                            run { memos = offlineStore.all().map { it.toMemo() }; offlineMode = true }
                        } else if (api != null) run {
                            try {
                                val verified = api.verify()
                                user = verified
                                val sync = syncPending(api, offlineStore, cachedStore)
                                loadRemoteState(api, verified)
                                if (searchQuery.isNotBlank()) searchRefreshTick++
                                offlineMode = false
                                settings.setDeferNetworkUntilRefresh(false)
                                if (sync.conflicts > 0) {
                                    Toast.makeText(context, "${sync.conflicts} conflict(s) detected on cached edits", Toast.LENGTH_LONG).show()
                                }
                            } catch (e: Exception) {
                                offlineMode = isServerOfflineFailure(e)
                                if (offlineMode) {
                                    settings.setDeferNetworkUntilRefresh(true)
                                    memos = mergeMemos(emptyList(), offlineStore.all(), cachedStore.all(), includeCleanCached = true, archiveState = archiveState)
                                    error = ""
                                } else {
                                    throw e
                                }
                            }
                        }
                    },
                    onDelete = { memo ->
                        run {
                            if (localMode && memo.offlineId != null) {
                                offlineStore.remove(memo.offlineId)
                                memos = offlineStore.all().map { it.toMemo() }
                                removeMemoFromLists(memo)
                            } else if (memo.offlineId != null) {
                                val pending = offlineStore.find(memo.offlineId)
                                if (pending?.neverSync == true) {
                                    offlineStore.remove(memo.offlineId)
                                    removeMemoFromLists(memo)
                                } else if (pending?.targetName != null && api != null && !offlineMode) {
                                    api.deleteMemo(pending.targetName)
                                    offlineStore.remove(memo.offlineId)
                                    cachedStore.remove(pending.targetName)
                                    removeMemoFromLists(memo)
                                    user?.let { loadRemoteState(api, it) }
                                } else {
                                    offlineStore.remove(memo.offlineId)
                                    removeMemoFromLists(memo)
                                }
                            } else if (api != null && !offlineMode && memo.name.startsWith("memos/")) {
                                api.deleteMemo(memo.name)
                                cachedStore.remove(memo.name)
                                removeMemoFromLists(memo)
                                user?.let { loadRemoteState(api, it) }
                            } else if (memo.name.startsWith("memos/")) {
                                cachedStore.remove(memo.name)
                                removeMemoFromLists(memo)
                            }
                            refreshCacheStats()
                        }
                    },
                    onSignOut = { revokePatName ->
                        scope.launch {
                            if (!localMode && !offlineMode && api != null) {
                                if (!revokePatName.isNullOrBlank()) {
                                    runCatching { api.deletePersonalAccessToken(revokePatName) }
                                }
                                if (authMode != "pat") {
                                    runCatching { api.signOutServer() }
                                }
                            }
                            settings.clear()
                            ThumbnailCache.clear()
                            user = null
                            memos = emptyList()
                            searchQuery = ""
                            pat = ""
                            rememberedPat = ""
                            offlineMode = false
                            activeCelFilter = ""
                            activeViewTitle = ""
                            activeSpaceFilter = null
                            archiveState = "NORMAL"
                        }
                    },
                    onReturnToSignIn = {
                        settings.setLocalMode(false)
                        localMode = false
                        pat = ""
                        user = null
                        error = ""
                    }
                )
            }
        }
    }

    pendingDraftPrompt?.let { dr ->
        GlassDialog(onDismissRequest = { pendingDraftPrompt = null }) {
            Text("Restore unsaved draft?", color = G.yellow, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(dr.content.take(160), color = G.fg4, fontSize = 12.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                GlassPillButton("Discard", {
                    draftStore.clear()
                    hasSavedDraft = false
                    pendingDraftPrompt = null
                }, color = G.red)
                GlassPillButton("Restore", {
                    draft = TextFieldValue(dr.content, TextRange(dr.content.length))
                    draftVisibility = dr.visibility
                    draftSpace = dr.space
                    draftLocation = dr.location
                    editing = true
                    pendingDraftPrompt = null
                }, color = G.yellow)
            }
        }
    }

    conflictDialogMemo?.let { cm ->
        val serverTxt = cm.conflictServerContent.orEmpty()
        GlassDialog(onDismissRequest = { conflictDialogMemo = null }) {
            Text("Sync conflict detected", color = G.red, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text("This note was edited on the server while you edited it offline.", color = G.fg4, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Text("Your offline version:", color = G.yellow, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Text(cm.content.take(180), color = G.fg, fontSize = 12.sp, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().glass(Glass.small).padding(8.dp))
            Spacer(Modifier.height(6.dp))
            Text("Latest server version:", color = G.aqua, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Text(serverTxt.take(180), color = G.fg, fontSize = 12.sp, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().glass(Glass.small).padding(8.dp))
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                GlassPillButton("Keep my offline edit", {
                    val target = cm
                    conflictDialogMemo = null
                    if (api != null) scope.launch {
                        runCatching {
                            val updated = api.update(target.copy(content = target.content), listOf("content"))
                            cachedStore.replaceResolved(updated)
                            selected = null
                            user?.let { loadRemoteState(api, it) }
                            Toast.makeText(context, "Kept your edit", Toast.LENGTH_SHORT).show()
                        }.onFailure { Toast.makeText(context, friendlyMessage(it), Toast.LENGTH_LONG).show() }
                    }
                }, color = G.yellow, modifier = Modifier.fillMaxWidth())
                GlassPillButton("Keep server version", {
                    val target = cm
                    conflictDialogMemo = null
                    if (api != null) scope.launch {
                        runCatching {
                            val fresh = api.getMemo(target.name)
                            cachedStore.replaceResolved(fresh)
                            if (selected?.name == target.name) {
                                selected = fresh
                                draft = TextFieldValue(fresh.content, TextRange(fresh.content.length))
                            }
                            user?.let { loadRemoteState(api, it) }
                            Toast.makeText(context, "Restored server version", Toast.LENGTH_SHORT).show()
                        }.onFailure { Toast.makeText(context, friendlyMessage(it), Toast.LENGTH_LONG).show() }
                    }
                }, color = G.aqua, modifier = Modifier.fillMaxWidth())
                GlassPillButton("Keep both (save mine as new note)", {
                    val target = cm
                    conflictDialogMemo = null
                    if (api != null) scope.launch {
                        runCatching {
                            api.create(content = target.content, visibility = target.visibility, space = target.space, location = target.location)
                            val fresh = api.getMemo(target.name)
                            cachedStore.replaceResolved(fresh)
                            selected = null
                            user?.let { loadRemoteState(api, it) }
                            Toast.makeText(context, "Saved both versions", Toast.LENGTH_SHORT).show()
                        }.onFailure { Toast.makeText(context, friendlyMessage(it), Toast.LENGTH_LONG).show() }
                    }
                }, color = G.green, modifier = Modifier.fillMaxWidth())
            }
        }
    }

    sharedMemoPreview?.let { shared ->
        val blocks = remember(shared.content) { Markdown.parse(shared.content) }
        val listState = rememberLazyListState()
        GlassDialog(onDismissRequest = { sharedMemoPreview = null }) {
            Text("Shared memo", color = G.yellow, style = MaterialTheme.typography.titleMedium)
            Text("${shared.visibility} · ${shared.createTime.take(10)}", color = G.gray, fontSize = 11.sp)
            Spacer(Modifier.height(8.dp))
            Box(Modifier.heightIn(min = 120.dp, max = 420.dp).fillMaxWidth().glass(Glass.small)) {
                MarkdownPreview(blocks, listState)
            }
            Spacer(Modifier.height(10.dp))
            GlassPillButton("Close", { sharedMemoPreview = null }, color = G.yellow, modifier = Modifier.align(Alignment.End))
        }
    }
}

@Composable
private fun MemoListScreen(
    user: User,
    baseUrl: String,
    api: MemosApi?,
    media: MediaLoader?,
    localMode: Boolean,
    memos: List<Memo>,
    generalSetting: GeneralUserSetting,
    editorSetting: EditorUserSetting,
    tagsSetting: TagsSetting,
    spaces: List<Space>,
    memoViews: List<MemoView>,
    unreadNotificationCount: Int,
    weekStartDayOffset: Int,
    activeSpaceFilter: String?,
    onSpaceFilterChange: (String?) -> Unit,
    archiveState: String,
    onArchiveStateChange: (String) -> Unit,
    activeCelFilter: String,
    activeViewTitle: String,
    activeMentionFilter: String,
    onClearMentionFilter: () -> Unit,
    onApplyCelFilter: (String, String) -> Unit,
    onSaveAsView: (String, String, String) -> Unit,
    sseEnabled: Boolean,
    sseConnected: Boolean,
    pollingFallback: Boolean,
    autoInsertAttachmentMd: Boolean,
    autoCacheAllNotes: Boolean,
    autoSaveDrafts: Boolean,
    cachedNoteCount: Int,
    pendingEditCount: Int,
    conflictCount: Int,
    cacheBytes: Long,
    hasSavedDraft: Boolean,
    onToggleSse: (Boolean) -> Unit,
    onTogglePolling: (Boolean) -> Unit,
    onToggleAutoInsertMd: (Boolean) -> Unit,
    onToggleAutoCacheAllNotes: (Boolean) -> Unit,
    onToggleAutoSaveDrafts: (Boolean) -> Unit,
    onClearUnmodifiedCache: () -> Unit,
    onDiscardSavedDraft: () -> Unit,
    onUserUpdated: (User) -> Unit,
    onGeneralSettingUpdated: (GeneralUserSetting) -> Unit,
    onEditorSettingUpdated: (EditorUserSetting) -> Unit,
    onTagsSettingUpdated: (TagsSetting) -> Unit,
    onSpacesUpdated: (List<Space>) -> Unit,
    onViewsUpdated: (List<MemoView>) -> Unit,
    onStartLinkSso: (IdentityProvider, PendingOAuthState) -> Unit,
    onOpenMemoName: (String) -> Unit,
    onOpenSharedToken: (String) -> Unit,
    onTogglePin: (Memo) -> Unit,
    onToggleArchive: (Memo) -> Unit,
    onTheme: (Palette) -> Unit,
    busy: Boolean,
    error: String,
    offlineMode: Boolean,
    searchQuery: String,
    onlineSearchResults: List<Memo>?,
    onlineSearchBusy: Boolean,
    onlineSearchError: String,
    onExport: () -> Unit,
    onExportServer: () -> Unit = {},
    onSearchQuery: (String) -> Unit,
    tagCounts: Map<String, Int>,
    createdAtByMemo: Map<String, String>,
    onNew: () -> Unit,
    onOpen: (Memo) -> Unit,
    onRefresh: () -> Unit,
    onDelete: (Memo) -> Unit,
    onSignOut: (String?) -> Unit,
    onReturnToSignIn: () -> Unit
) {
    var deleteTarget by remember { mutableStateOf<Memo?>(null) }
    var memoMenuTarget by remember { mutableStateOf<Memo?>(null) }
    var shareTarget by remember { mutableStateOf<Memo?>(null) }
    var filterDialogOpen by remember { mutableStateOf(false) }
    var settingsSheetOpen by remember { mutableStateOf(false) }
    var settingsInitialSection by remember { mutableStateOf<String?>(null) }
    var searchOpen by remember { mutableStateOf(searchQuery.isNotBlank()) }
    var selectedDate by remember { mutableStateOf<LocalDate?>(null) }
    var displayedMonth by remember { mutableStateOf(YearMonth.now()) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val listState = rememberLazyListState()
    val searchFocusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val searchScope = rememberCoroutineScope()

    val tagSearchRegex = remember(searchQuery) {
        val tag = searchQuery.trim().takeIf { it.startsWith('#') }?.drop(1)?.trim()
        if (!tag.isNullOrBlank()) Regex("(?<![\\w])#${Regex.escape(tag)}(?![\\w])", RegexOption.IGNORE_CASE) else null
    }
    val filteredMemos = remember(memos, searchQuery, tagSearchRegex, onlineSearchResults, selectedDate, createdAtByMemo) {
        val query = searchQuery.trim()
        val dirtyMemos = memos.filter { it.offlineOnly }
        val candidates = (dirtyMemos + onlineSearchResults.orEmpty() + memos).distinctBy {
            if (it.offlineOnly && it.name.startsWith("memos/")) it.name else it.offlineId ?: it.name
        }
        candidates.filter { memo ->
            val matchesText = if (query.isEmpty()) true else {
                val tag = query.takeIf { it.startsWith('#') }?.drop(1)?.trim()
                if (!tag.isNullOrBlank() && tagSearchRegex != null) {
                    tagSearchRegex.containsMatchIn(memo.content) ||
                        memo.tags.any { it.equals(tag, ignoreCase = true) || it.startsWith("$tag/", ignoreCase = true) }
                } else memo.content.contains(query, ignoreCase = true) || memo.snippet.contains(query, ignoreCase = true)
            }
            val matchesDate = selectedDate == null || memoCreationDate(memo, createdAtByMemo) == selectedDate
            matchesText && matchesDate
        }.sortedByDescending { it.pinned }
    }

    val datesWithMemos = remember(memos, createdAtByMemo) {
        (createdAtByMemo.values.mapNotNull { raw -> memoCreationDate(Memo(createTime = raw)) } +
            memos.mapNotNull { memoCreationDate(it, createdAtByMemo) }).toSet()
    }
    val sidebarTags = remember(tagCounts, memos) {
        val merged = tagCounts.toMutableMap()
        memos.filter { it.offlineOnly }.forEach { memo ->
            extractInlineTags(memo.content).forEach { tag -> merged[tag] = (merged[tag] ?: 0) + 1 }
        }
        merged
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier.width(292.dp),
                drawerContainerColor = Color.Transparent,
                drawerContentColor = G.fg,
                drawerShape = androidx.compose.ui.graphics.RectangleShape,
                drawerTonalElevation = 0.dp,
                windowInsets = WindowInsets(0, 0, 0, 0)
            ) {
                Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(10.dp)) {
                    CalendarTagSidebar(
                        user = user,
                        baseUrl = baseUrl,
                        api = api,
                        media = media,
                        localMode = localMode,
                        offlineMode = offlineMode,
                        month = displayedMonth,
                        onMonthChange = { displayedMonth = it },
                        selectedDate = selectedDate,
                        datesWithMemos = datesWithMemos,
                        tags = sidebarTags,
                        tagRules = tagsSetting.tags,
                        spaces = spaces,
                        activeSpaceFilter = activeSpaceFilter,
                        onSelectSpace = { sp -> onSpaceFilterChange(sp); searchScope.launch { drawerState.close() } },
                        archiveState = archiveState,
                        onSelectArchive = { st -> onArchiveStateChange(st); searchScope.launch { drawerState.close() } },
                        memoViews = memoViews,
                        activeCelFilter = activeCelFilter,
                        onApplyView = { view -> onApplyCelFilter(view.filter, view.title); searchScope.launch { drawerState.close() } },
                        onDateClick = { date -> selectedDate = date; onSearchQuery(""); searchScope.launch { drawerState.close() } },
                        onTagClick = { tag -> selectedDate = null; onSearchQuery("#$tag"); searchOpen = true; searchScope.launch { drawerState.close() } },
                        generalSetting = generalSetting,
                        editorSetting = editorSetting,
                        tagsSetting = tagsSetting,
                        unreadNotificationCount = unreadNotificationCount,
                        weekStartDayOffset = weekStartDayOffset,
                        sseEnabled = sseEnabled,
                        sseConnected = sseConnected,
                        pollingFallback = pollingFallback,
                        autoInsertAttachmentMd = autoInsertAttachmentMd,
                        autoCacheAllNotes = autoCacheAllNotes,
                        autoSaveDrafts = autoSaveDrafts,
                        cachedNoteCount = cachedNoteCount,
                        pendingEditCount = pendingEditCount,
                        conflictCount = conflictCount,
                        cacheBytes = cacheBytes,
                        hasSavedDraft = hasSavedDraft,
                        onTheme = onTheme,
                        onUserUpdated = onUserUpdated,
                        onGeneralSettingUpdated = onGeneralSettingUpdated,
                        onEditorSettingUpdated = onEditorSettingUpdated,
                        onTagsSettingUpdated = onTagsSettingUpdated,
                        onSpacesUpdated = onSpacesUpdated,
                        onViewsUpdated = onViewsUpdated,
                        onOpenMemoName = { name -> onOpenMemoName(name); searchScope.launch { drawerState.close() } },
                        onOpenSharedToken = { tok -> onOpenSharedToken(tok); searchScope.launch { drawerState.close() } },
                        onExportOffline = onExport,
                        onExportServer = onExportServer,
                        onRefreshAll = onRefresh,
                        onToggleSse = onToggleSse,
                        onTogglePolling = onTogglePolling,
                        onToggleAutoInsertMd = onToggleAutoInsertMd,
                        onToggleAutoCacheAllNotes = onToggleAutoCacheAllNotes,
                        onToggleAutoSaveDrafts = onToggleAutoSaveDrafts,
                        onClearUnmodifiedCache = onClearUnmodifiedCache,
                        onDiscardSavedDraft = onDiscardSavedDraft,
                        onStartLinkSso = onStartLinkSso,
                        onSignOut = onSignOut,
                        drawerClosed = drawerState.isClosed,
                        onOpenSettingsSheet = {
                            searchScope.launch { drawerState.close() }
                            settingsInitialSection = null
                            settingsSheetOpen = true
                        }
                    )
                }
            }
        }
    ) {
        Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f).clickable { searchScope.launch { drawerState.open() } }) {
                        val scopeLabel = buildList {
                            if (archiveState == "ARCHIVED") add("Archived")
                            when (activeSpaceFilter) {
                                "__personal__" -> add("Personal")
                                null -> Unit
                                else -> add(spaces.firstOrNull { it.name == activeSpaceFilter }?.title ?: activeSpaceFilter.removePrefix("spaces/"))
                            }
                            if (activeViewTitle.isNotBlank()) add(activeViewTitle)
                        }.joinToString(" · ")
                        Text(
                            if (scopeLabel.isBlank()) "umeos" else scopeLabel,
                            fontSize = 32.sp,
                            lineHeight = 36.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.5).sp,
                            color = G.palette.titleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(user.displayName.ifBlank { user.username }, color = G.fg4, fontSize = 13.sp)
                            if (!localMode && !offlineMode && sseEnabled) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(if (sseConnected) G.green else G.gray))
                            }
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (localMode || offlineMode) {
                            GlassPillButton("Sign in", onReturnToSignIn, color = G.yellow, height = 36.dp)
                        } else {
                            LiquidCircleButton(
                                icon = Icons.Rounded.Notifications,
                                contentDescription = "Notifications & settings",
                                onClick = {
                                    settingsInitialSection = if (unreadNotificationCount > 0) "notifs" else null
                                    settingsSheetOpen = true
                                },
                                badgeCount = unreadNotificationCount,
                                badgeAnchorBg = G.bg0H
                            )
                        }
                        LiquidCircleButton(
                            icon = Icons.Rounded.Refresh,
                            contentDescription = "Refresh",
                            onClick = onRefresh,
                            enabled = !busy,
                            iconTint = if (busy) G.gray else G.fg
                        )
                        LiquidCircleButton(
                            icon = Icons.Rounded.CalendarMonth,
                            contentDescription = "Calendar, spaces & tags",
                            onClick = { searchScope.launch { drawerState.open() } }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                selectedDate?.let { date ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Created $date", color = G.yellow)
                        TextButton(onClick = { selectedDate = null }) { Text("Clear") }
                    }
                }
                if (activeCelFilter.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Filter: ${activeViewTitle.ifBlank { activeCelFilter }}", color = G.aqua, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        TextButton(onClick = { onApplyCelFilter("", "") }) { Text("Clear") }
                    }
                }
                if (activeMentionFilter.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Author: @$activeMentionFilter", color = G.purple, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = onClearMentionFilter) { Text("Clear") }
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
                        placeholder = { Text("Search notes or #tag") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            IconButton(onClick = {
                                onSearchQuery("")
                                searchOpen = false
                                keyboard?.hide()
                                focusManager.clearFocus()
                            }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Close search")
                            }
                        }
                    )
                }
                if (searchQuery.isNotBlank()) Text("${filteredMemos.size} found", color = G.gray, modifier = Modifier.padding(top = 4.dp))
                if (onlineSearchBusy) Text("Searching server…", color = G.gray, modifier = Modifier.padding(top = 6.dp))
                if (onlineSearchError.isNotBlank()) Text(onlineSearchError, color = G.yellow, modifier = Modifier.padding(top = 6.dp))
                if (offlineMode) Text("Offline", color = G.yellow, modifier = Modifier.padding(top = 8.dp))
                if (error.isNotBlank() && !offlineMode) Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp), color = G.yellow, trackColor = G.fg.copy(alpha = 0.12f))
                Spacer(Modifier.height(10.dp))
                LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(0.dp), contentPadding = PaddingValues(bottom = 110.dp)) {
                    items(
                        filteredMemos,
                        key = { if (it.offlineOnly) "offline:${it.offlineId ?: it.name}" else "server:${it.name}" },
                        contentType = { "memo" }
                    ) { memo ->
                        val currentMemo by rememberUpdatedState(memo)
                        val currentTogglePin by rememberUpdatedState(onTogglePin)
                        val isPinned = memo.pinned
                        val dismissState = rememberSwipeToDismissBoxState(confirmValueChange = { value ->
                            if (value == SwipeToDismissBoxValue.EndToStart) deleteTarget = currentMemo
                            else if (value == SwipeToDismissBoxValue.StartToEnd) currentTogglePin(currentMemo)
                            false
                        })
                        val swiping = dismissState.dismissDirection != SwipeToDismissBoxValue.Settled
                        val swipeInset by animateDpAsState(
                            targetValue = if (swiping) 18.dp else 0.dp,
                            animationSpec = if (G.animTransitions) spring() else snap(),
                            label = "swipeInset"
                        )
                        SwipeToDismissBox(
                            state = dismissState,
                            enableDismissFromStartToEnd = true,
                            enableDismissFromEndToStart = true,
                            modifier = Modifier.padding(vertical = 2.dp),
                            backgroundContent = {
                                when (dismissState.dismissDirection) {
                                    SwipeToDismissBoxValue.EndToStart ->
                                        SwipeActionPill(dismissState, G.red, Icons.Rounded.DeleteOutline, "Delete", alignEnd = true)
                                    SwipeToDismissBoxValue.StartToEnd ->
                                        SwipeActionPill(dismissState, G.yellow, Icons.Rounded.PushPin, if (isPinned) "Unpin" else "Pin", alignEnd = false)
                                    else -> Unit
                                }
                            }
                        ) {
                            MemoListRow(
                                memo = memo,
                                isPinned = isPinned,
                                tagRules = tagsSetting.tags,
                                media = media,
                                swiping = swiping,
                                swipeInset = swipeInset,
                                onOpen = { onOpen(memo) },
                                onLongPress = { memoMenuTarget = memo },
                                onTagClick = { tag -> selectedDate = null; onSearchQuery("#$tag"); searchOpen = true }
                            )
                        }
                    }
                    if (filteredMemos.isEmpty()) {
                        item {
                            Text(
                                if (searchQuery.isBlank() && selectedDate == null && activeCelFilter.isBlank()) "No notes yet."
                                else "No notes match this filter.",
                                color = G.gray,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                }
            }
            LiquidBottomDock(
                searchActive = searchOpen,
                filterActive = activeCelFilter.isNotBlank(),
                offlineMode = offlineMode,
                localMode = localMode,
                onNotes = {
                    if (searchOpen) {
                        onSearchQuery("")
                        searchOpen = false
                        keyboard?.hide()
                        focusManager.clearFocus()
                    }
                    if (selectedDate != null) selectedDate = null
                    if (activeCelFilter.isNotBlank()) onApplyCelFilter("", "")
                    searchScope.launch {
                        if (G.animTransitions) listState.animateScrollToItem(0) else listState.scrollToItem(0)
                    }
                },
                onFilterOrExport = {
                    if (offlineMode) onExport() else filterDialogOpen = true
                },
                onSearch = {
                    if (searchOpen) {
                        onSearchQuery("")
                        searchOpen = false
                        keyboard?.hide()
                        focusManager.clearFocus()
                    } else {
                        searchOpen = true
                        searchScope.launch {
                            delay(100)
                            runCatching { searchFocusRequester.requestFocus() }
                            keyboard?.show()
                        }
                    }
                },
                onSettings = {
                    settingsInitialSection = null
                    settingsSheetOpen = true
                },
                onNewMemo = onNew,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }

    if (settingsSheetOpen) {
        SettingsSheet(
            user = user,
            baseUrl = baseUrl,
            api = api,
            media = media,
            localMode = localMode,
            offlineMode = offlineMode,
            generalSetting = generalSetting,
            editorSetting = editorSetting,
            tagsSetting = tagsSetting,
            tagCounts = sidebarTags,
            spaces = spaces,
            memoViews = memoViews,
            unreadNotificationCount = unreadNotificationCount,
            sseEnabled = sseEnabled,
            sseConnected = sseConnected,
            pollingFallback = pollingFallback,
            autoInsertAttachmentMd = autoInsertAttachmentMd,
            autoCacheAllNotes = autoCacheAllNotes,
            autoSaveDrafts = autoSaveDrafts,
            cachedNoteCount = cachedNoteCount,
            pendingEditCount = pendingEditCount,
            conflictCount = conflictCount,
            cacheBytes = cacheBytes,
            hasSavedDraft = hasSavedDraft,
            initialExpandedSection = settingsInitialSection,
            onClose = { settingsSheetOpen = false; settingsInitialSection = null },
            onTheme = onTheme,
            onUserUpdated = onUserUpdated,
            onGeneralSettingUpdated = onGeneralSettingUpdated,
            onEditorSettingUpdated = onEditorSettingUpdated,
            onTagsSettingUpdated = onTagsSettingUpdated,
            onSpacesUpdated = onSpacesUpdated,
            onViewsUpdated = onViewsUpdated,
            onApplyView = { view -> onApplyCelFilter(view.filter, view.title); settingsSheetOpen = false },
            onSelectTag = { tag -> selectedDate = null; onSearchQuery("#$tag"); searchOpen = true; settingsSheetOpen = false },
            onOpenMemoName = { name -> onOpenMemoName(name); settingsSheetOpen = false },
            onOpenSharedToken = { tok -> onOpenSharedToken(tok); settingsSheetOpen = false },
            onExportOffline = onExport,
            onExportServer = onExportServer,
            onRefreshAll = onRefresh,
            onToggleSse = onToggleSse,
            onTogglePolling = onTogglePolling,
            onToggleAutoInsertMd = onToggleAutoInsertMd,
            onToggleAutoCacheAllNotes = onToggleAutoCacheAllNotes,
            onToggleAutoSaveDrafts = onToggleAutoSaveDrafts,
            onClearUnmodifiedCache = onClearUnmodifiedCache,
            onDiscardSavedDraft = onDiscardSavedDraft,
            onStartLinkSso = onStartLinkSso,
            onSignOut = { pat -> settingsSheetOpen = false; onSignOut(pat) }
        )
    }

    memoMenuTarget?.let { target ->
        val isPinned = target.pinned
        GlassDialog(onDismissRequest = { memoMenuTarget = null }) {
            Text(target.snippet.ifBlank { target.content }.take(60), color = G.fg, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            SheetRow(Icons.Rounded.PushPin, if (isPinned) "Unpin" else "Pin", "Toggle pin") {
                memoMenuTarget = null; onTogglePin(target)
            }
            if (!target.offlineOnly && target.name.startsWith("memos/") && !localMode && !offlineMode) {
                SheetRow(
                    if (target.state == "ARCHIVED") Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                    if (target.state == "ARCHIVED") "Restore from archive" else "Archive",
                    if (target.state == "ARCHIVED") "Return to normal list" else "Hide from default list"
                ) {
                    memoMenuTarget = null; onToggleArchive(target)
                }
                if (target.visibility != "SPACE" && target.state != "ARCHIVED") {
                    SheetRow(Icons.Rounded.Share, "Share links", "Create or revoke share URLs") {
                        memoMenuTarget = null; shareTarget = target
                    }
                }
            }
            SheetRow(Icons.Rounded.DeleteOutline, "Delete", "Remove this memo", tint = G.red) {
                memoMenuTarget = null; deleteTarget = target
            }
            GlassPillButton("Cancel", { memoMenuTarget = null }, color = G.fg, tint = G.bg3, modifier = Modifier.align(Alignment.End))
        }
    }

    shareTarget?.let { m ->
        if (api != null) MemoSharesDialog(m, baseUrl, api) { shareTarget = null }
    }

    if (filterDialogOpen) {
        FilterBuilderDialog(
            initialCel = activeCelFilter,
            canSaveView = api != null && !localMode && !offlineMode,
            onApply = { cel -> onApplyCelFilter(cel, "") },
            onSaveAsView = onSaveAsView,
            onDismiss = { filterDialogOpen = false }
        )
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
@Composable
private fun CalendarTagSidebar(
    user: User,
    baseUrl: String,
    api: MemosApi?,
    media: MediaLoader?,
    localMode: Boolean,
    offlineMode: Boolean,
    month: YearMonth,
    onMonthChange: (YearMonth) -> Unit,
    selectedDate: LocalDate?,
    datesWithMemos: Set<LocalDate>,
    tags: Map<String, Int>,
    tagRules: Map<String, TagMetadata>,
    spaces: List<Space>,
    activeSpaceFilter: String?,
    onSelectSpace: (String?) -> Unit,
    archiveState: String,
    onSelectArchive: (String) -> Unit,
    memoViews: List<MemoView>,
    activeCelFilter: String,
    onApplyView: (MemoView) -> Unit,
    onDateClick: (LocalDate) -> Unit,
    onTagClick: (String) -> Unit,
    generalSetting: GeneralUserSetting,
    editorSetting: EditorUserSetting,
    tagsSetting: TagsSetting,
    unreadNotificationCount: Int,
    weekStartDayOffset: Int,
    sseEnabled: Boolean,
    sseConnected: Boolean,
    pollingFallback: Boolean,
    autoInsertAttachmentMd: Boolean,
    autoCacheAllNotes: Boolean,
    autoSaveDrafts: Boolean,
    cachedNoteCount: Int,
    pendingEditCount: Int,
    conflictCount: Int,
    cacheBytes: Long,
    hasSavedDraft: Boolean,
    onTheme: (Palette) -> Unit,
    onUserUpdated: (User) -> Unit,
    onGeneralSettingUpdated: (GeneralUserSetting) -> Unit,
    onEditorSettingUpdated: (EditorUserSetting) -> Unit,
    onTagsSettingUpdated: (TagsSetting) -> Unit,
    onSpacesUpdated: (List<Space>) -> Unit,
    onViewsUpdated: (List<MemoView>) -> Unit,
    onOpenMemoName: (String) -> Unit,
    onOpenSharedToken: (String) -> Unit,
    onExportOffline: () -> Unit,
    onExportServer: () -> Unit = {},
    onRefreshAll: () -> Unit,
    onToggleSse: (Boolean) -> Unit,
    onTogglePolling: (Boolean) -> Unit,
    onToggleAutoInsertMd: (Boolean) -> Unit,
    onToggleAutoCacheAllNotes: (Boolean) -> Unit,
    onToggleAutoSaveDrafts: (Boolean) -> Unit,
    onClearUnmodifiedCache: () -> Unit,
    onDiscardSavedDraft: () -> Unit,
    onStartLinkSso: (IdentityProvider, PendingOAuthState) -> Unit,
    onSignOut: (String?) -> Unit,
    drawerClosed: Boolean,
    onOpenSettingsSheet: () -> Unit
) {
    var settingsOpen by remember { mutableStateOf(false) }
    var tagCloudOpen by remember { mutableStateOf(false) }
    LaunchedEffect(drawerClosed) { if (drawerClosed) settingsOpen = false }

    val monthName = month.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())
    Column(
        Modifier.fillMaxSize().clip(Glass.card).background(G.bg0H).glass(Glass.card, strength = 0.9f)
            .verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (settingsOpen) {
            SettingsContent(
                user = user,
                baseUrl = baseUrl,
                api = api,
                media = media,
                localMode = localMode,
                offlineMode = offlineMode,
                generalSetting = generalSetting,
                editorSetting = editorSetting,
                tagsSetting = tagsSetting,
                tagCounts = tags,
                spaces = spaces,
                memoViews = memoViews,
                unreadNotificationCount = unreadNotificationCount,
                sseEnabled = sseEnabled,
                sseConnected = sseConnected,
                pollingFallback = pollingFallback,
                autoInsertAttachmentMd = autoInsertAttachmentMd,
                autoCacheAllNotes = autoCacheAllNotes,
                autoSaveDrafts = autoSaveDrafts,
                cachedNoteCount = cachedNoteCount,
                pendingEditCount = pendingEditCount,
                conflictCount = conflictCount,
                cacheBytes = cacheBytes,
                hasSavedDraft = hasSavedDraft,
                onBack = { settingsOpen = false },
                onTheme = onTheme,
                onUserUpdated = onUserUpdated,
                onGeneralSettingUpdated = onGeneralSettingUpdated,
                onEditorSettingUpdated = onEditorSettingUpdated,
                onTagsSettingUpdated = onTagsSettingUpdated,
                onSpacesUpdated = onSpacesUpdated,
                onViewsUpdated = onViewsUpdated,
                onApplyView = onApplyView,
                onSelectTag = onTagClick,
                onOpenMemoName = onOpenMemoName,
                onOpenSharedToken = onOpenSharedToken,
                onExportOffline = onExportOffline,
                onExportServer = onExportServer,
                onRefreshAll = onRefreshAll,
                onToggleSse = onToggleSse,
                onTogglePolling = onTogglePolling,
                onToggleAutoInsertMd = onToggleAutoInsertMd,
                onToggleAutoCacheAllNotes = onToggleAutoCacheAllNotes,
                onToggleAutoSaveDrafts = onToggleAutoSaveDrafts,
                onClearUnmodifiedCache = onClearUnmodifiedCache,
                onDiscardSavedDraft = onDiscardSavedDraft,
                onStartLinkSso = onStartLinkSso,
                onSignOut = onSignOut
            )
        } else {
            // Spaces & Archive switcher
            if (!localMode && !offlineMode) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    @Composable
                    fun ScopePill(label: String, active: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
                        val accent = if (active) G.yellow else G.fg4
                        Box(
                            modifier.clip(Glass.pill)
                                .background(G.pillBg(accent, active = active))
                                .border(0.9.dp, G.pillBorder(accent, active = active), Glass.pill)
                                .clickable(onClick = onClick)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            contentAlignment = Alignment.Center
                        ) { Text(label, color = if (active) G.pillText(G.yellow, active = true) else G.fg, fontSize = 11.sp, maxLines = 1) }
                    }
                    ScopePill("Active", archiveState == "NORMAL", { onSelectArchive("NORMAL") }, Modifier.weight(1f))
                    ScopePill("Archived", archiveState == "ARCHIVED", { onSelectArchive("ARCHIVED") }, Modifier.weight(1f))
                }

                Text("Spaces", color = G.gray, style = MaterialTheme.typography.labelMedium)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    @Composable
                    fun SpaceRow(label: String, active: Boolean, onClick: () -> Unit) {
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(Glass.small)
                                .background(if (active) G.yellow.copy(alpha = 0.16f) else G.fg.copy(alpha = 0.05f))
                                .clickable(onClick = onClick)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(label, color = if (active) G.yellow else G.fg, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    SpaceRow("All memos", activeSpaceFilter == null) { onSelectSpace(null) }
                    SpaceRow("Personal", activeSpaceFilter == "__personal__") { onSelectSpace("__personal__") }
                    spaces.forEach { sp ->
                        val icon = sp.icon?.emoji?.takeIf { it.isNotBlank() } ?: "📁"
                        SpaceRow("$icon ${sp.title}", activeSpaceFilter == sp.name) { onSelectSpace(sp.name) }
                    }
                }

                if (memoViews.isNotEmpty()) {
                    Text("Saved views", color = G.gray, style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        memoViews.forEach { view ->
                            val active = activeCelFilter == view.filter
                            val accent = if (active) G.yellow else G.fg4
                            Row(
                                Modifier.clip(Glass.pill)
                                    .background(G.pillBg(accent, active = active))
                                    .border(0.9.dp, G.pillBorder(accent, active = active), Glass.pill)
                                    .clickable { onApplyView(view) }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text("${view.icon?.emoji.orEmpty()} ${view.title}".trim(), color = if (active) G.pillText(G.yellow, active = true) else G.fg, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            // Calendar
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("$monthName ${month.year}", color = G.yellow, style = MaterialTheme.typography.titleMedium)
                Row {
                    Text("‹", color = G.fg4, style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.clickable { onMonthChange(month.minusMonths(1)) }.padding(horizontal = 10.dp))
                    Text("›", color = G.fg4, style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.clickable { onMonthChange(month.plusMonths(1)) }.padding(horizontal = 10.dp))
                }
            }
            val startCol = ((weekStartDayOffset % 7) + 7) % 7
            val dayHeaders = remember(startCol) {
                val baseDays = listOf("S", "M", "T", "W", "T", "F", "S")
                List(7) { idx -> baseDays[(startCol + idx) % 7] }
            }
            Row(Modifier.fillMaxWidth()) {
                dayHeaders.forEach { day ->
                    Text(day, modifier = Modifier.weight(1f), color = G.gray, style = MaterialTheme.typography.labelSmall,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
            val firstOffset = (((month.atDay(1).dayOfWeek.value % 7) - startCol) + 7) % 7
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

            // Hierarchical Tags
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Tags", color = G.gray, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                if (tags.isNotEmpty()) {
                    Text("Cloud ›", color = G.yellow, fontSize = 11.sp, modifier = Modifier.clickable { tagCloudOpen = true })
                }
            }
            if (tags.isEmpty()) {
                Text("No tags available.", color = G.gray, style = MaterialTheme.typography.bodySmall)
            } else {
                val tree = remember(tags) { buildHierarchicalTags(tags) }
                fun flatten(nodes: List<HierarchicalTagNode>): List<HierarchicalTagNode> = buildList {
                    for (n in nodes) { add(n); addAll(flatten(n.children)) }
                }
                val flatNodes = remember(tree) { flatten(tree) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    flatNodes.forEach { node ->
                        val customBg = resolveTagMetadata(node.fullPath, tagRules)?.backgroundColor?.toComposeColor()
                        val bg = customBg ?: G.pillBg(G.fg4, active = false)
                        Row(
                            Modifier.clip(Glass.pill).background(bg)
                                .border(0.85.dp, if (customBg != null) customBg.copy(alpha = 0.65f) else G.pillBorder(G.fg4, active = false), Glass.pill)
                                .clickable { onTagClick(node.fullPath) }.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("#${node.fullPath}", color = G.fg, fontSize = 12.sp, maxLines = 1)
                            Text(" ${node.totalCount}", color = G.pillText(G.yellow, active = true), fontSize = 11.sp)
                        }
                    }
                }
            }
            Row(
                Modifier.padding(top = 6.dp)
                    .liquidPressScale(target = 0.95f)
                    .clip(Glass.pill)
                    .background(G.pillBg(G.fg4, active = false))
                    .border(0.85.dp, G.pillBorder(G.fg4, active = false), Glass.pill)
                    .clickable { onOpenSettingsSheet() }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Settings, contentDescription = null, tint = G.yellow, modifier = Modifier.size(16.dp))
                Text(
                    if (unreadNotificationCount > 0) "  Settings · $unreadNotificationCount" else "  Settings",
                    color = G.fg,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }

    if (tagCloudOpen) {
        TagCloudDialog(
            tagCounts = tags,
            tagRules = tagRules,
            onSelectTag = onTagClick,
            onDismiss = { tagCloudOpen = false }
        )
    }
}

internal fun formatAttachmentSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
    bytes < 1024L * 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    else -> "%.1f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
}

@Composable
private fun EditorTopBar(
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
    @Composable
    fun PillIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, active: Boolean = false, onClick: () -> Unit) {
        Box(
            Modifier.size(34.dp).clip(CircleShape)
                .then(if (active) Modifier.background(G.fg.copy(alpha = 0.10f)).border(1.dp, G.fg.copy(alpha = 0.22f), CircleShape) else Modifier)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) { Icon(icon, description, tint = G.fg, modifier = Modifier.size(21.dp)) }
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp).height(52.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LiquidCircleButton(
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "Back",
            onClick = onBack,
            size = 40.dp,
            iconSize = 20.dp
        )
        Box(Modifier.weight(1f).padding(start = 8.dp, end = 6.dp)) {
            if (busy) Text("Saving…", color = G.gray, fontSize = 12.sp, maxLines = 1)
        }
        Row(
            Modifier.height(42.dp).glass(Glass.pill, tint = G.bg2, strength = 1f).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PillIcon(Icons.Rounded.Add, "Add attachment", onClick = onAdd)
            PillIcon(Icons.Rounded.VerticalAlignTop, "Go to top of note", onClick = onTop)
            PillIcon(Icons.Rounded.VerticalAlignBottom, "Go to end of note", onClick = onBottom)
            PillIcon(Icons.AutoMirrored.Rounded.Toc, "Go to heading", onClick = onHeadings)
            PillIcon(if (editing) Icons.Rounded.Visibility else Icons.Rounded.Edit, if (editing) "Preview" else "Edit", onClick = onToggle)
            PillIcon(Icons.Rounded.ChatBubbleOutline, "Comments", active = commentsOpen, onClick = onComments)
        }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier.height(42.dp)
                .liquidPressScale(enabled = canSave, target = 0.94f)
                .glass(Glass.pill, tint = G.bg2, strength = 1f)
                .clickable(enabled = canSave, onClick = onSave)
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("Save", color = if (canSave) G.fg else G.fg.copy(alpha = 0.4f), fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        }
    }
}

@Composable
private fun MemoEditorScreen(
    memo: Memo,
    draft: TextFieldValue,
    onDraft: (TextFieldValue, TextFieldValue) -> Unit,
    draftVisibility: String,
    onDraftVisibility: (String) -> Unit,
    draftSpace: String?,
    onDraftSpace: (String?) -> Unit,
    draftPinned: Boolean,
    onToggleDraftPin: () -> Unit,
    onToggleArchive: () -> Unit,
    draftLocation: MemoLocation?,
    onDraftLocation: (MemoLocation?) -> Unit,
    spaces: List<Space>,
    allMemos: List<Memo>,
    api: MemosApi?,
    baseUrl: String,
    currentUser: User?,
    parentMemo: Memo?,
    onOpenMemo: (Memo) -> Unit,
    tagRules: Map<String, TagMetadata>,
    linkPreviews: List<LinkMetadata>,
    onFilterByTag: (String) -> Unit,
    onFilterByMention: (String) -> Unit,
    onToggleTaskLine: (Int) -> Unit,
    onToggleReaction: (String) -> Unit,
    onTranscribeAudio: (suspend (File) -> String)?,
    editing: Boolean,
    onToggle: () -> Unit,
    busy: Boolean,
    error: String,
    attachments: List<Attachment>,
    comments: CommentsUi,
    media: MediaLoader,
    mediaCacheDir: File,
    isOfflineMedia: Boolean,
    transfer: Transfer?,
    onInsertAttachmentMarkdown: (Attachment) -> Unit,
    onUpload: (List<UploadItem>) -> Unit,
    onRenameAttachment: (Attachment, String) -> Unit,
    onDeleteAttachments: (List<Attachment>) -> Unit,
    onDownloadAttachments: (List<Attachment>) -> Unit,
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
    var showVisPicker by remember { mutableStateOf(false) }
    var showSpacePicker by remember { mutableStateOf(false) }
    var showLocationDialog by remember { mutableStateOf(false) }
    var showRelationsDialog by remember { mutableStateOf(false) }
    var showSharesDialog by remember { mutableStateOf(false) }

    val context = LocalContext.current
    var viewerIndex by remember { mutableStateOf<Int?>(null) }
    val playable = attachments
    val isRemoteMemo = !memo.offlineOnly && memo.name.startsWith("memos/") && api != null && !isOfflineMedia

    val openExternally: (Attachment) -> Unit = { attachment ->
        coroutineScope.launch {
            try {
                val file = media.download(attachment)
                openAttachmentExternally(context, attachment, file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, friendlyMessage(e), Toast.LENGTH_LONG).show()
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

    val imageFetcher: (suspend (String) -> android.graphics.Bitmap?) = remember(api, baseUrl, isOfflineMedia) {
        { url ->
            if (!isOfflineMedia && api != null) {
                api.fetchImageBitmapUrl(url, mediaCacheDir)?.also { trimMediaCache(mediaCacheDir) }
            } else {
                loadOfflineCachedBitmap(url, baseUrl, mediaCacheDir)
            }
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
        EditorMetaStrip(
            visibility = draftVisibility,
            space = draftSpace,
            spaces = spaces,
            pinned = draftPinned,
            state = memo.state,
            location = draftLocation,
            isRemoteMemo = isRemoteMemo,
            parentMemo = parentMemo,
            onOpenParent = onOpenMemo,
            onPickVisibility = { showVisPicker = true },
            onPickSpace = { showSpacePicker = true },
            onTogglePin = onToggleDraftPin,
            onToggleArchive = onToggleArchive,
            onEditLocation = { showLocationDialog = true },
            onOpenRelations = { showRelationsDialog = true },
            onOpenShare = { showSharesDialog = true }
        )
        AttachmentStrip(
            attachments = attachments,
            media = media,
            onClick = onAttachmentClick,
            onRename = onRenameAttachment,
            onDelete = onDeleteAttachments,
            onDownload = onDownloadAttachments,
            onInsertMarkdown = if (editing) onInsertAttachmentMarkdown else null
        )
        transfer?.let { TransferBar(it, Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) }
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp).glass(strength = 0.8f)) {
            CompositionLocalProvider(
                LocalTagClickHandler provides onFilterByTag,
                LocalMentionClickHandler provides onFilterByMention,
                LocalTaskToggleHandler provides onToggleTaskLine,
                LocalTagRules provides tagRules,
                LocalImageFetcher provides imageFetcher,
                LocalImageClickHandler provides { clickedUrl ->
                    val uid = clickedUrl.substringAfterLast("/attachments/").substringBefore('?').substringBefore('/')
                    val idx = playable.indexOfFirst { it.name.endsWith("/$uid") }
                    if (idx >= 0) viewerIndex = idx
                }
            ) {
                val previewFooter: @Composable () -> Unit = {
                    Column(Modifier.fillMaxWidth()) {
                        ReactionsStrip(
                            reactions = memo.reactions,
                            currentUser = currentUser,
                            enabled = isRemoteMemo,
                            onToggleReaction = onToggleReaction
                        )
                        LinkPreviewsSection(linkPreviews, imageFetcher)
                    }
                }
                if (editing) {
                    EditorView(draft, { onDraft(draft, it) }, scroll, focus, layout, { layout = it })
                } else if (comments.open) {
                    Column(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            MarkdownPreview(blocks, listState, onDoubleTap = openEditorAt, footer = previewFooter)
                        }
                        CommentsPanel(comments, Modifier.weight(1.2f))
                    }
                } else {
                    MarkdownPreview(blocks, listState, onDoubleTap = openEditorAt, footer = previewFooter)
                }
            }
        }
        if (editing) FormatBar { transform -> onDraft(draft, transform(draft)) }
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
    }

    if (showAdd) {
        AddAttachmentDialog(
            onDismiss = { showAdd = false },
            onPicked = onUpload,
            onTranscribe = onTranscribeAudio,
            onTranscribedText = { text ->
                val pos = draft.selection.start.coerceIn(0, draft.text.length)
                val sep = if (pos > 0 && !draft.text[pos - 1].isWhitespace()) " " else ""
                val next = draft.text.substring(0, pos) + sep + text + draft.text.substring(pos)
                onDraft(draft, draft.copy(text = next, selection = TextRange(pos + sep.length + text.length)))
            }
        )
    }
    if (showVisPicker) {
        VisibilityPickerDialog(
            current = draftVisibility,
            hasSpace = !draftSpace.isNullOrBlank(),
            onSelect = onDraftVisibility,
            onDismiss = { showVisPicker = false }
        )
    }
    if (showSpacePicker) {
        SpacePickerDialog(
            currentSpace = draftSpace,
            spaces = spaces,
            onSelect = onDraftSpace,
            onDismiss = { showSpacePicker = false }
        )
    }
    if (showLocationDialog) {
        LocationEditDialog(
            current = draftLocation,
            onSave = onDraftLocation,
            onDismiss = { showLocationDialog = false }
        )
    }
    if (showRelationsDialog && isRemoteMemo && api != null) {
        MemoRelationsDialog(
            memo = memo,
            allMemos = allMemos,
            api = api,
            onOpenMemo = onOpenMemo,
            onDismiss = { showRelationsDialog = false }
        )
    }
    if (showSharesDialog && isRemoteMemo && api != null) {
        MemoSharesDialog(
            memo = memo,
            baseUrl = baseUrl,
            api = api,
            onDismiss = { showSharesDialog = false }
        )
    }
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
