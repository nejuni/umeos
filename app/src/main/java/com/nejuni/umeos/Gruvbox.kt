package com.nejuni.umeos

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.Font as AndroidPlatformFont
import android.graphics.fonts.FontFamily as AndroidPlatformFontFamily
import android.graphics.fonts.FontStyle as AndroidPlatformFontStyle
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.concurrent.ConcurrentHashMap

/** Composite SF Pro variable font family on Android 10+ with safe sans-serif fallback on older APIs. */
val UmeosFontFamily: FontFamily =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        FontFamily(
            UmeosSfProFont(FontWeight.Light),
            UmeosSfProFont(FontWeight.Normal),
            UmeosSfProFont(FontWeight.Medium),
            UmeosSfProFont(FontWeight.SemiBold),
            UmeosSfProFont(FontWeight.Bold),
            UmeosSfProFont(FontWeight.ExtraBold)
        )
    } else {
        FontFamily.SansSerif
    }

private class UmeosSfProFont(
    override val weight: FontWeight,
    override val style: FontStyle = FontStyle.Normal
) : AndroidFont(
    loadingStrategy = FontLoadingStrategy.Blocking,
    typefaceLoader = UmeosSfProTypefaceLoader,
    variationSettings = FontVariation.Settings(weight, style)
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is UmeosSfProFont) return false
        return weight == other.weight && style == other.style && variationSettings == other.variationSettings
    }

    override fun hashCode(): Int {
        var result = weight.hashCode()
        result = 31 * result + style.hashCode()
        result = 31 * result + variationSettings.hashCode()
        return result
    }
}

private object UmeosSfProTypefaceLoader : AndroidFont.TypefaceLoader {
    private val cache = ConcurrentHashMap<Int, Typeface>()

    override fun loadBlocking(context: Context, font: AndroidFont): Typeface? {
        val weight = font.weight.weight
        cache[weight]?.let { return it }
        val typeface = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            UmeosSfProTypefaceFactory.create(context, weight)
        } else {
            Typeface.DEFAULT
        } ?: return null
        return cache.putIfAbsent(weight, typeface) ?: typeface
    }

    override suspend fun awaitLoad(context: Context, font: AndroidFont): Typeface? =
        loadBlocking(context, font)
}

@RequiresApi(Build.VERSION_CODES.Q)
private object UmeosSfProTypefaceFactory {
    fun create(context: Context, weight: Int): Typeface? = runCatching {
        val font = AndroidPlatformFont.Builder(context.resources, R.font.sf_pro)
            .setWeight(weight)
            .setSlant(AndroidPlatformFontStyle.FONT_SLANT_UPRIGHT)
            .setFontVariationSettings("'wght' $weight")
            .build()
        val family = AndroidPlatformFontFamily.Builder(font).build()
        Typeface.CustomFallbackBuilder(family)
            .setSystemFallback("sans-serif")
            .build()
    }.getOrElse { Typeface.DEFAULT }
}

/** One selectable colour theme. `yellow` is the accent colour of the theme. */
class Palette(
    val id: String,
    val name: String,
    val light: Boolean,
    val bg0H: Color, val bg0: Color, val bg1: Color, val bg2: Color, val bg3: Color,
    val fg: Color, val fg4: Color, val gray: Color,
    val red: Color, val green: Color, val yellow: Color, val blue: Color,
    val purple: Color, val aqua: Color, val orange: Color
) {
    val onAccent: Color = if (yellow.luminance() > 0.35f) Color(0xFF1B1B1B) else Color.White
    val sheen: Color = if (light) Color.White else fg
    val isPureLiquid: Boolean get() = id == "pure-liquid" || id == "pure-liquid-light"
    val switchOnTrack: Color get() = if (isPureLiquid) green else yellow
    val switchOffTrack: Color
        get() = when {
            isPureLiquid && light -> Color(0xFFE5E5EA)
            isPureLiquid -> Color(0xFF3A3A3D)
            light -> fg.copy(alpha = 0.16f)
            else -> fg.copy(alpha = 0.22f)
        }
    val dividerInk: Color
        get() = when {
            isPureLiquid && light -> Color(0xFFC6C6C8).copy(alpha = 0.55f)
            isPureLiquid -> Color.White.copy(alpha = 0.12f)
            else -> fg.copy(alpha = 0.10f)
        }
    val titleColor: Color get() = if (isPureLiquid) fg else yellow
}

