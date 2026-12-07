package com.nejuni.umeos

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Webhook
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Saves and restores the UI options that live in the Settings panel. */
object UiPrefs {
    private const val FILE = "umeos_ui"
    private const val KEY_GLASS = "glass_level"
    private const val KEY_ORDER = "toolbar_order"
    private const val KEY_HIDDEN = "toolbar_hidden"

    fun load(context: Context) {
        val sp = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        G.glassLevel = sp.getFloat(KEY_GLASS, G.GLASS_DEFAULT).coerceIn(0f, 2f)
        G.toolbarOrder = sp.getString(KEY_ORDER, null)
            ?.split(",")?.filter { it.isNotBlank() } ?: emptyList()
        G.hiddenTools = sp.getString(KEY_HIDDEN, null)
            ?.split(",")?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
    }

    fun saveGlass(context: Context, level: Float) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putFloat(KEY_GLASS, level).apply()
    }

    fun saveOrder(context: Context, ids: List<String>) {
        val edit = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
        if (ids.isEmpty()) edit.remove(KEY_ORDER) else edit.putString(KEY_ORDER, ids.joinToString(","))
        edit.apply()
    }

    fun saveHidden(context: Context, ids: Set<String>) {
        val edit = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
        if (ids.isEmpty()) edit.remove(KEY_HIDDEN) else edit.putString(KEY_HIDDEN, ids.joinToString(","))
        edit.apply()
    }
}

@Composable
private fun SettingsPill(
    icon: ImageVector? = null,
    title: String,
    subtitle: String = "",
    expanded: Boolean? = null,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth()
            .clip(Glass.pill)
            .background(G.fg.copy(alpha = 0.07f))
            .border(1.dp, G.fg.copy(alpha = 0.14f), Glass.pill)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = G.yellow, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(title, color = G.fg, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (subtitle.isNotBlank()) {
            Text(subtitle, color = G.gray, fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(end = 6.dp))
        }
        if (expanded != null) {
            Text(if (expanded) "▴" else "▾", color = G.fg4, fontSize = 12.sp)
        }
    }
}

/**
 * The complete Settings pane in the sidebar: account, usage/quota, Memos preferences, tag rules,
 * PATs, linked identities, notifications/invitations, spaces, saved views, webhooks, attachments,
 * import/export/shares, live SSE/polling, server info & admin, plus theme, toolbar and glass opacity.
 */
