package app.kod.field

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class ThemeChoice(val key: String) {
    System("system"), Light("light"), Dark("dark");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: System
    }
}

/** The theme choice the app follows. Read once from the phone's preferences, saved on every change. */
object AppSettings {
    var theme by mutableStateOf(ThemeChoice.of(loadThemeKey()))
        private set

    fun chooseTheme(choice: ThemeChoice) {
        theme = choice
        saveThemeKey(choice.key)
    }
}

internal expect fun loadThemeKey(): String?

internal expect fun saveThemeKey(key: String)

/** False where the app can't switch its own language (Android below 13, iOS for now). */
expect val languageSupported: Boolean

/** The language the person chose in the app ("en", "es"), or null for the phone's language. */
expect fun appLanguage(): String?

/** Switches the app's language now; null goes back to the phone's language. */
expect fun setAppLanguage(tag: String?)
