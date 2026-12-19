package com.juge.app

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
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

/**
 * 2026-12-19 回归：毛绒森林 / 萌宠乐园的正文与出处必须留在奶油面板内。
 *
 * - 出处固定在安全区最底一行右端；右下角有小羊 / 毛绒小人时退到装饰物左侧，不压装饰；
 * - 正文末行遇到装饰块或出处时同样让位，不再把字写到面板外的透明花边上；
 * - 萌宠乐园 4×2 宽版素材右下角同样有毛绒小人（2026-12-19 实测），出处同样停在它左侧。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlushPetSourcePlacementTest {

    private val context = RuntimeEnvironment.getApplication()
    private val source = "刘慈欣《三体》"

    private data class Case(
        val presetId: String,
        val widthDp: Int,
        val heightDp: Int,
        val left: Float,
        val right: Float,
        val top: Float,
        val bottom: Float,
        val hasObstacle: Boolean,
    )

    private val cases = listOf(
        Case("p_plush_forest", 250, 250, 0.07f, 0.92f, 0.29f, 0.825f, hasObstacle = true),
        Case("p_plush_forest", 250, 110, 0.06f, 0.94f, 0.36f, 0.88f, hasObstacle = true),
        Case("p_pet_park", 250, 250, 0.08f, 0.92f, 0.38f, 0.78f, hasObstacle = true),
        Case("p_pet_park", 250, 110, 0.08f, 0.92f, 0.38f, 0.89f, hasObstacle = true),
    )

    @Test
    fun `两款风格的正文安全区回到奶油面板内并记录右下装饰块`() {
        for (case in cases) {
            val style = WidgetStyle.PRESETS.single { it.presetId == case.presetId }
            val bitmap = render(case, "", source = "")
            try {
                val box = textBoxOf(case, style, bitmap)
                val label = "${case.presetId} ${case.widthDp}x${case.heightDp}"
                assertEquals("$label 左边", case.left, box.left / bitmap.width, 0.001f)
                assertEquals("$label 右边", case.right, (box.left + box.width) / bitmap.width, 0.001f)
                assertEquals("$label 上边", case.top, box.top / bitmap.height, 0.001f)
                assertEquals("$label 下边", case.bottom, (box.top + box.height) / bitmap.height, 0.001f)
                assertEquals("$label 装饰块数量", case.hasObstacle, box.obstacles.isNotEmpty())
            } finally {
                bitmap.recycle()
            }
        }
    }

    @Test
    fun `出处位于安全区最底一行 靠近右下装饰但停在装饰左侧`() {
        for (case in cases) {
            val style = WidgetStyle.PRESETS.single { it.presetId == case.presetId }
            val withoutSource = render(case, "短句一行。", source = "")
            val withSource = render(case, "短句一行。", source = source)
            try {
                val box = textBoxOf(case, style, withoutSource)
                val diff = diffBounds(withoutSource, withSource)
                val label = "${case.presetId} ${case.widthDp}x${case.heightDp}"
                assertTrue("$label 应画出出处", diff != null)
                val bounds = diff!!

                // 出处完整落在安全区里、且在最底一行
                assertTrue("$label 出处左边越界 ${bounds.left}", bounds.left >= box.left - 2f)
                assertTrue("$label 出处右边越界 ${bounds.right}", bounds.right <= box.left + box.width + 2f)
                assertTrue("$label 出处下边越界 ${bounds.bottom}", bounds.bottom <= box.top + box.height + 2f)
                assertTrue(
                    "$label 出处应落在最底一行附近：${bounds.bottom}/${box.top + box.height}",
                    bounds.bottom >= box.top + box.height - 0.10f * withoutSource.height,
                )

                // 出处每一笔墨迹都落在不透明卡面内，绝不进入透明花边
                for (y in bounds.top.toInt()..bounds.bottom.toInt()) {
                    for (x in bounds.left.toInt()..bounds.right.toInt()) {
                        if (withoutSource.getPixel(x, y) != withSource.getPixel(x, y)) {
                            assertTrue(
                                "$label 出处墨迹掉进透明区 ($x,$y) alpha=${Color.alpha(withoutSource.getPixel(x, y))}",
                                Color.alpha(withoutSource.getPixel(x, y)) > 200,
                            )
                        }
                    }
                }

                if (case.hasObstacle) {
                    val obstacle = box.obstacles.single()
                    assertTrue(
                        "$label 出处压到了右下装饰：出处右沿 ${bounds.right}，装饰左沿 ${obstacle.left}",
                        bounds.right <= obstacle.left,
                    )
                } else {
                    // 宽版萌宠乐园右下角没有小动物：出处贴安全区右端
                    assertTrue(
                        "$label 无装饰时应靠近右下角，实际出处右沿 ${bounds.right}",
                        bounds.right >= box.left + box.width - 0.05f * withoutSource.width,
                    )
                }
            } finally {
                withoutSource.recycle()
                withSource.recycle()
            }
        }
    }

    @Test
    fun `长正文与出处都不穿透到透明区也不压右下装饰`() {
        for (case in cases) {
            val style = WidgetStyle.PRESETS.single { it.presetId == case.presetId }
            val blank = render(case, "", source = "")
            val filled = render(case, RenderCases.LONG_TEXT, source = source)
            try {
                val box = textBoxOf(case, style, blank)
                val obstacles: List<RectF> = box.obstacles
                var changed = 0
                var violations = 0
                for (y in 0 until blank.height) {
                    for (x in 0 until blank.width) {
                        if (blank.getPixel(x, y) == filled.getPixel(x, y)) continue
                        changed++
                        if (Color.alpha(blank.getPixel(x, y)) <= 200) violations++
                        for (obs in obstacles) {
                            if (x >= obs.left && x <= obs.right && y >= obs.top && y <= obs.bottom) {
                                violations++
                            }
                        }
                    }
                }
                assertTrue("${case.presetId} 应画出正文与出处", changed > 500)
                assertEquals(
                    "${case.presetId} ${case.widthDp}x${case.heightDp} 有文字压到透明区或右下装饰",
                    0,
                    violations,
                )
            } finally {
                blank.recycle()
                filled.recycle()
            }
        }
    }

    private fun render(case: Case, content: String, source: String): Bitmap {
        val style = WidgetStyle.PRESETS.single { it.presetId == case.presetId }
        return WidgetCanvasRenderer.render(
            context = context,
            widthDp = case.widthDp,
            heightDp = case.heightDp,
            content = content,
            style = style,
            source = source,
        )
    }

    private fun textBoxOf(case: Case, style: WidgetStyle, bitmap: Bitmap): CardTextRenderer.TextBox {
        val scene = RenderScene(
            context = context,
            content = "",
            style = style,
            scale = context.resources.displayMetrics.density,
            densityScale = bitmap.width / case.widthDp.toFloat(),
            targetWidth = bitmap.width,
            targetHeight = bitmap.height,
            bitmap = bitmap,
        )
        return CardTextRenderer.textBoxFor(scene)
    }

    private data class Bounds(val left: Float, val top: Float, val right: Float, val bottom: Float)

    /** 同一正文下有无出处两张图逐像素比对，只圈出出处新增墨迹的范围 */
    private fun diffBounds(a: Bitmap, b: Bitmap): Bounds? {
        var minX = Int.MAX_VALUE
        var minY = Int.MAX_VALUE
        var maxX = -1
        var maxY = -1
        for (y in 0 until a.height) {
            for (x in 0 until a.width) {
                val c0 = a.getPixel(x, y)
                val c1 = b.getPixel(x, y)
                val diff = kotlin.math.abs(Color.red(c0) - Color.red(c1)) +
                    kotlin.math.abs(Color.green(c0) - Color.green(c1)) +
                    kotlin.math.abs(Color.blue(c0) - Color.blue(c1))
                if (diff > 30) {
                    if (x < minX) minX = x
                    if (y < minY) minY = y
                    if (x > maxX) maxX = x
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < 0) return null
        return Bounds(minX.toFloat(), minY.toFloat(), maxX.toFloat(), maxY.toFloat())
    }
}
