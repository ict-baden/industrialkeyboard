package de.ictbaden.industrialkeyboard.config

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.RestrictionsManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.core.content.edit
import de.ictbaden.industrialkeyboard.layout.Macro
import de.ictbaden.industrialkeyboard.voice.VoiceModelCatalog
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Applies configuration pushed by an EMM: Android managed configurations
 * (`res/xml/app_restrictions.xml`) and config files in the app's external files directory or
 * Zebra's persistent `/enterprise/usr`. Each source is applied once per change.
 */
object Provisioning {
    const val CONFIG_FILE_NAME = "industrialkeyboard.json"

    /** Top-level key of a configuration file in the app folder with the current admin password. */
    const val FILE_PASSWORD_KEY = "password"
    private const val ENTERPRISE_DIR = "/enterprise/usr"
    private const val TAG = "Provisioning"
    private const val PREFS = "provisioning"

    /** One entry per source, followed by its name. */
    private const val KEY_ERROR = "last_error:"

    /** Up to 2.3: one entry for all sources, so the next one that was fine removed it. */
    private const val KEY_LAST_ERROR = "last_error"
    private const val MANAGED = "Managed configuration"
    private const val SAVING = "Configuration"
    private const val SNIPPETS_JSON = "snippets_json"

    private val worker = Executors.newSingleThreadExecutor { Thread(it, "provisioning").apply { isDaemon = true } }
    private val queued = AtomicBoolean(false)

    /**
     * Checks all sources on a background thread: the keyboard calls this on every focus change and
     * must not wait for file system and system services. Calls while a check is queued are merged.
     */
    fun applyAllAsync(context: Context) {
        val app = context.applicationContext
        if (!queued.compareAndSet(false, true)) return
        worker.execute {
            queued.set(false)
            applyAll(app)
        }
    }

    /**
     * While the stored configuration cannot be read, [ConfigStore] keeps changes in memory only:
     * then every source is applied again on each check instead of being marked as done. An
     * `admin_password` of the EMM so also ends that state by itself.
     */
    @VisibleForTesting
    @Synchronized
    fun applyAll(context: Context) {
        applyManagedConfig(context)
        configFiles(context).forEach { applyConfigFile(context, it) }
    }

    /** True when the managed configuration or a configuration file sets `scanner.input.enabled: true` (migration to 2.1.0). */
    fun scanInputRequested(context: Context): Boolean {
        val sources = buildList {
            context.getSystemService(RestrictionsManager::class.java)?.applicationRestrictions?.getString("config_json")?.let(::add)
            configFiles(context).filter { it.canRead() }.forEach { file -> runCatching { add(read(file)) } }
        }
        return sources.any { text ->
            runCatching { JSONObject(ConfigCodec.decode(text)).optJSONObject("scanner")?.optJSONObject("input")?.optBoolean("enabled", false) == true }.getOrDefault(false)
        }
    }

    /**
     * True when an EMM manages this app: it has a managed configuration, or the device or work
     * profile has an owner (Android Enterprise). Only then may other apps configure it without the
     * admin password, see `ApiReceiver`.
     */
    fun isManaged(context: Context): Boolean {
        val restrictions = context.getSystemService(RestrictionsManager::class.java)?.applicationRestrictions
        if (restrictions != null && !restrictions.isEmpty) return true
        val dpm = context.getSystemService(DevicePolicyManager::class.java) ?: return false
        return dpm.activeAdmins.orEmpty().any { dpm.isDeviceOwnerApp(it.packageName) || dpm.isProfileOwnerApp(it.packageName) }
    }

    /** What went wrong, one line per source (`Managed configuration: …`); `null` = nothing. */
    fun lastError(context: Context): String? = errors(context).values.joinToString("\n").ifEmpty { null }

    fun configFiles(context: Context): List<File> = listOfNotNull(
        context.getExternalFilesDir(null)?.let { File(it, CONFIG_FILE_NAME) },
        File(ENTERPRISE_DIR, CONFIG_FILE_NAME),
    )

