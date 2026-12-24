package de.ictbaden.industrialkeyboard.ime

import android.speech.SpeechRecognizer
import androidx.core.view.isVisible
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.ictbaden.industrialkeyboard.R
import de.ictbaden.industrialkeyboard.config.ConfigStore
import de.ictbaden.industrialkeyboard.config.VoiceInput
import de.ictbaden.industrialkeyboard.voice.VoiceModels
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSpeechRecognizer

/** Dictated text in the field, with the speech recognition of the device ([ShadowSpeechRecognizer]). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "de")
class KeyboardServiceDictationTest {

    private val keyboard = KeyboardHarness()
    private val panel get() = keyboard.root.voicePanel

    @Before
    fun setUp() {
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
        VoiceModels.reset()
        keyboard.start()
        keyboard.dictate()
    }

    @After
    fun tearDown() = keyboard.close()

    private fun string(id: Int) = keyboard.app.getString(id)

    @Test
    fun `pausing while speaking enters the sentence once`() {
        keyboard.partial("palette in halle drei")
        panel.onMic?.invoke()
        keyboard.idle()
        keyboard.endOfSpeech()
        keyboard.result("palette in halle drei")
        assertEquals("Palette in halle drei", keyboard.text)
        assertFalse(panel.listening)
        assertEquals(string(R.string.dictation_paused), panel.status)
        // The microphone goes on where it stopped.
        panel.onMic?.invoke()
        keyboard.ready()
        keyboard.result("gang zwei")
        assertEquals("Palette in halle drei gang zwei", keyboard.text)
        assertTrue(panel.listening)
    }

    @Test
    fun `pausing keeps the words when the recognizer gives no result`() {
        keyboard.partial("palette in halle drei")
        panel.onMic?.invoke()
        keyboard.after(2_500)
        assertEquals("Palette in halle drei", keyboard.text)
        assertFalse(panel.listening)
        // Too late: the text is in the field already.
        keyboard.result("palette in halle drei")
        assertEquals("Palette in halle drei", keyboard.text)
    }

    @Test
    fun `Backspace while speaking drops the utterance and listens for a new one`() {
        keyboard.partial("karton zwei")
        panel.onBackspace?.invoke()
        keyboard.idle()
        assertEquals("Karton zwe", keyboard.text)
        // The result of the dropped utterance may still arrive.
        keyboard.result("karton zwei")
        assertEquals("Karton zwe", keyboard.text)
        keyboard.ready()
        keyboard.result("drei")
        assertEquals("Karton zwe drei", keyboard.text)
        assertTrue(panel.listening)
    }

    @Test
    fun `Backspace between two sentences does not interrupt the recognizer`() {
        keyboard.result("karton zwei")
        panel.onBackspace?.invoke()
        keyboard.idle()
        // Spoken meanwhile, nothing of it is in the field yet.
        keyboard.result("drei")
        assertEquals("Karton zwe drei", keyboard.text)
    }

    @Test
    fun `speaking for longer than the silence timeout goes on`() {
        for (i in 1..16) {
            keyboard.after(2_000)
            keyboard.partial((1..i).joinToString(" ") { "wort$it" })
        }
        assertTrue(panel.status, panel.listening)
        val all = (1..16).joinToString(" ") { "wort$it" }
        keyboard.result(all)
        assertEquals(all.replaceFirstChar { it.uppercase() }, keyboard.text)
    }

    @Test
    fun `silence still ends dictation after 30 seconds`() {
        keyboard.after(Dictation.SILENCE_TIMEOUT_MS + 2_500)
        assertFalse(panel.listening)
        assertEquals(string(R.string.dictation_paused), panel.status)
    }

    @Test
    fun `the panel says when the speech service of the device listens, which may work online`() {
        assertNull("on the device", panel.note)
        keyboard.addSpeechService()
        shadowOf(keyboard.recognizer).triggerOnError(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)
        keyboard.idle()
        assertEquals(string(R.string.dictation_service_note), panel.note)
        val service = keyboard.recognizer
        keyboard.ready()
        assertEquals(string(R.string.dictation_speak), panel.status)
        // Paused and continued: still the service, and still said.
        panel.onMic?.invoke()
        keyboard.result("eins")
        assertEquals(string(R.string.dictation_service_note), panel.note)
        panel.onMic?.invoke()
        keyboard.idle()
        assertSame(service, keyboard.recognizer)
        assertEquals(string(R.string.dictation_service_note), panel.note)
        // The next field asks again what the device offers.
        panel.onKeyboard?.invoke()
        assertNull(panel.note)
        keyboard.focus()
        keyboard.dictate()
        assertNull(panel.note)
    }

    @Test
    fun `a configuration without dictation ends it in the open field`() {
        ConfigStore.get(keyboard.app).update { it.copy(typing = it.typing.copy(voice = VoiceInput.OFF)) }
        keyboard.idle()
        assertFalse(panel.isVisible)
        assertFalse(keyboard.root.tabBar.showMic)
        // Switched on again, the microphone is back without a new field.
        ConfigStore.get(keyboard.app).update { it.copy(typing = it.typing.copy(voice = VoiceInput.AUTO)) }
        keyboard.idle()
        assertTrue(keyboard.root.tabBar.showMic)
    }

    @Test
    fun `other changes of the configuration do not interrupt dictation`() {
        ConfigStore.get(keyboard.app).update { it.copy(feedback = it.feedback.copy(sound = true)) }
        keyboard.idle()
        assertTrue(panel.isVisible)
        keyboard.result("karton zwei")
        assertEquals("Karton zwei", keyboard.text)
    }

    @Test
    fun `turning the device ends dictation`() {
        val recognizer = keyboard.recognizer
        val before = keyboard.root
        keyboard.partial("palette")
        keyboard.rotate()
        assertTrue("new view", keyboard.root !== before)
        assertFalse(panel.isVisible)
        assertTrue("microphone released", shadowOf(recognizer).isDestroyed)
        keyboard.result("palette niemand sieht das")
        assertEquals("Palette", keyboard.text)
    }

    @Test
    fun `turning the device ends dictation, also when the keyboard does not come back`() {
        val recognizer = keyboard.recognizer
        keyboard.rotate(shown = false)
        assertFalse(keyboard.service.isInputViewShown)
        assertTrue("microphone released", shadowOf(recognizer).isDestroyed)
    }
}
