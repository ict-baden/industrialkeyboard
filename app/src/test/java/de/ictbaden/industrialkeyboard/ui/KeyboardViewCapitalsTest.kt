package de.ictbaden.industrialkeyboard.ui

import android.content.Context
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.ictbaden.industrialkeyboard.config.Alphabet
import de.ictbaden.industrialkeyboard.config.KeyboardConfig
import de.ictbaden.industrialkeyboard.layout.Layouts
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.Locale

/** Capitals on the keys and for screen readers: those of the keyboard language, on a device set to Turkish. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "de")
class KeyboardViewCapitalsTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var locale: Locale

    @Before
    fun setUp() {
        locale = Locale.getDefault()
        Locale.setDefault(Locale.forLanguageTag("tr-TR"))
    }

    @After
    fun tearDown() {
        Locale.setDefault(locale)
        Alphabet.subtypeLocale = null
    }

    /** The label in the preview above the pressed key; it is the one on the key. */
    private fun shown(label: String): String {
        var preview = ""
        val view = KeyboardView(context).apply {
            keyPopups = true
            shift = ShiftState.LOCKED
            layout = Layouts.alpha(KeyboardConfig())
            popupHost = object : PopupHost {
                override fun showPreview(source: View, key: RectF, label: String) {
                    preview = label
                }
                override fun hidePreview() = Unit
                override fun showAlternatives(source: View, key: RectF, options: List<String>) = Unit
                override fun moveAlternatives(source: View, x: Float, y: Float) = Unit
                override fun selectedAlternative(): String? = null
                override fun hideAlternatives() = Unit
            }
        }
        (view as View).layout(0, 0, 1080, 800)
        val center = view.keyCenter(label)!!
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, center.x, center.y, 0)
        view.dispatchTouchEvent(event)
        event.recycle()
        return preview
    }

    private fun spoken(label: String): String {
        val key = Layouts.alpha(KeyboardConfig()).rows.flatMap { it.keys }.first { it.letter && it.label == label }
        return KeyDescriber(context).describe(key, KeyDescriber.KeyContext(shift = ShiftState.LOCKED))
    }

    @Test
    fun `German keyboard on a Turkish device`() {
        Alphabet.subtypeLocale = Locale.GERMANY
        assertEquals("I", shown("i"))
        assertEquals("Großbuchstabe I", spoken("i"))
    }

    @Test
    fun `Turkish keyboard`() {
        Alphabet.subtypeLocale = Locale.forLanguageTag("tr")
        assertEquals("İ", shown("i"))
        assertEquals("Großbuchstabe İ", spoken("i"))
    }
}
