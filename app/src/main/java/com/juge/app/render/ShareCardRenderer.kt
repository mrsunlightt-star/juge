package com.juge.app.render

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import androidx.core.content.ContextCompat
import com.juge.app.data.WidgetShape

/**
 * 卡片分享：一张社交卡片——上方是一块图片容器，下方是留白的正文区，
 * 最底部压着一条「互动数据栏」（爱心 / 评论 / 转发 / 分享 + 数字）。
 *
 * 设计稿（`句阁设计素材/卡片分享.svg`，258×258 画布，卡片本体 250×250，偏移 (4,2)）实测：
 * - 卡面：白色圆角矩形，圆角 3 / 250，1px #C9C9C9 描边，dy=2 / blur=2 的 25% 黑投影；
 * - 图片容器：**x 全宽** / y 0~56%，圆角 3 / 250，同一支 #C9C9C9 1px 描边（照片是出血的）；
 * - 正文区：图片下方的整幅卡面（y 59%~88.4%，左右各留 4%），与卡面同色，屏上不可见；
 * - 数据栏：底部 24 / 250（y 91.2%~100%）的矢量字形与图标，颜色 #383838。
 *
 * 与「画中世界」的差别只在比例与后者没有的底部数据栏。两者共用一个渲染器骨架
 * （[WidgetWindowRenderer]），几何各自声明，绘制与排版因此不会各写一遍。
 *
 * **三样东西都是可换的**（产品要求）：
 * - 卡面底色：`backgroundColor`，整卡（含正文区）一起变；
 * - 图片容器里的图：`backgroundImagePath`（用户自选）→ 内置 `share_card_image`；
 * - 数据栏：素材自带的矢量图标与数字，颜色跟 `fontColor` 走，换主色时整条一起变。
 */
internal object ShareCardRenderer {

    // 图片容器（设计稿 SVG 里的图片路径：`M0 137L0 3C0 1.34 1.34 0 3 0L247 0...250 140`，
    // 圆角 3、translate(4,2)，换算到卡面坐标系即 **x 全宽 / y 0~140**）。
    // 早先按「留一圈边」写成 x 4%~96.4% / y 3.2%，与稿子不符：效果图上照片是**出血到卡片左右边**的。
    private const val IMAGE_LEFT = 0f
    private const val IMAGE_TOP = 0f
    private const val IMAGE_RIGHT = 1f
    private const val IMAGE_BOTTOM = 0.560f // 140 / 250

    // 正文安全区：图片容器下沿到数据栏上沿之间，左右沿用图片容器的那一圈留白。
    // 数据栏占 y 91.2%~100%，正文收在 88.4% 之前，不压图标。
    private const val TEXT_LEFT = 0.040f
    private const val TEXT_TOP = 0.590f
    private const val TEXT_RIGHT = 0.964f
    private const val TEXT_BOTTOM = 0.884f

    /**
     * 数据栏字形在卡片内的矩形（设计稿实测的**字形包围盒**，不是整条栏）。
     *
     * SVG 里统计栏的路径包围盒是 x 18~234 / y 231~251（画布坐标），换算到卡面
     * （减 translate(4,2)）即 x 14~230 / y 229~249，250 画布 → 5.6%~92% / 91.6%~99.6%。
     * 素材 `share_card_stats` 的 viewport 就按这个包围盒导出（216×20），
     * 因此这里直接把它铺进这四条边，字形位置与设计稿逐点一致。
     *
     * 用比例而不是 dp：数据栏是按 258 画布排版的一部分，按比例走能保证 4×4 与桌面上
     * 任何尺寸下，图标与卡片的相对大小一致。
     */
    private const val STATS_LEFT = 0.056f
    private const val STATS_TOP = 0.916f
    private const val STATS_RIGHT = 0.920f
    private const val STATS_BOTTOM = 0.996f

    /** 数据栏占用的底部条带高度（比例）：24 / 250，正文区下界据此让位 */
    private const val STATS_HEIGHT = 0.096f

    // 图片容器与数据栏字形共用的描边色、正文框的圆角（设计稿 3 / 250 与 1px）
    private const val WINDOW_RADIUS_DP = 3f
    private const val WINDOW_BORDER_DP = 1f
    private val WINDOW_BORDER_COLOR = Color.parseColor("#C9C9C9")

    /**
     * 正文区底部余量（dp）。
     *
     * 正文区下沿之外压着数据栏（图标最高到 88.4%），通用默认的 8dp 是从「下沿外还有装饰」
     * 这个前提拍的；这里正文框本身就收在数据栏上方，留 2dp 即可，否则 4×4 的三行预算
     * 会被白扣掉近一行（与画中世界同一处结论，见 PictureWorldRenderer）。
     */
    const val TEXT_BOTTOM_PADDING_DP = 2f

