package com.juge.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.CardTextRenderer
import com.juge.app.render.RenderScene
import com.juge.app.render.traits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TimidOneStyleTest {

    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun `素材保持二比一画布`() {
        val options = BitmapFactory.Options().apply { inScaled = false }
        val bitmap = context.resources.openRawResource(R.drawable.timid_one).use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: error("胆小者素材无法解码")
        try {
            assertEquals(2176, bitmap.width)
            assertEquals(1088, bitmap.height)
            assertTrue(
                "胆小者素材不再是 2:1",
                abs(bitmap.width.toFloat() / bitmap.height - 2f) < 0.001f,
            )
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `正文安全区避开边框与角落装饰`() {
        val style = WidgetStyle.PRESETS.single { it.presetId == "p_timid_one" }
        val bitmap = Bitmap.createBitmap(1000, 500, Bitmap.Config.ARGB_8888)
        val scene = RenderScene(
            context = context,
            content = "",
            style = style,
            scale = 1f,
            densityScale = 1f,
            targetWidth = bitmap.width,
            targetHeight = bitmap.height,
            bitmap = bitmap,
        )
        val box = CardTextRenderer.textBoxFor(scene)
        try {
            assertTrue("正文左侧离触须太近", box.left / bitmap.width >= 0.10f)
            assertTrue("正文右侧离眼睛与触须太近", (box.left + box.width) / bitmap.width <= 0.90f)
            assertTrue("正文顶部离边框太近", box.top / bitmap.height >= 0.22f)
            assertTrue("正文底部离铜色符号太近", (box.top + box.height) / bitmap.height <= 0.80f)
            assertTrue("正文宽度不足", box.width / bitmap.width >= 0.75f)
            assertTrue("正文高度不足", box.height / bitmap.height >= 0.50f)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `整幅边框禁用底色与圆角`() {
        val shape = WidgetShape.TIMID_ONE
        assertTrue("胆小者必须由渲染层强制直角", shape.traits().forcesSquareCorners)
        assertTrue("整幅暗色卡面不应再铺壁纸色", !WidgetStyle.supportsBackgroundColor(shape))
    }
}
