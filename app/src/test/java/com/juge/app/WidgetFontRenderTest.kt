package com.juge.app

import android.graphics.Bitmap
import android.graphics.Color
import com.juge.app.data.WidgetFont
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 内置字体可用性回归测试。
 *
 * 字体经过子集化裁剪（见 tools/fonts/subset_fonts.py）后仍是标准 TTF/OTF，
 * 但一旦裁剪损坏或资源名对不上，Android 会静默回退到系统字体——
 * 用户只会看到「风格变了」，不会报错。这里逐个渲染并比对，把这种静默失败钉死。
 *
 * 判据：同一段文字、同一尺寸下，内置字体的渲染结果必须与系统默认字体不同；
 * 完全相同说明该字体实际未被应用（加载失败或走了回退）。
 *
 * 纯拉丁字体（[WidgetFont.latinOnly]）没有汉字字形，用中文样本会整段回退系统字体、
 * 与基线一致而误报失败；它们改用英文样本，且基线也必须用**同一段英文**渲染——
 * 否则「文字不同」本身就会让比对通过，测不出字体是否真的生效。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetFontRenderTest {

    private val cjkSample = "永和九年岁在癸丑，暮春之初"

    // 含大小写、连字符、弯引号与西欧重音字母，兼顾字重观感和子集覆盖
    private val latinSample = "The quick brown fox — “isn’t it?” café"

    @Test
    fun `每款内置字体都能加载并真实生效`() {
        val context = RuntimeEnvironment.getApplication()
        val cjkBaseline = render(context, WidgetFont.DEFAULT, cjkSample)
        val latinBaseline = render(context, WidgetFont.DEFAULT, latinSample)

        val bundled = WidgetFont.entries.filter { it.fontPath != null }
        assertTrue("应有内置字体可供校验", bundled.isNotEmpty())

        for (font in bundled) {
            val baseline = if (font.latinOnly) latinBaseline else cjkBaseline
            val bitmap = render(context, font, if (font.latinOnly) latinSample else cjkSample)
            try {
                assertTrue("${font.displayName} 渲染结果全透明", hasOpaquePixel(bitmap))
                assertTrue(
                    "${font.displayName} 与系统默认渲染完全一致，字体可能未被应用",
                    differsFrom(bitmap, baseline),
                )
            } finally {
                bitmap.recycle()
            }
        }
        cjkBaseline.recycle()
        latinBaseline.recycle()
    }

    @Test
    fun `句阁宋体 Regular 与 Bold 是两档真字重`() {
        val context = RuntimeEnvironment.getApplication()
        val regular = render(context, WidgetFont.SOURCE_HAN_SERIF, cjkSample)
        val bold = render(context, WidgetFont.SOURCE_HAN_SERIF, cjkSample, bold = true)
        try {
            assertTrue("Bold 渲染结果全透明", hasOpaquePixel(bold))
            assertTrue(
                "Bold 与 Regular 渲染完全一致，Bold 字库可能未被应用",
                differsFrom(bold, regular),
            )
        } finally {
            regular.recycle()
            bold.recycle()
        }
    }

    @Test
    fun `带更重字重文件的字体加粗时切换到另一档字重`() {
        val context = RuntimeEnvironment.getApplication()
        val heavier = WidgetFont.entries.filter { it.boldFontPath != null }
        assertEquals(
            "带更重字重文件的字体集合变了，检查新字重是否接入",
            setOf(
                WidgetFont.SOURCE_HAN_SERIF,
                WidgetFont.LXGW_WENKAI,
                WidgetFont.EB_GARAMOND,
                WidgetFont.CAVEAT,
            ),
            heavier.toSet(),
        )
        for (font in heavier) {
            val sample = if (font.latinOnly) latinSample else cjkSample
            val regular = render(context, font, sample)
            val bold = render(context, font, sample, bold = true)
            try {
                assertTrue("${font.displayName} 加粗渲染结果全透明", hasOpaquePixel(bold))
                assertTrue(
                    "${font.displayName} 加粗与常规渲染完全一致，更重字重可能未被应用",
                    differsFrom(bold, regular),
                )
            } finally {
                regular.recycle()
                bold.recycle()
            }
        }
    }

    private fun render(
        context: android.content.Context,
        font: WidgetFont,
        content: String,
        bold: Boolean = false,
    ): Bitmap =
        WidgetCanvasRenderer.render(
            context = context,
            widthDp = 250,
            heightDp = 110,
            content = content,
            style = WidgetStyle(
                shape = WidgetShape.RECTANGLE,
                font = font,
                fontSizeSp = 34f,
                fontBold = bold,
                fontColor = Color.BLACK,
                backgroundColor = Color.WHITE,
            ),
        )

    private fun hasOpaquePixel(bitmap: Bitmap): Boolean {
        val stepX = (bitmap.width / 20).coerceAtLeast(1)
        val stepY = (bitmap.height / 20).coerceAtLeast(1)
        var x = 0
        while (x < bitmap.width) {
            var y = 0
            while (y < bitmap.height) {
                if (Color.alpha(bitmap.getPixel(x, y)) != 0) return true
                y += stepY
            }
            x += stepX
        }
        return false
    }

    private fun differsFrom(a: Bitmap, b: Bitmap): Boolean {
        if (a.width != b.width || a.height != b.height) return true
        val stepX = (a.width / 40).coerceAtLeast(1)
        val stepY = (a.height / 40).coerceAtLeast(1)
        var x = 0
        while (x < a.width) {
            var y = 0
            while (y < a.height) {
                if (a.getPixel(x, y) != b.getPixel(x, y)) return true
                y += stepY
            }
            x += stepX
        }
        return false
    }
}
