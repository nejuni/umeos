package com.nejuni.umeos

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
private fun SettingsPill(content: @Composable () -> Unit, onClick: () -> Unit) {
    Row(
        Modifier.clip(Glass.pill)
            .background(G.fg.copy(alpha = 0.07f))
            .border(1.dp, G.fg.copy(alpha = 0.14f), Glass.pill)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) { content() }
}

/** The whole sidebar content while Settings is open: theme, toolbar order and glass opacity. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsContent(onBack: () -> Unit, onTheme: (Palette) -> Unit) {
    val context = LocalContext.current
    var themeOpen by remember { mutableStateOf(false) }
    var toolbarOpen by remember { mutableStateOf(false) }

    Text(
        "Settings",
        color = G.yellow,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.fillMaxWidth().clip(Glass.small).clickable(onClick = onBack).padding(vertical = 6.dp)
    )

    SettingsPill(onClick = { themeOpen = !themeOpen }, content = {
        Icon(Icons.Filled.Palette, contentDescription = null, tint = G.yellow, modifier = Modifier.size(16.dp))
        Text("  Theme", color = G.fg, fontSize = 13.sp)
        Text("  ${G.palette.name}", color = G.gray, fontSize = 12.sp)
        Text(if (themeOpen) "  ▴" else "  ▾", color = G.fg4, fontSize = 12.sp)
    })
    if (themeOpen) {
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

    SettingsPill(onClick = { toolbarOpen = !toolbarOpen }, content = {
        Text("U", color = G.yellow, fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
        Text("  Toolbar order", color = G.fg, fontSize = 13.sp)
        Text(if (toolbarOpen) "  ▴" else "  ▾", color = G.fg4, fontSize = 12.sp)
    })
    if (toolbarOpen) {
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
    SettingsPill(onClick = {
        G.glassLevel = G.GLASS_DEFAULT
        UiPrefs.saveGlass(context, G.GLASS_DEFAULT)
    }, content = { Text("Reset opacity to default (${(G.GLASS_DEFAULT * 100f).roundToInt()}%)", color = G.fg, fontSize = 13.sp) })
    Spacer(Modifier.size(4.dp))
}

private val TOOL_ROW_HEIGHT: Dp = 50.dp
private val ToolRowShape = RoundedCornerShape(16.dp)

/** Six-dot drag grip (two columns of three dots). */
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

/**
 * Glass rows: icon and name on the left, then the eye (show or hide in the editor toolbar)
 * and a six-dot grip. Hold a row or its grip and drag to reorder.
 */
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
    SettingsPill(onClick = {
        ids.clear()
        ids.addAll(tools.map { it.id })
        G.toolbarOrder = emptyList()
        G.hiddenTools = emptySet()
        UiPrefs.saveOrder(context, emptyList())
        UiPrefs.saveHidden(context, emptySet())
    }, content = { Text("Reset toolbar order", color = G.fg, fontSize = 13.sp) })
}
