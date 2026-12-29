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
 * 帖文（`p_post`）：设计稿 `帖文 1223.svg` 是 244×254 的画布，
 * 白色方卡 `rect width=240 height=250 transform=translate(2 1) fill=#FCFAFA`（预设默认圆角统一 5dp），卡上一条
 * 「32×33 头像 + 更多菜单」顶部栏（已移除旧分隔线），底部一排点赞 / 评论 / 收藏 / 分享图标
 * （1223 稿缩小图标：更多菜单与评论 / 收藏 / 分享降到 50% 不透明度；随后应用户要求再改
 * 纤细：评论 / 收藏 / 分享 1.0 描边、更多圆点 r=1.5、爱心改空心描边，外框不变）。
 * 纯代码绘制（路线 A），只有头像是内置位图 `post_avatar`。
 *
 * 本文件锁住产品要求的四件事：**归类明信片风格、默认 4×4**；
 * **头像 / 动作栏按设计稿比例落位**；**正文不压头像栏与底部图标**；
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
        // 没有整幅素材：卡面、头像框与图标全部由代码绘制
        assertNull(style.presetImageResName)
        assertNull(style.presetImageResNameSquare)
    }

    @Test
    fun `卡面是设计稿的白底且卡外透壁纸`() {
        assertEquals(Color.parseColor("#FCFAFA"), style.backgroundColor)
        assertEquals("预设默认圆角统一为 5dp", 5f, style.cornerRadiusDp, 0.001f)
        assertFalse("卡面投影由 PostRenderer 画在卡面外沿", style.showCardShadow)
        assertTrue("卡面外那圈要给投影留位置，不能铺底色", WidgetShape.POST.traits().transparentCard)
        assertTrue("卡面可换色", WidgetStyle.supportsBackgroundColor(WidgetShape.POST))
        assertFalse(WidgetStyle.hasTextAreaBackground(WidgetShape.POST))
        assertTrue(canAdjustCardCorner(WidgetShape.POST))
        assertFalse(WidgetShape.POST.traits().forcesSquareCorners)
        assertTrue("头像与动作栏由家族自己摆，不走整卡铺图", WidgetShape.POST.traits().drawsOwnBackground)
    }

    @Test
    fun `卡面32x33头像与动作栏按设计稿比例落位`() {
        val outer = RectF(0f, 0f, 244f, 254f)
        val card = PostRenderer.cardRect(outer)
        assertEquals(2f, card.left, 0.01f)
        assertEquals(242f, card.right, 0.01f)
        assertEquals(1f, card.top, 0.01f)
        assertEquals(251f, card.bottom, 0.01f)

        val avatar = PostRenderer.avatarRect(outer)
        assertEquals(13f, avatar.left, 0.01f)
        assertEquals(2f, avatar.top, 0.01f)
        assertEquals(32f, avatar.width(), 0.01f)
        assertEquals(33f, avatar.height(), 0.01f)
        assertEquals(35f / 254f, avatar.bottom / outer.height(), 0.001f)

        // 组件被拖成 4×2 时头像仍保持 32:33，且底边不会越过 35/254 的顶部栏下沿
        val wideOuter = RectF(0f, 0f, 250f, 110f)
        val wide = PostRenderer.avatarRect(wideOuter)
        assertEquals(32f / 33f, wide.width() / wide.height(), 0.001f)
        assertTrue(
            "4×2 下头像底边 ${wide.bottom} 不应超过顶部栏下沿 ${wideOuter.height() * 35f / 254f}",
            wide.bottom <= wideOuter.height() * 35f / 254f + 0.01f,
        )
        assertEquals(32f / 33f, PostRenderer.imageAspectRatio(), 0.0001f)

        // 动作栏四个图标横跨左右两侧
        val actions = PostRenderer.actionRects(outer)
        assertEquals(4, actions.size)
        assertTrue("动作栏第一个图标在左侧", actions.first().left < outer.width() * 0.2f)
        assertTrue("动作栏最后一个图标在右侧", actions.last().right > outer.width() * 0.8f)
        assertTrue("动作栏在卡面下部", actions.first().top > outer.height() * 0.85f)
    }

    @Test
    fun `正文安全区在头像栏与动作栏之间`() {
        val outer = RectF(0f, 0f, 250f, 250f)
        val text = PostRenderer.textRect(outer)
        val avatar = PostRenderer.avatarRect(outer)
        val actions = PostRenderer.actionRects(outer)

        assertTrue("正文不能压到头像栏", text.top > avatar.bottom)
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

            // 1218 稿移除了旧分隔线，1223 稿沿用，顶部栏中段应保持整片卡面底色
            val headerProbe = bitmap.getPixel(
                bitmap.width / 2,
                (bitmap.height * 31.35f / 254f).toInt(),
            )
            assertTrue(
                "顶部栏不应再有分隔线，实际 #${Integer.toHexString(headerProbe)}",
                Color.red(headerProbe) >= 246 && Color.green(headerProbe) >= 244,
            )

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

            // 底部爱心：细线重制后是 #FC5151 空心描边，外框不变
            val heart = PostRenderer.actionRects(outer).first()
            var redPixels = 0
            for (y in (heart.top * sy).toInt()..(heart.bottom * sy).toInt()) {
                for (x in (heart.left * sx).toInt()..(heart.right * sx).toInt()) {
                    val c = bitmap.getPixel(x, y)
                    if (Color.red(c) >= 200 && Color.green(c) <= 130) redPixels++
                }
            }
            assertTrue("爱心应保留 #FC5151 描边，实际红色像素 $redPixels", redPixels > 20)
            val heartCenter = bitmap.getPixel(
                (heart.centerX() * sx).toInt(),
                (heart.centerY() * sy).toInt(),
            )
            assertTrue(
                "纤细版爱心改空心描边，中心应露出卡面底色，实际 #${Integer.toHexString(heartCenter)}",
                Color.red(heartCenter) >= 240 && Color.green(heartCenter) >= 240,
            )

            // 默认圆角统一 5dp：设计稿 (2.5, 1.5) 处已落在圆角外，不应是不透明卡面
            val corner = bitmap.getPixel((2.5f * sx).toInt(), (1.5f * sy).toInt())
            assertTrue("5dp 圆角外的左上角应透明或仅有极淡投影，实际 alpha=${Color.alpha(corner)}", Color.alpha(corner) < 64)
            // 圆角内侧（头像左侧留白处）仍应是 #FCFAFA 卡面
            val inside = bitmap.getPixel((8f * sx).toInt(), (8f * sy).toInt())
            assertEquals("圆角内侧卡面应不透明", 255, Color.alpha(inside))
            assertTrue("卡面应接近 #FCFAFA", Color.red(inside) >= 246 && Color.green(inside) >= 244)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `次要图标与更多菜单按设计稿降到半透明`() {
        val bitmap = render(250, 250, "生活不止眼前的苟且")
        try {
            val sx = bitmap.width / 250f
            val sy = bitmap.height / 250f
            val outer = RectF(0f, 0f, 250f, 250f)

            // 评论图标：路径本身 #79747E，不透明度 50%，压在 #FCFAFA 卡面上时
            // 最深处 ≈ (187,183,188)；若漏掉 0.5 透明度会掉到 (121,116,126)。
            val commentRect = PostRenderer.actionRects(outer)[1]
            var minCommentRed = 255
            for (y in (commentRect.top * sy).toInt()..(commentRect.bottom * sy).toInt()) {
                for (x in (commentRect.left * sx).toInt()..(commentRect.right * sx).toInt()) {
                    minCommentRed = minOf(minCommentRed, Color.red(bitmap.getPixel(x, y)))
                }
            }
            assertTrue(
                "评论图标应为 50% 不透明（最深处红通道约 187，实际 $minCommentRed）",
                minCommentRed in 176..198,
            )

            // 右上角更多菜单三点：50% #948E8E 压在 #FCFAFA 上 ≈ (200,196,196)；
            // 若不透明会掉到 (148,142,142)。
            var minDotRed = 255
            val dotLeft = (226f / 244f * 250f * sx).toInt()
            val dotRight = (234f / 244f * 250f * sx).toInt()
            val dotTop = (8f / 254f * 250f * sy).toInt()
            val dotBottom = (26f / 254f * 250f * sy).toInt()
            for (y in dotTop..dotBottom) {
                for (x in dotLeft..dotRight) {
                    minDotRed = minOf(minDotRed, Color.red(bitmap.getPixel(x, y)))
                }
            }
            assertTrue(
                "更多菜单圆点应为 50% 不透明（最深处红通道约 200，实际 $minDotRed）",
                minDotRed in 190..210,
            )
        } finally {
            bitmap.recycle()
        }
    }
}
