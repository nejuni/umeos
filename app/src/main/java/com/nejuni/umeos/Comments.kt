package com.nejuni.umeos

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Everything the comments panel needs. Comments are memos whose `parent` is the open memo,
 * so [items] are plain [Memo] objects.
 */
internal class CommentsUi(
    val enabled: Boolean,
    val open: Boolean,
    val items: List<Memo>,
    val busy: Boolean,
    val error: String,
    val onToggle: () -> Unit,
    /** Adds a comment; [onDone] runs only when the server accepted it. */
    val onAdd: (text: String, onDone: () -> Unit) -> Unit,
    val onDelete: (Memo) -> Unit
)

private val commentTime: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, HH:mm").withZone(ZoneId.systemDefault())

private fun formatCommentTime(iso: String): String =
    runCatching { commentTime.format(Instant.parse(iso)) }.getOrDefault("")

@Composable
internal fun CommentsPanel(ui: CommentsUi, modifier: Modifier = Modifier) {
    var text by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<Memo?>(null) }
    Column(modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(G.fg.copy(alpha = 0.14f)))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Comments",
                color = G.yellow,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f)
            )
            if (ui.enabled) Text("${ui.items.size}", color = G.gray, fontSize = 12.sp)
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 10.dp)) {
            when {
                !ui.enabled -> Text(
                    "Save this memo to the server first, then you can add comments.",
                    color = G.gray, fontSize = 13.sp, modifier = Modifier.padding(6.dp)
                )
                ui.busy && ui.items.isEmpty() -> Text("Loading comments…", color = G.gray, fontSize = 13.sp, modifier = Modifier.padding(6.dp))
                ui.items.isEmpty() -> Text("No comments yet.", color = G.gray, fontSize = 13.sp, modifier = Modifier.padding(6.dp))
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(ui.items, key = { it.name }) { comment -> CommentRow(comment) { deleteTarget = it } }
                }
            }
        }
        if (ui.error.isNotBlank()) {
            Text(ui.error, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }
        if (ui.enabled) {
            Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Add a comment") },
                    colors = glassFieldColors(),
                    shape = Glass.small,
                    maxLines = 4
                )
                val canSend = text.isNotBlank() && !ui.busy
                IconButton(
                    enabled = canSend,
                    onClick = { ui.onAdd(text.trim()) { text = "" } }
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, "Send comment", tint = if (canSend) G.yellow else G.fg.copy(alpha = 0.4f))
                }
            }
        }
    }
    deleteTarget?.let { comment ->
        GlassAlert(
            title = "Delete comment?",
            message = "Delete this comment? This action cannot be undone.",
            confirmText = "Delete",
            destructive = true,
            onConfirm = { deleteTarget = null; ui.onDelete(comment) },
            onDismiss = { deleteTarget = null }
        )
    }
}

/** One comment. Swipe it left, like a note in the list, to be asked whether to delete it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CommentRow(comment: Memo, onRequestDelete: (Memo) -> Unit) {
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { value ->
        if (value == SwipeToDismissBoxValue.EndToStart) onRequestDelete(comment)
        false
    })
    val swiping = state.dismissDirection != SwipeToDismissBoxValue.Settled
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = false,
        modifier = Modifier.padding(vertical = 4.dp),
        backgroundContent = {
            if (swiping) SwipeActionPill(state, G.red, Icons.Rounded.DeleteOutline, "Delete", alignEnd = true, shape = Glass.small)
        }
    ) {
        Column(
            Modifier.fillMaxWidth()
                .glass(Glass.small, strength = 0.8f)
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Text(comment.content, color = G.fg, fontSize = 14.sp)
            val time = formatCommentTime(comment.createTime)
            if (time.isNotBlank()) Text(time, color = G.gray, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}
