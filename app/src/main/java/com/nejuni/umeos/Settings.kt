package com.nejuni.umeos

import android.content.Context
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/** Saves and restores the UI options that live in the Settings panel. */
object UiPrefs {
    private const val FILE = "umeos_ui"
    private const val KEY_GLASS = "glass_level"
    private const val KEY_ORDER = "toolbar_order"

    fun load(context: Context) {
        val sp = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        G.glassLevel = sp.getFloat(KEY_GLASS, G.GLASS_DEFAULT).coerceIn(0f, 2f)
        G.toolbarOrder = sp.getString(KEY_ORDER, null)
            ?.split(",")?.filter { it.isNotBlank() } ?: emptyList()
    }

    fun saveGlass(context: Context, level: Float) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putFloat(KEY_GLASS, level).apply()
    }

    fun saveOrder(context: Context, ids: List<String>) {
        val edit = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
        if (ids.isEmpty()) edit.remove(KEY_ORDER) else edit.putString(KEY_ORDER, ids.joinToString(","))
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

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "‹",
            color = G.fg4,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.clip(CircleShape).clickable(onClick = onBack).padding(horizontal = 10.dp)
        )
        Text("Settings", color = G.yellow, style = MaterialTheme.typography.titleMedium)
    }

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
        val list = orderedTools()
        fun move(index: Int, delta: Int) {
            val ids = list.map { it.id }.toMutableList()
            val target = index + delta
            if (target !in ids.indices) return
            java.util.Collections.swap(ids, index, target)
            G.toolbarOrder = ids
            UiPrefs.saveOrder(context, ids)
        }
        Column(
            Modifier.fillMaxWidth().clip(Glass.small)
                .background(G.fg.copy(alpha = 0.05f))
                .border(1.dp, G.fg.copy(alpha = 0.12f), Glass.small)
        ) {
            list.forEachIndexed { index, tool ->
                Row(Modifier.fillMaxWidth().padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(30.dp), contentAlignment = Alignment.Center) { ToolGlyph(tool, G.fg, 20.dp) }
                    Text(tool.name, color = G.fg, fontSize = 13.sp, maxLines = 1, modifier = Modifier.weight(1f).padding(start = 8.dp))
                    Text(
                        "▲",
                        color = if (index > 0) G.yellow else G.fg.copy(alpha = 0.25f),
                        fontSize = 14.sp,
                        modifier = Modifier.clickable(enabled = index > 0) { move(index, -1) }.padding(horizontal = 12.dp, vertical = 11.dp)
                    )
                    Text(
                        "▼",
                        color = if (index < list.lastIndex) G.yellow else G.fg.copy(alpha = 0.25f),
                        fontSize = 14.sp,
                        modifier = Modifier.clickable(enabled = index < list.lastIndex) { move(index, 1) }.padding(horizontal = 12.dp, vertical = 11.dp)
                    )
                }
            }
        }
        SettingsPill(onClick = {
            G.toolbarOrder = emptyList()
            UiPrefs.saveOrder(context, emptyList())
        }, content = { Text("Reset toolbar order", color = G.fg, fontSize = 13.sp) })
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
