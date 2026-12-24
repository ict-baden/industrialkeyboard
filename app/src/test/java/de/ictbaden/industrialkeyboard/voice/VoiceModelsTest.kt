package de.ictbaden.industrialkeyboard.voice

import android.app.Application
import android.content.RestrictionsManager
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.util.Locale
import java.util.concurrent.ExecutorService

/** Which language packs the keyboard finds and trusts. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class VoiceModelsTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val models get() = VoiceModels.get(app)
    private val managed get() = File(app.getExternalFilesDir(null), "voice-models")

    @Before
    fun setUp() = VoiceModels.reset()

    private fun manage() = shadowOf(app.getSystemService(RestrictionsManager::class.java))
        .setApplicationRestrictions(Bundle().apply { putString("theme", "dark") })

    @Test
    fun `a pack in the MDM folder wins over a downloaded one`() {
        installPack(File(app.filesDir, "voice-models/de"))
        val provided = installPack(File(managed, "vosk-model-de-0.21"))
        assertEquals(provided, models.installed("de"))
        assertTrue(models.isManaged("de"))
        assertEquals(managed, models.managedDir)
    }

    @Test
    @Config(sdk = [29])
    fun `before Android 11 other apps can write the MDM folder, so only a managed device uses it`() {
        val imported = installPack(File(app.filesDir, "voice-models/de"))
        val provided = installPack(File(managed, "de"))
        installPack(File(managed, "fr"))
        assertEquals(imported, models.installed("de"))
        assertFalse(models.isManaged("de"))
        assertEquals(setOf("de"), models.languages())
        assertNull(models.managedDir)

        manage()
        assertEquals(provided, models.installed("de"))
        assertEquals(setOf("de", "fr"), models.languages())
        assertEquals(managed, models.managedDir)
    }

    @Test
    fun `every installed language is listed, damaged folders are not`() {
        assertEquals(emptySet<String>(), models.languages())
        installPack(File(app.filesDir, "voice-models/fr"))
        installPack(File(managed, "vosk-model-small-pl-0.22"))
        File(app.filesDir, "voice-models/es").mkdirs()
        installPack(File(app.filesDir, "voice-models/.tmp-it-1"))
        assertEquals(setOf("fr", "pl"), models.languages())
    }

    @Test
    fun `an own language comes before the fallback to English`() {
        assertEquals(listOf("fr", "en"), VoiceModelCatalog.languagesFor(Locale.CANADA_FRENCH))
        assertEquals(listOf("de"), VoiceModelCatalog.languagesFor(Locale.forLanguageTag("de-AT")))
        assertEquals(listOf("en"), VoiceModelCatalog.languagesFor(Locale.US))
    }

    @Test
    fun `Chinese packs are found under the language of the keyboard`() {
        assertEquals("zh", VoiceModelCatalog.languageOfFolder("vosk-model-small-cn-0.22"))
        assertEquals("zh", VoiceModelCatalog.languageOfFolder("cn"))
        // Imported with 2.3, which filed it under "cn".
        installPack(File(app.filesDir, "voice-models/cn"))
        ReflectionHelpers.getField<ExecutorService>(models, "worker").submit { }.get()
        assertEquals(File(app.filesDir, "voice-models/zh"), models.installed("zh"))
        assertEquals(setOf("zh"), models.languages())
        assertTrue(models.delete("zh"))
        assertEquals(emptySet<String>(), models.languages())
    }
}
