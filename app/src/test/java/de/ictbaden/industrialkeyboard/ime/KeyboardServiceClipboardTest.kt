package de.ictbaden.industrialkeyboard.ime

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.PersistableBundle
import android.text.InputType
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.ictbaden.industrialkeyboard.config.ConfigStore
import de.ictbaden.industrialkeyboard.config.Tabs
import de.ictbaden.industrialkeyboard.ui.ClipItem
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** What the clipboard panel (📋) shows and how long the history keeps it. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class KeyboardServiceClipboardTest {

    private val keyboard = KeyboardHarness()
    private val clipboard get() = keyboard.app.getSystemService(ClipboardManager::class.java)

    @After
    fun tearDown() = keyboard.close()

    private fun start(history: Boolean = false) = keyboard.start(config = """{"configVersion":3,"typing":{"clipboardHistory":$history}}""")

    /** Opens the panel, or closes and opens it again. */
    private fun panel(): List<String> {
        val items = { ReflectionHelpers.getField<List<ClipItem>>(keyboard.root.clipboardPanel, "items") }
        ReflectionHelpers.callInstanceMethod<Unit>(keyboard.service, "setToolPanel", ReflectionHelpers.ClassParameter.from(String::class.java, null))
        keyboard.root.tabBar.onTab?.invoke(Tabs.TOOL_CLIPBOARD)
        keyboard.idle()
        return items().map { it.text }
    }

    private fun kept(): List<ClipItem> = ReflectionHelpers.getField(ReflectionHelpers.getField(keyboard.service, "clipboard"), "items")

    private fun sensitive(text: String) = ClipData.newPlainText("p", text).apply {
        description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    }

    private fun history(on: Boolean) {
        ConfigStore.get(keyboard.app).update { it.copy(typing = it.typing.copy(clipboardHistory = on)) }
        keyboard.idle()
    }

    @Test
    @Config(sdk = [31, 35])
    fun `a sensitive clip is not read, whatever the Android version`() {
        start(history = true)
        clipboard.setPrimaryClip(ClipData.newPlainText("t", "4711"))
        clipboard.setPrimaryClip(sensitive("geheim"))
        assertEquals(listOf("4711"), panel())
        history(false)
        assertEquals(emptyList<String>(), panel())
        clipboard.setPrimaryClip(ClipData.newPlainText("t", "4712"))
        assertEquals(listOf("4712"), panel())
    }

    @Test
    fun `the file of a copied URI is not opened`() {
        Robolectric.setupContentProvider(Files::class.java, "com.example.files")
        Files.opened = null
        start()
        clipboard.setPrimaryClip(ClipData.newRawUri("f", Uri.parse("content://com.example.files/big.txt")))
        assertEquals(emptyList<String>(), panel())
        assertNull("opened by the keyboard", Files.opened)
        clipboard.setPrimaryClip(ClipData.newIntent("i", Intent("com.example.VIEW")))
        assertEquals(emptyList<String>(), panel())
        // A link is text, also when an app copies it as a URI.
        clipboard.setPrimaryClip(ClipData.newRawUri("l", Uri.parse("https://example.com/a?b=1")))
        assertEquals(listOf("https://example.com/a?b=1"), panel())
    }

    @Test
    fun `switching the history off forgets it, pinned entries too`() {
        start(history = true)
        clipboard.setPrimaryClip(ClipData.newPlainText("t", "4711"))
        clipboard.setPrimaryClip(ClipData.newPlainText("t", "4712"))
        assertEquals(listOf("4712", "4711"), panel())
        keyboard.root.clipboardPanel.onTogglePin?.invoke(kept().last())
        history(false)
        assertEquals(emptyList<ClipItem>(), kept())
        history(true)
        assertEquals("only what is on the clipboard now", listOf("4712"), panel())
    }

    @Test
    fun `other changes of the configuration keep the history`() {
        start(history = true)
        clipboard.setPrimaryClip(ClipData.newPlainText("t", "4711"))
        clipboard.setPrimaryClip(ClipData.newPlainText("t", "4712"))
        ConfigStore.get(keyboard.app).update { it.copy(feedback = it.feedback.copy(sound = !it.feedback.sound)) }
        keyboard.idle()
        assertEquals(listOf("4712", "4711"), panel())
    }

    @Test
    fun `entries go after an hour, also while the keyboard stays closed`() {
        start(history = true)
        clipboard.setPrimaryClip(ClipData.newPlainText("t", "4711"))
        clipboard.setPrimaryClip(ClipData.newPlainText("t", "4712"))
        keyboard.root.clipboardPanel.onTogglePin?.invoke(kept().first())
        keyboard.blur()
        assertEquals(listOf("4712", "4711"), kept().map { it.text })
        keyboard.after(ClipboardHistory.MAX_AGE_MS + 1_000)
        assertEquals(listOf("4712"), kept().map { it.text })
    }

    @Test
    fun `password fields get no clipboard`() {
        start()
        clipboard.setPrimaryClip(ClipData.newPlainText("t", "4711"))
        keyboard.focus(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        assertEquals(emptyList<String>(), panel())
    }

    class Files : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?) = null
        override fun getType(uri: Uri) = "text/plain"
        override fun insert(uri: Uri, values: ContentValues?) = null
        override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
            opened = uri
            return null
        }

        companion object {
            var opened: Uri? = null
        }
    }
}