    private fun applyManagedConfig(context: Context) {
        val restrictions = context.getSystemService(RestrictionsManager::class.java)?.applicationRestrictions ?: return
        val fingerprint = fingerprint(restrictions)
        val store = ConfigStore.get(context)
        if (fingerprint == prefs(context).getString("managed", null) && !store.unreadable) return
        val done = runSource(context, MANAGED) {
            val configJson = restrictions.getString("config_json")?.trim()
            if (!configJson.isNullOrEmpty()) {
                store.import(ConfigJson.parse(configJson))
            } else if (!restrictions.isEmpty) {
                store.change { applySimpleKeys(it, restrictions) }
            }
            restrictions.getString("admin_password")?.takeIf { it.isNotEmpty() }?.let { password ->
                if (!PasswordHasher.verify(password, store.config.adminPasswordHash)) {
                    store.change { it.copy(adminPasswordHash = PasswordHasher.hash(password)) }
                }
            }
        }
        if (done && !store.unreadable) prefs(context).edit { putString("managed", fingerprint) }
    }

    /** The single options of the managed configuration schema. */
    private fun applySimpleKeys(config: KeyboardConfig, values: Bundle): KeyboardConfig {
        fun <T> choice(key: String, entries: Array<T>, current: T): T where T : Enum<T>, T : Keyed =
            values.getString(key)?.let { v -> entries.firstOrNull { it.key == v } } ?: current
        fun bool(key: String, current: Boolean) = if (values.containsKey(key)) values.getBoolean(key, current) else current
        return config.copy(
            language = values.getString("language")?.let { v -> (listOf(Languages.AUTO) + Languages.SUPPORTED).firstOrNull { it == v } } ?: config.language,
            appearance = config.appearance.copy(
                theme = choice("theme", ThemeMode.entries.toTypedArray(), config.appearance.theme),
                emojiKey = bool("emoji_key", config.appearance.emojiKey),
                symbolHints = bool("symbol_hints", config.appearance.symbolHints),
                keyBorders = bool("key_borders", config.appearance.keyBorders),
                oneHanded = choice("one_handed", OneHanded.entries.toTypedArray(), config.appearance.oneHanded),
            ),
            typing = config.typing.copy(
                suggestions = bool("suggestions", config.typing.suggestions),
                autocorrect = bool("autocorrect", config.typing.autocorrect),
                voice = values.getString("voice")?.let(VoiceInput::parse) ?: config.typing.voice,
                voiceModelDownload = bool("voice_model_download", config.typing.voiceModelDownload),
                // Empty = unchanged (EMMs send every key); an address that is not https is rejected.
                voiceModelUrl = values.getString("voice_model_url")?.takeIf { it.isNotBlank() }?.let { url ->
                    VoiceModelCatalog.normalizeBaseUrl(url) ?: throw ConfigException("voice_model_url: must be an https:// address")
                } ?: config.typing.voiceModelUrl,
                deleteGesture = bool("delete_gesture", config.typing.deleteGesture),
                nextWord = bool("next_word", config.typing.nextWord),
                clipboardHistory = bool("clipboard_history", config.typing.clipboardHistory),
                autofillSuggestions = bool("autofill_suggestions", config.typing.autofillSuggestions),
                systemDictionary = bool("system_dictionary", config.typing.systemDictionary),
                personalDictionary = bool("personal_dictionary", config.typing.personalDictionary),
                textEditing = bool("text_editing", config.typing.textEditing),
            ),
            layout = config.layout.copy(
                alphabet = choice("alphabet", Alphabet.entries.toTypedArray(), config.layout.alphabet),
                numericOrder = choice("numeric_order", NumericOrder.entries.toTypedArray(), config.layout.numericOrder),
                symbolsKey = bool("symbols_key", config.layout.symbolsKey),
                // The schema default is `unchanged` (no TopBar key): EMMs that send every key with its
                // default must not switch configurations stored by 2.1 (read with the tabs, see
                // ConfigVersion) from the tabs to the toolbar.
                topBar = choice("top_bar", TopBar.entries.toTypedArray(), config.layout.topBar),
            ),
            tabs = config.tabs.copy(
                scan = bool("scan_tab", config.tabs.scan),
                function = bool("function_tab", config.tabs.function),
            ),
            feedback = config.feedback.copy(
                sound = bool("sound", config.feedback.sound),
                vibrate = bool("vibrate", config.feedback.vibrate),
            ),
            scanner = config.scanner.copy(
                camera = config.scanner.camera.copy(
                    aim = choice("camera_aim", AimMode.entries.toTypedArray(), config.scanner.camera.aim),
                    continuous = bool("camera_continuous", config.scanner.camera.continuous),
                    symbologies = values.getString("camera_symbologies")?.takeIf { it.isNotBlank() }?.let(::symbologyList) ?: config.scanner.camera.symbologies,
                ),
                data = config.scanner.data.copy(
                    prefix = values.getString("scan_prefix")?.takeIf { it.isNotEmpty() }?.also { checkMacro(it, "scan_prefix") } ?: config.scanner.data.prefix,
                    suffix = values.getString("scan_suffix")?.takeIf { it.isNotEmpty() }?.also { checkMacro(it, "scan_suffix") } ?: config.scanner.data.suffix,
                    rejectFeedback = bool("scan_reject_feedback", config.scanner.data.rejectFeedback),
                ),
                ocr = ocrFromRestrictions(values, config.scanner.ocr),
                nfc = config.scanner.nfc.copy(
                    enabled = bool("nfc_enabled", config.scanner.nfc.enabled),
                    read = choice("nfc_read", NfcRead.entries.toTypedArray(), config.scanner.nfc.read),
                ),
            ),
            quickToggles = values.getString("quick_toggles")?.takeIf { it.isNotBlank() }?.let(::quickToggleList) ?: config.quickToggles,
            snippets = config.snippets.copy(
                enabled = bool("snippets_enabled", config.snippets.enabled),
                shortcuts = bool("snippets_shortcuts", config.snippets.shortcuts),
                button = bool("snippets_button", config.snippets.button),
                allowUser = bool("snippets_allow_user", config.snippets.allowUser),
                // Empty = unchanged; `[]` clears the list.
                items = values.getString(SNIPPETS_JSON)?.takeIf { it.isNotBlank() }?.let(::snippetList) ?: config.snippets.items,
            ),
            accessibility = config.accessibility.copy(
                liftToType = bool("lift_to_type", config.accessibility.liftToType),
                speakPasswordKeys = choice("speak_password_keys", PasswordKeySpeech.entries.toTypedArray(), config.accessibility.speakPasswordKeys),
                followFontSize = bool("follow_font_size", config.accessibility.followFontSize),
            ),
        )
    }

