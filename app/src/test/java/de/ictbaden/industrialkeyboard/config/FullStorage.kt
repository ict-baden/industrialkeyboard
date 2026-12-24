package de.ictbaden.industrialkeyboard.config

import java.io.File

/**
 * Makes saving `config.json` in [dir] fail as it does without free storage: a folder is in the way of
 * the temporary file. Free again with `deleteRecursively()`.
 */
fun fillStorage(dir: File): File = File(dir, "config.json.tmp").apply { File(this, "full").mkdirs() }
