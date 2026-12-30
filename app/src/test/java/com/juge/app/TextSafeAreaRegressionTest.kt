package com.juge.app

import android.graphics.Bitmap
import android.graphics.Color
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetFont
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.CardTextRenderer
import com.juge.app.render.RenderScene
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * 2026-12-19 回归：正文必须留在各风格自己的文字安全区内，不得越出可见组件进入透明区，
 * 也不得盖到 NOTE / 底部签条等装饰物上。
 *
 * 前一轮「整框满版」把 textBoxFor 统一成 outerRect，导致蓝色便签的正文压到 NOTE
 * 标题和底部签条上；这里锁住恢复后的安全区几何与真实渲染边界。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TextSafeAreaRegressionTest {

    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun `所有预设在两种尺寸下的正文区都不越出组件边界`() {
        for (style in WidgetStyle.PRESETS) {
            for ((w, h) in listOf(250 to 110, 250 to 250)) {
                val scene = RenderScene(
                    context = context,
                    content = "",
                    style = style,
                    scale = 1f,
                    densityScale = 1f,
                    targetWidth = w,
                    targetHeight = h,
                    bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888),
                )
                try {
                    val box = CardTextRenderer.textBoxFor(scene)
                    val label = "${style.presetId} ${w}x$h"
                    assertTrue("$label 左边越出组件：${box.left}", box.left >= 0f)
                    assertTrue("$label 上边越出组件：${box.top}", box.top >= 0f)
                    assertTrue(
                        "$label 右边越出组件：${box.left + box.width} > $w",
                        box.left + box.width <= w + 0.01f,
                    )
                    assertTrue(
                        "$label 下边越出组件：${box.top + box.height} > $h",
                        box.top + box.height <= h + 0.01f,
                    )
                } finally {
                    scene.bitmap.recycle()
                }
            }
        }
    }

    @Test
    fun `默认分支正文安全区四边统一为 5dp`() {
        val shapes = listOf(
            WidgetShape.RECTANGLE,
            WidgetShape.HANDBOOK_TAPE,
            WidgetShape.TORN_PAPER,
            WidgetShape.ELLIPSE,
        )
        for (shape in shapes) {
            val bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
            val scene = RenderScene(
                context = context,
                content = "",
                style = WidgetStyle(shape = shape),
                scale = 1f,
                densityScale = 3f,
                targetWidth = 750,
                targetHeight = 330,
                bitmap = bitmap,
            )
            try {
                val box = CardTextRenderer.textBoxFor(scene)
                assertEquals("$shape 左边距", 15f, box.left, 0.001f)
                assertEquals("$shape 右边距", 735f, box.left + box.width, 0.001f)
                assertEquals("$shape 上边距", 15f, box.top, 0.001f)
                assertEquals("$shape 下边距", 315f, box.top + box.height, 0.001f)
            } finally {
                bitmap.recycle()
            }
        }
    }

    @Test
    fun `蓝色便签的正文避开装饰区`() {
        // 蓝色便签：顶部 NOTE 高，底部米白签条高，正文只在中间蓝面内、左右 8%。
        val blueNote = WidgetStyle.PRESETS.single { it.presetId == "p_blue_note" }
        val blueBox = boxOf(blueNote, 250, 110)
        val footerH = 110f * (76f / 363f)
        val headerH = footerH * 0.85f
        assertEquals(0.08f, blueBox.left / 250f, 0.001f)
        assertEquals(0.92f, (blueBox.left + blueBox.width) / 250f, 0.001f)
        assertTrue("蓝色便签正文上沿压到 NOTE 标题：${blueBox.top}", blueBox.top >= headerH)
        assertTrue(
            "蓝色便签正文下沿越进底部签条：${blueBox.top + blueBox.height}",
            blueBox.top + blueBox.height <= 110f - footerH,
        )
    }

    @Test
    fun `蓝色便签渲染出的文字墨迹不越出安全区`() {
        for (presetId in listOf("p_blue_note")) {
            val style = WidgetStyle.PRESETS.single { it.presetId == presetId }
            val blank = WidgetCanvasRenderer.render(context, 250, 110, "", style)
            val longBody = "生活不止眼前的苟且，还有诗和远方的田野。".repeat(6)
            val filled = WidgetCanvasRenderer.render(context, 250, 110, longBody, style)
            try {
                val densityScale = blank.width / 250f
                val scene = RenderScene(
                    context = context,
                    content = "",
                    style = style,
                    scale = context.resources.displayMetrics.density,
                    densityScale = densityScale,
                    targetWidth = blank.width,
                    targetHeight = blank.height,
                    bitmap = blank,
                )
                val box = CardTextRenderer.textBoxFor(scene)
                var outside = 0
                var total = 0
                var minX = Int.MAX_VALUE
                var minY = Int.MAX_VALUE
                var maxX = -1
                var maxY = -1
                val headerBottom = blank.height * (76f / 363f) * 0.85f
                val footerTop = blank.height * (1f - 76f / 363f)
                val bodyLeft = box.left - 2f
                val bodyRight = box.left + box.width + 2f
                for (y in 0 until blank.height) {
                    for (x in 0 until blank.width) {
                        val a = blank.getPixel(x, y)
                        val b = filled.getPixel(x, y)
                        val diff = abs(Color.red(a) - Color.red(b)) +
                            abs(Color.green(a) - Color.green(b)) +
                            abs(Color.blue(a) - Color.blue(b))
                        if (diff > 40) {
                            total++
                            // 不许画到透明区
                            val transparent = Color.alpha(a) <= 200
                            // 不许压到蓝色便签的 NOTE 标题栏 / 底部签条，也不许越过纸张左右安全边
                            val blueNoteDecoration = presetId == "p_blue_note" && (
                                y < headerBottom - 2f || y > footerTop + 2f ||
                                    x < bodyLeft || x > bodyRight
                                )
                            if (transparent || blueNoteDecoration) {
                                outside++
                                if (x < minX) minX = x
                                if (y < minY) minY = y
                                if (x > maxX) maxX = x
                                if (y > maxY) maxY = y
                            }
                        }
                    }
                }
                assertTrue("$presetId 应画出正文墨迹", total > 200)
                assertEquals(
                    "$presetId 有文字墨迹压到装饰区或透明区：outside=$outside " +
                        "diffBounds=($minX,$minY)-($maxX,$maxY)",
                    0,
                    outside,
                )
            } finally {
                blank.recycle()
                filled.recycle()
            }
        }
    }

    @Test
    fun `所有预设的正文都关闭字体首末行留白`() {
        // 2026-12-19 用户反馈：安卓端几乎所有组件正文上下都多出一截空白。
        // 根因是 StaticLayout 的 includePad 会在首行上方 / 末行下方补字体自带留白
        //（思源系列可达 0.6 倍字号以上），既占安全区又让行数预算少排一行。
        for (style in WidgetStyle.PRESETS) {
            for ((w, h) in listOf(250 to 110, 250 to 250)) {
                val box = boxOf(style, w, h)
                assertFalse(
                    "${style.presetId} ${w}x$h 仍开启 includeFontPad，正文上下会多出字体空白",
                    box.includeFontPad,
                )
            }
        }
    }

    @Test
    fun `思源字体预设顶部对齐时首行墨迹贴着安全区上沿`() {
        val sourceHanStyles = WidgetStyle.PRESETS.filter {
            it.font == WidgetFont.SOURCE_HAN_SANS || it.font == WidgetFont.SOURCE_HAN_SERIF
        }
        assertTrue("应覆盖到思源字体预设", sourceHanStyles.size >= 5)
        for (baseStyle in sourceHanStyles) {
            val style = baseStyle.copy(verticalAlign = "TOP")
            val blank = WidgetCanvasRenderer.render(context, 250, 250, "", style)
            val filled = WidgetCanvasRenderer.render(context, 250, 250, "晚安，做个好梦。", style)
            try {
                val densityScale = blank.width / 250f
                val scene = RenderScene(
                    context = context,
                    content = "",
                    style = style,
                    scale = context.resources.displayMetrics.density,
                    densityScale = densityScale,
                    targetWidth = blank.width,
                    targetHeight = blank.height,
                    bitmap = blank,
                )
                val box = CardTextRenderer.textBoxFor(scene)
                var inkTop = Int.MAX_VALUE
                for (y in 0 until blank.height) {
                    for (x in 0 until blank.width) {
                        val a = blank.getPixel(x, y)
                        val b = filled.getPixel(x, y)
                        val diff = abs(Color.red(a) - Color.red(b)) +
                            abs(Color.green(a) - Color.green(b)) +
                            abs(Color.blue(a) - Color.blue(b))
                        if (diff > 40 && y < inkTop) inkTop = y
                    }
                }
                assertTrue("${baseStyle.presetId} 应画出正文墨迹", inkTop != Int.MAX_VALUE)
                val gapDp = (inkTop - box.top) / densityScale
                assertTrue(
                    "${baseStyle.presetId} 首行到安全区上沿仍有 ${gapDp}dp 空白，超过 12dp",
                    gapDp <= 12f,
                )
            } finally {
                blank.recycle()
                filled.recycle()
            }
        }
    }

    private fun boxOf(style: WidgetStyle, w: Int, h: Int): CardTextRenderer.TextBox {
        val bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val scene = RenderScene(
            context = context,
            content = "",
            style = style,
            scale = 1f,
            densityScale = 1f,
            targetWidth = w,
            targetHeight = h,
            bitmap = bitmap,
        )
        return CardTextRenderer.textBoxFor(scene)
    }
}
