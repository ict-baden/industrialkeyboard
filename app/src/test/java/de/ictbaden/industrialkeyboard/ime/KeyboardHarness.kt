package de.ictbaden.industrialkeyboard.ime

import android.Manifest
import android.app.Application
import android.app.Dialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import android.text.Editable
import android.text.InputType
import android.text.Selection
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodSubtype
import androidx.camera.core.CameraXConfig
import androidx.core.view.isVisible
import androidx.test.core.app.ApplicationProvider
import de.ictbaden.industrialkeyboard.AppLanguage
import de.ictbaden.industrialkeyboard.config.Alphabet
import de.ictbaden.industrialkeyboard.config.ConfigJson
import de.ictbaden.industrialkeyboard.config.ConfigStore
import de.ictbaden.industrialkeyboard.config.Languages
import de.ictbaden.industrialkeyboard.config.Symbology
import de.ictbaden.industrialkeyboard.layout.Key
import de.ictbaden.industrialkeyboard.layout.KeyOutput
import de.ictbaden.industrialkeyboard.scanner.AimGeometry
import de.ictbaden.industrialkeyboard.scanner.CameraScanner
import de.ictbaden.industrialkeyboard.suggest.Dictionaries
import de.ictbaden.industrialkeyboard.ui.KeyboardRootView
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.shadows.ShadowSpeechRecognizer
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter
import java.time.Duration

/**
 * The real [KeyboardService] in front of a text field, for tests of typing, dictation and the
 * lifecycle. Fields start and change through the framework's own `doStartInput`, so the calls
 * (`onFinishInputView`, `onStartInput` …) come in the order they have on a device. Call [close] in
 * `@After`.
 */
class KeyboardHarness {

    val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var controller: ServiceController<KeyboardService>
    lateinit var service: KeyboardService
        private set

    /** The field with the focus; [KeyboardHarness.text] is what it contains. */
    lateinit var editor: Editor
        private set

    /** The keyboard's current view; a new one after [rotate]. */
    val root: KeyboardRootView get() = ReflectionHelpers.getField(service, "root")

    val text: String get() = editor.editable.toString()

