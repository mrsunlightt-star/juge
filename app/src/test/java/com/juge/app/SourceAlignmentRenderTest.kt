package com.juge.app

import android.graphics.Bitmap
import android.graphics.Color
import com.juge.app.data.WidgetFont
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 出处固定右下角：正文选择左 / 中 / 右对齐时，同一句出处的渲染结果必须逐像素一致。
 *
 * 只画出处（正文传空串），避免正文自身的对齐差异掩盖断言。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SourceAlignmentRenderTest {

    private val source = "—— 汪曾祺"

    @Test
    fun `出处不随正文对齐方式移动`() {
        val left = render("LEFT")
        val center = render("CENTER")
        val right = render("RIGHT")
        try {
            assertTrue("出处没有画出任何字形", hasInk(left))
            assertTrue("左对齐与居中时出处位置不一致", samePixels(left, center))
            assertTrue("左对齐与右对齐时出处位置不一致", samePixels(left, right))
        } finally {
            left.recycle()
            center.recycle()
            right.recycle()
        }
    }

    private fun render(align: String): Bitmap =
        WidgetCanvasRenderer.render(
            context = RuntimeEnvironment.getApplication(),
            widthDp = 250,
            heightDp = 110,
            content = "",
            style = WidgetStyle(
                shape = WidgetShape.RECTANGLE,
                font = WidgetFont.SOURCE_HAN_SERIF,
                fontSizeSp = 20f,
                fontColor = Color.BLACK,
                backgroundColor = Color.WHITE,
                textAlign = align,
            ),
            source = source,
        )

    private fun samePixels(a: Bitmap, b: Bitmap): Boolean {
        if (a.width != b.width || a.height != b.height) return false
        val pa = IntArray(a.width * a.height)
        val pb = IntArray(b.width * b.height)
        a.getPixels(pa, 0, a.width, 0, 0, a.width, a.height)
        b.getPixels(pb, 0, b.width, 0, 0, b.width, b.height)
        return pa.contentEquals(pb)
    }

    /** 白底上只认非白色像素，避免把卡片底色误当成出处已绘制 */
    private fun hasInk(bitmap: Bitmap): Boolean {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return pixels.any {
            Color.alpha(it) != 0 && (Color.red(it) < 240 || Color.green(it) < 240 || Color.blue(it) < 240)
        }
    }
}
