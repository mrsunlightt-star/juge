package com.juge.app

import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.CardWindowRenderer
import com.juge.app.render.SplitImageRenderer
import com.juge.app.render.traits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import android.graphics.BitmapFactory
import android.graphics.RectF
import kotlin.math.abs

/**
 * 图嵌分栏（`p_split_image`）：左侧 #FC4C4C 描边图片容器 + 右侧白色文字栏。
 *
 * 设计稿 `图嵌分栏.svg` 是 250×120 画布，与 4×2 卡面同比例，因此这里的几何断言
 * 直接锁设计稿的像素值，避免后续调参把红框或文字栏挪位。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SplitImageStyleTest {

    @Test
    fun `图嵌分栏归入萌宠风格并默认四比二`() {
        val (name, style) = WidgetStyle.PET_PRESETS.single { it.first == "图嵌分栏" }
        assertEquals("图嵌分栏", name)
        assertEquals("p_split_image", style.presetId)
        assertEquals(WidgetShape.SPLIT_IMAGE, style.shape)
        assertEquals("split_image_rabbit", style.presetImageResName)
        assertEquals(WidgetDisplaySize.WIDE_4X2, style.bestDisplaySize)
        // 直角满幅白卡 + 可换底色（整卡铺，不是文本区专用）
        assertEquals(0f, style.cornerRadiusDp)
        assertTrue(WidgetStyle.supportsBackgroundColor(style.shape))
        assertFalse(
            "底色铺整卡，界面文案应是「小组件背景颜色」而不是「文本显示区背景颜色」",
            WidgetStyle.hasTextAreaBackground(style.shape),
        )
        // 设计稿没有阴影滤镜，预设也不该声明投影
        assertFalse("设计稿没有投影，不应打开整卡投影", style.showCardShadow)
    }

    @Test
    fun `图片容器落在设计稿的红色描边范围`() {
        val outer = RectF(0f, 0f, 250f, 120f)
        val image = SplitImageRenderer.imageRect(outer)
        // 描边居中：rect x=1.5 w=79 + stroke 3 → 可见范围 x 0~81；纵向 0~120（出血到卡片边）
        assertEquals(0f, image.left, 0.01f)
        assertEquals(81f, image.right, 0.3f)
        assertEquals(0f, image.top, 0.01f)
        assertEquals(120f, image.bottom, 0.01f)
        // 容器比例 = 81/120 = 0.675，与内置素材 631×973 一致
        assertEquals(0.675f, image.width() / image.height(), 0.005f)
    }

    @Test
    fun `正文安全区完全落在红色图片容器右侧`() {
        val outer = RectF(0f, 0f, 250f, 120f)
        val image = SplitImageRenderer.imageRect(outer)
        val text = SplitImageRenderer.textRect(outer)

        assertTrue("正文不得压到红框或图片", text.left > image.right)
        assertTrue("正文不得越出卡片右沿", text.right <= outer.right)
        assertTrue("正文不得越出卡片上沿", text.top >= outer.top)
        assertTrue("正文不得越出卡片下沿", text.bottom <= outer.bottom)
        // 文字栏要有足够宽度排下正文（设计稿右侧是整块白卡）
        assertTrue(
            "文字栏宽度应占卡片一半以上：${text.width() / outer.width()}",
            text.width() / outer.width() >= 0.55f,
        )
    }

    @Test
    fun `图片容器比例走统一的裁图入口`() {
        val aspect = requireNotNull(CardWindowRenderer.imageAspectRatio(WidgetShape.SPLIT_IMAGE))
        assertEquals(SplitImageRenderer.imageAspectRatio(), aspect, 0.0001f)
        // 内置素材按容器比例出图，铺进容器不会被再裁一刀
        val options = BitmapFactory.Options().apply { inScaled = false }
        val bitmap = RuntimeEnvironment.getApplication().resources
            .openRawResource(R.drawable.split_image_rabbit)
            .use { BitmapFactory.decodeStream(it, null, options) }
            ?: error("图嵌分栏素材无法解码")
        try {
            assertEquals(
                "素材比例应与容器一致（649×960 量级）",
                aspect,
                bitmap.width.toFloat() / bitmap.height,
                0.01f,
            )
            assertTrue("素材长边应达到 4×2 渲染所需的分辨率", bitmap.height >= 900)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `渲染出来的图片容器是红框且有白色文字栏`() {
        val style = WidgetStyle.PRESETS.single { it.presetId == "p_split_image" }
        val bitmap = WidgetCanvasRenderer.render(
            context = RuntimeEnvironment.getApplication(),
            widthDp = 250,
            heightDp = 110,
            content = "",
            style = style,
        )
        try {
            // 红框左上角（容器左沿出血到卡片边，取框内一点点）
            val frame = bitmap.getPixel(
                (bitmap.width * 0.005f).toInt(),
                (bitmap.height * 0.02f).toInt(),
            )
            assertEquals("红框颜色应取自设计稿 #FC4C4C", 0xFC4C4C, frame and 0xFFFFFF)

            // 右侧文字栏：纯白卡面
            val panel = bitmap.getPixel(
                (bitmap.width * 0.70f).toInt(),
                (bitmap.height * 0.50f).toInt(),
            )
            assertEquals("文字栏应是白卡底色", 0xFFFFFF, panel and 0xFFFFFF)

            // 红框右侧边界：容器外沿之后应立刻回到白卡（说明描边没有糊出容器）
            val rightEdge = SplitImageRenderer.imageRect(
                RectF(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat())
            ).right
            val justOutside = bitmap.getPixel(
                (rightEdge + 6f).toInt(),
                (bitmap.height * 0.5f).toInt(),
            )
            assertEquals("容器右侧应是白卡", 0xFFFFFF, justOutside and 0xFFFFFF)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `图嵌分栏自带直角卡面但允许调圆角`() {
        val traits = WidgetShape.SPLIT_IMAGE.traits()
        // 设计稿是直角，但白卡不是「素材画好的角」——圆角设置仍然对用户开放
        assertFalse("设计稿是直角，但不需要强制锁死用户的圆角设置", traits.forcesSquareCorners)
        assertFalse("白卡铺满整卡，不属于透明卡", traits.transparentCard)
        assertTrue("图片由家族自己铺进容器", traits.drawsOwnBackground)
        assertNotNull("走卡面嵌图片容器这条家族线", ShapeFamilyProbe.familyOf(WidgetShape.SPLIT_IMAGE))
    }
}

/** 让测试能读到 internal 的家族分派 */
private object ShapeFamilyProbe {
    fun familyOf(shape: WidgetShape): Any = shape.traits().family
}
