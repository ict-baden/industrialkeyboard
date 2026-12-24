package de.ictbaden.industrialkeyboard.ime

import android.text.InputType
import androidx.core.view.isVisible
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.ictbaden.industrialkeyboard.config.CameraSettings
import de.ictbaden.industrialkeyboard.config.ConfigStore
import de.ictbaden.industrialkeyboard.config.Symbology
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** How long the camera picture stays open while fields change and the device is turned. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "de", application = KeyboardHarness.NoCameraApp::class)
class KeyboardServiceCameraTest {

    private val keyboard = KeyboardHarness()

    @After
    fun tearDown() = keyboard.close()

    private fun start(continuous: Boolean = true) = keyboard.start(
        config = """{"configVersion":3,"scanner":{"trigger":"camera","input":{"suffix":"none"},
            "camera":{"continuous":$continuous,"aim":"anywhere","beep":false,"vibrate":false}}}""",
    )

    /** A new configuration while the keyboard is open, as from an MDM. */
    private fun change(camera: (CameraSettings) -> CameraSettings) {
        ConfigStore.get(keyboard.app).update { it.copy(scanner = it.scanner.copy(camera = camera(it.scanner.camera))) }
        keyboard.idle()
    }

    @Test
    fun `continuous scanning goes on in the next field`() {
        start()
        val camera = keyboard.openCamera()
        keyboard.cameraReads("4711")
        assertEquals("4711", keyboard.text)
        keyboard.focus()
        assertTrue(camera.isOpen)
        assertTrue(keyboard.root.camera.isVisible)
        keyboard.after(1_000)
        assertTrue("still open in the new field", camera.isOpen)
        keyboard.cameraReads("4712")
        assertEquals("4712", keyboard.text)
    }

    @Test
    fun `a single scan ends with the field`() {
        start(continuous = false)
        val camera = keyboard.openCamera()
        keyboard.focus()
        assertFalse(camera.isOpen)
    }

    @Test
    fun `never over a password field`() {
        start()
        val camera = keyboard.openCamera()
        keyboard.focus(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        assertFalse(camera.isOpen)
        assertFalse(keyboard.root.camera.isVisible)
    }

    @Test
    fun `closes when no other field takes the focus`() {
        start()
        val camera = keyboard.openCamera()
        keyboard.blur()
        // Read between two fields: there is nowhere to type it.
        keyboard.cameraReads("4711")
        assertEquals("", keyboard.text)
        assertEquals("not counted", 0, ReflectionHelpers.getField<Int>(keyboard.service, "cameraCount"))
        keyboard.after(600)
        assertFalse(camera.isOpen)
    }

    @Test
    fun `a code read between two fields is typed once into the next one`() {
        start()
        val camera = keyboard.openCamera()
        keyboard.cameraSees("4711" to Symbology.CODE128, ms = 500)
        assertEquals("4711", keyboard.text)
        // Still in the picture while the app moves on, then the next label.
        keyboard.blur()
        val left = keyboard.editor
        keyboard.cameraSees("4711" to Symbology.CODE128, ms = 200)
        keyboard.cameraSees("4712" to Symbology.CODE128, ms = 200)
        assertEquals("4711", left.content.toString())
        keyboard.focus()
        keyboard.cameraSees("4712" to Symbology.CODE128, ms = 5_000)
        assertEquals("4712", keyboard.text)
        assertTrue(camera.isOpen)
    }

    @Test
    fun `a code typed before stays typed once while it is held over to the next field`() {
        start()
        keyboard.openCamera()
        keyboard.cameraSees("4711" to Symbology.CODE128, ms = 300)
        keyboard.blur()
        keyboard.cameraSees("4711" to Symbology.CODE128, ms = 400)
        keyboard.focus()
        keyboard.cameraSees("4711" to Symbology.CODE128, ms = 3_000)
        assertEquals("", keyboard.text)
    }

    @Test
    fun `closes at once when the keyboard is hidden`() {
        start()
        val camera = keyboard.openCamera()
        keyboard.blur()
        keyboard.service.hideWindow()
        assertFalse(camera.isOpen)
    }

    @Test
    fun `the next field uses a configuration that changed meanwhile`() {
        start()
        val camera = keyboard.openCamera()
        change { it.copy(minLength = 8) }
        keyboard.focus()
        assertTrue(camera.isOpen)
        assertEquals(8, camera.settings.minLength)
        change { it.copy(continuous = false) }
        keyboard.focus()
        assertFalse(camera.isOpen)
    }

    @Test
    fun `a camera that does not start says so in the keyboard`() {
        start()
        val camera = keyboard.openCamera()
        ReflectionHelpers.callInstanceMethod<Unit>(keyboard.service, "onCameraError", ClassParameter.from(Throwable::class.java, IllegalStateException("in use")))
        assertFalse(camera.isOpen)
        assertEquals("Die Kamera ließ sich nicht starten. (IK-0201)", keyboard.root.noticeText)
        assertNull(ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun `turning the device closes the camera`() {
        start()
        val camera = keyboard.openCamera()
        keyboard.rotate()
        assertFalse(camera.isOpen)
        assertFalse(keyboard.root.camera.isVisible)
    }
}
