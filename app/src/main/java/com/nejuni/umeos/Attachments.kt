package com.nejuni.umeos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.SelectAll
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * The attachment chips shown above the note, in both edit and preview mode.
 *
 * - Tap opens the attachment (or toggles it while selecting).
 * - Long press opens a glass menu: rename, delete, or select several to delete in one go.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AttachmentStrip(
    attachments: List<Attachment>,
    onClick: (Attachment) -> Unit,
    onRename: (Attachment, String) -> Unit,
    onDelete: (List<Attachment>) -> Unit
) {
    if (attachments.isEmpty()) return
    val haptic = LocalHapticFeedback.current
    var menuFor by remember { mutableStateOf<Attachment?>(null) }
    var renaming by remember { mutableStateOf<Attachment?>(null) }
    var deleting by remember { mutableStateOf<List<Attachment>?>(null) }
    var selecting by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<Set<String>>(emptySet()) }

    // Drop selections whose attachment is gone (after a delete or a refresh).
    LaunchedEffect(attachments) {
        picked = picked.filter { name -> attachments.any { it.name == name } }.toSet()
    }
    BackHandler(enabled = selecting) { selecting = false; picked = emptySet() }

    val chosen = attachments.filter { it.name in picked }

    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp).glass(Glass.small).padding(vertical = 6.dp)) {
        if (selecting) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(onClick = { selecting = false; picked = emptySet() }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.Close, "Cancel selection", tint = G.fg)
                }
                Text(
                    "${chosen.size} selected", color = G.fg, style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f), maxLines = 1
                )
                IconButton(
                    onClick = { picked = if (chosen.size == attachments.size) emptySet() else attachments.map { it.name }.toSet() },
                    modifier = Modifier.size(36.dp)
                ) { Icon(Icons.Filled.SelectAll, "Select all", tint = G.fg) }
                if (chosen.size == 1) {
                    GlassPillButton("Rename", { renaming = chosen.first() }, color = G.fg, tint = G.bg3, icon = Icons.Filled.Edit, height = 34.dp)
                }
                GlassPillButton(
                    "Delete", { deleting = chosen }, color = G.red, icon = Icons.Filled.Delete,
                    enabled = chosen.isNotEmpty(), height = 34.dp
                )
            }
        } else {
            Text(
                "Attachments · tap to open · hold for options", color = G.gray, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            attachments.forEach { attachment ->
                val mime = attachment.type.lowercase()
                val kind = when {
                    mime.startsWith("image/") -> "IMAGE"
                    mime.startsWith("video/") -> "VIDEO"
                    mime.startsWith("audio/") -> "AUDIO"
                    else -> "FILE"
                }
                val isPicked = attachment.name in picked
                Box(
                    modifier = Modifier.widthIn(max = 240.dp)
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
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (selecting) {
                            Icon(
                                Icons.Filled.CheckCircle, null,
                                tint = if (isPicked) G.yellow else G.fg.copy(alpha = 0.25f),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Column {
                            Text(kind, color = G.yellow, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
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
            SheetRow(Icons.Filled.Edit, "Rename", "Change the file name") { menuFor = null; renaming = target }
            SheetRow(Icons.Filled.Delete, "Delete", "Remove this attachment", tint = G.red) { menuFor = null; deleting = listOf(target) }
            SheetRow(Icons.Filled.CheckCircle, "Select several", "Pick more to delete together") {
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