    /** 数据栏占用的底部条带高度（像素）：正文区与数据栏以它为界 */
    fun statsHeight(outerRect: RectF): Float = outerRect.height() * STATS_HEIGHT

    /** 图片容器矩形（含容器自带描边的那一圈） */
    fun imageRect(outerRect: RectF): RectF =
        proportionalRect(outerRect, IMAGE_LEFT, IMAGE_TOP, IMAGE_RIGHT, IMAGE_BOTTOM)

    /** 正文安全区（落在图片容器与数据栏之间） */
    fun textRect(outerRect: RectF): RectF =
        proportionalRect(outerRect, TEXT_LEFT, TEXT_TOP, TEXT_RIGHT, TEXT_BOTTOM)

    /** 数据栏整条占位矩形（含字形上下的留白）：贴着卡片下沿 */
    fun statsStripRect(outerRect: RectF): RectF =
        RectF(outerRect.left, outerRect.bottom - statsHeight(outerRect), outerRect.right, outerRect.bottom)

    /** 数据栏字形的实际矩形（与素材 viewport 对齐，绘制用它） */
    fun statsRect(outerRect: RectF): RectF =
        proportionalRect(outerRect, STATS_LEFT, STATS_TOP, STATS_RIGHT, STATS_BOTTOM)

    /**
     * 图片容器的宽高比（≈1.786，即 25:14）。
     *
     * 用户自选图片时按它裁切（见 `CropImageHelper.cropTargetForWidget` 的 aspectOverride），
     * 裁切框里看到什么，容器里就显示什么，不会被 CENTER_CROP 再裁一刀。
     */
    fun imageAspectRatio(): Float =
        (IMAGE_RIGHT - IMAGE_LEFT) / (IMAGE_BOTTOM - IMAGE_TOP)

    /** 形状 → 图片容器宽高比；没有图片容器的形状返回 null（裁图按组件整体比例走） */
    fun imageAspectRatio(shape: WidgetShape): Float? =
        if (shape == WidgetShape.SHARE_CARD) imageAspectRatio() else null

    /** 画图片容器：底色打底 → 图片铺满 → 容器内描边（画法见 [CardWindowRenderer]） */
    fun drawImageWindow(scene: RenderScene) {
        CardWindowRenderer.drawImageWindow(
            scene = scene,
            rect = imageRect(scene.outerRect),
            radiusDp = WINDOW_RADIUS_DP,
            borderDp = WINDOW_BORDER_DP,
            borderColor = WINDOW_BORDER_COLOR,
            fallbackAsset = "share_card_image",
        )
    }

    /**
     * 画底部数据栏。
     *
     * 素材是设计稿里的**矢量字形**（`share_card_stats`），不是字体也不是位图：
     * 图标与数字一起按比例缩放，任意尺寸都清晰。整条与卡片同宽，按设计稿 x 4~245 的比例
     * 换算到卡面宽度，上下按 [statsHeight] 落在卡片底部。
     *
     * 颜色跟 `fontColor` 走（默认 #383838 与设计稿一致）：用户把正文改成别的颜色时，
     * 数据栏跟着一起变，不会出现「深色正文 + 黑色图标」的撞色。
     */
    fun drawStatsBar(scene: RenderScene) {
        val alpha = scene.alpha
        if (alpha <= 0) return

        // 直接画 VectorDrawable：数据栏是字形轮廓，走位图会先按整卡比例栅格化再缩，
        // 4×4 上还清晰、拖到更小的组件格数就开始糊。Drawable 按目标矩形现算，
        // 任意尺寸都是矢量精度。
        val drawable = ContextCompat.getDrawable(scene.context, com.juge.app.R.drawable.share_card_stats)
            ?: return
        val bar = statsRect(scene.outerRect)
        drawable.setBounds(
            bar.left.toInt(),
            bar.top.toInt(),
            bar.right.toInt(),
            bar.bottom.toInt(),
        )
        drawable.alpha = alpha
        // 颜色跟正文走：用户把正文改成别的颜色时数据栏一起变，不会「深色正文 + 黑色图标」
        drawable.setColorFilter(
            PorterDuffColorFilter(scene.style.fontColor, PorterDuff.Mode.SRC_IN)
        )

        val save = scene.canvas.save()
        scene.canvas.clipPath(scene.outerPath)
        drawable.draw(scene.canvas)
        scene.canvas.restoreToCount(save)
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
