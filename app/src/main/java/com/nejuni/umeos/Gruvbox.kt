package com.nejuni.umeos

import android.content.Context
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val UmeosFontFamily: FontFamily = FontFamily.SansSerif

private fun mixInt(a: Int, b: Int, t: Float): Int {
    val r = Math.round(((a shr 16) and 255) * (1 - t) + ((b shr 16) and 255) * t)
    val g = Math.round(((a shr 8) and 255) * (1 - t) + ((b shr 8) and 255) * t)
    val bl = Math.round((a and 255) * (1 - t) + (b and 255) * t)
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
}

private fun colorToInt(c: Color): Int =
    ((c.alpha * 255f).toInt() shl 24) or ((c.red * 255f).toInt() shl 16) or
        ((c.green * 255f).toInt() shl 8) or (c.blue * 255f).toInt()

/** One selectable juni eye-comfort theme. `yellow` is the theme accent color. */
class Palette(
    val id: String,
    val name: String,
    val light: Boolean,
    val bg0H: Color, val bg0: Color, val bg1: Color, val bg2: Color, val bg3: Color,
    val fg: Color, val fg4: Color, val gray: Color,
    val red: Color, val green: Color, val yellow: Color, val blue: Color,
    val purple: Color, val aqua: Color, val orange: Color,
) {
    val onAccent: Color = if (yellow.luminance() > 0.35f) Color(0xFF111111) else Color.White
    val line: Color = Color(mixInt(colorToInt(bg0), colorToInt(fg), 0.16f))
    val switchOnTrack: Color get() = yellow.copy(alpha = 0.48f)
    val switchOffTrack: Color get() = fg.copy(alpha = 0.22f)
    val dividerInk: Color get() = line
    val titleColor: Color get() = fg
}

private fun c(hex: Long) = Color(0xFF000000L or hex)

private fun p(
    id: String, name: String,
    bg: Long, card: Long, fg: Long, dim: Long, acc: Long,
    red: Long, green: Long, blue: Long, purple: Long, aqua: Long, orange: Long,
): Palette {
    val bgInt = (0xFF000000L or bg).toInt()
    val cardInt = (0xFF000000L or card).toInt()
    val fgInt = (0xFF000000L or fg).toInt()
    val accInt = (0xFF000000L or acc).toInt()
    val bg2 = Color(mixInt(cardInt, accInt, 0.16f))
    val bg3 = Color(mixInt(bgInt, fgInt, 0.16f))
    return Palette(
        id = id, name = name, light = false,
        bg0H = c(bg), bg0 = c(bg), bg1 = c(card), bg2 = bg2, bg3 = bg3,
        fg = c(fg), fg4 = c(dim), gray = c(dim),
        red = c(red), green = c(green), yellow = c(acc), blue = c(blue),
        purple = c(purple), aqua = c(aqua), orange = c(orange),
    )
}

object Themes {
    val ACCENT_SWATCHES: IntArray = intArrayOf(
        0,
        0xFF4FC3F7.toInt(),
        0xFF6EA8FE.toInt(),
        0xFF7BD389.toInt(),
        0xFFE0A96D.toInt(),
        0xFFB794F6.toInt(),
        0xFFF28BA8.toInt(),
        0xFFFF7043.toInt(),
        0xFFEEEEEE.toInt(),
    )

    val all: List<Palette> = listOf(
        p("classic", "Classic", 0x121212, 0x1E1E1E, 0xEEEEEE, 0x9E9E9E, 0x4FC3F7,
            0xFF7B72, 0x7EE787, 0x79C0FF, 0xD2A8FF, 0x56D4DD, 0xFFA657),
        p("oled-reading", "OLED Reading", 0x181A1B, 0x212425, 0xD8D4CE, 0x9E9A94, 0x79B8FF,
            0xF48771, 0x9CCC65, 0x79B8FF, 0xE5C07B, 0x7DCFFF, 0xFFA657),
        p("solarized-dark", "Solarized Dark", 0x002B36, 0x073642, 0x93A1A1, 0x657B83, 0x2AA198,
            0xDC322F, 0x859900, 0x268BD2, 0x6C71C4, 0x2AA198, 0xCB4B16),
        p("gruvbox-warm", "Gruvbox Warm", 0x282828, 0x32302F, 0xEBDBB2, 0xA89984, 0xD79921,
            0xFB4934, 0xB8BB26, 0x83A598, 0xD3869B, 0x8EC07C, 0xFE8019),
        p("nord-soft", "Nord Soft", 0x2E3440, 0x3B4252, 0xD8DEE9, 0x8893A6, 0x88C0D0,
            0xBF616A, 0xA3BE8C, 0x81A1C1, 0xB48EAD, 0x88C0D0, 0xD08770),
        p("amber-night", "Amber Night", 0x161009, 0x22180E, 0xE8B878, 0x9E7648, 0xE09132,
            0xE06C4A, 0xC9A84C, 0xE8A86B, 0xD48E72, 0xC9A84C, 0xE09132),
        p("everforest-dark", "Everforest Dark", 0x272E33, 0x2E383C, 0xD3C6AA, 0x859289, 0xA7C080,
            0xE67E80, 0xA7C080, 0x7FBBB3, 0xD699B6, 0x83C092, 0xE69875),
        p("rose-pine-moon", "Rose Pine Moon", 0x232136, 0x2A273F, 0xE0DEF4, 0x908CAA, 0xEA9A97,
            0xEB6F92, 0x9CCFD8, 0x3E8FB0, 0xC4A7E7, 0x9CCFD8, 0xF6C177),
        p("amoled-black", "AMOLED Black", 0x000000, 0x111111, 0xE6E6E6, 0x8A8A8A, 0x4FC3F7,
            0xFF7B72, 0x7EE787, 0x79C0FF, 0xD2A8FF, 0x56D4DD, 0xFFA657),
    )

