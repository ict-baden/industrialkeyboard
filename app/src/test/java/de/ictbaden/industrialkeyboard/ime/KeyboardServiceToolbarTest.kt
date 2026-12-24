package de.ictbaden.industrialkeyboard.ime

import android.text.InputType
import androidx.core.view.children
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.ictbaden.industrialkeyboard.config.Tabs
import de.ictbaden.industrialkeyboard.layout.Key
import de.ictbaden.industrialkeyboard.layout.KeyOutput
import de.ictbaden.industrialkeyboard.layout.Macro
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** Ways between the pages in the running keyboard: the toolbar, the ⊞ tiles, `{SHOW:…}` and app profiles. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "de")
class KeyboardServiceToolbarTest {

    private val keyboard = KeyboardHarness()

    @After
    fun tearDown() = keyboard.close()

    private val page: Page get() = ReflectionHelpers.getField(keyboard.service, "page")

    private fun start(tabs: String = "") = keyboard.start(config = """{"configVersion":3,"tabs":{$tabs},"scanner":{"trigger":"datawedge"}}""")

    private fun tap(tab: String) {
        keyboard.root.tabBar.onTab!!(tab)
        keyboard.idle()
    }

    /** The spoken names of the ⊞ tiles. */
    private fun tiles(): List<String> {
        tap(Tabs.TOOL_MENU)
        return keyboard.root.featuresPanel.children.map { it.contentDescription.toString() }.toList()
    }

    @Test
    fun `ABC in the bar leads back to the letters`() {
        start()
        tap(Tabs.FUNCTION)
        assertEquals(Tabs.FUNCTION, page.tab)
        tap(Tabs.ALPHA)
        assertEquals(Tabs.ALPHA, page.tab)
    }

    @Test
    fun `tiles for function keys and scanning while their tabs are on`() {
        start()
        assertEquals(listOf("Funktionstasten", "Scannen", "Ziffernblock"), tiles().take(3))
    }

    @Test
    fun `the rows of an app profile come and go with the field`() {
        keyboard.start(config = """{"configVersion":3,"appProfiles":[{"fields":["none"],"modifierRow":true,"autoCapitalize":false}]}""")
        fun labels() = keyboard.root.keyboard.layout!!.rows.flatMap { it.keys }.mapNotNull { it.label }
        val height = keyboard.root.keyboard.heightRows
        assertFalse("Ctrl" in labels())
        keyboard.focus(InputType.TYPE_NULL)
        assertTrue("Ctrl" in labels())
        assertEquals(height + 1, keyboard.root.keyboard.heightRows)
        keyboard.focus()
        assertFalse("Ctrl" in labels())
        assertEquals(height, keyboard.root.keyboard.heightRows)
    }

    @Test
    fun `no tile for a tab the administrator switched off, but {SHOW} still opens it`() {
        start(""""function":false,"scan":false""")
        val tiles = tiles()
        assertFalse("$tiles", "Funktionstasten" in tiles || "Scannen" in tiles)
        assertTrue("$tiles", "Ziffernblock" in tiles)
        keyboard.press(Key(output = KeyOutput.Macro(Macro.parse("{SHOW:function}"))))
        assertEquals(Tabs.FUNCTION, page.tab)
    }
}
