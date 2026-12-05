package com.juge.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.RectF
import com.juge.app.data.ImageScaleMode
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.CardTextRenderer
import com.juge.app.render.CardWindowRenderer
import com.juge.app.render.TearPhotoRenderer
import com.juge.app.render.traits
import com.juge.app.ui.adjust.isPostcardCodePresetSelected
import com.juge.app.ui.adjust.canAdjustCardCorner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 撕边照片卡（`p_tear_photo`）：圆角卡面 + 上半可替换照片 + 撕纸线 + 下半纸面正文。
 *
 * 设计稿 `句阁 · 撕纸图片卡 4×4` 是 1000×1000 画布，与 4×4 卡面同比例，
 * 因此几何断言直接锁设计稿的像素值：撕边基线 404/1000、正文区 x 72~928 / y 490~890、
 * 卡面圆角 64/1000。本文件锁住产品要求的四件事：
 * **归类明信片风格、默认 4:4**；**照片可替换**；**换图不影响撕边形状**；**卡面底色可换**。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TearPhotoStyleTest {

    private val context = RuntimeEnvironment.getApplication()

    private val presetId = "p_tear_photo"
    private val displayName = "撕边照片卡"
    private val resName = "tear_photo"
    private val drawableId = R.drawable.tear_photo
    private val shape = WidgetShape.TEAR_PHOTO

    private val style: WidgetStyle = WidgetStyle.PRESETS.single { it.presetId == presetId }

    private fun render(style: WidgetStyle, content: String = ""): Bitmap =
        WidgetCanvasRenderer.render(context, 250, 250, content, style)

    private fun textBox(width: Int = 250, height: Int = 250): CardTextRenderer.TextBox {
        val scene = com.juge.app.render.RenderScene(
            context = context,
            content = "",
            style = style,
            scale = 1f,
            densityScale = 1f,
            targetWidth = width,
            targetHeight = height,
            bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888),
        )
        return CardTextRenderer.textBoxFor(scene)
    }

    // ── 分类 / 尺寸 / 文案 ──────────────────────────────────────────────

    @Test
    fun `归类明信片风格且默认四比四`() {
        assertNotNull(
            "撕边照片卡应出现在明信片风格行",
            WidgetStyle.POSTCARD_CODE_PRESETS.firstOrNull { it.first == displayName },
        )
        assertEquals(WidgetDisplaySize.SQUARE_4X4, style.bestDisplaySize)
        assertEquals(shape, style.shape)
        assertEquals(displayName, shape.displayName)
        assertEquals(resName, style.presetImageResName)
        assertEquals(displayName, WidgetStyle.presetDisplayName(style))
        assertTrue("撕边照片卡是会员风格", WidgetStyle.isProPreset(style))
    }

    @Test
    fun `卡面圆角与底色可定义`() {
        assertTrue(
            "撕边照片卡的底色就是纸面，应支持「小组件背景颜色」",
            WidgetStyle.supportsBackgroundColor(shape),
        )
        assertFalse(
            "底色铺整卡（含正文区），不是文本区专用底板",
            WidgetStyle.hasTextAreaBackground(shape),
        )
        // 设计稿 64/1000；250dp 卡面约 16dp
        assertEquals(16f, style.cornerRadiusDp, 0.001f)
        assertEquals(Color.parseColor("#FAF5EA"), style.backgroundColor)
        // 卡角是代码画的圆角，步进器可用（不在强制直角名单里）
        assertFalse(shape.traits().forcesSquareCorners)
        assertTrue(canAdjustCardCorner(shape))
    }

    // ── 素材 ────────────────────────────────────────────────────────────

    @Test
    fun `内置素材比例与照片区一致`() {
        val aspect = TearPhotoRenderer.imageAspectRatio()
        assertTrue(
            "照片区应是横向构图（约 2.35~2.45:1），实际 $aspect",
            aspect in 2.2f..2.6f,
        )

        val options = BitmapFactory.Options().apply { inScaled = false }
        val bitmap = context.resources.openRawResource(drawableId)
            .use { BitmapFactory.decodeStream(it, null, options) }
            ?: error("撕边照片卡素材无法解码")
        try {
            assertEquals(
                "素材比例应与照片区一致（STRETCH 铺入时不裁不拉伸）",
                aspect,
                bitmap.width.toFloat() / bitmap.height,
                0.05f,
            )
            assertTrue("素材长边应达到 4×4 渲染所需的分辨率", bitmap.width >= 1600)
        } finally {
            bitmap.recycle()
        }
    }

    // ── 几何 ────────────────────────────────────────────────────────────

    @Test
    fun `正文安全区完全落在撕纸线下方`() {
        val outer = RectF(0f, 0f, 1000f, 1000f)
        val text = TearPhotoRenderer.textRect(outer)
        // 设计稿：x 72~928 / y 490~890
        assertEquals(72f, text.left, 0.5f)
        assertEquals(928f, text.right, 0.5f)
        assertEquals(490f, text.top, 0.5f)
        assertEquals(890f, text.bottom, 0.5f)
        assertTrue(
            "正文上沿必须在撕边最低点之下，避免压到照片",
            text.top > 1000f * 0.43f,
        )
    }

    @Test
    fun `正文区在预览尺寸下仍排得下三行`() {
        val box = textBox()
        assertTrue("正文区应保留足够宽度", box.width / 250f >= 0.80f)
        assertTrue("正文区应保留足够高度", box.height / 250f >= 0.35f)
    }

    @Test
    fun `照片区比例走统一的裁图入口`() {
        val aspect = requireNotNull(CardWindowRenderer.imageAspectRatio(shape))
        assertEquals(TearPhotoRenderer.imageAspectRatio(), aspect, 0.0001f)
        // 2.35:1：用户自选图片时按这个比例裁，铺进照片区不会变形
        assertTrue("照片区应是横向构图", aspect > 2f && aspect < 2.6f)
    }

    // ── 换图 / 换色 ─────────────────────────────────────────────────────

    @Test
    fun `照片可被用户替换`() {
        val file = File(context.cacheDir, "tear-photo-custom.png")
        val custom = Bitmap.createBitmap(940, 400, Bitmap.Config.ARGB_8888)
        custom.eraseColor(Color.BLUE)
        file.outputStream().use { custom.compress(Bitmap.CompressFormat.PNG, 100, it) }
        custom.recycle()

        val bitmap = render(
            style.copy(
                backgroundImagePath = file.absolutePath,
                bgImageScaleMode = ImageScaleMode.STRETCH,
            )
        )
        try {
            // 照片中心（x 50% / y 20%）应是用户选的那张图
            assertEquals(
                "照片区应显示用户自选的图片",
                Color.BLUE,
                bitmap.getPixel((bitmap.width * 0.5f).toInt(), (bitmap.height * 0.2f).toInt()),
            )
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `换图不改变撕边形状`() {
        fun edges(bitmap: Bitmap): List<Int> = (0 until bitmap.width step 12).map { x ->
            // 自上而下找第一个纸面底色像素，即撕边线在这一列的位置
            var y = (bitmap.height * 0.3f).toInt()
            while (y < bitmap.height * 0.6f) {
                if (bitmap.getPixel(x, y) == Color.parseColor("#FAF5EA")) break
                y++
            }
            y
        }

        val file = File(context.cacheDir, "tear-photo-flat.png")
        val flat = Bitmap.createBitmap(940, 400, Bitmap.Config.ARGB_8888)
        flat.eraseColor(Color.rgb(200, 120, 60))
        file.outputStream().use { flat.compress(Bitmap.CompressFormat.PNG, 100, it) }
        flat.recycle()

        val withPreset = render(style)
        val withCustom = render(
            style.copy(backgroundImagePath = file.absolutePath, bgImageScaleMode = ImageScaleMode.STRETCH)
        )
        try {
            assertEquals("撕边路径由固定种子生成，换图不应改变形状", edges(withPreset), edges(withCustom))
        } finally {
            withPreset.recycle()
            withCustom.recycle()
        }
    }

    @Test
    fun `换底色只改纸面，照片仍在上面`() {
        val tint = Color.rgb(90, 140, 200)
        val bitmap = render(style.copy(backgroundColor = tint))
        try {
            assertEquals(
                "正文区应跟随纸面底色",
                tint,
                bitmap.getPixel((bitmap.width * 0.5f).toInt(), (bitmap.height * 0.85f).toInt()),
            )
            val inImage = bitmap.getPixel(
                (bitmap.width * 0.5f).toInt(),
                (bitmap.height * 0.2f).toInt(),
            )
            assertTrue("照片区不应被底色盖掉", inImage != tint)
        } finally {
            bitmap.recycle()
        }
    }

    // ── 投影 ────────────────────────────────────────────────────────────

    @Test
    fun `撕边投影挂在照片下沿而不是整卡`() {
        assertNull("撕边照片卡不声明整卡投影", shape.traits().cardShadow)
        assertFalse("预设不打开整卡投影", style.showCardShadow)
        // 差值名单：撕边阴影由 TearPhotoRenderer 自己画在照片下沿
        assertTrue("撕边照片卡可内缩（内容按 outerRect 布局）", shape.traits().insetCapable)
    }

    @Test
    fun `正文区的行数预算放宽底部余量`() {
        assertEquals(4f, TearPhotoRenderer.TEXT_BOTTOM_PADDING_DP, 0.0001f)
        assertTrue(
            "放宽后的余量必须小于通用默认值，否则这个常量没有意义",
            TearPhotoRenderer.TEXT_BOTTOM_PADDING_DP < CardTextRenderer.LINE_BUDGET_BOTTOM_PADDING_DP,
        )
    }

    // ── 风格行选中态 ────────────────────────────────────────────────────

    @Test
    fun `套用后在明信片行里能高亮`() {
        // 回归：本款带兜底素材名，而「代码绘制」组原先按「没有素材名」判选中，
        // 导致套用它之后风格行一格都不亮（书香书架/蓝色便签明信片/梦想之书都没这个问题）。
        assertNotNull(
            "撕边照片卡套用后应能选中",
            WidgetStyle.POSTCARD_CODE_PRESETS.firstOrNull {
                isPostcardCodePresetSelected(style, it.second)
            },
        )
        assertTrue(
            "同组其它风格不应被误判为选中",
            WidgetStyle.POSTCARD_CODE_PRESETS
                .filter { it.second.presetId != presetId }
                .none { isPostcardCodePresetSelected(style, it.second) },
        )
    }

    @Test
    fun `改了照片后仍然保持选中`() {
        val withCustomPhoto = style.copy(
            backgroundImagePath = "/tmp/any-photo.jpg",
            bgImageScaleMode = ImageScaleMode.CENTER_CROP,
        )
        assertTrue(
            "换图属于用户可调项，不应让风格条目掉选中态",
            isPostcardCodePresetSelected(withCustomPhoto, style),
        )
    }
}
