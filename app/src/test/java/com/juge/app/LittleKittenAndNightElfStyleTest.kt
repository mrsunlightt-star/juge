package com.juge.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.RectF
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.PetFrameRenderer
import com.juge.app.render.ShapeFamily
import com.juge.app.render.family
import com.juge.app.render.traits
import com.juge.app.ui.adjust.canAdjustCardCorner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 2026-12-19 新增的两款 4×2 萌宠横框：小猫咪 / 暗夜精灵。
 *
 * 这里锁住素材规格、分类归属、形状开关，以及两款的差异：
 * - 小猫咪框内窗口原本透明 → `PetFrameRenderer` 先铺一层可换色底板（默认纯白）再压素材；
 * - 暗夜精灵框内自带米色纸面 → 不铺底板，正文直接落在纸面上。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LittleKittenAndNightElfStyleTest {

    private val context = RuntimeEnvironment.getApplication()

    private val drawableByShape = mapOf(
        WidgetShape.LITTLE_KITTEN to R.drawable.little_kitten,
        WidgetShape.NIGHT_ELF to R.drawable.night_elf,
    )

    private val presetByShape = mapOf(
        WidgetShape.LITTLE_KITTEN to "p_little_kitten",
        WidgetShape.NIGHT_ELF to "p_night_elf",
    )

    @Test
    fun `两款素材保持四比二画布 四角透明且可视主体铺满画布`() {
        for ((shape, drawableRes) in drawableByShape) {
            val options = BitmapFactory.Options().apply { inScaled = false }
            val bitmap = context.resources.openRawResource(drawableRes).use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: error("$shape 素材无法解码")
            try {
                assertEquals("$shape 素材宽度", 2048, bitmap.width)
                assertEquals("$shape 素材高度", 1024, bitmap.height)
                for (corner in intArrayOf(
                    bitmap.getPixel(0, 0),
                    bitmap.getPixel(bitmap.width - 1, 0),
                    bitmap.getPixel(0, bitmap.height - 1),
                    bitmap.getPixel(bitmap.width - 1, bitmap.height - 1),
                )) {
                    assertTrue("$shape 素材四角必须透明", Color.alpha(corner) <= 8)
                }

                var minX = bitmap.width
                var minY = bitmap.height
                var maxX = -1
                var maxY = -1
                for (y in 0 until bitmap.height) {
                    for (x in 0 until bitmap.width) {
                        if (Color.alpha(bitmap.getPixel(x, y)) <= 8) continue
                        if (x < minX) minX = x
                        if (x > maxX) maxX = x
                        if (y < minY) minY = y
                        if (y > maxY) maxY = y
                    }
                }
                val visibleWidth = (maxX - minX + 1).toFloat() / bitmap.width
                val visibleHeight = (maxY - minY + 1).toFloat() / bitmap.height
                assertTrue("$shape 可视宽度只有 ${"%.1f".format(visibleWidth * 100)}%", visibleWidth >= 0.90f)
                assertTrue("$shape 可视高度只有 ${"%.1f".format(visibleHeight * 100)}%", visibleHeight >= 0.90f)
            } finally {
                bitmap.recycle()
            }
        }
    }

    @Test
    fun `小猫咪窗口透明待铺底板 暗夜精灵自带不透明米色纸面`() {
        val kitten = decode(R.drawable.little_kitten)
        val night = decode(R.drawable.night_elf)
        try {
            assertEquals("小猫咪框内窗口必须保持透明，由代码铺底板", 0, Color.alpha(kitten.getPixel(1024, 512)))
            assertEquals("暗夜精灵框内自带米色纸面，不需要加背景", 255, Color.alpha(night.getPixel(1024, 512)))
            assertTrue("暗夜精灵纸面应为浅色", Color.red(night.getPixel(1024, 512)) > 220)
        } finally {
            kitten.recycle()
            night.recycle()
        }
    }

    @Test
    fun `两款风格归入可爱活泼风格行 暗夜精灵免费且排在行首`() {
        val expectedNames = mapOf(
            WidgetShape.LITTLE_KITTEN to "小猫咪",
            WidgetShape.NIGHT_ELF to "暗夜精灵",
        )
        for ((shape, presetId) in presetByShape) {
            val name = expectedNames.getValue(shape)
            val (listedName, style) = WidgetStyle.PET_PRESETS.single { it.second.presetId == presetId }
            assertEquals(name, listedName)
            assertEquals(shape, style.shape)
            assertEquals(WidgetDisplaySize.WIDE_4X2, style.bestDisplaySize)
            assertEquals("$presetId 素材名", style.presetImageResName, when (shape) {
                WidgetShape.LITTLE_KITTEN -> "little_kitten"
                else -> "night_elf"
            })
            assertEquals(name, WidgetStyle.presetDisplayName(style))
            assertEquals(
                "$name 的会员身份",
                shape != WidgetShape.NIGHT_ELF,
                WidgetStyle.isProPreset(style),
            )
            assertTrue(
                "$name 不应出现在经典风格行",
                WidgetStyle.CLASSIC_PRESETS.none { it.second.presetId == presetId },
            )
        }
        assertEquals(
            "暗夜精灵应排在可爱活泼风格行最前面",
            "p_night_elf",
            WidgetStyle.PET_PRESETS.first().second.presetId,
        )
        assertEquals("暗夜精灵", WidgetStyle.PET_PRESETS.first().first)
    }

    @Test
    fun `两款花框强制直角并跳过整卡底色`() {
        for (shape in drawableByShape.keys) {
            val traits = shape.traits()
            assertEquals(ShapeFamily.PET_FRAME, shape.family())
            assertTrue("$shape 应跳过整卡底色与投影", traits.transparentCard)
            assertTrue("$shape 必须由渲染层强制直角", traits.forcesSquareCorners)
            assertFalse("$shape 圆角步进器应置灰", canAdjustCardCorner(shape))
            assertFalse("$shape 素材由管线整卡铺图", traits.drawsOwnBackground)
        }
    }

    @Test
    fun `小猫咪铺白色可换色底板 暗夜精灵不铺底板`() {
        val kitten = WidgetStyle.PRESETS.single { it.presetId == "p_little_kitten" }
        val night = WidgetStyle.PRESETS.single { it.presetId == "p_night_elf" }

        assertTrue("小猫咪窗口需要底板，支持换色", WidgetStyle.supportsBackgroundColor(WidgetShape.LITTLE_KITTEN))
        assertTrue("小猫咪界面文案应为文本显示区背景颜色", WidgetStyle.hasTextAreaBackground(WidgetShape.LITTLE_KITTEN))
        assertEquals("小猫咪默认底板应为纯白", Color.WHITE, kitten.backgroundColor)

        assertFalse("暗夜精灵素材自带纸面，不铺底色", WidgetStyle.supportsBackgroundColor(WidgetShape.NIGHT_ELF))
        assertFalse(WidgetStyle.hasTextAreaBackground(WidgetShape.NIGHT_ELF))
        assertEquals(Color.TRANSPARENT, night.backgroundColor)

        val outer = RectF(0f, 0f, 2048f, 1024f)
        assertNotNull(PetFrameRenderer.textBackingRect(WidgetShape.LITTLE_KITTEN, outer))
        assertNull(PetFrameRenderer.textBackingRect(WidgetShape.NIGHT_ELF, outer))
    }

    @Test
    fun `正文安全区落在各自框内并登记装饰障碍`() {
        val outer = RectF(0f, 0f, 2048f, 1024f)

        val kittenRect = PetFrameRenderer.textRect(WidgetShape.LITTLE_KITTEN, outer)
        assertTrue("小猫咪正文左侧进入边框", kittenRect.left / outer.width() >= 0.08f)
        assertTrue("小猫咪正文右侧进入边框", kittenRect.right / outer.width() <= 0.92f)
        assertTrue("小猫咪正文顶部进入边框", kittenRect.top / outer.height() >= 0.12f)
        assertTrue("小猫咪正文底部进入边框", kittenRect.bottom / outer.height() <= 0.90f)
        val kittenBacking = requireNotNull(PetFrameRenderer.textBackingRect(WidgetShape.LITTLE_KITTEN, outer))
        assertTrue("小猫咪正文区不得超出底板", kittenRect.left >= kittenBacking.left)
        assertTrue("小猫咪正文区不得超出底板", kittenRect.top >= kittenBacking.top)
        assertTrue("小猫咪正文区不得超出底板", kittenRect.right <= kittenBacking.right)
        assertTrue("小猫咪正文区不得超出底板", kittenRect.bottom <= kittenBacking.bottom)
        assertEquals(2, PetFrameRenderer.obstacleRects(WidgetShape.LITTLE_KITTEN, outer).size)

        val nightRect = PetFrameRenderer.textRect(WidgetShape.NIGHT_ELF, outer)
        assertTrue("暗夜精灵正文左侧越出纸面", nightRect.left / outer.width() >= 0.075f)
        assertTrue("暗夜精灵正文右侧越出纸面", nightRect.right / outer.width() <= 0.93f)
        assertTrue("暗夜精灵正文顶部越出纸面", nightRect.top / outer.height() >= 0.17f)
        assertTrue("暗夜精灵正文底部压到底部猫须", nightRect.bottom / outer.height() <= 0.875f)
        assertEquals(3, PetFrameRenderer.obstacleRects(WidgetShape.NIGHT_ELF, outer).size)

        for (shape in drawableByShape.keys) {
            val rect = PetFrameRenderer.textRect(shape, outer)
            assertTrue("$shape 正文宽度不足", rect.width() / outer.width() >= 0.75f)
            assertTrue("$shape 正文高度不足", rect.height() / outer.height() >= 0.62f)
        }
    }

    @Test
    fun `小猫咪渲染后窗口铺满白色底板且不溢出外框`() {
        val style = WidgetStyle.PRESETS.single { it.presetId == "p_little_kitten" }
        val blank = WidgetCanvasRenderer.render(
            context = context,
            widthDp = 250,
            heightDp = 110,
            content = "",
            style = style,
        )
        try {
            // 9%~91% / 12%~88% 整块都在窗口内：必须完全不透明，不能漏出壁纸
            val left = (blank.width * 0.09f).toInt()
            val right = (blank.width * 0.91f).toInt()
            val top = (blank.height * 0.12f).toInt()
            val bottom = (blank.height * 0.88f).toInt()
            var transparent = 0
            for (y in top..bottom) {
                for (x in left..right) {
                    if (Color.alpha(blank.getPixel(x, y)) != 255) transparent++
                }
            }
            assertEquals("小猫咪窗口内存在未铺底板的像素", 0, transparent)
            assertEquals("窗口中央应铺纯白底板", Color.WHITE, blank.getPixel(blank.width / 2, blank.height / 2))
            assertTrue("底板不得溢出外框左侧", Color.alpha(blank.getPixel(blank.width / 100, blank.height / 2)) == 0)
            assertTrue("底板不得溢出外框右侧", Color.alpha(blank.getPixel(blank.width * 99 / 100, blank.height / 2)) == 0)
        } finally {
            blank.recycle()
        }

        val tinted = Color.rgb(255, 240, 214)
        val changed = WidgetCanvasRenderer.render(
            context = context,
            widthDp = 250,
            heightDp = 110,
            content = "",
            style = style.copy(backgroundColor = tinted),
        )
        try {
            assertEquals("小猫咪底板应跟随文本显示区背景颜色", tinted, changed.getPixel(changed.width / 2, changed.height / 2))
        } finally {
            changed.recycle()
        }
    }

    @Test
    fun `暗夜精灵渲染后纸面保持素材原色 框外透出透明`() {
        val style = WidgetStyle.PRESETS.single { it.presetId == "p_night_elf" }
        val blank = WidgetCanvasRenderer.render(
            context = context,
            widthDp = 250,
            heightDp = 110,
            content = "",
            style = style,
        )
        try {
            assertTrue("暗夜精灵框外四角必须透明", Color.alpha(blank.getPixel(0, 0)) == 0)
            val center = blank.getPixel(blank.width / 2, blank.height / 2)
            assertEquals("暗夜精灵纸面应不透明", 255, Color.alpha(center))
            assertTrue("暗夜精灵纸面应是素材自带的米白色", Color.red(center) >= 245 && Color.green(center) >= 240)
        } finally {
            blank.recycle()
        }
    }

    private fun decode(resId: Int): Bitmap {
        val options = BitmapFactory.Options().apply { inScaled = false }
        return context.resources.openRawResource(resId).use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: error("素材无法解码：$resId")
    }
}
