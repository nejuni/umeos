package com.nejuni.umeos

import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddReaction
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
internal fun visibilityIcon(visibility: String) = when (visibility) {
    "PUBLIC" -> Icons.Rounded.Public
    "PROTECTED" -> Icons.Rounded.Shield
    "SPACE" -> Icons.Rounded.Group
    else -> Icons.Rounded.Lock
}

/** Single memo row in the main list, with property icons, tags, thumbnails, reactions, and blur rules. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun MemoListRow(
    memo: Memo,
    isPinned: Boolean,
    tagRules: Map<String, TagMetadata>,
    media: MediaLoader?,
    swiping: Boolean,
    swipeInset: androidx.compose.ui.unit.Dp,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    onTagClick: (String) -> Unit
) {
    val shouldBlur = remember(memo.tags, memo.content, tagRules) { memoShouldBlur(memo, tagRules) }
    var revealed by remember(memo.name, shouldBlur) { mutableStateOf(false) }
    val blurred = shouldBlur && !revealed

    Column(
        Modifier.fillMaxWidth()
            .then(if (swiping) Modifier.glass(Glass.pill, tint = G.bg1, strength = 1.2f) else Modifier)
    ) {
        Column(
            Modifier.fillMaxWidth()
                .combinedClickable(
                    onClick = {
                        if (blurred) revealed = true else onOpen()
                    },
                    onLongClick = onLongPress
                )
                .padding(horizontal = 4.dp + swipeInset, vertical = 12.dp)
        ) {
            if (memo.parent.isNotBlank()) {
                Text("↳ Comment on ${memo.parent}", color = G.purple, fontSize = 11.sp, modifier = Modifier.padding(bottom = 2.dp))
            }
            if (blurred) {
                val redactedShape = RoundedCornerShape(14.dp)
                val coverBg = if (G.palette.isPureLiquid) {
                    if (G.palette.light) Color.Black.copy(alpha = 0.04f) else Color(0xFF1C1C1E).copy(alpha = 0.85f)
                } else {
                    G.bg1.copy(alpha = 0.72f)
                }
                val revealText = G.pillText(G.yellow, active = true)
                Box(
                    Modifier.fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .clip(redactedShape)
                        .background(coverBg)
                        .border(0.8.dp, G.fg.copy(alpha = 0.12f), redactedShape)
                ) {
                    if (G.allowBlur) {
                        Column(
                            Modifier.fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .blur(8.dp)
                        ) {
                            Text(memo.snippet.ifBlank { memo.content }, color = G.fg.copy(alpha = 0.75f), maxLines = 3, overflow = TextOverflow.Ellipsis)
                            if (memo.attachments.any { it.kind() == AttachmentKind.IMAGE } && media != null) {
                                val imgs = memo.attachments.filter { it.kind() == AttachmentKind.IMAGE }.take(3)
                                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    imgs.forEach { img ->
                                        AttachmentThumbnailBox(img, media, Modifier.size(52.dp))
                                    }
                                }
                            }
                        }
                        Box(
                            Modifier.matchParentSize()
                                .background(G.bg0H.copy(alpha = if (G.palette.light) 0.45f else 0.36f))
                        )
                    } else {
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Box(Modifier.fillMaxWidth(0.82f).height(11.dp).clip(Glass.pill).background(G.fg.copy(alpha = 0.10f)))
                            Box(Modifier.fillMaxWidth(0.56f).height(11.dp).clip(Glass.pill).background(G.fg.copy(alpha = 0.07f)))
                        }
                    }
                    Row(
                        Modifier.align(Alignment.Center)
                            .padding(vertical = 10.dp)
                            .clip(Glass.pill)
                            .background(G.bg0H.copy(alpha = 0.88f))
                            .background(G.pillBg(G.yellow, active = true))
                            .border(0.9.dp, G.pillBorder(G.yellow, active = true), Glass.pill)
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.VisibilityOff, null, tint = revealText, modifier = Modifier.size(15.dp))
                        Text("Tap to reveal", color = revealText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            } else {
                Column {
                    Text(memo.snippet.ifBlank { memo.content }, color = G.fg, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    if (memo.attachments.any { it.kind() == AttachmentKind.IMAGE } && media != null) {
                        val imgs = memo.attachments.filter { it.kind() == AttachmentKind.IMAGE }.take(3)
                        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            imgs.forEach { img ->
                                AttachmentThumbnailBox(img, media, Modifier.size(52.dp))
                            }
                        }
                    }
                }
            }

            if (memo.tags.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    memo.tags.take(6).forEach { tag ->
                        val customBg = resolveTagMetadata(tag, tagRules)?.backgroundColor?.toComposeColor()
                        val tagBg = customBg ?: G.pillBg(G.aqua, active = true)
                        val tagBorder = if (customBg != null) customBg.copy(alpha = 0.65f) else G.pillBorder(G.aqua, active = false)
                        val tagText = if (customBg != null) G.fg else G.pillText(G.aqua, active = true)
                        Text(
                            "#$tag",
                            color = tagText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(Glass.pill)
                                .background(tagBg)
                                .border(0.7.dp, tagBorder, Glass.pill)
                                .clickable { onTagClick(tag) }
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            val status = when {
                memo.hasConflict -> "Sync conflict · tap to resolve"
                memo.neverSync -> "Local only"
                memo.offlineOnly -> "Edited offline · waiting to sync"
                memo.fromCache -> buildString {
                    append("Cached offline")
                    if (memo.visibility.isNotBlank()) append(" · ${memo.visibility}")
                    if (memo.createTime.isNotBlank()) append(" · ${memo.createTime.take(10)}")
                }
                else -> buildString {
                    append(memo.visibility)
                    if (memo.state == "ARCHIVED") append(" · ARCHIVED")
                    if (!memo.space.isNullOrBlank()) append(" · ${memo.space.removePrefix("spaces/")}")
                    if (memo.createTime.isNotBlank()) append(" · ${memo.createTime.take(10)}")
                }
            }
            val statusColor = when {
                memo.hasConflict -> G.red
                memo.neverSync -> G.gray
                memo.offlineOnly -> G.yellow
                memo.fromCache -> G.aqua
                else -> G.gray
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isPinned) Icon(Icons.Rounded.PushPin, "Pinned", tint = G.yellow, modifier = Modifier.size(13.dp))
                Icon(visibilityIcon(memo.visibility), null, tint = G.gray, modifier = Modifier.size(12.dp))
                Text(status, style = MaterialTheme.typography.labelSmall, color = statusColor, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)

                memo.property?.let { prop ->
                    if (prop.hasLink) Icon(Icons.Rounded.Link, "Has link", tint = G.blue, modifier = Modifier.size(13.dp))
                    if (prop.hasCode) Icon(Icons.Rounded.Code, "Has code", tint = G.orange, modifier = Modifier.size(13.dp))
                    if (prop.hasTaskList) Icon(
                        Icons.Rounded.CheckBox,
                        "Tasks",
                        tint = if (prop.hasIncompleteTasks) G.yellow else G.green,
                        modifier = Modifier.size(13.dp)
                    )
                    if (prop.hasInlineImage) Icon(Icons.Rounded.Image, "Has inline image", tint = G.aqua, modifier = Modifier.size(13.dp))
                }
                if (memo.attachments.isNotEmpty()) Icon(Icons.Rounded.AttachFile, "Attachments", tint = G.gray, modifier = Modifier.size(13.dp))
                if (memo.location != null) Icon(Icons.Rounded.LocationOn, "Location", tint = G.green, modifier = Modifier.size(13.dp))
                if (memo.commentCount > 0) Text("💬 ${memo.commentCount}", color = G.fg4, fontSize = 11.sp)
                if (memo.reactions.isNotEmpty()) {
                    val topEmoji = memo.reactions.first().reactionType
                    Text("$topEmoji ${memo.reactions.size}", color = G.fg4, fontSize = 11.sp)
                }
            }
        }
        HorizontalDivider(color = if (swiping) Color.Transparent else G.palette.dividerInk, thickness = 0.5.dp)
    }
}

/** Compact metadata bar inside the editor: visibility, space, location, reactions, relations, share, archive. */
@Composable
internal fun EditorMetaStrip(
    visibility: String,
    space: String?,
    spaces: List<Space>,
    pinned: Boolean,
    state: String,
    location: MemoLocation?,
    isRemoteMemo: Boolean,
    parentMemo: Memo?,
    onOpenParent: ((Memo) -> Unit)?,
    onPickVisibility: () -> Unit,
    onPickSpace: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleArchive: () -> Unit,
    onEditLocation: () -> Unit,
    onOpenRelations: () -> Unit,
    onOpenShare: () -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp)) {
        if (parentMemo != null) {
            Row(
                Modifier.fillMaxWidth()
                    .padding(bottom = 4.dp)
                    .clip(Glass.small)
                    .background(G.purple.copy(alpha = 0.14f))
                    .border(1.dp, G.purple.copy(alpha = 0.35f), Glass.small)
                    .clickable { onOpenParent?.invoke(parentMemo) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Replying to: ${parentMemo.snippet.ifBlank { parentMemo.content }.take(60)}",
                    color = G.purple,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MetaChip(
                icon = visibilityIcon(visibility),
                label = visibility,
                active = true,
                onClick = onPickVisibility
            )
            if (spaces.isNotEmpty() || !space.isNullOrBlank()) {
                val spaceLabel = spaces.firstOrNull { it.name == space }?.title
                    ?: space?.removePrefix("spaces/")
                    ?: "Personal"
                MetaChip(
                    icon = Icons.Rounded.Group,
                    label = spaceLabel,
                    active = !space.isNullOrBlank(),
                    onClick = onPickSpace
                )
            }
            MetaChip(
                icon = Icons.Rounded.PushPin,
                label = if (pinned) "Pinned" else "Pin",
                active = pinned,
                onClick = onTogglePin
            )
            MetaChip(
                icon = Icons.Rounded.LocationOn,
                label = location?.placeholder?.ifBlank { "%.2f, %.2f".format(location.latitude, location.longitude) } ?: "Location",
                active = location != null,
                onClick = onEditLocation
            )
            if (isRemoteMemo) {
                MetaChip(
                    icon = Icons.Rounded.Link,
                    label = "Links",
                    active = false,
                    onClick = onOpenRelations
                )
                if (visibility != "SPACE" && state != "ARCHIVED") {
                    MetaChip(
                        icon = Icons.Rounded.Share,
                        label = "Share",
                        active = false,
                        onClick = onOpenShare
                    )
                }
                MetaChip(
                    icon = if (state == "ARCHIVED") Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                    label = if (state == "ARCHIVED") "Restore" else "Archive",
                    active = state == "ARCHIVED",
                    onClick = onToggleArchive
                )
            }
        }
    }
}

@Composable
private fun MetaChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val accent = if (active) G.yellow else G.fg4
    val fgColor = if (active) G.pillText(G.yellow, active = true) else G.fg
    Row(
        Modifier.clip(Glass.pill)
            .background(if (active) G.pillBg(G.yellow, active = true) else G.pillBg(G.fg4, active = false))
            .border(0.9.dp, G.pillBorder(accent, active = active), Glass.pill)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, null, tint = fgColor, modifier = Modifier.size(14.dp))
        Text(label, color = fgColor, fontSize = 11.sp, maxLines = 1)
    }
}

