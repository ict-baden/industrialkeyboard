package de.ictbaden.industrialkeyboard.scanner

import android.content.res.Resources
import androidx.annotation.StringRes
import de.ictbaden.industrialkeyboard.R
import de.ictbaden.industrialkeyboard.app.ErrorCodes
import de.ictbaden.industrialkeyboard.config.Symbology

/** Why a scan was not typed, as far as the user is told (`scanner.data.rejectFeedback`). */
enum class ScanRejection(@param:StringRes private val text: Int, private val code: String) {
    /** The rules of `scanner.data` drop it, or its length is not one the camera takes. */
    NOT_ALLOWED(R.string.scan_rejected, ErrorCodes.SCAN_NOT_ALLOWED),
    PASSWORD_FIELD(R.string.scan_rejected_password, ErrorCodes.SCAN_PASSWORD_FIELD),
    NO_TEXT_FIELD(R.string.scan_rejected_no_text, ErrorCodes.SCAN_NO_TEXT_FIELD),
    TOO_LONG(R.string.scan_rejected_long, ErrorCodes.SCAN_TOO_LONG),
    ;

    /** "Scan not allowed: Code 128 (IK-0220)". Only the type: what is in the code may not be meant for the screen. */
    fun message(res: Resources, symbology: Symbology?): String {
        val message = if (this == NOT_ALLOWED && symbology != null) res.getString(R.string.scan_rejected_type, symbology.label) else res.getString(text)
        return "$message ($code)"
    }
}

/**
 * Which codes in the camera picture are reported as not allowed: one that stays under the aim for
 * [STILL_MS] and is read [FRAMES] times, while no allowed code is found – not each one the camera passes on the
 * way to the right label. The same code counts again only after [AGAIN_MS] out of the picture. Not
 * thread-safe; times in milliseconds of one clock.
 */
class RejectedCodes {
    private var candidate: String? = null
    private var since = 0L
    private var last = 0L
    private var count = 0

    /** Codes already reported and when they were last seen. */
    private val reported = HashMap<String, Long>()

    /** The code under the aim is [text] and not allowed; true = tell the user now. */
    fun offer(text: String, now: Long): Boolean {
        reported.values.removeAll { now - it >= AGAIN_MS }
        if (text in reported) {
            reported[text] = now
            return false
        }
        // Frames without the code in between are normal: sharpness and hand change all the time.
        if (text != candidate || now - last > GAP_MS) {
            candidate = text
            since = now
            count = 0
        }
        last = now
        count++
        if (count < FRAMES || now - since < STILL_MS) return false
        candidate = null
        reported[text] = now
        return true
    }

    /** An allowed code was found. */
    fun reset() {
        candidate = null
    }

    companion object {
        const val FRAMES = 3
        const val STILL_MS = 600L
        const val GAP_MS = 400L
        const val AGAIN_MS = 3_000L
    }
}
