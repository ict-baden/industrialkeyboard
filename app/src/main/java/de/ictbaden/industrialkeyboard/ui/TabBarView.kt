package de.ictbaden.industrialkeyboard.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityEvent
import android.view.animation.PathInterpolator
import android.widget.Button
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.graphics.withSave
import androidx.core.graphics.withTranslation
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.customview.widget.ExploreByTouchHelper
import de.ictbaden.industrialkeyboard.R
import de.ictbaden.industrialkeyboard.config.Tabs
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Row of tabs (ABC, 123, symbols …) with an animated selection pill and a hide button. Tabs that do
 * not fit next to each other scroll sideways (drag, or tap the ‹ › at the ends); microphone and hide
 * button stay at the right.
 */
@SuppressLint("ViewConstructor")
class TabBarView(context: Context) : View(context) {

    data class Tab(val id: String, val label: String?, @param:DrawableRes val icon: Int? = null)

    var onTab: ((String) -> Unit)? = null
    var onHide: (() -> Unit)? = null
    var onHideLongPress: (() -> Unit)? = null
    var onPress: (() -> Unit)? = null

    var palette: Palette = Palette.light(Palette.DEFAULT_ACCENT)
        set(value) {
            if (value != field) edgeShader = null
            field = value
            invalidate()
        }
    var showHide = true
        set(value) {
            if (field == value) return
            field = value
            computeCells()
            invalidate()
        }

    /** Height factor for large fonts (`accessibility.followFontSize`), 1 = 46 dp. */
    var heightScale = 1f
        set(value) {
            if (field == value) return
            field = value
            requestLayout()
        }

    /** Toolbar: icons spread evenly over the width like Gboard, instead of tabs packed at the left. */
    var spread = false
        set(value) {
            if (field == value) return
            field = value
            computeCells()
            invalidate()
        }

    /** Microphone for dictation, left of the hide button – at the right end like in Gboard. */
    var showMic = false
        set(value) {
            if (field == value) return
            field = value
            computeCells()
            selectedCell()?.let { pill.set(it) }
            invalidate()
        }
    var onMic: (() -> Unit)? = null
    private val micCell = RectF()

    private var tabs: List<Tab> = emptyList()
    private var selected: String? = null
    /** One per tab, before scrolling: on the screen a tab is [scroll] further left. */
    private val cells = mutableListOf<RectF>()
    private val hideCell = RectF()

    /** How far the tabs are scrolled to the left, 0 … [maxScroll] pixels; both 0 while all fit. */
    private var scroll = 0f
    private var maxScroll = 0f

    /** Right end of the tabs: where the microphone, the hide button or the end of the bar begins. */
    private val tabsRight get() = micCell.left

    /** For tests. */
    internal val tabCells: List<RectF> get() = cells.map { RectF(it).apply { offset(-scroll, 0f) } }
    private val pill = RectF()

    /** Where the selection pill is drawn; empty = none (for tests). */
    internal val pillBounds: RectF get() = RectF(pill)
    private var pillFrom = RectF()
    private var pillTo = RectF()
    private var animator: ValueAnimator? = null
    private var pressedIndex = -2

