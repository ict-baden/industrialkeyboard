package de.ictbaden.industrialkeyboard

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import de.ictbaden.industrialkeyboard.config.Languages
import java.util.Locale

/**
 * Applies the configured `language`: `auto` follows the device,
 * otherwise the configured language. The configuration is the source of truth, so it is applied on
 * every start and on every change.
 */
object AppLanguage {

    /** Changes the app language; open settings screens are recreated only when it actually changes. */
    fun apply(context: Context, language: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Directly: AppCompat forwards to the LocaleManager only once an activity exists, but the
            // keyboard service and the MDM often change the language without one.
            val wanted = if (language == Languages.AUTO) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(language)
            configured = if (wanted.isEmpty) null else wanted[0]
            val manager = context.getSystemService(LocaleManager::class.java) ?: return
            if (manager.applicationLocales.toLanguageTags() != wanted.toLanguageTags()) manager.applicationLocales = wanted
            return
        }
        val wanted = if (language == Languages.AUTO) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(language)
        if (AppCompatDelegate.getApplicationLocales().toLanguageTags() != wanted.toLanguageTags()) {
            AppCompatDelegate.setApplicationLocales(wanted)
        }
    }

    /**
     * Context for texts drawn by the input method. Neither AppCompat (before Android 13) nor the system
     * gives an input method the app language, only activities have it: its process stays in the language
     * of the device. So the keyboard service asks for a localized context.
     */
    fun localized(context: Context): Context {
        // From Android 13 AppCompat would ask the LocaleManager (a call to the system) – the render path
        // uses this on every keystroke.
        val locale = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) configured else AppCompatDelegate.getApplicationLocales().takeUnless { it.isEmpty }?.get(0)
        if (locale == null || context.resources.configuration.locales[0] == locale) return context
        // The scan pad asks on every frame while scanning: reuse the last one.
        cached?.let { (base, language, localized) -> if (base === context && language == locale) return localized }
        val config = Configuration(context.resources.configuration).apply { setLocale(locale) }
        return context.createConfigurationContext(config).also { cached = Triple(context, locale, it) }
    }

    /** The language of the last [apply], `null` = that of the device; only used from Android 13. */
    @Volatile
    private var configured: Locale? = null

    @Volatile
    private var cached: Triple<Context, Locale, Context>? = null

    /** Translated by machine, marked as such until native speakers have proofread them. */
    val MACHINE_TRANSLATED = setOf("es", "fr", "zh-Hans")

    /** Language names in their own language, so everyone finds theirs. */
    val NAMES = mapOf("en" to "English", "de" to "Deutsch", "es" to "Español", "fr" to "Français", "zh-Hans" to "简体中文")
}
