package com.nejuni.umeos

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

internal fun attachmentKindIcon(kind: AttachmentKind): ImageVector = when (kind) {
    AttachmentKind.IMAGE -> Icons.Rounded.Image
    AttachmentKind.VIDEO -> Icons.Rounded.VideoFile
    AttachmentKind.AUDIO -> Icons.Rounded.AudioFile
    AttachmentKind.PDF -> Icons.Rounded.PictureAsPdf
    AttachmentKind.TEXT -> Icons.Rounded.Description
    AttachmentKind.ARCHIVE -> Icons.Rounded.FolderZip
    AttachmentKind.CODE -> Icons.Rounded.Code
    AttachmentKind.SPREADSHEET -> Icons.Rounded.TableChart
    AttachmentKind.DOCUMENT -> Icons.AutoMirrored.Rounded.Article
    AttachmentKind.OTHER -> Icons.AutoMirrored.Rounded.InsertDriveFile
}

@Composable
internal fun AttachmentThumbnailBox(
    attachment: Attachment,
    media: MediaLoader,
    modifier: Modifier = Modifier
) {
    var thumb by remember(attachment.name) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(attachment.name) {
        thumb = runCatching { media.thumbnail(attachment) }.getOrNull()
    }
    Box(
        modifier.clip(RoundedCornerShape(10.dp)).background(G.bg0H.copy(alpha = 0.55f)),
        contentAlignment = Alignment.Center
    ) {
        val bmp = thumb
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = attachment.filename,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(Icons.Rounded.Image, null, tint = G.yellow.copy(alpha = 0.7f), modifier = Modifier.size(24.dp))
        }
        if (attachment.isMotionPhoto()) {
            Text(
                "LIVE",
                color = G.onAccent,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(G.yellow.copy(alpha = 0.9f))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            )
        }
    }
}

