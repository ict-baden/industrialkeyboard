package de.ictbaden.industrialkeyboard.config

import android.content.Context
import android.content.RestrictionEntry
import android.content.RestrictionsManager
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowRestrictionsManager
import java.io.File

/** The managed configuration schema (`res/xml/app_restrictions.xml`) against the app's defaults and the documentation. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class RestrictionsSchemaTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val manager get() = context.getSystemService(RestrictionsManager::class.java)
    private val schema get() = manager.getManifestRestrictions(context.packageName)
    private val docs = listOf(File("../docs"), File("docs")).first { it.isDirectory }

    @Before
    fun setUp() {
        ConfigStore.reset()
        File(context.filesDir, "config.json").delete()
    }

    /** What an EMM sends that passes on every key with the default of the schema. */
    private fun sendEveryDefault(): KeyboardConfig {
        val bundle = Bundle()
        schema.forEach { entry ->
            if (entry.type == RestrictionEntry.TYPE_BOOLEAN) {
                bundle.putBoolean(entry.key, entry.selectedState)
            } else {
                bundle.putString(entry.key, entry.selectedString)
            }
        }
        Shadow.extract<ShadowRestrictionsManager>(manager).setApplicationRestrictions(bundle)
        Provisioning.applyAll(context)
        assertNull(Provisioning.lastError(context))
        return ConfigStore.get(context).config
    }

    /**
     * Two defaults of the schema differ from the app's, and stay so: with others, an EMM that sends
     * every key would switch autocorrection on, on devices that have been working without it. A new
     * option has to match, or be named here and in deployment.md.
     */
    @Test
    fun `an EMM that sends every default changes only autocorrection and the symbol hints`() {
        val app = KeyboardConfig()
        val expected = app.copy(
            typing = app.typing.copy(autocorrect = false),
            appearance = app.appearance.copy(symbolHints = true),
        )
        assertEquals(expected, sendEveryDefault())
    }

    @Test
    fun `an EMM that sends every default does not bring autocorrection to a configuration of 2_1`() {
        ConfigStore.get(context).import(ConfigVersion.LEGACY)
        assertEquals(false, sendEveryDefault().typing.autocorrect)
    }

    @Test
    fun `deployment_md lists every key with its type and default`() {
        val rows = Regex("^\\| `(\\w+)` \\| (Bool|Choice|String) \\| (.*) \\|\\r?$", RegexOption.MULTILINE)
            .findAll(File(docs, "deployment.md").readText().substringAfter("## Managed configuration").substringBefore("\n## "))
            .associate { it.groupValues[1] to (it.groupValues[2] to it.groupValues[3]) }
        assertEquals(schema.map { it.key }.toSortedSet(), rows.keys.toSortedSet())
        schema.forEach { entry ->
            val (type, effect) = rows.getValue(entry.key)
            val expected = when (entry.type) {
                RestrictionEntry.TYPE_BOOLEAN -> "Bool"
                RestrictionEntry.TYPE_CHOICE -> "Choice"
                else -> "String"
            }
            assertEquals(entry.key, expected, type)
            if (expected == "Bool") {
                val default = Regex("default (on|off)").find(effect)?.groupValues?.get(1)
                assertEquals(entry.key, if (entry.selectedState) "on" else "off", default)
            }
        }
    }

    @Test
    fun `the complete example in configuration_md is what a new installation exports`() {
        val example = File(docs, "configuration.md").readText()
            .substringAfter("## Complete example with all defaults").substringAfter("```json").substringBefore("```")
        val app = KeyboardConfig()
        assertEquals(app, ConfigJson.parse(example))
        assertEquals(values(JSONObject(ConfigJson.write(app))), values(JSONObject(example)))
    }

    /** `scanner.camera.zoom` → value, so that a difference names the option. */
    private fun values(json: JSONObject, path: String = ""): Map<String, String> = json.keys().asSequence().flatMap { key ->
        when (val value = json.get(key)) {
            is JSONObject -> values(value, "$path$key.").toList()
            is JSONArray -> listOf("$path$key" to value.toString())
            is Number -> listOf("$path$key" to value.toDouble().toString())
            else -> listOf("$path$key" to value.toString())
        }
    }.toMap().toSortedMap()
}
