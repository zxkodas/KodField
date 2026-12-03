package app.kod.field.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFFB4530F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDBC8),
    onPrimaryContainer = Color(0xFF341100),
    background = Color(0xFFFBF8F5),
    onBackground = Color(0xFF1F1B17),
    surface = Color(0xFFFBF8F5),
    onSurface = Color(0xFF1F1B17),
    surfaceContainer = Color(0xFFF2ECE7),
    onSurfaceVariant = Color(0xFF52443B),
    outline = Color(0xFF85746A),
    error = Color(0xFFBA1A1A),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFF0A26A),
    onPrimary = Color(0xFF3A1A00),
    primaryContainer = Color(0xFF6F3504),
    onPrimaryContainer = Color(0xFFFFDBC8),
    background = Color(0xFF171310),
    onBackground = Color(0xFFEDE0D6),
    surface = Color(0xFF171310),
    onSurface = Color(0xFFEDE0D6),
    surfaceContainer = Color(0xFF241F1B),
    onSurfaceVariant = Color(0xFFD7C3B7),
    outline = Color(0xFFA08D82),
    error = Color(0xFFFFB4AB),
)

@Composable
fun KodFieldTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors, content = content)
}
