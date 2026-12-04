package com.kryon.launcher.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.kryon.launcher.core.model.ThemePreset

/**
 * Kryon's type scale.
 *
 * Material's defaults were being used unchanged, which is most of why the app read as "generic
 * dashboard": the same fallback weights and tracking on a phone launcher as on a settings screen.
 * This scale is deliberately narrow and confident - one display size that is actually big enough to
 * be a title, a body that is comfortable at arm's length on a 6" screen, and a label style that is
 * tracked out and uppercased for section eyebrows.
 *
 * Rules:
 *  - No more than three sizes on screen at once.
 *  - Titles are tight (negative tracking) and heavy; labels are loose and light. That contrast is
 *    what creates hierarchy without needing colour, borders or cards.
 *  - Numeric/monospace data uses the platform monospace at the same size as its neighbour, so
 *    version strings and heap figures never jump in weight.
 */
val KryonTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Black,
        fontSize = 34.sp,
        lineHeight = 38.sp,
        letterSpacing = (-1.0).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 31.sp,
        letterSpacing = (-0.6).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 21.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.4).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 23.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.1.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.1.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        letterSpacing = 0.15.sp
    ),
    // The eyebrow: section labels are uppercase and widely tracked. This one style is what most
    // makes the screens read as one system instead of five.
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.5.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.9.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.6.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 10.5.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.5.sp
    )
)

private val CatppuccinMochaColors = darkColorScheme(
    primary = Color(0xFFB794F6),
    onPrimary = Color(0xFF0E1018),
    primaryContainer = Color(0xFF1E2235),
    onPrimaryContainer = Color(0xFFECEFF8),
    secondary = Color(0xFF38BDF8),
    onSecondary = Color(0xFF0A111A),
    tertiary = Color(0xFF34D399),
    background = Color(0xFF0B0D14),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF131724),
    onSurface = Color(0xFFE2E8F0),
    surfaceVariant = Color(0xFF1C2235),
    onSurfaceVariant = Color(0xFFA8B3CF),
    outline = Color(0xFF3B435E),
    error = Color(0xFFFB7185)
)

private val CatppuccinLatteColors = lightColorScheme(
    primary = Color(0xFF8839EF),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCCD0DA),
    onPrimaryContainer = Color(0xFF4C4F69),
    secondary = Color(0xFF1E66F5),
    onSecondary = Color(0xFFFFFFFF),
    tertiary = Color(0xFF40A02B),
    background = Color(0xFFEFF1F5),
    onBackground = Color(0xFF4C4F69),
    surface = Color(0xFFE6E9EF),
    onSurface = Color(0xFF4C4F69),
    surfaceVariant = Color(0xFFDCE0E8),
    onSurfaceVariant = Color(0xFF5C5F77),
    outline = Color(0xFF9CA0B0),
    error = Color(0xFFD20F39)
)

private val RosePineColors = darkColorScheme(
    primary = Color(0xFFEBBCBA),
    onPrimary = Color(0xFF191724),
    primaryContainer = Color(0xFF26233A),
    onPrimaryContainer = Color(0xFFE0DEF4),
    secondary = Color(0xFF9CCFD8),
    onSecondary = Color(0xFF191724),
    tertiary = Color(0xFFC4A7E7),
    background = Color(0xFF14121E),
    onBackground = Color(0xFFE0DEF4),
    surface = Color(0xFF1C1A2A),
    onSurface = Color(0xFFE0DEF4),
    surfaceVariant = Color(0xFF26233A),
    onSurfaceVariant = Color(0xFF908CAA),
    outline = Color(0xFF524F67),
    error = Color(0xFFEB6F92)
)

private val FluentDarkColors = darkColorScheme(
    primary = Color(0xFF60CDFF),
    onPrimary = Color(0xFF002030),
    primaryContainer = Color(0xFF252830),
    onPrimaryContainer = Color(0xFFFFFFFF),
    secondary = Color(0xFF9CDCFE),
    onSecondary = Color(0xFF141414),
    tertiary = Color(0xFF6CCB5F),
    background = Color(0xFF121317),
    onBackground = Color(0xFFF3F3F3),
    surface = Color(0xFF1B1D23),
    onSurface = Color(0xFFF3F3F3),
    surfaceVariant = Color(0xFF262932),
    onSurfaceVariant = Color(0xFFC8C8C8),
    outline = Color(0xFF454A59),
    error = Color(0xFFFF99A4)
)

private val AmoledPotatoColors = darkColorScheme(
    primary = Color(0xFF34D399),
    onPrimary = Color(0xFF000000),
    primaryContainer = Color(0xFF12161B),
    onPrimaryContainer = Color(0xFFECFDF5),
    secondary = Color(0xFF38BDF8),
    onSecondary = Color(0xFF000000),
    tertiary = Color(0xFFFACC15),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF090B0F),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF141820),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF2B3240),
    error = Color(0xFFFF6B81)
)

fun ThemePreset.toColorScheme(): ColorScheme = when (this) {
    ThemePreset.CATPPUCCIN_MOCHA -> CatppuccinMochaColors
    ThemePreset.CATPPUCCIN_LATTE -> CatppuccinLatteColors
    ThemePreset.ROSE_PINE -> RosePineColors
    ThemePreset.FLUENT_DARK -> FluentDarkColors
    ThemePreset.AMOLED_POTATO -> AmoledPotatoColors
}

@Composable
fun KryonTheme(
    preset: ThemePreset = ThemePreset.CATPPUCCIN_MOCHA,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = preset.toColorScheme(),
        typography = KryonTypography,
        content = content
    )
}


/**
 * KRYON NEXUS display scale.
 *
 * The launcher's own screens use this instead of [KryonTypography]'s Material slots. A console home
 * screen is not a dashboard: the title of the thing you are about to play is the largest object on
 * the screen by a wide margin, and everything that supports it drops away sharply. That is a scale
 * problem, not a colour problem - the previous pass kept Material's 26sp headline and hand-built
 * hierarchy out of hairlines, which is why it read as a settings panel no matter how the colours
 * were tuned.
 *
 * These are used directly (`NexusDisplay.Title`) rather than through MaterialTheme slots so a screen
 * cannot silently inherit a Material default and drift back toward a dashboard.
 *
 * Deliberately six styles. Every additional size weakens the contrast between the two that matter.
 */
object NexusDisplay {
    /** Game/instance title on the Play stage. Kerned tight so long names still fit at 320dp. */
    val Title = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Black,
        fontSize = 34.sp,
        lineHeight = 36.sp,
        letterSpacing = (-1.4).sp
    )
    /** The short line that names the version and loader under a title. */
    val Edition = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.6.sp
    )
    /** Section heading on library/discovery screens. */
    val Heading = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.5).sp
    )
    /** Wide, small, uppercase. Used sparingly - it is the launcher's "console chrome" voice. */
    val Marker = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        letterSpacing = 1.5.sp
    )
    /** Primary body copy. */
    val Body = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.05.sp
    )
    /** Metadata under a title; monospace keeps version strings optically aligned in a column. */
    val Meta = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.2.sp
    )
}