private fun c(hex: Long) = Color(0xFF000000L or hex)

private fun p(
    id: String, name: String, light: Boolean,
    bg0H: Long, bg0: Long, bg1: Long, bg2: Long, bg3: Long,
    fg: Long, fg4: Long, gray: Long,
    red: Long, green: Long, yellow: Long, blue: Long, purple: Long, aqua: Long, orange: Long
) = Palette(
    id, name, light, c(bg0H), c(bg0), c(bg1), c(bg2), c(bg3), c(fg), c(fg4), c(gray),
    c(red), c(green), c(yellow), c(blue), c(purple), c(aqua), c(orange)
)

object Themes {
    val all: List<Palette> = listOf(
        p("pure-liquid", "Pure Liquid", false, 0x000000, 0x000000, 0x1C1C1E, 0x2C2C2E, 0x3A3A3D, 0xFFFFFF, 0x98989D, 0x86868B, 0xFF453A, 0x30D158, 0x0A84FF, 0x0A84FF, 0xBF5AF2, 0x5AC8FA, 0xFF9F0A),
        p("pure-liquid-light", "Pure Liquid Light", true, 0xF5F5F7, 0xF2F2F7, 0xFFFFFF, 0xE5E5EA, 0xC6C6C8, 0x1D1D1F, 0x6E6E73, 0x86868B, 0xFF3B30, 0x34C759, 0x007AFF, 0x007AFF, 0xAF52DE, 0x32ADE6, 0xFF9500),
        p("gruvbox-dark", "Gruvbox dark", false, 0x1D2021, 0x282828, 0x3C3836, 0x504945, 0x665C54, 0xEBDBB2, 0xA89984, 0x928374, 0xFB4934, 0xB8BB26, 0xFABD2F, 0x83A598, 0xD3869B, 0x8EC07C, 0xFE8019),
        p("gruvbox-light", "Gruvbox light", true, 0xF9F5D7, 0xFBF1C7, 0xEBDBB2, 0xD5C4A1, 0xBDAE93, 0x3C3836, 0x7C6F64, 0x928374, 0x9D0006, 0x79740E, 0xB57614, 0x076678, 0x8F3F71, 0x427B58, 0xAF3A03),
        p("catppuccin-mocha", "Catppuccin mocha", false, 0x11111B, 0x1E1E2E, 0x313244, 0x45475A, 0x585B70, 0xCDD6F4, 0xA6ADC8, 0x7F849C, 0xF38BA8, 0xA6E3A1, 0xCBA6F7, 0x89B4FA, 0xCBA6F7, 0x94E2D5, 0xFAB387),
        p("catppuccin-macchiato", "Catppuccin macchiato", false, 0x181926, 0x24273A, 0x363A4F, 0x494D64, 0x5B6078, 0xCAD3F5, 0xA5ADCB, 0x8087A2, 0xED8796, 0xA6DA95, 0xC6A0F6, 0x8AADF4, 0xC6A0F6, 0x8BD5CA, 0xF5A97F),
        p("catppuccin-frappe", "Catppuccin frappe", false, 0x232634, 0x303446, 0x414559, 0x51576D, 0x626880, 0xC6D0F5, 0xA5ADCE, 0x838BA7, 0xE78284, 0xA6D189, 0xCA9EE6, 0x8CAAEE, 0xCA9EE6, 0x81C8BE, 0xEF9F76),
        p("catppuccin-latte", "Catppuccin latte", true, 0xEFF1F5, 0xE6E9EF, 0xCCD0DA, 0xBCC0CC, 0xACB0BE, 0x4C4F69, 0x6C6F85, 0x8C8FA1, 0xD20F39, 0x40A02B, 0x8839EF, 0x1E66F5, 0x8839EF, 0x179299, 0xFE640B),
        p("dracula", "Dracula", false, 0x21222C, 0x282A36, 0x44475A, 0x4F5368, 0x6272A4, 0xF8F8F2, 0xCFCFE0, 0x6272A4, 0xFF5555, 0x50FA7B, 0xBD93F9, 0x8BE9FD, 0xFF79C6, 0x50FA7B, 0xFFB86C),
        p("one-dark", "One dark", false, 0x1E2127, 0x282C34, 0x31353F, 0x3E4451, 0x4B5263, 0xABB2BF, 0x9DA5B4, 0x5C6370, 0xE06C75, 0x98C379, 0x61AFEF, 0x61AFEF, 0xC678DD, 0x56B6C2, 0xD19A66),
        p("rose-pine", "Rose pine", false, 0x191724, 0x1F1D2E, 0x26233A, 0x403D52, 0x524F67, 0xE0DEF4, 0x908CAA, 0x6E6A86, 0xEB6F92, 0x7FB69E, 0xC4A7E7, 0x3E8FB0, 0xC4A7E7, 0x9CCFD8, 0xEA9A97),
        p("rose-pine-moon", "Rose pine moon", false, 0x232136, 0x2A273F, 0x393552, 0x44415A, 0x56526E, 0xE0DEF4, 0x908CAA, 0x6E6A86, 0xEB6F92, 0x7FB69E, 0xC4A7E7, 0x3E8FB0, 0xC4A7E7, 0x9CCFD8, 0xEA9A97),
        p("rose-pine-dawn", "Rose pine dawn", true, 0xFAF4ED, 0xFFFAF3, 0xF2E9E1, 0xDFDAD9, 0xCECACD, 0x575279, 0x797593, 0x9893A5, 0xB4637A, 0x5E8B6F, 0x907AA9, 0x286983, 0x907AA9, 0x56949F, 0xD7827E),
        p("solarized-dark", "Solarized dark", false, 0x00212B, 0x002B36, 0x073642, 0x0F4655, 0x586E75, 0x93A1A1, 0x839496, 0x657B83, 0xDC322F, 0x859900, 0x268BD2, 0x268BD2, 0x6C71C4, 0x2AA198, 0xCB4B16),
        p("tokyonight", "Tokyo night", false, 0x16161E, 0x1A1B26, 0x24283B, 0x292E42, 0x414868, 0xC0CAF5, 0xA9B1D6, 0x565F89, 0xF7768E, 0x9ECE6A, 0x7AA2F7, 0x7AA2F7, 0xBB9AF7, 0x2AC3DE, 0xFF9E64),
        p("kanagawa-wave", "Kanagawa wave", false, 0x16161D, 0x1F1F28, 0x2A2A37, 0x363646, 0x54546D, 0xDCD7BA, 0xC8C093, 0x727169, 0xE46876, 0x98BB6C, 0x7E9CD8, 0x7E9CD8, 0x957FB8, 0x6A9589, 0xFFA066),
        p("kanagawa-dragon", "Kanagawa dragon", false, 0x0D0C0C, 0x181616, 0x282727, 0x393836, 0x625E5A, 0xC5C9C5, 0xA6A69C, 0x737C73, 0xC4746E, 0x8A9A7B, 0x8BA4B0, 0x8BA4B0, 0xA292A3, 0x8EA4A2, 0xB6927B),
        p("kanagawa-lotus", "Kanagawa lotus", true, 0xF2ECBC, 0xE5DDB0, 0xDCD5AC, 0xD5CEA3, 0xA09CAC, 0x545464, 0x43436C, 0x8A8980, 0xC84053, 0x6F894E, 0x4D699B, 0x4D699B, 0x624C83, 0x597B75, 0xCC6D00),
        p("frosty", "Frosty", false, 0x0E1A20, 0x14252D, 0x1E3540, 0x2A4753, 0x607D8B, 0xE0F7FA, 0xB3E5FC, 0x90A4AE, 0xFF8A80, 0xA5D6A7, 0x80DEEA, 0x81D4FA, 0xB39DDB, 0x80DEEA, 0xFFCC80),
        p("black", "Black", false, 0x000000, 0x0A0A0A, 0x1A1A1A, 0x2A2A2A, 0x444444, 0xEDEDED, 0xA0A0A0, 0x707070, 0xFF5555, 0x7CD67C, 0xFFFFFF, 0x6CB6FF, 0xC792EA, 0x5EEAD4, 0xFFA657),
        p("white", "White", true, 0xFFFFFF, 0xF7F7F7, 0xEDEDED, 0xDDDDDD, 0xC0C0C0, 0x1F1F1F, 0x555555, 0x888888, 0xC62828, 0x2E7D32, 0x1F6FEB, 0x1F6FEB, 0x7B1FA2, 0x00796B, 0xE65100)
    )

