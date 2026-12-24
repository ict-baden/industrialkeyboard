package de.ictbaden.industrialkeyboard.app

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.ictbaden.industrialkeyboard.R
import de.ictbaden.industrialkeyboard.config.ConfigStore
import de.ictbaden.industrialkeyboard.config.PasswordGuard
import de.ictbaden.industrialkeyboard.config.PasswordHasher
import de.ictbaden.industrialkeyboard.config.fillStorage
import de.ictbaden.industrialkeyboard.ime.KeyboardHarness
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.shadows.ShadowToast
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

/** The admin password opens the settings for one visit ([SettingsLock]). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "de")
class SettingsLockTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var controller: ActivityController<SettingsActivity>
    private val settings get() = controller.get()

    @Before
    fun setUp() {
        ConfigStore.reset()
        PasswordGuard.reset()
        ShadowDialog.reset()
        ShadowToast.reset()
    }

    @After
    fun tearDown() {
        if (::controller.isInitialized && !settings.isDestroyed) controller.destroy()
        ShadowDialog.reset()
        ConfigStore.reset()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun after(minutes: Long) = ShadowSystemClock.advanceBy(Duration.ofMinutes(minutes))
    private fun protect() = ConfigStore.get(app).update { it.copy(adminPasswordHash = PasswordHasher.hash("secret")) }

    private val visible get() = ReflectionHelpers.getField<View>(settings, "content").visibility == View.VISIBLE

    /** The dialog in front, if there is one. */
    private val dialog get() = (ShadowDialog.getLatestDialog() as? AlertDialog)?.takeIf { it.isShowing }

    private fun views(view: View): List<View> = listOf(view) + ((view as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { views(g.getChildAt(it)) } }).orEmpty()

    private fun assertLocked() {
        assertFalse("settings hidden", visible)
        val title = app.getString(R.string.settings_protected)
        assertTrue("password asked", views(dialog!!.window!!.decorView).any { (it as? TextView)?.text?.toString() == title })
    }

    private fun assertOpen() {
        assertTrue("settings visible", visible)
        assertNull("no dialog", dialog)
    }

    private fun unlock() {
        val dialog = dialog!!
        views(dialog.window!!.decorView).filterIsInstance<EditText>().single().setText("secret")
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
    }

    /** Opens the settings and enters the password. */
    private fun open() {
        protect()
        controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        assertLocked()
        unlock()
        assertOpen()
    }

    /** Home, another app, screen off. */
    private fun leave() {
        controller.pause().stop()
    }

    private fun comeBack() {
        controller.restart().start()
    }

    private fun resume() {
        controller.resume()
        idle()
    }

    private fun tap(title: Int) {
        val label = views(settings.window.decorView).first { (it as? TextView)?.text?.toString() == app.getString(title) }
        generateSequence(label) { it.parent as? View }.first { it.isClickable }.performClick()
        idle()
    }

    /** A screen opened from the settings: what it was started with. */
    private fun started() = assertNotNull(shadowOf(settings).peekNextStartedActivityForResult())

    private fun result(code: Int, data: Intent? = null) = shadowOf(settings).receiveResult(shadowOf(settings).nextStartedActivityForResult.intent, code, data)

    @Test
    fun `leaving the settings locks them`() {
        open()
        leave()
        comeBack()
        resume()
        assertLocked()
        // Left and opened again without the password: still one dialog, and it still works.
        val asked = dialog
        leave()
        comeBack()
        resume()
        assertEquals(asked, dialog)
        unlock()
        assertOpen()
    }

    @Test
    fun `cancelling closes the settings`() {
        open()
        leave()
        comeBack()
        resume()
        dialog!!.cancel()
        idle()
        assertTrue(settings.isFinishing)
    }

    @Test
    fun `a rotation asks nothing, a process that ended does`() {
        open()
        val before = settings
        controller.recreate()
        idle()
        assertNotSame(before, settings)
        assertOpen()

        leave()
        val state = Bundle()
        controller.saveInstanceState(state).destroy()
        controller = Robolectric.buildActivity(SettingsActivity::class.java).setup(state)
        idle()
        assertLocked()
    }

    @Test
    fun `a locked screen stays locked after a rotation`() {
        protect()
        controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        controller.recreate()
        idle()
        assertLocked()
    }

    @Test
    fun `without a password nothing is asked`() {
        controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        leave()
        comeBack()
        resume()
        assertOpen()
    }

    @Test
    fun `whoever sets the password is asked for it after leaving, not before`() {
        controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        tap(R.string.admin_password)
        val dialog = dialog!!
        views(dialog.window!!.decorView).filterIsInstance<EditText>().forEach { it.setText("secret") }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        assertTrue(PasswordHasher.verify("secret", ConfigStore.get(app).config.adminPasswordHash))
        controller.recreate()
        idle()
        assertOpen()
        leave()
        comeBack()
        resume()
        assertLocked()
    }

    @Test
    fun `a file picker keeps the settings open for five minutes`() {
        open()
        tap(R.string.import_file)
        started()
        leave()
        after(minutes = 4)
        comeBack()
        result(Activity.RESULT_CANCELED)
        resume()
        assertOpen()
        // Only for the picker: the next time they lock.
        leave()
        comeBack()
        resume()
        assertLocked()
    }

    @Test
    fun `what a picker brings back after six minutes waits for the password`() {
        val uri = Uri.parse("content://com.example/config.json")
        shadowOf(app.contentResolver).registerInputStream(uri, """{"language":"fr"}""".byteInputStream())
        open()
        tap(R.string.import_file)
        leave()
        after(minutes = 6)
        comeBack()
        result(Activity.RESULT_OK, Intent().setData(uri))
        resume()
        assertLocked()
        unlock()
        assertTrue(visible)
        // Only now the question whether to replace the configuration.
        dialog!!.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        assertEquals("fr", ConfigStore.get(app).config.language)
    }

    @Test
    fun `the picker also keeps them open when Android ends the process meanwhile`() {
        open()
        tap(R.string.import_file)
        leave()
        val state = Bundle()
        controller.saveInstanceState(state).destroy()
        after(minutes = 2)
        controller = Robolectric.buildActivity(SettingsActivity::class.java).setup(state)
        idle()
        assertOpen()
        controller.destroy()
        after(minutes = 4)
        controller = Robolectric.buildActivity(SettingsActivity::class.java).setup(state)
        idle()
        assertLocked()
    }

    @Test
    fun `an own screen keeps the settings open until it is left with the app`() {
        open()
        tap(R.string.snippets_org)
        leave()
        after(minutes = 30)
        comeBack()
        result(Activity.RESULT_CANCELED)
        resume()
        assertOpen()

        tap(R.string.snippets_org)
        leave()
        comeBack()
        result(SettingsLock.RESULT_LEFT)
        resume()
        assertLocked()
    }

    /** Stops [screen] as Home does; whether it closed and locked the settings. */
    private fun leaves(screen: ActivityController<out Activity>): Boolean {
        screen.pause().stop()
        val left = shadowOf(screen.get()).resultCode == SettingsLock.RESULT_LEFT
        assertEquals(left, screen.get().isFinishing)
        screen.destroy()
        return left
    }

    private fun snippets(admin: Boolean) = Robolectric.buildActivity(SnippetsActivity::class.java, SnippetsActivity.intent(app, admin)).setup()

    @Test
    fun `screens behind the password close when they are left`() {
        assertFalse("no password", leaves(snippets(admin = true)))
        assertFalse("no password", leaves(Robolectric.buildActivity(PersonalDictionaryActivity::class.java).setup()))
        protect()
        assertTrue(leaves(snippets(admin = true)))
        assertFalse("own snippets need no password", leaves(snippets(admin = false)))
        assertTrue(leaves(Robolectric.buildActivity(PersonalDictionaryActivity::class.java).setup()))
        // Closed by the user: that is no leaving.
        val closed = snippets(admin = true)
        closed.get().finish()
        closed.pause().stop()
        assertEquals(Activity.RESULT_CANCELED, shadowOf(closed.get()).resultCode)
    }

    @Test
    @Config(application = KeyboardHarness.NoCameraApp::class)
    fun `the barcode import closes when it is left, but not for the question about the camera`() {
        protect()
        assertFalse(leaves(Robolectric.buildActivity(ConfigScanActivity::class.java).setup()))
        shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
        assertTrue(leaves(Robolectric.buildActivity(ConfigScanActivity::class.java).setup()))
    }

    @Test
    fun `without free storage the settings say so and show what is in use`() {
        controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val sound = ConfigStore.get(app).config.feedback.sound
        val full = fillStorage(app.filesDir)
        tap(R.string.sound)
        assertEquals(sound, ConfigStore.get(app).config.feedback.sound)
        assertTrue(ShadowToast.getTextOfLatestToast().orEmpty(), ShadowToast.getTextOfLatestToast().orEmpty().contains(ErrorCodes.CONFIG_NOT_SAVED))
        full.deleteRecursively()
    }
}
