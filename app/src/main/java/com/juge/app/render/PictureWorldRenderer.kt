package com.juge.app.render

import android.graphics.Color
import android.graphics.RectF
import com.juge.app.data.WidgetShape

/**
 * 画中世界：一张方形卡面里嵌一块图片容器，图片下方是文本容器。
 *
 * 设计稿（`句阁设计素材/画中世界.svg` / `.png`，250×250）实测：
 * - 卡面：白色圆角卡片，圆角 10 / 250；
 * - 图片容器：含 1px #C9C9C9 描边，x 10~240 / y 8~179，圆角 3 / 250；
 * - 文本容器：图片下方的整幅卡面（x 全宽 / y 180~248），与卡面同色、无分隔线。
 *
 * 因此**卡面与文本容器是同一块底色**：`backgroundColor` 铺满整张卡（含文本容器），
 * 界面文案仍是「小组件背景颜色」；用户换色时图片容器外的一圈留白与正文底色一起变，
 * 而图片容器只承载图片（内置素材或用户自定义图），不会被底色盖掉。
 *
 * 图片容器与 CardTextRenderer 的正文安全区共用本文件的几何，绘制与排版不会各写一遍。
 */
internal object PictureWorldRenderer {

    // 图片容器（设计稿 250 画布上的像素坐标换算成比例）：x 10~240 / y 8~179
    private const val IMAGE_LEFT = 0.040f
    private const val IMAGE_TOP = 0.032f
    private const val IMAGE_RIGHT = 0.964f
    private const val IMAGE_BOTTOM = 0.720f

    // 正文安全区 = 设计稿文本板的实测矩形（x 14.5~245.5 / y 187.5~245.5，250 画布）
    // → x 4.0%~96.4% / y 74.0%~97.2%。
    //
    // 2026-12-01 修正：上一版写的是 76%~94% / 8.8%~91.2%，比设计稿四边各内收了一圈
    // （左 8.8%↔4.0%、右 91.2%↔96.4%、顶 76%↔74.0%、底 94%↔97.2%），注释给的理由是
    // 「避开卡片圆角」——但卡面圆角只有 10/250 = 4%，正文起点 8.8% 离它还有一倍余量，
    // 这条理由站不住。4×4 实测代价：每行 15 字→16 字，行数 2→3，容量 30 字→48 字。
    //
    // 「文本容器」本身与卡面同底色（设计稿该区域唯一色数 = 1，纯 #FFFFFF），屏幕上不可见，
    // 所以正文可以一直排到文本板的边缘，不必再自己缩一圈。
    private const val TEXT_LEFT = 0.040f
    private const val TEXT_TOP = 0.740f
    private const val TEXT_RIGHT = 0.964f
    private const val TEXT_BOTTOM = 0.972f

    /**
     * 正文区底部余量（dp）。
     *
     * 通用排版会从可用高度里再扣 [CardTextRenderer.LINE_BUDGET_BOTTOM_PADDING_DP]（8dp）
     * 给行数预算留缓冲，其余风格的这个值是按各自的装饰余量拍的。画中世界的正文区是
     * 纯色文本板、下沿之外什么都没有，8dp 白扣的结果是 4×4 的 3 行预算只剩 1.8px 余量
     * （设为 2dp 后余量约 27px），因此这里单独放宽到 2dp。
     */
    const val TEXT_BOTTOM_PADDING_DP = 2f

    // 图片容器圆角与描边（设计稿 3px / 1px）
    private const val WINDOW_RADIUS_DP = 3f
    private const val WINDOW_BORDER_DP = 1f
    private val WINDOW_BORDER_COLOR = Color.parseColor("#C9C9C9")

    /** 图片容器矩形（含容器自带描边的那一圈） */
    fun imageRect(outerRect: RectF): RectF =
        proportionalRect(outerRect, IMAGE_LEFT, IMAGE_TOP, IMAGE_RIGHT, IMAGE_BOTTOM)

    /** 正文安全区（落在文本容器内部，不压图片容器） */
    fun textRect(outerRect: RectF): RectF =
        proportionalRect(outerRect, TEXT_LEFT, TEXT_TOP, TEXT_RIGHT, TEXT_BOTTOM)

    /**
     * 图片容器的宽高比（≈1.343）。
     *
     * 用户自选图片时按它裁切（见 `CropImageHelper.cropTargetForWidget` 的 aspectOverride），
     * 这样「裁切框里看到什么，图片容器里就显示什么」，不会被 CENTER_CROP 再裁一刀。
     */
    fun imageAspectRatio(): Float =
        (IMAGE_RIGHT - IMAGE_LEFT) / (IMAGE_BOTTOM - IMAGE_TOP)

    /**
     * 形状 → 图片容器宽高比。
     *
     * 入口留在 [CardWindowRenderer.imageAspectRatio]（多款图片容器同走一条路，裁图规则只有一处）；
     * 这里保留同名转发，是为了让「画中世界自己的容器比例」有一个明确的读处。
     */
    fun imageAspectRatio(shape: WidgetShape): Float? =
        CardWindowRenderer.imageAspectRatio(shape)

    /**
     * 画图片容器：先按「背景不透明度」铺一层底色（图片缺省或比例多出的部分不至于透出壁纸），
     * 再把图片按 [com.juge.app.data.ImageScaleMode] 铺进容器并裁圆角，最后补 1px 描边。
     *
     * 绘制本身与其他图片容器款共用 [CardWindowRenderer.drawImageWindow]，这里只提供几何。
     */
    fun drawImageWindow(scene: RenderScene) {
        CardWindowRenderer.drawImageWindow(
            scene = scene,
            rect = imageRect(scene.outerRect),
            radiusDp = WINDOW_RADIUS_DP,
            borderDp = WINDOW_BORDER_DP,
            borderColor = WINDOW_BORDER_COLOR,
            fallbackAsset = "picture_world",
        )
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
