package com.juge.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import androidx.compose.ui.geometry.Offset
import com.juge.app.data.ImageScaleMode
import com.juge.app.data.WidgetStyle
import com.juge.app.render.BgImageRenderer
import com.juge.app.ui.adjust.withCroppedBackgroundImage
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BackgroundImageInteractionTest {

    @Test
    fun `裁切后的背景图按完整画面铺满组件`() {
        val style = WidgetStyle.DEFAULT.copy(
            backgroundImagePath = "/old.png",
            bgImageScaleMode = ImageScaleMode.CENTER_FIT,
        )

        val updated = style.withCroppedBackgroundImage("/new.png")

        assertEquals("/new.png", updated.backgroundImagePath)
        assertEquals(ImageScaleMode.STRETCH, updated.bgImageScaleMode)
    }

    @Test
    fun `旧裁切图保存为平铺时也不会按原始像素重复`() {
        val source = Bitmap.createBitmap(100, 50, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.RED)
            val canvas = Canvas(this)
            canvas.drawRect(50f, 0f, 100f, 25f, android.graphics.Paint().apply { color = Color.GREEN })
            canvas.drawRect(0f, 25f, 50f, 50f, android.graphics.Paint().apply { color = Color.BLUE })
            canvas.drawRect(50f, 25f, 100f, 50f, android.graphics.Paint().apply { color = Color.YELLOW })
        }
        val output = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        val style = WidgetStyle.DEFAULT.copy(
            backgroundImagePath = "/data/user/0/com.juge.app/files/bg_images/old.jpg",
            bgImageScaleMode = ImageScaleMode.TILE,
        )

        try {
            BgImageRenderer.drawBgImage(
                canvas = Canvas(output),
                bitmap = source,
                rectF = RectF(0f, 0f, 200f, 100f),
                style = style,
            )

            // 源图四个象限应各自放大到输出的四分之一，而不是每 100×50px 重复一次。
            assertEquals(Color.GREEN, output.getPixel(125, 25))
            assertEquals(Color.BLUE, output.getPixel(25, 75))
            assertEquals(Color.YELLOW, output.getPixel(175, 75))
        } finally {
            source.recycle()
            output.recycle()
        }
    }

    @Test
    fun `平铺模式把整张原图等比缩小后重复铺满`() {
        val source = Bitmap.createBitmap(100, 50, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.RED)
            val canvas = Canvas(this)
            canvas.drawRect(50f, 0f, 100f, 25f, android.graphics.Paint().apply { color = Color.GREEN })
            canvas.drawRect(0f, 25f, 50f, 50f, android.graphics.Paint().apply { color = Color.BLUE })
            canvas.drawRect(50f, 25f, 100f, 50f, android.graphics.Paint().apply { color = Color.YELLOW })
        }
        val output = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        val style = WidgetStyle.DEFAULT.copy(
            backgroundImagePath = "/data/user/0/com.juge.app/files/bg_images/new.jpg",
            bgImageScaleMode = ImageScaleMode.TILE_REPEAT,
        )

        try {
            BgImageRenderer.drawBgImage(
                canvas = Canvas(output),
                bitmap = source,
                rectF = RectF(0f, 0f, 200f, 100f),
                style = style,
            )

            // 目标 200×100、源图 100×50：按「至少 2×2 块」缩放后恰好 100×50 一块，
            // 横向重复两次；每个象限的颜色在第二块里再次出现。
            assertEquals(Color.RED, output.getPixel(25, 10))
            assertEquals(Color.GREEN, output.getPixel(75, 10))
            assertEquals(Color.BLUE, output.getPixel(25, 40))
            assertEquals(Color.YELLOW, output.getPixel(75, 40))
            // 第二块（x=100 起）重复同一张图
            assertEquals(Color.RED, output.getPixel(125, 10))
            assertEquals(Color.GREEN, output.getPixel(175, 10))
            assertEquals(Color.BLUE, output.getPixel(125, 40))
            assertEquals(Color.YELLOW, output.getPixel(175, 40))
        } finally {
            source.recycle()
            output.recycle()
        }
    }

    @Test
    fun `平铺模式下小图缩放到至少二乘二重复而不只画左上角`() {
        // 高分辨率原图（2048×1024 感知比例）：按原始像素画只会露出左上角，
        // 新实现按目标区域缩放成可重复的整张小图
        val source = Bitmap.createBitmap(2048, 1024, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.RED)
            Canvas(this).drawRect(1024f, 0f, 2048f, 1024f, android.graphics.Paint().apply { color = Color.GREEN })
        }
        val output = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        val style = WidgetStyle.DEFAULT.copy(
            backgroundImagePath = "/data/user/0/com.juge.app/files/bg_images/big.jpg",
            bgImageScaleMode = ImageScaleMode.TILE_REPEAT,
        )

        try {
            BgImageRenderer.drawBgImage(
                canvas = Canvas(output),
                bitmap = source,
                rectF = RectF(0f, 0f, 200f, 100f),
                style = style,
            )
            // tileScale = min(200/(2*2048), 100/(2*1024)) = 0.0488 → 一块 100×50
            // 左半块红、右半块绿，下一块再重复
            assertEquals(Color.RED, output.getPixel(25, 50))
            assertEquals(Color.GREEN, output.getPixel(75, 50))
            assertEquals(Color.RED, output.getPixel(125, 50))
            assertEquals(Color.GREEN, output.getPixel(175, 50))
        } finally {
            source.recycle()
            output.recycle()
        }
    }

    @Test
    fun `裁切平移被限制在图片覆盖范围内`() {
        val clamped = CropImageHelper.clampCropOffset(
            offset = Offset(500f, 500f),
            bitmapWidth = 400f,
            bitmapHeight = 100f,
            viewWidthPx = 200f,
            viewHeightPx = 100f,
            scale = 2f,
        )

        assertEquals(Offset(300f, 50f), clamped)
    }

    @Test
    fun `缩放后仍按新尺寸限制平移`() {
        val clamped = CropImageHelper.clampCropOffset(
            offset = Offset(-500f, 500f),
            bitmapWidth = 400f,
            bitmapHeight = 200f,
            viewWidthPx = 200f,
            viewHeightPx = 100f,
            scale = 2f,
        )

        assertEquals(Offset(-100f, 50f), clamped)
    }
}
