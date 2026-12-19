package com.juge.app

import android.graphics.Bitmap
import android.graphics.Color
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetStyle
import com.juge.app.render.CardTextRenderer
import com.juge.app.render.RenderScene
import org.junit.Assert.assertEquals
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
 * 也不得盖到 NOTE / 羽毛笔等装饰物上。
 *
 * 前一轮「整框满版」把 textBoxFor 统一成 outerRect，导致羽毛信纸的正文跑到纸外的
 * 透明区、蓝色便签压到 NOTE 标题上；这里锁住恢复后的安全区几何与真实渲染边界。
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
    fun `羽毛信纸与蓝色便签的正文避开装饰区`() {
        // 羽毛信纸：纸面四周透明；正文落纸内 x 10%~80% / y 16%~86%，右侧避开羽毛笔。
        val feather = WidgetStyle.PRESETS.single { it.presetId == "p_feather_letter" }
        val featherBox = boxOf(feather, 250, 110)
        assertEquals(0.10f, featherBox.left / 250f, 0.001f)
        assertEquals(0.80f, (featherBox.left + featherBox.width) / 250f, 0.001f)
        assertEquals(0.16f, featherBox.top / 110f, 0.001f)
        assertEquals(0.70f, featherBox.height / 110f, 0.001f)

        // 蓝色便签：顶部 NOTE + 信息钮高，底部米白签条高，正文只在中间蓝面内、左右 8%。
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
    fun `羽毛信纸与蓝色便签渲染出的文字墨迹不越出安全区`() {
        for (presetId in listOf("p_feather_letter", "p_blue_note")) {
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
                            // 不许画到透明区（羽毛信纸纸外透明）
                            val transparent = Color.alpha(a) <= 200
                            // 不许压到蓝色便签的 NOTE 标题栏 / 底部签条，也不许越过纸张左右安全边
                            val blueNoteDecoration = presetId == "p_blue_note" && (
                                y < headerBottom - 2f || y > footerTop + 2f ||
                                    x < bodyLeft || x > bodyRight
                                )
                            // 羽毛笔在纸面右侧；正文不许越过右侧 80% 的避让边界
                            val featherDecoration = presetId == "p_feather_letter" &&
                                x > (blank.width * 0.80f).toInt()
                            if (transparent || blueNoteDecoration || featherDecoration) {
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
