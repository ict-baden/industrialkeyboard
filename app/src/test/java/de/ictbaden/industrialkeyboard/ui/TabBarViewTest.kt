package de.ictbaden.industrialkeyboard.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.ictbaden.industrialkeyboard.config.CustomKey
import de.ictbaden.industrialkeyboard.config.CustomLayout
import de.ictbaden.industrialkeyboard.config.KeyboardConfig
import de.ictbaden.industrialkeyboard.config.LayoutSettings
import de.ictbaden.industrialkeyboard.config.Tabs
import de.ictbaden.industrialkeyboard.config.TopBar
import de.ictbaden.industrialkeyboard.ime.KeyboardRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Width of the tabs and scrolling when they do not fit, with the real text widths. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-w360dp-h760dp-xhdpi")
class TabBarViewTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val density get() = context.resources.displayMetrics.density
    private val opened = mutableListOf<String>()
    private var dictated = 0

    /** Short and long names, as administrators write them. */
    private val names = listOf("Pick", "Kommissionierung", "Host", "Wareneingang Halle 2", "OK", "Inventur", "RDP", "5250")

    private fun tabs(layouts: Int, bar: TopBar = TopBar.TOOLBAR): List<TabBarView.Tab> {
        val custom = names.take(layouts).mapIndexed { i, name -> CustomLayout("own$i", name, listOf(listOf(CustomKey("OK")))) }
        return KeyboardRenderer.tabs(KeyboardConfig(layout = LayoutSettings(topBar = bar), customLayouts = custom), scanAvailable = true)!!
    }

    private fun bar(tabs: List<TabBarView.Tab>, selected: String? = null, widthDp: Int = 360, toolbar: Boolean = true) =
        barOf((widthDp * density).toInt(), tabs, selected, toolbar)

    private fun barOf(pixels: Int, tabs: List<TabBarView.Tab>, selected: String? = null, toolbar: Boolean = true) = TabBarView(context).apply {
        showMic = true
        spread = toolbar
        onTab = { opened += it }
        onMic = { dictated++ }
        setTabs(tabs, selected, animate = false)
        layout(0, 0, pixels, (46 * density).toInt())
    }

    private fun dp(px: Float) = px / density

    /** Where the microphone begins: tabs are seen left of it only. */
    private fun TabBarView.end() = width - 104 * density

    private fun TabBarView.seen(cell: RectF) = cell.left >= 0f && cell.right <= end()

    private fun TabBarView.touch(action: Int, x: Float) {
        val now = SystemClock.uptimeMillis()
        MotionEvent.obtain(now, now, action, x, height / 2f, 0).also(::onTouchEvent).recycle()
    }

    private fun TabBarView.tap(x: Float) {
        touch(MotionEvent.ACTION_DOWN, x)
        touch(MotionEvent.ACTION_UP, x)
    }

    private fun TabBarView.drag(from: Float, to: Float) {
        touch(MotionEvent.ACTION_DOWN, from)
        val steps = 10
        for (i in 1..steps) touch(MotionEvent.ACTION_MOVE, from + (to - from) * i / steps)
        touch(MotionEvent.ACTION_UP, to)
    }

    private fun node(view: View, id: Int): AccessibilityNodeInfoCompat = AccessibilityNodeInfoCompat.wrap(view.accessibilityNodeProvider!!.createAccessibilityNodeInfo(id)!!)

    @Test
    fun `tabs never overlap and are wide enough for a finger`() {
        for (type in TopBar.entries) for (layouts in 0..8) for (widthDp in listOf(320, 360, 411, 800)) {
            val bar = bar(tabs(layouts, type), widthDp = widthDp, toolbar = type == TopBar.TOOLBAR)
            val cells = bar.tabCells
            val scrolls = cells.last().right > bar.end()
            val at = "$type, $layouts layouts, $widthDp dp"
            cells.forEach { assertTrue("$at: ${dp(it.width())}", dp(it.width()) >= if (scrolls) 48f else 40f) }
            cells.zipWithNext().forEach { (a, b) -> assertTrue(at, b.left >= a.right) }
            if (scrolls) cells.forEach { assertTrue("$at: ${dp(it.width())}", dp(it.width()) <= 120f) }
        }
    }

    @Test
    fun `the buttons of the toolbar fit on every width without scrolling`() {
        // 320 dp: handhelds with a 4 inch screen.
        for (widthDp in listOf(320, 360, 411)) {
            val cells = bar(tabs(0), widthDp = widthDp).run { tabCells.onEach { assertTrue("$widthDp dp", seen(it)) } }
            cells.forEach { assertEquals("evenly", cells[0].width(), it.width(), 0.1f) }
        }
    }

    @Test
    fun `a long name gets more room than its neighbours`() {
        val cells = bar(tabs(2), widthDp = 480).tabCells
        assertTrue("${cells.map { dp(it.width()) }}", cells.last().width() > cells.first().width())
    }

    @Test
    fun `dragging scrolls, opens nothing, and a tap then hits what is under the finger`() {
        val tabs = tabs(3)
        val bar = bar(tabs)
        val last = bar.tabCells.lastIndex
        assertFalse(bar.seen(bar.tabCells[last]))
        bar.drag(from = 230 * density, to = -400 * density)
        assertTrue("nothing opened: $opened", opened.isEmpty())
        val cells = bar.tabCells
        assertTrue("the last one is in view now", bar.seen(cells[last]))
        assertTrue("and the first one is not", cells[0].right <= 0)
        for (i in cells.indices.filter { bar.seen(cells[it]) }) bar.tap(cells[i].centerX())
        assertEquals(tabs.filterIndexed { i, _ -> bar.seen(cells[i]) }.map { it.id }, opened)
        // The microphone does not move with the tabs.
        bar.tap(bar.end() + 26 * density)
        assertEquals(1, dictated)
        // Back to the first one, and not beyond.
        bar.drag(from = 20 * density, to = 900 * density)
        assertEquals(6f, dp(bar.tabCells[0].left), 0.6f)
    }

    /** Pixels between [fromDp] and [toDp] that are neither background nor faded, with the bar drawn into a whole window. */
    private fun TabBarView.ink(fromDp: Float, toDp: Float): Int {
        val window = Bitmap.createBitmap(width, height * 5, Bitmap.Config.ARGB_8888)
        draw(Canvas(window))
        return ((fromDp * density).toInt() until (toDp * density).toInt()).sumOf { x -> (0 until height).count { y -> window.getPixel(x, y) == palette.tabText } }
    }

    @Test
    fun `an arrow shows where more tabs follow`() {
        // 5 × 48 dp end exactly where the microphone begins: without the arrow nothing would show that there are more.
        val bar = bar(tabs(3))
        val end = dp(bar.end())
        assertTrue(bar.ink(end - 8, end) > 0)
        assertEquals("none at the left", 0, bar.ink(0f, 8f))
        bar.drag(from = 200 * density, to = -900 * density)
        assertTrue(bar.ink(0f, 8f) > 0)
        assertEquals("none at the right", 0, bar.ink(end - 8, end))
        val fits = bar(tabs(0))
        assertEquals(0, fits.ink(0f, 8f) + fits.ink(end - 8, end))
    }

    @Test
    fun `buttons that share the whole width are not taken for too wide`() {
        // On some screens their widths add up to a tiny fraction of a pixel more than there is.
        val screens = listOf(440 to 1080, 320 to 1080, 320 to 1200, 320 to 1280, 160 to 1280)
        for ((dpi, pixels) in screens) for (layouts in 0..1) {
            RuntimeEnvironment.setQualifiers("+${dpi}dpi")
            val tabs = tabs(layouts)
            val bar = barOf(pixels, tabs)
            val at = "$pixels px, $dpi dpi, ${tabs.size} buttons"
            val cells = bar.tabCells
            val end = dp(bar.end())
            assertEquals("$at: they do", end - 2, dp(cells.last().right), 0.1f)
            assertEquals("$at: no arrow", 0, bar.ink(0f, 7f) + bar.ink(end - 7, end))
            assertFalse(at, node(bar, View.NO_ID).isScrollable)
            opened.clear()
            bar.tap(cells.last().right - 3 * density)
            bar.tap(cells.first().left + 3 * density)
            // Lifted a little further on, still on the button.
            bar.drag(from = cells[1].centerX() - 6 * density, to = cells[1].centerX() + 6 * density)
            assertEquals(at, listOf(tabs.last().id, tabs.first().id, tabs[1].id), opened)
            assertEquals(at, cells, bar.tabCells)
        }
    }

    @Test
    fun `the arrows at the ends scroll until every tab was in view`() {
        for (widthDp in 320..420 step 10) {
            val tabs = tabs(8)
            val bar = bar(tabs, widthDp = widthDp)
            fun scroll(x: Float, end: () -> Boolean) {
                val seen = mutableSetOf<Int>()
                fun look() = bar.tabCells.forEachIndexed { i, cell -> if (bar.seen(cell)) seen += i }
                look()
                var taps = 0
                while (!end()) {
                    bar.tap(x)
                    look()
                    assertTrue("ends", ++taps < 12)
                }
                assertEquals("$widthDp dp: none is skipped", tabs.indices.toSet(), seen)
            }
            scroll(bar.end() - 5 * density) { bar.tabCells.last().right <= bar.end() }
            scroll(5 * density) { bar.tabCells[0].left >= 0f }
        }
        assertTrue("nothing opened: $opened", opened.isEmpty())
        // At the end there is no arrow: the edge belongs to the first button.
        bar(tabs(8)).tap(8 * density)
        assertEquals(listOf(Tabs.TOOL_MENU), opened)
    }

    @Test
    fun `a finger that trembles still taps, and tabs that fit do not move`() {
        val bar = bar(tabs(3))
        val x = bar.tabCells[0].centerX()
        bar.touch(MotionEvent.ACTION_DOWN, x)
        bar.touch(MotionEvent.ACTION_MOVE, x + 4 * density)
        bar.touch(MotionEvent.ACTION_UP, x + 4 * density)
        assertEquals(listOf(Tabs.TOOL_MENU), opened)
        val fits = bar(tabs(0))
        val before = fits.tabCells
        fits.drag(from = 200 * density, to = 190 * density)
        assertEquals(before, fits.tabCells)
        assertEquals("as before 2.4: only where the finger is lifted counts", 2, opened.size)
    }

    @Test
    fun `the selected tab comes into view and stays where the user scrolls`() {
        val tabs = tabs(6)
        val bar = bar(tabs)
        for (tab in tabs) {
            bar.setTabs(tabs, tab.id, animate = false)
            assertTrue(tab.id, bar.seen(bar.tabCells[tabs.indexOf(tab)]))
        }
        bar.drag(from = 20 * density, to = 900 * density)
        val scrolled = bar.tabCells
        // Drawn again with the same page, as after every key.
        bar.setTabs(tabs.toList(), tabs.last().id, animate = true)
        assertEquals(scrolled, bar.tabCells)
    }

    @Suppress("DEPRECATION")
    @Test
    fun `screen readers get the tabs in view and can scroll to the others`() {
        val tabs = tabs(6)
        val bar = bar(tabs)
        fun actions() = node(bar, View.NO_ID).actionList.map { it.id }.filter { it == AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD || it == AccessibilityNodeInfoCompat.ACTION_SCROLL_BACKWARD }
        assertTrue(node(bar, View.NO_ID).isScrollable)
        assertEquals(listOf(AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD), actions())
        val last = tabs.lastIndex
        assertEquals("not among the nodes", 1 + tabs.count { t -> bar.tabCells[tabs.indexOf(t)].left < bar.end() } + 1, node(bar, View.NO_ID).childCount)
        val away = Rect().also { node(bar, last).getBoundsInParent(it) }
        assertTrue("outside of the bar: $away", away.left >= bar.width)

        var steps = 0
        while (bar.performAccessibilityAction(AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD, null)) assertTrue("ends", ++steps < 10)
        assertTrue(steps > 0)
        assertEquals(listOf(AccessibilityNodeInfoCompat.ACTION_SCROLL_BACKWARD), actions())
        val there = Rect().also { node(bar, last).getBoundsInParent(it) }
        assertTrue("in view: $there", there.left >= 0 && there.right <= bar.end())
        assertTrue(bar.accessibilityNodeProvider.performAction(last, AccessibilityNodeInfoCompat.ACTION_CLICK, null))
        assertEquals(listOf(tabs.last().id), opened)
        assertFalse("nothing to scroll", node(bar(tabs(0)), View.NO_ID).isScrollable)
    }
}