    const val DEFAULT_ID = "pure-liquid"

    val default: Palette get() = all.first { it.id == DEFAULT_ID }

    fun byId(id: String?): Palette = all.firstOrNull { it.id == id } ?: default
}

/** Reads of these properties are Compose state reads, so changing [palette] recolours the whole UI. */
object G {
    var palette by mutableStateOf(Themes.default)
    val bg0H get() = palette.bg0H
    val bg0 get() = palette.bg0
    val bg1 get() = palette.bg1
    val bg2 get() = palette.bg2
    val bg3 get() = palette.bg3
    val fg get() = palette.fg
    val fg4 get() = palette.fg4
    val gray get() = palette.gray
    val red get() = palette.red
    val green get() = palette.green
    val yellow get() = palette.yellow
    val blue get() = palette.blue
    val purple get() = palette.purple
    val aqua get() = palette.aqua
    val orange get() = palette.orange
    val onAccent get() = palette.onAccent
    val sheen get() = palette.sheen

    /** Glass frosting strength. 1f is the original look; the Settings slider scales it from 0 to 2. */
    const val GLASS_DEFAULT = 1f
    var glassLevel by mutableStateOf(GLASS_DEFAULT)

    /** Uniform pill / chip / badge color opacity multiplier. */
    const val PILL_STRENGTH_DEFAULT = 1f
    var pillColorStrength by mutableStateOf(PILL_STRENGTH_DEFAULT)

