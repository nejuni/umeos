package com.nejuni.umeos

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
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import android.os.Build
import android.view.WindowManager
import kotlin.math.abs
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/** Liquid-glass design tokens, built on the Gruvbox dark palette. */
object Glass {
    val card = RoundedCornerShape(20.dp)
    val small = RoundedCornerShape(14.dp)
    val bar = RoundedCornerShape(20.dp)
    val pill = RoundedCornerShape(50)

    val edge: Brush
        get() = Brush.linearGradient(
            listOf(G.fg.copy(alpha = 0.26f), G.fg.copy(alpha = 0.05f), G.fg.copy(alpha = 0.10f))
        )
    val border: BorderStroke get() = BorderStroke(1.dp, edge)
}

/**
 * Frosted translucent panel: dark tinted base, a soft top-to-bottom sheen,
 * a bright specular rim and a thin highlight along the top edge.
 */
fun Modifier.glass(
    shape: Shape = Glass.card,
    tint: Color = G.bg1,
    strength: Float = 1f
): Modifier = glassScaled(shape, tint, strength * G.glassLevel)

private fun Modifier.glassScaled(shape: Shape, tint: Color, strength: Float): Modifier = this
    .clip(shape)
    .background(tint.copy(alpha = (0.34f * strength).coerceIn(0f, 1f)))
    .background(
        Brush.verticalGradient(
            listOf(
                G.sheen.copy(alpha = (0.07f * strength).coerceIn(0f, 1f)),
                G.sheen.copy(alpha = (0.015f * strength).coerceIn(0f, 1f))
            )
        )
    )
    .drawBehind {
        val inset = 18.dp.toPx()
        if (size.width > inset * 2) {
            drawLine(
                brush = Brush.horizontalGradient(
                    listOf(Color.Transparent, G.sheen.copy(alpha = (0.22f * strength).coerceIn(0f, 1f)), Color.Transparent),
                    startX = inset, endX = size.width - inset
                ),
                start = Offset(inset, 0.75.dp.toPx()),
                end = Offset(size.width - inset, 0.75.dp.toPx()),
                strokeWidth = 1.5.dp.toPx()
            )
        }
    }
    .border(1.dp, Glass.edge, shape)

/** Full-screen Gruvbox backdrop with soft coloured light blobs for the glass to catch. */
@Composable
fun GlassBackdrop(content: @Composable BoxScope.() -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(G.bg0H, G.bg0, G.bg0H)))
            .drawBehind {
                val w = size.width
                val h = size.height
                val orbs = listOf(
                    Triple(G.yellow.copy(alpha = 0.16f), Offset(w * 0.05f, h * 0.10f), w * 0.85f),
                    Triple(G.aqua.copy(alpha = 0.10f), Offset(w * 1.00f, h * 0.38f), w * 0.80f),
                    Triple(G.purple.copy(alpha = 0.10f), Offset(w * 0.15f, h * 0.78f), w * 0.85f),
                    Triple(G.blue.copy(alpha = 0.10f), Offset(w * 0.95f, h * 0.98f), w * 0.75f)
                )
                for ((color, center, radius) in orbs) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(color, Color.Transparent), center = center, radius = radius
                        ),
                        radius = radius,
                        center = center
                    )
                }
            },
        content = content
    )
}

@Composable
fun glassFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedTextColor = G.fg,
    unfocusedTextColor = G.fg,
    focusedContainerColor = G.fg.copy(alpha = 0.08f),
    unfocusedContainerColor = G.fg.copy(alpha = 0.05f),
    focusedBorderColor = G.yellow.copy(alpha = 0.85f),
    unfocusedBorderColor = G.fg.copy(alpha = 0.20f),
    focusedLabelColor = G.yellow,
    unfocusedLabelColor = G.fg4,
    focusedPlaceholderColor = G.gray,
    unfocusedPlaceholderColor = G.gray,
    cursorColor = G.yellow,
    focusedLeadingIconColor = G.yellow,
    unfocusedLeadingIconColor = G.fg4,
    focusedTrailingIconColor = G.fg,
    unfocusedTrailingIconColor = G.fg4
)

