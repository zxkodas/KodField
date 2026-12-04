package app.kod.field

import platform.Foundation.NSUserDefaults

private const val THEME = "theme"

internal actual fun loadThemeKey(): String? = NSUserDefaults.standardUserDefaults.stringForKey(THEME)

internal actual fun saveThemeKey(key: String) {
    NSUserDefaults.standardUserDefaults.setObject(key, forKey = THEME)
}

actual val languageSupported: Boolean = false

actual fun appLanguage(): String? = null

actual fun setAppLanguage(tag: String?) = Unit
