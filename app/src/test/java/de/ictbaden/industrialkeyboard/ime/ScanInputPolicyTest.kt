package de.ictbaden.industrialkeyboard.ime

import android.text.InputType
import de.ictbaden.industrialkeyboard.config.ScanInputSettings
import de.ictbaden.industrialkeyboard.scanner.ScanRejection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ScanInputPolicyTest {

    private val on = ScanInputSettings(enabled = true)
    private val text = InputType.TYPE_CLASS_TEXT

    private fun refusal(
        settings: ScanInputSettings = on,
        sender: String? = null,
        shown: Boolean = true,
        inputType: Int = text,
        data: String? = "4006381333931",
        sdk: Int = 35,
    ) = ScanInputPolicy.refusal(settings, sender, shown, inputType, data, sdk)

    @Test
    fun `types into a visible text field`() {
        assertNull(refusal())
        assertNull(refusal(inputType = InputType.TYPE_CLASS_NUMBER))
        assertNull(refusal(inputType = text or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS))
    }

    @Test
    fun `refuses when off, hidden or empty`() {
        assertNotNull(refusal(settings = ScanInputSettings()))
        assertNotNull(refusal(shown = false))
        assertNotNull(refusal(data = null))
        assertNotNull(refusal(data = ""))
        assertNotNull(refusal(data = "1".repeat(ScanInputPolicy.MAX_LENGTH + 1)))
    }

    @Test
    fun `never into password or raw fields`() {
        assertNotNull(refusal(inputType = text or InputType.TYPE_TEXT_VARIATION_PASSWORD))
        assertNotNull(refusal(inputType = text or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
        // Also "show password"; fields that only want no suggestions should use TYPE_TEXT_FLAG_NO_SUGGESTIONS.
        assertNotNull(refusal(inputType = text or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD))
        assertNotNull(refusal(inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD))
        assertNotNull(refusal(inputType = InputType.TYPE_NULL))
    }

    @Test
    fun `the user hears of scans the field refuses, not of what other apps send`() {
        val password = text or InputType.TYPE_TEXT_VARIATION_PASSWORD
        assertEquals(ScanRejection.PASSWORD_FIELD, refusal(inputType = password)?.rejection)
        assertEquals(ScanRejection.NO_TEXT_FIELD, refusal(inputType = InputType.TYPE_NULL)?.rejection)
        assertEquals(ScanRejection.TOO_LONG, refusal(data = "1".repeat(ScanInputPolicy.MAX_LENGTH + 1))?.rejection)
        val listed = on.copy(allowedPackages = listOf("com.symbol.datawedge"))
        val silent = listOf(
            refusal(settings = ScanInputSettings(), inputType = password),
            refusal(shown = false, inputType = password),
            refusal(settings = listed, sender = "com.example.evil", inputType = password),
            refusal(settings = listed, sender = "com.symbol.datawedge", inputType = password, sdk = 33),
            refusal(inputType = password, data = null),
        )
        silent.forEach {
            assertNotNull(it)
            assertNull(it!!.log, it.rejection)
        }
    }

    @Test
    fun `allowed packages fail closed`() {
        val listed = on.copy(allowedPackages = listOf("com.symbol.datawedge"))
        assertNull(refusal(settings = listed, sender = "com.symbol.datawedge", sdk = 34))
        assertNotNull(refusal(settings = listed, sender = "com.example.evil", sdk = 34))
        assertNotNull(refusal(settings = listed, sender = null, sdk = 34))
        assertNotNull(refusal(settings = listed, sender = "com.symbol.datawedge", sdk = 33))
    }
}
