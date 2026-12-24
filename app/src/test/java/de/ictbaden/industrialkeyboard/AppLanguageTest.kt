package de.ictbaden.industrialkeyboard

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.ictbaden.industrialkeyboard.config.Languages
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * Texts of the keyboard on a device in English. Like Robolectric, Android leaves an input method in the
 * language of the device, whatever the app language is.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [29, 35], qualifiers = "en")
class AppLanguageTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun rejected(context: Context = this.context) = AppLanguage.localized(context).getString(R.string.scan_rejected)

    @After
    fun tearDown() = AppLanguage.apply(context, Languages.AUTO)

    @Test
    fun `texts are in the configured language`() {
        val texts = mapOf(
            "de" to "Scan nicht zugelassen",
            "fr" to "Scan non autorisé",
            "es" to "Escaneo no permitido",
            "zh-Hans" to "不允许此扫描",
            "en" to "Scan not allowed",
            Languages.AUTO to "Scan not allowed",
        )
        assertEquals("every language", Languages.SUPPORTED.toSet() + Languages.AUTO, texts.keys)
        for ((language, text) in texts) {
            AppLanguage.apply(context, language)
            assertEquals(language, text, rejected())
        }
    }

    @Test
    fun `no new context for every text`() {
        assertSame("language of the device", context, AppLanguage.localized(context))
        AppLanguage.apply(context, "de")
        val german = AppLanguage.localized(context)
        assertSame(german, AppLanguage.localized(context))
        // An activity: the system gave it the app language already.
        val activity = context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(Locale.GERMAN) })
        assertEquals("Scan nicht zugelassen", rejected(activity))
        assertSame(german, AppLanguage.localized(context))
    }
}
