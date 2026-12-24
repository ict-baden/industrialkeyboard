package de.ictbaden.industrialkeyboard.ime

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.ictbaden.industrialkeyboard.api.ApiReceiver
import de.ictbaden.industrialkeyboard.api.KeyboardApi
import de.ictbaden.industrialkeyboard.api.withUnknownExtra
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Broadcasts the running keyboard receives; any app can send them. Up to Android 12 one bad extra spoils them all. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [31])
class KeyboardServiceIntentsTest {

    private val keyboard = KeyboardHarness()

    @Before
    fun setUp() = keyboard.start(config = """{"configVersion":3,"scanner":{"input":{"enabled":true,"action":"$SCAN","extra":"code","suffix":"none"}}}""")

    @After
    fun tearDown() = keyboard.close()

    private fun receive(intent: Intent) {
        // The one of the keyboard, not the one in the manifest.
        val receivers = shadowOf(keyboard.app).registeredReceivers.filter { it.intentFilter.hasAction(intent.action) && it.broadcastReceiver !is ApiReceiver }
        receivers.single().broadcastReceiver.onReceive(keyboard.app, intent)
        keyboard.idle()
    }

    @Test
    fun `a scan with an extra of an unknown class does not end the keyboard`() {
        receive(Intent(SCAN).putExtra("code", "4711").withUnknownExtra())
        receive(Intent(SCAN).putExtra("code", "4712"))
        assertEquals("4712", keyboard.text.takeLast(4))
    }

    @Test
    fun `a tab request with an extra of an unknown class does not end the keyboard`() {
        receive(Intent(KeyboardApi.ACTION_SHOW_TAB).putExtra(KeyboardApi.EXTRA_TAB, "numeric").withUnknownExtra())
    }

    private companion object {
        const val SCAN = "com.example.SCAN"
    }
}
