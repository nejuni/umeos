package com.nejuni.umeos

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File

// ---------------------------------------------------------------- Tag Rules Dialog

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TagRulesDialog(
    username: String,
    initialRules: TagsSetting,
    api: MemosApi,
    onSaved: (TagsSetting) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var rules by remember { mutableStateOf(initialRules.tags) }
    var pattern by remember { mutableStateOf("") }
    var selectedColor by remember { mutableStateOf<ProtoColor?>(null) }
    var blurContent by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    val colorPresets = remember(G.palette) {
        listOf(
            null to "Default",
            G.red.copy(alpha = 0.28f).toProtoColor() to "Red",
            G.orange.copy(alpha = 0.28f).toProtoColor() to "Orange",
            G.yellow.copy(alpha = 0.28f).toProtoColor() to "Yellow",
            G.green.copy(alpha = 0.28f).toProtoColor() to "Green",
            G.aqua.copy(alpha = 0.28f).toProtoColor() to "Aqua",
            G.blue.copy(alpha = 0.28f).toProtoColor() to "Blue",
            G.purple.copy(alpha = 0.28f).toProtoColor() to "Purple"
        )
    }

    fun persist(next: Map<String, TagMetadata>) {
        scope.launch {
            busy = true; error = ""
            runCatching {
                val updated = api.updateUserTagsSetting(username, TagsSetting(next))
                rules = updated.tags
                onSaved(updated)
            }.onFailure { error = friendlyMessage(it) }
            busy = false
        }
    }

    GlassDialog(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Tag rules", color = G.fg, style = MaterialTheme.typography.titleLarge)
            Text("Patterns are anchored regexes (e.g. work or project/.*).", color = G.gray, fontSize = 12.sp)
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = G.yellow)
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)

            OutlinedTextField(
                value = pattern,
                onValueChange = { pattern = it },
                label = { Text("Tag or regex pattern") },
                singleLine = true,
                shape = Glass.small,
                colors = glassFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            Text("Background color", color = G.gray, fontSize = 12.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                colorPresets.forEach { (proto, label) ->
                    val active = selectedColor == proto
                    val bg = proto?.toComposeColor() ?: G.fg.copy(alpha = 0.08f)
                    Row(
                        Modifier.clip(Glass.pill)
                            .background(bg)
                            .border(1.5.dp, if (active) G.yellow else G.fg.copy(alpha = 0.2f), Glass.pill)
                            .clickable { selectedColor = proto }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(label, color = G.fg, fontSize = 12.sp)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Blur memo content", color = G.fg, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Switch(
                    checked = blurContent,
                    onCheckedChange = { blurContent = it },
                    colors = SwitchDefaults.colors(checkedThumbColor = G.onAccent, checkedTrackColor = G.yellow)
                )
            }
            GlassPillButton("Add / Update rule", {
                val p = pattern.trim()
                if (!isValidTagPattern(p)) {
                    error = "Invalid or unsafe regex pattern."
                } else {
                    persist(rules + (p to TagMetadata(selectedColor, blurContent)))
                    pattern = ""
                }
            }, color = G.yellow, enabled = !busy && pattern.isNotBlank())

            HorizontalDivider(color = G.fg.copy(alpha = 0.14f))
            if (rules.isEmpty()) {
                Text("No tag rules configured.", color = G.gray, fontSize = 12.sp)
            } else {
                rules.forEach { (key, meta) ->
                    Row(
                        Modifier.fillMaxWidth().glass(Glass.small).padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(14.dp).clip(CircleShape)
                                .background(meta.backgroundColor?.toComposeColor() ?: G.fg.copy(alpha = 0.2f))
                                .border(1.dp, G.fg.copy(alpha = 0.4f), CircleShape)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f).clickable {
                            pattern = key
                            selectedColor = meta.backgroundColor
                            blurContent = meta.blurContent
                        }) {
                            Text("#$key", color = G.fg, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            if (meta.blurContent) Text("Blurred", color = G.yellow, fontSize = 11.sp)
                        }
                        IconButton(enabled = !busy, onClick = { persist(rules - key) }) {
                            Icon(Icons.Filled.Delete, "Delete rule", tint = G.red)
                        }
                    }
                }
            }
            GlassPillButton("Close", onDismiss, color = G.fg, tint = G.bg3, modifier = Modifier.align(Alignment.End))
        }
    }
}

// ---------------------------------------------------------------- All Attachments Browser

