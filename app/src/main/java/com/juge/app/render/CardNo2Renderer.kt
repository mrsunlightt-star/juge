package com.juge.app.render

import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import androidx.core.content.ContextCompat
import com.juge.app.data.WidgetShape

/**
 * 2 号卡片：整块米色卡面 + 左侧一张竖版图片容器（带画框投影）+ 右下角一枚圆形星标，文字排在图片右侧。
 *
 * 设计稿 `2 号卡片.svg`（**250×120** 画布，与 4×2 卡面同比例）实测：
 * - 卡面：`<rect width=250 height=120 rx=5 fill=#F8E8CE>`，满幅圆角卡，**底色可换**；
 * - 图片容器：`<rect x=5 y=5 width=94 height=110 rx=5 fill=url(#pattern)>`，
 *   即 **x 2%~39.6% / y 4.2%~95.8%**，圆角 5 / 250，**无描边**；
 * - 画框投影：容器那一层 `<g filter="url(#filter0_d_26_15)">` 挂了
 *   `feOffset dx=2 dy=2` + `feGaussianBlur stdDeviation=1` + 25% 黑（含 dilate 1），
 *   所以投影画在**容器外沿**，不是整卡投影——这一条决定了形状**不进**
 *   `ShapeTraits.DESIGN_CARD_SHADOWS`；
 * - 星标：右下角 `rect x=226.5 y=98.5 width=21 height=21 rx=10.5 stroke=#CAC4D0`
 *   + 星形路径 `#49454F`（由 `tools/svg_to_vectordrawable.py` 导出成 `card_no2_badge`）——
 *   它压在卡面上，正文不能压上去；
 * - 正文区：图片容器右侧那片米色留白（x 39.6% 之后），设计稿这里什么都没有。
 *   正文直接排在这片留白里，一直落到卡面最底一行；右下角星标由排版层登记为障碍块，
 *   正文末行与出处压到星标时退到星标左侧（不再整块悬在星标上方）。
 *
 * 与「3 号卡片」的关系：同走 `ShapeFamily.CARD_WINDOW` 这条「卡面 + 图片容器」路线，
 * 容器画法共用 [CardWindowRenderer.drawImageWindow]，两者都只把投影挂在**画框**上；
 * 差别在画布比例（2 号是 4:2 横版、容器竖排在左侧）、卡面色与这枚星标。
 *
 * **三样东西都是可换/可调的**（产品要求）：
 * - 卡面底色：`backgroundColor`，默认取设计稿的米色 #F8E8CE，整卡一起变；
 * - 图片容器里的图：`backgroundImagePath`（用户自选）→ 内置 `card_no2`；
 *   按容器宽高比 [imageAspectRatio] 裁切，裁切框里看到什么、容器里就显示什么；
 * - 星标颜色跟 `fontColor` 走（矢量字形，任意尺寸清晰）。
 */
internal object CardNo2Renderer {

    /** 设计稿画布（250×120），x 方向以宽度、y 方向以高度为分母 */
    private const val CANVAS_WIDTH = 250f
    private const val CANVAS_HEIGHT = 120f

    /**
     * 渲染参考画布：这款风格的**最佳显示尺寸** 4×2（`WidgetDisplaySize.WIDE_4X2` = 250×110）。
     *
     * 只有算容器宽高比时要它。比例常量是「占卡面宽 / 卡面高的百分比」，本身不带单位：
     * 乘设计稿画布（250×120 = 2.083:1）会得到 0.855，但组件真实的 4×2 卡面是
     * 250×110 ≈ 2.27:1，按 0.855 出的图铺进容器还会被横向拉 9%。所以乘的是**真实卡面**。
     */
    private const val REFERENCE_CANVAS_WIDTH = 250f
    private const val REFERENCE_CANVAS_HEIGHT = 110f

    // 图片容器（设计稿 rect x=5 y=5 w=94 h=110，圆角 5）：x 2%~39.6% / y 4.17%~95.83%
    private const val IMAGE_LEFT = 5f / CANVAS_WIDTH
    private const val IMAGE_TOP = 5f / CANVAS_HEIGHT
    private const val IMAGE_RIGHT = 99f / CANVAS_WIDTH
    private const val IMAGE_BOTTOM = 115f / CANVAS_HEIGHT