/** Reactions bar shown below preview content, allowing tapping to toggle or adding a new emoji reaction. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReactionsStrip(
    reactions: List<Reaction>,
    currentUser: User?,
    enabled: Boolean,
    onToggleReaction: (String) -> Unit
) {
    if (!enabled && reactions.isEmpty()) return
    var pickerOpen by remember { mutableStateOf(false) }
    val myUserName = currentUser?.username?.let { "users/$it" }.orEmpty()
    val grouped = remember(reactions, myUserName) {
        reactions.groupBy { it.reactionType }.map { (emoji, list) ->
            Triple(emoji, list.size, list.any { it.creator == myUserName })
        }
    }
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        grouped.forEach { (emoji, count, mine) ->
            val chipTint = if (mine) G.yellow else G.fg4
            Row(
                Modifier.clip(Glass.pill)
                    .background(G.pillBg(chipTint, active = mine))
                    .border(0.9.dp, G.pillBorder(chipTint, active = mine), Glass.pill)
                    .clickable(enabled = enabled) { onToggleReaction(emoji) }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(emoji, fontSize = 14.sp)
                Text(count.toString(), color = if (mine) G.pillText(G.yellow, active = true) else G.fg4, fontSize = 12.sp)
            }
        }
        if (enabled) {
            Row(
                Modifier.clip(Glass.pill)
                    .background(G.pillBg(G.fg4, active = false))
                    .border(0.9.dp, G.pillBorder(G.fg4, active = false), Glass.pill)
                    .clickable { pickerOpen = true }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.AddReaction, "Add reaction", tint = G.fg4, modifier = Modifier.size(16.dp))
            }
        }
    }

    if (pickerOpen) {
        var customEmoji by remember { mutableStateOf("") }
        val presets = listOf("👍", "❤️", "🎉", "🚀", "😄", "👀", "🔥", "🤔", "👏", "✅")
        GlassDialog(onDismissRequest = { pickerOpen = false }) {
            Text("React to memo", color = G.fg, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                presets.forEach { e ->
                    Box(
                        Modifier.clip(Glass.pill)
                            .background(G.fg.copy(alpha = 0.08f))
                            .border(1.dp, G.fg.copy(alpha = 0.16f), Glass.pill)
                            .clickable { pickerOpen = false; onToggleReaction(e) }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) { Text(e, fontSize = 20.sp) }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = customEmoji,
                    onValueChange = { customEmoji = it },
                    label = { Text("Custom emoji") },
                    singleLine = true,
                    shape = Glass.small,
                    colors = glassFieldColors(),
                    modifier = Modifier.weight(1f)
                )
                GlassPillButton("Send", {
                    val e = customEmoji.trim()
                    if (e.isNotEmpty()) {
                        pickerOpen = false
                        onToggleReaction(e)
                    }
                }, color = G.yellow, enabled = customEmoji.isNotBlank())
            }
        }
    }
}

/** Link preview cards fetched via BatchGetLinkMetadata. */
@Composable
internal fun LinkPreviewsSection(
    previews: List<LinkMetadata>,
    imageFetcher: (suspend (String) -> Bitmap?)?
) {
    val valid = previews.filter { it.title.isNotBlank() || it.description.isNotBlank() }
    if (valid.isEmpty()) return
    val uriHandler = LocalUriHandler.current
    Column(Modifier.fillMaxWidth().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Links", color = G.gray, style = MaterialTheme.typography.labelSmall)
        valid.forEach { meta ->
            var thumb by remember(meta.image) { mutableStateOf<Bitmap?>(null) }
            LaunchedEffect(meta.image, imageFetcher) {
                if (meta.image.isNotBlank() && imageFetcher != null) {
                    thumb = runCatching { imageFetcher(meta.image) }.getOrNull()
                }
            }
            Row(
                Modifier.fillMaxWidth()
                    .glass(Glass.small, tint = G.bg1, strength = 0.85f)
                    .clickable { runCatching { uriHandler.openUri(meta.url) } }
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                thumb?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(54.dp).clip(RoundedCornerShape(8.dp))
                    )
                }
                Column(Modifier.weight(1f)) {
                    if (meta.title.isNotBlank()) {
                        Text(meta.title, color = G.fg, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (meta.description.isNotBlank()) {
                        Text(meta.description, color = G.fg4, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Text(meta.url, color = G.blue, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Dialogs (Visibility, Space, Location, Relations, Shares, Filter Builder, Tag Cloud)

@Composable
internal fun VisibilityPickerDialog(
    current: String,
    hasSpace: Boolean,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val options = listOf(
        Triple("PRIVATE", "Private", "Only you can read this memo"),
        Triple("PROTECTED", "Protected", "Signed-in users on this instance"),
        Triple("PUBLIC", "Public", "Anyone (when instance is public)")
    ) + if (hasSpace) listOf(Triple("SPACE", "Space", "Active members of the selected space")) else emptyList()

    GlassDialog(onDismissRequest = onDismiss) {
        Text("Memo visibility", color = G.fg, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(10.dp))
        options.forEach { (value, title, desc) ->
            val active = current == value
            Row(
                Modifier.fillMaxWidth()
                    .clip(Glass.small)
                    .background(if (active) G.yellow.copy(alpha = 0.14f) else Color.Transparent)
                    .clickable { onSelect(value); onDismiss() }
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(visibilityIcon(value), null, tint = if (active) G.yellow else G.fg4)
                Column(Modifier.weight(1f)) {
                    Text(title, color = if (active) G.yellow else G.fg, fontWeight = FontWeight.SemiBold)
                    Text(desc, color = G.gray, fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        GlassPillButton("Close", onDismiss, color = G.fg, tint = G.bg3, modifier = Modifier.align(Alignment.End))
    }
}

@Composable
internal fun SpacePickerDialog(
    currentSpace: String?,
    spaces: List<Space>,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    GlassDialog(onDismissRequest = onDismiss) {
        Text("Memo space", color = G.fg, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(10.dp))
        Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
            Row(
                Modifier.fillMaxWidth()
                    .clip(Glass.small)
                    .background(if (currentSpace.isNullOrBlank()) G.yellow.copy(alpha = 0.14f) else Color.Transparent)
                    .clickable { onSelect(null); onDismiss() }
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Personal space (no space)", color = if (currentSpace.isNullOrBlank()) G.yellow else G.fg)
            }
            spaces.forEach { sp ->
                val active = currentSpace == sp.name
                val iconText = sp.icon?.emoji?.takeIf { it.isNotBlank() } ?: "📁"
                Row(
                    Modifier.fillMaxWidth()
                        .clip(Glass.small)
                        .background(if (active) G.yellow.copy(alpha = 0.14f) else Color.Transparent)
                        .clickable { onSelect(sp.name); onDismiss() }
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(iconText, fontSize = 16.sp)
                    Column {
                        Text(sp.title, color = if (active) G.yellow else G.fg, fontWeight = FontWeight.Medium)
                        if (sp.description.isNotBlank()) Text(sp.description, color = G.gray, fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        GlassPillButton("Close", onDismiss, color = G.fg, tint = G.bg3, modifier = Modifier.align(Alignment.End))
    }
}

@Composable
internal fun LocationEditDialog(
    current: MemoLocation?,
    onSave: (MemoLocation?) -> Unit,
    onDismiss: () -> Unit
) {
    var place by remember { mutableStateOf(current?.placeholder.orEmpty()) }
    var lat by remember { mutableStateOf(current?.latitude?.toString().orEmpty()) }
    var lon by remember { mutableStateOf(current?.longitude?.toString().orEmpty()) }

    GlassDialog(onDismissRequest = onDismiss) {
        Text("Memo location", color = G.fg, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(place, { place = it }, label = { Text("Place name (e.g. Office)") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(lat, { lat = it }, label = { Text("Latitude") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.weight(1f))
            OutlinedTextField(lon, { lon = it }, label = { Text("Longitude") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            if (current != null) {
                GlassPillButton("Clear", { onSave(null); onDismiss() }, color = G.red)
            }
            GlassPillButton("Cancel", onDismiss, color = G.fg, tint = G.bg3)
            GlassPillButton("Save", {
                val la = lat.trim().toDoubleOrNull() ?: 0.0
                val lo = lon.trim().toDoubleOrNull() ?: 0.0
                if (place.isBlank() && la == 0.0 && lo == 0.0) onSave(null)
                else onSave(MemoLocation(place.trim(), la, lo))
                onDismiss()
            }, color = G.yellow)
        }
    }
}

@Composable
internal fun MemoRelationsDialog(
    memo: Memo,
    allMemos: List<Memo>,
    api: MemosApi,
    onOpenMemo: (Memo) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var relations by remember { mutableStateOf<List<MemoRelation>>(emptyList()) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var filterText by remember { mutableStateOf("") }

    LaunchedEffect(memo.name) {
        busy = true; error = ""
        runCatching { api.listRelations(memo.name) }
            .onSuccess { relations = it }
            .onFailure { error = friendlyMessage(it) }
        busy = false
    }

    val outgoingTargets = remember(relations, memo.name) {
        relations.filter { it.type == "REFERENCE" && it.memo.name == memo.name }.map { it.relatedMemo.name }.toSet()
    }
    val incomingSources = remember(relations, memo.name) {
        relations.filter { it.type == "REFERENCE" && it.relatedMemo.name == memo.name }
    }

    fun updateTargets(newTargets: List<String>) {
        scope.launch {
            busy = true; error = ""
            runCatching {
                api.setRelations(memo.name, newTargets)
                relations = api.listRelations(memo.name)
            }.onFailure { error = friendlyMessage(it) }
            busy = false
        }
    }

    GlassDialog(onDismissRequest = onDismiss) {
        Text("Memo relations", color = G.fg, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        if (busy) CircularProgressIndicator(color = G.yellow, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)

        if (incomingSources.isNotEmpty()) {
            Text("Referenced by", color = G.gray, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            incomingSources.forEach { rel ->
                Text(
                    "← ${rel.memo.snippet.ifBlank { rel.memo.name }}",
                    color = G.aqua,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().clickable {
                        onDismiss()
                        allMemos.firstOrNull { it.name == rel.memo.name }?.let(onOpenMemo)
                    }.padding(vertical = 4.dp)
                )
            }
        }

        Text("References", color = G.gray, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        OutlinedTextField(
            value = filterText,
            onValueChange = { filterText = it },
            placeholder = { Text("Filter memos to link") },
            singleLine = true,
            shape = Glass.small,
            colors = glassFieldColors(),
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
        )
        val candidates = allMemos.filter {
            !it.offlineOnly && it.name != memo.name && it.name.startsWith("memos/") &&
                (filterText.isBlank() || it.content.contains(filterText, ignoreCase = true))
        }.take(30)
        LazyColumn(Modifier.heightIn(max = 260.dp)) {
            items(candidates, key = { it.name }) { cand ->
                val linked = cand.name in outgoingTargets
                Row(
                    Modifier.fillMaxWidth().clickable {
                        val next = if (linked) outgoingTargets - cand.name else outgoingTargets + cand.name
                        updateTargets(next.toList())
                    }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = linked,
                        onCheckedChange = {
                            val next = if (linked) outgoingTargets - cand.name else outgoingTargets + cand.name
                            updateTargets(next.toList())
                        },
                        colors = CheckboxDefaults.colors(checkedColor = G.yellow)
                    )
                    Text(
                        cand.snippet.ifBlank { cand.content }.ifBlank { cand.name },
                        color = G.fg,
                        fontSize = 13.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        GlassPillButton("Close", onDismiss, color = G.yellow, modifier = Modifier.align(Alignment.End))
    }
}

@Suppress("DEPRECATION")
@Composable
internal fun MemoSharesDialog(
    memo: Memo,
    baseUrl: String,
    api: MemosApi,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val clip = LocalClipboardManager.current
    var shares by remember { mutableStateOf<List<MemoShare>>(emptyList()) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }

    LaunchedEffect(memo.name) {
        busy = true; error = ""
        runCatching { api.listShares(memo.name) }
            .onSuccess { shares = it }
            .onFailure { error = friendlyMessage(it) }
        busy = false
    }

    GlassDialog(onDismissRequest = onDismiss) {
        Text("Share links", color = G.fg, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        if (busy) CircularProgressIndicator(color = G.yellow, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)

        if (shares.isEmpty() && !busy) {
            Text("No active share links for this memo.", color = G.gray, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp))
        } else {
            LazyColumn(Modifier.heightIn(max = 260.dp)) {
                items(shares, key = { it.name }) { share ->
                    val shareUrl = "${baseUrl.trimEnd('/')}/s/${share.token}"
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp).glass(Glass.small).padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f).clickable { clip.setText(AnnotatedString(shareUrl)) }) {
                            Text(share.token, color = G.yellow, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                share.expireTime?.let { "Expires ${it.take(10)}" } ?: "Never expires · tap to copy",
                                color = G.gray,
                                fontSize = 11.sp
                            )
                        }
                        IconButton(onClick = {
                            scope.launch {
                                busy = true
                                runCatching {
                                    api.deleteShare(share.name)
                                    shares = shares.filterNot { it.name == share.name }
                                }.onFailure { error = friendlyMessage(it) }
                                busy = false
                            }
                        }) {
                            Icon(Icons.Rounded.DeleteOutline, "Revoke", tint = G.red)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            GlassPillButton("Close", onDismiss, color = G.fg, tint = G.bg3)
            GlassPillButton("Create link", {
                scope.launch {
                    busy = true; error = ""
                    runCatching {
                        val created = api.createShare(memo.name)
                        shares = shares + created
                        clip.setText(AnnotatedString("${baseUrl.trimEnd('/')}/s/${created.token}"))
                    }.onFailure { error = friendlyMessage(it) }
                    busy = false
                }
            }, color = G.yellow)
        }
    }
}

/** Advanced CEL Filter Builder + "Save as MemoView" dialog. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FilterBuilderDialog(
    initialCel: String,
    canSaveView: Boolean,
    onApply: (String) -> Unit,
    onSaveAsView: ((title: String, filter: String, emoji: String) -> Unit)?,
    onDismiss: () -> Unit
) {
    var pinnedOnly by remember { mutableStateOf(false) }
    var visibility by remember { mutableStateOf("") }
    var hasLink by remember { mutableStateOf(false) }
    var hasCode by remember { mutableStateOf(false) }
    var hasTaskList by remember { mutableStateOf(false) }
    var hasIncomplete by remember { mutableStateOf(false) }
    var hasImage by remember { mutableStateOf(false) }
    var hasAttachments by remember { mutableStateOf(false) }
    var hasLocation by remember { mutableStateOf(false) }
    var dateWindow by remember { mutableStateOf("") } // "", "24h", "7d", "30d"
    var rawCel by remember { mutableStateOf(initialCel) }
    var saveTitle by remember { mutableStateOf("") }
    var saveEmoji by remember { mutableStateOf("🔖") }
    var savingView by remember { mutableStateOf(false) }

    fun rebuildCel(): String {
        val parts = mutableListOf<String>()
        if (pinnedOnly) parts += "pinned == true"
        if (visibility.isNotBlank()) parts += "visibility == \"$visibility\""
        if (hasLink) parts += "has_link == true"
        if (hasCode) parts += "has_code == true"
        if (hasTaskList) parts += "has_task_list == true"
        if (hasIncomplete) parts += "has_incomplete_tasks == true"
        if (hasImage) parts += "has_image == true"
        if (hasAttachments) parts += "has_attachments == true"
        if (hasLocation) parts += "has_location == true"
        if (dateWindow.isNotBlank()) parts += "created_ts >= now - duration(\"$dateWindow\")"
        return parts.joinToString(" && ")
    }

    @Composable
    fun FilterToggle(label: String, checked: Boolean, onToggle: () -> Unit) {
        val accent = if (checked) G.yellow else G.fg4
        Row(
            Modifier.clip(Glass.pill)
                .background(G.pillBg(accent, active = checked))
                .border(0.9.dp, G.pillBorder(accent, active = checked), Glass.pill)
                .clickable(onClick = onToggle)
                .padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Text(label, color = if (checked) G.pillText(G.yellow, active = true) else G.fg, fontSize = 12.sp)
        }
    }

    GlassDialog(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Filter memos (CEL)", color = G.fg, style = MaterialTheme.typography.titleLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterToggle("Pinned", pinnedOnly) { pinnedOnly = !pinnedOnly; rawCel = rebuildCel() }
                FilterToggle("Has link", hasLink) { hasLink = !hasLink; rawCel = rebuildCel() }
                FilterToggle("Has code", hasCode) { hasCode = !hasCode; rawCel = rebuildCel() }
                FilterToggle("Tasks", hasTaskList) { hasTaskList = !hasTaskList; rawCel = rebuildCel() }
                FilterToggle("Incomplete tasks", hasIncomplete) { hasIncomplete = !hasIncomplete; rawCel = rebuildCel() }
                FilterToggle("Has image", hasImage) { hasImage = !hasImage; rawCel = rebuildCel() }
                FilterToggle("Attachments", hasAttachments) { hasAttachments = !hasAttachments; rawCel = rebuildCel() }
                FilterToggle("Location", hasLocation) { hasLocation = !hasLocation; rawCel = rebuildCel() }
            }
            Text("Visibility", color = G.gray, fontSize = 12.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("" to "Any", "PRIVATE" to "Private", "PROTECTED" to "Protected", "PUBLIC" to "Public", "SPACE" to "Space").forEach { (v, l) ->
                    FilterToggle(l, visibility == v) { visibility = v; rawCel = rebuildCel() }
                }
            }
            Text("Created within", color = G.gray, fontSize = 12.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("" to "Any time", "24h" to "24 hours", "7d" to "7 days", "30d" to "30 days").forEach { (d, l) ->
                    FilterToggle(l, dateWindow == d) { dateWindow = d; rawCel = rebuildCel() }
                }
            }
            OutlinedTextField(
                value = rawCel,
                onValueChange = { rawCel = it },
                label = { Text("CEL expression") },
                placeholder = { Text("e.g. pinned == true && \"work\" in tags") },
                shape = Glass.small,
                colors = glassFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            if (canSaveView && onSaveAsView != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Save as view", color = G.fg4, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    LiquidSwitch(
                        checked = savingView,
                        onCheckedChange = { savingView = it }
                    )
                }
                if (savingView) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(saveEmoji, { saveEmoji = it }, label = { Text("Icon") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.width(72.dp))
                        OutlinedTextField(saveTitle, { saveTitle = it }, label = { Text("View title") }, singleLine = true, shape = Glass.small, colors = glassFieldColors(), modifier = Modifier.weight(1f))
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                GlassPillButton("Clear", { onApply(""); onDismiss() }, color = G.red)
                GlassPillButton("Cancel", onDismiss, color = G.fg, tint = G.bg3)
                GlassPillButton("Apply", {
                    val cel = rawCel.trim()
                    if (savingView && saveTitle.isNotBlank() && cel.isNotBlank()) {
                        onSaveAsView?.invoke(saveTitle.trim(), cel, saveEmoji.trim())
                    }
                    onApply(cel)
                    onDismiss()
                }, color = G.yellow)
            }
        }
    }
}

/** Hierarchical Tag Cloud dialog with tag rule colors. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TagCloudDialog(
    tagCounts: Map<String, Int>,
    tagRules: Map<String, TagMetadata>,
    onSelectTag: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val tree = remember(tagCounts) { buildHierarchicalTags(tagCounts) }
    var flatMode by remember { mutableStateOf(false) }

    fun flatten(nodes: List<HierarchicalTagNode>): List<HierarchicalTagNode> = buildList {
        for (n in nodes) {
            add(n)
            addAll(flatten(n.children))
        }
    }
    val treeRows = remember(tree) { flatten(tree) }

    GlassDialog(onDismissRequest = onDismiss) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Tag Cloud", color = G.fg, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            TextButton(onClick = { flatMode = !flatMode }) {
                Text(if (flatMode) "Tree" else "Flat", color = G.yellow)
            }
        }
        Spacer(Modifier.height(6.dp))
        if (tagCounts.isEmpty()) {
            Text("No tags yet.", color = G.gray)
        } else if (flatMode) {
            Box(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    tagCounts.entries.sortedByDescending { it.value }.forEach { (tag, count) ->
                        val customBg = resolveTagMetadata(tag, tagRules)?.backgroundColor?.toComposeColor()
                        val bg = customBg ?: G.pillBg(G.fg4, active = false)
                        Row(
                            Modifier.clip(Glass.pill)
                                .background(bg)
                                .border(0.8.dp, if (customBg != null) customBg.copy(alpha = 0.65f) else G.pillBorder(G.fg4, active = false), Glass.pill)
                                .clickable { onSelectTag(tag); onDismiss() }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("#$tag", color = G.fg, fontSize = 13.sp)
                            Text(" $count", color = G.pillText(G.yellow, active = true), fontSize = 12.sp)
                        }
                    }
                }
            }
        } else {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(treeRows, key = { it.fullPath }) { node ->
                    val bg = resolveTagMetadata(node.fullPath, tagRules)?.backgroundColor?.toComposeColor() ?: G.fg.copy(alpha = 0.07f)
                    Row(
                        Modifier.fillMaxWidth()
                            .padding(start = (node.depth * 14).dp, top = 3.dp, bottom = 3.dp)
                            .clip(Glass.small)
                            .background(bg)
                            .clickable { onSelectTag(node.fullPath); onDismiss() }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (node.depth == 0) "#${node.segment}" else "↳ ${node.segment}",
                            color = G.fg,
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Text(node.totalCount.toString(), color = G.yellow, fontSize = 12.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        GlassPillButton("Close", onDismiss, color = G.yellow, modifier = Modifier.align(Alignment.End))
    }
}
