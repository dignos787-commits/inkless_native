package inkless.pilot
// THEME V1: three looks, and one place that holds their colours.
//
// Until now the app knew one thing about its look: a Boolean saying whether the phone
// was in dark mode, and every screen chose its own shades from that Boolean. Three
// themes need more than a Boolean, so every colour a screen draws now comes from an
// InkColors below. Light and Dark hold exactly the shades the app already used, so
// choosing either changes nothing on screen. Keep dark is the third: a soft grey page,
// surfaces one step lighter, light text, the way Google Keep's dark mode reads.

import android.app.Activity
import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat

// what is kept in the "inkless_ui" preferences; SYSTEM means he has not picked one yet,
// and the app keeps following the phone the way it always did
internal const val THEME_SYSTEM = -1
internal const val THEME_LIGHT = 0
internal const val THEME_DARK = 1
internal const val THEME_KEEP = 2

internal const val THEME_PREF = "theme"

// the six note colours of the Keep dark look: the same hues as the dark set, softened
// and pulled towards the grey page so a coloured note sits in the page instead of
// glowing out of it
internal val PaletteKeep = listOf(
    Color(0xFF5C3134), Color(0xFF57502A), Color(0xFF2F4A35),
    Color(0xFF2C4059), Color(0xFF43355C), Color(0xFF573040)
)

// every colour a screen draws. A field is named for what it paints, not for the shade it
// happens to hold, so a screen asks for "surface" and each theme answers with its own.
internal data class InkColors(
    val id: Int,
    val dark: Boolean,
    val bg: Color,           // the page behind everything
    val fg: Color,           // titles and note text
    val muted: Color,        // counts, hints, secondary lines
    val card: Color,         // a note or a row with no colour of its own
    val cardBorder: Color,   // its hairline
    val surface: Color,      // search bar, editor bars, sheets, dialogs
    val surfaceAlt: Color,   // a chosen chip or a pressed control
    val divider: Color,      // hairlines and edges
    val navBar: Color,       // the floating tab bar
    val navMark: Color,      // the sliding bubble behind the chosen tab
    val navOff: Color,       // the tabs that are not chosen
    val accent: Color,       // blue: checks, links, cursors, the selected tab
    val accentStrong: Color, // the darker or brighter blue of the folders page
    val fab: Color,          // the round New note button
    val line: Color,         // the connector lines in the folders tree
    val danger: Color,       // a delete, a failed backup
    val graphPill: Color,    // the graph's Show/Style/Colour pills
    val graphEdge: Color,    // their outline
    val graphPanel: Color,   // the graph's options panel
    val iconBg: Color,       // the circle behind a glyph on the profile page
    val iconFg: Color,       // the glyph in it
    val ring: Color,         // a ring drawn on a saturated swatch
    val scrim: Color,        // what dims the page behind a busy box
    val palette: List<Color> // the six note colours
)

// the look the app has always had in daylight
internal val InkLight = InkColors(
    id = THEME_LIGHT,
    dark = false,
    bg = Color(0xFFF6F8FA),
    fg = Color(0xFF1A1C1F),
    muted = Color(0xFF5F6368),
    card = Color(0xFFFFFFFF),
    cardBorder = Color(0xFFE2E6EA),
    surface = Color(0xFFFFFFFF),
    surfaceAlt = Color(0xFFE9E9EE),
    divider = Color(0xFFE2E6EA),
    navBar = Color(0xFFFDFDFE),
    navMark = Color(0xFFE9E9EE),
    navOff = Color(0xFF12141A),
    accent = Color(0xFF0A84FF),
    accentStrong = Color(0xFF0066CC),
    fab = Color(0xFF2F7CF0),
    line = Color(0xFFB9BCC4),
    danger = Color(0xFFD9534F),
    graphPill = Color(0xFFEDEDF2),
    graphEdge = Color(0xFFD2D2DA),
    graphPanel = Color(0xFFF6F6F9),
    iconBg = Color(0x293F74D6),
    iconFg = Color(0xFF6E9BE8),
    ring = Color(0xFFFFFFFF),
    scrim = Color(0x59000000),
    palette = PaletteLight
)

