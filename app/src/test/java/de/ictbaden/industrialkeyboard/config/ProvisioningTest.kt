package de.ictbaden.industrialkeyboard.config

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.RestrictionsManager
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowRestrictionsManager
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class ProvisioningTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val store get() = ConfigStore.get(context)
    private val appFile get() = File(context.getExternalFilesDir(null), Provisioning.CONFIG_FILE_NAME)

    @Before
    fun setUp() {
        ConfigStore.reset()
        PasswordGuard.reset()
        File(context.filesDir, "config.json").delete()
        QuickToggleStore.reset()
        context.getSharedPreferences(QuickToggleStore.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun write(json: String, time: Long) {
        appFile.writeText(json)
        appFile.setLastModified(time)
    }

    @Test
    fun `app folder file without password is applied while none is set`() {
        write("""{"language":"fr"}""", 1_000_000)
        Provisioning.applyAll(context)
        assertEquals("fr", store.config.language)
    }

    @Test
    fun `app folder file needs the current password once one is set`() {
        store.import(KeyboardConfig(adminPasswordHash = PasswordHasher.hash("secret")))
        write("""{"language":"fr","adminPassword":"mine-now"}""", 1_000_000)
        Provisioning.applyAll(context)
        assertEquals("auto", store.config.language)
        assertTrue(PasswordHasher.verify("secret", store.config.adminPasswordHash))
        assertTrue(Provisioning.lastError(context).orEmpty().contains("password"))
        assertTrue("a refused file with a password is deleted too", !appFile.exists())

        write("""{"password":"secret","language":"fr"}""", 2_000_000)
        Provisioning.applyAll(context)
        assertEquals("fr", store.config.language)
        assertTrue(PasswordHasher.verify("secret", store.config.adminPasswordHash))
    }

    private fun manage() {
        val owner = ComponentName("com.example.mdm", "com.example.mdm.Admin")
        val dpm = shadowOf(context.getSystemService(DevicePolicyManager::class.java))
        dpm.setActiveAdmin(owner)
        dpm.setDeviceOwner(owner)
    }

    @Test
    fun `app folder file on a managed device needs the current password once one is set`() {
        store.import(KeyboardConfig(adminPasswordHash = PasswordHasher.hash("secret")))
        manage()
        write("""{"language":"de","adminPassword":"mine-now"}""", 1_000_000)
        Provisioning.applyAll(context)
        assertEquals("auto", store.config.language)
        assertTrue(PasswordHasher.verify("secret", store.config.adminPasswordHash))

        write("""{"password":"secret","language":"de"}""", 2_000_000)
        Provisioning.applyAll(context)
        assertEquals("de", store.config.language)
    }

    @Test
    @Config(sdk = [29])
    fun `app folder on a managed device before Android 11 is like the broadcast`() {
        manage()
        write("""{"language":"de"}""", 1_000_000)
        Provisioning.applyAll(context)
        assertEquals("de", store.config.language)

        store.update { it.copy(adminPasswordHash = PasswordHasher.hash("secret")) }
        write("""{"language":"fr"}""", 2_000_000)
        Provisioning.applyAll(context)
        assertEquals("de", store.config.language)
        assertTrue(Provisioning.lastError(context).orEmpty().contains("password"))
    }

    /** Managed configuration with string and boolean keys, as an EMM sends them (bool keys are real booleans). */
    private fun restrict(vararg values: Pair<String, Any>) {
        val bundle = Bundle().apply {
            values.forEach { (k, v) ->
                when (v) {
                    is String -> putString(k, v)
                    is Boolean -> putBoolean(k, v)
                    else -> error("unsupported restriction type for $k: ${v::class.simpleName}")
                }
            }
        }
        Shadow.extract<ShadowRestrictionsManager>(context.getSystemService(RestrictionsManager::class.java)).setApplicationRestrictions(bundle)
    }

    @Test
    fun `managed boolean options`() {
        restrict("clipboard_history" to true, "next_word" to false, "theme" to "dark")
        Provisioning.applyAll(context)
        assertTrue(store.config.typing.clipboardHistory)
        assertFalse(store.config.typing.nextWord)
        assertEquals(ThemeMode.DARK, store.config.appearance.theme)
        // A key that is not sent keeps the current value.
        assertTrue(store.config.typing.autocorrect)
    }

    @Test
    fun `managed feedback for rejected scans`() {
        restrict("scan_reject_feedback" to true)
        Provisioning.applyAll(context)
        assertTrue(ConfigStore.get(context).config.scanner.data.rejectFeedback)
        restrict("scan_reject_feedback" to false)
        Provisioning.applyAll(context)
        assertFalse(ConfigStore.get(context).config.scanner.data.rejectFeedback)
    }

    @Test
    fun `managed scan options`() {
        restrict("scan_prefix" to "{TAB}", "scan_suffix" to "{ENTER}{ENTER}", "camera_aim" to "center", "camera_symbologies" to "ean13, QR")
        Provisioning.applyAll(context)
        val scanner = store.config.scanner
        assertEquals("{TAB}", scanner.data.prefix)
        assertEquals("{ENTER}{ENTER}", scanner.data.suffix)
        assertEquals(AimMode.CENTER, scanner.camera.aim)
        assertEquals(setOf(Symbology.EAN13, Symbology.QR), scanner.camera.symbologies)
    }

    @Test
    fun `a file of several megabytes is refused once, not read at every start`() {
        write("""{"language":"fr"}""" + " ".repeat(2_000_000), 1_000_000)
        Provisioning.applyAll(context)
        assertEquals("auto", store.config.language)
        assertEquals("${appFile.path}: The file is larger than 1 MB", Provisioning.lastError(context))
        // Marked as done: the error comes back only with another file.
        context.getSharedPreferences("provisioning", Context.MODE_PRIVATE).edit().remove("last_error:${appFile.path}").commit()
        Provisioning.applyAll(context)
        assertNull(Provisioning.lastError(context))
        assertFalse(Provisioning.scanInputRequested(context))
    }

    @Test
    fun `an error stays until its own source is corrected`() {
        restrict("config_json" to """{"layout":{"alphabet":"qwerz"}}""")
        write("""{"language":"fr"}""", 1_000_000)
        Provisioning.applyAll(context)
        assertEquals("fr", store.config.language)
        val error = Provisioning.lastError(context).orEmpty()
        assertTrue(error, error.startsWith("Managed configuration: layout.alphabet"))

        // A second source with an error: both are shown.
        write("""{"language":"xx"}""", 2_000_000)
        Provisioning.applyAll(context)
        assertEquals(setOf(appFile.path, "Managed configuration"), Provisioning.lastError(context).orEmpty().lines().map { it.substringBefore(": ") }.toSet())

        write("""{"language":"fr"}""", 3_000_000)
        Provisioning.applyAll(context)
        assertEquals(error, Provisioning.lastError(context))
        restrict("config_json" to """{"language":"de"}""")
        Provisioning.applyAll(context)
        assertEquals("de", store.config.language)
        assertNull(Provisioning.lastError(context))
    }

    @Test
    fun `errors of the past go with the next configuration that is applied`() {
        // A broadcast that was refused, and the error of a file that was removed instead of corrected.
        Provisioning.report(context, "Broadcast", "Admin password missing or wrong")
        write("""{"language":"xx"}""", 1_000_000)
        Provisioning.applyAll(context)
        assertEquals(2, Provisioning.lastError(context).orEmpty().lines().size)
        assertTrue(appFile.delete())
        restrict("language" to "de")
        Provisioning.applyAll(context)
        assertNull(Provisioning.lastError(context))
    }

    @Test
    fun `an error stored by 2·3 is kept and belongs to its source`() {
        val prefs = context.getSharedPreferences("provisioning", Context.MODE_PRIVATE)
        prefs.edit().putString("last_error", "Managed configuration: layout.alphabet: unknown value").commit()
        assertEquals("Managed configuration: layout.alphabet: unknown value", Provisioning.lastError(context))
        assertFalse(prefs.contains("last_error"))
        prefs.edit().putString("last_error", "Broadcast: an old one").commit()
        Provisioning.report(context, "Broadcast", "a new one")
        assertEquals(listOf("Broadcast: a new one", "Managed configuration: layout.alphabet: unknown value"), Provisioning.lastError(context).orEmpty().lines())
        restrict("language" to "de")
        Provisioning.applyAll(context)
        assertNull(Provisioning.lastError(context))
    }

    @Test
    fun `without free storage every source is tried again, and a file with a password stays`() {
        val full = fillStorage(context.filesDir)
        restrict("theme" to "dark")
        write("""{"language":"fr","adminPassword":"new"}""", 1_000_000)
        Provisioning.applyAll(context)
        assertEquals(KeyboardConfig(), store.config)
        val lines = Provisioning.lastError(context).orEmpty().lines()
        assertEquals(lines.toString(), 2, lines.size)
        lines.forEach { assertTrue(it, it.contains("IK-0112")) }
        assertTrue(appFile.exists())
        val prefs = context.getSharedPreferences("provisioning", Context.MODE_PRIVATE)
        assertFalse("not marked as done", prefs.contains("managed") || prefs.contains("file:${appFile.path}"))

        assertTrue(full.deleteRecursively())
        Provisioning.applyAll(context)
        assertTrue(prefs.contains("managed"))
        assertEquals("fr", store.config.language)
        assertTrue(PasswordHasher.verify("new", store.config.adminPasswordHash))
        assertNull(Provisioning.lastError(context))
        assertFalse("deleted once it is applied", appFile.exists())
    }

    @Test
    fun `an invalid managed macro is not repeated in the error`() {
        restrict("scan_prefix" to "Pw{2026!x")
        Provisioning.applyAll(context)
        assertEquals("Managed configuration: scan_prefix: missing } at character 3", Provisioning.lastError(context))
    }

    @Test
    fun `managed ocr and nfc options`() {
        restrict("ocr_mode" to "pattern", "ocr_pattern" to "[A-Z]{2}\\d{6}", "nfc_read" to "uid")
        Provisioning.applyAll(context)
        val scanner = store.config.scanner
        assertEquals(OcrMode.PATTERN, scanner.ocr.mode)
        assertEquals("[A-Z]{2}\\d{6}", scanner.ocr.pattern)
        assertEquals(NfcRead.UID, scanner.nfc.read)
    }

    @Test
    fun `ocr pattern mode without a pattern is reported`() {
        restrict("ocr_mode" to "pattern")
        Provisioning.applyAll(context)
        assertTrue(Provisioning.lastError(context).orEmpty().contains("ocr_pattern"))
        assertEquals(OcrMode.PICK, store.config.scanner.ocr.mode)
    }

    @Test
    fun `invalid managed scan options are reported`() {
        restrict("camera_symbologies" to "ean13,ean-14")
        Provisioning.applyAll(context)
        assertTrue(Provisioning.lastError(context).orEmpty().contains("ean-14"))
        assertTrue(store.config.scanner.camera.symbologies.isEmpty())
    }

    @Test
    fun `compressed configuration in the app folder`() {
        val json = ConfigJson.write(KeyboardConfig(language = "es", customLayouts = (1..8).map { n -> CustomLayout("l$n", "L$n", listOf((1..10).map { CustomKey("K$it of $n", "{F$it}") })) }))
        val encoded = ConfigCodec.encode(json)
        assertTrue(encoded.startsWith(ConfigCodec.PREFIX))
        write(encoded, 2_000_000)
        Provisioning.applyAll(context)
        assertEquals("es", store.config.language)
        assertEquals(8, store.config.customLayouts.size)
    }

    @Test
    fun `the managed admin password ends an unreadable configuration`() {
        assertTrue(File(context.filesDir, "config.json").mkdir())
        assertTrue(store.unreadable)
        restrict("config_json" to """{"language":"de"}""", "admin_password" to "secret")
        Provisioning.applyAll(context)
        assertFalse(store.unreadable)
        assertEquals("de", store.config.language)
        assertTrue(PasswordHasher.verify("secret", store.config.adminPasswordHash))
        ConfigStore.reset()
        assertEquals("de", store.config.language)
    }

    @Test
    fun `sources are applied again while the configuration is unreadable`() {
        val stored = File(context.filesDir, "config.json")
        assertTrue(stored.mkdir())
        restrict("config_json" to """{"language":"de"}""")
        Provisioning.applyAll(context)
        assertEquals("de", store.config.language)
        assertTrue("only in memory", stored.isDirectory)

        // Readable again (e.g. after a restart): the managed configuration is not marked as done.
        assertTrue(stored.delete())
        ConfigStore.reset()
        Provisioning.applyAll(context)
        assertEquals("de", store.config.language)
        assertTrue(stored.isFile)
    }

    @Test
    fun `an unchanged file is read once`() {
        store.import(KeyboardConfig(adminPasswordHash = PasswordHasher.hash("secret")))
        write("""{"password":"wrong","language":"fr"}""", 1_000_000)
        // Every focus change checks the sources; a wrong password must not count each time.
        repeat(PasswordGuard.MAX_FAILURES + 1) { Provisioning.applyAll(context) }
        write("""{"password":"secret","language":"fr"}""", 2_000_000)
        Provisioning.applyAll(context)
        assertEquals("fr", store.config.language)
    }

    @Test
    fun `rejected json does not leak the password`() {
        write("""{"adminPassword":"geheim123", "language": }""", 1_000_000)
        Provisioning.applyAll(context)
        val error = Provisioning.lastError(context).orEmpty()
        assertTrue(error, error.contains("Invalid JSON") && !error.contains("geheim123"))
        assertTrue(!appFile.exists())
    }

    @Test
    fun `a file with a password is deleted after use`() {
        store.import(KeyboardConfig(adminPasswordHash = PasswordHasher.hash("secret")))
        write("""{"password":"secret","language":"fr"}""", 1_000_000)
        Provisioning.applyAll(context)
        assertEquals("fr", store.config.language)
        assertTrue(!appFile.exists())
    }

    @Test
    @Config(sdk = [29])
    fun `app folder is refused before Android 11 on unmanaged devices`() {
        write("""{"language":"fr"}""", 1_000_000)
        Provisioning.applyAll(context)
        assertEquals("auto", store.config.language)
        assertTrue(Provisioning.lastError(context).orEmpty().contains("Android 11"))
    }

    @Test
    fun `a file arriving during the lock is applied after it`() {
        val hash = PasswordHasher.hash("secret")
        store.import(KeyboardConfig(adminPasswordHash = hash))
        val now = System.currentTimeMillis()
        repeat(PasswordGuard.MAX_FAILURES) { PasswordGuard.remote(context).check("guess$it", hash) }
        write("""{"password":"secret","language":"fr"}""", 1_000_000)
        Provisioning.applyAll(context)
        assertEquals("auto", store.config.language)
        assertTrue("kept during the lock", appFile.exists())
        // Unlock by moving the lock end into the past.
        context.getSharedPreferences("password_guard_remote", Context.MODE_PRIVATE).edit().putLong("locked_until", now - 1).commit()
        Provisioning.applyAll(context)
        assertEquals("fr", store.config.language)
    }

    @Test
    fun `migration switches scan input off unless a source asks for it`() {
        store.update { it.copy(language = "de", scanner = it.scanner.copy(input = it.scanner.input.copy(enabled = true))) }
        Migrations.run(context)
        assertEquals(false, store.config.scanner.input.enabled)
        // Nothing else changes.
        assertEquals("de", store.config.language)
        // Only once.
        store.update { it.copy(scanner = it.scanner.copy(input = it.scanner.input.copy(enabled = true))) }
        Migrations.run(context)
        assertEquals(true, store.config.scanner.input.enabled)
    }

    @Test
    fun `migration keeps scan input where a file switches it on`() {
        store.update { it.copy(scanner = it.scanner.copy(input = it.scanner.input.copy(enabled = true))) }
        write("""{"scanner":{"input":{"enabled":true}}}""", 1_000_000)
        Migrations.run(context)
        assertEquals(true, store.config.scanner.input.enabled)
    }

    @Test
    fun `managed quick toggles`() {
        restrict("quick_toggles" to "glove, sound")
        Provisioning.applyAll(context)
        assertEquals(setOf(QuickToggle.GLOVE, QuickToggle.SOUND), store.config.quickToggles.allowed)

        restrict("quick_toggles" to "none")
        Provisioning.applyAll(context)
        assertTrue(store.config.quickToggles.allowed.isEmpty())

        // Empty: unchanged.
        restrict("quick_toggles" to "", "theme" to "dark")
        Provisioning.applyAll(context)
        assertTrue(store.config.quickToggles.allowed.isEmpty())

        restrict("quick_toggles" to "Scanner,contrast")
        Provisioning.applyAll(context)
        assertEquals(setOf(QuickToggle.SCANNER, QuickToggle.CONTRAST), store.config.quickToggles.allowed)
    }

    @Test
    fun `unknown quick toggles are reported`() {
        restrict("quick_toggles" to "glove, x")
        Provisioning.applyAll(context)
        assertEquals(QuickToggleSettings(), store.config.quickToggles)
        assertTrue(
            Provisioning.lastError(context).orEmpty(),
            Provisioning.lastError(context).orEmpty().contains("quick_toggles: unknown toggle \"x\" (glove, contrast, scanner, sound, none)"),
        )

        restrict("quick_toggles" to "none, glove")
        Provisioning.applyAll(context)
        assertTrue(Provisioning.lastError(context).orEmpty().contains("quick_toggles: none cannot be combined"))
        assertEquals(QuickToggleSettings(), store.config.quickToggles)
    }

    @Test
    fun `a managed configuration keeps device overrides`() {
        val toggles = QuickToggleStore.get(context)
        toggles.set(QuickToggle.CONTRAST, true)
        restrict("theme" to "dark")
        Provisioning.applyAll(context)
        assertEquals(ThemeMode.DARK, store.config.appearance.theme)
        assertEquals(mapOf(QuickToggle.CONTRAST to true), QuickToggleStore.get(context).overrides)
        assertEquals(ThemeMode.CONTRAST, QuickToggles.apply(store.config, toggles.overrides, scanAvailable = true).appearance.theme)

        // A complete configuration (config_json) does not remove them either; locked, they are ignored but kept.
        restrict("config_json" to """{"appearance":{"theme":"dark"},"quickToggles":{"allowed":["glove"]}}""")
        Provisioning.applyAll(context)
        assertEquals(mapOf(QuickToggle.CONTRAST to true), toggles.overrides)
        assertEquals(ThemeMode.DARK, QuickToggles.apply(store.config, toggles.overrides, scanAvailable = true).appearance.theme)
    }

    @Test
    fun `managed accessibility options`() {
        restrict("lift_to_type" to true, "speak_password_keys" to "always", "follow_font_size" to true)
        Provisioning.applyAll(context)
        assertTrue(store.config.accessibility.liftToType)
        assertEquals(PasswordKeySpeech.ALWAYS, store.config.accessibility.speakPasswordKeys)
        assertTrue(store.config.accessibility.followFontSize)
        // An unknown choice keeps the current value; keys that are not sent stay as they are.
        restrict("speak_password_keys" to "loud")
        Provisioning.applyAll(context)
        assertEquals(PasswordKeySpeech.ALWAYS, store.config.accessibility.speakPasswordKeys)
        assertTrue(store.config.accessibility.liftToType)
        assertTrue(store.config.accessibility.followFontSize)
    }

    @Test
    fun `top_bar with its schema default keeps the tabs of a configuration stored by 2_1`() {
        // Stored by 2.1 (simple managed keys, no topBar): loads with the tabs.
        File(context.filesDir, "config.json").writeText("""{"layout":{"alphabet":"qwertz"}}""")
        ConfigStore.reset()
        assertEquals(TopBar.TABS, store.config.layout.topBar)
        // The EMM sends every key with its schema default after an unrelated change.
        restrict("top_bar" to "unchanged", "sound" to false, "next_word" to true)
        Provisioning.applyAll(context)
        assertEquals(TopBar.TABS, store.config.layout.topBar)
        assertFalse(store.config.feedback.sound)
        // Without the key at all, too.
        restrict("sound" to true)
        Provisioning.applyAll(context)
        assertEquals(TopBar.TABS, store.config.layout.topBar)
        // Only an explicit choice switches.
        restrict("top_bar" to "toolbar")
        Provisioning.applyAll(context)
        assertEquals(TopBar.TOOLBAR, store.config.layout.topBar)
    }

    @Test
    fun `managed personal words and autofill switches`() {
        restrict("autofill_suggestions" to false, "system_dictionary" to false, "personal_dictionary" to false)
        Provisioning.applyAll(context)
        assertFalse(store.config.typing.autofillSuggestions)
        assertFalse(store.config.typing.systemDictionary)
        assertFalse(store.config.typing.personalDictionary)
        restrict("personal_dictionary" to true)
        Provisioning.applyAll(context)
        assertTrue(store.config.typing.personalDictionary)
        assertFalse(store.config.typing.systemDictionary)
    }

    @Test
    fun `managed text editing tile`() {
        restrict("text_editing" to false)
        Provisioning.applyAll(context)
        assertFalse(store.config.typing.textEditing)
        // Not sent: the current value stays.
        restrict("next_word" to false)
        Provisioning.applyAll(context)
        assertFalse(store.config.typing.textEditing)
        restrict("text_editing" to true)
        Provisioning.applyAll(context)
        assertTrue(store.config.typing.textEditing)
    }

    private val snippetsJson = """[{"id":"regards","label":"Mit freundlichen Grüßen","text":"MfG{ENTER}Lager Süd","shortcut":"mfg"},{"label":"Lagerplatz","text":"A-01{TAB}"}]"""

    @Test
    fun `managed snippet switches and snippets_json replace the items`() {
        store.import(KeyboardConfig(snippets = SnippetSettings(items = listOf(Snippet("old", "Old", "old")))))
        restrict(
            "snippets_enabled" to false,
            "snippets_shortcuts" to false,
            "snippets_button" to true,
            "snippets_allow_user" to false,
            "snippets_json" to snippetsJson,
        )
        Provisioning.applyAll(context)
        val s = store.config.snippets
        assertFalse(s.enabled)
        assertFalse(s.shortcuts)
        assertTrue(s.button)
        assertFalse(s.allowUser)
        assertEquals(listOf("regards", "s2"), s.items.map { it.id })
        assertEquals("MfG{ENTER}Lager Süd", s.items[0].text)
        assertEquals(null, Provisioning.lastError(context))
        assertTrue(Provisioning.snippetsManaged(context))
    }

    @Test
    fun `blank snippets_json leaves the items, an empty array clears them`() {
        store.import(KeyboardConfig(snippets = SnippetSettings(items = listOf(Snippet("old", "Old", "old")))))
        restrict("snippets_json" to "  ", "snippets_button" to true)
        Provisioning.applyAll(context)
        assertEquals(listOf("old"), store.config.snippets.items.map { it.id })
        assertTrue(store.config.snippets.button)
        // Simple switches only: snippets edited in the app stay editable.
        assertFalse(Provisioning.snippetsManaged(context))

        restrict("snippets_json" to "[]")
        Provisioning.applyAll(context)
        assertTrue(store.config.snippets.items.isEmpty())
    }

    @Test
    fun `invalid snippets_json is reported`() {
        store.import(KeyboardConfig(snippets = SnippetSettings(items = listOf(Snippet("old", "Old", "old")))))
        restrict("snippets_json" to """[{"text":"no label"}]""")
        Provisioning.applyAll(context)
        assertTrue(Provisioning.lastError(context).orEmpty(), Provisioning.lastError(context).orEmpty().endsWith("snippets_json[0].label is missing"))
        assertEquals(listOf("old"), store.config.snippets.items.map { it.id })

        restrict("snippets_json" to """{"label":"secret text"""")
        Provisioning.applyAll(context)
        val error = Provisioning.lastError(context).orEmpty()
        assertTrue(error, error.endsWith("snippets_json: invalid JSON"))
        assertFalse("the input is not echoed", error.contains("secret"))

        val many = (1..101).joinToString(",", "[", "]") { """{"label":"L$it","text":"t"}""" }
        restrict("snippets_json" to many)
        Provisioning.applyAll(context)
        assertTrue(Provisioning.lastError(context).orEmpty().endsWith("snippets_json: at most 100 snippets"))
    }

    @Test
    fun `config_json makes the editor read-only and snippets_json inert`() {
        restrict("config_json" to """{"snippets":{"items":[{"label":"Org","text":"o"}]}}""", "snippets_json" to snippetsJson)
        Provisioning.applyAll(context)
        assertEquals(listOf("Org"), store.config.snippets.items.map { it.label })
        assertTrue(Provisioning.snippetsManaged(context))
    }

    @Test
    fun `managed free dictation and its language packs`() {
        restrict("voice" to "free", "voice_model_download" to false, "voice_model_url" to "https://mdm.example.com/voice")
        Provisioning.applyAll(context)
        assertEquals(VoiceInput.FREE, store.config.typing.voice)
        assertFalse(store.config.typing.voiceModelDownload)
        assertEquals("https://mdm.example.com/voice/", store.config.typing.voiceModelUrl)
        // Empty = unchanged (EMMs send every key with its default).
        restrict("voice_model_url" to "", "voice_model_download" to true)
        Provisioning.applyAll(context)
        assertEquals("https://mdm.example.com/voice/", store.config.typing.voiceModelUrl)
        assertTrue(store.config.typing.voiceModelDownload)
    }

    @Test
    fun `managed language pack server must be https`() {
        restrict("voice_model_url" to "http://mdm.example.com/voice/")
        Provisioning.applyAll(context)
        assertEquals(null, store.config.typing.voiceModelUrl)
        assertTrue(Provisioning.lastError(context).orEmpty().contains("voice_model_url"))
    }
}
