package de.ictbaden.industrialkeyboard.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Texts for Google Play (`fastlane/metadata/android`): limits of the console, and no promise the app cannot keep. */
class StoreTextsTest {

    private val locales = listOf(File("../fastlane/metadata/android"), File("fastlane/metadata/android")).first { it.isDirectory }
        .listFiles().orEmpty().filter { it.isDirectory }

    private fun read(locale: File, name: String) = File(locale, name).readText().replace("\r\n", "\n").trim()

    @Test
    fun `texts fit into the Play Console`() {
        assertEquals(setOf("de-DE", "en-US", "es-ES", "fr-FR", "zh-CN"), locales.map { it.name }.toSet())
        for ((name, max) in listOf("title.txt" to 30, "short_description.txt" to 80, "full_description.txt" to 4000)) {
            for (locale in locales) assertTrue("${locale.name}/$name", read(locale, name).length in 1..max)
        }
    }

    /** The device's speech service may work online, as the same texts say three lines further down. */
    @Test
    fun `no promise that nothing spoken ever leaves the device`() {
        val old = listOf(
            "nichts Getipptes oder Gesprochenes verlässt das Gerät", "nothing typed or spoken leaves the device",
            "nada escrito o dicho sale del dispositivo", "rien de tapé ou de dit ne quitte l’appareil", "输入和说出的内容绝不会离开设备",
        )
        for (locale in locales) old.forEach { assertFalse("${locale.name}: $it", read(locale, "full_description.txt").contains(it)) }
    }
}
