package com.juge.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.CardTextRenderer
import com.juge.app.render.RenderScene
import com.juge.app.render.traits
import com.juge.app.ui.adjust.canAdjustCardCorner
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
 * 手绘设计素材：对话（`p_dialogue`）。
 *
 * 产品要求：
 * 1. 对话归入经典风格，默认 4×2；
 * 2. 素材是真透明整幅贴图，不铺背景色、不叠加代码投影；
 * 3. 正文落在气泡内胆里。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HandDrawnDesignStylesTest {

    private val context = RuntimeEnvironment.getApplication()

    private data class Case(
        val presetId: String,
        val displayName: String,
        val shape: WidgetShape,
        val resName: String,
        val drawableId: Int,
        val width: Int,
        val height: Int,
        val displaySize: WidgetDisplaySize,
        val textLeft: Float,
        val textRight: Float,
        val textTop: Float,
        val textHeight: Float,
    )

    private val cases = listOf(
        Case(
            presetId = "p_dialogue",
            displayName = "对话",
            shape = WidgetShape.DIALOGUE,
            resName = "dialogue",
            drawableId = R.drawable.dialogue,
            width = 2048,
            height = 1024,
            displaySize = WidgetDisplaySize.WIDE_4X2,
            textLeft = 0.095f,
            textRight = 0.905f,
            textTop = 0.155f,
            textHeight = 0.57f,
        ),
    )

    @Test
    fun `素材尺寸与透明通道符合设计稿`() {
        for (case in cases) {
            val options = BitmapFactory.Options().apply { inScaled = false }
            val bitmap = context.resources.openRawResource(case.drawableId).use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: error("${case.displayName} 素材无法解码")
            try {
                assertEquals("${case.displayName} 素材宽度不符", case.width, bitmap.width)
                assertEquals("${case.displayName} 素材高度不符", case.height, bitmap.height)
                val corners = listOf(
                    bitmap.getPixel(0, 0),
                    bitmap.getPixel(bitmap.width - 1, 0),
                    bitmap.getPixel(0, bitmap.height - 1),
                    bitmap.getPixel(bitmap.width - 1, bitmap.height - 1),
                )
                assertTrue(
                    "${case.displayName} 四角必须为真透明，实际 alpha=${corners.map(Color::alpha)}",
                    corners.all { Color.alpha(it) < 16 },
                )
            } finally {
                bitmap.recycle()
            }
        }
    }

    @Test
    fun `分类与默认尺寸按产品要求`() {
        for (case in cases) {
            val style = WidgetStyle.PRESETS.single { it.presetId == case.presetId }
            assertEquals(case.displayName, case.shape.displayName)
            assertEquals(case.resName, style.presetImageResName)
            assertEquals(case.shape, style.shape)
            assertEquals(case.displaySize, style.bestDisplaySize)
            assertTrue("${case.displayName} 应为会员风格", WidgetStyle.isProPreset(style))

            val category = WidgetStyle.CLASSIC_PRESETS
            assertEquals(
                "${case.displayName} 应归入指定分类",
                case.presetId,
                category.single { it.first == case.displayName }.second.presetId,
            )
        }
    }

    @Test
    fun `透明贴图不铺底色且强制直角`() {
        for (case in cases) {
            val style = WidgetStyle.PRESETS.single { it.presetId == case.presetId }
            assertEquals(Color.TRANSPARENT, style.backgroundColor)
            assertFalse(WidgetStyle.supportsBackgroundColor(case.shape))
            assertFalse(WidgetStyle.hasTextAreaBackground(case.shape))
            assertTrue("${case.displayName} 应跳过整卡投影", case.shape.traits().transparentCard)
            assertTrue("${case.displayName} 应强制直角", case.shape.traits().forcesSquareCorners)
            assertFalse(
                "${case.displayName} 强制直角时圆角步进器必须禁用",
                canAdjustCardCorner(case.shape),
            )
        }
    }

    @Test
    fun `正文安全区落在素材留白内`() {
        for (case in cases) {
            val style = WidgetStyle.PRESETS.single { it.presetId == case.presetId }
            val bitmap = Bitmap.createBitmap(case.width, case.height, Bitmap.Config.ARGB_8888)
            val scene = RenderScene(
                context = context,
                content = "",
                style = style,
                scale = 1f,
                densityScale = 1f,
                targetWidth = case.width,
                targetHeight = case.height,
                bitmap = bitmap,
            )
            try {
                val box = CardTextRenderer.textBoxFor(scene)
                assertEquals(case.textLeft, box.left / case.width, 0.001f)
                assertEquals(case.textRight, (box.left + box.width) / case.width, 0.001f)
                assertEquals(case.textTop, box.top / case.height, 0.001f)
                assertEquals(case.textHeight, box.height / case.height, 0.001f)
                assertTrue("${case.displayName} 正文宽度不足", box.width / case.width >= 0.55f)
                assertTrue("${case.displayName} 正文高度不足", box.height / case.height >= 0.18f)
            } finally {
                bitmap.recycle()
            }
        }
    }

    /** 在正文安全区里找第一条「有足够多深色像素」的行，作为首行墨迹的上沿 */
    private fun firstTextRow(bitmap: Bitmap, box: CardTextRenderer.TextBox): Float? {
        val insetX = box.width * 0.03f
        val left = (box.left + insetX).toInt().coerceAtLeast(0)
        val right = (box.left + box.width - insetX).toInt().coerceAtMost(bitmap.width)
        val top = box.top.toInt().coerceAtLeast(0)
        val bottom = (box.top + box.height).toInt().coerceAtMost(bitmap.height)
        for (y in top until bottom) {
            var dark = 0
            for (x in left until right) {
                val c = bitmap.getPixel(x, y)
                if (Color.red(c) < 120 && Color.green(c) < 120 && Color.blue(c) < 120) dark++
            }
            if (dark >= 8) return y.toFloat()
        }
        return null
    }
}
