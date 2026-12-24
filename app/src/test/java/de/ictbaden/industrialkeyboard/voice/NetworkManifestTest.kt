package de.ictbaden.industrialkeyboard.voice

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.ictbaden.industrialkeyboard.R
import de.ictbaden.industrialkeyboard.config.Languages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

/**
 * The internet permission exists only for the language packs (issue #24): ML Kit's usage statistics
 * must still have no way out – the datatransport upload backend ("cct") stays removed from the merged manifest.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class NetworkManifestTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `no datatransport upload backend is registered`() {
        val discovery = ComponentName(context, "com.google.android.datatransport.runtime.backends.TransportBackendDiscovery")
        val meta = context.packageManager.getServiceInfo(discovery, PackageManager.GET_META_DATA).metaData
        val keys = meta?.keySet().orEmpty()
        assertFalse("backends: $keys", keys.any { it.startsWith("backend:") })
    }

    @Test
    fun `internet permission is requested for the download`() {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        val permissions = info.requestedPermissions.orEmpty().toList()
        assertTrue(permissions.toString(), Manifest.permission.INTERNET in permissions)
        assertTrue(permissions.toString(), Manifest.permission.ACCESS_NETWORK_STATE in permissions)
    }

    /** What the app and its documentation said until 2.3 – wrong since the permission is there. */
    @Test
    fun `no text says that there is no internet permission`() {
        val old = listOf(
            "no internet permission", "keine Internet-Berechtigung", "No tiene permiso de acceso a Internet",
            "pas l'autorisation d'accéder à Internet", "没有联网权限",
        )
        val shown = Languages.SUPPORTED.associateWith { language ->
            val config = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }
            context.createConfigurationContext(config).getString(R.string.about_privacy_summary)
        }
        assertEquals("one text per language: $shown", Languages.SUPPORTED.size, shown.values.toSet().size)
        val root = listOf(File(".."), File(".")).first { File(it, "docs").isDirectory }
        val documents = (File(root, "docs").listFiles().orEmpty().filter { it.extension == "md" } + File(root, "README.md")).associate { it.name to it.readText().replace(Regex("\\s+"), " ") }
        for ((where, text) in shown + documents) {
            old.forEach { assertFalse("$where: $it", text.contains(it, ignoreCase = true)) }
        }
    }
}
