package com.nejuni.umeos

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Webhook
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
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
    private const val KEY_PILL_STRENGTH = "pill_color_strength"
    private const val KEY_ORDER = "toolbar_order"
    private const val KEY_HIDDEN = "toolbar_hidden"
    private const val KEY_DISABLE_ALL = "disable_all_anim"
    private const val KEY_DISABLE_DOCK = "disable_dock_anim"
    private const val KEY_DISABLE_SWITCH = "disable_switch_anim"
    private const val KEY_DISABLE_BLUR = "disable_glass_blur"
    private const val KEY_DISABLE_BOUNCE = "disable_touch_bounce"
    private const val KEY_LOW_RAM = "low_ram_mode"

    fun load(context: Context) {
        val sp = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        G.glassLevel = sp.getFloat(KEY_GLASS, G.GLASS_DEFAULT).coerceIn(0f, 2f)
        G.pillColorStrength = sp.getFloat(KEY_PILL_STRENGTH, G.PILL_STRENGTH_DEFAULT).coerceIn(0.35f, 1.50f)
        G.disableAllAnimations = sp.getBoolean(KEY_DISABLE_ALL, false)
        G.disableDockAnimation = sp.getBoolean(KEY_DISABLE_DOCK, false)
        G.disableSwitchAnimation = sp.getBoolean(KEY_DISABLE_SWITCH, false)
        G.disableGlassBlur = sp.getBoolean(KEY_DISABLE_BLUR, false)
        G.disableTouchBounce = sp.getBoolean(KEY_DISABLE_BOUNCE, false)
        G.lowRamMode = sp.getBoolean(KEY_LOW_RAM, false)
        ThumbnailCache.setLowMemory(G.lowRamMode)
        G.toolbarOrder = sp.getString(KEY_ORDER, null)
            ?.split(",")?.filter { it.isNotBlank() } ?: emptyList()
        G.hiddenTools = sp.getString(KEY_HIDDEN, null)
            ?.split(",")?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
    }

    fun saveGlass(context: Context, level: Float) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putFloat(KEY_GLASS, level).apply()
    }

    fun savePillStrength(context: Context, strength: Float) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putFloat(KEY_PILL_STRENGTH, strength).apply()
    }

    fun saveDisableAll(context: Context, v: Boolean) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean(KEY_DISABLE_ALL, v).apply()
    }

    fun saveDisableDock(context: Context, v: Boolean) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean(KEY_DISABLE_DOCK, v).apply()
    }

    fun saveDisableSwitch(context: Context, v: Boolean) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean(KEY_DISABLE_SWITCH, v).apply()
    }

    fun saveDisableBlur(context: Context, v: Boolean) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean(KEY_DISABLE_BLUR, v).apply()
    }

    fun saveDisableBounce(context: Context, v: Boolean) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean(KEY_DISABLE_BOUNCE, v).apply()
    }

    fun saveLowRam(context: Context, v: Boolean) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean(KEY_LOW_RAM, v).apply()
        ThumbnailCache.setLowMemory(v)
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

/**
 * Full iOS 26/27 Liquid Glass grouped Settings slide-up sheet overlay matching Screenshots #1 and #2.
 * Automatically inherits [G.palette] across Pure Liquid and all 19 other themes.
 */
