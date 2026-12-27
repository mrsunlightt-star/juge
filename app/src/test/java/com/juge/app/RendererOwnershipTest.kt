package com.juge.app

import android.graphics.Bitmap
import com.juge.app.data.WidgetFont
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.CardTextRenderer
import com.juge.app.render.DingdingRenderer
import com.juge.app.render.FloatingRightAngleRenderer
import com.juge.app.render.FlowerRenderer
import com.juge.app.render.FuCardRenderer
import com.juge.app.render.NoteRenderer
import com.juge.app.render.RenderScene
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 渲染器对位图所有权与字体字重的边界行为。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RendererOwnershipTest {

    private val context = RuntimeEnvironment.getApplication()

    private fun sceneFor(shape: WidgetShape, alpha: Float, fromCache: Boolean): Pair<RenderScene, Bitmap> {
        val rendered = Bitmap.createBitmap(300, 150, Bitmap.Config.ARGB_8888)
        val bg = Bitmap.createBitmap(60, 60, Bitmap.Config.ARGB_8888)
        val style = WidgetStyle(
            shape = shape,
            backgroundOpacity = alpha,
            backgroundImagePath = "custom.png",
        )
        val scene = RenderScene(
            context = context,
            content = "测试",
            style = style,
            scale = 3f,
            densityScale = 3f,
            targetWidth = 300,
            targetHeight = 150,
            bitmap = rendered,
        )
        scene.bgBitmap = bg
        scene.bgFromCache = fromCache
        return scene to bg
    }

    private fun drawOwnBackground(shape: WidgetShape, scene: RenderScene) {
        when (shape) {
            WidgetShape.FLOWER -> FlowerRenderer.drawChrome(scene)
            WidgetShape.FU_CARD -> FuCardRenderer.drawChrome(scene)
            WidgetShape.DINGDING -> DingdingRenderer.drawChrome(scene)
            WidgetShape.NOTE -> NoteRenderer.drawChrome(scene)
            WidgetShape.FLOATING_RIGHT_ANGLE -> FloatingRightAngleRenderer.drawChrome(scene)
            else -> error("unexpected shape $shape")
        }
    }

    @Test
    fun `背景不透明度为 0 时三款风格仍释放自身持有的自定义背景位图`() {
        for (shape in listOf(
            WidgetShape.FLOWER,
            WidgetShape.FU_CARD,
            WidgetShape.DINGDING,
            WidgetShape.NOTE,
            WidgetShape.FLOATING_RIGHT_ANGLE,
        )) {
            val (scene, bg) = sceneFor(shape, alpha = 0f, fromCache = false)
            try {
                drawOwnBackground(shape, scene)
                assertTrue("$shape 在 alpha=0 时应回收自定义背景位图", bg.isRecycled)
            } finally {
                scene.bitmap.recycle()
                if (!bg.isRecycled) bg.recycle()
            }
        }
    }

    @Test
    fun `alpha 为 0 时不会误回收预设缓存位图`() {
        for (shape in listOf(
            WidgetShape.FLOWER,
            WidgetShape.FU_CARD,
            WidgetShape.DINGDING,
            WidgetShape.NOTE,
            WidgetShape.FLOATING_RIGHT_ANGLE,
        )) {
            val (scene, bg) = sceneFor(shape, alpha = 0f, fromCache = true)
            try {
                drawOwnBackground(shape, scene)
                assertFalse("$shape 不能回收归缓存管理的预设图", bg.isRecycled)
            } finally {
                scene.bitmap.recycle()
                if (!bg.isRecycled) bg.recycle()
            }
        }
    }

    @Test
    fun `宋体同时加粗倾斜时以真 Bold 面为基底保留字重`() {
        val regular = WidgetFont.SOURCE_HAN_SERIF.getTypeface(context, bold = false)
        val bold = WidgetFont.SOURCE_HAN_SERIF.getTypeface(context, bold = true)
        val style = WidgetStyle(
            font = WidgetFont.SOURCE_HAN_SERIF,
            fontBold = true,
            fontItalic = true,
            fontSizeSp = 20f,
        )

        val typeface = CardTextRenderer.createTextPaint(style, context, 60f).typeface

        assertTrue(
            "真 Bold + 斜体不应退回 Regular 斜体：weight=${typeface.weight}, " +
                "regular=${regular.weight}, bold=${bold.weight}",
            typeface.weight >= bold.weight && bold.weight > regular.weight,
        )
        assertTrue("应保留斜体样式", typeface.isItalic)
    }
}
