package com.juge.app.render

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.core.content.ContextCompat
import com.juge.app.R

/**
 * 帖文：白色方卡上一条带「头像 + 更多菜单」的信息栏，下面是正文留白，
 * 底部一排「点赞 / 评论 / 收藏 / 分享」矢量图标。
 *
 * 设计稿 `帖文.svg`（244×254 画布）实测：
 * - 卡面：`<rect x=2 y=1 width=240 height=250 rx=5 fill=#FCFAFA>`，
 *   左右各留 2px、上下各留 1/3px 给投影；**底色可换**；
 * - 卡面投影：`feMorphology radius=1 dilate` + `feOffset dy=1` + `feGaussianBlur σ=0.5`
 *   + 10% (95,88,88)；
 * - 头像：`rect x=13 y=2 w=25 h=25 rx=5`，铺设计稿内嵌的 2048×2048 猫咪图，
 *   带 `dy=1 / σ=0.5 / 25% 黑` 投影；
 * - 分隔线：`line (2,30.85)→(242,31.85)`，`stroke-width=0.3 / #DDDCDC @ 0.8`；
 * - 右上角：`three dots` 竖排圆点（x=230、y=11/17/23、r=2、#948E8E）；
 * - 底部动作栏：爱心 `#FC5151`、评论 / 收藏 / 发送 `#79747E`，四个矢量图标
 *   （包围盒见下面的 `*_RECT` 常量）。
 *
 * 走**路线 A（无整幅素材）**：卡面、投影、分隔线与图标全部由本渲染器按设计稿比例现画；
 * 只有头像是一张内置位图（`post_avatar`）。自定义背景图只铺进头像框（按 1:1 裁切），
 * 不盖到卡面与卡外那圈透明投影区。
 */
internal object PostRenderer {

    /** 设计稿画布 244×254 */
    private const val CANVAS_WIDTH = 244f
    private const val CANVAS_HEIGHT = 254f

    // 卡面（设计稿 rect x=2 y=1 w=240 h=250，四周留投影边）
    private val CARD_RECT = floatArrayOf(2f, 1f, 242f, 251f)

    /** 卡面投影：`dilate 1 / dy=1 / σ=0.5 / 10% (95,88,88)` */
    private const val CARD_SHADOW_DY = 1f / CANVAS_HEIGHT
    private const val CARD_SHADOW_SIGMA = 0.5f / CANVAS_HEIGHT
    private const val CARD_SHADOW_COLOR = 0x1A5F5858

    // 头像：设计稿 rect x=13 y=2 w=25 h=25 rx=5，带 dy=1 / σ=0.5 / 25% 黑 投影
    private val AVATAR_RECT = floatArrayOf(13f, 2f, 38f, 27f)
    private const val AVATAR_RADIUS_RATIO = 5f / 25f
    private const val AVATAR_SHADOW_DY = 1f / CANVAS_HEIGHT
    private const val AVATAR_SHADOW_SIGMA = 0.5f / CANVAS_HEIGHT
    private const val AVATAR_SHADOW_COLOR = 0x40000000

    /** 分隔线：设计稿 (2,30.85)→(242,31.85)，0.3px #DDDCDC @ 0.8 */
    private const val DIVIDER_Y = 31.35f / CANVAS_HEIGHT
    /** 分隔线相对卡面上沿的位置（卡面 y 1~251）：测试与文档共用这份口径 */
    val DIVIDER_FRACTION: Float = (31.35f - 1f) / 250f
    private const val DIVIDER_STROKE = 0.3f / CANVAS_HEIGHT
    private val DIVIDER_COLOR = Color.argb(204, 0xDD, 0xDC, 0xDC)

    /** 右上角更多菜单：三个 r=2 圆点，包围盒 x 228~232 / y 9~25 */
    private val MORE_RECT = floatArrayOf(228f, 9f, 232f, 25f)
    private const val MORE_ASPECT = 4f / 16f

    /** 底部动作栏四个图标的包围盒（设计稿画布坐标） */
    private val HEART_RECT = floatArrayOf(16.3f, 226.6f, 37.1f, 243.9f)
    private val COMMENT_RECT = floatArrayOf(75.6f, 227.6f, 92.4f, 244.4f)
    private val BOOKMARK_RECT = floatArrayOf(141.1f, 228.5f, 152.9f, 243.5f)
    private val SEND_RECT = floatArrayOf(202.5f, 229.3f, 218.4f, 242.7f)
    private val HEART_ASPECT = 20.8f / 17.3f
    private val COMMENT_ASPECT = 16.8f / 16.8f
    private val BOOKMARK_ASPECT = 11.8f / 15f
    private val SEND_ASPECT = 15.9f / 13.4f

