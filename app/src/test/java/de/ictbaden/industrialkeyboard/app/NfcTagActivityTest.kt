package de.ictbaden.industrialkeyboard.app

import android.content.Intent
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Bundle
import android.os.Parcelable
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.ictbaden.industrialkeyboard.api.withUnknownExtra
import de.ictbaden.industrialkeyboard.ime.KeyboardHarness
import de.ictbaden.industrialkeyboard.ime.ScanInputPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** NFC tags on their way into the field; the activity is exported, so any app can start it. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class NfcTagActivityTest {

    private val keyboard = KeyboardHarness()

    @After
    fun tearDown() = keyboard.close()

    /** As Android 15 makes it. */
    private val tag: Tag by lazy {
        ReflectionHelpers.callStaticMethod(
            Tag::class.java, "createMockTag",
            ClassParameter.from(ByteArray::class.java, byteArrayOf(0x04, 0x5A)),
            ClassParameter.from(IntArray::class.java, IntArray(0)),
            ClassParameter.from(Array<Bundle>::class.java, emptyArray<Bundle>()),
            ClassParameter.from(Long::class.javaPrimitiveType, 0L),
        )
    }

    private fun intent(text: String) = Intent(keyboard.app, NfcTagActivity::class.java).setAction(NfcAdapter.ACTION_NDEF_DISCOVERED)
        .putExtra(NfcAdapter.EXTRA_NDEF_MESSAGES, arrayOf<Parcelable>(NdefMessage(NdefRecord.createTextRecord("en", text))))

    private fun read(intent: Intent) {
        Robolectric.buildActivity(NfcTagActivity::class.java, intent).create()
        keyboard.idle()
    }

    private fun start() = keyboard.start(config = """{"configVersion":3,"scanner":{"input":{"suffix":"none"}}}""")

    @Test
    fun `the text of a tag is typed`() {
        start()
        read(intent("Regal 12").putExtra(NfcAdapter.EXTRA_TAG, tag))
        assertEquals("Regal 12", keyboard.text)
    }

    @Test
    fun `nothing is typed without a tag`() {
        start()
        read(intent("Regal 12"))
        assertEquals("", keyboard.text)
    }

    @Test
    fun `nothing is typed that is longer than any tag`() {
        start()
        read(intent("x".repeat(ScanInputPolicy.MAX_LENGTH + 1)).putExtra(NfcAdapter.EXTRA_TAG, tag))
        assertEquals("", keyboard.text)
        val longest = "x".repeat(ScanInputPolicy.MAX_LENGTH)
        read(intent(longest).putExtra(NfcAdapter.EXTRA_TAG, tag))
        assertEquals(longest, keyboard.text)
    }

    @Test
    @Config(sdk = [31])
    fun `an extra of an unknown class does not end the keyboard`() {
        start()
        read(intent("Regal 12").withUnknownExtra())
        assertEquals("", keyboard.text)
    }
}
