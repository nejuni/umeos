package com.nejuni.umeos

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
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
