package de.ictbaden.industrialkeyboard.ime

import android.os.Build
import android.text.InputType
import de.ictbaden.industrialkeyboard.config.ScanInputSettings
import de.ictbaden.industrialkeyboard.scanner.ScanRejection

/**
 * Decides whether a barcode broadcast may be typed. Android does not tell a receiver who sent a
 * broadcast (except on Android 14+ for senders that share their identity), so the keyboard types
 * only into a visible, ordinary field – never into a password field or a raw key field.
 */
object ScanInputPolicy {
    /** Longer than any QR code (about 7,000 digits). */
    const val MAX_LENGTH = 8_192

    /**
     * Why a scan is not typed: [log] for logcat; [rejection] is what the user is told, `null` where no
     * scan of this field is at stake (off, hidden) or any app could trigger it (sender not allowed).
     */
    data class Refusal(val log: String, val rejection: ScanRejection? = null)

    /** Why the scan is not typed, or `null` to type it. */
    fun refusal(
        settings: ScanInputSettings,
        sender: String?,
        keyboardShown: Boolean,
        inputType: Int,
        data: String?,
        sdk: Int = Build.VERSION.SDK_INT,
    ): Refusal? = when {
        !settings.enabled -> Refusal("scan input is off")
        settings.allowedPackages.isNotEmpty() && sdk < Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> Refusal("allowedPackages needs Android 14")
        settings.allowedPackages.isNotEmpty() && sender !in settings.allowedPackages -> Refusal("sender ${sender ?: "(not identified)"} is not in allowedPackages")
        !keyboardShown -> Refusal("keyboard not shown")
        // Before the field: a broadcast without a barcode is no scan.
        data.isNullOrEmpty() -> Refusal("no barcode in the broadcast")
        inputType == InputType.TYPE_NULL -> Refusal("field takes no text", ScanRejection.NO_TEXT_FIELD)
        FieldPolicy.isPassword(inputType) -> Refusal("password field", ScanRejection.PASSWORD_FIELD)
        data.length > MAX_LENGTH -> Refusal("barcode longer than $MAX_LENGTH characters", ScanRejection.TOO_LONG)
        else -> null
    }
}