// the look the app has always had at night: true black pages
internal val InkDark = InkColors(
    id = THEME_DARK,
    dark = true,
    bg = Color(0xFF0C0C0E),
    fg = Color(0xFFECEEF2),
    muted = Color(0xFF9AA3AD),
    card = Color(0xFF17181B),
    cardBorder = Color(0xFF2B2D31),
    surface = Color(0xFF1C1D22),
    surfaceAlt = Color(0xFF34363D),
    divider = Color(0xFF2B2D31),
    navBar = Color(0xFF1C1D22),
    navMark = Color(0xFF34363D),
    navOff = Color(0xFFE6E8EE),
    accent = Color(0xFF0A84FF),
    accentStrong = Color(0xFF4DA3FF),
    fab = Color(0xFF2F7CF0),
    line = Color(0xFF5A5F6B),
    danger = Color(0xFFD9534F),
    graphPill = Color(0xFF1D212D),
    graphEdge = Color(0xFF333A4D),
    graphPanel = Color(0xFF151822),
    iconBg = Color(0x293F74D6),
    iconFg = Color(0xFF6E9BE8),
    ring = Color(0xFFFFFFFF),
    scrim = Color(0x59000000),
    palette = PaletteDark
)

// the new one: Keep's dark. Grey pages instead of black, cards a step lighter, text
// that is light without being white, and the softer blue Keep uses for its accents
internal val InkKeep = InkColors(
    id = THEME_KEEP,
    dark = true,
    bg = Color(0xFF1F1F1F),
    fg = Color(0xFFE8EAED),
    muted = Color(0xFF9AA0A6),
    card = Color(0xFF2A2A2A),
    cardBorder = Color(0xFF3C3C3C),
    surface = Color(0xFF2A2A2A),
    surfaceAlt = Color(0xFF3C3C3C),
    divider = Color(0xFF3C3C3C),
    navBar = Color(0xFF2A2A2A),
    navMark = Color(0xFF3C3C3C),
    navOff = Color(0xFFE8EAED),
    accent = Color(0xFF8AB4F8),
    accentStrong = Color(0xFF8AB4F8),
    fab = Color(0xFF2F7CF0),
    line = Color(0xFF5F6368),
    danger = Color(0xFFF28B82),
    graphPill = Color(0xFF2E2E2E),
    graphEdge = Color(0xFF414141),
    graphPanel = Color(0xFF262626),
    iconBg = Color(0x2E8AB4F8),
    iconFg = Color(0xFF8AB4F8),
    ring = Color(0xFFFFFFFF),
    scrim = Color(0x66000000),
    palette = PaletteKeep
)

internal object InkTheme {

    fun of(id: Int): InkColors = when (id) {
        THEME_LIGHT -> InkLight
        THEME_KEEP -> InkKeep
        else -> InkDark
    }

    // the id he picked, or SYSTEM while he has not picked one
    fun read(context: Context): Int =
        context.getSharedPreferences("inkless_ui", Context.MODE_PRIVATE)
            .getInt(THEME_PREF, THEME_SYSTEM)

    fun save(context: Context, id: Int) {
        context.getSharedPreferences("inkless_ui", Context.MODE_PRIVATE)
            .edit().putInt(THEME_PREF, id).apply()
    }

    // what to draw now: his choice, or the phone's own light or dark while he has none
    fun resolve(stored: Int, systemDark: Boolean): Int = when (stored) {
        THEME_LIGHT, THEME_DARK, THEME_KEEP -> stored
        else -> if (systemDark) THEME_DARK else THEME_LIGHT
    }

    fun name(id: Int): String = when (id) {
        THEME_LIGHT -> "Light"
        THEME_KEEP -> "Keep dark"
        else -> "Dark"
    }

    // Light and Dark keep the Material defaults they have always had, so nothing about
    // them shifts by a shade. Keep dark asks for the one thing those defaults get wrong
    // on a grey page: the menus and dialogs Material draws for us.
    fun scheme(c: InkColors): ColorScheme = when (c.id) {
        THEME_KEEP -> darkColorScheme(
            primary = c.accent,
            onPrimary = Color(0xFF202124),
            background = c.bg,
            onBackground = c.fg,
            surface = c.surface,
            onSurface = c.fg,
            surfaceVariant = c.surfaceAlt,
            onSurfaceVariant = c.muted,
            outline = c.divider,
            error = c.danger,
            onError = Color(0xFF202124)
        )
        THEME_LIGHT -> lightColorScheme()
        else -> darkColorScheme()
    }

    // the two system bars take the page's colour, so a page and the bars above and below
    // it are one surface. Called at start-up and again whenever the theme changes.
    fun bars(activity: Activity?, c: InkColors) {
        val window = activity?.window ?: return
        @Suppress("DEPRECATION")
        window.statusBarColor = c.bg.toArgb()
        @Suppress("DEPRECATION")
        window.navigationBarColor = c.bg.toArgb()
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = !c.dark
        controller.isAppearanceLightNavigationBars = !c.dark
    }
}

// every screen reads the theme from here, so a screen never has to be handed the same
// five colours down a chain of composables
internal val LocalInk = compositionLocalOf { InkDark }