    /**
     * 正文安全区：分隔线以下的整片留白，停在动作栏上方。
     *
     * 分隔线在 12.3%，动作栏最高点在 89.2%；正文从 17.3% 起排、左右各留 4.9%，
     * 下沿停在 85% 不压图标。行数预算的底部余量放宽到 4dp——下沿之外只有卡面本身。
     */
    private const val TEXT_LEFT = 12f / CANVAS_WIDTH
    private const val TEXT_TOP = 44f / CANVAS_HEIGHT
    private const val TEXT_RIGHT = 232f / CANVAS_WIDTH
    private const val TEXT_BOTTOM = 216f / CANVAS_HEIGHT

    const val TEXT_BOTTOM_PADDING_DP = 4f

    /** 设计稿矩形 → 当前卡面矩形（x / y 各自按画布比例映射） */
    private fun mapRect(outerRect: RectF, spec: FloatArray): RectF = RectF(
        outerRect.left + outerRect.width() * (spec[0] / CANVAS_WIDTH),
        outerRect.top + outerRect.height() * (spec[1] / CANVAS_HEIGHT),
        outerRect.left + outerRect.width() * (spec[2] / CANVAS_WIDTH),
        outerRect.top + outerRect.height() * (spec[3] / CANVAS_HEIGHT),
    )

    /** 卡面矩形（设计稿里卡面本身的可见范围，不含投影） */
    fun cardRect(outerRect: RectF): RectF = mapRect(outerRect, CARD_RECT)

    /**
     * 头像矩形（始终正方，且与横线之间始终留有设计稿那段缝）。
     *
     * 边长按卡面**短边**换算（266 宽 / 254 高 里取小的那个）：
     * - x / y 各自独立映射会把头像拉成扁圆角矩形，4×2 下尤其明显；
     * - 只按宽度换算（旧做法）在 4×2 上会把头像撑到 22% 卡高，底边直接压过
     *   12.3% 处的分隔线，设计稿里 27→31.35 那段 4px 间距就没了。
     *
     * 分隔线的 y 本来就按高度比例取，所以头像也按同一个「高度基准」缩放：
     * 4×4 上与设计稿 1:1 对齐，拖成 4×2 时头像变小、但底边到横线的缝始终保留。
     */
    fun avatarRect(outerRect: RectF): RectF {
        val scale = minOf(
            outerRect.width() / CANVAS_WIDTH,
            outerRect.height() / CANVAS_HEIGHT,
        )
        val size = (AVATAR_RECT[2] - AVATAR_RECT[0]) * scale
        val left = outerRect.left + outerRect.width() * (AVATAR_RECT[0] / CANVAS_WIDTH)
        val top = outerRect.top + outerRect.height() * (AVATAR_RECT[1] / CANVAS_HEIGHT)
        return RectF(left, top, left + size, top + size)
    }

    /** 头像框宽高比（1:1）：用户换图时按它裁切（`CropImageHelper.cropTargetForWidget`） */
    fun imageAspectRatio(): Float = 1f

    /** 底部动作栏四个图标（爱心 / 评论 / 收藏 / 分享）的矩形 */
    fun actionRects(outerRect: RectF): List<RectF> = listOf(
        mapRect(outerRect, HEART_RECT),
        mapRect(outerRect, COMMENT_RECT),
        mapRect(outerRect, BOOKMARK_RECT),
        mapRect(outerRect, SEND_RECT),
    )

    /** 正文安全区（分隔线以下、动作栏以上） */
    fun textRect(outerRect: RectF): RectF = RectF(
        outerRect.left + outerRect.width() * TEXT_LEFT,
        outerRect.top + outerRect.height() * TEXT_TOP,
        outerRect.left + outerRect.width() * TEXT_RIGHT,
        outerRect.top + outerRect.height() * TEXT_BOTTOM,
    )

    /** 分隔线的 y（设计稿 31.35/254） */
    fun dividerY(outerRect: RectF): Float = outerRect.top + outerRect.height() * DIVIDER_Y