@Suppress("DEPRECATION")
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsContent(
    user: User?,
    baseUrl: String,
    api: MemosApi?,
    media: MediaLoader?,
    localMode: Boolean,
    offlineMode: Boolean,
    generalSetting: GeneralUserSetting,
    editorSetting: EditorUserSetting = EditorUserSetting(),
    tagsSetting: TagsSetting,
    tagCounts: Map<String, Int>,
    spaces: List<Space>,
    memoViews: List<MemoView>,
    unreadNotificationCount: Int = 0,
    sseEnabled: Boolean,
    sseConnected: Boolean,
    pollingFallback: Boolean,
    autoInsertAttachmentMd: Boolean,
    autoCacheAllNotes: Boolean = false,
    autoSaveDrafts: Boolean = true,
    cachedNoteCount: Int = 0,
    pendingEditCount: Int = 0,
    conflictCount: Int = 0,
    cacheBytes: Long = 0L,
    hasSavedDraft: Boolean = false,
    onBack: () -> Unit,
    onTheme: (Palette) -> Unit,
    onUserUpdated: (User) -> Unit,
    onGeneralSettingUpdated: (GeneralUserSetting) -> Unit,
    onEditorSettingUpdated: (EditorUserSetting) -> Unit = {},
    onTagsSettingUpdated: (TagsSetting) -> Unit,
    onSpacesUpdated: (List<Space>) -> Unit,
    onViewsUpdated: (List<MemoView>) -> Unit,
    onApplyView: (MemoView) -> Unit,
    onSelectTag: (String) -> Unit,
    onOpenMemoName: (String) -> Unit,
    onOpenSharedToken: (String) -> Unit,
    onExportOffline: () -> Unit,
    onRefreshAll: () -> Unit,
    onToggleSse: (Boolean) -> Unit,
    onTogglePolling: (Boolean) -> Unit,
    onToggleAutoInsertMd: (Boolean) -> Unit,
    onToggleAutoCacheAllNotes: (Boolean) -> Unit = {},
    onToggleAutoSaveDrafts: (Boolean) -> Unit = {},
    onClearUnmodifiedCache: () -> Unit = {},
    onDiscardSavedDraft: () -> Unit = {},
    onStartLinkSso: (IdentityProvider, PendingOAuthState) -> Unit,
    onSignOut: (revokePatName: String?) -> Unit
) {
    val context = LocalContext.current
    val clip = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val online = api != null && user != null && !localMode && !offlineMode

    var openSection by remember { mutableStateOf<String?>(null) }
    fun toggle(key: String) { openSection = if (openSection == key) null else key }

    var showTagRulesDialog by remember { mutableStateOf(false) }
    var showTagCloudDialog by remember { mutableStateOf(false) }
    var showSpacesDialog by remember { mutableStateOf(false) }
    var showAttachmentsDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showAdminDialog by remember { mutableStateOf(false) }
    var showDeleteAccountConfirm by remember { mutableStateOf(false) }
    var avatarBitmap by remember(user?.avatarUrl, user?.username) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(user?.avatarUrl, user?.username, api) {
        avatarBitmap = if (user != null && api != null) {
            runCatching {
                api.fetchImageBitmapUrl(api.userAvatarUrl(user), java.io.File(context.cacheDir, "avatars"), "avatar_${user.username}", 256)
            }.getOrNull()
        } else null
    }

    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && api != null && user != null) {
            scope.launch {
                runCatching {
                    val dataUri = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { encodeAvatarDataUri(context, uri) }
                    val updated = api.updateUser(user.username, avatarUrl = dataUri)
                    ThumbnailCache.remove("avatar_${user.username}")
                    onUserUpdated(updated)
                }
            }
        }
    }

    Text(
        "‹ Settings",
        color = G.yellow,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.fillMaxWidth().clip(Glass.small).clickable(onClick = onBack).padding(vertical = 6.dp)
    )

    // 1. Account & Profile
    if (user != null) {
        SettingsPill(
            icon = Icons.Filled.AccountCircle,
            title = "Account",
            subtitle = user.displayName.ifBlank { user.username },
            expanded = openSection == "account",
            onClick = { toggle("account") }
        )
        if (openSection == "account") {
            var disp by remember(user) { mutableStateOf(user.displayName) }
            var email by remember(user) { mutableStateOf(user.email) }
            var desc by remember(user) { mutableStateOf(user.description) }
            var newPass by remember { mutableStateOf("") }
            var msg by remember { mutableStateOf("") }
            var err by remember { mutableStateOf("") }
            Column(Modifier.fillMaxWidth().glass(Glass.small).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val avBmp = avatarBitmap
                    if (avBmp != null) {
                        Image(
                            bitmap = avBmp.asImageBitmap(),
                            contentDescription = "Avatar",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(40.dp).clip(CircleShape)
                        )
                    } else {
                        Icon(Icons.Filled.AccountCircle, null, tint = G.yellow, modifier = Modifier.size(40.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text("@${user.username} · ${user.role} · ${user.state}", color = G.aqua, fontSize = 12.sp)
                        if (user.createTime.isNotBlank()) Text("Joined ${user.createTime.take(10)}", color = G.gray, fontSize = 11.sp)
                    }
                }
                if (online) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        GlassPillButton("Set avatar", { avatarPicker.launch("image/*") }, color = G.aqua, height = 32.dp)
                        if (user.avatarUrl.isNotBlank()) {
                            GlassPillButton("Clear avatar", {
                                scope.launch {
                                    err = ""; msg = ""
                                    runCatching {
                                        val updated = api!!.updateUser(user.username, avatarUrl = "")
                                        ThumbnailCache.remove("avatar_${user.username}")
                                        avatarBitmap = null
                                        onUserUpdated(updated)
                                        msg = "Avatar removed."
                                    }.onFailure { err = friendlyMessage(it) }
                                }
                            }, color = G.fg4, height = 32.dp)
                        }
                    }
                    OutlinedTextField(disp, { disp = it }, label = { Text("Display name") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(desc, { desc = it }, label = { Text("Bio / description") }, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(newPass, { newPass = it }, label = { Text("New password (optional)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
                    if (err.isNotBlank()) Text(err, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                    if (msg.isNotBlank()) Text(msg, color = G.green, fontSize = 11.sp)
                    GlassPillButton("Save profile", {
                        scope.launch {
                            err = ""; msg = ""
                            runCatching {
                                val updated = api!!.updateUser(
                                    username = user.username,
                                    displayName = disp.trim(),
                                    email = email.trim(),
                                    description = desc.trim(),
                                    password = newPass.takeIf { it.isNotBlank() }
                                )
                                newPass = ""
                                onUserUpdated(updated)
                                msg = "Profile saved."
                            }.onFailure { err = friendlyMessage(it) }
                        }
                    }, color = G.yellow)
                    GlassPillButton("Delete account", { showDeleteAccountConfirm = true }, color = G.red)
                }
                GlassPillButton("Sign out", { onSignOut(null) }, color = G.orange)
            }
        }
    }

    // 2. Usage, Quota & Stats
    if (online) {
        SettingsPill(
            icon = Icons.Filled.DataUsage,
            title = "Usage & stats",
            expanded = openSection == "usage",
            onClick = { toggle("usage") }
        )
        if (openSection == "usage") {
            var usage by remember { mutableStateOf<UserUsage?>(null) }
            var stats by remember { mutableStateOf<UserStats?>(null) }
            var err by remember { mutableStateOf("") }
            LaunchedEffect(Unit) {
                runCatching {
                    usage = runCatching { api!!.getUserUsage(user!!.username) }.getOrNull()
                    stats = api!!.getUserStats(user!!.username, "parent == null")
                }.onFailure { err = friendlyMessage(it) }
            }
            Column(Modifier.fillMaxWidth().glass(Glass.small).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (err.isNotBlank()) Text(err, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                usage?.let { u ->
                    val memoLimitText = if (u.limits.memoCount > 0) " / ${u.limits.memoCount}" else " (unlimited)"
                    Text("Memos: ${u.memoCount}$memoLimitText", color = G.fg, fontSize = 12.sp)
                    val storeLimit = u.limits.storageBytes
                    Text(
                        "Storage: ${formatAttachmentSize(u.storageBytes)}" + if (storeLimit > 0) " / ${formatAttachmentSize(storeLimit)}" else "",
                        color = G.fg, fontSize = 12.sp
                    )
                    if (storeLimit > 0) {
                        LiquidProgress((u.storageBytes.toFloat() / storeLimit).coerceIn(0f, 1f), indeterminate = false, modifier = Modifier.fillMaxWidth())
                    }
                    if (u.limits.uploadBytes > 0) {
                        Text("Max file upload: ${formatAttachmentSize(u.limits.uploadBytes)}", color = G.gray, fontSize = 11.sp)
                    }
                    if (u.limits.memoContentBytes > 0) {
                        Text("Max memo size: ${formatAttachmentSize(u.limits.memoContentBytes)}", color = G.gray, fontSize = 11.sp)
                    }
                }
                stats?.let { st ->
                    Text(
                        "Top-level memos: ${st.totalMemoCount} · Links: ${st.memoTypeStats.linkCount} · Code: ${st.memoTypeStats.codeCount} · Tasks: ${st.memoTypeStats.todoCount} (${st.memoTypeStats.undoCount} open)",
                        color = G.fg4, fontSize = 11.sp
                    )
                }
            }
        }
    }

    // 3. Memos Preferences (UserSetting.GENERAL + local compose prefs)
    SettingsPill(
        icon = Icons.Filled.Tune,
        title = "Memos preferences",
        subtitle = generalSetting.memoVisibility,
        expanded = openSection == "prefs",
        onClick = { toggle("prefs") }
    )
    if (openSection == "prefs") {
        var err by remember { mutableStateOf("") }
        Column(Modifier.fillMaxWidth().glass(Glass.small).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (online) {
                Text("Default visibility", color = G.gray, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("PRIVATE", "PROTECTED", "PUBLIC").forEach { vis ->
                        val active = generalSetting.memoVisibility == vis
                        Box(
                            Modifier.clip(Glass.pill)
                                .background(if (active) G.yellow.copy(alpha = 0.2f) else G.fg.copy(alpha = 0.07f))
                                .border(1.dp, if (active) G.yellow else G.fg.copy(alpha = 0.14f), Glass.pill)
                                .clickable {
                                    scope.launch {
                                        err = ""
                                        runCatching {
                                            val updated = api!!.updateUserGeneralSetting(user!!.username, generalSetting.copy(memoVisibility = vis))
                                            onGeneralSettingUpdated(updated)
                                        }.onFailure { err = friendlyMessage(it) }
                                    }
                                }.padding(horizontal = 9.dp, vertical = 4.dp)
                        ) { Text(vis, color = if (active) G.yellow else G.fg, fontSize = 11.sp) }
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Markdown source mode (server)", color = G.fg, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Switch(
                        checked = editorSetting.sourceMode,
                        onCheckedChange = { checked ->
                            scope.launch {
                                err = ""
                                runCatching {
                                    val updated = api!!.updateUserEditorSetting(user!!.username, checked)
                                    onEditorSettingUpdated(updated)
                                }.onFailure { err = friendlyMessage(it) }
                            }
                        },
                        colors = SwitchDefaults.colors(checkedThumbColor = G.onAccent, checkedTrackColor = G.yellow)
                    )
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Send EXIF metadata on upload", color = G.fg, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Switch(
                        checked = generalSetting.saveMediaMetadata,
                        onCheckedChange = { checked ->
                            scope.launch {
                                err = ""
                                runCatching {
                                    val updated = api!!.updateUserGeneralSetting(user!!.username, generalSetting.copy(saveMediaMetadata = checked))
                                    onGeneralSettingUpdated(updated)
                                }.onFailure { err = friendlyMessage(it) }
                            }
                        },
                        colors = SwitchDefaults.colors(checkedThumbColor = G.onAccent, checkedTrackColor = G.yellow)
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Insert ![](file/attachments/…) on upload", color = G.fg, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Switch(
                    checked = autoInsertAttachmentMd,
                    onCheckedChange = onToggleAutoInsertMd,
                    colors = SwitchDefaults.colors(checkedThumbColor = G.onAccent, checkedTrackColor = G.yellow)
                )
            }
            if (err.isNotBlank()) Text(err, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
        }
    }

    // 4. Tag Rules & Tag Cloud
    SettingsPill(
        icon = Icons.Filled.Label,
        title = "Tags & rules",
        subtitle = "${tagCounts.size} tags · ${tagsSetting.tags.size} rules",
        expanded = openSection == "tags",
        onClick = { toggle("tags") }
    )
    if (openSection == "tags") {
        Column(Modifier.fillMaxWidth().glass(Glass.small).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            GlassPillButton("Open tag cloud (${tagCounts.size})", { showTagCloudDialog = true }, color = G.aqua)
            if (online) {
                GlassPillButton("Edit tag color & blur rules (${tagsSetting.tags.size})", { showTagRulesDialog = true }, color = G.yellow)
            }
        }
    }

    // 5. Personal Access Tokens (PAT)
    if (online) {
        SettingsPill(
            icon = Icons.Filled.Key,
            title = "Access tokens (PAT)",
            expanded = openSection == "pats",
            onClick = { toggle("pats") }
        )
        if (openSection == "pats") {
            var pats by remember { mutableStateOf<List<PersonalAccessToken>>(emptyList()) }
            var newDesc by remember { mutableStateOf("umeos Android") }
            var days by remember { mutableStateOf("90") }
            var mintedToken by remember { mutableStateOf("") }
            var err by remember { mutableStateOf("") }
            LaunchedEffect(Unit) {
                runCatching { pats = api!!.listPersonalAccessTokens(user!!.username) }.onFailure { err = friendlyMessage(it) }
            }
            Column(Modifier.fillMaxWidth().glass(Glass.small).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (err.isNotBlank()) Text(err, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                if (mintedToken.isNotBlank()) {
                    Column(Modifier.fillMaxWidth().background(G.green.copy(alpha = 0.14f), Glass.small).padding(8.dp)) {
                        Text("Copy token now (shown once):", color = G.green, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text(mintedToken, color = G.fg, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                        GlassPillButton("Copy token", { clip.setText(AnnotatedString(mintedToken)) }, icon = Icons.Filled.ContentCopy, color = G.green, height = 32.dp)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(newDesc, { newDesc = it }, label = { Text("Description") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.weight(1f))
                    OutlinedTextField(days, { days = it }, label = { Text("Days") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.width(68.dp))
                }
                GlassPillButton("Create PAT", {
                    scope.launch {
                        err = ""
                        runCatching {
                            val res = api!!.createPersonalAccessToken(user!!.username, newDesc.trim().ifBlank { "Android" }, days.toIntOrNull() ?: 0)
                            mintedToken = res.token
                            pats = api.listPersonalAccessTokens(user.username)
                        }.onFailure { err = friendlyMessage(it) }
                    }
                }, color = G.yellow)
                pats.forEach { pat ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(pat.description.ifBlank { pat.name.substringAfterLast('/') }, color = G.fg, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Last used: ${pat.lastUseTime?.take(10) ?: "never"} · Exp: ${pat.expireTime?.take(10) ?: "never"}", color = G.gray, fontSize = 10.sp)
                        }
                        IconButton(onClick = {
                            scope.launch {
                                runCatching {
                                    api!!.deletePersonalAccessToken(pat.name)
                                    pats = pats.filterNot { it.name == pat.name }
                                }.onFailure { err = friendlyMessage(it) }
                            }
                        }) { Icon(Icons.Filled.Delete, "Revoke", tint = G.red, modifier = Modifier.size(18.dp)) }
                    }
                }
                if (pats.isNotEmpty()) {
                    Text("Revoking the active token signs out on next request.", color = G.gray, fontSize = 10.sp)
                }
            }
        }
    }

    // 6. Linked Identities (SSO)
    if (online) {
        SettingsPill(
            icon = Icons.Filled.Link,
            title = "Linked identities",
            expanded = openSection == "sso",
            onClick = { toggle("sso") }
        )
        if (openSection == "sso") {
            var linked by remember { mutableStateOf<List<LinkedIdentity>>(emptyList()) }
            var idps by remember { mutableStateOf<List<IdentityProvider>>(emptyList()) }
            var err by remember { mutableStateOf("") }
            LaunchedEffect(Unit) {
                runCatching {
                    linked = api!!.listLinkedIdentities(user!!.username)
                    idps = runCatching { api.identityProviders() }.getOrDefault(emptyList())
                }.onFailure { err = friendlyMessage(it) }
            }
            Column(Modifier.fillMaxWidth().glass(Glass.small).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (err.isNotBlank()) Text(err, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                if (linked.isEmpty()) Text("No linked SSO accounts.", color = G.gray, fontSize = 12.sp)
                linked.forEach { li ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(li.identityProvider.removePrefix("identity-providers/"), color = G.fg, fontSize = 12.sp)
                            Text(li.externalUid, color = G.gray, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = {
                            scope.launch {
                                runCatching { api!!.deleteLinkedIdentity(li.name); linked = linked.filterNot { it.name == li.name } }
                                    .onFailure { err = friendlyMessage(it) }
                            }
                        }) { Icon(Icons.Filled.Delete, "Unlink", tint = G.red, modifier = Modifier.size(18.dp)) }
                    }
                }
                idps.forEach { idp ->
                    GlassPillButton("Link ${idp.title.ifBlank { idp.name }}", {
                        val pending = PendingOAuthState(
                            baseUrl = baseUrl.trimEnd('/'),
                            idpName = idp.name,
                            state = java.util.UUID.randomUUID().toString(),
                            codeVerifier = java.util.UUID.randomUUID().toString() + java.util.UUID.randomUUID().toString()
                        )
                        val url = buildOAuthAuthorizationUrl(idp, pending)
                        if (url != null) {
                            onStartLinkSso(idp, pending)
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        }
                    }, color = G.aqua, height = 34.dp)
                }
            }
        }
    }

    // 7. Notifications & Pending Space Invitations
    if (online) {
        SettingsPill(
            icon = Icons.Filled.Notifications,
            title = "Notifications & invites",
            subtitle = if (unreadNotificationCount > 0) "$unreadNotificationCount unread" else "",
            expanded = openSection == "notifs",
            onClick = { toggle("notifs") }
        )
        if (openSection == "notifs") {
            var notifs by remember { mutableStateOf<List<UserNotification>>(emptyList()) }
            var invites by remember { mutableStateOf<List<SpaceInvitation>>(emptyList()) }
            var err by remember { mutableStateOf("") }
            LaunchedEffect(Unit) {
                runCatching {
                    notifs = api!!.listNotifications(user!!.username)
                    invites = runCatching { api.listUserSpaceInvitations(user.username) }.getOrDefault(emptyList())
                }.onFailure { err = friendlyMessage(it) }
            }
            Column(Modifier.fillMaxWidth().glass(Glass.small).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (err.isNotBlank()) Text(err, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                invites.forEach { inv ->
                    Column(Modifier.fillMaxWidth().background(G.aqua.copy(alpha = 0.10f), Glass.small).padding(8.dp)) {
                        Text("Space invite: ${inv.space?.title ?: inv.name} (${inv.role})", color = G.aqua, fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                            GlassPillButton("Accept", {
                                scope.launch {
                                    runCatching {
                                        api!!.acceptSpaceInvitation(inv.name)
                                        invites = invites.filterNot { it.name == inv.name }
                                        onSpacesUpdated(api.listSpaces())
                                    }.onFailure { err = friendlyMessage(it) }
                                }
                            }, color = G.green, height = 30.dp)
                            GlassPillButton("Decline", {
                                scope.launch {
                                    runCatching {
                                        api!!.declineSpaceInvitation(inv.name)
                                        invites = invites.filterNot { it.name == inv.name }
                                    }.onFailure { err = friendlyMessage(it) }
                                }
                            }, color = G.red, height = 30.dp)
                        }
                    }
                }
                if (notifs.isEmpty() && invites.isEmpty()) Text("No notifications.", color = G.gray, fontSize = 12.sp)
                notifs.forEach { n ->
                    val targetMemo = n.memoComment?.memo ?: n.memoMention?.memo.orEmpty()
                    val snippet = n.memoComment?.memoSnippet ?: n.memoMention?.memoSnippet ?: n.spaceInvitation?.space?.title.orEmpty()
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable(enabled = targetMemo.isNotBlank()) {
                            onOpenMemoName(targetMemo)
                            onBack()
                        }) {
                            Text("${n.type} · ${n.status}", color = if (n.status == "UNREAD") G.yellow else G.gray, fontSize = 11.sp)
                            Text(snippet.ifBlank { n.sender }, color = G.fg, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        if (n.status == "UNREAD") {
                            IconButton(onClick = {
                                scope.launch {
                                    runCatching {
                                        val updated = api!!.updateNotificationStatus(n.name, "ARCHIVED")
                                        notifs = notifs.map { if (it.name == n.name) updated else it }
                                    }.onFailure { err = friendlyMessage(it) }
                                }
                            }) { Icon(Icons.Filled.Check, "Mark read", tint = G.green, modifier = Modifier.size(18.dp)) }
                        }
                        IconButton(onClick = {
                            scope.launch {
                                runCatching {
                                    api!!.deleteNotification(n.name)
                                    notifs = notifs.filterNot { it.name == n.name }
                                }.onFailure { err = friendlyMessage(it) }
                            }
                        }) { Icon(Icons.Filled.Delete, "Delete", tint = G.red, modifier = Modifier.size(18.dp)) }
                    }
                }
            }
        }
    }

    // 8. Spaces
    if (online) {
        SettingsPill(
            icon = Icons.Filled.Group,
            title = "Spaces",
            subtitle = "${spaces.size} joined",
            onClick = { showSpacesDialog = true }
        )
    }

    // 9. Saved Filters (MemoViews)
    if (online) {
        SettingsPill(
            icon = Icons.Filled.Bookmarks,
            title = "Saved filters (Views)",
            subtitle = "${memoViews.size}",
            expanded = openSection == "views",
            onClick = { toggle("views") }
        )
        if (openSection == "views") {
            var newTitle by remember { mutableStateOf("") }
            var newFilter by remember { mutableStateOf("") }
            var newEmoji by remember { mutableStateOf("📌") }
            var editingView by remember { mutableStateOf<MemoView?>(null) }
            var err by remember { mutableStateOf("") }
            Column(Modifier.fillMaxWidth().glass(Glass.small).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (err.isNotBlank()) Text(err, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                memoViews.forEachIndexed { idx, view ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { onApplyView(view); onBack() }) {
                            Text("${view.icon?.emoji.orEmpty()} ${view.title}".trim(), color = G.fg, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            Text(view.filter, color = G.gray, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = {
                            editingView = view
                            newTitle = view.title
                            newFilter = view.filter
                            newEmoji = view.icon?.emoji ?: "📌"
                        }, modifier = Modifier.size(28.dp)) { Icon(Icons.Filled.Edit, "Edit view", tint = G.aqua, modifier = Modifier.size(15.dp)) }
                        if (idx > 0) {
                            IconButton(onClick = {
                                val reordered = memoViews.toMutableList().apply { add(idx - 1, removeAt(idx)) }
                                scope.launch {
                                    runCatching { onViewsUpdated(api!!.reorderMemoViews(user!!.username, reordered.map { it.name })) }
                                        .onFailure { err = friendlyMessage(it) }
                                }
                            }, modifier = Modifier.size(28.dp)) { Icon(Icons.Filled.ArrowUpward, "Move up", tint = G.fg4, modifier = Modifier.size(15.dp)) }
                        }
                        if (idx < memoViews.lastIndex) {
                            IconButton(onClick = {
                                val reordered = memoViews.toMutableList().apply { add(idx + 1, removeAt(idx)) }
                                scope.launch {
                                    runCatching { onViewsUpdated(api!!.reorderMemoViews(user!!.username, reordered.map { it.name })) }
                                        .onFailure { err = friendlyMessage(it) }
                                }
                            }, modifier = Modifier.size(28.dp)) { Icon(Icons.Filled.ArrowDownward, "Move down", tint = G.fg4, modifier = Modifier.size(15.dp)) }
                        }
                        IconButton(onClick = {
                            scope.launch {
                                runCatching {
                                    api!!.deleteMemoView(view.name)
                                    onViewsUpdated(memoViews.filterNot { it.name == view.name })
                                }.onFailure { err = friendlyMessage(it) }
                            }
                        }, modifier = Modifier.size(28.dp)) { Icon(Icons.Filled.Delete, "Delete view", tint = G.red, modifier = Modifier.size(15.dp)) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(newEmoji, { newEmoji = it }, label = { Text("Icon") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.width(64.dp))
                    OutlinedTextField(newTitle, { newTitle = it }, label = { Text("Title") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.weight(1f))
                }
                OutlinedTextField(newFilter, { newFilter = it }, label = { Text("CEL filter") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GlassPillButton(if (editingView == null) "Add view" else "Save view", {
                        scope.launch {
                            err = ""
                            runCatching {
                                val ed = editingView
                                val icon = newEmoji.trim().takeIf { it.isNotBlank() }?.let { MemoIcon(emoji = it) }
                                if (ed == null) {
                                    val created = api!!.createMemoView(user!!.username, newTitle.trim(), newFilter.trim(), icon?.emoji)
                                    onViewsUpdated(memoViews + created)
                                } else {
                                    val updated = api!!.updateMemoView(ed.copy(title = newTitle.trim(), filter = newFilter.trim(), icon = icon))
                                    onViewsUpdated(memoViews.map { if (it.name == ed.name) updated else it })
                                    editingView = null
                                }
                                newTitle = ""; newFilter = ""
                            }.onFailure { err = friendlyMessage(it) }
                        }
                    }, color = G.yellow, enabled = newTitle.isNotBlank() && newFilter.isNotBlank())
                    if (editingView != null) {
                        GlassPillButton("Cancel", { editingView = null; newTitle = ""; newFilter = "" }, color = G.fg4)
                    }
                }
            }
        }
    }

    // 10. Webhooks
    if (online) {
        SettingsPill(
            icon = Icons.Filled.Webhook,
            title = "Webhooks",
            expanded = openSection == "webhooks",
            onClick = { toggle("webhooks") }
        )
        if (openSection == "webhooks") {
            var hooks by remember { mutableStateOf<List<UserWebhook>>(emptyList()) }
            var name by remember { mutableStateOf("") }
            var url by remember { mutableStateOf("") }
            var editingHook by remember { mutableStateOf<UserWebhook?>(null) }
            var revealedSecret by remember { mutableStateOf("") }
            var err by remember { mutableStateOf("") }
            LaunchedEffect(Unit) {
                runCatching { hooks = api!!.listWebhooks(user!!.username) }.onFailure { err = friendlyMessage(it) }
            }
            Column(Modifier.fillMaxWidth().glass(Glass.small).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (err.isNotBlank()) Text(err, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                if (revealedSecret.isNotBlank()) {
                    Text("Secret: $revealedSecret", color = G.aqua, fontSize = 11.sp, modifier = Modifier.clickable { clip.setText(AnnotatedString(revealedSecret)) })
                }
                OutlinedTextField(name, { name = it }, label = { Text("Display name") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(url, { url = it }, label = { Text("Webhook URL") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GlassPillButton(if (editingHook == null) "Add webhook" else "Save webhook", {
                        scope.launch {
                            err = ""
                            runCatching {
                                val ed = editingHook
                                if (ed == null) {
                                    val created = api!!.createWebhook(user!!.username, name.trim(), url.trim())
                                    hooks = hooks + created
                                } else {
                                    val updated = api!!.updateWebhook(ed.name, name.trim(), url.trim())
                                    hooks = hooks.map { if (it.name == ed.name) updated else it }
                                    editingHook = null
                                }
                                name = ""; url = ""
                            }.onFailure { err = friendlyMessage(it) }
                        }
                    }, color = G.yellow, enabled = url.isNotBlank())
                    if (editingHook != null) {
                        GlassPillButton("Cancel", { editingHook = null; name = ""; url = "" }, color = G.fg4)
                    }
                }
                hooks.forEach { h ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable {
                            scope.launch {
                                runCatching { revealedSecret = api!!.getWebhookSigningSecret(h.name) }
                                    .onFailure { err = friendlyMessage(it) }
                            }
                        }) {
                            Text(h.displayName.ifBlank { h.url }, color = G.fg, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${h.url} · tap for secret", color = G.gray, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { editingHook = h; name = h.displayName; url = h.url }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Filled.Edit, "Edit webhook", tint = G.aqua, modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = {
                            scope.launch {
                                runCatching { api!!.deleteWebhook(h.name); hooks = hooks.filterNot { it.name == h.name } }
                                    .onFailure { err = friendlyMessage(it) }
                            }
                        }, modifier = Modifier.size(30.dp)) { Icon(Icons.Filled.Delete, "Delete webhook", tint = G.red, modifier = Modifier.size(16.dp)) }
                    }
                }
            }
        }
    }

    // 11. Attachments Gallery Browser
    if (online && media != null) {
        SettingsPill(
            icon = Icons.Filled.AttachFile,
            title = "All attachments",
            onClick = { showAttachmentsDialog = true }
        )
    }

    // 12. Import, Export & Share Token Lookup
    SettingsPill(
        icon = Icons.Filled.UploadFile,
        title = "Import, export & shares",
        expanded = openSection == "import",
        onClick = { toggle("import") }
    )
    if (openSection == "import") {
        var shareToken by remember { mutableStateOf("") }
        Column(Modifier.fillMaxWidth().glass(Glass.small).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (online) {
                GlassPillButton("Import Memos .zip archive", { showImportDialog = true }, color = G.yellow)
            }
            GlassPillButton("Export offline notes .zip", onExportOffline, color = G.aqua)
            if (baseUrl.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(shareToken, { shareToken = it }, label = { Text("Share token / URL") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.weight(1f))
                    GlassPillButton("Open", { onOpenSharedToken(shareToken.trim()) }, color = G.yellow, enabled = shareToken.isNotBlank(), height = 44.dp)
                }
            }
        }
    }

    // 13. Local Cache & Drafts
    SettingsPill(
        icon = Icons.Filled.DataUsage,
        title = "Local cache & drafts",
        subtitle = "$cachedNoteCount cached · ${formatAttachmentSize(cacheBytes)}",
        expanded = openSection == "cache",
        onClick = { toggle("cache") }
    )
    if (openSection == "cache") {
        Column(Modifier.fillMaxWidth().glass(Glass.small).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "Cached notes: $cachedNoteCount · Pending offline edits: $pendingEditCount" +
                    if (conflictCount > 0) " · Conflicts: $conflictCount" else "",
                color = G.fg,
                fontSize = 12.sp
            )
            Text(
                "Media & note cache size: ${formatAttachmentSize(cacheBytes)} (opened media stays cached up to 150 MB)",
                color = G.gray,
                fontSize = 11.sp
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Auto-cache browsed notes", color = G.fg, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Switch(
                    checked = autoCacheAllNotes,
                    onCheckedChange = onToggleAutoCacheAllNotes,
                    colors = SwitchDefaults.colors(checkedThumbColor = G.onAccent, checkedTrackColor = G.yellow)
                )
            }
            Text(
                if (autoCacheAllNotes) "Caches all loaded feed/search notes plus opened notes."
                else "Only notes you open are saved to the offline cache.",
                color = G.gray,
                fontSize = 10.sp
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Auto-save unsaved drafts", color = G.fg, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Switch(
                    checked = autoSaveDrafts,
                    onCheckedChange = onToggleAutoSaveDrafts,
                    colors = SwitchDefaults.colors(checkedThumbColor = G.onAccent, checkedTrackColor = G.yellow)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GlassPillButton("Clear unmodified cache", onClearUnmodifiedCache, color = G.aqua, height = 34.dp)
                if (hasSavedDraft) {
                    GlassPillButton("Discard draft", onDiscardSavedDraft, color = G.red, height = 34.dp)
                }
            }
        }
    }

    // 14. Live Updates (SSE & Polling)
    SettingsPill(
        icon = Icons.Filled.CloudSync,
        title = "Live updates",
        subtitle = if (!sseEnabled) "Off" else if (sseConnected) "SSE live" else "Polling",
        expanded = openSection == "live",
        onClick = { toggle("live") }
    )
    if (openSection == "live") {
        Column(Modifier.fillMaxWidth().glass(Glass.small).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("SSE live stream (/api/sse)", color = G.fg, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Switch(checked = sseEnabled, onCheckedChange = onToggleSse, colors = SwitchDefaults.colors(checkedThumbColor = G.onAccent, checkedTrackColor = G.yellow))
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Polling fallback (30s)", color = G.fg, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Switch(checked = pollingFallback, onCheckedChange = onTogglePolling, colors = SwitchDefaults.colors(checkedThumbColor = G.onAccent, checkedTrackColor = G.yellow))
            }
            Text(
                if (sseConnected) "Connected to server SSE stream." else "Using manual refresh" + if (pollingFallback) " + 30s polling." else ".",
                color = G.gray, fontSize = 11.sp
            )
        }
    }

    // 14. Server Info & Instance Admin
    if (online) {
        SettingsPill(
            icon = Icons.Filled.Info,
            title = "Server info",
            expanded = openSection == "server",
            onClick = { toggle("server") }
        )
        if (openSection == "server") {
            var profile by remember { mutableStateOf<InstanceProfile?>(null) }
            var err by remember { mutableStateOf("") }
            LaunchedEffect(Unit) {
                runCatching { profile = api!!.instanceProfile() }.onFailure { err = friendlyMessage(it) }
            }
            Column(Modifier.fillMaxWidth().glass(Glass.small).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (err.isNotBlank()) Text(err, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                Text("Endpoint: $baseUrl", color = G.fg4, fontSize = 11.sp)
                profile?.let { p ->
                    Text("Version: v${p.version} (${p.commit.take(7)})", color = G.fg, fontSize = 12.sp)
                    Text("Access mode: ${p.accessMode}", color = G.fg4, fontSize = 11.sp)
                    if (p.instanceUrl.isNotBlank()) Text("Public URL: ${p.instanceUrl}", color = G.fg4, fontSize = 11.sp)
                    p.admin?.let { adm -> Text("Admin: ${adm.displayName.ifBlank { adm.username }}", color = G.aqua, fontSize = 11.sp) }
                }
                if (user?.role == "ADMIN") {
                    Spacer(Modifier.height(4.dp))
                    GlassPillButton("Instance admin panel", { showAdminDialog = true }, icon = Icons.Filled.AdminPanelSettings, color = G.yellow)
                }
            }
        }
    }

    // 15. Theme, Toolbar Order & Glass Opacity (original Settings)
    SettingsPill(
        icon = Icons.Filled.Palette,
        title = "Theme",
        subtitle = G.palette.name,
        expanded = openSection == "theme",
        onClick = { toggle("theme") }
    )
    if (openSection == "theme") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Themes.all.forEach { theme ->
                val active = theme.id == G.palette.id
                Row(
                    Modifier.clip(Glass.pill)
                        .background(if (active) G.yellow.copy(alpha = 0.16f) else G.fg.copy(alpha = 0.07f))
                        .border(1.dp, if (active) G.yellow else G.fg.copy(alpha = 0.14f), Glass.pill)
                        .clickable { onTheme(theme) }.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(theme.yellow).border(1.dp, theme.fg.copy(alpha = 0.5f), CircleShape))
                    Text(" ${theme.name}", color = if (active) G.yellow else G.fg, fontSize = 12.sp, maxLines = 1)
                }
            }
        }
    }

    SettingsPill(
        title = "U  Toolbar order",
        expanded = openSection == "toolbar",
        onClick = { toggle("toolbar") }
    )
    if (openSection == "toolbar") {
        ToolbarOrderEditor()
    }

    val percent = (G.glassLevel * 100f).roundToInt()
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Glass opacity", color = G.fg, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text(
                if (percent == (G.GLASS_DEFAULT * 100f).roundToInt()) "$percent% · default" else "$percent%",
                color = G.yellow,
                fontSize = 12.sp
            )
        }
        Slider(
            value = G.glassLevel,
            onValueChange = { G.glassLevel = it },
            onValueChangeFinished = { UiPrefs.saveGlass(context, G.glassLevel) },
            valueRange = 0f..2f,
            colors = SliderDefaults.colors(
                thumbColor = G.yellow,
                activeTrackColor = G.yellow,
                inactiveTrackColor = G.fg.copy(alpha = 0.18f)
            )
        )
    }
    SettingsPill(
        title = "Reset opacity to default (${(G.GLASS_DEFAULT * 100f).roundToInt()}%)",
        onClick = {
            G.glassLevel = G.GLASS_DEFAULT
            UiPrefs.saveGlass(context, G.GLASS_DEFAULT)
        }
    )
    Spacer(Modifier.size(4.dp))

    // Dialogs launched from Settings
    if (showTagRulesDialog && api != null && user != null) {
        TagRulesDialog(
            username = user.username,
            initialRules = tagsSetting,
            api = api,
            onSaved = onTagsSettingUpdated,
            onDismiss = { showTagRulesDialog = false }
        )
    }
    if (showTagCloudDialog) {
        TagCloudDialog(
            tagCounts = tagCounts,
            tagRules = tagsSetting.tags,
            onSelectTag = { tag -> onSelectTag(tag); onBack() },
            onDismiss = { showTagCloudDialog = false }
        )
    }
    if (showSpacesDialog && api != null && user != null) {
        SpaceManagerDialog(
            api = api,
            currentUser = user,
            onSpacesChanged = onSpacesUpdated,
            onDismiss = { showSpacesDialog = false }
        )
    }
    if (showAttachmentsDialog && api != null && media != null) {
        AttachmentsBrowserDialog(
            api = api,
            media = media,
            onOpenMemoName = { name -> onOpenMemoName(name); onBack() },
            onDismiss = { showAttachmentsDialog = false }
        )
    }
    if (showImportDialog && api != null && user != null) {
        ImportMemosDialog(
            api = api,
            username = user.username,
            onImported = onRefreshAll,
            onDismiss = { showImportDialog = false }
        )
    }
    if (showAdminDialog && api != null) {
        InstanceAdminDialog(
            api = api,
            onDismiss = { showAdminDialog = false }
        )
    }
    if (showDeleteAccountConfirm && api != null && user != null) {
        GlassDialog(onDismissRequest = { showDeleteAccountConfirm = false }) {
            Text("Delete @${user.username}?", color = G.fg, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text("This permanently deletes your account and all data.", color = G.fg4, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                GlassPillButton("Cancel", { showDeleteAccountConfirm = false }, color = G.fg, tint = G.bg3)
                GlassPillButton("Delete permanently", {
                    scope.launch {
                        runCatching {
                            api.deleteUser(user.username)
                            showDeleteAccountConfirm = false
                            onSignOut(null)
                        }
                    }
                }, color = G.red)
            }
        }
    }
}

private val TOOL_ROW_HEIGHT: Dp = 50.dp
private val ToolRowShape = RoundedCornerShape(16.dp)

@Composable
private fun GripDots(tint: Color) {
    Canvas(Modifier.size(14.dp, 20.dp)) {
        val r = 2.dp.toPx()
        for (x in listOf(size.width * 0.25f, size.width * 0.75f)) {
            for (y in listOf(size.height * 0.15f, size.height * 0.5f, size.height * 0.85f)) {
                drawCircle(tint, r, Offset(x, y))
            }
        }
    }
}

@Composable
private fun ToolbarOrderEditor() {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val rowPx = with(LocalDensity.current) { TOOL_ROW_HEIGHT.toPx() }
    val byId = remember { tools.associateBy { it.id } }
    val ids = remember { mutableStateListOf<String>().apply { addAll(orderedTools().map { it.id }) } }
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragY by remember { mutableFloatStateOf(0f) }

    fun commitOrder() {
        val order = ids.toList()
        G.toolbarOrder = order
        UiPrefs.saveOrder(context, order)
    }

    Column(
        Modifier.fillMaxWidth()
            .glass(Glass.card, strength = 0.9f)
            .padding(6.dp)
    ) {
        ids.toList().forEach { id ->
            val tool = byId[id] ?: return@forEach
            key(id) {
                val dragging = draggingId == id
                val hidden = id in G.hiddenTools
                val contentAlpha = if (hidden) 0.4f else 1f
                val dragZone = Modifier.pointerInput(id) {
                    fun finish() {
                        draggingId = null
                        dragY = 0f
                        commitOrder()
                    }
                    detectDragGesturesAfterLongPress(
                        onDragStart = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            draggingId = id
                            dragY = 0f
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            dragY += amount.y
                            val current = ids.indexOf(id)
                            val target = (current + (dragY / rowPx).roundToInt()).coerceIn(0, ids.lastIndex)
                            if (target != current) {
                                ids.add(target, ids.removeAt(current))
                                dragY -= (target - current) * rowPx
                            }
                            val now = ids.indexOf(id)
                            dragY = dragY.coerceIn(-now * rowPx, (ids.lastIndex - now) * rowPx)
                        },
                        onDragEnd = { finish() },
                        onDragCancel = { finish() }
                    )
                }
                Row(
                    Modifier.fillMaxWidth().height(TOOL_ROW_HEIGHT)
                        .zIndex(if (dragging) 1f else 0f)
                        .graphicsLayer {
                            translationY = if (dragging) dragY else 0f
                            scaleX = if (dragging) 1.03f else 1f
                            scaleY = if (dragging) 1.03f else 1f
                        }
                        .padding(vertical = 3.dp)
                        .clip(ToolRowShape)
                        .background(if (dragging) G.yellow.copy(alpha = 0.24f) else G.fg.copy(alpha = 0.07f))
                        .border(1.dp, if (dragging) G.yellow.copy(alpha = 0.8f) else G.fg.copy(alpha = 0.16f), ToolRowShape),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        Modifier.weight(1f).fillMaxHeight().then(dragZone),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.width(44.dp), contentAlignment = Alignment.Center) {
                            ToolGlyph(tool, G.fg.copy(alpha = contentAlpha), 20.dp)
                        }
                        Text(
                            tool.name,
                            color = G.fg.copy(alpha = contentAlpha),
                            fontSize = 14.sp,
                            maxLines = 1,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Box(
                        Modifier.width(44.dp).fillMaxHeight().clickable {
                            val hiddenNow = G.hiddenTools
                            val next = when {
                                id in hiddenNow -> hiddenNow - id
                                ids.count { it !in hiddenNow } <= 1 -> hiddenNow
                                else -> hiddenNow + id
                            }
                            G.hiddenTools = next
                            UiPrefs.saveHidden(context, next)
                        },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (hidden) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (hidden) "Show ${tool.name}" else "Hide ${tool.name}",
                            tint = if (hidden) G.fg.copy(alpha = 0.4f) else G.yellow,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Box(
                        Modifier.width(40.dp).fillMaxHeight().then(dragZone),
                        contentAlignment = Alignment.Center
                    ) {
                        GripDots(if (dragging) G.yellow else if (hidden) G.fg.copy(alpha = 0.4f) else G.yellow.copy(alpha = 0.85f))
                    }
                }
            }
        }
    }
    SettingsPill(
        title = "Reset toolbar order",
        onClick = {
            ids.clear()
            ids.addAll(tools.map { it.id })
            G.toolbarOrder = emptyList()
            G.hiddenTools = emptySet()
            UiPrefs.saveOrder(context, emptyList())
            UiPrefs.saveHidden(context, emptySet())
        }
    )
}