    /** `snippets_json`: a JSON array like `snippets.items`; the input is never echoed in the error. */
    private fun snippetList(text: String): List<Snippet> {
        val array = try {
            JSONArray(text.trim())
        } catch (_: JSONException) {
            throw ConfigException("$SNIPPETS_JSON: invalid JSON")
        }
        return ConfigJson.parseSnippetItems(array, SNIPPETS_JSON, Snippets.MAX_ADMIN)
    }

    /**
     * The EMM sets the administrator's snippets (`config_json` or `snippets_json`): the editor in
     * the settings is read-only then, since the next push would undo every change. With only the
     * simple switches, snippets edited on the device stay and remain editable.
     */
    fun snippetsManaged(context: Context): Boolean {
        val restrictions = context.getSystemService(RestrictionsManager::class.java)?.applicationRestrictions ?: return false
        return listOf("config_json", SNIPPETS_JSON).any { !restrictions.getString(it).isNullOrBlank() }
    }

    /**
     * `glove, sound` → those two; `none` → none. Unknown names and `none` with others are errors, so
     * typos surface in the EMM instead of silently locking or unlocking toggles.
     */
    private fun quickToggleList(value: String): QuickToggleSettings {
        val names = value.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val choices = QuickToggle.entries.joinToString { it.key } + ", none"
        if (names.any { it.equals("none", ignoreCase = true) }) {
            if (names.size > 1) throw ConfigException("quick_toggles: none cannot be combined")
            return QuickToggleSettings(emptySet())
        }
        return QuickToggleSettings(
            names.map { name -> QuickToggle.byKey(name) ?: throw ConfigException("quick_toggles: unknown toggle \"$name\" ($choices)") }.toSet(),
        )
    }

