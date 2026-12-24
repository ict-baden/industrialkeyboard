package de.ictbaden.industrialkeyboard.ime

import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.ictbaden.industrialkeyboard.config.ConfigStore
import de.ictbaden.industrialkeyboard.config.Tabs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The open keyboard in the configured `language`, on a device in English. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "en", application = KeyboardHarness.NoCameraApp::class)
class KeyboardServiceLanguageTest {

    private val keyboard = KeyboardHarness()

    @After
    fun tearDown() = keyboard.close()

    private fun start(language: String, trigger: String = "camera") =
        keyboard.start(config = """{"configVersion":3,"language":"$language","scanner":{"trigger":"$trigger"}}""")

    /** A new language while the keyboard is open, from the settings or an MDM. */
    private fun change(language: String) {
        ConfigStore.get(keyboard.app).update { it.copy(language = language) }
        keyboard.idle()
    }

    private fun tiles() = keyboard.root.featuresPanel.children.map { it.contentDescription.toString() }.toList()

    private fun sides() = listOf(keyboard.root.oneHandedLeft, keyboard.root.oneHandedRight).flatMap { it.children }.map { it.contentDescription.toString() }.toSet()

    @Test
    fun `scan pad, camera and tiles speak the configured language`() {
        start("de")
        assertEquals("Zum Scannen tippen. Tippen öffnet die Kamera · Kamera", keyboard.root.scanPad.contentDescription)
        keyboard.root.tabBar.onTab?.invoke(Tabs.TOOL_MENU)
        keyboard.idle()
        assertTrue("${tiles()}", tiles().containsAll(listOf("Funktionstasten", "Ziffernblock")))
        keyboard.openCamera()
        assertEquals("Barcode in den Rahmen halten", keyboard.root.camera.statusText)
    }

    @Test
    fun `the open keyboard follows a new language`() {
        // A scanner whose name is the same in every language.
        start("auto", trigger = "datawedge")
        keyboard.root.tabBar.onTab?.invoke(Tabs.TOOL_MENU)
        keyboard.idle()
        assertTrue(keyboard.root.featuresScroll.isVisible)
        assertTrue("${tiles()}", "Number pad" in tiles())
        assertEquals(setOf("Other side", "Full width"), sides())
        change("de")
        assertTrue("${tiles()}", "Ziffernblock" in tiles())
        assertEquals("Zum Scannen tippen. Halten für Dauerscan · Zebra DataWedge", keyboard.root.scanPad.contentDescription)
        assertEquals(setOf("Andere Seite", "Volle Breite"), sides())
        change("auto")
        assertTrue("${tiles()}", "Number pad" in tiles())
        assertEquals("Tap to scan. Hold for continuous scanning · Zebra DataWedge", keyboard.root.scanPad.contentDescription)
        assertEquals(setOf("Other side", "Full width"), sides())
    }
}
