package com.juge.app

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.PopupReminderRenderer
import com.juge.app.render.traits
import com.juge.app.ui.adjust.canAdjustCardCorner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 弹窗提醒（`p_popup_reminder`）：设计稿 `弹窗提醒.svg` 是 250×120 的画布，
 * 白色圆角窗口卡 + 顶部 #0FA463 标题栏 + 栏内红 / 黄 / 白三颗圆点。纯代码绘制（路线 A）。
 *
 * 本文件锁住产品要求的三件事：**归类经典风格、默认 4×2**；
 * **绿色标题栏不被正文压住**；**三颗圆点按设计稿位置落位且始终是正圆**。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PopupReminderStyleTest {

    private val context = RuntimeEnvironment.getApplication()
    private val style: WidgetStyle = WidgetStyle.PRESETS.single { it.presetId == "p_popup_reminder" }

    private fun render(widthDp: Int, heightDp: Int, content: String = ""): Bitmap =
        WidgetCanvasRenderer.render(context, widthDp, heightDp, content, style)

    @Test
    fun `弹窗提醒归类经典风格且默认四比二`() {
        assertNotNull(
            "弹窗提醒应出现在经典风格行",
            WidgetStyle.CLASSIC_PRESETS.firstOrNull { it.first == "弹窗提醒" },
        )
        assertEquals(
            "p_popup_reminder",
            WidgetStyle.CLASSIC_PRESETS.single { it.first == "弹窗提醒" }.second.presetId,
        )
        assertEquals(WidgetDisplaySize.WIDE_4X2, style.bestDisplaySize)
        assertEquals(WidgetShape.POPUP_REMINDER, style.shape)
        assertTrue("弹窗提醒是会员风格", WidgetStyle.isProPreset(style))
        assertEquals("弹窗提醒", WidgetStyle.presetDisplayName(style))
        // 无素材：卡面、标题栏与圆点全部由代码绘制
        assertNull(style.presetImageResName)
        assertNull(style.presetImageResNameSquare)
    }

    @Test
    fun `白卡可换色且卡角可调`() {
        assertEquals(Color.WHITE, style.backgroundColor)
        assertEquals(5f, style.cornerRadiusDp, 0.001f) // 设计稿 rx=5 / 250
        assertFalse("设计稿没有投影滤镜", style.showCardShadow)
        assertFalse("白卡满幅铺开，不依赖透明外圈", WidgetShape.POPUP_REMINDER.traits().transparentCard)
        assertTrue("卡面可换色", WidgetStyle.supportsBackgroundColor(WidgetShape.POPUP_REMINDER))
        assertFalse(WidgetStyle.hasTextAreaBackground(WidgetShape.POPUP_REMINDER))
        assertTrue(canAdjustCardCorner(WidgetShape.POPUP_REMINDER))
        assertFalse(WidgetShape.POPUP_REMINDER.traits().forcesSquareCorners)
    }

    @Test
    fun `标题栏与圆点按设计稿比例落位`() {
        val outer = RectF(0f, 0f, 250f, 120f)
        val bar = PopupReminderRenderer.titleBarRect(outer)
        assertEquals(0f, bar.top, 0.01f)
        assertEquals(14f, bar.bottom, 0.01f)

        val expectedCenters = listOf(8.5f to 7.5f, 19.5f to 7.5f, 30.5f to 7.5f)
        expectedCenters.forEachIndexed { index, (cx, cy) ->
            val (actualX, actualY) = PopupReminderRenderer.dotCenter(index, outer)
            assertEquals(cx, actualX, 0.01f)
            assertEquals(cy, actualY, 0.01f)
        }
        assertEquals(7f, PopupReminderRenderer.dotDiameter(outer), 0.01f)
    }

    @Test
    fun `圆点在任何卡面比例下都是正圆`() {
        listOf(
            RectF(0f, 0f, 250f, 110f),
            RectF(0f, 0f, 250f, 250f),
        ).forEach { outer ->
            // 直径取宽高两者较小值换算，横向不会被拉成长椭圆
            val diameter = PopupReminderRenderer.dotDiameter(outer)
            assertTrue("圆点直径应为正数", diameter > 0f)
            val (x0, y0) = PopupReminderRenderer.dotCenter(0, outer)
            val (x1, _) = PopupReminderRenderer.dotCenter(1, outer)
            assertTrue("圆点间距应大于直径，避免叠在一起", (x1 - x0) > diameter)
        }
    }

    @Test
    fun `正文安全区落在标题栏下方且不越出卡面`() {
        val outer = RectF(0f, 0f, 250f, 110f)
        val bar = PopupReminderRenderer.titleBarRect(outer)
        val text = PopupReminderRenderer.textRect(outer)

        assertTrue("正文不能压到标题栏", text.top >= bar.bottom)
        assertTrue("正文左沿应在卡面内", text.left > outer.left)
        assertTrue("正文右沿应在卡面内", text.right < outer.right)
        assertTrue("正文下沿应在卡面内", text.bottom < outer.bottom)
        assertTrue("正文区应保留足够宽度", text.width() / outer.width() >= 0.80f)
        assertTrue("正文区应保留足够高度", text.height() / outer.height() >= 0.65f)
    }

    @Test
    fun `渲染出绿色标题栏与三颗圆点`() {
        val bitmap = render(250, 110, "生活不止眼前的苟且")
        try {
            // 标题栏：取栏内右侧空白处（圆点只占左侧 34/254）
            val barColor = bitmap.getPixel((bitmap.width * 0.85f).toInt(), (bitmap.height * 0.02f).toInt())
            assertEquals(255, Color.alpha(barColor))
            assertTrue("标题栏绿色通道应接近 #A4，实际 ${Color.green(barColor)}", kotlin.math.abs(Color.green(barColor) - 0xA4) <= 8)
            assertTrue("标题栏红通道应接近 #0F，实际 ${Color.red(barColor)}", Color.red(barColor) <= 40)

            // 三颗圆点：圆心处颜色依次是红 / 黄 / 白
            val outer = RectF(0f, 0f, 250f, 110f)
            val sx = bitmap.width / 250f
            val sy = bitmap.height / 110f
            val expected = listOf(
                Color.parseColor("#FC5151"),
                Color.parseColor("#F7B12E"),
                Color.WHITE,
            )
            expected.forEachIndexed { index, color ->
                val (cx, cy) = PopupReminderRenderer.dotCenter(index, outer)
                val px = bitmap.getPixel((cx * sx).toInt(), (cy * sy).toInt())
                assertTrue(
                    "第 ${index + 1} 颗圆点颜色不符，期望 #${Integer.toHexString(color)}，实际 #${Integer.toHexString(px)}",
                    kotlin.math.abs(Color.red(px) - Color.red(color)) <= 12 &&
                        kotlin.math.abs(Color.green(px) - Color.green(color)) <= 12 &&
                        kotlin.math.abs(Color.blue(px) - Color.blue(color)) <= 12,
                )
            }

            // 标题栏以下的卡面是白的（正文居中，取右下角空白处）
            val body = bitmap.getPixel((bitmap.width * 0.95f).toInt(), (bitmap.height * 0.95f).toInt())
            assertTrue("窗口面应为白色", Color.red(body) >= 245 && Color.green(body) >= 245 && Color.blue(body) >= 245)
        } finally {
            bitmap.recycle()
        }
    }
}
