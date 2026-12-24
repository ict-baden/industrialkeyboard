package de.ictbaden.industrialkeyboard.api

import android.app.Application
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BadParcelableException
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.ictbaden.industrialkeyboard.config.ConfigStore
import de.ictbaden.industrialkeyboard.config.KeyboardConfig
import de.ictbaden.industrialkeyboard.config.PasswordGuard
import de.ictbaden.industrialkeyboard.config.PasswordHasher
import de.ictbaden.industrialkeyboard.config.Provisioning
import de.ictbaden.industrialkeyboard.config.fillStorage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class ApiReceiverTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val store get() = ConfigStore.get(context)

    @Before
    fun setUp() {
        ConfigStore.reset()
        PasswordGuard.reset()
        File(context.filesDir, "config.json").delete()
    }

    @Test
    fun `refuses a foreign configuration on an unmanaged device without password`() {
        send()
        assertEquals("auto", store.config.language)
        assertTrue(Provisioning.lastError(context).orEmpty().contains("not managed"))
    }

    @Test
    fun `accepts the broadcast on a device with a device owner`() {
        val owner = ComponentName("com.example.mdm", "com.example.mdm.Admin")
        val dpm = shadowOf(context.getSystemService(DevicePolicyManager::class.java))
        dpm.setActiveAdmin(owner)
        dpm.setDeviceOwner(owner)
        send()
        assertEquals("fr", store.config.language)
    }

    @Test
    fun `accepts the broadcast with the admin password only`() {
        store.import(KeyboardConfig(adminPasswordHash = PasswordHasher.hash("secret")))
        send()
        send(password = "wrong")
        assertEquals("auto", store.config.language)
        send(password = "secret")
        assertEquals("fr", store.config.language)
    }

    @Test
    fun `wrong passwords lock the broadcast but not the settings`() {
        store.import(KeyboardConfig(adminPasswordHash = PasswordHasher.hash("secret")))
        repeat(PasswordGuard.MAX_FAILURES) { send(password = "guess$it") }
        send(password = "secret")
        assertEquals("auto", store.config.language)
        assertTrue(Provisioning.lastError(context).orEmpty().contains("Locked"))
        assertEquals(PasswordGuard.Result.OK, PasswordGuard.settings(context).check("secret", store.config.adminPasswordHash))
    }

    @Test
    fun `errors do not leak the password`() {
        store.import(KeyboardConfig(adminPasswordHash = PasswordHasher.hash("secret")))
        val intent = Intent(KeyboardApi.ACTION_INSTALL_CONFIG)
            .putExtra(KeyboardApi.EXTRA_CONFIG, """{"adminPassword":"new-secret-42", "language": }""")
            .putExtra(KeyboardApi.EXTRA_PASSWORD, "secret")
        ApiReceiver().onReceive(context, intent)
        val error = Provisioning.lastError(context).orEmpty()
        assertTrue(error, error.contains("Invalid JSON") && !error.contains("new-secret-42"))
    }

    @Test
    fun `without free storage the sender is not told that it worked`() {
        store.import(KeyboardConfig(adminPasswordHash = PasswordHasher.hash("secret")))
        val full = fillStorage(context.filesDir)
        val results = mutableListOf<Int>()
        val end = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                results += resultCode
            }
        }
        val app = context as Application
        app.registerReceiver(ApiReceiver(), IntentFilter(KeyboardApi.ACTION_INSTALL_CONFIG), Context.RECEIVER_EXPORTED)
        fun install() {
            val intent = Intent(KeyboardApi.ACTION_INSTALL_CONFIG).putExtra(KeyboardApi.EXTRA_CONFIG, """{"language":"fr"}""").putExtra(KeyboardApi.EXTRA_PASSWORD, "secret")
            app.sendOrderedBroadcast(intent, null, end, null, 0, null, null)
            shadowOf(Looper.getMainLooper()).idle()
        }
        install()
        assertEquals("auto", store.config.language)
        assertTrue(Provisioning.lastError(context).orEmpty(), Provisioning.lastError(context).orEmpty().startsWith("Broadcast: IK-0112"))
        assertTrue(full.deleteRecursively())
        install()
        assertEquals("fr", store.config.language)
        assertEquals(listOf(KeyboardApi.RESULT_INVALID, KeyboardApi.RESULT_OK), results)
        assertNull(Provisioning.lastError(context))
    }

    @Test
    @Config(sdk = [31])
    fun `an extra of an unknown class does not end the keyboard`() {
        val tab = Intent(KeyboardApi.ACTION_SHOW_TAB).putExtra(KeyboardApi.EXTRA_TAB, "numeric").withUnknownExtra()
        assertThrows("the intent is as bad as it should be", BadParcelableException::class.java) { Intent(tab).getStringExtra(KeyboardApi.EXTRA_TAB) }
        ApiReceiver().onReceive(context, tab)

        store.import(KeyboardConfig(adminPasswordHash = PasswordHasher.hash("secret")))
        ApiReceiver().onReceive(
            context,
            Intent(KeyboardApi.ACTION_INSTALL_CONFIG).putExtra(KeyboardApi.EXTRA_CONFIG, """{"language":"fr"}""").withUnknownExtra(),
        )
        assertEquals("auto", store.config.language)
    }

    private fun send(password: String? = null) {
        val intent = Intent(KeyboardApi.ACTION_INSTALL_CONFIG).putExtra(KeyboardApi.EXTRA_CONFIG, """{"language":"fr"}""")
        password?.let { intent.putExtra(KeyboardApi.EXTRA_PASSWORD, it) }
        ApiReceiver().onReceive(context, intent)
    }
}