@Composable
internal fun AttachmentsBrowserDialog(
    api: MemosApi,
    media: MediaLoader,
    onOpenMemoName: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var filterIdx by remember { mutableStateOf(0) }
    val filters = listOf(
        "All" to null,
        "Unused" to "memo_id == null",
        "Images" to "mime_type.startsWith(\"image/\")",
        "Video" to "mime_type.startsWith(\"video/\")",
        "Audio" to "mime_type.startsWith(\"audio/\")",
        "PDF" to "mime_type == \"application/pdf\"",
        "Text/Code" to "mime_type.startsWith(\"text/\")"
    )
    var list by remember { mutableStateOf<List<Attachment>>(emptyList()) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var viewerIdx by remember { mutableStateOf<Int?>(null) }
    var renamingAtt by remember { mutableStateOf<Attachment?>(null) }
    var renameText by remember { mutableStateOf("") }
    var replacingAtt by remember { mutableStateOf<Attachment?>(null) }

    fun load() {
        scope.launch {
            busy = true; error = ""
            runCatching { api.listAttachments(filters[filterIdx].second) }
                .onSuccess { list = it }
                .onFailure { error = friendlyMessage(it) }
            busy = false
        }
    }
    LaunchedEffect(filterIdx) { load() }

    val replacePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = replacingAtt
        replacingAtt = null
        if (uri != null && target != null) {
            scope.launch {
                busy = true; error = ""
                runCatching {
                    val item = resolveUpload(context, uri)
                    val updated = api.uploadAttachment(context, item, replaceAttachmentName = target.name) { _, _ -> }
                    api.forgetCached(listOf(target), File(context.cacheDir, "attachments"))
                    list = list.map { if (it.name == target.name) updated else it }
                }.onFailure { error = friendlyMessage(it) }
                busy = false
            }
        }
    }

    GlassDialog(onDismissRequest = onDismiss) {
        Text("All attachments (${list.size})", color = G.fg, style = MaterialTheme.typography.titleLarge)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            filters.forEachIndexed { idx, (label, _) ->
                val active = filterIdx == idx
                Box(
                    Modifier.clip(Glass.pill)
                        .background(if (active) G.yellow.copy(alpha = 0.2f) else G.fg.copy(alpha = 0.07f))
                        .border(1.dp, if (active) G.yellow else G.fg.copy(alpha = 0.14f), Glass.pill)
                        .clickable { filterIdx = idx }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) { Text(label, color = if (active) G.yellow else G.fg, fontSize = 12.sp) }
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = G.yellow)
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
        LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(list, key = { it.name }) { att ->
                Row(
                    Modifier.fillMaxWidth().glass(Glass.small).clickable {
                        viewerIdx = list.indexOf(att).coerceAtLeast(0)
                    }.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (att.kind() == AttachmentKind.IMAGE) {
                        AttachmentThumbnailBox(att, media, Modifier.size(44.dp))
                    } else {
                        Icon(attachmentKindIcon(att.kind()), null, tint = G.yellow, modifier = Modifier.size(28.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(att.filename, color = G.fg, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${att.kind().name} · ${formatAttachmentSize(att.size)}" +
                                if (att.memo.isNotBlank()) " · ${att.memo}" else " · unlinked",
                            color = G.gray, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (att.memo.isNotBlank()) {
                        TextButton(onClick = { onDismiss(); onOpenMemoName(att.memo) }) {
                            Text("Memo", color = G.aqua, fontSize = 11.sp)
                        }
                    }
                    IconButton(onClick = { renamingAtt = att; renameText = att.filename }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Filled.Edit, "Rename", tint = G.fg4, modifier = Modifier.size(16.dp))
                    }
                    if (att.motionMedia == null) {
                        IconButton(onClick = { replacingAtt = att; replacePicker.launch(arrayOf("*/*")) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Filled.SwapHoriz, "Replace file", tint = G.yellow, modifier = Modifier.size(16.dp))
                        }
                    }
                    IconButton(onClick = {
                        scope.launch {
                            busy = true
                            runCatching {
                                api.deleteAttachments(listOf(att.name))
                                api.forgetCached(listOf(att), File(context.cacheDir, "attachments"))
                                list = list.filterNot { it.name == att.name }
                            }.onFailure { error = friendlyMessage(it) }
                            busy = false
                        }
                    }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Filled.Delete, "Delete", tint = G.red, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        GlassPillButton("Close", onDismiss, color = G.yellow, modifier = Modifier.align(Alignment.End))
    }

    renamingAtt?.let { target ->
        GlassDialog(onDismissRequest = { renamingAtt = null }) {
            Text("Rename attachment", color = G.fg, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(renameText, { renameText = it }, label = { Text("Filename") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                GlassPillButton("Cancel", { renamingAtt = null }, color = G.fg, tint = G.bg3)
                GlassPillButton("Save", {
                    val nextName = renameText.trim()
                    if (nextName.isNotBlank()) {
                        scope.launch {
                            busy = true; error = ""
                            runCatching {
                                val updated = api.renameAttachment(target, nextName)
                                list = list.map { if (it.name == target.name) updated else it }
                                renamingAtt = null
                            }.onFailure { error = friendlyMessage(it) }
                            busy = false
                        }
                    }
                }, color = G.yellow, enabled = renameText.isNotBlank())
            }
        }
    }

    viewerIdx?.let { idx ->
        MediaViewer(
            items = list,
            startIndex = idx,
            loader = media,
            onExternal = { att ->
                scope.launch {
                    runCatching { openAttachmentExternally(context, att, media.download(att)) }
                        .onFailure { Toast.makeText(context, friendlyMessage(it), Toast.LENGTH_LONG).show() }
                }
            },
            onClose = { viewerIdx = null }
        )
    }
}

// ---------------------------------------------------------------- Space Manager Dialog

@Composable
internal fun SpaceManagerDialog(
    api: MemosApi,
    currentUser: User,
    initialSpace: Space? = null,
    onSpacesChanged: (List<Space>) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var spaces by remember { mutableStateOf<List<Space>>(emptyList()) }
    var activeSpace by remember { mutableStateOf(initialSpace) }
    var members by remember { mutableStateOf<List<SpaceMember>>(emptyList()) }
    var invitations by remember { mutableStateOf<List<SpaceInvitation>>(emptyList()) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }

    var newTitle by remember { mutableStateOf("") }
    var newDesc by remember { mutableStateOf("") }
    var newEmoji by remember { mutableStateOf("🚀") }
    var inviteUsername by remember { mutableStateOf("") }
    var inviteRole by remember { mutableStateOf("USER") }

    fun refreshSpaces() {
        scope.launch {
            busy = true; error = ""
            runCatching { api.listSpaces() }
                .onSuccess {
                    spaces = it
                    onSpacesChanged(it)
                    activeSpace = activeSpace?.let { cur -> it.firstOrNull { s -> s.name == cur.name } }
                }
                .onFailure { error = friendlyMessage(it) }
            busy = false
        }
    }

    fun loadDetail(sp: Space) {
        scope.launch {
            busy = true; error = ""
            runCatching {
                members = api.listSpaceMembers(sp.name)
                invitations = if (sp.currentUserRole == "ADMIN") api.listSpaceInvitations(sp.name) else emptyList()
            }.onFailure { error = friendlyMessage(it) }
            busy = false
        }
    }

    LaunchedEffect(Unit) {
        refreshSpaces()
        initialSpace?.let { loadDetail(it) }
    }

    GlassDialog(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val sp = activeSpace
            if (sp == null) {
                Text("Spaces", color = G.fg, style = MaterialTheme.typography.titleLarge)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = G.yellow)
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)

                spaces.forEach { item ->
                    Row(
                        Modifier.fillMaxWidth().glass(Glass.small).clickable {
                            activeSpace = item
                            loadDetail(item)
                        }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(item.icon?.emoji?.takeIf { it.isNotBlank() } ?: "📁", fontSize = 18.sp)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.title, color = G.fg, fontWeight = FontWeight.SemiBold)
                            Text("${item.memberCount} members · ${item.currentUserRole}", color = G.gray, fontSize = 11.sp)
                        }
                        Text("Manage ›", color = G.yellow, fontSize = 12.sp)
                    }
                }

                HorizontalDivider(color = G.fg.copy(alpha = 0.14f))
                Text("Create space", color = G.yellow, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(newEmoji, { newEmoji = it }, label = { Text("Icon") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.width(68.dp))
                    OutlinedTextField(newTitle, { newTitle = it }, label = { Text("Space title") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.weight(1f))
                }
                OutlinedTextField(newDesc, { newDesc = it }, label = { Text("Description") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
                GlassPillButton("Create space", icon = Icons.Filled.Add, color = G.yellow, enabled = !busy && newTitle.isNotBlank(), onClick = {
                    scope.launch {
                        busy = true; error = ""
                        runCatching {
                            api.createSpace(newTitle.trim(), newDesc.trim(), newEmoji.trim())
                            newTitle = ""; newDesc = ""
                            val updated = api.listSpaces()
                            spaces = updated
                            onSpacesChanged(updated)
                        }.onFailure { error = friendlyMessage(it) }
                        busy = false
                    }
                })
                GlassPillButton("Close", onDismiss, color = G.fg, tint = G.bg3, modifier = Modifier.align(Alignment.End))
            } else {
                val isAdmin = sp.currentUserRole == "ADMIN"
                val adminCount = members.count { it.role == "ADMIN" }
                var editTitle by remember(sp.name) { mutableStateOf(sp.title) }
                var editDesc by remember(sp.name) { mutableStateOf(sp.description) }
                var editEmoji by remember(sp.name) { mutableStateOf(sp.icon?.emoji.orEmpty()) }

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { activeSpace = null }) { Text("‹ Spaces", color = G.yellow) }
                    Text(sp.title, color = G.fg, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = G.yellow)
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)

                if (isAdmin) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(editEmoji, { editEmoji = it }, label = { Text("Icon") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.width(68.dp))
                        OutlinedTextField(editTitle, { editTitle = it }, label = { Text("Title") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(editDesc, { editDesc = it }, label = { Text("Description") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
                    GlassPillButton("Save space details", {
                        scope.launch {
                            busy = true; error = ""
                            runCatching {
                                val updated = api.updateSpace(sp.name, editTitle.trim(), editDesc.trim(), editEmoji.trim().ifBlank { null })
                                activeSpace = updated
                                refreshSpaces()
                            }.onFailure { error = friendlyMessage(it) }
                            busy = false
                        }
                    }, color = G.yellow, enabled = !busy && editTitle.isNotBlank())
                }

                Text("Members (${members.size})", color = G.gray, fontSize = 12.sp)
                members.forEach { m ->
                    val isSelf = m.user == "users/${currentUser.username}"
                    val lastAdmin = m.role == "ADMIN" && adminCount <= 1
                    Row(
                        Modifier.fillMaxWidth().glass(Glass.small).padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(m.user.removePrefix("users/"), color = G.fg, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Text(m.role, color = G.yellow, fontSize = 11.sp, modifier = Modifier.padding(end = 6.dp))
                        if (isAdmin && !lastAdmin) {
                            TextButton(onClick = {
                                val nextRole = if (m.role == "ADMIN") "USER" else "ADMIN"
                                scope.launch {
                                    busy = true
                                    runCatching {
                                        api.updateSpaceMemberRole(m.name, m.user, nextRole)
                                        loadDetail(sp)
                                    }.onFailure { error = friendlyMessage(it) }
                                    busy = false
                                }
                            }) { Text(if (m.role == "ADMIN") "Demote" else "Promote", color = G.aqua, fontSize = 11.sp) }
                        }
                        if ((isAdmin || isSelf) && !lastAdmin) {
                            IconButton(onClick = {
                                scope.launch {
                                    busy = true
                                    runCatching {
                                        api.deleteSpaceMember(m.name)
                                        if (isSelf) {
                                            activeSpace = null
                                            refreshSpaces()
                                        } else loadDetail(sp)
                                    }.onFailure { error = friendlyMessage(it) }
                                    busy = false
                                }
                            }) { Icon(Icons.Filled.Delete, "Remove member", tint = G.red) }
                        }
                    }
                }

                if (isAdmin) {
                    Text("Invite user", color = G.gray, fontSize = 12.sp)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(inviteUsername, { inviteUsername = it }, label = { Text("Username") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.weight(1f))
                        GlassPillButton(inviteRole, { inviteRole = if (inviteRole == "USER") "ADMIN" else "USER" }, color = G.fg, tint = G.bg3, height = 44.dp)
                        IconButton(enabled = !busy && inviteUsername.isNotBlank(), onClick = {
                            scope.launch {
                                busy = true; error = ""
                                runCatching {
                                    api.createSpaceInvitation(sp.name, inviteUsername.trim(), inviteRole)
                                    inviteUsername = ""
                                    loadDetail(sp)
                                }.onFailure { error = friendlyMessage(it) }
                                busy = false
                            }
                        }) { Icon(Icons.Filled.PersonAdd, "Invite", tint = G.yellow) }
                    }
                    if (invitations.isNotEmpty()) {
                        Text("Pending invitations", color = G.gray, fontSize = 12.sp)
                        invitations.forEach { inv ->
                            Row(
                                Modifier.fillMaxWidth().glass(Glass.small).padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${inv.invitee.removePrefix("users/")} (${inv.role})", color = G.fg, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                IconButton(onClick = {
                                    scope.launch {
                                        busy = true
                                        runCatching { api.deleteSpaceInvitation(inv.name); loadDetail(sp) }
                                            .onFailure { error = friendlyMessage(it) }
                                        busy = false
                                    }
                                }) { Icon(Icons.Filled.Delete, "Revoke invitation", tint = G.red) }
                            }
                        }
                    }
                    GlassPillButton("Delete space permanently", {
                        scope.launch {
                            busy = true; error = ""
                            runCatching {
                                api.deleteSpace(sp.name)
                                activeSpace = null
                                refreshSpaces()
                            }.onFailure { error = friendlyMessage(it) }
                            busy = false
                        }
                    }, color = G.red)
                }
                GlassPillButton("Close", onDismiss, color = G.fg, tint = G.bg3, modifier = Modifier.align(Alignment.End))
            }
        }
    }
}

// ---------------------------------------------------------------- Import Memos Dialog

@Composable
internal fun ImportMemosDialog(
    api: MemosApi,
    username: String,
    onImported: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var pickedName by remember { mutableStateOf("") }
    var pickedSize by remember { mutableLongStateOf(0L) }
    var conflictPolicy by remember { mutableStateOf("SKIP") }
    var busy by remember { mutableStateOf(false) }
    var transfer by remember { mutableStateOf<Transfer?>(null) }
    var plan by remember { mutableStateOf<ImportMemosPlan?>(null) }
    var report by remember { mutableStateOf<ImportMemosReport?>(null) }
    var error by remember { mutableStateOf("") }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val item = resolveUpload(context, uri)
            pickedUri = uri
            pickedName = item.filename
            pickedSize = item.size
            plan = null
            report = null
            error = ""
        }
    }

    fun runImport(validateOnly: Boolean) {
        val uri = pickedUri ?: return
        scope.launch {
            busy = true; error = ""
            val t = Transfer(pickedName.ifBlank { "archive.zip" }, true, pickedSize.coerceAtLeast(0L))
            transfer = t
            try {
                val res = api.importMemos(context, username, uri, pickedSize, conflictPolicy, validateOnly) { done, total ->
                    t.done = done
                    if (total > 0) t.total = total
                }
                if (validateOnly) plan = res.plan
                else {
                    report = res.report
                    onImported()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = friendlyMessage(e)
            } finally {
                transfer = null
                busy = false
            }
        }
    }

    GlassDialog(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Import Memos archive", color = G.fg, style = MaterialTheme.typography.titleLarge)
            GlassPillButton(
                if (pickedName.isBlank()) "Choose export .zip" else pickedName,
                icon = Icons.Filled.UploadFile,
                color = G.yellow,
                enabled = !busy,
                onClick = { picker.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) }
            )
            Text("Conflict policy", color = G.gray, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("SKIP", "REPLACE", "DUPLICATE").forEach { policy ->
                    val active = conflictPolicy == policy
                    Box(
                        Modifier.clip(Glass.pill)
                            .background(if (active) G.yellow.copy(alpha = 0.2f) else G.fg.copy(alpha = 0.07f))
                            .border(1.dp, if (active) G.yellow else G.fg.copy(alpha = 0.14f), Glass.pill)
                            .clickable(enabled = !busy) { conflictPolicy = policy }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) { Text(policy, color = if (active) G.yellow else G.fg, fontSize = 11.sp) }
                }
            }
            transfer?.let { TransferBar(it) }
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)

            plan?.let { p ->
                Column(Modifier.fillMaxWidth().glass(Glass.small).padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Dry-run plan", color = G.aqua, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text("Memos: ${p.memoCount} · Attachments: ${p.attachmentCount}", color = G.fg, fontSize = 12.sp)
                    Text("New: ${p.new} · Existing: ${p.existing} · Renamed: ${p.renamed}", color = G.fg4, fontSize = 12.sp)
                    if (p.warnings.isNotEmpty()) Text("Warnings: ${p.warnings.size}", color = G.yellow, fontSize = 12.sp)
                }
            }
            report?.let { r ->
                Column(Modifier.fillMaxWidth().glass(Glass.small).padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Import complete", color = G.green, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text("Created: ${r.created} · Updated: ${r.updated} · Skipped: ${r.skipped} · Failed: ${r.failed}", color = G.fg, fontSize = 12.sp)
                    r.failures.take(3).forEach { f -> Text("${f.memoUid}: ${f.message}", color = G.red, fontSize = 11.sp) }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                GlassPillButton("Close", onDismiss, color = G.fg, tint = G.bg3, enabled = !busy)
                GlassPillButton("Validate", { runImport(true) }, color = G.aqua, enabled = !busy && pickedUri != null)
                GlassPillButton("Import", { runImport(false) }, color = G.yellow, enabled = !busy && pickedUri != null)
            }
        }
    }
}

// ---------------------------------------------------------------- Instance Admin Dialog

@Composable
internal fun InstanceAdminDialog(
    api: MemosApi,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var stats by remember { mutableStateOf<InstanceStats?>(null) }
    var configStatus by remember { mutableStateOf<ConfigurationStatus?>(null) }
    var users by remember { mutableStateOf<List<User>>(emptyList()) }
    var general by remember { mutableStateOf(InstanceGeneralSetting()) }
    var accessMode by remember { mutableStateOf("INSTANCE_ACCESS_MODE_PRIVATE") }
    var notifSetting by remember { mutableStateOf(InstanceNotificationSetting()) }
    var usageLimits by remember { mutableStateOf(InstanceUsageLimitsSetting()) }
    var idps by remember { mutableStateOf<List<IdentityProvider>>(emptyList()) }
    var testEmail by remember { mutableStateOf("") }
    var newUsername by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var exportUsername by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(true) }
    var statusMsg by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }

    val exportUserLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val uname = exportUsername
        exportUsername = null
        if (uri != null && uname != null) {
            scope.launch {
                busy = true; error = ""; statusMsg = ""
                runCatching {
                    api.exportUserMemosZip(context, uname, uri)
                    statusMsg = "Exported @$uname memos archive."
                }.onFailure { error = friendlyMessage(it) }
                busy = false
            }
        }
    }

    fun load() {
        scope.launch {
            busy = true; error = ""
            runCatching {
                stats = runCatching { api.instanceStats() }.getOrNull()
                configStatus = runCatching { api.configurationStatus() }.getOrNull()
                users = runCatching { api.listUsers() }.getOrDefault(emptyList())
                idps = runCatching { api.identityProviders() }.getOrDefault(emptyList())
                api.instanceSetting("GENERAL").generalSetting?.let { general = it }
                api.instanceSetting("ACCESS").accessSetting?.accessMode?.let { accessMode = it }
                api.instanceSetting("NOTIFICATION").notificationSetting?.let { notifSetting = it }
                api.instanceSetting("USAGE_LIMITS").usageLimitsSetting?.let { usageLimits = it }
            }.onFailure { error = friendlyMessage(it) }
            busy = false
        }
    }
    LaunchedEffect(Unit) { load() }

    GlassDialog(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Instance administration", color = G.fg, style = MaterialTheme.typography.titleLarge)
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = G.yellow)
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
            if (statusMsg.isNotBlank()) Text(statusMsg, color = G.green, fontSize = 12.sp)

            stats?.let { st ->
                Column(Modifier.fillMaxWidth().glass(Glass.small).padding(10.dp)) {
                    Text("Database: ${st.database.driver} (${formatAttachmentSize(st.database.sizeBytes.coerceAtLeast(0))})", color = G.fg, fontSize = 12.sp)
                    Text("Local storage: ${formatAttachmentSize(st.localStorageBytes.coerceAtLeast(0))}", color = G.fg4, fontSize = 12.sp)
                }
            }
            configStatus?.let { cs ->
                if (cs.managedResources.isNotEmpty()) {
                    Text("Managed by config (serial ${cs.serial}): ${cs.managedResources.size} resources", color = G.aqua, fontSize = 12.sp)
                }
            }

            var siteTitle by remember(general) { mutableStateOf(general.customProfile?.title.orEmpty()) }
            var disallowPwd by remember(general) { mutableStateOf(general.disallowPasswordAuth) }
            var disallowReg by remember(general) { mutableStateOf(general.disallowUserRegistration) }
            var weekOffset by remember(general) { mutableIntStateOf(general.weekStartDayOffset) }
            OutlinedTextField(siteTitle, { siteTitle = it }, label = { Text("Instance title") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Disallow password auth", color = G.fg, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Switch(checked = disallowPwd, onCheckedChange = { disallowPwd = it }, colors = SwitchDefaults.colors(checkedThumbColor = G.onAccent, checkedTrackColor = G.yellow))
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Disallow registration", color = G.fg, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Switch(checked = disallowReg, onCheckedChange = { disallowReg = it }, colors = SwitchDefaults.colors(checkedThumbColor = G.onAccent, checkedTrackColor = G.yellow))
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Week starts:", color = G.fg, fontSize = 12.sp)
                listOf(-1 to "Sat", 0 to "Sun", 1 to "Mon").forEach { (off, label) ->
                    val active = weekOffset == off
                    Box(
                        Modifier.clip(Glass.pill)
                            .background(if (active) G.yellow.copy(alpha = 0.2f) else G.fg.copy(alpha = 0.07f))
                            .border(1.dp, if (active) G.yellow else G.fg.copy(alpha = 0.14f), Glass.pill)
                            .clickable { weekOffset = off }
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) { Text(label, color = if (active) G.yellow else G.fg, fontSize = 11.sp) }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Access mode:", color = G.fg, fontSize = 12.sp)
                listOf("INSTANCE_ACCESS_MODE_PRIVATE" to "Private", "INSTANCE_ACCESS_MODE_PUBLIC" to "Public").forEach { (mode, label) ->
                    val active = accessMode == mode
                    Box(
                        Modifier.clip(Glass.pill)
                            .background(if (active) G.yellow.copy(alpha = 0.2f) else G.fg.copy(alpha = 0.07f))
                            .border(1.dp, if (active) G.yellow else G.fg.copy(alpha = 0.14f), Glass.pill)
                            .clickable { accessMode = mode }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) { Text(label, color = if (active) G.yellow else G.fg, fontSize = 12.sp) }
                }
            }
            GlassPillButton("Save instance settings", {
                scope.launch {
                    busy = true; error = ""; statusMsg = ""
                    runCatching {
                        val updatedGen = general.copy(
                            customProfile = (general.customProfile ?: CustomProfile()).copy(title = siteTitle.trim()),
                            disallowPasswordAuth = disallowPwd,
                            disallowUserRegistration = disallowReg,
                            weekStartDayOffset = weekOffset
                        )
                        api.updateInstanceGeneralSetting(updatedGen)
                        api.updateInstanceAccessSetting(accessMode)
                        statusMsg = "Instance settings updated."
                    }.onFailure { error = friendlyMessage(it) }
                    busy = false
                }
            }, color = G.yellow, enabled = !busy)

            // Default Usage Limits (allUsers)
            val defaultLimit = usageLimits.entries.firstOrNull { it.allUsers } ?: UsageLimitEntry(allUsers = true)
            var limitMemos by remember(usageLimits) { mutableStateOf(defaultLimit.memoCount.takeIf { it > 0 }?.toString().orEmpty()) }
            var limitStorageMb by remember(usageLimits) { mutableStateOf((defaultLimit.storageBytes / (1024L * 1024L)).takeIf { it > 0 }?.toString().orEmpty()) }
            var limitUploadMb by remember(usageLimits) { mutableStateOf((defaultLimit.uploadBytes / (1024L * 1024L)).takeIf { it > 0 }?.toString().orEmpty()) }
            HorizontalDivider(color = G.fg.copy(alpha = 0.14f))
            Text("Default usage limits (blank = unlimited)", color = G.yellow, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(limitMemos, { limitMemos = it }, label = { Text("Memos") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.weight(1f))
                OutlinedTextField(limitStorageMb, { limitStorageMb = it }, label = { Text("Stor. MB") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.weight(1f))
                OutlinedTextField(limitUploadMb, { limitUploadMb = it }, label = { Text("File MB") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.weight(1f))
            }
            GlassPillButton("Save default limits", {
                scope.launch {
                    busy = true; error = ""; statusMsg = ""
                    runCatching {
                        val nextDefault = defaultLimit.copy(
                            allUsers = true,
                            memoCount = limitMemos.toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
                            storageBytes = (limitStorageMb.toLongOrNull()?.coerceAtLeast(0L) ?: 0L) * 1024L * 1024L,
                            uploadBytes = (limitUploadMb.toLongOrNull()?.coerceAtLeast(0L) ?: 0L) * 1024L * 1024L
                        )
                        val others = usageLimits.entries.filterNot { it.allUsers }
                        api.updateInstanceUsageLimitsSetting(InstanceUsageLimitsSetting(others + nextDefault))
                        statusMsg = "Usage limits saved."
                    }.onFailure { error = friendlyMessage(it) }
                    busy = false
                }
            }, color = G.aqua, enabled = !busy)

            // SMTP Email Notifications
            val em = notifSetting.email ?: EmailNotificationSetting()
            var smtpEnabled by remember(notifSetting) { mutableStateOf(em.enabled) }
            var smtpHost by remember(notifSetting) { mutableStateOf(em.smtpHost) }
            var smtpPort by remember(notifSetting) { mutableStateOf(em.smtpPort.takeIf { it > 0 }?.toString() ?: "587") }
            var smtpUser by remember(notifSetting) { mutableStateOf(em.smtpUsername) }
            var smtpPass by remember(notifSetting) { mutableStateOf("") }
            var fromEmail by remember(notifSetting) { mutableStateOf(em.fromEmail) }
            HorizontalDivider(color = G.fg.copy(alpha = 0.14f))
            Text("Email notifications (SMTP)", color = G.yellow, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Enable SMTP email", color = G.fg, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Switch(checked = smtpEnabled, onCheckedChange = { smtpEnabled = it }, colors = SwitchDefaults.colors(checkedThumbColor = G.onAccent, checkedTrackColor = G.yellow))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(smtpHost, { smtpHost = it }, label = { Text("SMTP host") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.weight(1f))
                OutlinedTextField(smtpPort, { smtpPort = it }, label = { Text("Port") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.width(80.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(smtpUser, { smtpUser = it }, label = { Text("SMTP user") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.weight(1f))
                OutlinedTextField(smtpPass, { smtpPass = it }, label = { Text(if (em.smtpPasswordSet) "New password" else "Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.weight(1f))
            }
            OutlinedTextField(fromEmail, { fromEmail = it }, label = { Text("From email") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
            GlassPillButton("Save SMTP settings", {
                scope.launch {
                    busy = true; error = ""; statusMsg = ""
                    runCatching {
                        val nextEmail = em.copy(
                            enabled = smtpEnabled,
                            smtpHost = smtpHost.trim(),
                            smtpPort = smtpPort.toIntOrNull() ?: 587,
                            smtpUsername = smtpUser.trim(),
                            smtpPassword = smtpPass,
                            fromEmail = fromEmail.trim()
                        )
                        notifSetting = api.updateInstanceNotificationSetting(InstanceNotificationSetting(nextEmail)).notificationSetting ?: notifSetting
                        smtpPass = ""
                        statusMsg = "SMTP settings saved."
                    }.onFailure { error = friendlyMessage(it) }
                    busy = false
                }
            }, color = G.aqua, enabled = !busy)

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(testEmail, { testEmail = it }, label = { Text("Test email recipient") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.weight(1f))
                GlassPillButton("Test", {
                    scope.launch {
                        busy = true; error = ""; statusMsg = ""
                        runCatching { api.testInstanceEmail(testEmail.trim()); statusMsg = "Test email sent." }
                            .onFailure { error = friendlyMessage(it) }
                        busy = false
                    }
                }, color = G.aqua, enabled = !busy)
            }

            // SSO Identity Providers
            HorizontalDivider(color = G.fg.copy(alpha = 0.14f))
            Text("SSO identity providers (${idps.size})", color = G.yellow, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            idps.forEach { p ->
                Row(Modifier.fillMaxWidth().glass(Glass.small).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.title.ifBlank { p.name }, color = G.fg, fontSize = 12.sp)
                        Text(p.config?.oauth2Config?.authUrl.orEmpty(), color = G.gray, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = {
                        scope.launch {
                            busy = true
                            runCatching { api.deleteIdentityProvider(p.name); idps = api.identityProviders() }
                                .onFailure { error = friendlyMessage(it) }
                            busy = false
                        }
                    }) { Icon(Icons.Filled.Delete, "Delete provider", tint = G.red, modifier = Modifier.size(16.dp)) }
                }
            }

            HorizontalDivider(color = G.fg.copy(alpha = 0.14f))
            Text("Users (${users.size})", color = G.yellow, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(newUsername, { newUsername = it }, label = { Text("New user") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.weight(1f))
                OutlinedTextField(newPassword, { newPassword = it }, label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.weight(1f))
            }
            GlassPillButton("Create user", {
                scope.launch {
                    busy = true; error = ""
                    runCatching {
                        api.createUser(newUsername.trim(), newPassword)
                        newUsername = ""; newPassword = ""
                        users = api.listUsers()
                    }.onFailure { error = friendlyMessage(it) }
                    busy = false
                }
            }, color = G.yellow, enabled = !busy && newUsername.isNotBlank() && newPassword.isNotBlank())

            users.forEach { u ->
                Row(
                    Modifier.fillMaxWidth().glass(Glass.small).padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("${u.displayName.ifBlank { u.username }} (@${u.username})", color = G.fg, fontSize = 12.sp)
                        Text("${u.role} · ${u.state}", color = G.gray, fontSize = 11.sp)
                    }
                    IconButton(onClick = {
                        exportUsername = u.username
                        exportUserLauncher.launch("memos-export-${u.username}.zip")
                    }, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Filled.Download, "Export memos .zip", tint = G.aqua, modifier = Modifier.size(16.dp))
                    }
                    TextButton(onClick = {
                        val nextRole = if (u.role == "ADMIN") "USER" else "ADMIN"
                        scope.launch {
                            busy = true
                            runCatching { api.updateUser(u.username, role = nextRole); users = api.listUsers() }
                                .onFailure { error = friendlyMessage(it) }
                            busy = false
                        }
                    }) { Text(if (u.role == "ADMIN") "User" else "Admin", color = G.yellow, fontSize = 10.sp) }
                    TextButton(onClick = {
                        val nextState = if (u.state == "ARCHIVED") "NORMAL" else "ARCHIVED"
                        scope.launch {
                            busy = true
                            runCatching { api.updateUser(u.username, state = nextState); users = api.listUsers() }
                                .onFailure { error = friendlyMessage(it) }
                            busy = false
                        }
                    }) { Text(if (u.state == "ARCHIVED") "Restore" else "Archive", color = G.aqua, fontSize = 10.sp) }
                    IconButton(onClick = {
                        scope.launch {
                            busy = true
                            runCatching { api.deleteUser(u.username); users = api.listUsers() }
                                .onFailure { error = friendlyMessage(it) }
                            busy = false
                        }
                    }, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Filled.Delete, "Delete user", tint = G.red, modifier = Modifier.size(16.dp))
                    }
                }
            }
            GlassPillButton("Close", onDismiss, color = G.fg, tint = G.bg3, modifier = Modifier.align(Alignment.End))
        }
    }
}