/**
 * The attachment strip & optional photo grid shown above the note, in both edit and preview mode.
 *
 * - Tap opens the attachment (or toggles it while selecting).
 * - Long press opens a glass menu: rename, delete, insert markdown link, or select several.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AttachmentStrip(
    attachments: List<Attachment>,
    media: MediaLoader,
    onClick: (Attachment) -> Unit,
    onRename: (Attachment, String) -> Unit,
    onDelete: (List<Attachment>) -> Unit,
    onDownload: ((List<Attachment>) -> Unit)? = null,
    onInsertMarkdown: ((Attachment) -> Unit)? = null
) {
    if (attachments.isEmpty()) return
    val haptic = LocalHapticFeedback.current
    var menuFor by remember { mutableStateOf<Attachment?>(null) }
    var renaming by remember { mutableStateOf<Attachment?>(null) }
    var deleting by remember { mutableStateOf<List<Attachment>?>(null) }
    var selecting by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showPhotoGrid by remember { mutableStateOf(false) }

    LaunchedEffect(attachments) {
        picked = picked.filter { name -> attachments.any { it.name == name } }.toSet()
    }
    BackHandler(enabled = selecting) { selecting = false; picked = emptySet() }

    val chosen = attachments.filter { it.name in picked }
    val imageAttachments = remember(attachments) { attachments.filter { it.kind() == AttachmentKind.IMAGE } }

    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp).glass(Glass.small).padding(vertical = 6.dp)) {
        if (selecting) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(onClick = { selecting = false; picked = emptySet() }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.Close, "Cancel selection", tint = G.fg)
                }
                Text(
                    "${chosen.size}", color = G.fg, style = MaterialTheme.typography.labelLarge,
                    maxLines = 1
                )
                IconButton(
                    onClick = { picked = if (chosen.size == attachments.size) emptySet() else attachments.map { it.name }.toSet() },
                    modifier = Modifier.size(34.dp)
                ) { Icon(Icons.Rounded.SelectAll, "Select all", tint = G.fg) }
                Row(
                    Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (chosen.size == 1) {
                        GlassPillButton("Rename", { renaming = chosen.first() }, color = G.fg, tint = G.bg3, icon = Icons.Rounded.Edit, height = 32.dp)
                    }
                    GlassPillButton(
                        "Delete", { deleting = chosen }, color = G.red, icon = Icons.Rounded.DeleteOutline,
                        enabled = chosen.isNotEmpty(), height = 32.dp
                    )
                    if (onDownload != null) {
                        GlassPillButton(
                            "Download",
                            {
                                val toDownload = chosen
                                selecting = false
                                picked = emptySet()
                                onDownload(toDownload)
                            },
                            color = G.aqua,
                            icon = Icons.Rounded.Download,
                            enabled = chosen.isNotEmpty(),
                            height = 32.dp
                        )
                    }
                }
            }
        } else {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Attachments (${attachments.size}) · tap to open · hold for options",
                    color = G.gray,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.weight(1f)
                )
                if (imageAttachments.size >= 2) {
                    IconButton(onClick = { showPhotoGrid = !showPhotoGrid }, modifier = Modifier.size(28.dp)) {
                        Icon(
                            Icons.Rounded.GridView,
                            "Toggle photo grid",
                            tint = if (showPhotoGrid) G.yellow else G.fg4,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        if (showPhotoGrid && imageAttachments.isNotEmpty() && !selecting) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                imageAttachments.chunked(3).forEach { rowItems ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rowItems.forEach { att ->
                            AttachmentThumbnailBox(
                                attachment = att,
                                media = media,
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .combinedClickable(
                                        onClick = { onClick(att) },
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            menuFor = att
                                        }
                                    )
                            )
                        }
                        repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            attachments.forEach { attachment ->
                val kind = attachment.kind()
                val isPicked = attachment.name in picked
                Box(
                    modifier = Modifier.widthIn(max = 260.dp)
                        .glass(Glass.small, tint = G.bg1, strength = 0.8f)
                        .then(
                            if (isPicked) Modifier
                                .background(G.yellow.copy(alpha = 0.10f), Glass.small)
                                .border(1.5.dp, G.yellow.copy(alpha = 0.85f), Glass.small)
                            else Modifier
                        )
                        .combinedClickable(
                            onClick = {
                                if (selecting) {
                                    picked = if (isPicked) picked - attachment.name else picked + attachment.name
                                } else onClick(attachment)
                            },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                if (selecting) {
                                    picked = if (isPicked) picked - attachment.name else picked + attachment.name
                                } else menuFor = attachment
                            }
                        )
                ) {
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (selecting) {
                            Icon(
                                Icons.Rounded.CheckCircle, null,
                                tint = if (isPicked) G.yellow else G.fg.copy(alpha = 0.25f),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                        } else if (kind == AttachmentKind.IMAGE) {
                            AttachmentThumbnailBox(attachment, media, Modifier.size(44.dp))
                            Spacer(Modifier.width(10.dp))
                        } else {
                            Box(
                                Modifier.size(38.dp).glass(Glass.small, tint = G.yellow, strength = 0.6f),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(attachmentKindIcon(kind), null, tint = G.yellow, modifier = Modifier.size(20.dp))
                            }
                            Spacer(Modifier.width(10.dp))
                        }
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(kind.name, color = G.yellow, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                if (attachment.isMotionPhoto()) {
                                    Text("LIVE", color = G.aqua, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                }
                            }
                            Text(attachment.filename, color = G.fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${attachment.type} · ${formatAttachmentSize(attachment.size)}",
                                color = if (isPicked) G.fg.copy(alpha = 0.75f) else G.gray,
                                style = MaterialTheme.typography.labelSmall, maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }

    menuFor?.let { target ->
        GlassDialog(onDismissRequest = { menuFor = null }) {
            Text(
                target.filename, color = G.fg, style = MaterialTheme.typography.titleMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp, end = 10.dp)
            )
            Text(
                "${target.type} · ${formatAttachmentSize(target.size)}", color = G.gray,
                style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(start = 10.dp, bottom = 8.dp)
            )
            if (onInsertMarkdown != null) {
                SheetRow(Icons.Rounded.Image, "Insert link into note", "Embed ![](file/attachments/…)") {
                    menuFor = null
                    onInsertMarkdown(target)
                }
            }
            SheetRow(Icons.Rounded.Edit, "Rename", "Change the file name") { menuFor = null; renaming = target }
            if (onDownload != null) {
                SheetRow(Icons.Rounded.Download, "Download", "Save to Downloads/umeos", tint = G.aqua) {
                    menuFor = null
                    onDownload(listOf(target))
                }
            }
            SheetRow(Icons.Rounded.DeleteOutline, "Delete", "Remove this attachment", tint = G.red) { menuFor = null; deleting = listOf(target) }
            SheetRow(Icons.Rounded.CheckCircle, "Select several", "Pick more to delete or download") {
                menuFor = null; selecting = true; picked = setOf(target.name)
            }
            Spacer(Modifier.height(4.dp))
            GlassPillButton("Cancel", { menuFor = null }, color = G.fg, tint = G.bg3, modifier = Modifier.align(Alignment.End))
        }
    }

    renaming?.let { target ->
        RenameAttachmentDialog(
            current = target.filename,
            onDismiss = { renaming = null },
            onConfirm = { newName ->
                renaming = null
                selecting = false
                picked = emptySet()
                if (newName != target.filename) onRename(target, newName)
            }
        )
    }

    deleting?.let { doomed ->
        val one = doomed.size == 1
        GlassAlert(
            title = if (one) "Delete attachment?" else "Delete ${doomed.size} attachments?",
            message = if (one) "“${doomed.first().filename}” will be removed from the server. This action cannot be undone."
            else "These ${doomed.size} files will be removed from the server. This action cannot be undone.",
            confirmText = "Delete",
            destructive = true,
            onConfirm = {
                deleting = null
                selecting = false
                picked = emptySet()
                onDelete(doomed)
            },
            onDismiss = { deleting = null }
        )
    }
}

/** Glass prompt for a new file name. The name without its extension is pre-selected. */
@Composable
private fun RenameAttachmentDialog(current: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    val dot = current.lastIndexOf('.')
    val baseEnd = if (dot > 0) dot else current.length
    var value by remember { mutableStateOf(TextFieldValue(current, TextRange(0, baseEnd))) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val cleaned = value.text.trim()
    val valid = cleaned.isNotEmpty() && '/' !in cleaned && '\\' !in cleaned

    LaunchedEffect(Unit) {
        delay(120)
        runCatching { focus.requestFocus() }
        keyboard?.show()
    }
    GlassDialog(onDismissRequest = onDismiss) {
        Text("Rename attachment", color = G.fg, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = value,
            onValueChange = { value = it },
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
            singleLine = true,
            shape = Glass.small,
            colors = glassFieldColors(),
            label = { Text("File name") },
            isError = !valid && value.text.isNotEmpty()
        )
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
            GlassPillButton("Cancel", onDismiss, color = G.fg, tint = G.bg3)
            GlassPillButton("Rename", { onConfirm(cleaned) }, color = G.yellow, enabled = valid)
        }
    }
}
