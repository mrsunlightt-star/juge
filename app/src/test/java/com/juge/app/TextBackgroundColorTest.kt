package com.juge.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import com.juge.app.data.AppPrefs
import com.juge.app.data.ColorPresets
import com.juge.app.data.UserColorPresets
import com.juge.app.data.WidgetStyle
import com.juge.app.ui.adjust.countChangedGroups
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 文字背景色（逐行文字底色）的回归用例。
 *
 * 覆盖四条链路：JSON 往返 / 旧存档缺省透明、渲染确实垫出底色、保存条把改动归入颜色组、
 * 颜色预设可增删且「无背景」透明项始终在列。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TextBackgroundColorTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun `文字背景色随 JSON 往返_旧存档缺省为透明`() {
        val highlight = 0xFFFFF2A8.toInt()
        val style = WidgetStyle.DEFAULT.copy(textBackgroundColor = highlight)
        assertEquals(highlight, WidgetStyle.fromJsonString(style.toJsonString()).textBackgroundColor)

        val legacy = JSONObject(WidgetStyle.DEFAULT.toJsonString())
            .apply { remove("textBackgroundColor") }
            .toString()
        assertEquals(
            "旧存档没有文字背景色字段时必须读成透明（不画底色）",
            Color.TRANSPARENT,
            WidgetStyle.fromJsonString(legacy).textBackgroundColor,
        )
    }

    @Test
    fun `文字背景色参与缓存指纹`() {
        val plain = WidgetStyle.DEFAULT
        val highlighted = plain.copy(textBackgroundColor = 0xFFFFF2A8.toInt())
        assertNotEquals(plain.cacheFingerprint(), highlighted.cacheFingerprint())
    }

    @Test
    fun `文字背景色计入保存条颜色组`() {
        val base = WidgetStyle.DEFAULT
        val changed = base.copy(textBackgroundColor = 0xFFFFF2A8.toInt())
        assertEquals(1, countChangedGroups(base, changed, "同一句", "同一句"))
        // 与字体色一起改仍只计颜色这一组
        val both = changed.copy(fontColor = 0xFF2563EB.toInt())
        assertEquals(1, countChangedGroups(base, both, "同一句", "同一句"))
    }

    @Test
    fun `文字背景色在卡片上画出底色_透明时不画`() {
        val content = "生活不止眼前的苟且，还有诗和远方的田野。"
        val highlight = 0xFFFFF2A8.toInt()
        val transparent = render(context, WidgetStyle.DEFAULT.copy(textBackgroundColor = Color.TRANSPARENT), content)
        val highlighted = render(context, WidgetStyle.DEFAULT.copy(textBackgroundColor = highlight), content)
        try {
            assertEquals("透明文字背景不应画出任何目标色像素", 0, countColor(transparent, highlight))
            val painted = countColor(highlighted, highlight)
            assertTrue("设置文字背景色后应画出足够面积的底色，实际 $painted 像素", painted > 500)
        } finally {
            transparent.recycle()
            highlighted.recycle()
        }
    }

    @Test
    fun `文字背景色预设可增删且透明无背景始终在列`() {
        AppPrefs.migrateLegacyIfNeeded(context)
        AppPrefs.user(context).edit().clear().commit()

        val builtIns = ColorPresets.TEXT_BACKGROUND_COLORS.map(Color::parseColor)
        val initial = UserColorPresets.textBackgroundColors(context)
        assertEquals(builtIns, initial)
        assertEquals(
            "文字背景色预设必须包含一个全透明的「无背景」",
            Color.TRANSPARENT,
            initial.first(),
        )

        val custom = Color.parseColor("#123456")
        assertTrue(custom in UserColorPresets.addTextBackgroundColor(context, custom))
        UserColorPresets.deleteTextBackgroundColor(context, custom)
        assertTrue(custom !in UserColorPresets.textBackgroundColors(context))
        // 删内置色不影响字体色 / 卡片背景色各自独立的预设栏
        assertEquals(ColorPresets.FONT_COLORS.map(Color::parseColor), UserColorPresets.fontColors(context))
        assertEquals(
            ColorPresets.BACKGROUND_COLORS.map(Color::parseColor),
            UserColorPresets.backgroundColors(context),
        )
    }

    private fun render(context: Context, style: WidgetStyle, content: String): Bitmap =
        WidgetCanvasRenderer.render(
            context = context,
            widthDp = 250,
            heightDp = 110,
            content = content,
            style = style,
        )

    private fun countColor(bitmap: Bitmap, target: Int): Int {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return pixels.count { it == target }
    }
}