    /** `ocr_mode` and `ocr_pattern`; pattern mode without a pattern is an error, so it surfaces in the EMM. */
    private fun ocrFromRestrictions(values: Bundle, current: OcrSettings): OcrSettings {
        val pattern = values.getString("ocr_pattern")?.takeIf { it.isNotBlank() }?.also {
            runCatching { Regex(it) }.onFailure { e -> throw ConfigException("ocr_pattern: invalid regular expression (${e.message?.lineSequence()?.firstOrNull()})") }
        } ?: current.pattern
        val mode = values.getString("ocr_mode")?.let { v -> OcrMode.entries.firstOrNull { it.key == v } } ?: current.mode
        if (mode == OcrMode.PATTERN && pattern == null) throw ConfigException("ocr_mode pattern needs ocr_pattern")
        return current.copy(mode = mode, pattern = pattern)
    }

    /** `ean13, code128,qr` → types; unknown names are an error, so typos surface in the EMM. */
    private fun symbologyList(value: String): Set<Symbology> = value.split(',').map { it.trim() }.filter { it.isNotEmpty() }.map { name ->
        Symbology.byKey(name) ?: throw ConfigException("camera_symbologies: unknown barcode type \"$name\" (${Symbology.entries.joinToString { it.key }})")
    }.toSet()

    private fun checkMacro(macro: String, key: String) {
        Macro.problem(macro)?.let { throw ConfigException("$key: $it") }
    }

    private fun applyConfigFile(context: Context, file: File) {
        if (!file.canRead()) return
        val fingerprint = "${file.lastModified()}:${file.length()}"
        val key = "file:${file.path}"
        if (fingerprint == prefs(context).getString(key, null) && !ConfigStore.get(context).unreadable) return
        val done = runSource(context, file.path) {
            val text = read(file)
            var again = false
            try {
                val config = ConfigJson.parse(text)
                checkFileAllowed(context, file, text)
                ConfigStore.get(context).import(config)
            } catch (e: ConfigException) {
                again = e.temporary
                throw e
            } finally {
                // A password in plain text must not stay in the app folder once the file has been read,
                // applied or refused (the error is shown in the settings) – only during the lock or
                // while the storage is full it stays, to be tried again.
                if (!again) deleteIfSecret(file, text)
            }
        }
        // Also after a refusal, so a wrong password is not counted again on every focus change –
        // but not while locked: then the file is tried again (costs no attempt) until the lock ends.
        if (done && !ConfigStore.get(context).unreadable) prefs(context).edit { putString(key, fingerprint) }
    }

    /** The text of a configuration file, with the limit of [ConfigCodec]: a wrong file of some 100 MB would take all memory at every start. */
    private fun read(file: File): String {
        if (file.length() > ConfigCodec.MAX_INFLATED) throw ConfigException("The file is larger than 1 MB")
        return file.readText()
    }

    private fun deleteIfSecret(file: File, raw: String) {
        val text = runCatching { ConfigCodec.decode(raw) }.getOrDefault(raw)
        val secret = text.contains("\"$FILE_PASSWORD_KEY\"") || text.contains("\"adminPassword\"")
        if (file.parent != ENTERPRISE_DIR && secret && !file.delete()) {
            Log.w(TAG, "Could not delete ${file.path} with the admin password")
        }
    }

