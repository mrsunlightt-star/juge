package com.juge.app

import android.graphics.Bitmap
import android.graphics.Color
import com.juge.app.data.WidgetStyle
import com.juge.app.data.WidgetShape
import com.juge.app.render.CardTextRenderer
import com.juge.app.render.RenderScene
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * 2026-12-19 出处全风格统一规则：
 *
 * 1. 出处固定在组件内正文区的最底一行、紧贴可用右端；
 * 2. 右下角有装饰（鲸鱼 / 小人 / 星标 / 胶带 / 羽毛笔 / 梅枝 / 鲸影…）时停在装饰左侧，
 *    不覆盖装饰，也不再悬在装饰上方另占一行正文；
 * 3. 正文与出处互不重叠，正文遇到装饰块时只在纵向重叠的那一行收窄；
 * 4. 现代都市 / 情意绵绵的正文第一行重新铺满正文区宽度，不再整段缩窄在右侧留白。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SourceBottomRowLayoutTest {

    private val context = RuntimeEnvironment.getApplication()
    private val source = "卞之琳《断章》"
    private val body = "你站在桥上看风景，看风景人在楼上看你。明月装饰了你的窗子，你装饰了别人的梦。"
    private val sizes = listOf(250 to 110, 250 to 250)

    @Test
    fun `所有预设在两种尺寸下出处都落在最底一行并避开右下装饰`() {
        for (style in WidgetStyle.PRESETS) {
            for ((w, h) in sizes) {
                val label = "${style.presetId} ${w}x$h"
                val blank = render(style, w, h, "", "")
                val sourceOnly = render(style, w, h, "", source)
                val bodyOnly = render(style, w, h, body, "")
                val both = render(style, w, h, body, source)
                try {
                    val box = textBoxOf(style, w, h, blank)
                    val bounds = diffBounds(blank, sourceOnly)
                    assertNotNull("$label 应画出出处", bounds)
                    val b = bounds!!
                    val frame = box.sourceFrame ?: android.graphics.RectF(
                        box.left,
                        box.top,
                        box.left + box.width,
                        box.top + box.height,
                    )

                    // 出处完整落在正文安全区内，且贴着正文区最底一行
                    val tolX = 0.02f * blank.width
                    val tolY = 0.02f * blank.height
                    assertTrue("$label 出处左越界：${b.left} < ${frame.left}", b.left >= frame.left - tolX)
                    assertTrue(
                        "$label 出处右越界：${b.right} > ${frame.right}",
                        b.right <= frame.right + tolX,
                    )
                    assertTrue(
                        "$label 出处底边没有落在最底一行：${b.bottom}/${frame.bottom}",
                        b.bottom >= frame.bottom - 0.06f * blank.height,
                    )
                    assertTrue(
                        "$label 出处底边越出安全区：${b.bottom} > ${frame.bottom}",
                        b.bottom <= frame.bottom + tolY,
                    )

                    // 纵向落在右下装饰带里时，出处右端必须停在装饰左侧，并且尽量贴近装饰
                    var rightLimit = frame.right
                    for (obstacle in box.sourceObstacles) {
                        val overlaps = b.bottom > obstacle.top && b.top < obstacle.bottom
                        val onRight = (obstacle.left + obstacle.right) / 2f >= (frame.left + frame.right) / 2f
                        if (overlaps && onRight) {
                            assertTrue(
                                "$label 出处压到右下装饰：出处右沿 ${b.right}，装饰左沿 ${obstacle.left}",
                                b.right <= obstacle.left + 1f,
                            )
                            rightLimit = minOf(rightLimit, obstacle.left)
                        }
                    }
                    assertTrue(
                        "$label 出处没有贴到可用右端：右沿 ${b.right}，可用右端 $rightLimit",
                        b.right >= rightLimit - 0.06f * blank.width,
                    )
                    // 左下侧装饰（大眼猫咪的沙发、小猫咪的橘猫）同样要收窄出处左边界
                    for (obstacle in box.sourceObstacles) {
                        val overlaps = b.bottom > obstacle.top && b.top < obstacle.bottom
                        val onRight = (obstacle.left + obstacle.right) / 2f >= (frame.left + frame.right) / 2f
                        if (overlaps && !onRight) {
                            assertTrue(
                                "$label 出处压到左下装饰：出处左沿 ${b.left}，装饰右沿 ${obstacle.right}",
                                b.left >= obstacle.right - 1f,
                            )
                        }
                    }

                    // 正文与出处互不重叠：出处所在矩形区域内，带正文的渲染应与「只有出处」逐像素一致
                    assertTrue(
                        "$label 正文侵入出处区域",
                        samePixelsInRect(both, sourceOnly, b.left.toInt() - 2, b.top.toInt() - 2, b.right.toInt() + 2, b.bottom.toInt() + 2),
                    )

                    // 登记为正文障碍的装饰块，长正文也不能压进去
                    for (obstacle in box.obstacles) {
                        assertEquals(
                            "$label 正文压进装饰块 $obstacle",
                            0,
                            changedPixelsInRect(blank, bodyOnly, obstacle.left.toInt() + 1, obstacle.top.toInt() + 1, obstacle.right.toInt() - 1, obstacle.bottom.toInt() - 1),
                        )
                    }
                } finally {
                    blank.recycle()
                    sourceOnly.recycle()
                    bodyOnly.recycle()
                    both.recycle()
                }
            }
        }
    }

    @Test
    fun `现代都市与情意绵绵正文第一行重新铺满正文区宽度`() {
        for (presetId in listOf("p_modern_city", "p_romantic")) {
            val style = WidgetStyle.PRESETS.single { it.presetId == presetId }
            val blank = render(style, 250, 250, "", "")
            val both = render(style, 250, 250, body, source)
            try {
                val box = textBoxOf(style, 250, 250, blank)
                val bounds = diffBounds(blank, both)
                assertNotNull("$presetId 应画得出正文", bounds)
                val b = bounds!!
                // 第一行墨迹的横向跨度：取正文墨迹最上方一线，与整块正文区宽度对比
                val firstRow = firstLineInkBounds(blank, both, b.top.toInt())!!
                val lineWidth = firstRow.right - firstRow.left
                assertTrue(
                    "$presetId 第一行宽度只有 $lineWidth，正文区宽 ${box.width}，右侧仍被整体收窄",
                    lineWidth >= box.width * 0.80f,
                )
                assertTrue(
                    "$presetId 第一行右沿 ${firstRow.right} 没有接近正文区右沿 ${box.left + box.width}",
                    firstRow.right >= box.left + box.width * 0.90f,
                )
            } finally {
                blank.recycle()
                both.recycle()
            }
        }
    }

    @Test
    fun `蓝色鲸鱼 春天与小狗 2号卡片的出处与装饰同处最底一行`() {
        for ((presetId, size) in listOf(
            "p_blue_whale" to (250 to 110),
            "p_spring_dog" to (250 to 110),
            "p_card_no2" to (250 to 110),
        )) {
            val style = WidgetStyle.PRESETS.single { it.presetId == presetId }
            val blank = render(style, size.first, size.second, "", "")
            val sourceOnly = render(style, size.first, size.second, "", source)
            try {
                val box = textBoxOf(style, size.first, size.second, blank)
                val obstacle = box.sourceObstacles.single()
                val b = diffBounds(blank, sourceOnly)!!
                assertTrue("$presetId 出处应停在装饰左侧", b.right <= obstacle.left + 1f)
                assertTrue(
                    "$presetId 出处应处于装饰同一纵带的左侧，而不是悬在装饰上方：" +
                        "出处顶 ${b.top}，装饰顶 ${obstacle.top}",
                    b.top >= obstacle.top,
                )
                // 出处底边落在安全区最底一行（与装饰底部同一行）
                assertTrue(
                    "$presetId 出处没有落在最底一行",
                    b.bottom >= box.top + box.height - 0.06f * blank.height,
                )
            } finally {
                blank.recycle()
                sourceOnly.recycle()
            }
        }
    }

    @Test
    fun `大眼猫咪去掉正文左侧多余空白 首行贴近粉色卡面左沿起排`() {
        val style = WidgetStyle.PRESETS.single { it.presetId == "p_big_eye_cat" }
        val blank = render(style, 250, 110, "", "")
        val filled = render(style, 250, 110, body, "")
        try {
            val box = textBoxOf(style, 250, 110, blank)
            assertEquals("正文左沿应贴近粉色卡面左沿（13%）", 0.13f, box.left / blank.width, 0.002f)
            val bounds = diffBounds(blank, filled)
            assertNotNull("大眼猫咪应画得出正文", bounds)
            // 旧实现从 19% 起排，首行墨迹左沿也落在 19% 附近；现在应紧贴 13% 的左沿
            assertTrue(
                "大眼猫咪正文前仍有多余空白：首行左沿 ${bounds!!.left}/${blank.width}，安全区左沿 ${box.left}",
                bounds.left - box.left <= 0.025f * blank.width,
            )
        } finally {
            blank.recycle()
            filled.recycle()
        }
    }

    @Test
    fun `大眼猫咪与小猫咪的长出处避开左下装饰不压插画`() {
        val longSource = "欧阳修《醉翁亭记》与苏轼《赤壁赋》"
        for ((presetId, size) in listOf(
            "p_big_eye_cat" to (250 to 110),
            "p_little_kitten" to (250 to 110),
        )) {
            val style = WidgetStyle.PRESETS.single { it.presetId == presetId }
            val blank = render(style, size.first, size.second, "", "")
            val sourceOnly = render(style, size.first, size.second, "", longSource)
            try {
                val box = textBoxOf(style, size.first, size.second, blank)
                val bounds = diffBounds(blank, sourceOnly)
                assertNotNull("$presetId 应画出长出处", bounds)
                val b = bounds!!
                var checkedLeftObstacle = false
                for (obstacle in box.sourceObstacles) {
                    val overlaps = b.bottom > obstacle.top && b.top < obstacle.bottom
                    val onRight = (obstacle.left + obstacle.right) / 2f >=
                        (box.left + box.width / 2f)
                    if (overlaps && !onRight) {
                        checkedLeftObstacle = true
                        assertTrue(
                            "$presetId 长出处压到左侧装饰：出处左沿 ${b.left}，装饰右沿 ${obstacle.right}",
                            b.left >= obstacle.right - 1f,
                        )
                    }
                }
                assertTrue("$presetId 应存在与出处纵向重叠的左侧装饰", checkedLeftObstacle)
            } finally {
                blank.recycle()
                sourceOnly.recycle()
            }
        }
    }

    @Test
    fun `逐行避障路径下两端对齐仍会拉伸非末行`() {
        val longBody =
            "The quick brown fox jumps over the lazy dog and keeps running through the " +
                "quiet meadow while the evening light fades slowly away into the distance"
        val longSource = "Alexander Hamilton and James Madison, The Federalist Papers"
        fun style(align: String) = WidgetStyle(
            shape = WidgetShape.RECTANGLE,
            fontSizeSp = 20f,
            fontColor = Color.BLACK,
            backgroundColor = Color.WHITE,
            textAlign = align,
        )
        val blank = render(style("JUSTIFY"), 250, 250, "", "")
        val left = render(style("LEFT"), 250, 250, longBody, longSource)
        val justify = render(style("JUSTIFY"), 250, 250, longBody, longSource)
        try {
            val box = textBoxOf(style("JUSTIFY"), 250, 250, blank)
            val leftBounds = diffBounds(blank, left)!!
            val justifyBounds = diffBounds(blank, justify)!!
            val leftFirst = firstLineInkBounds(blank, left, leftBounds.top.toInt())!!
            val justifyFirst = firstLineInkBounds(blank, justify, justifyBounds.top.toInt())!!
            val boxRight = box.left + box.width
            assertTrue(
                "两端对齐首行应铺满可用宽度：右沿 ${justifyFirst.right}/$boxRight，左对齐右沿 ${leftFirst.right}",
                justifyFirst.right >= boxRight - blank.width * 0.02f,
            )
            assertTrue(
                "两端对齐应比左对齐更靠右：${justifyFirst.right} vs ${leftFirst.right}",
                justifyFirst.right > leftFirst.right,
            )
        } finally {
            blank.recycle()
            left.recycle()
            justify.recycle()
        }
    }

    private fun render(style: WidgetStyle, w: Int, h: Int, content: String, src: String): Bitmap =
        WidgetCanvasRenderer.render(context, w, h, content, style, src)

    private fun textBoxOf(style: WidgetStyle, w: Int, h: Int, bitmap: Bitmap): CardTextRenderer.TextBox {
        val scene = RenderScene(
            context = context,
            content = "",
            style = style,
            scale = context.resources.displayMetrics.density,
            densityScale = bitmap.width / w.toFloat(),
            targetWidth = bitmap.width,
            targetHeight = bitmap.height,
            bitmap = bitmap,
        )
        return CardTextRenderer.textBoxFor(scene)
    }

    private data class Bounds(val left: Float, val top: Float, val right: Float, val bottom: Float)

    private fun diffBounds(a: Bitmap, b: Bitmap): Bounds? {
        var minX = Int.MAX_VALUE
        var minY = Int.MAX_VALUE
        var maxX = -1
        var maxY = -1
        for (y in 0 until a.height) {
            for (x in 0 until a.width) {
                if (isDifferent(a.getPixel(x, y), b.getPixel(x, y), 30)) {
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

    private fun firstLineInkBounds(a: Bitmap, b: Bitmap, firstInkRow: Int): Bounds? {
        // 以首行墨迹顶端起约 3.2% 卡高为一行扫描带（18sp × 1.2 字体墨迹高度约 3% 卡高）
        val y0 = firstInkRow.coerceAtLeast(0)
        val y1 = (firstInkRow + a.height * 0.04f).toInt().coerceAtMost(a.height)
        var minX = Int.MAX_VALUE
        var maxX = -1
        for (y in y0 until y1) {
            for (x in 0 until a.width) {
                if (isDifferent(a.getPixel(x, y), b.getPixel(x, y), 30)) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                }
            }
        }
        if (maxX < 0) return null
        return Bounds(minX.toFloat(), y0.toFloat(), maxX.toFloat(), y1.toFloat())
    }

    private fun isDifferent(c0: Int, c1: Int, threshold: Int): Boolean {
        return abs(Color.red(c0) - Color.red(c1)) +
            abs(Color.green(c0) - Color.green(c1)) +
            abs(Color.blue(c0) - Color.blue(c1)) > threshold
    }

    private fun samePixelsInRect(a: Bitmap, b: Bitmap, x0: Int, y0: Int, x1: Int, y1: Int): Boolean {
        for (y in y0.coerceAtLeast(0) until y1.coerceAtMost(a.height)) {
            for (x in x0.coerceAtLeast(0) until x1.coerceAtMost(a.width)) {
                if (a.getPixel(x, y) != b.getPixel(x, y)) return false
            }
        }
        return true
    }

    private fun changedPixelsInRect(a: Bitmap, b: Bitmap, x0: Int, y0: Int, x1: Int, y1: Int): Int {
        var changed = 0
        for (y in y0.coerceAtLeast(0) until y1.coerceAtMost(a.height)) {
            for (x in x0.coerceAtLeast(0) until x1.coerceAtMost(a.width)) {
                if (isDifferent(a.getPixel(x, y), b.getPixel(x, y), 30)) changed++
            }
        }
        return changed
    }
}
