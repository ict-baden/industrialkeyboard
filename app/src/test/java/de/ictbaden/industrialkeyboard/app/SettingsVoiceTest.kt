package de.ictbaden.industrialkeyboard.app

import android.app.Application
import android.content.Intent
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import android.os.Looper
import android.speech.RecognitionService
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.ictbaden.industrialkeyboard.R
import de.ictbaden.industrialkeyboard.config.ConfigStore
import de.ictbaden.industrialkeyboard.config.VoiceInput
import de.ictbaden.industrialkeyboard.voice.ModelException
import de.ictbaden.industrialkeyboard.voice.VoiceModels
import de.ictbaden.industrialkeyboard.voice.installPack
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowSpeechRecognizer
import org.robolectric.shadows.ShadowToast
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter
import java.io.File

/** Dictation in the settings: what is used, and the language packs of the free model. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "de")
class SettingsVoiceTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val models get() = VoiceModels.get(app)

    @Before
    fun setUp() {
        ConfigStore.reset()
        VoiceModels.reset()
        ShadowToast.reset()
    }

    @After
    fun tearDown() {
        close()
        ShadowSpeechRecognizer.reset()
        ConfigStore.reset()
    }

    private var open: ActivityController<SettingsActivity>? = null

    /** Opens the settings anew. */
    private fun open(): SettingsActivity {
        close()
        return Robolectric.buildActivity(SettingsActivity::class.java).setup().also { open = it }.get().also { idle() }
    }

    private fun close() {
        open?.pause()?.stop()?.destroy()
        open = null
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun texts(view: View): List<TextView> = when (view) {
        is TextView -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun SettingsActivity.shows(text: String) = texts(window.decorView).any { it.text.toString() == text }

    /** The row with [title]: its subtitle, and the view to tap. */
    private fun SettingsActivity.row(title: String): Pair<String, View> {
        val label = texts(window.decorView).first { it.text.toString() == title }
        val column = label.parent as ViewGroup
        return (column.getChildAt(1) as TextView).text.toString() to generateSequence(label as View) { it.parent as? View }.first { it.isClickable }
    }

    private fun finish(job: VoiceModels.Job) {
        ReflectionHelpers.callInstanceMethod<Unit>(models, "publish", ClassParameter.from(VoiceModels.Job::class.java, job))
        idle()
    }

    @Test
    fun `an imported pack of another language has a row to delete it`() {
        installPack(File(app.filesDir, "voice-models/fr"))
        val settings = open()
        val (summary, row) = settings.row("Sprachpaket Französisch")
        assertTrue(summary, summary.startsWith("Installiert"))
        row.performClick()
        val dialog = ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        assertNull(models.installed("fr"))
        assertFalse(settings.shows("Sprachpaket Französisch"))
        assertTrue("the ones to download stay", settings.shows("Sprachpaket Deutsch") && settings.shows("Sprachpaket Englisch"))
    }

    @Test
    fun `an import of another language is confirmed by name`() {
        val settings = open()
        installPack(File(app.filesDir, "voice-models/fr"))
        finish(VoiceModels.Job.Done("fr"))
        assertEquals("Sprachpaket Französisch installiert", ShadowToast.getTextOfLatestToast())
        assertTrue(settings.shows("Sprachpaket Französisch"))
    }

    @Test
    fun `a failed import is reported although the language is already installed`() {
        installPack(File(app.filesDir, "voice-models/de"))
        val settings = open()
        finish(VoiceModels.Job.Failed("de", ModelException.Reason.INVALID))
        assertTrue(ShadowToast.getTextOfLatestToast().orEmpty(), ShadowToast.getTextOfLatestToast().orEmpty().contains(ErrorCodes.VOICE_MODEL_INVALID))
        assertTrue("the old pack is still there", settings.row("Sprachpaket Deutsch").first.startsWith("Installiert"))
    }

    @Test
    fun `a failed import is reported once - in the row, or as a message where there is none`() {
        val settings = open()
        finish(VoiceModels.Job.Failed("de", ModelException.Reason.INVALID))
        assertTrue(settings.row("Sprachpaket Deutsch").first.contains(ErrorCodes.VOICE_MODEL_INVALID))
        assertNull(ShadowToast.getLatestToast())
        finish(VoiceModels.Job.Failed("fr", ModelException.Reason.STORAGE))
        assertTrue(ShadowToast.getTextOfLatestToast().contains(ErrorCodes.VOICE_MODEL_STORAGE))
    }

    @Test
    fun `the engine row names the speech service that may follow`() {
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
        val onDevice = app.getString(R.string.voice_engine_on_device)
        val either = app.getString(R.string.voice_engine_on_device_or_service)
        assertTrue("no speech service", open().shows(onDevice))
        shadowOf(app.packageManager).addResolveInfoForIntent(
            Intent(RecognitionService.SERVICE_INTERFACE),
            ResolveInfo().apply {
                serviceInfo = ServiceInfo().apply {
                    packageName = "com.example.speech"
                    name = "Service"
                }
            },
        )
        assertTrue(open().shows(either))
        ConfigStore.get(app).update { it.copy(typing = it.typing.copy(voice = VoiceInput.OFFLINE)) }
        assertTrue("never with offline", open().shows(onDevice))
        ConfigStore.get(app).update { it.copy(typing = it.typing.copy(voice = VoiceInput.AUTO)) }
        installPack(File(app.filesDir, "voice-models/${java.util.Locale.getDefault().language}"))
        assertTrue("the free pack comes first", open().shows(onDevice))
    }
}
