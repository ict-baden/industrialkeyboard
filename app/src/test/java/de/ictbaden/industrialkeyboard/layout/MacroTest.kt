package de.ictbaden.industrialkeyboard.layout

import android.view.KeyEvent
import de.ictbaden.industrialkeyboard.config.QuickToggle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class MacroTest {

    @Test
    fun `quick toggle macros`() {
        assertEquals(listOf(MacroStep.Toggle(QuickToggle.GLOVE)), Macro.parse("{TOGGLE:glove}"))
        assertEquals(listOf(MacroStep.Toggle(QuickToggle.SCANNER)), Macro.parse("{toggle: Scanner }"))
        assertEquals("Sound", Macro.label(Macro.parse("{TOGGLE:sound}")))
        // Keys show the tile icon, not the English label.
        assertEquals(KeyIcon.SOUND, Macro.icon(Macro.parse("{TOGGLE:sound}")))
        assertEquals(KeyIcon.SCANNER_TOGGLE, Macro.icon(Macro.parse("{TOGGLE:scanner}")))
        assertNull(Macro.icon(Macro.parse("{TOGGLE:glove}X")))
        assertFalse(Macro.isValid("{TOGGLE:torch}"))
        assertFalse(Macro.isValid("{TOGGLE:}"))
    }

    @Test
    fun `text follows a step`() {
        // The snippet from examples/snippets.json: "Lager Süd" comes after the Enter (HC20 test).
        val regards = Macro.parse("Mit freundlichen Grüßen{ENTER}Lager Süd")
        assertTrue(Macro.textFollows(regards, 1))
        assertFalse(Macro.textFollows(regards, 2))
        // A command in between types nothing, the text after it still counts.
        assertTrue(Macro.textFollows(Macro.parse("{ENTER}{TOGGLE:glove}X"), 0))
        // A scan suffix or an "OK{ENTER}" key: nothing after the Enter, it stays a key.
        assertFalse(Macro.textFollows(Macro.parse("OK{ENTER}"), 1))
        assertFalse(Macro.textFollows(Macro.parse("{ENTER}{SCAN}"), 0))
        assertFalse(Macro.textFollows(emptyList(), 0))
    }

    @Test
    fun `text and keys`() {
        assertEquals(
            listOf(MacroStep.Text("OK"), MacroStep.Key(KeyEvent.KEYCODE_ENTER)),
            Macro.parse("OK{ENTER}"),
        )
        assertEquals(listOf(MacroStep.Key(KeyEvent.KEYCODE_F1 + 9)), Macro.parse("{f10}"))
        assertEquals(listOf(MacroStep.Key(KeyEvent.KEYCODE_TAB), MacroStep.Key(KeyEvent.KEYCODE_TAB)), Macro.parse("{TAB}{tab}"))
    }

    @Test
    fun `function keys above F12 use shift`() {
        assertEquals(listOf(MacroStep.Key(KeyEvent.KEYCODE_F1, KeyEvent.META_SHIFT_ON)), Macro.parse("{F13}"))
        assertEquals(listOf(MacroStep.Key(KeyEvent.KEYCODE_F12, KeyEvent.META_SHIFT_ON)), Macro.parse("{F24}"))
        assertEquals("F24", Macro.label(Macro.parse("{F24}")))
        assertEquals("F5", Macro.label(Macro.parse("{F5}")))
        assertThrows(IllegalArgumentException::class.java) { Macro.parse("{F25}") }
    }

    @Test
    fun `keys of a PC keyboard`() {
        val codes = mapOf(
            "{NUM-ENTER}" to KeyEvent.KEYCODE_NUMPAD_ENTER,
            "{NUM-PLUS}" to KeyEvent.KEYCODE_NUMPAD_ADD,
            "{NUM-MINUS}" to KeyEvent.KEYCODE_NUMPAD_SUBTRACT,
            "{SCROLL-LOCK}" to KeyEvent.KEYCODE_SCROLL_LOCK,
            "{NUM-LOCK}" to KeyEvent.KEYCODE_NUM_LOCK,
        )
        codes.forEach { (token, code) ->
            assertEquals(token, listOf(MacroStep.Key(code)), Macro.parse(token))
            assertEquals(token, listOf(MacroStep.Key(code)), Macro.parse(token.lowercase()))
        }
        val rightCtrl = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_RIGHT_ON
        val rightAlt = KeyEvent.META_ALT_ON or KeyEvent.META_ALT_RIGHT_ON
        assertEquals(listOf(MacroStep.Key(KeyEvent.KEYCODE_CTRL_RIGHT, rightCtrl)), Macro.parse("{rctrl}"))
        assertEquals(listOf(MacroStep.Key(KeyEvent.KEYCODE_CTRL_LEFT, ModifierKey.CTRL.meta)), Macro.parse("{LCTRL}"))
        assertEquals(listOf(MacroStep.Key(KeyEvent.KEYCODE_ALT_RIGHT, rightAlt)), Macro.parse("{AltGr}"))
        assertEquals(listOf(MacroStep.Key(KeyEvent.KEYCODE_Q, rightAlt)), Macro.parse("{ALTGR+Q}"))
        assertEquals(listOf(MacroStep.Key(KeyEvent.KEYCODE_NUMPAD_ADD, rightCtrl)), Macro.parse("{RCTRL+NUM-PLUS}"))
        assertEquals(listOf(MacroStep.Key(KeyEvent.KEYCODE_CTRL_RIGHT, rightCtrl or ModifierKey.ALT.meta)), Macro.parse("{ALT+RCTRL}"))
        // The digits of the number pad would act as arrows in many apps.
        assertFalse(Macro.isValid("{NUM5}"))
        assertEquals("unknown modifier in {NUM-LOCK+Q}", Macro.problem("{NUM-LOCK+Q}"))
    }

    @Test
    fun `labels of the PC keys`() {
        val labels = mapOf(
            "{NUM-ENTER}" to "Num Enter", "{NUM-PLUS}" to "Num +", "{NUM-MINUS}" to "Num −", "{SCROLL-LOCK}" to "ScrLk", "{NUM-LOCK}" to "NumLk",
            "{RCTRL}" to "R Ctrl", "{LCTRL}" to "L Ctrl", "{ALTGR}" to "AltGr", "{ALTGR+Q}" to "AltGr+Q", "{RCTRL+F1}" to "R Ctrl+F1", "{CTRL}" to "Ctrl", "{LCTRL+C}" to "Ctrl+C",
        )
        labels.forEach { (macro, label) -> assertEquals(macro, label, Macro.label(Macro.parse(macro))) }
        assertNull(Macro.icon(Macro.parse("{NUM-ENTER}")))
    }

    @Test
    fun `text tokens and unicode merge into the text`() {
        assertEquals(listOf(MacroStep.Text("ä{x} ")), Macro.parse("{U+00E4}{LBRACE}x{RBRACE}{SPACE}"))
        assertEquals(listOf(MacroStep.Text("€")), Macro.parse("{HEX:20AC}"))
    }

    @Test
    fun `commands and tab switching`() {
        assertEquals(
            listOf(MacroStep.Command(KeyCommand.SCAN), MacroStep.ShowTab("numeric"), MacroStep.Command(KeyCommand.HIDE)),
            Macro.parse("{SCAN}{show:numeric}{hide}"),
        )
    }

    @Test
    fun `invalid tokens are rejected`() {
        assertThrows(IllegalArgumentException::class.java) { Macro.parse("{TABB}") }
        assertThrows(IllegalArgumentException::class.java) { Macro.parse("{TAB") }
        assertThrows(IllegalArgumentException::class.java) { Macro.parse("{U+D800}") }
        assertFalse(Macro.isValid("{nope}"))
        assertTrue(Macro.isValid("plain text"))
    }

    @Test
    fun `the brief message for logs quotes a token name but nothing that may be typed text`() {
        assertEquals("missing } at character 14", Macro.problem("lager1{TAB}Pw{2026!x"))
        assertEquals("unknown token {TAP}", Macro.problem("a{TAP}"))
        assertEquals("unknown token at character 2", Macro.problem("a{Secret}"))
        assertEquals("unknown token at character 1", Macro.problem("{2026}"))
        assertEquals("unknown token at character 1", Macro.problem("{ABCDEFGHIJKLMNOPQRSTUVWXYZ}"))
        assertEquals("unknown modifier in {CRTL+ALT+DEL}", Macro.problem("{CRTL+ALT+DEL}"))
        assertEquals("unknown key in {CTRL+ENTR}", Macro.problem("{CTRL+ENTR}"))
        assertEquals("invalid key combination {CTRL+}", Macro.problem("{CTRL+}"))
        assertEquals("invalid code point {U+D800}", Macro.problem("{U+D800}"))
        assertEquals("unknown quick toggle {TOGGLE:GLOVES} (glove, contrast, scanner, sound)", Macro.problem("{TOGGLE:GLOVES}"))
        assertNull(Macro.problem("lager1{TAB}{CTRL+C}"))
        // The editor shows the whole text, it is on the screen anyway.
        assertEquals("missing } after \"{2026!x\"", assertThrows(MacroException::class.java) { Macro.parse("Pw{2026!x") }.message)
        assertEquals("unknown modifier CRTL in {CRTL+ALT+DEL}", assertThrows(MacroException::class.java) { Macro.parse("{CRTL+ALT+DEL}") }.message)
    }

    @Test
    fun `labels and icons`() {
        assertEquals("OK", Macro.label(Macro.parse("OK{ENTER}")))
        assertEquals("Esc", Macro.label(Macro.parse("{ESC}")))
        assertEquals("Scan", Macro.label(Macro.parse("{SCAN}")))
        assertEquals(KeyIcon.TAB, Macro.icon(Macro.parse("{TAB}")))
        assertEquals(KeyIcon.SCAN, Macro.icon(Macro.parse("{SCAN}")))
        assertNull(Macro.icon(Macro.parse("A{TAB}")))
    }

    @Test
    fun `edit opens the text editing panel`() {
        assertEquals(listOf(MacroStep.Command(KeyCommand.TEXT_EDIT)), Macro.parse("{EDIT}"))
        assertEquals(listOf(MacroStep.Command(KeyCommand.TEXT_EDIT)), Macro.parse("{edit}"))
        assertEquals(KeyIcon.TEXT_EDIT, Macro.icon(Macro.parse("{EDIT}")))
        assertEquals("Edit", Macro.label(Macro.parse("{EDIT}")))
        val error = assertThrows(IllegalArgumentException::class.java) { Macro.parse("{EDITT}") }
        assertEquals("unknown token {EDITT}", error.message)
    }
}
