package de.ictbaden.industrialkeyboard.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.text.StaticLayout
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.ictbaden.industrialkeyboard.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers

/** The lines under the microphone, drawn as on a phone (411 × 250 dp). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "de-w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VoicePanelViewTest {

    private val panel = VoicePanelView(ApplicationProvider.getApplicationContext())

    private fun draw() {
        val density = panel.resources.displayMetrics.density
        panel.layout(0, 0, (411 * density).toInt(), (250 * density).toInt())
        panel.draw(Canvas(Bitmap.createBitmap(panel.width, panel.height, Bitmap.Config.ARGB_8888)))
    }

    /** The status as drawn in several lines; `null` = one line under the large microphone. */
    private val layout: StaticLayout? get() = ReflectionHelpers.getField(panel, "statusCache")
    private val mic: RectF get() = RectF(ReflectionHelpers.getField<RectF>(panel, "micCircle"))
    private fun string(id: Int) = panel.context.getString(id)

    private fun assertComplete() {
        val lines = layout!!
        assertTrue("several lines", lines.lineCount > 1)
        assertEquals("not cut off", 0, (0 until lines.lineCount).sumOf(lines::getEllipsisCount))
        val top = mic.bottom + 14 * panel.resources.displayMetrics.density
        assertTrue("above the buttons", top + lines.height <= ReflectionHelpers.getField<RectF>(panel, "keyboardButton").top)
    }

    @Test
    fun `an error with its code is shown completely`() {
        panel.status = string(R.string.dictation_speak)
        draw()
        assertNull(layout)
        val large = mic
        panel.status = "${string(R.string.dictation_error_no_match)} (IK-0213)"
        draw()
        assertComplete()
        assertTrue("smaller microphone", mic.width() < large.width())
        panel.status = "${string(R.string.dictation_error_language_pack)} (IK-0211)"
        draw()
        assertComplete()
        panel.status = string(R.string.dictation_speak)
        draw()
        assertEquals(large, mic)
    }

    @Test
    fun `the note stays under the status and leaves the buttons free`() {
        panel.status = string(R.string.dictation_speak)
        panel.note = string(R.string.dictation_service_note)
        draw()
        assertEquals(1, layout!!.lineCount)
        val spacing = ReflectionHelpers.getField<android.text.TextPaint>(panel, "noteText").fontSpacing
        val top = mic.bottom + 22 * panel.resources.displayMetrics.density
        assertTrue(top + layout!!.height + spacing <= ReflectionHelpers.getField<RectF>(panel, "keyboardButton").top)
    }
}
