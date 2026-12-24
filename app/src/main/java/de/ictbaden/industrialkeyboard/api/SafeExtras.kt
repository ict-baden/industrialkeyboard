package de.ictbaden.industrialkeyboard.api

import android.content.Intent
import android.util.Log

/**
 * Reads extras of an intent that any app may have sent. Asking for one unpacks them, and an object of
 * a class this app does not know throws then (up to Android 12 for every extra): treated as missing
 * instead of ending the keyboard.
 */
internal fun <T> Intent.safely(read: Intent.() -> T?): T? =
    runCatching { read() }.onFailure { Log.w("SafeExtras", "Unreadable extras in $action (${it.javaClass.simpleName})") }.getOrNull()

internal fun Intent.safeString(name: String): String? = safely { getStringExtra(name) }