    const val DEFAULT_ID = "classic"

    val default: Palette get() = all.first()

    fun byId(id: String?): Palette = all.firstOrNull { it.id == id } ?: default

    fun resolve(base: Palette, amoled: Boolean, accent: Int): Palette {
        val bg = if (amoled) Color(0xFF000000) else base.bg0
        val card = if (amoled) Color(0xFF101010) else base.bg1
        val acc = if (accent != 0) Color(0xFF000000.toInt() or accent) else base.yellow
        val bg2 = Color(mixInt(colorToInt(card), colorToInt(acc), 0.16f))
        val bg3 = Color(mixInt(colorToInt(bg), colorToInt(base.fg), 0.16f))
        return Palette(
            id = base.id, name = base.name, light = false,
            bg0H = bg, bg0 = bg, bg1 = card, bg2 = bg2, bg3 = bg3,
            fg = base.fg, fg4 = base.fg4, gray = base.gray,
            red = base.red, green = base.green, yellow = acc, blue = base.blue,
            purple = base.purple, aqua = base.aqua, orange = base.orange,
        )
    }

    fun load(context: Context) {
        val sp = context.getSharedPreferences("umeos_ui", Context.MODE_PRIVATE)
        val base = byId(sp.getString("theme", DEFAULT_ID))
        val amoled = sp.getBoolean("amoledBg", false)
        val accent = sp.getInt("customAccent", 0)
        G.themeBaseId = base.id
        G.amoledBg = amoled
        G.customAccent = accent
        G.palette = resolve(base, amoled, accent)
    }

    fun select(context: Context, palette: Palette) {
        context.getSharedPreferences("umeos_ui", Context.MODE_PRIVATE).edit().putString("theme", palette.id).apply()
        load(context)
    }

    fun setAmoled(context: Context, on: Boolean) {
        context.getSharedPreferences("umeos_ui", Context.MODE_PRIVATE).edit().putBoolean("amoledBg", on).apply()
        load(context)
    }

    fun setAccent(context: Context, color: Int) {
        context.getSharedPreferences("umeos_ui", Context.MODE_PRIVATE).edit().putInt("customAccent", color).apply()
        load(context)
    }
}

/** Reactive app-wide minimal UI state (zero glass, zero blur, zero animations). */
object G {
    var palette by mutableStateOf(Themes.default)
    var themeBaseId by mutableStateOf(Themes.DEFAULT_ID)
    var amoledBg by mutableStateOf(false)
    var customAccent by mutableIntStateOf(0)

    val bg0H get() = palette.bg0H
    val bg0 get() = palette.bg0
    val bg1 get() = palette.bg1
    val bg2 get() = palette.bg2
    val bg3 get() = palette.bg3
    val line get() = palette.line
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

    var lowRamMode by mutableStateOf(false)

    fun pillBg(color: Color, active: Boolean = false, enabled: Boolean = true): Color {
        if (!enabled) return bg1
        return if (active) color.copy(alpha = 0.22f) else bg1
    }

    fun pillBorder(color: Color, active: Boolean = false, enabled: Boolean = true): Color {
        if (!enabled) return line
        return if (active) color.copy(alpha = 0.65f) else line
    }

    fun pillText(color: Color, active: Boolean = false, enabled: Boolean = true): Color {
        if (!enabled) return fg4.copy(alpha = 0.6f)
        return if (active) lerp(color, fg, 0.22f) else color
    }

    fun badgeBg(color: Color): Color = color.copy(alpha = 0.16f)

    /** Saved editor-toolbar order (tool ids). Empty means the default order. */
    var toolbarOrder by mutableStateOf<List<String>>(emptyList())

    /** Tool ids the user switched off with the eye in Settings. */
    var hiddenTools by mutableStateOf<Set<String>>(emptySet())
}

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(18.dp),
)

private val umeosTypography = Typography(
    displayLarge = TextStyle(fontFamily = UmeosFontFamily, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 38.sp),
    headlineLarge = TextStyle(fontFamily = UmeosFontFamily, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp),
    headlineMedium = TextStyle(fontFamily = UmeosFontFamily, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp),
    headlineSmall = TextStyle(fontFamily = UmeosFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 25.sp),
    titleLarge = TextStyle(fontFamily = UmeosFontFamily, fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontFamily = UmeosFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 21.sp),
    titleSmall = TextStyle(fontFamily = UmeosFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 19.sp),
    bodyLarge = TextStyle(fontFamily = UmeosFontFamily, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 21.sp),
    bodyMedium = TextStyle(fontFamily = UmeosFontFamily, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 19.sp),
    bodySmall = TextStyle(fontFamily = UmeosFontFamily, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = UmeosFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 19.sp),
    labelMedium = TextStyle(fontFamily = UmeosFontFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = UmeosFontFamily, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp),
)

@Composable
fun GruvboxTheme(content: @Composable () -> Unit) {
    val p = G.palette
    val scheme = remember(p) {
        darkColorScheme(
            primary = p.yellow, onPrimary = p.onAccent,
            secondary = p.aqua, onSecondary = p.onAccent,
            background = p.bg0, onBackground = p.fg,
            surface = p.bg1, onSurface = p.fg,
            surfaceVariant = p.bg1, onSurfaceVariant = p.fg4,
            outline = p.line, error = p.red,
            surfaceContainer = p.bg1, surfaceContainerHigh = p.bg2,
        )
    }
    MaterialTheme(colorScheme = scheme, shapes = shapes, typography = umeosTypography) {
        CompositionLocalProvider(
            LocalTextStyle provides LocalTextStyle.current.copy(fontFamily = UmeosFontFamily),
            content = content,
        )
    }
}
