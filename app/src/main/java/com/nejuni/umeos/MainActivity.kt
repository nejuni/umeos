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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Toc
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material.icons.filled.Visibility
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
    val space: String? = null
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

private class OfflineMemoStore(context: Context) {
    private val directory = File(context.filesDir, "pending_memos")

    suspend fun all(): List<OfflineMemoRecord> = withContext(Dispatchers.IO) {
        val records = directory.listFiles { file -> file.extension == "json" }
            .orEmpty().mapNotNull { file -> runCatching { localJson.decodeFromString<OfflineMemoRecord>(file.readText()) }.getOrNull() }
            .sortedBy { it.savedAt }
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
        space: String? = null
    ): OfflineMemoRecord = withContext(Dispatchers.IO) {
        if (!directory.exists() && !directory.mkdirs()) error("Cannot create private offline notes folder")
        val permanentLocal = neverSync || content.toByteArray(Charsets.UTF_8).size >= MAX_REMOTE_NOTE_BYTES
        val recordId = id ?: UUID.randomUUID().toString()
        val previous = runCatching { localJson.decodeFromString<OfflineMemoRecord>(File(directory, "$recordId.json").readText()) }.getOrNull()
        val record = OfflineMemoRecord(
            id = recordId,
            content = content,
            targetName = targetName,
            savedAt = System.currentTimeMillis().toString(),
            neverSync = permanentLocal,
            createdAt = createdAt.ifBlank { previous?.createdAt?.takeIf(String::isNotBlank) ?: Instant.now().toString() },
            visibility = visibility,
            space = space
        )
        val file = File(directory, "${record.id}.json")
        val temp = File(directory, "${record.id}.tmp")
        temp.writeText(localJson.encodeToString(record))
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

    suspend fun exportTo(context: Context, uri: Uri) = withContext(Dispatchers.IO) {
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
            zip.write(localJson.encodeToString(index).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
    }
}

private class PrivateFeatureIndex(context: Context) {
    private val file = File(context.filesDir, "memo_features.json")
    fun read(): PrivateFeatureIndexData = runCatching {
        val stored = localJson.decodeFromString<StoredFeatureIndex>(file.readText())
        PrivateFeatureIndexData(stored.createdAtByMemo, stored.tagCounts)
    }.getOrDefault(PrivateFeatureIndexData())

    suspend fun save(memos: List<Memo>, tags: Map<String, Int>? = null) = withContext(Dispatchers.IO) {
        val prior = read()
        val times = memos.asSequence().filter { !it.offlineOnly && it.name.isNotBlank() && it.createTime.isNotBlank() }
            .associate { it.name to it.createTime }
        val value = StoredFeatureIndex(times, tags ?: prior.tagCounts)
        if (!file.parentFile!!.exists()) file.parentFile!!.mkdirs()
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeText(localJson.encodeToString(value))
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
    visibility = visibility,
    space = space,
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

@Serializable
private data class PinnedRecord(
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
private class PinnedStore(context: Context) {
    private val directory = File(context.filesDir, "pinned_notes")
    private fun fileFor(key: String) = File(directory, key.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".json")

    suspend fun all(): List<PinnedRecord> = withContext(Dispatchers.IO) {
        directory.listFiles { file -> file.extension == "json" }.orEmpty()
            .mapNotNull { file -> runCatching { localJson.decodeFromString<PinnedRecord>(file.readText()) }.getOrNull() }
            .sortedByDescending { it.pinnedAt }
    }

    suspend fun pin(record: PinnedRecord) = withContext(Dispatchers.IO) {
        if (!directory.exists() && !directory.mkdirs()) error("Cannot create private pinned notes folder")
        val file = fileFor(record.key)
        val temp = File(directory, "${file.name}.tmp")
        temp.writeText(localJson.encodeToString(record))
        if (!temp.renameTo(file)) { temp.copyTo(file, overwrite = true); temp.delete() }
    }

    suspend fun unpin(key: String) = withContext(Dispatchers.IO) { fileFor(key).delete(); Unit }
}

private suspend fun syncPending(api: MemosApi, store: OfflineMemoStore) {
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
        } catch (_: Exception) {
            break
        }
    }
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
    val pinnedStore = remember { PinnedStore(context) }
    val featureIndex = remember { PrivateFeatureIndex(context) }
    val cachedFeatureIndex = remember { featureIndex.read() }
    val saved = remember { settings.read() }
    val hasSavedConfig = saved.first.isNotBlank() && saved.second.isNotBlank()

    var pinned by remember { mutableStateOf<List<PinnedRecord>>(emptyList()) }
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

    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(hasSavedConfig) }
    var offlineMode by remember { mutableStateOf(false) }

    var sseEnabled by remember { mutableStateOf(settings.sseEnabled()) }
    var pollingFallback by remember { mutableStateOf(settings.pollingFallback()) }
    var autoInsertMd by remember { mutableStateOf(settings.autoInsertAttachmentMarkdown()) }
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

    val mediaLoader = remember(api) {
        val dir = File(context.cacheDir, "attachments")
        if (api == null) null
        else MediaLoader(
            cached = { api.cachedAttachment(it, dir) },
            stream = { api.attachmentStream(it) },
            downloadTracked = { a, progress -> api.downloadAttachment(a, dir, progress) },
            thumbnail = { api.fetchThumbnailBitmap(it, dir) },
            motionStream = { api.motionStream(it) },
            downloadMotion = { api.downloadMotionClip(it, dir) }
        )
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

    suspend fun loadRemoteState(clientApi: MemosApi, verifiedUser: User) {
        val filter = buildListFilter()
        val remote = clientApi.list(filter = filter, state = archiveState)
        memos = if (archiveState == "NORMAL" && activeSpaceFilter == null && activeCelFilter.isBlank()) {
            mergeMemos(remote, offlineStore.all())
        } else remote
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

    fun run(action: suspend () -> Unit) {
        scope.launch {
            busy = true; error = ""
            try { action() } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = friendlyMessage(e) } finally { busy = false }
        }
    }

    fun openEditorForMemo(memo: Memo, startEditing: Boolean) {
        selected = memo
        draft = TextFieldValue(memo.content, TextRange(memo.content.length))
        draftVisibility = memo.visibility.ifBlank { generalSetting.memoVisibility.ifBlank { "PRIVATE" } }
        draftSpace = memo.space ?: activeSpaceFilter?.takeIf { it.startsWith("spaces/") }
        draftPinned = memo.pinned
        draftLocation = memo.location
        editing = startEditing
        error = ""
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
    LaunchedEffect(Unit) { pinned = runCatching { pinnedStore.all() }.getOrDefault(emptyList()) }

    // Initial startup sync
    LaunchedEffect(Unit) {
        val pending = offlineStore.all()
        if (localMode) {
            memos = pending.map { it.toMemo() }
            user = User(name = "users/local", username = "Local", displayName = "On this device")
            offlineMode = true
            busy = false
        } else if (pending.isNotEmpty()) {
            memos = pending.map { it.toMemo() }
            if (hasSavedConfig) user = User(username = "Offline")
            offlineMode = true
            busy = false
        }
        if (hasSavedConfig && !localMode && (pending.isNotEmpty() || settings.deferNetworkUntilRefresh())) {
            user = User(username = "Offline")
            offlineMode = true
            busy = false
        } else if (hasSavedConfig && !localMode && api != null) {
            try {
                val verified = api.verify()
                user = verified
                loadRemoteState(api, verified)
                offlineMode = false
                settings.setDeferNetworkUntilRefresh(false)
            } catch (e: Exception) {
                if (e is MemosException && (e.httpCode == 401 || e.grpcCode == 16)) {
                    handleUnauthenticated(friendlyMessage(e))
                } else {
                    error = if (pending.isNotEmpty()) "Server unavailable. Device-saved notes are shown here. Tap Refresh to sync."
                    else friendlyMessage(e)
                    user = User(username = "Offline")
                    offlineMode = true
                    if (isServerOfflineFailure(e)) settings.setDeferNetworkUntilRefresh(true)
                }
            } finally {
                busy = false
            }
        }
    }

    // Re-fetch when active filter/space/archive changes while online
    LaunchedEffect(activeSpaceFilter, archiveState, activeCelFilter, activeMentionFilter) {
        val u = user ?: return@LaunchedEffect
        if (api == null || localMode || offlineMode) return@LaunchedEffect
        busy = true
        runCatching { loadRemoteState(api, u) }
            .onFailure { error = friendlyMessage(it) }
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

    // Online search debounce
    LaunchedEffect(searchQuery, user?.username, base, pat, localMode, offlineMode, activeSpaceFilter, archiveState) {
        val query = searchQuery.trim()
        onlineSearchResults = null
        onlineSearchError = ""
        if (query.isBlank() || api == null || user == null || localMode || offlineMode) {
            onlineSearchBusy = false
        } else {
            delay(400)
            onlineSearchBusy = true
            try {
                onlineSearchResults = api.search(query, buildListFilter(), archiveState)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (searchQuery.trim() == query) {
                    onlineSearchError = "Online search unavailable; showing local matches. ${friendlyMessage(e)}".trim()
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
                    selected = fresh.copy(attachments = atts)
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
                                    selected = updated.copy(attachments = cur.attachments)
                                    memos = memos.map { if (it.name == updated.name) updated else it }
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
                                    selected = updated.copy(attachments = cur.attachments)
                                    memos = memos.map { if (it.name == updated.name) updated else it }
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
                                    selected = updated.copy(attachments = cur.attachments)
                                    memos = memos.map { if (it.name == updated.name) updated else it }
                                }.onFailure { Toast.makeText(context, friendlyMessage(it), Toast.LENGTH_LONG).show() }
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
                                    selected = updated.copy(attachments = cur.attachments)
                                    memos = memos.map { if (it.name == updated.name) updated else it }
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
                                        selected = updated.copy(attachments = cur.attachments)
                                        memos = memos.map { if (it.name == updated.name) updated else it }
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
                                    selected = cur.copy(reactions = freshReactions)
                                    memos = memos.map { if (it.name == cur.name) it.copy(reactions = freshReactions) else it }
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
                                api.forgetCached(listOf(att), File(context.cacheDir, "attachments"))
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
                                api.forgetCached(doomed, File(context.cacheDir, "attachments"))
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
                    media = mediaLoader ?: MediaLoader({ null }, { MediaStream("", emptyMap()) }, { _, _ -> error("Offline") }),
                    onBack = { selected = null; error = "" },
                    onSave = {
                        run {
                            val current = selected
                            val existingPending = current?.offlineId?.let { offlineStore.find(it) }
                            val targetName = existingPending?.targetName
                                ?: current?.takeIf { !it.offlineOnly && it.name.startsWith("memos/") }?.name
                            val neverSync = existingPending?.neverSync == true || current?.neverSync == true ||
                                draft.text.toByteArray(Charsets.UTF_8).size >= MAX_REMOTE_NOTE_BYTES
                            if (localMode || offlineMode || api == null) {
                                offlineStore.put(
                                    draft.text, targetName, current?.offlineId, neverSync = neverSync,
                                    createdAt = existingPending?.createdAt ?: current?.createTime.orEmpty(),
                                    visibility = draftVisibility, space = draftSpace
                                )
                                memos = mergeMemos(memos, offlineStore.all())
                                selected = null
                                error = when {
                                    neverSync -> "Saved locally. This note is 9 KiB or larger and will never be sent to the server."
                                    localMode -> "Saved locally. Sign in, then tap Refresh to sync notes up to 9 KiB."
                                    else -> "Saved locally. Tap Refresh when the server is online to sync notes up to 9 KiB."
                                }
                            } else if (neverSync) {
                                offlineStore.put(
                                    draft.text, targetName, current?.offlineId, neverSync = true,
                                    createdAt = existingPending?.createdAt ?: current?.createTime.orEmpty(),
                                    visibility = draftVisibility, space = draftSpace
                                )
                                memos = mergeMemos(memos, offlineStore.all())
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
                                    memos = mergeMemos(memos, offlineStore.all())
                                    offlineMode = isServerOfflineFailure(saveFailure)
                                    if (offlineMode) settings.setDeferNetworkUntilRefresh(true)
                                    error = if (offlineMode) {
                                        "Saved locally. Tap Refresh when the server is online to sync notes up to 9 KiB. (${friendlyMessage(saveFailure)})"
                                    } else {
                                        "The server rejected the save; the note is retained locally. Tap Refresh to retry. (${friendlyMessage(saveFailure)})"
                                    }
                                } else if (savedRemote != null) {
                                    val savedMemo = savedRemote.copy(
                                        attachments = linkedAttachments ?: current?.attachments.orEmpty(),
                                        offlineId = null, offlineOnly = false, neverSync = false
                                    )
                                    memos = listOf(savedMemo) + memos.filterNot { it.name == savedMemo.name }
                                    val updatedCreated = savedMemo.createTime.ifBlank { Instant.now().toString() }
                                    createdAtByMemo = createdAtByMemo + (savedMemo.name to updatedCreated)
                                    user?.let { u ->
                                        tagCounts = runCatching { api.tagCounts(u.username) }.getOrDefault(tagCounts)
                                    }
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
                    baseUrl = base,
                    api = api,
                    media = mediaLoader,
                    localMode = localMode,
                    memos = if (offlineMode || localMode) memos + pinned.filter { p -> p.key.startsWith("memos/") && memos.none { memoKey(it) == p.key } }.map { it.toMemo() } else memos,
                    pinnedKeys = pinned.map { it.key }.toSet() + memos.filter { it.pinned }.map { memoKey(it) }.toSet(),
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
                    onToggleSse = { enabled -> sseEnabled = enabled; settings.setSseEnabled(enabled) },
                    onTogglePolling = { enabled -> pollingFallback = enabled; settings.setPollingFallback(enabled) },
                    onToggleAutoInsertMd = { enabled -> autoInsertMd = enabled; settings.setAutoInsertAttachmentMarkdown(enabled) },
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
                        if (api != null) run {
                            val m = api.getMemo(memoName)
                            val atts = runCatching { api.attachments(memoName) }.getOrDefault(m.attachments)
                            openEditorForMemo(m.copy(attachments = atts), startEditing = false)
                        }
                    },
                    onOpenSharedToken = { rawToken ->
                        if (api != null) run {
                            sharedMemoPreview = api.getSharedMemo(rawToken)
                        }
                    },
                    onTogglePin = { memo ->
                        scope.launch {
                            val key = memoKey(memo)
                            if (!memo.offlineOnly && memo.name.startsWith("memos/") && api != null && !localMode && !offlineMode) {
                                runCatching {
                                    val updated = api.update(memo.copy(pinned = !memo.pinned), listOf("pinned"))
                                    memos = memos.map { if (it.name == updated.name) updated else it }
                                }.onFailure { Toast.makeText(context, "Pin failed: ${friendlyMessage(it)}", Toast.LENGTH_LONG).show() }
                            } else {
                                runCatching {
                                    if (pinned.any { it.key == key }) pinnedStore.unpin(key)
                                    else pinnedStore.pin(PinnedRecord(key, memo.content, System.currentTimeMillis().toString(), memo.createTime, memo.visibility))
                                    pinned = pinnedStore.all()
                                }.onFailure { Toast.makeText(context, "Pin failed: ${friendlyMessage(it)}", Toast.LENGTH_LONG).show() }
                            }
                        }
                    },
                    onToggleArchive = { memo ->
                        if (!memo.offlineOnly && memo.name.startsWith("memos/") && api != null && !localMode && !offlineMode) {
                            val nextState = if (memo.state == "ARCHIVED") "NORMAL" else "ARCHIVED"
                            run {
                                api.update(memo.copy(state = nextState), listOf("state"))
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
                                syncPending(api, offlineStore)
                                loadRemoteState(api, verified)
                                if (searchQuery.isNotBlank()) onlineSearchResults = api.search(searchQuery, buildListFilter(), archiveState)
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
                                } else if (pending?.targetName != null && api != null) {
                                    api.deleteMemo(pending.targetName)
                                    memo.offlineId?.let { offlineStore.remove(it) }
                                    user?.let { loadRemoteState(api, it) }
                                } else {
                                    memo.offlineId?.let { offlineStore.remove(it) }
                                    memos = memos.filterNot { it.offlineId == memo.offlineId }
                                }
                            } else if (api != null) {
                                api.deleteMemo(memo.name)
                                user?.let { loadRemoteState(api, it) }
                            }
                            runCatching { pinnedStore.unpin(memoKey(memo)) }
                            pinned = pinnedStore.all()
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
    pinnedKeys: Set<String>,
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
    onToggleSse: (Boolean) -> Unit,
    onTogglePolling: (Boolean) -> Unit,
    onToggleAutoInsertMd: (Boolean) -> Unit,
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
    var openDrawerSettings by remember { mutableStateOf(false) }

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
                    Regex("(?<![\\w])#${Regex.escape(tag)}(?![\\w])", RegexOption.IGNORE_CASE).containsMatchIn(memo.content) ||
                        memo.tags.any { it.equals(tag, ignoreCase = true) || it.startsWith("$tag/", ignoreCase = true) }
                } else memo.content.contains(query, ignoreCase = true) || memo.snippet.contains(query, ignoreCase = true)
            }
            val matchesDate = selectedDate == null || memoCreationDate(memo, createdAtByMemo) == selectedDate
            matchesText && matchesDate
        }.sortedByDescending { it.pinned || memoKey(it) in pinnedKeys }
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
                        onRefreshAll = onRefresh,
                        onToggleSse = onToggleSse,
                        onTogglePolling = onTogglePolling,
                        onToggleAutoInsertMd = onToggleAutoInsertMd,
                        onStartLinkSso = onStartLinkSso,
                        onSignOut = onSignOut,
                        drawerClosed = drawerState.isClosed,
                        forceSettingsOpen = openDrawerSettings,
                        onConsumedForceSettings = { openDrawerSettings = false }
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
                            if (scopeLabel.isBlank()) "umeos" else "umeos · $scopeLabel",
                            style = MaterialTheme.typography.headlineMedium,
                            color = G.yellow,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(user.displayName.ifBlank { user.username }, color = G.fg4)
                            if (!localMode && !offlineMode && sseEnabled) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(if (sseConnected) G.green else G.gray))
                            }
                        }
                    }
                    if (localMode || offlineMode) {
                        TextButton(onClick = onReturnToSignIn) { Text("Sign in", color = G.yellow) }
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
                Spacer(Modifier.height(10.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(0.dp), contentPadding = PaddingValues(bottom = 110.dp)) {
                    items(filteredMemos, key = { if (it.offlineOnly) "offline:${it.offlineId ?: it.name}" else "server:${it.name}" }) { memo ->
                        val isPinned = memo.pinned || memoKey(memo) in pinnedKeys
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
                if (!localMode && !offlineMode) {
                    IconButton(onClick = { filterDialogOpen = true }) {
                        Icon(Icons.Filled.FilterList, contentDescription = "Filter memos", tint = if (activeCelFilter.isNotBlank()) G.yellow else G.fg)
                    }
                }
                if (offlineMode) {
                    IconButton(onClick = onExport) {
                        Icon(Icons.Filled.FileDownload, contentDescription = "Export offline notes", tint = G.fg)
                    }
                }
                IconButton(onClick = {
                    openDrawerSettings = true
                    searchScope.launch { drawerState.open() }
                }) {
                    Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = G.fg)
                }
                IconButton(onClick = onNew) {
                    Icon(Icons.Filled.Add, contentDescription = "New memo", tint = G.yellow)
                }
            }
        }
    }

    memoMenuTarget?.let { target ->
        val isPinned = target.pinned || memoKey(target) in pinnedKeys
        GlassDialog(onDismissRequest = { memoMenuTarget = null }) {
            Text(target.snippet.ifBlank { target.content }.take(60), color = G.fg, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            SheetRow(Icons.Filled.PushPin, if (isPinned) "Unpin" else "Pin", "Toggle pin") {
                memoMenuTarget = null; onTogglePin(target)
            }
            if (!target.offlineOnly && target.name.startsWith("memos/") && !localMode && !offlineMode) {
                SheetRow(
                    if (target.state == "ARCHIVED") Icons.Filled.Unarchive else Icons.Filled.Archive,
                    if (target.state == "ARCHIVED") "Restore from archive" else "Archive",
                    if (target.state == "ARCHIVED") "Return to normal list" else "Hide from default list"
                ) {
                    memoMenuTarget = null; onToggleArchive(target)
                }
                if (target.visibility != "SPACE" && target.state != "ARCHIVED") {
                    SheetRow(Icons.Filled.Share, "Share links", "Create or revoke share URLs") {
                        memoMenuTarget = null; shareTarget = target
                    }
                }
            }
            SheetRow(Icons.Filled.Delete, "Delete", "Remove this memo", tint = G.red) {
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
    onRefreshAll: () -> Unit,
    onToggleSse: (Boolean) -> Unit,
    onTogglePolling: (Boolean) -> Unit,
    onToggleAutoInsertMd: (Boolean) -> Unit,
    onStartLinkSso: (IdentityProvider, PendingOAuthState) -> Unit,
    onSignOut: (String?) -> Unit,
    drawerClosed: Boolean,
    forceSettingsOpen: Boolean,
    onConsumedForceSettings: () -> Unit
) {
    var settingsOpen by remember { mutableStateOf(false) }
    var tagCloudOpen by remember { mutableStateOf(false) }
    LaunchedEffect(drawerClosed) { if (drawerClosed) settingsOpen = false }
    LaunchedEffect(forceSettingsOpen) {
        if (forceSettingsOpen) {
            settingsOpen = true
            onConsumedForceSettings()
        }
    }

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
                onRefreshAll = onRefreshAll,
                onToggleSse = onToggleSse,
                onTogglePolling = onTogglePolling,
                onToggleAutoInsertMd = onToggleAutoInsertMd,
                onStartLinkSso = onStartLinkSso,
                onSignOut = onSignOut
            )
        } else {
            // Spaces & Archive switcher
            if (!localMode && !offlineMode) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    @Composable
                    fun ScopePill(label: String, active: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
                        Box(
                            modifier.clip(Glass.pill)
                                .background(if (active) G.yellow.copy(alpha = 0.18f) else G.fg.copy(alpha = 0.07f))
                                .border(1.dp, if (active) G.yellow else G.fg.copy(alpha = 0.14f), Glass.pill)
                                .clickable(onClick = onClick)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            contentAlignment = Alignment.Center
                        ) { Text(label, color = if (active) G.yellow else G.fg, fontSize = 11.sp, maxLines = 1) }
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
                            Row(
                                Modifier.clip(Glass.pill)
                                    .background(if (active) G.yellow.copy(alpha = 0.18f) else G.fg.copy(alpha = 0.07f))
                                    .border(1.dp, if (active) G.yellow else G.fg.copy(alpha = 0.14f), Glass.pill)
                                    .clickable { onApplyView(view) }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text("${view.icon?.emoji.orEmpty()} ${view.title}".trim(), color = if (active) G.yellow else G.fg, fontSize = 12.sp)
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
                        val bg = resolveTagMetadata(node.fullPath, tagRules)?.backgroundColor?.toComposeColor() ?: G.fg.copy(alpha = 0.07f)
                        Row(
                            Modifier.clip(Glass.pill).background(bg)
                                .border(1.dp, G.fg.copy(alpha = 0.14f), Glass.pill)
                                .clickable { onTagClick(node.fullPath) }.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("#${node.fullPath}", color = G.fg, fontSize = 12.sp, maxLines = 1)
                            Text(" ${node.totalCount}", color = G.yellow, fontSize = 11.sp)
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
                Text(
                    if (unreadNotificationCount > 0) "  Settings · $unreadNotificationCount" else "  Settings",
                    color = G.fg,
                    fontSize = 13.sp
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
        Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp).height(52.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = G.fg) }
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
            PillIcon(Icons.AutoMirrored.Filled.Toc, "Go to heading", onClick = onHeadings)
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
    transfer: Transfer?,
    onInsertAttachmentMarkdown: (Attachment) -> Unit,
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
    var showVisPicker by remember { mutableStateOf(false) }
    var showSpacePicker by remember { mutableStateOf(false) }
    var showLocationDialog by remember { mutableStateOf(false) }
    var showRelationsDialog by remember { mutableStateOf(false) }
    var showSharesDialog by remember { mutableStateOf(false) }

    val context = LocalContext.current
    var viewerIndex by remember { mutableStateOf<Int?>(null) }
    val playable = attachments
    val isRemoteMemo = !memo.offlineOnly && memo.name.startsWith("memos/") && api != null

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

    val imageFetcher: (suspend (String) -> android.graphics.Bitmap?)? = remember(api) {
        if (api == null) null
        else { url -> api.fetchImageBitmapUrl(url, File(context.cacheDir, "attachments")) }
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
