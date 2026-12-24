package de.ictbaden.industrialkeyboard.app

import android.app.Activity
import android.os.SystemClock
import de.ictbaden.industrialkeyboard.config.ConfigStore

/**
 * The admin password opens the settings for one visit. It ends when the user leaves them for something
 * else (Home, another app, screen off), but not while a file picker or a screen of the settings covers
 * them. A protected screen therefore keeps until when it stays open although it is stopped.
 */
internal object SettingsLock {

    /** Result of a screen that closed because the user left the app: the settings below it lock as well. */
    const val RESULT_LEFT = Activity.RESULT_FIRST_USER

    /** How long a file picker may take; nobody can tell whether the user still looks at it. */
    private const val PICKER_MS = 5 * 60_000L

    /** Stay open for a screen of the settings: it says itself when it was left ([RESULT_LEFT]). */
    const val FOR_SCREEN = Long.MAX_VALUE

    /** Stay open for a file picker, or while Android makes the screen again (rotation). */
    fun forPicker(): Long = SystemClock.elapsedRealtime() + PICKER_MS

    /** [openUntil] is over; 0 always is. */
    fun over(openUntil: Long): Boolean = SystemClock.elapsedRealtime() >= openUntil

    /**
     * For `onStop` of the screens that only the unlocked settings open: left with the app, they close
     * and lock the settings. Without an admin password they stay as they are.
     */
    fun leave(screen: Activity) {
        if (screen.isChangingConfigurations || screen.isFinishing) return
        if (ConfigStore.get(screen).config.adminPasswordHash == null) return
        screen.setResult(RESULT_LEFT)
        screen.finish()
    }
}