    /** Battery & RAM optimization toggles (Settings -> Disable animations). */
    var disableAllAnimations by mutableStateOf(false)
    var disableDockAnimation by mutableStateOf(false)
    var disableSwitchAnimation by mutableStateOf(false)
    var disableGlassBlur by mutableStateOf(false)
    var disableTouchBounce by mutableStateOf(false)
    var lowRamMode by mutableStateOf(false)

    val animDock: Boolean get() = !disableAllAnimations && !disableDockAnimation
    val animSwitch: Boolean get() = !disableAllAnimations && !disableSwitchAnimation
    val animTransitions: Boolean get() = !disableAllAnimations
    val allowBlur: Boolean get() = !disableGlassBlur
    val allowTouchBounce: Boolean get() = !disableAllAnimations && !disableTouchBounce

    /** Unified fill alpha/color for pills, chips, and segmented options across the app. */
    fun pillBg(color: Color, active: Boolean = false, enabled: Boolean = true): Color {
        val s = pillColorStrength.coerceIn(0.35f, 1.50f)
        if (!enabled) return bg2.copy(alpha = (0.38f * glassLevel.coerceIn(0.35f, 1.3f)).coerceIn(0.18f, 0.50f))
        val baseAlpha = if (active) 0.20f else 0.11f
        return color.copy(alpha = (baseAlpha * s).coerceIn(0.05f, 0.34f))
    }

