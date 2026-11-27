package com.juge.app

import android.graphics.Color
import android.graphics.RectF
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.PetFrameRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MemoryHarborRenderTest {

    @Test
    fun `正文安全区落在留言框承托层内`() {
        val outerRect = RectF(0f, 0f, 1000f, 1000f)
        val textRect = PetFrameRenderer.textRect(WidgetShape.MEMORY_HARBOR, outerRect)
        val backingRect = requireNotNull(
            PetFrameRenderer.textBackingRect(WidgetShape.MEMORY_HARBOR, outerRect)
        )

        assertTrue("正文区不得超出承托层", textRect.left >= backingRect.left)
        assertTrue("正文区不得超出承托层", textRect.top >= backingRect.top)
        assertTrue("正文区不得超出承托层", textRect.right <= backingRect.right)
        assertTrue("正文区不得超出承托层", textRect.bottom <= backingRect.bottom)
        assertTrue("正文区应保留足够的可用宽度", textRect.width() / outerRect.width() >= 0.65f)
        assertTrue("正文区应保留足够的可用高度", textRect.height() / outerRect.height() >= 0.18f)
    }

    @Test
    fun `文本显示区背景色会跟随样式更换`() {
        val style = WidgetStyle.PRESETS.single { it.presetId == "p_memory_harbor" }
        val white = renderColorAtPanelCenter(style)
        val blue = renderColorAtPanelCenter(style.copy(backgroundColor = Color.rgb(210, 232, 255)))

        assertEquals("默认文本区应为白色", Color.WHITE, white)
        assertEquals("文本区应跟随背景色配置", Color.rgb(210, 232, 255), blue)
    }

    private fun renderColorAtPanelCenter(style: WidgetStyle): Int {
        val bitmap = WidgetCanvasRenderer.render(
            context = RuntimeEnvironment.getApplication(),
            widthDp = 250,
            heightDp = 250,
            content = "",
            style = style,
        )
        try {
            // 取留言框内偏左的净空位置，避开素材边框和正文。
            val x = (bitmap.width * 0.20f).toInt()
            val y = (bitmap.height * 0.80f).toInt()
            return bitmap.getPixel(x, y)
        } finally {
            bitmap.recycle()
        }
    }
}
