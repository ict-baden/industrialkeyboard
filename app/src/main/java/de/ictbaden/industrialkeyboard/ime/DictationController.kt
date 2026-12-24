package de.ictbaden.industrialkeyboard.ime

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import de.ictbaden.industrialkeyboard.config.VoiceInput
import de.ictbaden.industrialkeyboard.voice.OfflineSpeechEngine
import de.ictbaden.industrialkeyboard.voice.VoiceModelCatalog
import de.ictbaden.industrialkeyboard.voice.VoiceModels
import de.ictbaden.industrialkeyboard.voice.VoskEngine
import java.io.File
import java.util.Locale

/**
 * Dictation inside the keyboard with Android's [SpeechRecognizer] (issue #23) or the free offline
 * model ([OfflineSpeechEngine], issue #24) where the device has none. Keeps listening
 * utterance by utterance while [isActive], like Gboard, until [stop] or [Dictation.SILENCE_TIMEOUT_MS]
 * without speech. All calls on the main thread. [newFreeEngine] makes the engine of the free model.
 */
class DictationController(
    private val context: Context,
    private val listener: Listener,
    private val newFreeEngine: () -> OfflineSpeechEngine = ::VoskEngine,
) {

    interface Listener {
        /** [engine] listens from now on; called before it does. It changes when the first choice lacks its language pack. */
        fun onEngine(engine: Dictation.Engine)
        fun onDictationState(state: State)
        fun onPartial(text: String)
        fun onFinal(text: String)
        fun onLevel(level: Float)
    }

    enum class State {
        /** The free model is being loaded (a few seconds the first time). */
        LOADING,
        LISTENING,
        PROCESSING,
        PAUSED,
        ERROR_PERMISSION,
        ERROR_NETWORK,
        ERROR_UNAVAILABLE,
        ERROR_NO_MATCH,
        ERROR_LANGUAGE_PACK,

        /** Free model: its language pack is not installed yet – the panel offers the download. */
        NEEDS_MODEL,

        /** Free model: the language pack could not be loaded (damaged). */
        ERROR_MODEL,
    }

    /** `typing.voice: auto`: a missing on-device language pack falls back to the speech service. */
    var fallbackToService = true

    private val models by lazy { VoiceModels.get(context) }

    /** Created on first use of the free model; holds the loaded model until [stop] plus [MODEL_KEEP_MS]. */
    private var free: OfflineSpeechEngine? = null
    private val freeModel = Runnable {
        free?.release()
        free = null
    }

    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var engine = Dictation.Engine.NONE
    private var locale: Locale = Locale.getDefault()

    /** The panel is open and the user did not pause: utterances follow each other. */
    var isActive = false
        private set

    /** [pause] waits for the result of the last utterance: PAUSED once its words are typed, so they are not entered twice. */
    private var pausing = false

    /** A round of [recognizer] is running: started, and neither result nor error so far. */
    private var listening = false

    /**
     * The round was cancelled ([discardUtterance], [resultTimeout]). What still arrives of it is dropped
     * until the recognizer is ready for the next one; its callbacks do not say which round they belong to.
     */
    private var discarding = false

    private val silenceTimeout = Runnable { pause() }

    /** Some recognizers never answer after stopListening(): the words heard so far stay, and the pause begins. */
    private val resultTimeout = Runnable {
        cancelRound()
        pausing = false
        listener.onDictationState(State.PAUSED)
        // Continued meanwhile.
        if (isActive) listen()
    }

    private val busyRetry = Runnable { if (isActive) listen() }

    /**
     * Which engine this device offers for [mode] and the keyboard [locale] (the smart switch,
     * [Dictation.engine]); asked when a field starts, not per key. [downloadAllowed]: `typing.voiceModelDownload`.
     */
    fun engineFor(mode: VoiceInput, locale: Locale, downloadAllowed: Boolean): Dictation.Engine {
        if (mode == VoiceInput.OFF) return Dictation.Engine.NONE
        val onDevice = mode != VoiceInput.FREE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)
        val service = mode == VoiceInput.AUTO && runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)
        val freeOk = Dictation.freeUsable(freePack(locale) != null, downloadAllowed)
        return Dictation.engine(mode, onDevice, service, freeOk)
    }

    /** The installed language pack of the free model for [locale]: its own language, otherwise German for de* and English for the rest. */
    fun freePack(locale: Locale): File? = VoiceModelCatalog.languagesFor(locale).firstNotNullOfOrNull(models::installed)

    /**
     * With `auto`: what follows if Android's on-device recognition lacks the language pack of [locale]
     * is the device's speech service, which may work online ([languagePackMissing]) – unless a free
     * pack in that language is installed.
     */
    fun serviceWithoutPack(locale: Locale): Boolean =
        runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false) && models.installed(VoiceModelCatalog.own(locale)) == null

    fun start(engine: Dictation.Engine, locale: Locale) {
        if (engine == Dictation.Engine.NONE) return
        if (engine == Dictation.Engine.FREE) {
            startFree(locale)
            return
        }
        if (pausing && listening && this.engine == engine) {
            // Continued before the last result is there: it is still typed, the next round follows it.
            pausing = false
            this.locale = locale
            isActive = true
            restartSilenceTimeout()
            return
        }
        pausing = false
        discarding = false
        free?.stop()
        if (recognizer == null || this.engine != engine) {
            release()
            recognizer = create(engine) ?: run {
                listener.onDictationState(State.ERROR_UNAVAILABLE)
                return
            }
            recognizer?.setRecognitionListener(callbacks)
        }
        this.engine = engine
        this.locale = locale
        isActive = true
        listener.onEngine(engine)
        restartSilenceTimeout()
        listen()
    }

    /** Stops listening but keeps the panel open (tap on the microphone continues). */
    fun pause() {
        isActive = false
        main.removeCallbacks(silenceTimeout)
        if (engine == Dictation.Engine.FREE && free != null) {
            pausing = true
            free?.stop()
            return
        }
        runCatching { recognizer?.stopListening() }
        if (listening) {
            pausing = true
            main.removeCallbacks(resultTimeout)
            main.postDelayed(resultTimeout, RESULT_TIMEOUT_MS)
            listener.onDictationState(State.PROCESSING)
            return
        }
        listener.onDictationState(State.PAUSED)
    }

    /**
     * Drops the utterance being spoken, because its text in the field was changed (⌫): its result would
     * enter the words again. Listens for a new one unless paused.
     */
    fun discardUtterance() {
        if (engine == Dictation.Engine.FREE) {
            // A new recording; what is left of the old one no longer reaches the callbacks ([VoskEngine] numbers them).
            if (isActive) freePack(locale)?.let { free?.start(it, freeCallbacks) } else discarding = pausing
            return
        }
        if (!listening) return
        cancelRound()
        if (isActive) listen() else endPause()
    }

    private fun cancelRound() {
        runCatching { recognizer?.cancel() }
        listening = false
        discarding = true
    }

    /** The round [pause] was waiting for is over. */
    private fun endPause() {
        main.removeCallbacks(resultTimeout)
        if (!pausing) return
        pausing = false
        listener.onDictationState(State.PAUSED)
    }

    /** Dictation starts, or speech was heard: the time without speech begins again. */
    private fun restartSilenceTimeout() {
        main.removeCallbacks(silenceTimeout)
        if (isActive) main.postDelayed(silenceTimeout, Dictation.SILENCE_TIMEOUT_MS)
    }

    /** Stops and frees the recognizer (panel closed, field changed, keyboard hidden). */
    fun stop() {
        isActive = false
        pausing = false
        main.removeCallbacks(silenceTimeout)
        release()
        free?.stop()
        // Loading takes a few seconds: kept for a moment, in case dictation goes on in the next field.
        main.removeCallbacks(freeModel)
        main.postDelayed(freeModel, MODEL_KEEP_MS)
    }

    /** Frees everything at once, the free model included (keyboard destroyed). */
    fun destroy() {
        stop()
        main.removeCallbacks(freeModel)
        freeModel.run()
    }

    private fun startFree(locale: Locale) {
        release()
        pausing = false
        engine = Dictation.Engine.FREE
        this.locale = locale
        listener.onEngine(Dictation.Engine.FREE)
        val pack = freePack(locale) ?: run {
            isActive = false
            listener.onDictationState(State.NEEDS_MODEL)
            return
        }
        isActive = true
        main.removeCallbacks(freeModel)
        restartSilenceTimeout()
        listener.onDictationState(State.LOADING)
        val engine = free ?: newFreeEngine().also { free = it }
        engine.start(pack, freeCallbacks)
    }

    private val freeCallbacks = object : OfflineSpeechEngine.Callback {
        override fun onReady() {
            if (isActive) listener.onDictationState(State.LISTENING)
        }

        override fun onPartial(text: String) {
            if (text.isEmpty() || discarding) return
            restartSilenceTimeout()
            listener.onPartial(text)
        }

        override fun onResult(text: String) {
            if (text.isNotBlank() && !discarding) listener.onFinal(text)
            discarding = false
            endPause()
        }

        override fun onLevel(level: Float) {
            if (isActive) listener.onLevel(level)
        }

        override fun onError(error: OfflineSpeechEngine.Error) {
            Log.i(TAG, "Free dictation error $error")
            pausing = false
            fail(if (error == OfflineSpeechEngine.Error.AUDIO) State.ERROR_PERMISSION else State.ERROR_MODEL)
        }
    }

    private fun release() {
        listening = false
        discarding = false
        main.removeCallbacks(resultTimeout)
        main.removeCallbacks(busyRetry)
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    private fun create(engine: Dictation.Engine): SpeechRecognizer? = runCatching {
        if (engine == Dictation.Engine.ON_DEVICE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } else {
            SpeechRecognizer.createSpeechRecognizer(context)
        }
    }.onFailure { Log.w(TAG, "No speech recognizer", it) }.getOrNull()

    private fun listen() {
        val intent = recognizeIntent()
        main.removeCallbacks(busyRetry)
        main.removeCallbacks(resultTimeout)
        listening = true
        runCatching { recognizer?.startListening(intent) }.onFailure {
            Log.w(TAG, "startListening failed", it)
            listening = false
            isActive = false
            listener.onDictationState(State.ERROR_UNAVAILABLE)
        }
    }

    private fun recognizeIntent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale.toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, Dictation.PAUSE_MS)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, Dictation.PAUSE_MS)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        }

    private val callbacks = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            if (listening) discarding = false
            if (isActive) listener.onDictationState(State.LISTENING)
        }

        override fun onBeginningOfSpeech() {
            // For recognizers that leave out onReadyForSpeech.
            if (listening) discarding = false
            restartSilenceTimeout()
        }

        override fun onRmsChanged(rmsdB: Float) = listener.onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            if (isActive && !discarding) listener.onDictationState(State.PROCESSING)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (discarding) return
            val text = best(partialResults) ?: return
            restartSilenceTimeout()
            listener.onPartial(text)
        }

        override fun onResults(results: Bundle?) {
            if (discarding) return
            listening = false
            best(results)?.let(listener::onFinal)
            // Continuous dictation: the next utterance while the panel stays open.
            if (isActive) listen() else endPause()
        }

        override fun onError(error: Int) {
            Log.i(TAG, "Recognition error $error")
            // The end of the cancelled round, not of the one that was started after it.
            if (discarding && error in CANCELLED_ROUND_ERRORS) return
            if (pausing) {
                listening = false
                endPause()
                return
            }
            // Active dictation ignores this error (below), so the round may still be running.
            if (!isActive || error != SpeechRecognizer.ERROR_CLIENT) listening = false
            if ((error == ERROR_LANGUAGE_UNAVAILABLE || error == ERROR_LANGUAGE_NOT_SUPPORTED) && engine == Dictation.Engine.ON_DEVICE) {
                languagePackMissing()
                return
            }
            when (error) {
                // Nothing said in this round: keep listening while active.
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                    if (isActive) listen() else listener.onDictationState(State.PAUSED)
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> fail(State.ERROR_PERMISSION)
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> fail(State.ERROR_NETWORK)
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                    main.removeCallbacks(busyRetry)
                    main.postDelayed(busyRetry, BUSY_RETRY_MS)
                }
                SpeechRecognizer.ERROR_CLIENT -> if (!isActive) listener.onDictationState(State.PAUSED)
                else -> fail(if (error == ERROR_LANGUAGE_UNAVAILABLE || error == ERROR_LANGUAGE_NOT_SUPPORTED) State.ERROR_UNAVAILABLE else State.ERROR_NO_MATCH)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    /**
     * The on-device recogniser has no language pack for [locale] (seen on a Pixel 9 Pro for German).
     * The free model goes on if it speaks the keyboard language: nothing leaves the device then. With
     * `auto` otherwise the device's speech service right away, like Gboard, which does not make the
     * user wait – it may work online, so the panel says so. With `offline`: ask Android to download
     * the pack.
     */
    private fun languagePackMissing() {
        val service = fallbackToService && serviceWithoutPack(locale)
        // Without the speech service also the English pack for another language (issue #24).
        if (!service && freePack(locale) != null) {
            Log.i(TAG, "No on-device language pack for ${locale.toLanguageTag()}: using the free model")
            if (isActive) startFree(locale) else release()
            return
        }
        // Only for "on the device only": the download opens a system dialog over the app, which would
        // interrupt dictation that can go on with the speech service anyway (seen on a Pixel 9 Pro).
        if (!service && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { recognizer?.triggerModelDownload(recognizeIntent()) }.onFailure { Log.w(TAG, "Language pack download not possible", it) }
        }
        if (service) {
            Log.i(TAG, "No on-device language pack for ${locale.toLanguageTag()}: using the speech service")
            release()
            recognizer = create(Dictation.Engine.SERVICE)?.also { it.setRecognitionListener(callbacks) }
            engine = Dictation.Engine.SERVICE
            if (recognizer != null && isActive) {
                listener.onEngine(engine)
                listen()
                return
            }
        }
        fail(State.ERROR_LANGUAGE_PACK)
    }

    private fun fail(state: State) {
        isActive = false
        listening = false
        main.removeCallbacks(silenceTimeout)
        main.removeCallbacks(resultTimeout)
        listener.onDictationState(state)
    }

    private fun best(bundle: Bundle?): String? =
        bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }

    private companion object {
        const val TAG = "Dictation"
        const val BUSY_RETRY_MS = 300L

        /** How long [pause] waits for the last words of the recognizer. */
        const val RESULT_TIMEOUT_MS = 2_000L

        /** How long the free model stays loaded after dictation ends. */
        const val MODEL_KEEP_MS = 60_000L

        // SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED / _UNAVAILABLE (API 31), as numbers for older SDK stubs.
        const val ERROR_LANGUAGE_NOT_SUPPORTED = 12
        const val ERROR_LANGUAGE_UNAVAILABLE = 13

        /** What recognizers report at the end of a cancelled round. */
        val CANCELLED_ROUND_ERRORS = setOf(SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_CLIENT)
    }
}
