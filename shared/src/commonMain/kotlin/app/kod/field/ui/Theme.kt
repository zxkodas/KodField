package app.kod.field.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kod.field.jobs.JobStatus
import app.kod.field.resources.*
import org.jetbrains.compose.resources.Font

// Tokens from DESIGN.md. Screens never use these values directly: they read MaterialTheme and
// KodTheme, so both themes stay in step.

private val LightColors = lightColorScheme(
    primary = Color(0xFF2A5BB5),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E3FF),
    onPrimaryContainer = Color(0xFF001B3E),
    inversePrimary = Color(0xFFAAC7FF),
    secondary = Color(0xFF565E71),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDAE2F9),
    onSecondaryContainer = Color(0xFF131C2B),
    tertiary = Color(0xFF705575),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFAD8FD),
    onTertiaryContainer = Color(0xFF28132E),
    background = Color(0xFFF8F9FF),
    onBackground = Color(0xFF191C20),
    surface = Color(0xFFF8F9FF),
    onSurface = Color(0xFF191C20),
    surfaceVariant = Color(0xFFE0E2EC),
    onSurfaceVariant = Color(0xFF44474E),
    surfaceTint = Color(0xFF2A5BB5),
    inverseSurface = Color(0xFF2E3036),
    inverseOnSurface = Color(0xFFEFF0F7),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    outline = Color(0xFF74777F),
    outlineVariant = Color(0xFFC4C6D0),
    scrim = Color.Black,
    surfaceBright = Color(0xFFF8F9FF),
    surfaceDim = Color(0xFFD8DAE0),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF2F3FA),
    surfaceContainer = Color(0xFFECEEF4),
    surfaceContainerHigh = Color(0xFFE7E8EE),
    surfaceContainerHighest = Color(0xFFE1E2E8),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFAAC7FF),
    onPrimary = Color(0xFF0A305F),
    primaryContainer = Color(0xFF284777),
    onPrimaryContainer = Color(0xFFD6E3FF),
    inversePrimary = Color(0xFF2A5BB5),
    secondary = Color(0xFFBEC6DC),
    onSecondary = Color(0xFF283141),
    secondaryContainer = Color(0xFF3E4759),
    onSecondaryContainer = Color(0xFFDAE2F9),
    tertiary = Color(0xFFDDBCE0),
    onTertiary = Color(0xFF3F2844),
    tertiaryContainer = Color(0xFF573E5C),
    onTertiaryContainer = Color(0xFFFAD8FD),
    background = Color(0xFF111318),
    onBackground = Color(0xFFE2E2E9),
    surface = Color(0xFF111318),
    onSurface = Color(0xFFE2E2E9),
    surfaceVariant = Color(0xFF44474E),
    onSurfaceVariant = Color(0xFFC4C6D0),
    surfaceTint = Color(0xFFAAC7FF),
    inverseSurface = Color(0xFFE2E2E9),
    inverseOnSurface = Color(0xFF2E3036),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF8E9099),
    outlineVariant = Color(0xFF44474E),
    scrim = Color.Black,
    surfaceBright = Color(0xFF37393E),
    surfaceDim = Color(0xFF111318),
    surfaceContainerLowest = Color(0xFF0C0E13),
    surfaceContainerLow = Color(0xFF191C20),
    surfaceContainer = Color(0xFF1D2024),
    surfaceContainerHigh = Color(0xFF282A2F),
    surfaceContainerHighest = Color(0xFF33353A),
)

/** A status's tint and the text on it. */
@Immutable
data class StatusColors(val container: Color, val content: Color)

/** The five status pairs. The same ones are used in lists, details, map and documents. */
@Immutable
data class StatusPalette(
    val scheduled: StatusColors,
    val onTheWay: StatusColors,
    val inProgress: StatusColors,
    val done: StatusColors,
    val cancelled: StatusColors,
) {
    fun of(status: JobStatus): StatusColors = when (status) {
        JobStatus.Scheduled -> scheduled
        JobStatus.OnTheWay -> onTheWay
        JobStatus.InProgress -> inProgress
        JobStatus.Done -> done
        JobStatus.Cancelled -> cancelled
    }
}

private val LightStatus = StatusPalette(
    scheduled = StatusColors(Color(0xFFE1E2EA), Color(0xFF191C20)),
    onTheWay = StatusColors(Color(0xFFFFDEA8), Color(0xFF271900)),
    inProgress = StatusColors(Color(0xFFD6E3FF), Color(0xFF001B3E)),
    done = StatusColors(Color(0xFFB7F1C6), Color(0xFF00210E)),
    cancelled = StatusColors(Color(0xFFFFDAD6), Color(0xFF410002)),
)

