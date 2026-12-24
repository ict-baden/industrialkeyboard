package de.ictbaden.industrialkeyboard.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.children
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.ictbaden.industrialkeyboard.AppLanguage
import de.ictbaden.industrialkeyboard.R
import de.ictbaden.industrialkeyboard.app.ErrorCodes
import de.ictbaden.industrialkeyboard.config.Appearance
import de.ictbaden.industrialkeyboard.config.KeyboardConfig
import de.ictbaden.industrialkeyboard.config.Languages
import de.ictbaden.industrialkeyboard.config.Symbology
import de.ictbaden.industrialkeyboard.config.ThemeMode
import de.ictbaden.industrialkeyboard.ime.KeyboardRenderer
import de.ictbaden.industrialkeyboard.ime.Page
import de.ictbaden.industrialkeyboard.layout.AlphaVariant
import de.ictbaden.industrialkeyboard.scanner.ScanRejection
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The message above the keys, with the real text widths on the smallest screen. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-w320dp-h534dp-hdpi")
class NoticeTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @After
    fun tearDown() = AppLanguage.apply(context, Languages.AUTO)

    private fun root(theme: ThemeMode = ThemeMode.LIGHT) = KeyboardRootView(context).apply {
        render(KeyboardRenderer.state(context, KeyboardConfig(appearance = Appearance(theme = theme)), Page.Alpha(AlphaVariant.TEXT), ShiftState.OFF, null))
    }

    private fun KeyboardRootView.layout() {
        measure(View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        layout(0, 0, measuredWidth, measuredHeight)
    }

    private val KeyboardRootView.notice get() = children.filterIsInstance<TextView>().single()

    @Test
    fun `every message fits above the keys and leaves them where they are`() {
        val longest = Symbology.entries.maxBy { it.label.length }
        for (scale in listOf(1f, 2f)) for (language in Languages.SUPPORTED) {
            RuntimeEnvironment.setFontScale(scale)
            AppLanguage.apply(context, language)
            val res = AppLanguage.localized(context).resources
            val messages = ScanRejection.entries.map { it.message(res, longest) } + "${res.getString(R.string.camera_failed)} (${ErrorCodes.CAMERA_FAILED})"
            val root = root().apply { layout() }
            val top = root.panelTop
            val height = root.height
            for (message in messages) {
                root.showNotice(message)
                root.layout()
                val notice = root.notice
                val at = "$language, font $scale: $message"
                assertEquals(message, root.noticeText)
                assertTrue("$at: ${notice.left}..${notice.right}, ${notice.top}..${notice.bottom}", notice.left >= 0 && notice.right <= root.width && notice.top >= 0 && notice.bottom <= top)
                val lines = notice.layout
                assertTrue("$at: not cut off", (0 until lines.lineCount).all { lines.getEllipsisCount(it) == 0 })
                assertTrue("$at: whole lines", lines.height <= notice.height - notice.paddingTop - notice.paddingBottom)
                assertEquals(at, top to height, root.panelTop to root.height)
            }
        }
    }

    @Test
    fun `readable in every theme`() {
        for (theme in listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.CONTRAST)) {
            val root = root(theme)
            root.showNotice("Text")
            val back = (root.notice.background as GradientDrawable).color!!.defaultColor
            val contrast = ColorUtils.calculateContrast(root.notice.currentTextColor, back)
            assertTrue("$theme: $contrast", contrast >= 7.0)
        }
    }
}
