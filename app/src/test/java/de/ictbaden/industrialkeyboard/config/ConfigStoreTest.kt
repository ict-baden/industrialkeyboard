package de.ictbaden.industrialkeyboard.config

import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class ConfigStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val file get() = File(folder.root, "config.json")

    @Test
    fun `a saved space key loads again`() {
        val errors = mutableListOf<String>()
        val config = KeyboardConfig(
            customLayouts = listOf(CustomLayout("te", "TE", listOf(listOf(CustomKey("", " "), CustomKey("OK", "OK{ENTER}"))))),
            adminPasswordHash = PasswordHasher.hash("secret"),
        )
        ConfigStore(file).update { config }
        assertEquals(config, ConfigStore(file) { errors += it }.config)
        assertTrue(errors.toString(), errors.isEmpty())
    }

    @Test
    fun `a broken file keeps the admin password and a copy`() {
        val hash = PasswordHasher.hash("secret")
        val broken = """{"version":1,"adminPasswordHash":"$hash","appearance":{"accentColor":"blue"}}"""
        file.writeText(broken)
        val errors = mutableListOf<String>()
        val store = ConfigStore(file) { errors += it }
        assertEquals(KeyboardConfig(adminPasswordHash = hash), store.config)
        assertTrue(PasswordHasher.verify("secret", store.config.adminPasswordHash))
        val copies = folder.root.listFiles { f -> f.name.startsWith("config.json.invalid-") }.orEmpty()
        assertEquals(1, copies.size)
        assertEquals(broken, copies[0].readText())
        assertTrue(errors.single(), errors.single().contains("admin password kept"))
    }

    @Test
    fun `a saved file that breaks keeps the admin password, slashes included`() {
        // org.json writes "/" as "\/"; Base64 hashes usually contain one.
        val hash = generateSequence { PasswordHasher.hash("secret") }.first { it.contains('/') }
        ConfigStore(file).update { KeyboardConfig(adminPasswordHash = hash, appearance = Appearance(accentColor = "#FF8F00")) }
        file.writeText(file.readText().replace("#FF8F00", "blue"))
        val store = ConfigStore(file)
        assertEquals(hash, store.config.adminPasswordHash)
        assertTrue(PasswordHasher.verify("secret", store.config.adminPasswordHash))
        // Recovered once: the next start reads the saved defaults without another copy.
        assertEquals(hash, ConfigStore(file).config.adminPasswordHash)
        assertEquals(1, folder.root.listFiles { f -> f.name.startsWith("config.json.invalid-") }.orEmpty().size)
    }

    @Test
    fun `a replacement accepted by 2·3 does not reset the configuration`() {
        file.writeText("""{"configVersion":3,"language":"fr","scanner":{"data":{"replace":[{"find":" EUR","with":" $","regex":true}]}}}""")
        val errors = mutableListOf<String>()
        val store = ConfigStore(file) { errors += it }
        assertEquals("fr", store.config.language)
        assertEquals(" $", store.config.scanner.data.replace.single().with)
        assertTrue(errors.toString(), errors.isEmpty())
        // Saved again with another change, it still loads.
        store.update { it.copy(language = "de") }
        assertEquals("de", ConfigStore(file).config.language)
    }

    @Test
    fun `a truncated file keeps the admin password`() {
        val hash = PasswordHasher.hash("secret")
        file.writeText("""{"version":1,"adminPasswordHash":"$hash","appea""")
        assertEquals(hash, ConfigStore(file).config.adminPasswordHash)
    }

    @Test
    fun `without free storage a change is dropped and reported, and the old configuration stays`() {
        val saved = mutableListOf<String?>()
        val store = ConfigStore(file, onSave = { saved += it })
        store.update { it.copy(language = "fr") }
        shadowOf(Looper.getMainLooper()).idle()
        val told = mutableListOf<KeyboardConfig>()
        store.addListener { told += it }
        val full = fillStorage(folder.root)

        assertEquals("fr", store.update { it.copy(language = "de") }.language)
        assertEquals("fr", store.config.language)
        assertEquals(2, saved.size)
        assertNull(saved[0])
        assertTrue(saved[1], saved[1].orEmpty().startsWith("IK-0112: could not be saved"))
        // For whoever says it himself: as an exception, here also of an import (file, EMM, broadcast).
        assertThrows(ConfigException::class.java) { store.import(KeyboardConfig(language = "de")) }
        assertThrows(NotSavedException::class.java) { store.change { it.copy(language = "de") } }
        assertEquals("fr", store.config.language)
        assertEquals("fr", ConfigStore(file).config.language)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("nothing changed", told.isEmpty())

        assertTrue(full.deleteRecursively())
        assertEquals("de", store.update { it.copy(language = "de") }.language)
        assertEquals(3, saved.size)
        assertNull(saved.last())
        assertEquals("de", ConfigStore(file).config.language)
    }

    @Test
    fun `an unreadable file keeps the settings locked and stays`() {
        // A directory exists but cannot be read as a file: an IOException like a storage error.
        assertTrue(file.mkdir())
        val errors = mutableListOf<String>()
        val store = ConfigStore(file) { errors += it }
        assertNotNull(store.config.adminPasswordHash)
        assertFalse(PasswordHasher.verify("", store.config.adminPasswordHash))
        assertFalse(PasswordHasher.verify("secret", store.config.adminPasswordHash))
        assertTrue(errors.single(), errors.single().contains("settings locked"))
        assertTrue(store.unreadable)
        assertTrue(file.isDirectory)
        assertEquals(0, folder.root.listFiles { f -> f.name.startsWith("config.json.invalid-") }.orEmpty().size)
    }

    @Test
    fun `changes while unreadable stay in memory until a new password is set`() {
        assertTrue(file.mkdir())
        val store = ConfigStore(file)
        store.update { it.copy(language = "de") }
        assertEquals("de", store.config.language)
        assertTrue(store.unreadable)
        assertTrue("not saved over the unreadable file", file.isDirectory)

        store.update { it.copy(adminPasswordHash = PasswordHasher.hash("new")) }
        assertFalse(store.unreadable)
        val saved = ConfigStore(file).config
        assertEquals("de", saved.language)
        assertTrue(PasswordHasher.verify("new", saved.adminPasswordHash))
    }

    @Test
    fun `an unreadable file is read again before the next change`() {
        assertTrue(file.mkdir())
        val store = ConfigStore(file)
        assertTrue(file.delete())
        ConfigStore(file).update { KeyboardConfig(language = "fr", adminPasswordHash = PasswordHasher.hash("secret")) }

        store.update { it.copy(feedback = it.feedback.copy(sound = !it.feedback.sound)) }
        assertFalse(store.unreadable)
        assertEquals("fr", store.config.language)
        assertTrue(PasswordHasher.verify("secret", store.config.adminPasswordHash))
        assertEquals(store.config, ConfigStore(file).config)
    }

    @Test
    fun `an empty file counts as unreadable`() {
        file.writeText("")
        val store = ConfigStore(file)
        assertTrue(store.unreadable)
        assertFalse(PasswordHasher.verify("secret", store.config.adminPasswordHash))
        assertTrue(PasswordHasher.isHash(store.config.adminPasswordHash))
    }

    @Test
    fun `a broken file without password stays without password`() {
        file.writeText("""{"adminPasswordHash":"pbkdf2-sha256${'$'}60000${'$'}not base64!${'$'}x","appearance":{"accentColor":"blue"}}""")
        assertNull(ConfigStore(file).config.adminPasswordHash)
    }
}