private val DarkStatus = StatusPalette(
    scheduled = StatusColors(Color(0xFF44474E), Color(0xFFE2E2E9)),
    onTheWay = StatusColors(Color(0xFF5C4200), Color(0xFFFFDEA8)),
    inProgress = StatusColors(Color(0xFF284777), Color(0xFFD6E3FF)),
    done = StatusColors(Color(0xFF005227), Color(0xFFB7F1C6)),
    cancelled = StatusColors(Color(0xFF93000A), Color(0xFFFFDAD6)),
)

/** Text styles Material's scale has no slot for. */
@Immutable
data class KodType(
    /** Time windows in lists: tabular figures, so they line up. */
    val time: TextStyle,
    /** The time window on the current job and the detail screen. */
    val timeLarge: TextStyle,
)

/** What the app adds to MaterialTheme: status colours, card colour and the extra text styles. */
@Immutable
data class KodExtras(
    val status: StatusPalette,
    val type: KodType,
    /** Cards: white on the light ground, a lighter tone in the dark theme. */
    val card: Color,
    /** Whether cards cast the level-1 shadow (light theme only; dark uses tonal elevation). */
    val cardShadow: Boolean,
    /** The live indicator's dot. */
    val live: Color,
)

private val LocalKod = staticCompositionLocalOf<KodExtras> { error("KodFieldTheme is missing") }

object KodTheme {
    val status: StatusPalette @Composable @ReadOnlyComposable get() = LocalKod.current.status
    val type: KodType @Composable @ReadOnlyComposable get() = LocalKod.current.type
    val card: Color @Composable @ReadOnlyComposable get() = LocalKod.current.card
    val cardShadow: Boolean @Composable @ReadOnlyComposable get() = LocalKod.current.cardShadow
    val live: Color @Composable @ReadOnlyComposable get() = LocalKod.current.live
}

@Composable
private fun atkinson() = FontFamily(
    Font(Res.font.atkinson_next_regular, FontWeight.Normal),
    Font(Res.font.atkinson_next_medium, FontWeight.Medium),
    Font(Res.font.atkinson_next_bold, FontWeight.Bold),
)

private fun typography(family: FontFamily): Typography {
    fun style(size: Int, line: Int, weight: FontWeight, tracking: Double = 0.0) = TextStyle(
        fontFamily = family,
        fontWeight = weight,
        fontSize = size.sp,
        lineHeight = line.sp,
        letterSpacing = tracking.sp,
    )
    return Typography(
        displayLarge = style(48, 56, FontWeight.Bold, -0.5),
        displayMedium = style(40, 48, FontWeight.Bold, -0.4),
        displaySmall = style(34, 42, FontWeight.Bold, -0.3),
        headlineLarge = style(30, 38, FontWeight.Bold, -0.2),
        headlineMedium = style(27, 34, FontWeight.Bold, -0.2),
        headlineSmall = style(24, 30, FontWeight.Bold, -0.1),
        titleLarge = style(22, 28, FontWeight.Bold),
        titleMedium = style(17, 23, FontWeight.Medium),
        titleSmall = style(15, 20, FontWeight.Bold),
        bodyLarge = style(17, 24, FontWeight.Normal),
        bodyMedium = style(15, 21, FontWeight.Normal),
        bodySmall = style(13, 18, FontWeight.Normal),
        labelLarge = style(15, 20, FontWeight.Bold),
        labelMedium = style(13, 18, FontWeight.Bold),
        labelSmall = style(12, 16, FontWeight.Medium),
    )
}

private val KodShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun KodFieldTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val family = atkinson()
    val typography = typography(family)
    val colors: ColorScheme = if (dark) DarkColors else LightColors
    val extras = KodExtras(
        status = if (dark) DarkStatus else LightStatus,
        type = KodType(
            time = typography.titleSmall.copy(fontFeatureSettings = "tnum"),
            timeLarge = typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
        ),
        card = if (dark) colors.surfaceContainer else colors.surfaceContainerLowest,
        cardShadow = !dark,
        live = if (dark) Color(0xFF6CC08F) else Color(0xFF2E7D4F),
    )
    CompositionLocalProvider(LocalKod provides extras) {
        MaterialTheme(colorScheme = colors, typography = typography, shapes = KodShapes, content = content)
    }
}
