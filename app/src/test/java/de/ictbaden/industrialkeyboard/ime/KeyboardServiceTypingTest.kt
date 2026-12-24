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

    // region double space

    @Test
    fun `two spaces make a full stop in normal text only`() {
        keyboard.start(text)
        keyboard.type("ab  cd", gapMs = 0)
        assertEquals("ab. cd", keyboard.text)
        val verbatim = listOf(
            text or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            text or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            text or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
            text or InputType.TYPE_TEXT_VARIATION_FILTER,
        )
        for (type in verbatim) {
            keyboard.focus(type)
            keyboard.type("A1  B", gapMs = 0)
            assertEquals("input type $type", "A1  B", keyboard.text)
        }
    }

    // endregion

    // region decimal comma

    /** A real number field; [EditText.getText] is what it accepted. */
    private fun numberField(config: String? = null): EditText {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val field = EditText(activity).apply { inputType = decimal }
        keyboard.start(decimal, config, connection = { field.onCreateInputConnection(it)!! })
        return field
    }

    @Test
    fun `comma becomes a point where the number field takes no comma`() {
        val field = numberField()
        keyboard.type("1,5")
        assertEquals("1.5", field.text.toString())
        // There is a decimal point already: the field refuses both.
        keyboard.type(",")
        assertEquals("1.5", field.text.toString())
    }

    @Test
    fun `comma on a programmable key works the same`() {
        val field = numberField()
        keyboard.type("1")
        keyboard.press(Key(label = ",", output = KeyOutput.Macro(Macro.parse(","))))
        keyboard.type("5")
        assertEquals("1.5", field.text.toString())
    }

    @Test
    fun `comma stays where the field takes it`() {
        // Like a web page or a field with the digits of the language: any text is accepted.
        keyboard.start(decimal)
        keyboard.type("1,5")
        assertEquals("1,5", keyboard.text)
    }

    @Test
    fun `comma is not replaced in fields for whole numbers`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val field = EditText(activity).apply { inputType = InputType.TYPE_CLASS_NUMBER }
        keyboard.start(field.inputType, connection = { info: EditorInfo -> field.onCreateInputConnection(info)!! })
        keyboard.type("1,5")
        assertEquals("15", field.text.toString())
    }

    // endregion
}