    /**
     * 正文安全区：图片容器右侧的整片米色留白，一直落到卡面最底一行。
     *
     * - 左边从容器右沿（x 99）再让 6px 呼吸位，避开画框投影往右探出的那 2px；
     * - 右边留 4%，不贴卡片圆角；
     * - 下沿在 114/120（95%），给卡片底边留 6px；右下角星标（x 226.5~247.5 /
     *   y 98.5~119.5）由 CardTextRenderer 作为障碍块传入：纵向压到星标的正文行与
     *   出处都会退到星标左侧，既不会压住星标，也不必把整块正文区缩到星标上方。
     *
     * 比例写死，所以 4×2 与桌面上被拖成别的比例时，正文与容器、星标的相对位置都不变。
     */
    private const val TEXT_LEFT = 105f / CANVAS_WIDTH
    private const val TEXT_TOP = 10f / CANVAS_HEIGHT
    private const val TEXT_RIGHT = 240f / CANVAS_WIDTH
    private const val TEXT_BOTTOM = 114f / CANVAS_HEIGHT

    /**
     * 正文区底部余量（dp）。
     *
     * 星标由障碍块避让，不再靠缩小正文区；默认的 8dp 会在 4×2 的行数预算里白扣掉
     * 小半行（与画中世界 / 3 号卡片同一处结论）。
     */
    const val TEXT_BOTTOM_PADDING_DP = 4f

    // 图片容器圆角（设计稿 5 / 250，按 250dp 卡面即 5dp）；设计稿**没有描边**
    private const val WINDOW_RADIUS_DP = 5f
    private const val WINDOW_BORDER_DP = 0f
    private val WINDOW_BORDER_COLOR = Color.TRANSPARENT

    /**
     * 图片容器的投影参数（设计稿 `feOffset dx=2 dy=2` + `feGaussianBlur stdDeviation=1` + 25% 黑）。
     *
     * 用 [CardShadow] 是为了复用同一套「σ → Skia 半径」换算；内缩量不参与卡片布局，
     * 这张卡的画框离卡片边还有 2%~4%，投影本来就落在卡面内部。
     */
    val WINDOW_SHADOW = CardShadow(
        dxDp = 2f, dyDp = 2f, sigmaDp = 1f, color = 0x40000000,
    )

    // 右下角星标（设计稿 rect x=226.5 y=98.5 w=21 h=21 rx=10.5、stroke #CAC4D0）。
    // **直径取「按卡宽算」与「按卡高算」的较小值，圆心按比例摆**：这是一颗正圆，
    // 不能像其他矩形那样把宽高各自乘上卡面宽/高——4×4 卡面是 1:1，各自乘一次就拉成竖椭圆；
    // 也不能只跟卡高走——4×4 上会跟着卡高放大近一倍，比 4×2 上的星标显眼得多。
    // 取较小值后两种标准比例上都正好是设计稿的 21dp。
    private const val BADGE_W_FRAC = 21f / CANVAS_WIDTH
    private const val BADGE_H_FRAC = 21f / CANVAS_HEIGHT
    private const val BADGE_CENTER_X = 237f / CANVAS_WIDTH
    private const val BADGE_CENTER_Y = 109f / CANVAS_HEIGHT
    private val BADGE_STROKE_COLOR = Color.parseColor("#CAC4D0")

    /** 图片容器矩形（设计稿坐标换算到卡面比例，无描边所以矩形即可见范围） */
    fun imageRect(outerRect: RectF): RectF =
        proportionalRect(outerRect, IMAGE_LEFT, IMAGE_TOP, IMAGE_RIGHT, IMAGE_BOTTOM)

    /** 正文安全区（图片容器右侧、星标上方） */
    fun textRect(outerRect: RectF): RectF =
        proportionalRect(outerRect, TEXT_LEFT, TEXT_TOP, TEXT_RIGHT, TEXT_BOTTOM)