    /** Starts the keyboard with [config] (JSON) in a field of [inputType]; [connection] replaces the plain [Editor]. */
    fun start(inputType: Int = InputType.TYPE_CLASS_TEXT, config: String? = null, connection: ((EditorInfo) -> InputConnection)? = null) {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
        // Without it the trigger "camera" does not exist, and the picture would close for that reason.
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_ANY, true)
        ConfigStore.reset()
        val store = ConfigStore.get(app)
        config?.let { json -> store.update { ConfigJson.parse(json) } }
        // As in KeyboardApp, for the new store and for NoCameraApp.
        AppLanguage.apply(app, store.config.language)
        store.addListener { AppLanguage.apply(app, it.language) }
        controller = Robolectric.buildService(KeyboardService::class.java).create()
        service = controller.get()
        // What the system does over the binder: a token for the window, and the request to show it.
        val window = ReflectionHelpers.getField<Dialog>(service, "mWindow")
        ReflectionHelpers.callInstanceMethod<Unit>(window, "setToken", ClassParameter.from(IBinder::class.java, Binder()))
        focus(inputType, connection)
        showRequested(true)
        service.showWindow(true)
        idle()
        assertTrue("keyboard shown", service.isInputViewShown)
    }

    private fun showRequested(shown: Boolean) = ReflectionHelpers.setField(InputMethodService::class.java, service, "mShowInputRequested", shown)

    /** The focus moves to a new field of [inputType], as when Tab or a tap leaves the old one. */
    fun focus(inputType: Int = InputType.TYPE_CLASS_TEXT, connection: ((EditorInfo) -> InputConnection)? = null) {
        val info = EditorInfo().apply {
            this.inputType = inputType
            packageName = "com.example"
            initialSelStart = 0
            initialSelEnd = 0
        }
        editor = Editor(View(app))
        startInput(connection?.invoke(info) ?: editor, info, restarting = false)
    }

    private fun startInput(connection: InputConnection, info: EditorInfo, restarting: Boolean) {
        ReflectionHelpers.callInstanceMethod<Unit>(
            InputMethodService::class.java, service, "doStartInput",
            ClassParameter.from(InputConnection::class.java, connection),
            ClassParameter.from(EditorInfo::class.java, info),
            ClassParameter.from(Boolean::class.javaPrimitiveType, restarting),
        )
        idle()
    }

    /** The focus leaves the field and no other field takes it (`finishInput` of the framework). */
    fun blur() {
        ReflectionHelpers.callInstanceMethod<Unit>(InputMethodService::class.java, service, "doFinishInput")
        idle()
    }

    /**
     * The device is turned (or the theme changes): the framework makes a new input view without
     * finishing the old one, or hides the window if the app does not want the keyboard any more ([shown]).
     */
    fun rotate(shown: Boolean = true) {
        showRequested(shown)
        service.onConfigurationChanged(Configuration(app.resources.configuration).apply { orientation = Configuration.ORIENTATION_LANDSCAPE })
        idle()
    }

    /** Waits until the word list of the keyboard language is loaded (background thread). */
    fun awaitDictionary() {
        val dictionaries = ReflectionHelpers.getField<Dictionaries>(service, "dictionaries")
        val end = System.nanoTime() + 60_000_000_000L
        while (dictionaries.current == null && System.nanoTime() < end) {
            Thread.sleep(20)
            idle()
        }
        assertNotNull("dictionary loaded", dictionaries.current)
    }

    /** Switches to the keyboard language [tag] (🌐). */
    fun language(tag: String) {
        ReflectionHelpers.callInstanceMethod<Unit>(
            service, "onCurrentInputMethodSubtypeChanged",
            ClassParameter.from(InputMethodSubtype::class.java, InputMethodSubtype.InputMethodSubtypeBuilder().setLanguageTag(tag).build()),
        )
        idle()
    }

    /** Types [text] key by key, [gapMs] apart (600 ms: two spaces are no double tap). */
    fun type(text: String, gapMs: Long = 600) = text.forEach { c ->
        val output = if (c == ' ') KeyOutput.Space else KeyOutput.Text(c.toString())
        press(Key(label = c.toString(), output = output, letter = c.isLetter()))
        after(gapMs)
    }

    fun backspace() = press(Key(output = KeyOutput.Backspace))

    fun press(key: Key) {
        service.onKey(key, null)
        idle()
    }

    fun idle() = shadowOf(Looper.getMainLooper()).idle()

    fun after(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    // region dictation

    /** The device has a speech service of its own, which may work online. */
    fun addSpeechService() = shadowOf(app.packageManager).addResolveInfoForIntent(
        Intent(RecognitionService.SERVICE_INTERFACE),
        ResolveInfo().apply {
            serviceInfo = ServiceInfo().apply {
                packageName = "com.example.speech"
                name = "Service"
            }
        },
    )

    /** Taps the microphone; the recognizer of the device is ready for speech afterwards. */
    fun dictate() {
        root.tabBar.onMic?.invoke()
        idle()
        assertTrue("dictation panel", root.voicePanel.isVisible)
        ready()
    }

    /** The recognizer in use (a fake one of Robolectric), driven by [ready], [partial], [result] and [error]. */
    val recognizer: SpeechRecognizer get() = ShadowSpeechRecognizer.getLatestSpeechRecognizer()

    fun ready() {
        shadowOf(recognizer).triggerOnReadyForSpeech(Bundle())
        idle()
    }

    fun partial(text: String) {
        shadowOf(recognizer).triggerOnPartialResults(spoken(text))
        idle()
    }

    fun result(text: String) {
        shadowOf(recognizer).triggerOnResults(spoken(text))
        idle()
    }

    fun endOfSpeech() {
        shadowOf(recognizer).triggerOnEndOfSpeech()
        idle()
    }

    // endregion

    /**
     * Opens the camera picture without a camera: [CameraScanner] counts as open from the first
     * moment. The test needs [NoCameraApp], with which the picture never follows.
     */
    fun openCamera(): CameraScanner {
        ReflectionHelpers.callInstanceMethod<Unit>(service, "openCamera")
        val camera = ReflectionHelpers.getField<CameraScanner?>(service, "camera")
        assertTrue("camera open", camera?.isOpen == true && root.camera.isVisible)
        return camera!!
    }

    /** The camera sees [codes] in the middle of its picture, ten times a second for [ms]. */
    fun cameraSees(vararg codes: Pair<String, Symbology>, ms: Long) {
        val camera = ReflectionHelpers.getField<CameraScanner>(service, "camera")
        val corners = listOf(AimGeometry.Point(600f, 340f), AimGeometry.Point(680f, 340f), AimGeometry.Point(680f, 380f), AimGeometry.Point(600f, 380f))
        repeat((ms / 100).toInt()) {
            camera.found(codes.map { (text, type) -> AimGeometry.Found(CameraScanner.Hit(text, type, type.key), corners) }, 1280f, 720f)
            after(100)
        }
    }

    /** The camera reads a code that passed every filter. */
    fun cameraReads(code: String) {
        ReflectionHelpers.callInstanceMethod<Unit>(
            service, "onCameraScan",
            ClassParameter.from(CameraScanner.Hit::class.java, CameraScanner.Hit(code, Symbology.CODE128, "CODE_128")),
        )
        idle()
    }

    fun close() {
        if (::controller.isInitialized) controller.destroy()
        Alphabet.subtypeLocale = null
        ShadowSpeechRecognizer.reset()
        ConfigStore.reset()
        AppLanguage.apply(app, Languages.AUTO)
    }

    /** A field that reports each change of its selection like a TextView and deletes on ⌫. */
    inner class Editor(view: View) : BaseInputConnection(view, true) {
        private var depth = 0
        private var reported = 0 to 0

        /** Own content: [BaseInputConnection] makes one text per connection. */
        val content: Editable get() = editable!!

        private fun <T> edit(block: () -> T): T {
            beginBatchEdit()
            return block().also { endBatchEdit() }
        }

        override fun beginBatchEdit(): Boolean {
            depth++
            return true
        }

        override fun endBatchEdit(): Boolean {
            if (--depth > 0) return true
            val before = reported
            val now = Selection.getSelectionStart(content) to Selection.getSelectionEnd(content)
            if (now != before) {
                reported = now
                Handler(Looper.getMainLooper()).post {
                    if (editor === this) service.onUpdateSelection(before.first, before.second, now.first, now.second, -1, -1)
                }
            }
            return false
        }

        override fun commitText(text: CharSequence?, newCursorPosition: Int) = edit { super.commitText(text, newCursorPosition) }
        override fun setComposingText(text: CharSequence?, newCursorPosition: Int) = edit { super.setComposingText(text, newCursorPosition) }
        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int) = edit { super.deleteSurroundingText(beforeLength, afterLength) }
        override fun setSelection(start: Int, end: Int) = edit { super.setSelection(start, end) }

        override fun sendKeyEvent(event: KeyEvent): Boolean {
            if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_DEL) {
                edit {
                    val start = Selection.getSelectionStart(content)
                    val end = Selection.getSelectionEnd(content)
                    if (start != end) content.delete(start, end) else if (start > 0) content.delete(start - 1, start)
                }
            }
            return true
        }
    }

    /** CameraX never finishes starting: no camera and no native barcode library in unit tests. */
    class NoCameraApp : Application(), CameraXConfig.Provider {
        override fun getCameraXConfig(): CameraXConfig = CameraXConfig.Builder().setCameraExecutor { waiting += it }.build()

        private companion object {
            /** Kept: a start that the garbage collector takes away counts as failed and closes the camera. */
            val waiting = mutableListOf<Runnable>()
        }
    }

    private companion object {
        fun spoken(text: String) = Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text)) }
    }
}
