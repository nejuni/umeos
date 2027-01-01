package com.nejuni.umeos

import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlin.math.abs

/**
 * Minimal flat surface tokens matching juni (no glass, no blur, no orbs, zero animation).
 */
object Glass {
    val card = RoundedCornerShape(12.dp)
    val small = RoundedCornerShape(10.dp)
    val bar = RoundedCornerShape(24.dp)
    val pill = RoundedCornerShape(24.dp)
    val edge: Color get() = G.line
    val border: BorderStroke get() = BorderStroke(1.dp, G.line)
}

fun Modifier.glass(
    shape: Shape = Glass.card,
    tint: Color = G.bg1,
    @Suppress("UNUSED_PARAMETER") strength: Float = 1f,
): Modifier = this
    .clip(shape)
    .background(tint)
    .border(1.dp, G.line, shape)

@Composable
fun GlassBackdrop(content: @Composable BoxScope.() -> Unit) {
    Box(
        Modifier.fillMaxSize().background(G.bg0),
        content = content,
    )
}

@Composable
fun glassFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedTextColor = G.fg,
    unfocusedTextColor = G.fg,
    focusedContainerColor = G.bg0,
    unfocusedContainerColor = G.bg0,
    focusedBorderColor = G.yellow,
    unfocusedBorderColor = G.line,
    focusedLabelColor = G.yellow,
    unfocusedLabelColor = G.fg4,
    focusedPlaceholderColor = G.gray,
    unfocusedPlaceholderColor = G.gray,
    cursorColor = G.yellow,
    focusedLeadingIconColor = G.yellow,
    unfocusedLeadingIconColor = G.fg4,
    focusedTrailingIconColor = G.fg,
    unfocusedTrailingIconColor = G.fg4,
)

@Composable
fun glassButtonColors(): ButtonColors = ButtonDefaults.buttonColors(
    containerColor = G.bg2,
    contentColor = G.yellow,
    disabledContainerColor = G.bg1,
    disabledContentColor = G.gray,
)

@Composable
fun accentButtonColors(): ButtonColors = ButtonDefaults.buttonColors(
    containerColor = G.yellow,
    contentColor = G.onAccent,
    disabledContainerColor = G.bg1,
    disabledContentColor = G.gray,
)

/** Reusable secret/password/token field with a show/hide eye toggle (matching juni & mai). */
@Composable
fun SecretOutlinedField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    isError: Boolean = false,
) {
    var shown by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = if (placeholder != null) ({ Text(placeholder) }) else null,
        singleLine = true,
        isError = isError,
        visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { shown = !shown }) {
                Icon(
                    imageVector = if (shown) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = if (shown) "Hide value" else "Show value",
                    tint = if (shown) G.yellow else G.fg4,
                    modifier = Modifier.size(20.dp),
                )
            }
        },
        shape = Glass.small,
        colors = glassFieldColors(),
        modifier = modifier,
    )
}

@Composable
private fun FlatDialogWindow(autoKeyboard: Boolean = false) {
    val view = LocalView.current
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        window.setWindowAnimations(0)
        window.setDimAmount(0.58f)
        if (autoKeyboard) {
            @Suppress("DEPRECATION")
            window.setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            )
        }
    }
}

@Composable
fun GlassDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    properties: DialogProperties = DialogProperties(),
    autoKeyboard: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismissRequest, properties = properties) {
        FlatDialogWindow(autoKeyboard = autoKeyboard)
        Column(
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(G.bg1)
                .border(1.dp, G.line, RoundedCornerShape(12.dp))
                .padding(18.dp),
            content = content,
        )
    }
}

@Composable
fun GlassPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = G.fg,
    tint: Color = color,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    height: Dp = 38.dp,
) {
    val isAccent = tint == color && color != G.fg
    val fill = when {
        !enabled -> G.bg1
        isAccent -> color.copy(alpha = 0.16f)
        else -> G.bg2
    }
    val borderColor = if (enabled && isAccent) color.copy(alpha = 0.55f) else G.line
    val contentColor = if (!enabled) G.fg4.copy(alpha = 0.6f) else color
    Row(
        modifier
            .height(height)
            .clip(Glass.pill)
            .background(fill)
            .border(1.dp, borderColor, Glass.pill)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = if (icon != null) 14.dp else 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = contentColor, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = contentColor, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun GlassAlert(
    title: String,
    message: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissText: String = "Cancel",
    destructive: Boolean = false,
    confirmEnabled: Boolean = true,
) {
    GlassDialog(onDismissRequest = onDismiss) {
        Text(title, color = G.fg, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(message, color = G.fg.copy(alpha = 0.86f), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            GlassPillButton(dismissText, onDismiss, color = G.fg4, tint = G.bg2)
            GlassPillButton(
                confirmText, onConfirm,
                color = if (destructive) G.red else G.yellow,
                enabled = confirmEnabled,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeActionPill(
    state: SwipeToDismissBoxState,
    tint: Color,
    icon: ImageVector,
    label: String,
    alignEnd: Boolean,
    shape: Shape = Glass.pill,
    gap: Dp = 8.dp,
) {
    val density = LocalDensity.current
    val revealedPx = runCatching { abs(state.requireOffset()) }.getOrDefault(0f)
    val width = with(density) { revealedPx.toDp() } - gap
    Box(Modifier.fillMaxSize(), contentAlignment = if (alignEnd) Alignment.CenterEnd else Alignment.CenterStart) {
        if (width > 6.dp) {
            Box(
                Modifier.width(width).fillMaxHeight()
                    .clip(shape)
                    .background(tint.copy(alpha = 0.18f))
                    .border(1.dp, tint.copy(alpha = 0.55f), shape),
                contentAlignment = Alignment.Center,
            ) {
                Row(Modifier.wrapContentWidth(unbounded = true), verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(label, color = tint, fontSize = 13.sp, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}