    /** A finger drags the tabs since [dragX], where they were scrolled to [dragScroll]. */
    private var dragging = false
    private var dragX = 0f
    private var dragScroll = 0f
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val longPress = Runnable {
        if (pressedIndex == HIDE) {
            pressedIndex = NONE
            onHideLongPress?.invoke()
            invalidate()
        }
    }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)

    /** Soft end of the bar where more tabs follow, for the left side; made for the palette. */
    private val edge = Paint()
    private var edgeShader: Shader? = null
    private val arrow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val icons = HashMap<Int, Drawable>()

    /** Screen-reader nodes: one per tab, the microphone and the hide button. */
    private val a11y = TabBarAccessibility()
    private val describer = KeyDescriber(context)

    init {
        ViewCompat.setAccessibilityDelegate(this, a11y)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    fun setTabs(tabs: List<Tab>, selected: String?, animate: Boolean) {
        val changed = tabs != this.tabs
        this.tabs = tabs
        val previous = this.selected
        this.selected = selected
        if (changed) computeCells()
        if (changed || previous != selected) {
            // Only then: tabs scrolled by hand stay where they are while the keyboard is drawn again.
            revealSelected()
            a11y.invalidateRoot()
        }
        val target = selectedCell()
        if (target == null) {
            // A pill still sliding (e.g. #+= → ABC) would otherwise land on the first cell again
            // after a switch to the toolbar, which marks no ABC (seen on the HC20 after an MDM push).
            animator?.cancel()
            pill.setEmpty()
        } else if (!animate || previous == null || pill.isEmpty || changed) {
            animator?.cancel()
            pill.set(target)
        } else if (previous != selected) {
            animatePill(target)
        }
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), (dp(46f) * heightScale).toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        computeCells()
        revealSelected()
        selectedCell()?.let { pill.set(it) }
    }

    private fun computeCells() {
        cells.clear()
        if (width == 0) return
        val hideWidth = if (showHide) dp(52f) else 0f
        hideCell.set(width - hideWidth, 0f, width.toFloat(), height.toFloat())
        val micWidth = if (showMic) dp(52f) else 0f
        micCell.set(hideCell.left - micWidth, 0f, hideCell.left, height.toFloat())
        var x = dp(6f)
        tabWidths(tabsRight - dp(8f)).forEach { w ->
            cells += RectF(x, dp(6f), x + w, height - dp(6f))
            x += w
        }
        // The widths add up to a tiny fraction more or less than the bar: only a whole pixel too much counts.
        maxScroll = (x + dp(2f) - tabsRight).takeIf { it >= 1f } ?: 0f
        scroll = scroll.coerceIn(0f, maxScroll)
        a11y.invalidateRoot()
    }

    /**
     * The tabs share [area] evenly as long as each is wide enough for a finger and for its label (a
     * smaller one if need be). Otherwise each gets what it needs, and what does not fit scrolls. The
     * even share may be a little narrower than a scrolling tab: on a screen of 320 dp the scan button
     * would otherwise be scrolled away although all five buttons fit.
     */
    private fun tabWidths(area: Float): List<Float> {
        if (tabs.isEmpty()) return emptyList()
        val even = if (spread) area / tabs.size else min(area / tabs.size, dp(92f))
        text.textSize = min(sp(9f), labelSize())
        if (even >= dp(MIN_EVEN_DP) && tabs.all { text.measureText(it.label.orEmpty()) <= even - dp(10f) }) return tabs.map { even }
        text.textSize = labelSize()
        val needed = tabs.map { (text.measureText(it.label.orEmpty()) + dp(20f)).coerceIn(dp(MIN_TAB_DP), dp(120f)) }
        val rest = max(0f, area - needed.sum()) / tabs.size
        return needed.map { if (spread) it + rest else min(it + rest, max(it, dp(92f))) }
    }

    /** Capped by the height of the tabs: large system fonts must not clip the label. */
    private fun labelSize() = min(sp(14f), (height - dp(12f)) * 0.5f)

    /** Scrolls the selected tab into view, clear of the soft edges. */
    private fun revealSelected() {
        val cell = cells.getOrNull(tabs.indexOfFirst { it.id == selected }) ?: return
        scroll = scroll.coerceAtMost(cell.left - dp(EDGE_DP)).coerceAtLeast(cell.right + dp(EDGE_DP) - tabsRight).coerceIn(0f, maxScroll)
    }

    /** One step of the arrows and of screen readers: the first tab cut off (or faded) at the right goes to the left end. */
    private fun scrollForward() = cells.firstOrNull { it.right + dp(EDGE_DP / 2) > scroll + tabsRight }?.let { scrollTabs(it.left - dp(EDGE_DP)) }

    /** The same back: the last tab cut off at the left goes to the right end. */
    private fun scrollBack() = cells.lastOrNull { it.left - dp(EDGE_DP / 2) < scroll }?.let { scrollTabs(it.right + dp(EDGE_DP) - tabsRight) }

    private fun scrollTabs(to: Float) {
        val target = to.coerceIn(0f, maxScroll)
        if (target == scroll) return
        scroll = target
        a11y.invalidateRoot()
        sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_SCROLLED)
        invalidate()
    }

    private fun selectedCell(): RectF? = tabs.indexOfFirst { it.id == selected }.takeIf { it >= 0 }?.let { cells.getOrNull(it) }?.let { inset(it) }

    private fun inset(cell: RectF) = RectF(cell.left + dp(3f), cell.top, cell.right - dp(3f), cell.bottom)

    private fun animatePill(target: RectF) {
        animator?.cancel()
        pillFrom = RectF(pill)
        pillTo = target
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 220
            interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
            addUpdateListener {
                val t = it.animatedValue as Float
                pill.set(
                    pillFrom.left + (pillTo.left - pillFrom.left) * t,
                    pillFrom.top,
                    pillFrom.right + (pillTo.right - pillFrom.right) * t,
                    pillFrom.bottom,
                )
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(palette.tabBar)
        // Not in the block: there `height` is that of the canvas, the whole window.
        val bottom = height.toFloat()
        canvas.withSave {
            if (maxScroll > 0) clipRect(0f, 0f, tabsRight, bottom)
            translate(-scroll, 0f)
            drawTabs(this)
        }
        if (scroll > 0f) drawEdge(canvas, 0f, 1f)
        if (scroll < maxScroll) drawEdge(canvas, tabsRight, -1f)
        if (showMic) {
            // Like Gboard: the microphone sits in a round key-coloured bubble.
            fill.color = palette.key
            canvas.drawCircle(micCell.centerX(), micCell.centerY(), dp(20f), fill)
            if (pressedIndex == MIC) {
                fill.color = palette.pressed
                canvas.drawCircle(micCell.centerX(), micCell.centerY(), dp(20f), fill)
            }
            drawIcon(canvas, R.drawable.kb_mic, micCell.centerX(), micCell.centerY(), dp(24f), palette.tabText)
        }
        if (showHide) {
            if (pressedIndex == HIDE) {
                fill.color = palette.pressed
                canvas.drawCircle(hideCell.centerX(), hideCell.centerY(), dp(18f), fill)
            }
            drawIcon(canvas, R.drawable.kb_hide, hideCell.centerX(), hideCell.centerY(), dp(26f), palette.tabText)
        }
    }

    private fun drawTabs(canvas: Canvas) {
        if (!pill.isEmpty) {
            fill.color = palette.accent
            canvas.drawRoundRect(pill, pill.height() / 2, pill.height() / 2, fill)
        }
        tabs.forEachIndexed { i, tab ->
            val cell = cells.getOrNull(i) ?: return@forEachIndexed
            val active = tab.id == selected && pill.contains(cell.centerX(), cell.centerY())
            val color = if (active) palette.accentText else palette.tabText
            if (pressedIndex == i && !active) {
                fill.color = palette.pressed
                canvas.drawRoundRect(inset(cell), cell.height() / 2, cell.height() / 2, fill)
            }
            val icon = tab.icon
            if (icon != null && tab.label == null) {
                drawIcon(canvas, icon, cell.centerX(), cell.centerY(), dp(22f), color)
            } else {
                text.color = color
                text.textSize = labelSize()
                // Scrolling tabs are made to measure, with 20 dp around the label.
                val room = cell.width() - dp(if (maxScroll > 0f) 19f else 10f)
                val label = tab.label.orEmpty()
                while (text.measureText(label) > room && text.textSize > sp(9f)) text.textSize = max(sp(9f), text.textSize - 1f)
                val shown = TextUtils.ellipsize(label, text, room, TextUtils.TruncateAt.END).toString()
                canvas.drawText(shown, cell.centerX(), cell.centerY() - (text.descent() + text.ascent()) / 2, text)
            }
        }
    }

    /**
     * The tabs fade out at [x], with an arrow: more follow there. The arrow is needed where the last
     * tab ends right at the edge. [direction] 1 = at the left end, -1 = at the right.
     */
    private fun drawEdge(canvas: Canvas, x: Float, direction: Float) {
        val width = dp(EDGE_DP)
        val clear = palette.tabBar and 0x00FFFFFF
        // Plain below the arrow, then it fades.
        val shader = edgeShader ?: LinearGradient(0f, 0f, width, 0f, intArrayOf(palette.tabBar, palette.tabBar, clear), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP).also { edgeShader = it }
        edge.shader = shader
        arrow.color = palette.tabText
        arrow.strokeWidth = dp(2f)
        val bottom = height.toFloat()
        val middle = bottom / 2
        canvas.withTranslation(x) {
            scale(direction, 1f)
            drawRect(0f, 0f, width, bottom, edge)
            drawLine(dp(3f), middle, dp(7f), middle - dp(4f), arrow)
            drawLine(dp(3f), middle, dp(7f), middle + dp(4f), arrow)
        }
    }

    private fun drawIcon(canvas: Canvas, @DrawableRes res: Int, cx: Float, cy: Float, size: Float, color: Int) {
        val drawable = icons.getOrPut(res) { ContextCompat.getDrawable(context, res)!!.mutate() }
        val half = (size / 2).toInt()
        drawable.setBounds(cx.toInt() - half, cy.toInt() - half, cx.toInt() + half, cy.toInt() + half)
        drawable.setTint(color)
        drawable.draw(canvas)
    }

    override fun dispatchHoverEvent(event: MotionEvent): Boolean = a11y.dispatchHoverEvent(event) || super.dispatchHoverEvent(event)

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressedIndex = hit(event.x)
                if (pressedIndex != NONE) onPress?.invoke()
                if (pressedIndex == HIDE) postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
                dragX = event.x
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && maxScroll > 0f && dragX < tabsRight && abs(event.x - dragX) > touchSlop) {
                    dragging = true
                    dragX = event.x
                    dragScroll = scroll
                    // No tap any more, wherever the finger is lifted.
                    pressedIndex = NONE
                    invalidate()
                }
                if (dragging) scrollTabs(dragScroll + dragX - event.x)
            }
            MotionEvent.ACTION_UP -> {
                dragging = false
                removeCallbacks(longPress)
                val index = hit(event.x)
                if (index == pressedIndex) {
                    when {
                        index == HIDE -> onHide?.invoke()
                        index == MIC -> onMic?.invoke()
                        index == MORE_LEFT -> scrollBack()
                        index == MORE_RIGHT -> scrollForward()
                        index >= 0 -> onTab?.invoke(tabs[index].id)
                    }
                }
                pressedIndex = NONE
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                dragging = false
                removeCallbacks(longPress)
                pressedIndex = NONE
                invalidate()
            }
        }
        return true
    }

    private fun hit(x: Float): Int {
        if (showHide && x >= hideCell.left) return HIDE
        if (scroll < maxScroll && x >= tabsRight - dp(ARROW_DP) && x < tabsRight + dp(4f)) return MORE_RIGHT
        if (scroll > 0f && x < dp(ARROW_DP)) return MORE_LEFT
        if (showMic && x >= micCell.left && x < micCell.right) return MIC
        return cells.indexOfFirst { x + scroll >= it.left && x + scroll < it.right }.takeIf { it >= 0 } ?: NONE
    }

    private fun dp(value: Float) = value * resources.displayMetrics.density

    private fun sp(value: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)

    /** The part of tab [index] that can be seen; empty if it is scrolled away. */
    private fun visiblePart(index: Int): Rect {
        val cell = cells.getOrNull(index) ?: return Rect()
        val part = RectF(cell).apply { offset(-scroll, 0f) }
        return if (part.intersect(0f, 0f, tabsRight, height.toFloat())) Rect().also(part::roundOut) else Rect()
    }

    /**
     * Virtual ids: tab index, [KeyDescriber.MIC], [KeyDescriber.HIDE]; double tap acts like a tap. Tabs
     * scrolled away are no nodes: like a list, the bar offers to scroll instead.
     */
    private inner class TabBarAccessibility : ExploreByTouchHelper(this) {
        override fun getVirtualViewAt(x: Float, y: Float): Int = when (val index = hit(x)) {
            HIDE -> KeyDescriber.HIDE
            MIC -> KeyDescriber.MIC
            NONE, MORE_LEFT, MORE_RIGHT -> INVALID_ID
            else -> index
        }

        override fun getVisibleVirtualViews(virtualViewIds: MutableList<Int>) {
            for (i in tabs.indices) if (!visiblePart(i).isEmpty) virtualViewIds += i
            if (showMic) virtualViewIds += KeyDescriber.MIC
            if (showHide) virtualViewIds += KeyDescriber.HIDE
        }

        @Suppress("DEPRECATION") // setBoundsInParent: ExploreByTouchHelper computes the screen bounds from it.
        override fun onPopulateNodeForVirtualView(virtualViewId: Int, node: AccessibilityNodeInfoCompat) {
            val bounds = Rect()
            node.className = Button::class.java.name
            when (virtualViewId) {
                KeyDescriber.MIC -> {
                    node.contentDescription = describer.tabBarExtra(KeyDescriber.MIC)
                    micCell.roundOut(bounds)
                }
                KeyDescriber.HIDE -> {
                    node.contentDescription = describer.tabBarExtra(KeyDescriber.HIDE)
                    hideCell.roundOut(bounds)
                    // A long press opens the settings.
                    node.addAction(AccessibilityActionCompat(AccessibilityNodeInfoCompat.ACTION_LONG_CLICK, describer.tab(Tab(Tabs.TOOL_SETTINGS, null))))
                }
                else -> {
                    val tab = tabs.getOrNull(virtualViewId)
                    node.contentDescription = tab?.let(describer::tab).orEmpty()
                    node.isSelected = tab != null && tab.id == selected
                    bounds.set(visiblePart(virtualViewId))
                    // Next to the bar, or the helper would take it for visible (under the microphone).
                    if (bounds.isEmpty) bounds.set(width, 0, width + 1, height)
                }
            }
            node.setBoundsInParent(bounds)
            node.addAction(AccessibilityActionCompat.ACTION_CLICK)
        }

        override fun onPopulateNodeForHost(node: AccessibilityNodeInfoCompat) {
            if (maxScroll == 0f) return
            node.isScrollable = true
            if (scroll < maxScroll) node.addAction(AccessibilityActionCompat.ACTION_SCROLL_FORWARD)
            if (scroll > 0f) node.addAction(AccessibilityActionCompat.ACTION_SCROLL_BACKWARD)
        }

        override fun onPopulateEventForHost(event: AccessibilityEvent) {
            event.isScrollable = maxScroll > 0f
            event.scrollX = scroll.toInt()
            event.maxScrollX = maxScroll.toInt()
        }

        override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean {
            when {
                action == AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD && scroll < maxScroll -> scrollForward()
                action == AccessibilityNodeInfoCompat.ACTION_SCROLL_BACKWARD && scroll > 0f -> scrollBack()
                else -> return super.performAccessibilityAction(host, action, args)
            }
            return true
        }

        override fun onPerformActionForVirtualView(virtualViewId: Int, action: Int, arguments: Bundle?): Boolean {
            val done = when (action) {
                AccessibilityNodeInfoCompat.ACTION_CLICK -> {
                    when (virtualViewId) {
                        KeyDescriber.MIC -> if (showMic) onMic?.let { onPress?.invoke(); it() } else null
                        KeyDescriber.HIDE -> if (showHide) onHide?.let { onPress?.invoke(); it() } else null
                        else -> tabs.getOrNull(virtualViewId)?.let { tab -> onTab?.let { onPress?.invoke(); it(tab.id) } }
                    } != null
                }
                AccessibilityNodeInfoCompat.ACTION_LONG_CLICK -> virtualViewId == KeyDescriber.HIDE && onHideLongPress?.invoke() != null
                else -> false
            }
            if (done) {
                sendEventForVirtualView(virtualViewId, AccessibilityEvent.TYPE_VIEW_CLICKED)
                invalidateVirtualView(virtualViewId)
            }
            return done
        }
    }

    private companion object {
        const val NONE = -2
        const val HIDE = -1
        const val MIC = -3
        const val MORE_LEFT = -4
        const val MORE_RIGHT = -5

        /** Smallest width of the tabs side by side; narrower ones scroll, at least [MIN_TAB_DP] wide each. */
        const val MIN_EVEN_DP = 40f
        const val MIN_TAB_DP = 48f

        /** Width of the soft edge. */
        const val EDGE_DP = 20f

        /** Where a tap hits the arrow at an end; narrow, it takes the edge of a tab's button. */
        const val ARROW_DP = 12f
    }
}
