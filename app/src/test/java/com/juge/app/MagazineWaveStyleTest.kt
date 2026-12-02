package com.juge.app

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.CardWindowRenderer
import com.juge.app.render.MagazineSplitRenderer
import com.juge.app.render.WaveCardRenderer
import com.juge.app.render.traits
import java.io.File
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

/**
 * 双栏杂志（`p_magazine_split`）与波浪（`p_wave_photo`）。
 *
 * 两份设计稿都是 250×250 画布（与 4×4 卡面同比例），因此这里直接锁设计稿的像素值：
 * - 双栏杂志：两扇窗口 x 6~121 / 130~245、y 7~137，下方整幅白卡排正文；
 * - 波浪：四段贝塞尔的波浪下沿（波谷 ≈163）、1px 黑线与下方 #EAE5E5 卡面。
 *
 * 钉住四件事：归类与尺寸、几何对位、正文不压图、图片区可换图（裁切比例跟着窗口走）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MagazineWaveStyleTest {

    private val magazine: WidgetStyle =
        WidgetStyle.PRESETS.single { it.presetId == "p_magazine_split" }

    private val wave: WidgetStyle =
        WidgetStyle.PRESETS.single { it.presetId == "p_wave_photo" }

    private val context get() = RuntimeEnvironment.getApplication()

    /** 写一张纯色图到缓存目录，模拟用户选进来的照片 */
    private fun writeSolid(dir: File, name: String, color: Int): String {
        val file = File(dir, name)
        val bmp = Bitmap.createBitmap(240, 271, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        return file.absolutePath
    }

    private fun render(style: WidgetStyle, size: Pair<Int, Int> = 250 to 250): Bitmap =
        WidgetCanvasRenderer.render(
            context = context,
            widthDp = size.first,
            heightDp = size.second,
            content = RenderCases.SAMPLE_TEXT,
            style = style,
        )

    // ── 归类与预设 ──────────────────────────────────────────────────────

    @Test
    fun `两款都归入明信片风格并默认四比四`() {
        val postcards = WidgetStyle.POSTCARD_RENDERED_PRESETS.associateBy { it.first }
        listOf("双栏杂志" to magazine, "波浪" to wave).forEach { (name, style) ->
            assertNotNull("明信片行应包含 $name", postcards[name])
            assertEquals("$name 的预设应与明信片行一致", style, postcards[name]!!.second)
            assertEquals("$name 归类明信片风格", WidgetDisplaySize.SQUARE_4X4, style.bestDisplaySize)
            assertEquals(0f, style.cornerRadiusDp)
            assertTrue(
                "$name 的卡面由代码铺底色，界面文案应是「小组件背景颜色」",
                WidgetStyle.supportsBackgroundColor(style.shape),
            )
            assertFalse(
                "$name 的底色铺整卡而不是单个文本区",
                WidgetStyle.hasTextAreaBackground(style.shape),
            )
            // 两份设计稿都没有 feGaussianBlur 之类的滤镜，预设不该声明投影
            assertFalse("$name 的设计稿没有投影", style.showCardShadow)
            // 走「卡面里嵌图片容器」这条路线：整卡铺图会把窗口外的卡面一起盖掉
            assertTrue("$name 的素材由家族自己摆放", style.shape.traits().drawsOwnBackground)
        }
        assertEquals(WidgetShape.MAGAZINE_SPLIT, magazine.shape)
        assertEquals("magazine_photo", magazine.presetImageResName)
        assertEquals(WidgetShape.WAVE_PHOTO, wave.shape)
        assertEquals("wave_photo", wave.presetImageResName)
        // 波浪的卡面底色取自设计稿 #EAE5E5
        assertEquals(Color.parseColor("#EAE5E5"), wave.backgroundColor)
        assertEquals(Color.WHITE, magazine.backgroundColor)
    }

    @Test
    fun `两款预设默认顶部对齐，正文紧贴图片区而不是悬在正中`() {
        // 版式是「图在上、字紧贴图排」：安全区占卡片下半部（双栏杂志 37%、波浪 30%），
        // 默认垂直居中会让两行字悬浮在正中，图片下沿与正文之间空出 13%~19% 的白
        // （4×4 预览约 210px），4×2 上更明显。
        listOf("双栏杂志" to magazine, "波浪" to wave).forEach { (name, style) ->
            assertEquals("$name 的正文应从安全区顶端起排", "TOP", style.verticalAlign)
        }
    }

    @Test
    fun `两款都走卡面嵌图片容器这条路线`() {
        assertEquals(
            "svg 里的窗口、波浪与正文区共享同一套几何，不能另起家族",
            WidgetShape.MAGAZINE_SPLIT.traits().family,
            WidgetShape.SPLIT_IMAGE.traits().family,
        )
        assertEquals(
            WidgetShape.WAVE_PHOTO.traits().family,
            WidgetShape.SPLIT_IMAGE.traits().family,
        )
    }

    // ── 双栏杂志几何 ────────────────────────────────────────────────────

    @Test
    fun `双栏杂志的两扇窗口落在设计稿像素范围`() {
        val outer = RectF(0f, 0f, 250f, 250f)
        val left = MagazineSplitRenderer.imageRect(outer)
        val right = MagazineSplitRenderer.artworkRect(outer)

        // 设计稿：左窗 rect x=6 y=7 w=115 h=130；右窗 path x 130~245 / y 7~137
        assertEquals(6f, left.left, 0.3f)
        assertEquals(121f, left.right, 0.3f)
        assertEquals(7f, left.top, 0.3f)
        assertEquals(137f, left.bottom, 0.3f)

        assertEquals(130f, right.left, 0.3f)
        assertEquals(245f, right.right, 0.3f)
        assertEquals(7f, right.top, 0.3f)
        assertEquals(137f, right.bottom, 0.3f)

        // 两窗等大、等高，中间留 9px 白隙，两窗都不越出卡面
        assertEquals(left.width(), right.width(), 0.01f)
        assertEquals(left.height(), right.height(), 0.01f)
        assertEquals(9f, right.left - left.right, 0.3f)
        assertTrue(right.right <= outer.right)
        assertTrue(left.left >= outer.left)
    }

    @Test
    fun `双栏杂志的正文安全区在窗口下方且不压图`() {
        val outer = RectF(0f, 0f, 250f, 250f)
        val left = MagazineSplitRenderer.imageRect(outer)
        val text = MagazineSplitRenderer.textRect(outer)

        assertTrue("正文不得压到图片窗口", text.top >= left.bottom)
        assertTrue(text.left >= outer.left)
        assertTrue(text.right <= outer.right)
        assertTrue(text.bottom <= outer.bottom)
        assertTrue("正文区应占卡片大部分宽度", text.width() / outer.width() >= 0.9f)
        assertTrue("正文区高度应排得下两行 17sp 正文", text.height() / outer.height() >= 0.35f)
        // 顶部只让 7px：正文从安全区顶端起排，这段留白会原样出现在窗口与第一行之间
        assertEquals(144f, text.top, 0.4f)
    }

    @Test
    fun `双栏杂志的裁切比例与窗口一致`() {
        // 窗口 115×130，比例 ≈0.885
        assertEquals(0.8846f, MagazineSplitRenderer.imageAspectRatio(), 0.002f)
        assertEquals(
            MagazineSplitRenderer.imageAspectRatio(),
            CardWindowRenderer.imageAspectRatio(WidgetShape.MAGAZINE_SPLIT)!!,
            0.0001f,
        )
    }

    // ── 波浪几何 ────────────────────────────────────────────────────────

    @Test
    fun `波浪的图片区与正文区按设计稿分界`() {
        val outer = RectF(0f, 0f, 250f, 250f)
        val image = WaveCardRenderer.imageRect(outer)
        val text = WaveCardRenderer.textRect(outer)

        // 图片区出血到上 / 左 / 右三边，下沿取波浪最低点 163
        assertEquals(0f, image.left, 0.01f)
        assertEquals(0f, image.top, 0.01f)
        assertEquals(250f, image.right, 0.01f)
        assertEquals(163f, image.bottom, 0.4f)

        // 正文从波浪下方起排，不贴黑线
        assertTrue("正文不得压到波浪", text.top > image.bottom)
        assertTrue(text.bottom <= outer.bottom)
        assertTrue("正文区宽度应留足", text.width() / outer.width() >= 0.8f)
        assertEquals(16f, text.left, 0.4f)
        assertEquals(234f, text.right, 0.4f)
        // 波浪最低点 163 之上只让 7px，正文不贴黑线
        assertEquals(170f, text.top, 0.4f)
        assertEquals("正文首行到波浪的落差应小于既有明信片款", true, text.top - 163f <= 8f)
    }

    @Test
    fun `波浪路径的波峰波谷落在设计稿范围内`() {
        val path = WaveCardRenderer.wavePath(RectF(0f, 0f, 250f, 250f))
        val bounds = RectF()
        path.computeBounds(bounds, true)

        // 设计稿：x 全宽、y 0~164.881。注意 computeBounds 给的是**控制点包络**：
        // 第二段的首控制点 y=164.881 比曲线真正的最低点（采样得 163.00）低，
        // 所以这里锁的是设计稿控制点包络 0~164.881，正文安全区另按真实波谷 163 起算。
        assertEquals(0f, bounds.left, 0.6f)
        assertEquals(250f, bounds.right, 0.6f)
        assertEquals(0f, bounds.top, 0.6f)
        assertEquals(164.881f, bounds.bottom, 0.6f)
    }

    @Test
    fun `波浪的裁切比例与图片区一致`() {
        // 图片区 250×163 ≈ 1.534
        assertEquals(1.534f, WaveCardRenderer.imageAspectRatio(), 0.004f)
        assertEquals(
            WaveCardRenderer.imageAspectRatio(),
            CardWindowRenderer.imageAspectRatio(WidgetShape.WAVE_PHOTO)!!,
            0.0001f,
        )
    }

    // ── 渲染 ────────────────────────────────────────────────────────────

    @Test
    fun `双栏杂志渲染出照片窗口与白色正文区`() {
        val bitmap = render(magazine)
        try {
            // 左窗中部应是照片（山景照片的主色偏蓝绿，不会是纯白卡面）
            val leftWindow = bitmap.getPixel(
                (bitmap.width * 0.25f).toInt(),
                (bitmap.height * 0.28f).toInt(),
            )
            assertTrue("左窗应铺照片", leftWindow != Color.WHITE)

            // 两窗之间的白隙是卡面本身
            val gap = bitmap.getPixel(
                (bitmap.width * 0.502f).toInt(),
                (bitmap.height * 0.28f).toInt(),
            )
            assertEquals("两窗之间应露出白卡", Color.WHITE, gap)

            // 窗口下方的正文区是白卡
            val body = bitmap.getPixel(
                (bitmap.width * 0.5f).toInt(),
                (bitmap.height * 0.80f).toInt(),
            )
            assertEquals("正文区应是白卡", Color.WHITE, body)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `波浪渲染出照片、黑线与浅灰卡面`() {
        val bitmap = render(wave)
        try {
            // 上半是照片
            val photo = bitmap.getPixel(
                (bitmap.width * 0.5f).toInt(),
                (bitmap.height * 0.25f).toInt(),
            )
            assertTrue("上半应铺照片", photo != Color.parseColor("#EAE5E5"))

            // 下方是设计稿的浅灰卡面
            val card = bitmap.getPixel(
                (bitmap.width * 0.5f).toInt(),
                (bitmap.height * 0.90f).toInt(),
            )
            assertEquals("波浪以下应是 #EAE5E5 卡面", Color.parseColor("#EAE5E5"), card)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `波浪换色只改卡面，照片区不受影响`() {
        val tint = Color.rgb(244, 236, 228)
        val bitmap = render(wave.copy(backgroundColor = tint))
        try {
            val card = bitmap.getPixel(
                (bitmap.width * 0.5f).toInt(),
                (bitmap.height * 0.95f).toInt(),
            )
            assertEquals("卡面应跟随背景色", tint, card)

            val photo = bitmap.getPixel(
                (bitmap.width * 0.5f).toInt(),
                (bitmap.height * 0.2f).toInt(),
            )
            assertTrue("照片区不应被底色盖掉", photo != tint)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `双栏杂志的两扇窗可以分别替换`() {
        val dir = File(context.cacheDir, "magazine-slots").apply { mkdirs() }
        val leftFile = writeSolid(dir, "left.png", Color.RED)
        val rightFile = writeSolid(dir, "right.png", Color.BLUE)

        // 只换左窗：右窗仍是内置线稿（浅色纸面 + 灰笔画），不该变成左窗那张纯红
        val onlyLeft = render(magazine.copy(backgroundImagePath = leftFile))
        try {
            assertEquals(
                "左窗应铺用户的图",
                Color.RED,
                onlyLeft.getPixel((onlyLeft.width * 0.25f).toInt(), (onlyLeft.height * 0.28f).toInt()),
            )
            assertTrue(
                "右窗不该跟着左窗一起换",
                onlyLeft.getPixel((onlyLeft.width * 0.75f).toInt(), (onlyLeft.height * 0.28f).toInt()) != Color.RED,
            )
        } finally {
            onlyLeft.recycle()
        }

        // 只换右窗：左窗仍是内置照片（左窗居中 25% 处、右窗居中 75% 处）
        val onlyRight = render(magazine.copy(secondaryImagePath = rightFile))
        try {
            assertEquals(
                "右窗应铺用户给第二张图",
                Color.BLUE,
                onlyRight.getPixel((onlyRight.width * 0.75f).toInt(), (onlyRight.height * 0.28f).toInt()),
            )
            assertTrue(
                "左窗不该跟着右窗一起换",
                onlyRight.getPixel((onlyRight.width * 0.25f).toInt(), (onlyRight.height * 0.28f).toInt()) != Color.BLUE,
            )
        } finally {
            onlyRight.recycle()
        }

        // 两张都给：各就各位
        val both = render(
            magazine.copy(backgroundImagePath = leftFile, secondaryImagePath = rightFile),
        )
        try {
            assertEquals(
                Color.RED,
                both.getPixel((both.width * 0.25f).toInt(), (both.height * 0.28f).toInt()),
            )
            assertEquals(
                Color.BLUE,
                both.getPixel((both.width * 0.75f).toInt(), (both.height * 0.28f).toInt()),
            )
        } finally {
            both.recycle()
        }
    }

    @Test
    fun `清除右窗的自定义图后回退到内置线稿`() {
        val dir = File(context.cacheDir, "magazine-slots-reset").apply { mkdirs() }
        val rightFile = writeSolid(dir, "right-reset.png", Color.BLUE)
        val withRight = render(magazine.copy(secondaryImagePath = rightFile))
        val cleared = render(magazine.copy(secondaryImagePath = null))
        try {
            assertEquals(
                Color.BLUE,
                withRight.getPixel((withRight.width * 0.75f).toInt(), (withRight.height * 0.28f).toInt()),
            )
            val pristine = render(magazine)
            try {
                assertEquals(
                    "清掉第二张图应回到设计稿线稿，且与从未选过图一致",
                    pristine.getPixel((pristine.width * 0.75f).toInt(), (pristine.height * 0.28f).toInt()),
                    cleared.getPixel((cleared.width * 0.75f).toInt(), (cleared.height * 0.28f).toInt()),
                )
            } finally {
                pristine.recycle()
            }
        } finally {
            withRight.recycle()
            cleared.recycle()
        }
    }

    @Test
    fun `第二张图只属于双栏杂志，其余风格忽略它`() {
        assertTrue(WidgetStyle.hasSecondaryImageSlot(WidgetShape.MAGAZINE_SPLIT))
        // 波浪只有一块图片区；给了第二张图也不该有任何第二个入口
        assertFalse(WidgetStyle.hasSecondaryImageSlot(WidgetShape.WAVE_PHOTO))
        listOf(
            WidgetShape.SPLIT_IMAGE,
            WidgetShape.PICTURE_WORLD,
            WidgetShape.SHARE_CARD,
            WidgetShape.GREEN_NOTE,
            WidgetShape.RECTANGLE,
        ).forEach { assertFalse("$it 只有一块图片容器", WidgetStyle.hasSecondaryImageSlot(it)) }

        // 渲染侧：波浪挂上第二张图，画面与不挂时逐像素一致
        val dir = File(context.cacheDir, "magazine-slots-ignored").apply { mkdirs() }
        val stray = writeSolid(dir, "stray.png", Color.MAGENTA)
        val withStray = render(wave.copy(secondaryImagePath = stray))
        val plain = render(wave)
        try {
            assertEquals(
                plain.getPixel((plain.width * 0.5f).toInt(), (plain.height * 0.25f).toInt()),
                withStray.getPixel((withStray.width * 0.5f).toInt(), (withStray.height * 0.25f).toInt()),
            )
        } finally {
            withStray.recycle()
            plain.recycle()
        }
    }

    @Test
    fun `第二张图随样式往返 JSON`() {
        val json = magazine.copy(
            backgroundImagePath = "/files/bg_images/left.jpg",
            secondaryImagePath = "/files/bg_images/right.jpg",
        ).toJsonString()
        val restored = WidgetStyle.fromJsonString(json)
        assertEquals("/files/bg_images/left.jpg", restored.backgroundImagePath)
        assertEquals("/files/bg_images/right.jpg", restored.secondaryImagePath)
        // 指纹要覆盖它，否则预览缓存会复用旧位图
        assertTrue(
            magazine.copy(secondaryImagePath = "/a.png").cacheFingerprint() !=
                magazine.copy(secondaryImagePath = "/b.png").cacheFingerprint(),
        )
        // 老存档没有这个字段 → 读成 null，不报错
        assertNull(WidgetStyle.fromJsonString(magazine.toJsonString()).secondaryImagePath)
    }

    @Test
    fun `双栏杂志换色只改卡面，两窗图片仍在`() {
        val tint = Color.rgb(255, 244, 235)
        val bitmap = render(magazine.copy(backgroundColor = tint))
        try {
            val gap = bitmap.getPixel(
                (bitmap.width * 0.502f).toInt(),
                (bitmap.height * 0.28f).toInt(),
            )
            assertEquals("窗口之间的白隙应跟随卡面底色", tint, gap)

            val rightWindow = bitmap.getPixel(
                (bitmap.width * 0.75f).toInt(),
                (bitmap.height * 0.28f).toInt(),
            )
            assertTrue("右窗的线稿不应被底色盖掉", rightWindow != tint)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `双栏杂志的正文安全区在宽卡上仍落在窗口下方`() {
        // 4×2 是非原生尺寸：整幅被纵向压扁，正文区必须仍在窗口下方、排得下一行
        val bitmap = render(magazine, 250 to 110)
        try {
            val body = bitmap.getPixel(
                (bitmap.width * 0.5f).toInt(),
                (bitmap.height * 0.85f).toInt(),
            )
            assertEquals("宽卡上正文区仍是白卡", Color.WHITE, body)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `两款的最佳显示尺寸解析自预设而不落 JSON`() {
        val json = magazine.toJsonString()
        assertFalse("bestDisplaySize 不落 JSON", json.contains("bestDisplaySize"))
        assertEquals(
            WidgetDisplaySize.SQUARE_4X4,
            WidgetStyle.fromJsonString(json).bestDisplaySize,
        )
        assertEquals(
            WidgetDisplaySize.SQUARE_4X4,
            WidgetStyle.fromJsonString(wave.toJsonString()).bestDisplaySize,
        )
    }
}
