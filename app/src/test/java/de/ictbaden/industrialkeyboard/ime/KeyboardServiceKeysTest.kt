package de.ictbaden.industrialkeyboard.ime

import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.ictbaden.industrialkeyboard.config.ConfigJson
import de.ictbaden.industrialkeyboard.layout.Key
import de.ictbaden.industrialkeyboard.layout.Layouts
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/** Which key events a terminal emulator or a remote desktop gets (a field without a text editor). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class KeyboardServiceKeysTest {

    private val keyboard = KeyboardHarness()
    private val events = mutableListOf<String>()

    /** `KeyEvent.keyCodeToString` knows only the numbers here. */
    private val names = KeyEvent::class.java.fields.filter { it.name.startsWith("KEYCODE_") }.associate { it.getInt(null) to it.name.removePrefix("KEYCODE_") }

    @After
    fun tearDown() = keyboard.close()

    private fun start(config: String) = keyboard.start(InputType.TYPE_NULL, config) {
        object : BaseInputConnection(View(keyboard.app), false) {
            override fun sendKeyEvent(event: KeyEvent): Boolean {
                val shift = if (event.isShiftPressed) "Shift+" else ""
                events += (if (event.action == KeyEvent.ACTION_DOWN) "↓" else "↑") + shift + names[event.keyCode]
                return true
            }
        }
    }

    /** The events of a tap on [key]. */
    private fun tap(key: Key): List<String> {
        events.clear()
        keyboard.press(key)
        return events.toList()
    }

    private fun keys(config: String, layout: String): Map<String?, Key> =
        Layouts.custom(ConfigJson.parse(config).customLayout(layout)!!).rows.flatMap { it.keys }.associateBy { it.label }

    @Test
    fun `right and left Ctrl are pressed at the first tap, only {CTRL} waits for the next key`() {
        val config = """{"customLayouts":[{"id":"pc","rows":[["{RCTRL}","{LCTRL}","{ALTGR}","{CTRL}","{NUM-ENTER}","{ALTGR+Q}"]]}]}"""
        start(config)
        val keys = keys(config, "pc")
        assertEquals(listOf("↓CTRL_RIGHT", "↑CTRL_RIGHT"), tap(keys["R Ctrl"]!!))
        assertEquals(listOf("↓CTRL_LEFT", "↑CTRL_LEFT"), tap(keys["L Ctrl"]!!))
        assertEquals(listOf("↓ALT_RIGHT", "↑ALT_RIGHT"), tap(keys["AltGr"]!!))
        assertEquals(listOf("↓NUMPAD_ENTER", "↑NUMPAD_ENTER"), tap(keys["Num Enter"]!!))
        assertEquals(listOf("↓ALT_RIGHT", "↓Q", "↑Q", "↑ALT_RIGHT"), tap(keys["AltGr+Q"]!!))
        assertEquals(emptyList<String>(), tap(keys["Ctrl"]!!))
        assertEquals("the next key gets it", listOf("↓CTRL_LEFT", "↓CTRL_RIGHT", "↑CTRL_RIGHT", "↑CTRL_LEFT"), tap(keys["R Ctrl"]!!))
        assertEquals(listOf("↓CTRL_RIGHT", "↑CTRL_RIGHT"), tap(keys["R Ctrl"]!!))
    }

    @Test
    fun `the 5250 template sends the keys of the default 5250 keyboard`() {
        val template = listOf(File("../examples"), File("examples")).first { it.isDirectory }.resolve("terminal-5250.json").readText()
        start(template)
        val keys = keys(template, "5250")
        fun sends(label: String, key: String) = assertEquals(label, listOf("↓$key", "↑$key"), tap(keys[label]!!))
        sends("Send", "CTRL_RIGHT")
        sends("Reset", "CTRL_LEFT")
        sends("Attn", "ESCAPE")
        sends("SysReq", "Shift+ESCAPE")
        sends("Field exit", "ENTER")
        sends("Field +", "NUMPAD_ADD")
        sends("Field −", "NUMPAD_SUBTRACT")
        sends("PgUp", "PAGE_UP")
        sends("PgDn", "PAGE_DOWN")
        for (n in 13..24) sends("F$n", "Shift+F${n - 12}")
    }
}
