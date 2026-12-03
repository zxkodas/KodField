package app.kod.field.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Warm orange brand with a brown secondary and an olive tertiary. Every role is set, so no
// component falls back to Material's default purple (segmented buttons use secondaryContainer,
// dialogs surfaceContainerHigh, menus surfaceContainer, and so on).

// Tonal palettes: the number is the tone (0 = black, 100 = white).
private val Primary10 = Color(0xFF341100)
private val Primary30 = Color(0xFF6F3504)
private val Primary40 = Color(0xFFB4530F)
private val Primary80 = Color(0xFFF0A26A)
private val Primary90 = Color(0xFFFFDBC8)
private val Primary20 = Color(0xFF3A1A00)

private val Secondary10 = Color(0xFF2B160A)
private val Secondary20 = Color(0xFF432B1D)
private val Secondary30 = Color(0xFF5C4132)
private val Secondary40 = Color(0xFF765848)
private val Secondary80 = Color(0xFFE6BEAB)
private val Secondary90 = Color(0xFFF9DDCD)

private val Tertiary10 = Color(0xFF1E1C00)
private val Tertiary20 = Color(0xFF343208)
private val Tertiary30 = Color(0xFF4B481D)
private val Tertiary40 = Color(0xFF636032)
private val Tertiary80 = Color(0xFFCEC991)
private val Tertiary90 = Color(0xFFEAE5AB)

private val LightColors = lightColorScheme(
    primary = Primary40,
    onPrimary = Color.White,
    primaryContainer = Primary90,
    onPrimaryContainer = Primary10,
    inversePrimary = Primary80,
    secondary = Secondary40,
    onSecondary = Color.White,
    secondaryContainer = Secondary90,
    onSecondaryContainer = Secondary10,
    tertiary = Tertiary40,
    onTertiary = Color.White,
    tertiaryContainer = Tertiary90,
    onTertiaryContainer = Tertiary10,
    background = Color(0xFFFBF8F5),
    onBackground = Color(0xFF1F1B17),
    surface = Color(0xFFFBF8F5),
    onSurface = Color(0xFF1F1B17),
    surfaceVariant = Color(0xFFF4DED3),
    onSurfaceVariant = Color(0xFF52443B),
    surfaceTint = Primary40,
    inverseSurface = Color(0xFF352F2B),
    inverseOnSurface = Color(0xFFF9EEE8),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    outline = Color(0xFF85746A),
    outlineVariant = Color(0xFFD7C3B7),
    scrim = Color.Black,
    surfaceBright = Color(0xFFFBF8F5),
    surfaceDim = Color(0xFFE3D8D2),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8F2EE),
    surfaceContainer = Color(0xFFF2ECE7),
    surfaceContainerHigh = Color(0xFFECE6E1),
    surfaceContainerHighest = Color(0xFFE6E0DB),
    primaryFixed = Primary90,
    primaryFixedDim = Primary80,
    onPrimaryFixed = Primary10,
    onPrimaryFixedVariant = Primary30,
    secondaryFixed = Secondary90,
    secondaryFixedDim = Secondary80,
    onSecondaryFixed = Secondary10,
    onSecondaryFixedVariant = Secondary30,
    tertiaryFixed = Tertiary90,
    tertiaryFixedDim = Tertiary80,
    onTertiaryFixed = Tertiary10,
    onTertiaryFixedVariant = Tertiary30,
)

private val DarkColors = darkColorScheme(
    primary = Primary80,
    onPrimary = Primary20,
    primaryContainer = Primary30,
    onPrimaryContainer = Primary90,
    inversePrimary = Primary40,
    secondary = Secondary80,
    onSecondary = Secondary20,
    secondaryContainer = Secondary30,
    onSecondaryContainer = Secondary90,
    tertiary = Tertiary80,
    onTertiary = Tertiary20,
    tertiaryContainer = Tertiary30,
    onTertiaryContainer = Tertiary90,
    background = Color(0xFF171310),
    onBackground = Color(0xFFEDE0D6),
    surface = Color(0xFF171310),
    onSurface = Color(0xFFEDE0D6),
    surfaceVariant = Color(0xFF52443B),
    onSurfaceVariant = Color(0xFFD7C3B7),
    surfaceTint = Primary80,
    inverseSurface = Color(0xFFEDE0D6),
    inverseOnSurface = Color(0xFF352F2B),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFFA08D82),
    outlineVariant = Color(0xFF52443B),
    scrim = Color.Black,
    surfaceBright = Color(0xFF3E3834),
    surfaceDim = Color(0xFF171310),
    surfaceContainerLowest = Color(0xFF110D0B),
    surfaceContainerLow = Color(0xFF1F1B17),
    surfaceContainer = Color(0xFF241F1B),
    surfaceContainerHigh = Color(0xFF2F2925),
    surfaceContainerHighest = Color(0xFF3A3430),
    primaryFixed = Primary90,
    primaryFixedDim = Primary80,
    onPrimaryFixed = Primary10,
    onPrimaryFixedVariant = Primary30,
    secondaryFixed = Secondary90,
    secondaryFixedDim = Secondary80,
    onSecondaryFixed = Secondary10,
    onSecondaryFixedVariant = Secondary30,
    tertiaryFixed = Tertiary90,
    tertiaryFixedDim = Tertiary80,
    onTertiaryFixed = Tertiary10,
    onTertiaryFixedVariant = Tertiary30,
)

@Composable
fun KodFieldTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors, content = content)
}