    /**
     * 画卡面投影、卡面、头像、分隔线、更多菜单与底部动作栏。
     *
     * 卡面底色跟「小组件背景颜色」与「背景不透明度」走（默认 #FCFAFA）；
     * 自定义背景图只铺进那枚头像框（按 1:1 裁切），不盖到卡面与卡外那圈透明投影区。
     */
    fun drawChrome(scene: RenderScene) {
        val alpha = scene.alpha
        val canvas = scene.canvas
        val outer = scene.outerRect
        val card = cardRect(outer)
        val densityScale = scene.densityScale
        val radius = scene.effectiveCornerRadiusDp * densityScale
        val cardPath = Path().apply { addRoundRect(card, radius, radius, Path.Direction.CW) }
        val outsideCard = Path().apply {
            addRect(outer, Path.Direction.CW)
            op(cardPath, Path.Op.DIFFERENCE)
        }

        if (alpha > 0) {
            val fillColor = scene.style.backgroundColor
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fillColor
                if (Color.alpha(color) < 255) color = color or 0xFF000000.toInt()
                setShadowLayer(
                    CARD_SHADOW_SIGMA * scene.targetHeight / 0.57735f,
                    0f,
                    CARD_SHADOW_DY * scene.targetHeight,
                    CARD_SHADOW_COLOR,
                )
                this.alpha = alpha
            }
            canvas.save()
            canvas.clipPath(outsideCard)
            canvas.drawPath(cardPath, shadowPaint)
            canvas.restore()

            val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fillColor
                this.alpha = (Color.alpha(fillColor) * alpha / 255f).toInt().coerceIn(0, 255)
            }
            canvas.drawPath(cardPath, cardPaint)
        }

        drawAvatar(scene, card)

        // 分隔线：设计稿是一根几乎水平的细线，压在卡面左右边上
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = DIVIDER_COLOR
            this.alpha = (Color.alpha(DIVIDER_COLOR) * alpha / 255f).toInt().coerceIn(0, 255)
            style = Paint.Style.STROKE
            strokeWidth = (DIVIDER_STROKE * scene.targetHeight).coerceAtLeast(1f)
        }
        canvas.drawLine(
            card.left,
            outer.top + outer.height() * DIVIDER_Y,
            card.right,
            outer.top + outer.height() * DIVIDER_Y + dividerPaint.strokeWidth,
            dividerPaint,
        )

        drawVector(canvas, scene, R.drawable.post_more, mapRect(outer, MORE_RECT), MORE_ASPECT, alpha)
        val icons = actionRects(outer)
        listOf(
            Triple(R.drawable.post_heart, HEART_ASPECT, icons[0]),
            Triple(R.drawable.post_comment, COMMENT_ASPECT, icons[1]),
            Triple(R.drawable.post_bookmark, BOOKMARK_ASPECT, icons[2]),
            Triple(R.drawable.post_send, SEND_ASPECT, icons[3]),
        ).forEach { (resId, aspect, rect) ->
            drawVector(canvas, scene, resId, rect, aspect, alpha)
        }
    }

    /** 头像：先在外沿画设计稿那层 `dy=1 / σ=0.5 / 25% 黑` 投影，再压圆角图 */
    private fun drawAvatar(scene: RenderScene, card: RectF) {
        val alpha = scene.alpha
        if (alpha <= 0) return
        val canvas = scene.canvas
        val avatar = avatarRect(scene.outerRect)
        val radius = avatar.width() * AVATAR_RADIUS_RATIO
        val avatarPath = Path().apply { addRoundRect(avatar, radius, radius, Path.Direction.CW) }
        val outside = Path().apply {
            addRect(card, Path.Direction.CW)
            op(avatarPath, Path.Op.DIFFERENCE)
        }

        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            this.alpha = alpha
            setShadowLayer(
                AVATAR_SHADOW_SIGMA * scene.targetHeight / 0.57735f,
                0f,
                AVATAR_SHADOW_DY * scene.targetHeight,
                AVATAR_SHADOW_COLOR,
            )
        }
        canvas.save()
        canvas.clipPath(outside)
        canvas.drawPath(avatarPath, shadowPaint)
        canvas.restore()

        // 头像：用户自选图 → 内置素材 `post_avatar`，只铺进那枚 25×25 的圆角框
        val bitmap = scene.bgBitmap
            ?: WidgetRenderKernel.getPresetImage(
                scene.context,
                "post_avatar",
                scene.targetWidth,
                scene.targetHeight,
            )?.also { scene.bgFromCache = true }
        if (bitmap != null) {
            canvas.save()
            canvas.clipPath(avatarPath)
            BgImageRenderer.drawBgImage(canvas, bitmap, avatar, scene.style)
            canvas.restore()
            if (!scene.bgFromCache && !bitmap.isRecycled) bitmap.recycle()
        }
    }

    /** 把一个设计稿导出的矢量图标画到 [rect] 里（保持设计稿宽高比，按 rect 宽度缩放） */
    private fun drawVector(
        canvas: Canvas,
        scene: RenderScene,
        resId: Int,
        rect: RectF,
        aspect: Float,
        alpha: Int,
    ) {
        val drawable = ContextCompat.getDrawable(scene.context, resId) ?: return
        val width = rect.width()
        val height = width / aspect
        val top = rect.centerY() - height / 2f
        drawable.setBounds(
            rect.left.toInt(),
            top.toInt(),
            rect.right.toInt(),
            (top + height).toInt(),
        )
        drawable.alpha = alpha
        drawable.draw(canvas)
    }
}
