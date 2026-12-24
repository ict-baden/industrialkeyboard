package de.ictbaden.industrialkeyboard.ime

import android.app.Application
import android.content.Intent
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import android.os.Bundle
import android.os.Looper
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.ictbaden.industrialkeyboard.ime.DictationController.State
import de.ictbaden.industrialkeyboard.voice.OfflineSpeechEngine
import de.ictbaden.industrialkeyboard.voice.VoiceModels
import de.ictbaden.industrialkeyboard.voice.installPack
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSpeechRecognizer
import java.io.File
import java.time.Duration
import java.util.Locale

/** Rounds of the recognizer: pause, continue, drop an utterance – with the device's recognition and the free model. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class DictationControllerTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    /** What the panel and the field are told, in order; `…` = partial text. */
    private val events = mutableListOf<String>()
    /** Each engine that was announced, and whether it had already been told to listen by then. */
    private val engines = mutableListOf<Pair<Dictation.Engine, Boolean>>()
    private val listener = object : DictationController.Listener {
        override fun onEngine(engine: Dictation.Engine) {
            val latest = ShadowSpeechRecognizer.getLatestSpeechRecognizer()
            engines += engine to (free.calls.isNotEmpty() || latest != null && shadowOf(latest).lastRecognizerIntent != null)
        }
        override fun onDictationState(state: State) {
            events += state.name
        }
        override fun onPartial(text: String) {
            events += "$text…"
        }
        override fun onFinal(text: String) {
            events += text
        }
        override fun onLevel(level: Float) = Unit
    }

    /** The free model without its native library: records the calls, the test speaks. */
    private class FakeEngine : OfflineSpeechEngine {
        val calls = mutableListOf<String>()
        lateinit var callback: OfflineSpeechEngine.Callback

        override fun start(model: File, callback: OfflineSpeechEngine.Callback) {
            calls += "start"
            this.callback = callback
        }
        override fun stop() {
            calls += "stop"
        }
        override fun release() {
            calls += "release"
        }
    }

    private val free = FakeEngine()
    private val dictation = DictationController(app, listener) { free }

    @Before
    fun setUp() {
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
        VoiceModels.reset()
        installPack(pack("de"))
    }

    private fun pack(language: String) = File(app.filesDir, "voice-models/$language")

    /** The device has a speech service, which may work online. */
    private fun addService() = shadowOf(app.packageManager).addResolveInfoForIntent(
        Intent(RecognitionService.SERVICE_INTERFACE),
        ResolveInfo().apply {
            serviceInfo = ServiceInfo().apply {
                packageName = "com.example.speech"
                name = "Service"
            }
        },
    )

    @After
    fun tearDown() {
        dictation.destroy()
        ShadowSpeechRecognizer.reset()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun after(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun recognizer() = shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer()).also { idle() }
    private fun spoken(text: String) = Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text)) }

    /** The request of the running round; each round has its own. */
    private fun round(): Intent = recognizer().lastRecognizerIntent

    private fun start() {
        dictation.start(Dictation.Engine.ON_DEVICE, Locale.GERMANY)
        recognizer().triggerOnReadyForSpeech(Bundle())
        assertEquals(listOf("LISTENING"), events)
        events.clear()
    }

    // region recognition of the device

    @Test
    fun `pause waits for the last words`() {
        start()
        val first = round()
        recognizer().triggerOnPartialResults(spoken("palette"))
        dictation.pause()
        assertFalse(dictation.isActive)
        recognizer().triggerOnEndOfSpeech()
        recognizer().triggerOnResults(spoken("palette drei"))
        after(5_000)
        assertEquals(listOf("palette…", "PROCESSING", "palette drei", "PAUSED"), events)
        assertSame("no new round", first, round())
    }

    @Test
    fun `pause with nothing said ends with the error of the recognizer`() {
        start()
        dictation.pause()
        recognizer().triggerOnError(SpeechRecognizer.ERROR_NO_MATCH)
        after(5_000)
        assertEquals(listOf("PROCESSING", "PAUSED"), events)
    }

    @Test
    fun `pause does not wait for ever, and a late result is dropped`() {
        start()
        dictation.pause()
        after(1_900)
        assertEquals(listOf("PROCESSING"), events)
        after(200)
        recognizer().triggerOnResults(spoken("zu spät"))
        assertEquals(listOf("PROCESSING", "PAUSED"), events)
    }

    @Test
    fun `continuing before the last result starts the next round after it`() {
        start()
        val first = round()
        dictation.pause()
        dictation.start(Dictation.Engine.ON_DEVICE, Locale.GERMANY)
        assertSame("the recognizer would be busy", first, round())
        recognizer().triggerOnResults(spoken("eins"))
        assertNotSame(first, round())
        recognizer().triggerOnReadyForSpeech(Bundle())
        recognizer().triggerOnResults(spoken("zwei"))
        after(5_000)
        assertTrue(dictation.isActive)
        assertEquals(listOf("PROCESSING", "eins", "LISTENING", "zwei"), events)
    }

    @Test
    fun `a pause while the recognizer is busy starts no other round`() {
        start()
        val first = round()
        recognizer().triggerOnError(SpeechRecognizer.ERROR_RECOGNIZER_BUSY)
        dictation.pause()
        after(5_000)
        assertEquals(listOf("PAUSED"), events)
        assertSame(first, round())
    }

    @Test
    fun `a dropped utterance enters nothing until the next one begins`() {
        start()
        val first = round()
        recognizer().triggerOnPartialResults(spoken("karton zwei"))
        dictation.discardUtterance()
        assertNotSame(first, round())
        val second = round()
        recognizer().triggerOnPartialResults(spoken("karton zwei"))
        recognizer().triggerOnResults(spoken("karton zwei"))
        recognizer().triggerOnError(SpeechRecognizer.ERROR_NO_MATCH)
        assertSame("the late answers start no other round", second, round())
        recognizer().triggerOnReadyForSpeech(Bundle())
        recognizer().triggerOnResults(spoken("drei"))
        assertEquals(listOf("karton zwei…", "LISTENING", "drei"), events)
    }

    @Test
    fun `dropping the utterance while pausing ends the pause`() {
        start()
        recognizer().triggerOnPartialResults(spoken("karton zwei"))
        dictation.pause()
        dictation.discardUtterance()
        recognizer().triggerOnResults(spoken("karton zwei"))
        after(5_000)
        assertEquals(listOf("karton zwei…", "PROCESSING", "PAUSED"), events)
    }

    @Test
    fun `each partial text starts the silence timeout again`() {
        start()
        repeat(16) {
            after(2_000)
            recognizer().triggerOnPartialResults(spoken("wort"))
        }
        assertTrue(dictation.isActive)
        after(Dictation.SILENCE_TIMEOUT_MS - 100)
        assertTrue(dictation.isActive)
        after(200)
        assertFalse(dictation.isActive)
    }

    // endregion

    // region Android has no language pack for on-device recognition

    /** Starts on-device recognition in [locale], which then reports that it has no language pack; the recognizer in use before that. */
    private fun startWithoutPack(locale: Locale = Locale.GERMANY): SpeechRecognizer {
        dictation.start(Dictation.Engine.ON_DEVICE, locale)
        idle()
        val first = ShadowSpeechRecognizer.getLatestSpeechRecognizer()
        shadowOf(first).triggerOnError(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)
        idle()
        return first
    }

    @Test
    fun `no language pack - the free model goes on, not the speech service`() {
        addService()
        val first = startWithoutPack()
        assertSame("no other recognizer", first, ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        assertEquals(listOf("start"), free.calls)
        assertEquals(listOf(Dictation.Engine.ON_DEVICE to false, Dictation.Engine.FREE), listOf(engines[0], engines[1].first))
        assertFalse(dictation.serviceWithoutPack(Locale.GERMANY))
    }

    @Test
    fun `no language pack and no free one - the speech service goes on, announced before it listens`() {
        addService()
        pack("de").deleteRecursively()
        assertTrue(dictation.serviceWithoutPack(Locale.GERMANY))
        val first = startWithoutPack()
        assertNotSame(first, ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        assertNotNull("listening", round())
        assertEquals(listOf(Dictation.Engine.ON_DEVICE to false, Dictation.Engine.SERVICE to false), engines)
        assertEquals(emptyList<String>(), free.calls)
    }

    @Test
    fun `no language pack - an English free pack does not replace the service for another language`() {
        addService()
        installPack(pack("en"))
        val first = startWithoutPack(Locale.FRANCE)
        assertNotSame(first, ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        assertEquals(emptyList<String>(), free.calls)
        // Imported for French: that one.
        dictation.stop()
        installPack(pack("fr"))
        assertEquals(pack("fr"), dictation.freePack(Locale.FRANCE))
        startWithoutPack(Locale.FRANCE)
        assertEquals("start", free.calls.last())
    }

    @Test
    fun `no language pack - without a speech service the English pack still takes over`() {
        installPack(pack("en"))
        startWithoutPack(Locale.FRANCE)
        assertEquals(listOf("start"), free.calls)
    }

    @Test
    fun `offline never uses the speech service`() {
        addService()
        dictation.fallbackToService = false
        pack("de").deleteRecursively()
        val first = startWithoutPack()
        assertSame(first, ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        assertEquals("ERROR_LANGUAGE_PACK", events.last())
        assertEquals(listOf(Dictation.Engine.ON_DEVICE), engines.map { it.first })
    }

    // endregion

    // region free model

    private fun startFree() {
        dictation.start(Dictation.Engine.FREE, Locale.GERMANY)
        free.callback.onReady()
        assertEquals(listOf("LOADING", "LISTENING"), events)
        events.clear()
    }

    @Test
    fun `free model - pause waits for the last words`() {
        startFree()
        dictation.pause()
        assertEquals(emptyList<String>(), events)
        free.callback.onResult("palette drei")
        assertEquals(listOf("palette drei", "PAUSED"), events)
    }

    @Test
    fun `free model - a dropped utterance starts a new recording without loading again`() {
        startFree()
        free.callback.onPartial("karton zwei")
        dictation.discardUtterance()
        // The engine numbers its recordings and drops what is left of the old one itself.
        assertEquals(listOf("start", "start"), free.calls)
        free.callback.onReady()
        free.callback.onResult("drei")
        assertEquals(listOf("karton zwei…", "LISTENING", "drei"), events)
    }

    @Test
    fun `free model - dropping the utterance while pausing`() {
        startFree()
        free.callback.onPartial("karton zwei")
        dictation.pause()
        dictation.discardUtterance()
        free.callback.onResult("karton zwei")
        assertEquals(listOf("karton zwei…", "PAUSED"), events)
        // Only that one: the next sentence counts.
        dictation.start(Dictation.Engine.FREE, Locale.GERMANY)
        free.callback.onResult("drei")
        assertEquals("drei", events.last())
    }

    // endregion
}
