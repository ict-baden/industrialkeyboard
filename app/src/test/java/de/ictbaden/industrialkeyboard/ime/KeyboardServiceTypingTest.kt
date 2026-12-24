package de.ictbaden.industrialkeyboard.ime

import android.app.Activity
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.ictbaden.industrialkeyboard.layout.Key
import de.ictbaden.industrialkeyboard.layout.KeyOutput
import de.ictbaden.industrialkeyboard.layout.Macro
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import java.util.Locale

/** What the keys leave in the field: autocorrection, double space, decimal comma, capitals. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "de")
class KeyboardServiceTypingTest {

    private val keyboard = KeyboardHarness()
    private lateinit var locale: Locale

    private val text = InputType.TYPE_CLASS_TEXT
    private val decimal = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL

    @Before
    fun setUp() {
        locale = Locale.getDefault()
        Locale.setDefault(Locale.GERMANY)
    }

    @After
    fun tearDown() {
        keyboard.close()
        Locale.setDefault(locale)
    }

    // region autocorrection

    private fun typed(text: String): String {
        keyboard.focus()
        keyboard.type(text)
        return keyboard.text
    }

    @Test
    fun `space corrects a typo, but no abbreviation and no part of a code`() {
        keyboard.start()
        keyboard.awaitDictionary()
        assertEquals("Palette ", typed("Palete "))
        assertEquals("und/oder ", typed("und/oedr "))
        listOf("Preis 12 EUR ", "EAN ", "KST ", "4711udn ", "4711-udn ", "A1/B.udn ").forEach { assertEquals(it, typed(it)) }
    }

    // endregion
}
