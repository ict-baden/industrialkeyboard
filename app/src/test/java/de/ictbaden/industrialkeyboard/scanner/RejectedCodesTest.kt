package de.ictbaden.industrialkeyboard.scanner

import org.junit.Assert.assertEquals
import org.junit.Test

/** Which codes in the camera picture are reported as not allowed. */
class RejectedCodesTest {

    private val codes = RejectedCodes()

    /** Frames 100 ms apart from [from] to [to]; how often the user is told. */
    private fun held(text: String, from: Long, to: Long): Int = (from..to step 100).count { codes.offer(text, it) }

    @Test
    fun `a code held still is reported once, and again only after it was gone for a while`() {
        assertEquals("not at once", 0, held("4711", 0, 500))
        assertEquals(1, held("4711", 600, 10_000))
        assertEquals("gone for two seconds only", 0, held("4711", 12_000, 13_000))
        assertEquals(1, held("4711", 16_100, 17_000))
    }

    @Test
    fun `a code the camera only passes is not reported`() {
        assertEquals(0, held("4711", 0, 400) + held("4712", 500, 900) + held("4713", 1_000, 1_400))
        // Seen twice with a pause in between: not held.
        assertEquals(0, held("4714", 2_000, 2_300) + held("4714", 3_000, 3_300))
    }

    @Test
    fun `frames without the code in between do not start over`() {
        assertEquals(1, listOf(0L, 100, 400, 700).count { codes.offer("4711", it) })
        // But three reads it takes, however slow the camera is.
        assertEquals(0, listOf(5_000L, 5_390).count { codes.offer("4712", it) })
        assertEquals(1, listOf(5_700L).count { codes.offer("4712", it) })
    }

    @Test
    fun `next to an allowed code nothing is reported`() {
        var told = 0
        for (now in 0L..5_000L step 100) {
            if (codes.offer("4711", now)) told++
            if (now % 500 == 0L) codes.reset()
        }
        assertEquals(0, told)
    }

    @Test
    fun `two codes that take turns under the aim are reported once each at most`() {
        val told = (0L..5_000L step 100).filter { codes.offer(if (it / 700 % 2 == 0L) "4711" else "4712", it) }
        assertEquals("$told", 2, told.size)
    }
}