    private class LockedException : ConfigException("Refused: locked after too many wrong passwords, tried again in a few minutes", temporary = true)

    /**
     * `/enterprise/usr` is written by Zebra's MX (StageNow, EMM) only. The app folder is reachable
     * over USB, and before Android 11 any app with storage permission can read and write it – also
     * on a managed device. So, like the `INSTALL_CONFIG` broadcast, a file there must carry the
     * current admin password once one is set; before Android 11 it is refused on unmanaged devices.
     */
    private fun checkFileAllowed(context: Context, file: File, text: String) {
        if (file.parent == ENTERPRISE_DIR) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R && !isManaged(context)) {
            throw ConfigException("Refused: before Android 11 other apps can read and write this folder. Use /enterprise/usr, the managed configuration or the INSTALL_CONFIG broadcast.")
        }
        val hash = ConfigStore.get(context).config.adminPasswordHash ?: return
        val password = runCatching { JSONObject(ConfigCodec.decode(text)).optString(FILE_PASSWORD_KEY, "") }.getOrDefault("")
        when (PasswordGuard.remote(context).check(password, hash)) {
            PasswordGuard.Result.OK -> Unit
            PasswordGuard.Result.WRONG -> throw ConfigException("Refused: \"$FILE_PASSWORD_KEY\" with the current admin password is missing or wrong")
            PasswordGuard.Result.LOCKED -> throw LockedException()
        }
    }

    /**
     * Remembers the outcome of a configuration source for the settings screen (`null` = applied). An
     * applied one also removes the errors of events (a broadcast, a stored file that was reset), but
     * not of a source that still holds a faulty configuration.
     */
    fun report(context: Context, source: String, error: String?) {
        val known = errors(context).keys
        val gone = if (error != null) emptyList() else known.filter { it == source || !stands(context, it) }
        if (error == null && gone.isEmpty()) return
        prefs(context).edit {
            gone.forEach { remove(KEY_ERROR + it) }
            if (error != null) putString(KEY_ERROR + source, "$source: $error")
        }
    }

    /** Outcome of saving a change made on the device; `null` = saved, which says nothing about the other sources. */
    fun reportSave(context: Context, error: String?) {
        if (error != null) report(context, SAVING, error) else if (SAVING in errors(context)) prefs(context).edit { remove(KEY_ERROR + SAVING) }
    }

    /** The managed configuration or a file: its error stands until the EMM or the administrator changes it. */
    private fun stands(context: Context, source: String) = source == MANAGED || configFiles(context).any { it.path == source && it.exists() }

    /** Errors by source. */
    private fun errors(context: Context): Map<String, String> {
        val prefs = prefs(context)
        prefs.getString(KEY_LAST_ERROR, null)?.let { old ->
            prefs.edit {
                remove(KEY_LAST_ERROR)
                putString(KEY_ERROR + old.substringBefore(": "), old)
            }
        }
        return prefs.all.filterKeys { it.startsWith(KEY_ERROR) }.map { (key, text) -> key.removePrefix(KEY_ERROR) to text.toString() }.toMap().toSortedMap()
    }

    /** Applies one source and remembers the outcome; false = to be tried again on the next check. */
    private fun runSource(context: Context, source: String, block: () -> Unit): Boolean = try {
        block()
        report(context, source, null)
        Log.i(TAG, "Applied configuration from $source")
        true
    } catch (e: Exception) {
        Log.e(TAG, "Configuration from $source rejected", e)
        report(context, source, e.message)
        (e as? ConfigException)?.temporary != true
    }

    private fun fingerprint(bundle: Bundle): String =
        bundle.keySet().sorted().joinToString("|") { key ->
            @Suppress("DEPRECATION")
            "$key=${bundle.get(key)}"
        }.hashCode().toString()

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
