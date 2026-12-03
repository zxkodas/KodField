package app.kod.field

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(
    primary = Color(0xFFB4530F),
    onPrimary = Color.White,
    background = Color(0xFFFBF8F5),
    onBackground = Color(0xFF1F1B17),
    surface = Color(0xFFFBF8F5),
    onSurface = Color(0xFF1F1B17),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFF0A26A),
    onPrimary = Color(0xFF3A1A00),
    background = Color(0xFF171310),
    onBackground = Color(0xFFEDE0D6),
    surface = Color(0xFF171310),
    onSurface = Color(0xFFEDE0D6),
)

@Composable
fun App() {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = "Kod Field",
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "Jobs for trade teams, on site and offline.",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}