@Composable
internal fun SettingsSheet(
    user: User?,
    baseUrl: String,
    api: MemosApi?,
    media: MediaLoader?,
    localMode: Boolean,
    offlineMode: Boolean,
    generalSetting: GeneralUserSetting,
    editorSetting: EditorUserSetting,
    tagsSetting: TagsSetting,
    tagCounts: Map<String, Int>,
    spaces: List<Space>,
    memoViews: List<MemoView>,
    unreadNotificationCount: Int,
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
    initialExpandedSection: String? = null,
    onClose: () -> Unit,
    onTheme: (Palette) -> Unit,
    onUserUpdated: (User) -> Unit,
    onGeneralSettingUpdated: (GeneralUserSetting) -> Unit,
    onEditorSettingUpdated: (EditorUserSetting) -> Unit,
    onTagsSettingUpdated: (TagsSetting) -> Unit,
    onSpacesUpdated: (List<Space>) -> Unit,
    onViewsUpdated: (List<MemoView>) -> Unit,
    onApplyView: (MemoView) -> Unit,
    onSelectTag: (String) -> Unit,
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
    onSignOut: (revokePatName: String?) -> Unit
) {
    BackHandler { onClose() }
    val palette = G.palette
    val canvasBg = if (palette.isPureLiquid) palette.bg0H else palette.bg0
    val anim = remember { Animatable(if (G.animTransitions) 0f else 1f) }
    LaunchedEffect(G.animTransitions) {
        if (!G.animTransitions) anim.snapTo(1f)
        else anim.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 380f))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f * anim.value))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = (1f - anim.value) * 90f
                    alpha = anim.value
                }
                .background(canvasBg)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Centered iOS sheet header + circular glass 'X' button (matching Screenshots #1 & #2)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Text(
                    text = "Settings",
                    color = G.fg,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.Center)
                )
                LiquidCircleButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Close settings",
                    onClick = onClose,
                    size = 36.dp,
                    iconSize = 19.dp,
                    modifier = Modifier.align(Alignment.CenterEnd)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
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
                    tagCounts = tagCounts,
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
                    showInlineBackHeader = false,
                    initialExpandedSection = initialExpandedSection,
                    onBack = onClose,
                    onTheme = onTheme,
                    onUserUpdated = onUserUpdated,
                    onGeneralSettingUpdated = onGeneralSettingUpdated,
                    onEditorSettingUpdated = onEditorSettingUpdated,
                    onTagsSettingUpdated = onTagsSettingUpdated,
                    onSpacesUpdated = onSpacesUpdated,
                    onViewsUpdated = onViewsUpdated,
                    onApplyView = onApplyView,
                    onSelectTag = onSelectTag,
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
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/**
 * The complete Settings UI laid out in iOS-style grouped cards, uppercase section titles,
 * hairline separators, and physical Liquid Glass switches & sliders.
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
    showInlineBackHeader: Boolean = true,
    initialExpandedSection: String? = null,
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
    onExportServer: () -> Unit = {},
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

    var openSection by remember(initialExpandedSection) { mutableStateOf(initialExpandedSection) }
    fun toggle(key: String) { openSection = if (openSection == key) null else key }

    var showTagRulesDialog by remember { mutableStateOf(false) }
    var showTagCloudDialog by remember { mutableStateOf(false) }
    var showSpacesDialog by remember { mutableStateOf(false) }
    var showAttachmentsDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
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

    if (showInlineBackHeader) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(Glass.small)
                .clickable(onClick = onBack)
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = G.yellow, modifier = Modifier.size(18.dp))
            Text("Settings", color = G.yellow, style = MaterialTheme.typography.titleMedium)
        }
    }

    // ---- Profile Card (Screenshot #2 top card) ----
    if (user != null) {
        val statusText = when {
            localMode -> "Local Only"
            offlineMode -> "Offline"
            else -> "Connected"
        }
        val statusTint = when {
            localMode -> G.fg4
            offlineMode -> G.orange
            else -> G.green
        }
        LiquidSettingsCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { toggle("account") }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(modifier = Modifier.size(56.dp)) {
                    val avBmp = avatarBitmap
                    if (avBmp != null) {
                        Image(
                            bitmap = avBmp.asImageBitmap(),
                            contentDescription = "Avatar",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clip(CircleShape).border(1.dp, G.fg.copy(alpha = 0.14f), CircleShape)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(G.bg2)
                                .border(1.dp, G.fg.copy(alpha = 0.12f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.AccountCircle, null, tint = G.yellow, modifier = Modifier.size(34.dp))
                        }
                    }
                    if (online) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(G.yellow)
                                .border(1.5.dp, G.bg1, CircleShape)
                                .clickable { avatarPicker.launch("image/*") },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.CameraAlt, "Change avatar", tint = G.onAccent, modifier = Modifier.size(12.dp))
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = user.displayName.ifBlank { user.username },
                            color = G.fg,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(statusTint.copy(alpha = 0.16f))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(statusText, color = statusTint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Text(
                        text = if (online) "@${user.username} · ${user.role}" else baseUrl.ifBlank { "Stored on this device" },
                        color = G.fg4,
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                LiquidSettingsChevron(rotated = openSection == "account")
            }

            if (openSection == "account") {
                LiquidSettingsDivider()
                var disp by remember(user) { mutableStateOf(user.displayName) }
                var email by remember(user) { mutableStateOf(user.email) }
                var desc by remember(user) { mutableStateOf(user.description) }
                var newPass by remember { mutableStateOf("") }
                var msg by remember { mutableStateOf("") }
                var err by remember { mutableStateOf("") }
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (user.createTime.isNotBlank()) {
                        Text("Joined ${user.createTime.take(10)}", color = G.gray, fontSize = 12.sp)
                    }
                    if (online) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassPillButton("Set avatar", { avatarPicker.launch("image/*") }, color = G.aqua, height = 34.dp)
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
                                }, color = G.fg4, tint = G.bg2, height = 34.dp)
                            }
                        }
                        OutlinedTextField(disp, { disp = it }, label = { Text("Display name") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(desc, { desc = it }, label = { Text("Bio / description") }, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(newPass, { newPass = it }, label = { Text("New password (optional)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
                        if (err.isNotBlank()) Text(err, color = G.red, fontSize = 12.sp)
                        if (msg.isNotBlank()) Text(msg, color = G.green, fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            }, color = G.yellow, height = 36.dp)
                            GlassPillButton("Delete account", { showDeleteAccountConfirm = true }, color = G.red, height = 36.dp)
                        }
                    }
                    GlassPillButton("Sign out", { onSignOut(null) }, color = G.orange, height = 36.dp)
                }
            }
        }
    }

    // ---- Section 1: APPEARANCE (Screenshot #2) ----
    Column {
        LiquidSectionTitle("Appearance")
        LiquidSettingsCard {
            LiquidSettingsRow(
                icon = Icons.Rounded.Palette,
                iconTint = G.yellow,
                title = "Theme",
                trailingText = G.palette.name,
                expanded = openSection == "theme",
                onClick = { toggle("theme") },
                trailingContent = {
                    Box(
                        Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(G.yellow)
                            .border(1.dp, G.fg.copy(alpha = 0.45f), CircleShape)
                    )
                }
            )
            if (openSection == "theme") {
                LiquidSettingsDivider(indented = true)
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Themes.all.forEach { theme ->
                        val active = theme.id == G.palette.id
                        val accent = if (active) G.yellow else G.fg4
                        Row(
                            Modifier
                                .liquidPressScale(target = 0.94f)
                                .clip(Glass.pill)
                                .background(G.pillBg(accent, active = active))
                                .border(0.9.dp, G.pillBorder(accent, active = active), Glass.pill)
                                .clickable { onTheme(theme) }
                                .padding(horizontal = 11.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                Modifier
                                    .size(11.dp)
                                    .clip(CircleShape)
                                    .background(if (theme.isPureLiquid) theme.green else theme.yellow)
                                    .border(1.dp, theme.bg0.copy(alpha = 0.7f), CircleShape)
                            )
                            Text(
                                theme.name,
                                color = if (active) G.pillText(G.yellow, active = true) else G.fg,
                                fontSize = 12.5.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            LiquidSettingsDivider(indented = true)

            val percent = (G.glassLevel * 100f).roundToInt()
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Liquid Glass intensity", color = G.fg, fontSize = 15.5.sp, modifier = Modifier.weight(1f))
                    Text(
                        if (percent == (G.GLASS_DEFAULT * 100f).roundToInt()) "$percent% · Default" else "$percent%",
                        color = G.yellow,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                LiquidSlider(
                    value = G.glassLevel,
                    onValueChange = { G.glassLevel = it },
                    onValueChangeFinished = { UiPrefs.saveGlass(context, G.glassLevel) },
                    valueRange = 0f..2f
                )
                if (percent != (G.GLASS_DEFAULT * 100f).roundToInt()) {
                    Text(
                        "Reset to ${(G.GLASS_DEFAULT * 100f).roundToInt()}%",
                        color = G.yellow,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.clickable {
                            G.glassLevel = G.GLASS_DEFAULT
                            UiPrefs.saveGlass(context, G.GLASS_DEFAULT)
                        }
                    )
                }
            }

            LiquidSettingsDivider(indented = true)

            val pillPct = (G.pillColorStrength * 100f).roundToInt()
            var previewSwitchOn by remember { mutableStateOf(true) }
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Pill & accent color strength", color = G.fg, fontSize = 15.5.sp, modifier = Modifier.weight(1f))
                    Text(
                        if (pillPct == (G.PILL_STRENGTH_DEFAULT * 100f).roundToInt()) "$pillPct% · Default" else "$pillPct%",
                        color = G.pillText(G.yellow, active = true),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                LiquidSlider(
                    value = G.pillColorStrength,
                    onValueChange = { G.pillColorStrength = it },
                    onValueChangeFinished = { UiPrefs.savePillStrength(context, G.pillColorStrength) },
                    valueRange = 0.35f..1.50f
                )
                if (pillPct != (G.PILL_STRENGTH_DEFAULT * 100f).roundToInt()) {
                    Text(
                        "Reset to ${(G.PILL_STRENGTH_DEFAULT * 100f).roundToInt()}%",
                        color = G.yellow,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.clickable {
                            G.pillColorStrength = G.PILL_STRENGTH_DEFAULT
                            UiPrefs.savePillStrength(context, G.PILL_STRENGTH_DEFAULT)
                        }
                    )
                }

                // Live preview card reacting instantaneously to Theme, Glass Intensity, Pill Strength, & Animation toggles
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(G.bg0.copy(alpha = 0.65f))
                        .border(0.75.dp, G.fg.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Live UI preview", color = G.fg4, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        LiquidSwitch(
                            checked = previewSwitchOn,
                            onCheckedChange = { previewSwitchOn = it }
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Pinned" to G.yellow, "#work" to G.aqua, "Public" to G.green).forEach { (label, col) ->
                            Box(
                                Modifier
                                    .clip(Glass.pill)
                                    .background(G.pillBg(col, active = true))
                                    .border(0.85.dp, G.pillBorder(col, active = true), Glass.pill)
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(label, color = G.pillText(col, active = true), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Box(
                            Modifier
                                .clip(Glass.pill)
                                .background(G.pillBg(G.yellow, active = false, enabled = false))
                                .border(0.85.dp, G.pillBorder(G.yellow, active = false, enabled = false), Glass.pill)
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("Disabled", color = G.pillText(G.yellow, active = false, enabled = false), fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf(Icons.Rounded.PushPin to G.yellow, Icons.Rounded.DeleteOutline to G.red).forEach { (ic, tint) ->
                            Box(
                                Modifier
                                    .size(30.dp)
                                    .clip(Glass.pill)
                                    .background(G.badgeBg(tint))
                                    .border(0.8.dp, G.pillBorder(tint, active = true), Glass.pill),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(ic, null, tint = G.pillText(tint, active = true), modifier = Modifier.size(15.dp))
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Row(
                            Modifier
                                .clip(Glass.pill)
                                .background(G.bg0H.copy(alpha = 0.88f))
                                .background(G.pillBg(G.yellow, active = true))
                                .border(0.85.dp, G.pillBorder(G.yellow, active = true), Glass.pill)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.VisibilityOff, null, tint = G.pillText(G.yellow, active = true), modifier = Modifier.size(13.dp))
                            Text("Tap to reveal", color = G.pillText(G.yellow, active = true), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            LiquidSettingsDivider(indented = true)

            LiquidSettingsRow(
                icon = Icons.Rounded.Tune,
                iconTint = G.aqua,
                title = "Editor toolbar order",
                trailingText = "${visibleTools().size} active",
                expanded = openSection == "toolbar",
                onClick = { toggle("toolbar") }
            )
            if (openSection == "toolbar") {
                LiquidSettingsDivider(indented = true)
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ToolbarOrderEditor()
                }
            }
        }
    }

    // ---- Section 1B: DISABLE ANIMATIONS (Battery & RAM) ----
    Column {
        LiquidSectionTitle("Disable animations")
        LiquidSettingsCard {
            LiquidSettingsRow(
                icon = Icons.Rounded.Speed,
                iconTint = G.orange,
                title = "Disable animations",
                subtitle = if (G.disableAllAnimations) "All animations disabled" else "Battery & RAM optimization options",
                expanded = openSection == "animations",
                onClick = { toggle("animations") }
            )
            if (openSection == "animations") {
                LiquidSettingsDivider(indented = true)
                LiquidSettingsSwitchRow(
                    title = "Disable all animations",
                    subtitle = "Turns off dock springs, toggle droplets, press bounce, and sheet slides",
                    checked = G.disableAllAnimations,
                    onCheckedChange = { v ->
                        G.disableAllAnimations = v
                        UiPrefs.saveDisableAll(context, v)
                    }
                )
                LiquidSettingsDivider()
                LiquidSettingsSwitchRow(
                    title = "Disable bottom dock animation",
                    subtitle = "Instant pill switch without sliding lens spring",
                    checked = G.disableAllAnimations || G.disableDockAnimation,
                    enabled = !G.disableAllAnimations,
                    onCheckedChange = { v ->
                        G.disableDockAnimation = v
                        UiPrefs.saveDisableDock(context, v)
                    }
                )
                LiquidSettingsDivider()
                LiquidSettingsSwitchRow(
                    title = "Disable switch droplet animation",
                    subtitle = "Skips AGSL refraction shader on toggles to save GPU power",
                    checked = G.disableAllAnimations || G.disableSwitchAnimation,
                    enabled = !G.disableAllAnimations,
                    onCheckedChange = { v ->
                        G.disableSwitchAnimation = v
                        UiPrefs.saveDisableSwitch(context, v)
                    }
                )
                LiquidSettingsDivider()
                LiquidSettingsSwitchRow(
                    title = "Disable touch bounce & micro-drag",
                    subtitle = "Removes press squeeze and floating button drag physics",
                    checked = G.disableAllAnimations || G.disableTouchBounce,
                    enabled = !G.disableAllAnimations,
                    onCheckedChange = { v ->
                        G.disableTouchBounce = v
                        UiPrefs.saveDisableBounce(context, v)
                    }
                )
                LiquidSettingsDivider()
                LiquidSettingsSwitchRow(
                    title = "Disable glass blur & backdrop orbs",
                    subtitle = "Disables window behind-blur, note blur GPU pass, and backdrop glow orbs",
                    checked = G.disableGlassBlur,
                    onCheckedChange = { v ->
                        G.disableGlassBlur = v
                        UiPrefs.saveDisableBlur(context, v)
                    }
                )
                LiquidSettingsDivider()
                LiquidSettingsSwitchRow(
                    title = "Reduce image RAM usage",
                    subtitle = "Downscales thumbnails and shrinks in-memory bitmap cache from 24 MB to 8 MB",
                    checked = G.lowRamMode,
                    onCheckedChange = { v ->
                        G.lowRamMode = v
                        UiPrefs.saveLowRam(context, v)
                    }
                )
            }
        }
    }

    // ---- Section 2: CACHE & DRAFTS ----
    Column {
        LiquidSectionTitle(
            text = "Offline cache & drafts",
            trailing = "$cachedNoteCount notes · ${formatAttachmentSize(cacheBytes)}"
        )
        LiquidSettingsCard {
            LiquidSettingsSwitchRow(
                title = "Auto-cache browsed notes",
                subtitle = if (autoCacheAllNotes) "Caches all loaded feed & search notes plus opened notes"
                else "Only notes you open are saved for offline viewing and editing",
                checked = autoCacheAllNotes,
                onCheckedChange = onToggleAutoCacheAllNotes
            )
            LiquidSettingsDivider()
            LiquidSettingsSwitchRow(
                title = "Auto-save unsaved drafts",
                subtitle = "Protects typing against accidental close or background kill",
                checked = autoSaveDrafts,
                onCheckedChange = onToggleAutoSaveDrafts
            )
            LiquidSettingsDivider()
            LiquidSettingsRow(
                title = "Clear unmodified cache",
                subtitle = buildString {
                    append("$cachedNoteCount cached")
                    if (pendingEditCount > 0) append(" · $pendingEditCount pending sync")
                    if (conflictCount > 0) append(" · $conflictCount conflict(s)")
                },
                trailingText = formatAttachmentSize(cacheBytes),
                titleColor = G.aqua,
                onClick = onClearUnmodifiedCache
            )
            if (hasSavedDraft) {
                LiquidSettingsDivider()
                LiquidSettingsRow(
                    title = "Discard saved editor draft",
                    titleColor = G.red,
                    onClick = onDiscardSavedDraft
                )
            }
        }
        LiquidSectionFooter("Unmodified opened media stays cached up to 150 MB. Pending offline edits are never cleared automatically.")
    }

    // ---- Section 3: MEMOS PREFERENCES ----
    Column {
        LiquidSectionTitle("Memos preferences", trailing = generalSetting.memoVisibility)
        var prefErr by remember { mutableStateOf("") }
        LiquidSettingsCard {
            if (online) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Default visibility", color = G.fg4, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("PRIVATE", "PROTECTED", "PUBLIC").forEach { vis ->
                            val active = generalSetting.memoVisibility == vis
                            val accent = if (active) G.yellow else G.fg4
                            Box(
                                Modifier
                                    .liquidPressScale(target = 0.94f)
                                    .clip(Glass.pill)
                                    .background(G.pillBg(accent, active = active))
                                    .border(0.9.dp, G.pillBorder(accent, active = active), Glass.pill)
                                    .clickable {
                                        scope.launch {
                                            prefErr = ""
                                            runCatching {
                                                val updated = api!!.updateUserGeneralSetting(user!!.username, generalSetting.copy(memoVisibility = vis))
                                                onGeneralSettingUpdated(updated)
                                            }.onFailure { prefErr = friendlyMessage(it) }
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(vis, color = if (active) G.pillText(G.yellow, active = true) else G.fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                LiquidSettingsDivider()
                LiquidSettingsSwitchRow(
                    title = "Markdown source mode",
                    subtitle = "Server editor preference",
                    checked = editorSetting.sourceMode,
                    onCheckedChange = { checked ->
                        scope.launch {
                            prefErr = ""
                            runCatching {
                                val updated = api!!.updateUserEditorSetting(user!!.username, checked)
                                onEditorSettingUpdated(updated)
                            }.onFailure { prefErr = friendlyMessage(it) }
                        }
                    }
                )
                LiquidSettingsDivider()
                LiquidSettingsSwitchRow(
                    title = "Send EXIF metadata on upload",
                    checked = generalSetting.saveMediaMetadata,
                    onCheckedChange = { checked ->
                        scope.launch {
                            prefErr = ""
                            runCatching {
                                val updated = api!!.updateUserGeneralSetting(user!!.username, generalSetting.copy(saveMediaMetadata = checked))
                                onGeneralSettingUpdated(updated)
                            }.onFailure { prefErr = friendlyMessage(it) }
                        }
                    }
                )
                LiquidSettingsDivider()
            }
            LiquidSettingsSwitchRow(
                title = "Insert ![](file/attachments/…) on upload",
                checked = autoInsertAttachmentMd,
                onCheckedChange = onToggleAutoInsertMd
            )
            if (prefErr.isNotBlank()) {
                Text(prefErr, color = G.red, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
        }
    }

    // ---- Section 4: LIVE UPDATES ----
    Column {
        LiquidSectionTitle(
            text = "Live sync",
            trailing = if (!sseEnabled) "Off" else if (sseConnected) "SSE live" else "Polling"
        )
        LiquidSettingsCard {
            LiquidSettingsSwitchRow(
                title = "SSE live stream (/api/sse)",
                checked = sseEnabled,
                onCheckedChange = onToggleSse
            )
            LiquidSettingsDivider()
            LiquidSettingsSwitchRow(
                title = "Polling fallback (30s)",
                checked = pollingFallback,
                onCheckedChange = onTogglePolling
            )
        }
        LiquidSectionFooter(
            if (sseConnected) "Connected to server SSE stream." else "Using manual refresh" + if (pollingFallback) " + 30s polling." else "."
        )
    }

    // ---- Section 5: WORKSPACE & TAGS ----
    Column {
        LiquidSectionTitle("Workspace & tags")
        LiquidSettingsCard {
            LiquidSettingsRow(
                icon = Icons.Rounded.Label,
                iconTint = G.aqua,
                title = "Tags & rules",
                trailingText = "${tagCounts.size} tags",
                expanded = openSection == "tags",
                onClick = { toggle("tags") }
            )
            if (openSection == "tags") {
                LiquidSettingsDivider(indented = true)
                Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassPillButton("Tag cloud (${tagCounts.size})", { showTagCloudDialog = true }, color = G.aqua, height = 36.dp)
                    if (online) {
                        GlassPillButton("Edit tag rules (${tagsSetting.tags.size})", { showTagRulesDialog = true }, color = G.yellow, height = 36.dp)
                    }
                }
            }

            if (online) {
                LiquidSettingsDivider(indented = true)
                LiquidSettingsRow(
                    icon = Icons.Rounded.Group,
                    iconTint = G.purple,
                    title = "Spaces",
                    trailingText = "${spaces.size} joined",
                    showChevron = true,
                    onClick = { showSpacesDialog = true }
                )

                LiquidSettingsDivider(indented = true)
                LiquidSettingsRow(
                    icon = Icons.Rounded.Bookmarks,
                    iconTint = G.yellow,
                    title = "Saved filters (Views)",
                    trailingText = "${memoViews.size}",
                    expanded = openSection == "views",
                    onClick = { toggle("views") }
                )
                if (openSection == "views") {
                    LiquidSettingsDivider(indented = true)
                    var newTitle by remember { mutableStateOf("") }
                    var newFilter by remember { mutableStateOf("") }
                    var newEmoji by remember { mutableStateOf("📌") }
                    var editingView by remember { mutableStateOf<MemoView?>(null) }
                    var err by remember { mutableStateOf("") }
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (err.isNotBlank()) Text(err, color = G.red, fontSize = 12.sp)
                        memoViews.forEachIndexed { idx, view ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f).clickable { onApplyView(view); onBack() }) {
                                    Text("${view.icon?.emoji.orEmpty()} ${view.title}".trim(), color = G.fg, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                    Text(view.filter, color = G.gray, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(onClick = {
                                    editingView = view; newTitle = view.title; newFilter = view.filter; newEmoji = view.icon?.emoji ?: "📌"
                                }, modifier = Modifier.size(30.dp)) { Icon(Icons.Rounded.Edit, "Edit view", tint = G.aqua, modifier = Modifier.size(16.dp)) }
                                if (idx > 0) {
                                    IconButton(onClick = {
                                        val reordered = memoViews.toMutableList().apply { add(idx - 1, removeAt(idx)) }
                                        scope.launch {
                                            runCatching { onViewsUpdated(api!!.reorderMemoViews(user!!.username, reordered.map { it.name })) }
                                                .onFailure { err = friendlyMessage(it) }
                                        }
                                    }, modifier = Modifier.size(30.dp)) { Icon(Icons.Rounded.ArrowUpward, "Move up", tint = G.fg4, modifier = Modifier.size(16.dp)) }
                                }
                                if (idx < memoViews.lastIndex) {
                                    IconButton(onClick = {
                                        val reordered = memoViews.toMutableList().apply { add(idx + 1, removeAt(idx)) }
                                        scope.launch {
                                            runCatching { onViewsUpdated(api!!.reorderMemoViews(user!!.username, reordered.map { it.name })) }
                                                .onFailure { err = friendlyMessage(it) }
                                        }
                                    }, modifier = Modifier.size(30.dp)) { Icon(Icons.Rounded.ArrowDownward, "Move down", tint = G.fg4, modifier = Modifier.size(16.dp)) }
                                }
                                IconButton(onClick = {
                                    scope.launch {
                                        runCatching {
                                            api!!.deleteMemoView(view.name)
                                            onViewsUpdated(memoViews.filterNot { it.name == view.name })
                                        }.onFailure { err = friendlyMessage(it) }
                                    }
                                }, modifier = Modifier.size(30.dp)) { Icon(Icons.Rounded.DeleteOutline, "Delete view", tint = G.red, modifier = Modifier.size(16.dp)) }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(newEmoji, { newEmoji = it }, label = { Text("Icon") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.width(64.dp))
                            OutlinedTextField(newTitle, { newTitle = it }, label = { Text("Title") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.weight(1f))
                        }
                        OutlinedTextField(newFilter, { newFilter = it }, label = { Text("CEL filter") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            }, color = G.yellow, enabled = newTitle.isNotBlank() && newFilter.isNotBlank(), height = 36.dp)
                            if (editingView != null) {
                                GlassPillButton("Cancel", { editingView = null; newTitle = ""; newFilter = "" }, color = G.fg4, height = 36.dp)
                            }
                        }
                    }
                }

                if (media != null) {
                    LiquidSettingsDivider(indented = true)
                    LiquidSettingsRow(
                        icon = Icons.Rounded.AttachFile,
                        iconTint = G.orange,
                        title = "All attachments",
                        showChevron = true,
                        onClick = { showAttachmentsDialog = true }
                    )
                }
            }
        }
    }

    // ---- Section 6: SECURITY, NOTIFICATIONS & WEBHOOKS (online only) ----
    if (online) {
        Column {
            LiquidSectionTitle("Security & integrations")
            LiquidSettingsCard {
                LiquidSettingsRow(
                    icon = Icons.Rounded.Notifications,
                    iconTint = G.red,
                    title = "Notifications & invites",
                    trailingText = if (unreadNotificationCount > 0) "$unreadNotificationCount unread" else null,
                    expanded = openSection == "notifs",
                    onClick = { toggle("notifs") }
                )
                if (openSection == "notifs") {
                    LiquidSettingsDivider(indented = true)
                    var notifs by remember { mutableStateOf<List<UserNotification>>(emptyList()) }
                    var invites by remember { mutableStateOf<List<SpaceInvitation>>(emptyList()) }
                    var err by remember { mutableStateOf("") }
                    LaunchedEffect(Unit) {
                        runCatching {
                            notifs = api!!.listNotifications(user!!.username)
                            invites = runCatching { api.listUserSpaceInvitations(user.username) }.getOrDefault(emptyList())
                        }.onFailure { err = friendlyMessage(it) }
                    }
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (err.isNotBlank()) Text(err, color = G.red, fontSize = 12.sp)
                        invites.forEach { inv ->
                            Column(Modifier.fillMaxWidth().background(G.aqua.copy(alpha = 0.12f), Glass.small).padding(10.dp)) {
                                Text("Space invite: ${inv.space?.title ?: inv.name} (${inv.role})", color = G.aqua, fontSize = 12.5.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                                    GlassPillButton("Accept", {
                                        scope.launch {
                                            runCatching {
                                                api!!.acceptSpaceInvitation(inv.name)
                                                invites = invites.filterNot { it.name == inv.name }
                                                onSpacesUpdated(api.listSpaces())
                                            }.onFailure { err = friendlyMessage(it) }
                                        }
                                    }, color = G.green, height = 32.dp)
                                    GlassPillButton("Decline", {
                                        scope.launch {
                                            runCatching {
                                                api!!.declineSpaceInvitation(inv.name)
                                                invites = invites.filterNot { it.name == inv.name }
                                            }.onFailure { err = friendlyMessage(it) }
                                        }
                                    }, color = G.red, height = 32.dp)
                                }
                            }
                        }
                        if (notifs.isEmpty() && invites.isEmpty()) Text("No notifications.", color = G.gray, fontSize = 12.5.sp)
                        notifs.forEach { n ->
                            val targetMemo = n.memoComment?.memo ?: n.memoMention?.memo.orEmpty()
                            val snippet = n.memoComment?.memoSnippet ?: n.memoMention?.memoSnippet ?: n.spaceInvitation?.space?.title.orEmpty()
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f).clickable(enabled = targetMemo.isNotBlank()) {
                                    onOpenMemoName(targetMemo); onBack()
                                }) {
                                    Text("${n.type} · ${n.status}", color = if (n.status == "UNREAD") G.yellow else G.gray, fontSize = 11.5.sp)
                                    Text(snippet.ifBlank { n.sender }, color = G.fg, fontSize = 12.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                if (n.status == "UNREAD") {
                                    IconButton(onClick = {
                                        scope.launch {
                                            runCatching {
                                                val updated = api!!.updateNotificationStatus(n.name, "ARCHIVED")
                                                notifs = notifs.map { if (it.name == n.name) updated else it }
                                            }.onFailure { err = friendlyMessage(it) }
                                        }
                                    }) { Icon(Icons.Rounded.Check, "Mark read", tint = G.green, modifier = Modifier.size(18.dp)) }
                                }
                                IconButton(onClick = {
                                    scope.launch {
                                        runCatching {
                                            api!!.deleteNotification(n.name)
                                            notifs = notifs.filterNot { it.name == n.name }
                                        }.onFailure { err = friendlyMessage(it) }
                                    }
                                }) { Icon(Icons.Rounded.DeleteOutline, "Delete", tint = G.red, modifier = Modifier.size(18.dp)) }
                            }
                        }
                    }
                }

                LiquidSettingsDivider(indented = true)
                LiquidSettingsRow(
                    icon = Icons.Rounded.Key,
                    iconTint = G.yellow,
                    title = "Access tokens (PAT)",
                    expanded = openSection == "pats",
                    onClick = { toggle("pats") }
                )
                if (openSection == "pats") {
                    LiquidSettingsDivider(indented = true)
                    var pats by remember { mutableStateOf<List<PersonalAccessToken>>(emptyList()) }
                    var newDesc by remember { mutableStateOf("umeos Android") }
                    var days by remember { mutableStateOf("90") }
                    var mintedToken by remember { mutableStateOf("") }
                    var err by remember { mutableStateOf("") }
                    LaunchedEffect(Unit) {
                        runCatching { pats = api!!.listPersonalAccessTokens(user!!.username) }.onFailure { err = friendlyMessage(it) }
                    }
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (err.isNotBlank()) Text(err, color = G.red, fontSize = 12.sp)
                        if (mintedToken.isNotBlank()) {
                            Column(Modifier.fillMaxWidth().background(G.green.copy(alpha = 0.14f), Glass.small).padding(10.dp)) {
                                Text("Copy token now (shown once):", color = G.green, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                Text(mintedToken, color = G.fg, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
                                Spacer(Modifier.height(6.dp))
                                GlassPillButton("Copy token", { clip.setText(AnnotatedString(mintedToken)) }, icon = Icons.Rounded.ContentCopy, color = G.green, height = 32.dp)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(newDesc, { newDesc = it }, label = { Text("Description") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.weight(1f))
                            OutlinedTextField(days, { days = it }, label = { Text("Days") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.width(72.dp))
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
                        }, color = G.yellow, height = 36.dp)
                        pats.forEach { pat ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(pat.description.ifBlank { pat.name.substringAfterLast('/') }, color = G.fg, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("Last used: ${pat.lastUseTime?.take(10) ?: "never"} · Exp: ${pat.expireTime?.take(10) ?: "never"}", color = G.gray, fontSize = 10.5.sp)
                                }
                                IconButton(onClick = {
                                    scope.launch {
                                        runCatching {
                                            api!!.deletePersonalAccessToken(pat.name)
                                            pats = pats.filterNot { it.name == pat.name }
                                        }.onFailure { err = friendlyMessage(it) }
                                    }
                                }) { Icon(Icons.Rounded.DeleteOutline, "Revoke", tint = G.red, modifier = Modifier.size(18.dp)) }
                            }
                        }
                    }
                }

                LiquidSettingsDivider(indented = true)
                LiquidSettingsRow(
                    icon = Icons.Rounded.Link,
                    iconTint = G.blue,
                    title = "Linked identities (SSO)",
                    expanded = openSection == "sso",
                    onClick = { toggle("sso") }
                )
                if (openSection == "sso") {
                    LiquidSettingsDivider(indented = true)
                    var linked by remember { mutableStateOf<List<LinkedIdentity>>(emptyList()) }
                    var idps by remember { mutableStateOf<List<IdentityProvider>>(emptyList()) }
                    var err by remember { mutableStateOf("") }
                    LaunchedEffect(Unit) {
                        runCatching {
                            linked = api!!.listLinkedIdentities(user!!.username)
                            idps = runCatching { api.identityProviders() }.getOrDefault(emptyList())
                        }.onFailure { err = friendlyMessage(it) }
                    }
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (err.isNotBlank()) Text(err, color = G.red, fontSize = 12.sp)
                        if (linked.isEmpty()) Text("No linked SSO accounts.", color = G.gray, fontSize = 12.5.sp)
                        linked.forEach { li ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(li.identityProvider.removePrefix("identity-providers/"), color = G.fg, fontSize = 12.5.sp)
                                    Text(li.externalUid, color = G.gray, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(onClick = {
                                    scope.launch {
                                        runCatching { api!!.deleteLinkedIdentity(li.name); linked = linked.filterNot { it.name == li.name } }
                                            .onFailure { err = friendlyMessage(it) }
                                    }
                                }) { Icon(Icons.Rounded.DeleteOutline, "Unlink", tint = G.red, modifier = Modifier.size(18.dp)) }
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

                LiquidSettingsDivider(indented = true)
                LiquidSettingsRow(
                    icon = Icons.Rounded.Webhook,
                    iconTint = G.aqua,
                    title = "Webhooks",
                    expanded = openSection == "webhooks",
                    onClick = { toggle("webhooks") }
                )
                if (openSection == "webhooks") {
                    LiquidSettingsDivider(indented = true)
                    var hooks by remember { mutableStateOf<List<UserWebhook>>(emptyList()) }
                    var name by remember { mutableStateOf("") }
                    var url by remember { mutableStateOf("") }
                    var editingHook by remember { mutableStateOf<UserWebhook?>(null) }
                    var revealedSecret by remember { mutableStateOf("") }
                    var err by remember { mutableStateOf("") }
                    LaunchedEffect(Unit) {
                        runCatching { hooks = api!!.listWebhooks(user!!.username) }.onFailure { err = friendlyMessage(it) }
                    }
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (err.isNotBlank()) Text(err, color = G.red, fontSize = 12.sp)
                        if (revealedSecret.isNotBlank()) {
                            Text("Secret: $revealedSecret", color = G.aqua, fontSize = 12.sp, modifier = Modifier.clickable { clip.setText(AnnotatedString(revealedSecret)) })
                        }
                        OutlinedTextField(name, { name = it }, label = { Text("Display name") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(url, { url = it }, label = { Text("Webhook URL") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            }, color = G.yellow, enabled = url.isNotBlank(), height = 36.dp)
                            if (editingHook != null) {
                                GlassPillButton("Cancel", { editingHook = null; name = ""; url = "" }, color = G.fg4, height = 36.dp)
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
                                    Text(h.displayName.ifBlank { h.url }, color = G.fg, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${h.url} · tap for secret", color = G.gray, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(onClick = { editingHook = h; name = h.displayName; url = h.url }, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Rounded.Edit, "Edit webhook", tint = G.aqua, modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = {
                                    scope.launch {
                                        runCatching { api!!.deleteWebhook(h.name); hooks = hooks.filterNot { it.name == h.name } }
                                            .onFailure { err = friendlyMessage(it) }
                                    }
                                }, modifier = Modifier.size(30.dp)) { Icon(Icons.Rounded.DeleteOutline, "Delete webhook", tint = G.red, modifier = Modifier.size(16.dp)) }
                            }
                        }
                    }
                }
            }
        }
    }

    // ---- Section 7: DATA, USAGE & SERVER ----
    Column {
        LiquidSectionTitle("Data & server")
        LiquidSettingsCard {
            if (online) {
                LiquidSettingsRow(
                    icon = Icons.Rounded.DataUsage,
                    iconTint = G.green,
                    title = "Usage & stats",
                    expanded = openSection == "usage",
                    onClick = { toggle("usage") }
                )
                if (openSection == "usage") {
                    LiquidSettingsDivider(indented = true)
                    var usage by remember { mutableStateOf<UserUsage?>(null) }
                    var stats by remember { mutableStateOf<UserStats?>(null) }
                    var err by remember { mutableStateOf("") }
                    LaunchedEffect(Unit) {
                        runCatching {
                            usage = runCatching { api!!.getUserUsage(user!!.username) }.getOrNull()
                            stats = api!!.getUserStats(user!!.username, "parent == null")
                        }.onFailure { err = friendlyMessage(it) }
                    }
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (err.isNotBlank()) Text(err, color = G.red, fontSize = 12.sp)
                        usage?.let { u ->
                            val memoLimitText = if (u.limits.memoCount > 0) " / ${u.limits.memoCount}" else " (unlimited)"
                            Text("Memos: ${u.memoCount}$memoLimitText", color = G.fg, fontSize = 13.sp)
                            val storeLimit = u.limits.storageBytes
                            Text(
                                "Storage: ${formatAttachmentSize(u.storageBytes)}" + if (storeLimit > 0) " / ${formatAttachmentSize(storeLimit)}" else "",
                                color = G.fg, fontSize = 13.sp
                            )
                            if (storeLimit > 0) {
                                LiquidProgress((u.storageBytes.toFloat() / storeLimit).coerceIn(0f, 1f), indeterminate = false, modifier = Modifier.fillMaxWidth())
                            }
                            if (u.limits.uploadBytes > 0) Text("Max file upload: ${formatAttachmentSize(u.limits.uploadBytes)}", color = G.gray, fontSize = 11.5.sp)
                            if (u.limits.memoContentBytes > 0) Text("Max memo size: ${formatAttachmentSize(u.limits.memoContentBytes)}", color = G.gray, fontSize = 11.5.sp)
                        }
                        stats?.let { st ->
                            Text(
                                "Top-level memos: ${st.totalMemoCount} · Links: ${st.memoTypeStats.linkCount} · Code: ${st.memoTypeStats.codeCount} · Tasks: ${st.memoTypeStats.todoCount} (${st.memoTypeStats.undoCount} open)",
                                color = G.fg4, fontSize = 11.5.sp
                            )
                        }
                    }
                }
                LiquidSettingsDivider(indented = true)
            }

            LiquidSettingsRow(
                icon = Icons.Rounded.UploadFile,
                iconTint = G.aqua,
                title = "Import & export",
                expanded = openSection == "import",
                onClick = { toggle("import") }
            )
            if (openSection == "import") {
                LiquidSettingsDivider(indented = true)
                var shareToken by remember { mutableStateOf("") }
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (online) {
                            GlassPillButton("Import", { showImportDialog = true }, color = G.yellow, height = 36.dp)
                        }
                        GlassPillButton("Export", { showExportDialog = true }, color = G.aqua, height = 36.dp)
                    }
                    if (baseUrl.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(shareToken, { shareToken = it }, label = { Text("Share token / URL") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.weight(1f))
                            GlassPillButton("Open", { onOpenSharedToken(shareToken.trim()) }, color = G.yellow, enabled = shareToken.isNotBlank(), height = 44.dp)
                        }
                    }
                }
            }

            if (online) {
                LiquidSettingsDivider(indented = true)
                LiquidSettingsRow(
                    icon = Icons.Rounded.Info,
                    iconTint = G.fg4,
                    title = "Server info",
                    expanded = openSection == "server",
                    onClick = { toggle("server") }
                )
                if (openSection == "server") {
                    LiquidSettingsDivider(indented = true)
                    var profile by remember { mutableStateOf<InstanceProfile?>(null) }
                    var err by remember { mutableStateOf("") }
                    LaunchedEffect(Unit) {
                        runCatching { profile = api!!.instanceProfile() }.onFailure { err = friendlyMessage(it) }
                    }
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (err.isNotBlank()) Text(err, color = G.red, fontSize = 12.sp)
                        Text("Endpoint: $baseUrl", color = G.fg4, fontSize = 12.sp)
                        profile?.let { p ->
                            Text("Version: v${p.version} (${p.commit.take(7)})", color = G.fg, fontSize = 13.sp)
                            Text("Access mode: ${p.accessMode}", color = G.fg4, fontSize = 12.sp)
                            if (p.instanceUrl.isNotBlank()) Text("Public URL: ${p.instanceUrl}", color = G.fg4, fontSize = 12.sp)
                            p.admin?.let { adm -> Text("Admin: ${adm.displayName.ifBlank { adm.username }}", color = G.aqua, fontSize = 12.sp) }
                        }
                        if (user?.role == "ADMIN") {
                            Spacer(Modifier.height(4.dp))
                            GlassPillButton("Instance admin panel", { showAdminDialog = true }, icon = Icons.Rounded.AdminPanelSettings, color = G.yellow)
                        }
                    }
                }
            }
        }
    }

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
    if (showExportDialog) {
        GlassDialog(onDismissRequest = { showExportDialog = false }) {
            Text("Export notes", color = G.fg, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))
            Text("Choose which notes to save as a .zip archive", color = G.fg4, fontSize = 12.5.sp)
            Spacer(Modifier.height(10.dp))
            if (online) {
                SheetRow(
                    icon = Icons.Rounded.CloudSync,
                    title = "Server notes (.zip)",
                    subtitle = "Download all notes from your server",
                    tint = G.yellow,
                    onClick = {
                        showExportDialog = false
                        onExportServer()
                    }
                )
            }
            SheetRow(
                icon = Icons.Rounded.Download,
                title = "Local notes (.zip)",
                subtitle = "Export offline & local-only notes on this device",
                tint = G.aqua,
                onClick = {
                    showExportDialog = false
                    onExportOffline()
                }
            )
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                GlassPillButton("Cancel", { showExportDialog = false }, color = G.fg, tint = G.bg3)
            }
        }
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

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
                        .background(if (dragging) G.yellow.copy(alpha = 0.24f) else G.fg.copy(alpha = 0.06f))
                        .border(0.75.dp, if (dragging) G.yellow.copy(alpha = 0.8f) else G.fg.copy(alpha = 0.14f), ToolRowShape),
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
                            if (hidden) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (hidden) "Show ${tool.name}" else "Hide ${tool.name}",
                            tint = if (hidden) G.fg.copy(alpha = 0.4f) else G.yellow,
                            modifier = Modifier.size(20.dp)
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
        Spacer(Modifier.height(4.dp))
        GlassPillButton(
            text = "Reset toolbar order",
            onClick = {
                ids.clear()
                ids.addAll(tools.map { it.id })
                G.toolbarOrder = emptyList()
                G.hiddenTools = emptySet()
                UiPrefs.saveOrder(context, emptyList())
                UiPrefs.saveHidden(context, emptySet())
            },
            color = G.fg4,
            tint = G.bg2,
            height = 36.dp
        )
    }
}