@Composable
fun glassButtonColors(): ButtonColors = ButtonDefaults.buttonColors(
    containerColor = G.fg.copy(alpha = 0.09f),
    contentColor = G.yellow,
    disabledContainerColor = G.fg.copy(alpha = 0.04f),
    disabledContentColor = G.gray
)

@Composable
fun accentButtonColors(): ButtonColors = ButtonDefaults.buttonColors(
    containerColor = G.yellow.copy(alpha = 0.92f),
    contentColor = G.onAccent,
    disabledContainerColor = G.fg.copy(alpha = 0.06f),
    disabledContentColor = G.gray
)


/**
 * Makes the dialog window itself part of the glass: a light dim instead of the heavy default scrim,
 * plus a real background blur on Android 12+ (when the device allows cross-window blur).
 */
@Composable
private fun DialogWindowGlass() {
    val view = LocalView.current
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        window.setDimAmount(0.22f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            val attrs = window.attributes
            attrs.blurBehindRadius = 32
            window.attributes = attrs
        }
    }
}

/** Transparent liquid-glass dialog. Colours come from the active theme, so every theme gets its own tint. */
@Composable
fun GlassDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    properties: DialogProperties = DialogProperties(),
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(onDismissRequest = onDismissRequest, properties = properties) {
        DialogWindowGlass()
        Column(
            modifier.fillMaxWidth()
                .clip(Glass.card)
                .background(G.bg0H.copy(alpha = 0.16f))
                .glass(Glass.card, tint = G.bg1, strength = 1.5f)
                .padding(20.dp),
            content = content
        )
    }
}

/** Small glass pill button used inside [GlassDialog] and in selection bars. */
@Composable
fun GlassPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = G.fg,
    tint: Color = color,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    height: Dp = 40.dp
) {
    val content = if (enabled) color else color.copy(alpha = 0.4f)
    Row(
        modifier.height(height)
            .glass(Glass.pill, tint = tint, strength = 0.85f)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = if (icon != null) 14.dp else 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(icon, null, tint = content, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = content, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/** Confirmation prompt in the same glass style (replaces Material's opaque AlertDialog). */
@Composable
fun GlassAlert(
    title: String,
    message: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissText: String = "Cancel",
    destructive: Boolean = false,
    confirmEnabled: Boolean = true
) {
    GlassDialog(onDismissRequest = onDismiss) {
        Text(title, color = G.fg, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(10.dp))
        Text(message, color = G.fg.copy(alpha = 0.82f), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(22.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
            GlassPillButton(dismissText, onDismiss, color = G.fg, tint = G.bg3)
            GlassPillButton(
                confirmText, onConfirm,
                color = if (destructive) G.red else G.yellow,
                enabled = confirmEnabled
            )
        }
    }
}

/**
 * Action revealed behind a swiped list row. It is a glass pill that is only as wide as the part of
 * the row that has slid away, so the row on top keeps its own rounded glass shape and the two never
 * overlap or show a straight cut-off edge.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeActionPill(
    state: SwipeToDismissBoxState,
    tint: Color,
    icon: ImageVector,
    label: String,
    alignEnd: Boolean,
    shape: Shape = Glass.pill,
    gap: Dp = 8.dp
) {
    val density = LocalDensity.current
    val revealedPx = runCatching { abs(state.requireOffset()) }.getOrDefault(0f)
    val width = with(density) { revealedPx.toDp() } - gap
    Box(Modifier.fillMaxSize(), contentAlignment = if (alignEnd) Alignment.CenterEnd else Alignment.CenterStart) {
        if (width > 6.dp) {
            Box(
                Modifier.width(width).fillMaxHeight().glass(shape, tint = tint, strength = 1.3f),
                contentAlignment = Alignment.Center
            ) {
                Row(Modifier.wrapContentWidth(unbounded = true), verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(label, color = tint, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}
