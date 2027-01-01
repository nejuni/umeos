package com.nejuni.umeos

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Minimal flat controls matching juni: zero shaders, zero blur, zero spring/bounce animations.
 */

@Composable
fun LiquidSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedThumbColor = G.yellow,
            checkedTrackColor = G.yellow.copy(alpha = 0.45f),
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = G.fg4,
            uncheckedTrackColor = G.bg0,
            uncheckedBorderColor = G.line,
        ),
    )
}

@Composable
fun LiquidSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (() -> Unit)? = null,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    modifier: Modifier = Modifier,
) {
    Slider(
        value = value,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        valueRange = valueRange,
        modifier = modifier,
        colors = SliderDefaults.colors(
            thumbColor = G.yellow,
            activeTrackColor = G.yellow,
            inactiveTrackColor = G.line,
        ),
    )
}

@Composable
fun LiquidCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    iconSize: Dp = 20.dp,
    iconTint: Color = G.fg,
    enabled: Boolean = true,
    badgeCount: Int = 0,
    @Suppress("UNUSED_PARAMETER") badgeAnchorBg: Color = Color.Transparent,
    @Suppress("UNUSED_PARAMETER") surfaceTint: Color = Color.Transparent,
) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(if (surfaceTint == Color.Transparent) Color.Transparent else G.bg1)
            .then(if (surfaceTint == Color.Transparent) Modifier else Modifier.border(1.dp, G.line, CircleShape))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = if (enabled) iconTint else G.fg4.copy(alpha = 0.5f), modifier = Modifier.size(iconSize))
        if (badgeCount > 0) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp, end = 4.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(G.red),
            )
        }
    }
}

@Composable
internal fun LiquidSectionTitle(
    text: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    trailingColor: Color = G.fg4,
) {
    Row(
        modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text.uppercase(),
            color = G.yellow,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
            modifier = Modifier.weight(1f),
        )
        if (!trailing.isNullOrBlank()) {
            Text(trailing, color = trailingColor, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
internal fun LiquidSectionFooter(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = G.fg4,
        fontSize = 11.5.sp,
        lineHeight = 16.sp,
        modifier = modifier.padding(start = 6.dp, end = 6.dp, top = 5.dp),
    )
}

@Composable
internal fun LiquidSettingsCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(G.bg1)
            .border(1.dp, G.line, RoundedCornerShape(12.dp)),
        content = content,
    )
}

@Composable
internal fun LiquidSettingsDivider(indented: Boolean = false) {
    HorizontalDivider(
        modifier = Modifier.padding(start = if (indented) 54.dp else 0.dp),
        thickness = 1.dp,
        color = G.line,
    )
}

@Composable
internal fun LiquidSettingsChevron(rotated: Boolean = false) {
    Icon(
        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
        contentDescription = null,
        tint = G.fg4,
        modifier = Modifier
            .size(20.dp)
            .graphicsLayer { rotationZ = if (rotated) 90f else 0f },
    )
}

@Composable
internal fun LiquidSettingsRow(
    icon: ImageVector? = null,
    iconTint: Color = G.yellow,
    title: String,
    subtitle: String? = null,
    titleColor: Color = G.fg,
    trailingText: String? = null,
    showChevron: Boolean = false,
    expanded: Boolean? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Box(
                Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(G.badgeBg(iconTint)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, tint = iconTint, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = titleColor, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, color = G.fg4, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (trailingText != null) {
            Spacer(Modifier.width(8.dp))
            Text(trailingText, color = G.fg4, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
        }
        if (trailingContent != null) {
            Spacer(Modifier.width(8.dp))
            trailingContent()
        }
        if (expanded != null) {
            Spacer(Modifier.width(4.dp))
            LiquidSettingsChevron(rotated = expanded)
        } else if (showChevron) {
            Spacer(Modifier.width(4.dp))
            LiquidSettingsChevron(rotated = false)
        }
    }
}

@Composable
internal fun LiquidSettingsSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = if (enabled) G.fg else G.fg4, fontSize = 15.sp)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, color = G.fg4, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.width(10.dp))
        LiquidSwitch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@Composable
internal fun LiquidBottomDock(
    searchActive: Boolean,
    filterActive: Boolean,
    offlineMode: Boolean,
    localMode: Boolean,
    onNotes: () -> Unit,
    onFilterOrExport: () -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    onNewMemo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val secondaryLabel = if (offlineMode) "Export" else "Filter"
    val secondaryIcon = if (offlineMode) Icons.Rounded.Download else Icons.Rounded.Tune

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier
                .weight(1f)
                .height(54.dp)
                .clip(RoundedCornerShape(27.dp))
                .background(G.bg1)
                .border(1.dp, G.line, RoundedCornerShape(27.dp))
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DockTabItem(
                icon = Icons.Rounded.Description,
                label = "Notes",
                selected = !searchActive && !filterActive,
                onClick = onNotes,
            )
            DockTabItem(
                icon = secondaryIcon,
                label = secondaryLabel,
                selected = filterActive,
                enabled = offlineMode || !localMode,
                onClick = onFilterOrExport,
            )
            DockTabItem(
                icon = Icons.Rounded.Search,
                label = "Search",
                selected = searchActive,
                onClick = onSearch,
            )
            DockTabItem(
                icon = Icons.Rounded.Settings,
                label = "Settings",
                selected = false,
                onClick = onSettings,
            )
        }
        Box(
            Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(G.bg1)
                .border(1.dp, G.line, CircleShape)
                .clickable(onClick = onNewMemo),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Add, "New memo", tint = G.yellow, modifier = Modifier.size(26.dp))
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.DockTabItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val tint = when {
        !enabled -> G.gray.copy(alpha = 0.40f)
        selected -> G.yellow
        else -> G.fg4
    }
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .clip(RoundedCornerShape(20.dp))
            .clickable(enabled = enabled, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(20.dp))
        Text(label, color = tint, fontSize = 10.sp, maxLines = 1)
    }
}
