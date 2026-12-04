package app.kod.field

import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import app.kod.field.data.local.AndroidPlatform

private const val PREFS = "app_settings"
private const val THEME = "theme"

internal actual fun loadThemeKey(): String? =
    AndroidPlatform.context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(THEME, null)

internal actual fun saveThemeKey(key: String) {
    AndroidPlatform.context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(THEME, key).apply()
}

actual val languageSupported: Boolean = Build.VERSION.SDK_INT >= 33

actual fun appLanguage(): String? {
    if (Build.VERSION.SDK_INT < 33) return null
    val locales = AndroidPlatform.context.getSystemService(LocaleManager::class.java).applicationLocales
    return if (locales.isEmpty) null else locales[0].language
}

actual fun setAppLanguage(tag: String?) {
    if (Build.VERSION.SDK_INT < 33) return
    val manager = AndroidPlatform.context.getSystemService(LocaleManager::class.java)
    manager.applicationLocales = if (tag == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
}