    /**
     * 右下角星标的外接矩形（圆形按钮，含自带那圈 1px 描边）。
     *
     * 直径取「按卡宽」与「按卡高」的较小值、圆心按比例摆，所以任何卡面比例下都是正圆，
     * 也不会在方版卡面上放大成半个卡片那么显眼。
     */
    fun badgeRect(outerRect: RectF): RectF {
        val diameter = minOf(
            outerRect.width() * BADGE_W_FRAC,
            outerRect.height() * BADGE_H_FRAC,
        )
        val cx = outerRect.left + outerRect.width() * BADGE_CENTER_X
        val cy = outerRect.top + outerRect.height() * BADGE_CENTER_Y
        return RectF(cx - diameter / 2f, cy - diameter / 2f, cx + diameter / 2f, cy + diameter / 2f)
    }

    /**
     * 图片容器的宽高比（≈0.932，即 47:50 的竖图，按真实 4×2 卡面算）。
     *
     * ⚠️ 两个常量是「占卡面宽 / 卡面高的百分比」，本身不带单位，**不能**直接相除
     * （0.376 / 0.9167 = 0.41，正好差一个卡面比例，会把竖图裁扁）；也**不能**照抄
     * 设计稿画布的 0.855 —— 设计稿是 250×120，组件真实的 4×2 卡面是 250×110，
     * 两者差 9%，按设计稿口径出的图铺进容器仍会被横向拉一点。所以乘的是真实卡面。
     */
    fun imageAspectRatio(): Float {
        val width = (IMAGE_RIGHT - IMAGE_LEFT) * REFERENCE_CANVAS_WIDTH
        val height = (IMAGE_BOTTOM - IMAGE_TOP) * REFERENCE_CANVAS_HEIGHT
        return width / height
    }

    /** 画图片容器：底 → 画框投影 → 图片铺满（画法见 [CardWindowRenderer]） */
    fun drawImageWindow(scene: RenderScene) {
        CardWindowRenderer.drawImageWindow(
            scene = scene,
            rect = imageRect(scene.outerRect),
            radiusDp = WINDOW_RADIUS_DP,
            borderDp = WINDOW_BORDER_DP,
            borderColor = WINDOW_BORDER_COLOR,
            fallbackAsset = "card_no2",
            shadow = WINDOW_SHADOW,
        )
    }

    /**
     * 画右下角的圆形星标：一圈 #CAC4D0 的细边 + 中间那枚矢量星。
     *
     * 星形是设计稿里的 path（不是字体也不是位图），导出成 `card_no2_badge` 后按目标矩形现算，
     * 组件被拖小时也清晰；颜色跟 `fontColor` 走，换主色时星标一起变。
     */
    fun drawBadge(scene: RenderScene) {
        val alpha = scene.alpha
        if (alpha <= 0) return

        val canvas = scene.canvas
        val rect = badgeRect(scene.outerRect)
        val radius = rect.width() / 2f

        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            // 设计稿 r=10.5 上一圈 1px 描边、居中画：内缩半个线宽得到 1dp 的可见粗细
            strokeWidth = scene.densityScale
            color = BADGE_STROKE_COLOR
            this.alpha = alpha
        }
        canvas.save()
        canvas.clipPath(scene.outerPath)
        canvas.drawCircle(rect.centerX(), rect.centerY(), radius - scene.densityScale / 2f, stroke)
        canvas.restore()

        val drawable = ContextCompat.getDrawable(scene.context, com.juge.app.R.drawable.card_no2_badge)
            ?: return
        // 星形在 22×22 的按钮里视觉上贴内圈留一点白（设计稿星脚离圆边约 1.5/21）
        val inset = radius * 0.30f
        drawable.setBounds(
            (rect.left + inset).toInt(),
            (rect.top + inset).toInt(),
            (rect.right - inset).toInt(),
            (rect.bottom - inset).toInt(),
        )
        drawable.alpha = alpha
        drawable.setColorFilter(PorterDuffColorFilter(scene.style.fontColor, PorterDuff.Mode.SRC_IN))
        canvas.save()
        canvas.clipPath(scene.outerPath)
        drawable.draw(canvas)
        canvas.restore()
    }

    private fun proportionalRect(
        outerRect: RectF,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
    ): RectF = RectF(
        outerRect.left + outerRect.width() * left,
        outerRect.top + outerRect.height() * top,
        outerRect.left + outerRect.width() * right,
        outerRect.top + outerRect.height() * bottom,
    )
}
