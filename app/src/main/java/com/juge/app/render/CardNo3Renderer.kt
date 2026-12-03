package com.juge.app.render

import android.graphics.Color
import android.graphics.RectF
import com.juge.app.data.WidgetShape

/**
 * 3 号卡片：整块芥末黄卡面 + 上方一张出血感很弱的横幅画框，画面以下整片留白排正文。
 *
 * 设计稿 `3 号卡片.svg`（250×250 画布，与 4×4 卡面同比例）实测：
 * - 卡面：`<rect width=250 height=250 rx=5 fill=#F7B12E>`，满幅直角圆角卡，**底色可换**；
 * - 图片容器：`<rect x=4 y=9 width=243 height=116 rx=5>`，即 **x 4~247 / y 9~125**，
 *   换算成卡面比例 **x 1.6%~98.8% / y 3.6%~50%**，圆角 5/250，**无描边**；
 * - 画框投影：设计稿给图片容器挂了 `feOffset dy=2` + `feGaussianBlur stdDeviation=1`
 *   + 25% 黑的投影（滤镜只在这个 `<g>` 上，卡面本身没有投影），所以投影画在容器外沿，
 *   不是整卡投影——这一条决定了形状**不进** `ShapeTraits.DESIGN_CARD_SHADOWS`；
 * - 正文区：画框以下（y 50%~100%）整片卡面，设计稿这里什么都没有，正文直接排在这片留白里。
 *
 * 与「画中世界」「卡片分享」的关系：同走 `ShapeFamily.CARD_WINDOW` 这条
 * 「卡面 + 图片容器」路线，容器画法共用 [CardWindowRenderer.drawImageWindow]，
 * 本文件只声明几何与那层画框投影。
 *
 * **两样东西都是可换的**（产品要求）：
 * - 卡面底色：`backgroundColor`，默认取设计稿的芥末黄 #F7B12E，整卡（含正文区）一起变；
 * - 图片容器里的图：`backgroundImagePath`（用户自选）→ 内置 `card_no3`；
 *   裁切按容器宽高比 [imageAspectRatio] 出图，裁切框里看到什么、容器里就显示什么。
 */
internal object CardNo3Renderer {

    /** 设计稿画布边长（250×250），所有像素常量都以它为分母换算成比例 */
    private const val CANVAS = 250f

    // 图片容器（设计稿 rect x=4 y=9 w=243 h=116，圆角 5）：x 1.6%~98.8% / y 3.6%~50%
    private const val IMAGE_LEFT = 4f / CANVAS
    private const val IMAGE_TOP = 9f / CANVAS
    private const val IMAGE_RIGHT = 247f / CANVAS
    private const val IMAGE_BOTTOM = 125f / CANVAS

    /**
     * 正文安全区：图片容器以下的整片卡面。
     *
     * 上界从容器下沿（y 125）再让 7px 呼吸位，避开那圈 dy=2 / σ=1 的投影尾巴
     * （投影实测到容器下沿 +6px 处基本收干净）；左右各留 6% 不贴卡片圆角，
     * 下沿留 5%（设计稿卡面满幅、没有任何底部装饰，再收太多会白扣一行）。
     */
    private const val TEXT_LEFT = 0.060f
    private const val TEXT_TOP = 132f / CANVAS
    private const val TEXT_RIGHT = 0.940f
    private const val TEXT_BOTTOM = 0.950f

    /**
     * 正文区底部余量（dp）。
     *
     * 正文区下沿之外就是卡面本身、再往外是卡片边，没有别的东西要避开；
     * 默认的 8dp 会在 4×4 的三行预算里白扣掉小半行（与画中世界 / 卡片分享同一处结论）。
     */
    const val TEXT_BOTTOM_PADDING_DP = 4f

    // 图片容器圆角（设计稿 5 / 250，按 250dp 卡面即 5dp）；设计稿**没有描边**
    private const val WINDOW_RADIUS_DP = 5f
    private const val WINDOW_BORDER_DP = 0f
    private val WINDOW_BORDER_COLOR = Color.TRANSPARENT

    /**
     * 图片容器的投影参数（设计稿 `feOffset dy=2` + `feGaussianBlur stdDeviation=1` + 25% 黑）。
     *
     * 用 [CardShadow] 是为了复用同一套「σ → Skia 半径」换算；内缩量不参与卡片布局，
     * 这张卡的画框离卡片边还有 3.6%~5%，投影本来就落在卡面内部。
     */
    val WINDOW_SHADOW = CardShadow(
        dxDp = 0f, dyDp = 2f, sigmaDp = 1f, color = 0x40000000,
    )

    /** 图片容器矩形（设计稿坐标换算到卡面比例，无描边所以矩形即可见范围） */
    fun imageRect(outerRect: RectF): RectF =
        proportionalRect(outerRect, IMAGE_LEFT, IMAGE_TOP, IMAGE_RIGHT, IMAGE_BOTTOM)

    /** 正文安全区（图片容器以下） */
    fun textRect(outerRect: RectF): RectF =
        proportionalRect(outerRect, TEXT_LEFT, TEXT_TOP, TEXT_RIGHT, TEXT_BOTTOM)

    /**
     * 图片容器的宽高比（243:116 ≈ 2.095）。
     *
     * 用户自选图片时按它裁切（见 `CropImageHelper.cropTargetForWidget` 的 aspectOverride），
     * 铺进容器时不会被 `STRETCH` 再拉扁一次。两个比例都是「占卡面宽 / 卡面高的百分比」，
     * 画布是 1:1（250×250），所以可以直接相除。
     */
    fun imageAspectRatio(): Float =
        (IMAGE_RIGHT - IMAGE_LEFT) / (IMAGE_BOTTOM - IMAGE_TOP)

    /** 画图片容器：底 → 画框投影 → 图片铺满（画法见 [CardWindowRenderer]） */
    fun drawImageWindow(scene: RenderScene) {
        CardWindowRenderer.drawImageWindow(
            scene = scene,
            rect = imageRect(scene.outerRect),
            radiusDp = WINDOW_RADIUS_DP,
            borderDp = WINDOW_BORDER_DP,
            borderColor = WINDOW_BORDER_COLOR,
            fallbackAsset = "card_no3",
            shadow = WINDOW_SHADOW,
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