    /** Unified stroke border for pills, chips, and badge containers. */
    fun pillBorder(color: Color, active: Boolean = false, enabled: Boolean = true): Color {
        val s = pillColorStrength.coerceIn(0.35f, 1.50f)
        if (!enabled) return fg4.copy(alpha = 0.16f)
        val baseAlpha = if (active) 0.56f else 0.28f
        return color.copy(alpha = (baseAlpha * s).coerceIn(0.14f, 0.78f))
    }

    /** High-contrast foreground label/icon tint matching [pillBg] across light & dark themes. */
    fun pillText(color: Color, active: Boolean = false, enabled: Boolean = true): Color {
        if (!enabled) return fg4.copy(alpha = 0.65f)
        val s = pillColorStrength.coerceIn(0.35f, 1.50f)
        val lift = ((if (active) 0.28f else 0.18f) + (s - 1f) * 0.14f).coerceIn(0.12f, 0.52f)
        return lerp(color, fg, if (palette.light) lift + 0.10f else lift)
    }

    /** Consistent background for icon badges in Settings rows and Action sheets. */
    fun badgeBg(color: Color): Color {
        val s = pillColorStrength.coerceIn(0.35f, 1.50f)
        return color.copy(alpha = (0.17f * s).coerceIn(0.07f, 0.30f))
    }

    /** Saved editor-toolbar order (tool ids). Empty means the default order. */
    var toolbarOrder by mutableStateOf<List<String>>(emptyList())

    /** Tool ids the user switched off with the eye in Settings. They stay in the order list but are not shown in the editor toolbar. */
    var hiddenTools by mutableStateOf<Set<String>>(emptySet())
}

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

private val umeosTypography = Typography(
    displayLarge = TextStyle(fontFamily = UmeosFontFamily, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.5).sp),
    headlineLarge = TextStyle(fontFamily = UmeosFontFamily, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = UmeosFontFamily, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.4).sp),
    headlineSmall = TextStyle(fontFamily = UmeosFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 21.sp, lineHeight = 26.sp, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontFamily = UmeosFontFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 25.sp, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontFamily = UmeosFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp, letterSpacing = (-0.25).sp),
    titleSmall = TextStyle(fontFamily = UmeosFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = (-0.15).sp),
    bodyLarge = TextStyle(fontFamily = UmeosFontFamily, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = UmeosFontFamily, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = UmeosFontFamily, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = UmeosFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = UmeosFontFamily, fontWeight = FontWeight.Medium, fontSize = 12.5.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = UmeosFontFamily, fontWeight = FontWeight.Medium, fontSize = 11.5.sp, lineHeight = 14.sp)
)

@Composable
fun GruvboxTheme(content: @Composable () -> Unit) {
    val p = G.palette
    val scheme = remember(p) {
        if (p.light) lightColorScheme(
            primary = p.yellow, onPrimary = p.onAccent, secondary = p.aqua, onSecondary = p.onAccent,
            background = p.bg0, onBackground = p.fg, surface = p.bg1, onSurface = p.fg,
            surfaceVariant = p.bg1, onSurfaceVariant = p.fg4, outline = p.bg3, error = p.red,
            surfaceContainer = p.bg1, surfaceContainerHigh = p.bg2
        ) else darkColorScheme(
            primary = p.yellow, onPrimary = p.onAccent, secondary = p.aqua, onSecondary = p.onAccent,
            background = p.bg0, onBackground = p.fg, surface = p.bg1, onSurface = p.fg,
            surfaceVariant = p.bg1, onSurfaceVariant = p.fg4, outline = p.bg3, error = p.red,
            surfaceContainer = p.bg1, surfaceContainerHigh = p.bg2
        )
    }
    MaterialTheme(colorScheme = scheme, shapes = shapes, typography = umeosTypography) {
        CompositionLocalProvider(
            LocalTextStyle provides LocalTextStyle.current.copy(fontFamily = UmeosFontFamily),
            content = content
        )
    }
}
