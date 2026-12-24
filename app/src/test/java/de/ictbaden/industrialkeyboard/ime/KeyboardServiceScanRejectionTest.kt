package de.ictbaden.industrialkeyboard.ime

import android.content.Intent
import android.media.ToneGenerator
import android.os.VibratorManager
import android.text.InputType
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.ictbaden.industrialkeyboard.api.KeyboardBus
import de.ictbaden.industrialkeyboard.config.Symbology
import de.ictbaden.industrialkeyboard.scanner.AimGeometry
import de.ictbaden.industrialkeyboard.scanner.CameraScanner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import org.robolectric.shadows.ShadowToast
import org.robolectric.shadows.ShadowToneGenerator

/** What the user is told about scans that are not typed (`scanner.data.rejectFeedback`). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "de", application = KeyboardHarness.NoCameraApp::class)
class KeyboardServiceScanRejectionTest {

    private val keyboard = KeyboardHarness()
    private val password = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
    private val vibrator by lazy { shadowOf(keyboard.app.getSystemService(VibratorManager::class.java).defaultVibrator) }

    @Before
    fun setUp() {
        ShadowToneGenerator.reset()
        ShadowToast.reset()
    }

    @After
    fun tearDown() = keyboard.close()

    /** Only EAN-13 is typed. */
    private fun start(feedback: Boolean = true, input: Boolean = true, sound: Boolean = true, camera: String = "", inputType: Int = InputType.TYPE_CLASS_TEXT) {
        keyboard.start(
            inputType,
            """{"configVersion":3,"feedback":{"sound":$sound,"vibrate":true,"vibrationMs":20},"scanner":{"trigger":"camera",
                "input":{"enabled":$input,"action":"$SCAN","suffix":"none"},"camera":{$camera},
                "data":{"rules":[{"symbologies":["ean13"]}],"unmatched":"drop","rejectFeedback":$feedback}}}""",
        )
        vibrator.setHasVibrator(true)
    }

    private fun scan(code: String, type: String? = null) {
        val receivers = shadowOf(keyboard.app).registeredReceivers.filter { it.intentFilter.hasAction(SCAN) }
        receivers.forEach { it.broadcastReceiver.onReceive(keyboard.app, Intent(SCAN).putExtra("data", code).putExtra("com.symbol.datawedge.label_type", type)) }
        keyboard.idle()
    }

    private val message: String? get() = ShadowToast.getTextOfLatestToast()
    private val tones get() = ShadowToneGenerator.getPlayedTones().map { it.type() }

    @Test
    fun `a barcode the rules drop is reported with its type, never with its content`() {
        start()
        ShadowLog.clear()
        scan("SECRET-4711", "LABEL-TYPE-CODE128")
        assertEquals("", keyboard.text)
        assertEquals("Scan nicht zugelassen: Code 128 / GS1-128 (IK-0220)", message)
        assertEquals(listOf(ToneGenerator.TONE_PROP_NACK), tones)
        assertTrue("longer than a key", vibrator.milliseconds > 20 || vibrator.pattern != null)
        assertTrue(ShadowLog.getLogs().none { "SECRET" in it.msg.orEmpty() })
        keyboard.after(1_000)
        scan("SECRET-4711")
        assertEquals("type unknown", "Scan nicht zugelassen (IK-0220)", message)
    }

    @Test
    fun `an allowed barcode is typed without a word`() {
        start()
        scan("4006381333931", "LABEL-TYPE-EAN13")
        assertEquals("4006381333931", keyboard.text)
        assertNull(message)
        assertEquals(emptyList<Int>(), tones)
    }

    @Test
    fun `off by default, as before`() {
        start(feedback = false)
        scan("4711", "LABEL-TYPE-CODE128")
        keyboard.focus(password)
        scan("4006381333931", "LABEL-TYPE-EAN13")
        assertEquals("", keyboard.text)
        assertNull(message)
        assertEquals(emptyList<Int>(), tones)
    }

    @Test
    fun `password fields and fields without text say why`() {
        start(sound = false, inputType = password)
        scan("4006381333931", "LABEL-TYPE-EAN13")
        assertEquals("Kein Scan in Passwortfelder (IK-0221)", message)
        assertEquals("sound is off", emptyList<Int>(), tones)
        keyboard.focus(InputType.TYPE_NULL)
        keyboard.after(1_000)
        scan("4006381333931", "LABEL-TYPE-EAN13")
        assertEquals("Dieses Feld nimmt keinen gescannten Text an (IK-0222)", message)
        keyboard.focus()
        keyboard.after(1_000)
        scan("4".repeat(ScanInputPolicy.MAX_LENGTH + 1), "LABEL-TYPE-EAN13")
        assertEquals("Der Barcode ist zu lang (IK-0223)", message)
    }

    @Test
    fun `at most once a second`() {
        start()
        repeat(5) { scan("4711", "LABEL-TYPE-CODE128") }
        assertEquals(1, tones.size)
        keyboard.after(1_000)
        scan("4711", "LABEL-TYPE-CODE128")
        assertEquals(2, tones.size)
    }

    @Test
    fun `nothing while the keyboard takes no scans or is hidden`() {
        start(input = false)
        scan("4711", "LABEL-TYPE-CODE128")
        assertNull(message)
        keyboard.close()
        start()
        keyboard.service.hideWindow()
        scan("4711", "LABEL-TYPE-CODE128")
        assertNull(message)
        assertEquals(emptyList<Int>(), tones)
    }

    @Test
    fun `an NFC tag the rules drop`() {
        start(sound = false)
        assertTrue(KeyboardBus.onNfc!!("04A23BFF"))
        assertEquals("Scan nicht zugelassen: NFC (IK-0220)", message)
        assertEquals("scanner.nfc.beep, not the key sound", listOf(ToneGenerator.TONE_PROP_NACK), tones)
    }

    /** The camera reads [codes] in the middle of the picture, ten times a second for [ms]. */
    private fun CameraScanner.sees(vararg codes: Pair<String, Symbology>, ms: Long) {
        val corners = listOf(AimGeometry.Point(600f, 340f), AimGeometry.Point(680f, 340f), AimGeometry.Point(680f, 380f), AimGeometry.Point(600f, 380f))
        repeat((ms / 100).toInt()) {
            found(codes.map { (text, type) -> AimGeometry.Found(CameraScanner.Hit(text, type, type.key), corners) }, 1280f, 720f)
            keyboard.after(100)
        }
    }

    @Test
    fun `the camera says once that the code under the aim is not allowed, and goes on`() {
        start(sound = false, camera = "\"aim\":\"anywhere\"")
        val camera = keyboard.openCamera()
        val hint = keyboard.root.camera.statusText
        camera.sees("4711" to Symbology.CODE128, ms = 300)
        assertEquals("only passing by", hint, keyboard.root.camera.statusText)
        camera.sees("4711" to Symbology.CODE128, ms = 2_000)
        assertEquals("Scan nicht zugelassen: Code 128 / GS1-128 (IK-0220)", keyboard.root.camera.statusText)
        assertEquals(listOf(ToneGenerator.TONE_PROP_NACK), tones)
        assertNull("in the picture, no toast", message)
        assertTrue(camera.isOpen)
        camera.sees("4711" to Symbology.CODE128, ms = 5_000)
        assertEquals("once while it stays there", 1, tones.size)
        assertEquals("the hint is back", hint, keyboard.root.camera.statusText)

        camera.sees("4006381333931" to Symbology.EAN13, ms = 100)
        assertEquals("4006381333931", keyboard.text)
        assertFalse("a single scan", camera.isOpen)
        assertEquals(listOf(ToneGenerator.TONE_PROP_NACK, ToneGenerator.TONE_PROP_BEEP), tones)
    }

    @Test
    fun `the camera counts a wrong length as not allowed, but not next to an allowed code`() {
        start(camera = "\"aim\":\"anywhere\",\"minLength\":13,\"continuous\":true")
        val camera = keyboard.openCamera()
        camera.sees("4711" to Symbology.CODE128, "4006381333931" to Symbology.EAN13, ms = 3_000)
        assertEquals("4006381333931", keyboard.text)
        assertEquals(listOf(ToneGenerator.TONE_PROP_BEEP), tones)
        camera.sees("40063813" to Symbology.EAN13, ms = 1_000)
        assertEquals("Scan nicht zugelassen: EAN-13 (IK-0220)", keyboard.root.camera.statusText)
        assertEquals("4006381333931", keyboard.text)
    }

    @Test
    fun `without the option the camera only keeps looking`() {
        start(feedback = false, camera = "\"aim\":\"anywhere\"")
        val camera = keyboard.openCamera()
        val hint = keyboard.root.camera.statusText
        camera.sees("4711" to Symbology.CODE128, ms = 2_000)
        assertEquals(hint, keyboard.root.camera.statusText)
        assertEquals(emptyList<Int>(), tones)
        assertTrue(camera.isOpen)
    }

    private companion object {
        const val SCAN = "com.example.SCAN"
    }
}
