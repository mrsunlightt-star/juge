package com.juge.app

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.CardTextRenderer
import com.juge.app.render.PostRenderer
import com.juge.app.render.RenderScene
import com.juge.app.render.traits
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

/**
 * 帖文（`p_post`）：设计稿 `帖文.svg` / `帖文.png` 是 244×254 的画布，
 * 白色方卡 `rect x=2 y=1 w=240 h=250 rx=5 fill=#FCFAFA`，卡上一条
 * 「头像 + 更多菜单」信息栏、一条 0.3px 分隔线，底部一排点赞 / 评论 / 收藏 / 分享图标。
 * 纯代码绘制（路线 A），只有头像是内置位图 `post_avatar`。
 *
 * 本文件锁住产品要求的四件事：**归类明信片风格、默认 4×4**；
 * **头像 / 分隔线 / 动作栏按设计稿比例落位**；**正文不压分隔线与底部图标**；
 * **卡面底色可换、卡外透壁纸**。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PostStyleTest {

    private val context = RuntimeEnvironment.getApplication()
    private val style: WidgetStyle = WidgetStyle.PRESETS.single { it.presetId == "p_post" }

    private fun render(widthDp: Int, heightDp: Int, content: String = ""): Bitmap =
        WidgetCanvasRenderer.render(context, widthDp, heightDp, content, style)

    @Test
    fun `帖文归类明信片风格且默认四比四`() {
        assertNotNull(
            "帖文应出现在明信片风格的代码绘制组",
            WidgetStyle.POSTCARD_CODE_PRESETS.firstOrNull { it.first == "帖文" },
        )
        assertEquals(
            "p_post",
            WidgetStyle.POSTCARD_CODE_PRESETS.single { it.first == "帖文" }.second.presetId,
        )
        assertEquals(WidgetDisplaySize.SQUARE_4X4, style.bestDisplaySize)
        assertEquals(WidgetShape.POST, style.shape)
        assertTrue("帖文是会员风格", WidgetStyle.isProPreset(style))
        assertEquals("帖文", WidgetStyle.presetDisplayName(style))
        // 没有整幅素材：卡面、头像框、分隔线与图标全部由代码绘制
        assertNull(style.presetImageResName)
        assertNull(style.presetImageResNameSquare)
    }

    @Test
    fun `卡面是设计稿的白底且卡外透壁纸`() {
        assertEquals(Color.parseColor("#FCFAFA"), style.backgroundColor)
        assertEquals(5f, style.cornerRadiusDp, 0.001f) // 设计稿 rx=5 / 250
        assertFalse("卡面投影由 PostRenderer 画在卡面外沿", style.showCardShadow)
        assertTrue("卡面外那圈要给投影留位置，不能铺底色", WidgetShape.POST.traits().transparentCard)
        assertTrue("卡面可换色", WidgetStyle.supportsBackgroundColor(WidgetShape.POST))
        assertFalse(WidgetStyle.hasTextAreaBackground(WidgetShape.POST))
        assertTrue(canAdjustCardCorner(WidgetShape.POST))
        assertFalse(WidgetShape.POST.traits().forcesSquareCorners)
        assertTrue("头像与动作栏由家族自己摆，不走整卡铺图", WidgetShape.POST.traits().drawsOwnBackground)
    }

    @Test
    fun `卡面头像与动作栏按设计稿比例落位`() {
        val outer = RectF(0f, 0f, 244f, 254f)
        val card = PostRenderer.cardRect(outer)
        assertEquals(2f, card.left, 0.01f)
        assertEquals(242f, card.right, 0.01f)
        assertEquals(1f, card.top, 0.01f)
        assertEquals(251f, card.bottom, 0.01f)

        val avatar = PostRenderer.avatarRect(outer)
        assertEquals(13f, avatar.left, 0.01f)
        assertEquals(2f, avatar.top, 0.01f)
        assertEquals(25f, avatar.width(), 0.01f)
        assertEquals(25f, avatar.height(), 0.01f)

        // 头像底边与分隔线之间必须留住设计稿那段缝（27 → 31.35，约 4.35/254 卡高）
        val designGap = (31.35f - 27f) / 254f
        assertEquals(designGap, (PostRenderer.dividerY(outer) - avatar.bottom) / outer.height(), 0.002f)

        // 组件被拖成 4×2 时头像仍是正方，且底边不会压过横线
        val wide = PostRenderer.avatarRect(RectF(0f, 0f, 250f, 110f))
        assertEquals(wide.width(), wide.height(), 0.01f)
        assertTrue(
            "4×2 下头像底边 ${wide.bottom} 不应压到分隔线 ${PostRenderer.dividerY(RectF(0f, 0f, 250f, 110f))}",
            wide.bottom < PostRenderer.dividerY(RectF(0f, 0f, 250f, 110f)),
        )

        // 分隔线在卡面上沿往下 30.35/250；动作栏四个图标横跨左右两侧
        assertEquals(1f + 250f * PostRenderer.DIVIDER_FRACTION, PostRenderer.dividerY(outer), 0.05f)
        val actions = PostRenderer.actionRects(outer)
        assertEquals(4, actions.size)
        assertTrue("动作栏第一个图标在左侧", actions.first().left < outer.width() * 0.2f)
        assertTrue("动作栏最后一个图标在右侧", actions.last().right > outer.width() * 0.8f)
        assertTrue("动作栏在卡面下部", actions.first().top > outer.height() * 0.85f)
    }

    @Test
    fun `正文安全区在分隔线与动作栏之间`() {
        val outer = RectF(0f, 0f, 250f, 250f)
        val text = PostRenderer.textRect(outer)
        val dividerY = PostRenderer.dividerY(outer)
        val actions = PostRenderer.actionRects(outer)

        assertTrue("正文不能压到分隔线", text.top > dividerY)
        assertTrue("正文不能压到底部动作栏", text.bottom < actions.minOf { it.top })
        assertTrue("正文左沿应在卡面内", text.left > outer.left)
        assertTrue("正文右沿应在卡面内", text.right < outer.right)
        assertTrue("正文区应保留足够宽度", text.width() / outer.width() >= 0.70f)
        assertTrue("正文区应保留足够高度", text.height() / outer.height() >= 0.55f)
    }

    @Test
    fun `正文安全区被 CardTextRenderer 采纳`() {
        val scene = RenderScene(
            context = context,
            content = "",
            style = style,
            scale = 1f,
            densityScale = 1f,
            targetWidth = 250,
            targetHeight = 250,
            bitmap = Bitmap.createBitmap(250, 250, Bitmap.Config.ARGB_8888),
        )
        try {
            val box = CardTextRenderer.textBoxFor(scene)
            val expected = PostRenderer.textRect(scene.outerRect)
            assertEquals(expected.left, box.left, 0.01f)
            assertEquals(expected.top, box.top, 0.01f)
            assertEquals(expected.width(), box.width, 0.01f)
            assertEquals(expected.height(), box.height, 0.01f)
        } finally {
            scene.bitmap.recycle()
        }
    }

    @Test
    fun `渲染出白卡头像与底部爱心`() {
        val bitmap = render(250, 250, "生活不止眼前的苟且")
        try {
            // 卡面中心偏下一块（正文之外）应是设计稿的近白 #FCFAFA
            val cardPixel = bitmap.getPixel((bitmap.width * 0.90f).toInt(), (bitmap.height * 0.40f).toInt())
            assertEquals(255, Color.alpha(cardPixel))
            assertTrue("卡面红通道应接近 #FC，实际 ${Color.red(cardPixel)}", Color.red(cardPixel) >= 246)
            assertTrue("卡面绿通道应接近 #FA，实际 ${Color.green(cardPixel)}", Color.green(cardPixel) >= 244)

            // 卡面左侧那 2/244 的留白是投影区，最左一列必须透明
            assertEquals(0, Color.alpha(bitmap.getPixel(0, bitmap.height / 2)))

            // 头像区域应有明显非卡面像素（猫咪图）
            val outer = RectF(0f, 0f, 250f, 250f)
            val avatar = PostRenderer.avatarRect(outer)
            val sx = bitmap.width / 250f
            val sy = bitmap.height / 250f
            var nonCard = 0
            for (y in (avatar.top * sy).toInt() until (avatar.bottom * sy).toInt()) {
                for (x in (avatar.left * sx).toInt() until (avatar.right * sx).toInt()) {
                    val c = bitmap.getPixel(x, y)
                    if (kotlin.math.abs(Color.red(c) - 0xFC) > 24 ||
                        kotlin.math.abs(Color.green(c) - 0xFA) > 24 ||
                        kotlin.math.abs(Color.blue(c) - 0xFA) > 24
                    ) {
                        nonCard++
                    }
                }
            }
            assertTrue("头像区域应画上猫咪图，实际差异像素 $nonCard", nonCard > 100)

            // 底部爱心：#FC5151
            val heart = PostRenderer.actionRects(outer).first()
            val insideHeart = bitmap.getPixel(
                ((heart.left + heart.width() * 0.5f) * sx).toInt(),
                ((heart.top + heart.height() * 0.55f) * sy).toInt(),
            )
            assertTrue(
                "爱心应为 #FC5151，实际 #${Integer.toHexString(insideHeart)}",
                Color.red(insideHeart) >= 200 && Color.green(insideHeart) <= 130,
            )
        } finally {
            bitmap.recycle()
        }
    }
}
