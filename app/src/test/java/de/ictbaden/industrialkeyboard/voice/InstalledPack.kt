package de.ictbaden.industrialkeyboard.voice

import java.io.File

/** A folder that looks like an unpacked Vosk model (loading it is not part of the unit tests). */
fun installPack(dir: File): File = dir.apply {
    File(this, "conf").mkdirs()
    File(this, "am").mkdirs()
    File(this, "am/final.mdl").writeText("x")
}
