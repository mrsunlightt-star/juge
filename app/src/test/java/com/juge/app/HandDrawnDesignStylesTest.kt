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
 * 三款新手绘设计素材：现代都市、对话、情意绵绵。
 *
 * 产品要求：
 * 1. 现代都市、情意绵绵归入明信片风格，默认 4×4；
 * 2. 对话归入经典风格，默认 4×2；
 * 3. 三款素材都是真透明整幅贴图，不铺背景色、不叠加代码投影；
 * 4. 正文分别落在城市版空白框、气泡内胆和米色纸面内。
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
            presetId = "p_modern_city",
            displayName = "现代都市",
            shape = WidgetShape.MODERN_CITY,
            resName = "modern_city",
            drawableId = R.drawable.modern_city,
            width = 2048,
            height = 2048,
            displaySize = WidgetDisplaySize.SQUARE_4X4,
            textLeft = 0.105f,
            textRight = 0.885f,
            textTop = 0.685f,
            textHeight = 0.235f,
        ),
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
        Case(
            presetId = "p_romantic",
            displayName = "情意绵绵",
            shape = WidgetShape.ROMANTIC,
            resName = "romantic",
            drawableId = R.drawable.romantic,
            width = 2048,
            height = 2048,
            displaySize = WidgetDisplaySize.SQUARE_4X4,
            textLeft = 0.10f,
            textRight = 0.885f,
            textTop = 0.725f,
            textHeight = 0.19f,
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

            val category = if (case.presetId == "p_dialogue") {
                WidgetStyle.CLASSIC_PRESETS
            } else {
                WidgetStyle.POSTCARD_RENDERED_PRESETS
            }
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
    fun `宽卡上整行正文仍落在面板内`() {
        // 现代都市 / 情意绵绵 是按 4×4 出的方版稿；拖成 4×2 时整幅素材被纵向压到 24%，
        // 下半面板只剩约 12% 卡高，比一行 18sp 正文还矮。这两款在宽卡上把安全区上探，
        // 换来的是「整行落在面板内」，本用例钉住这条：正文顶/底都不许越出面板上下沿。
        val wideCases = cases.filter { it.presetId != "p_dialogue" }
        for (case in wideCases) {
            val style = WidgetStyle.PRESETS.single { it.presetId == case.presetId }
            for ((w, h) in listOf(250 to 110, 1125 to 495)) {
                val scene = RenderScene(
                    context = context,
                    content = "",
                    style = style,
                    scale = 1f,
                    densityScale = 1f,
                    targetWidth = w,
                    targetHeight = h,
                    bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888),
                )
                val box = CardTextRenderer.textBoxFor(scene)
                val top = box.top / h
                val bottom = (box.top + box.height) / h
                assertTrue("${case.displayName} 宽卡正文上沿越出面板：$top", top <= case.textTop)
                assertTrue("${case.displayName} 宽卡正文下沿越出面板：$bottom", bottom <= 0.95f)
                // 至少排得下一行：4×2 上一行 18sp 正文约占卡高 19%，安全区得比它高
                assertTrue(
                    "${case.displayName} 宽卡上放不下一行正文：${bottom - top}",
                    bottom - top >= 0.20f,
                )
            }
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
}
