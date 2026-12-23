package com.juge.app.render

import android.graphics.Color
import android.graphics.RectF

/**
 * 1 号卡片：白色方角卡面 + 左侧竖版图片容器（蓝色描边）+ 右侧正文区。
 *
 * 设计稿 `1 号卡片 1223.svg` 是 244×124 画布，卡面本身是 `rect x=1 y=1 w=240 h=120`：
 * - 卡面：240×120 白色直角卡，四周留 1~3px 给整卡投影；
 * - 图片容器：`rect x=3 y=3 w=81 h=116`，4px #546AAB 居中描边 → 可见外沿
 *   x=1~86 / y=1~121，贴齐卡面左、上、下三边，直角；
 * - 整卡投影：滤镜包住整张卡片，`dx=1 / dy=1 / σ=1` + 25% (104, 90, 90)；
 * - 正文：图片容器右侧的白色留白区。
 *
 * 卡面矩形（240×120）映射到 `outerRect`（整卡投影登记在 `ShapeTraits.DESIGN_CARD_SHADOWS`，
 * 管线按设计稿参数绘制并内缩 4dp），所以下面的比例都以卡面 240×120 为分母。
 *
 * 和 2 号卡片一样，图片容器由 `CardWindowRenderer` 统一绘制，用户可以替换容器里的图片。
 * 设计稿画布 244×124 而产品最佳显示尺寸是 4×2（250×110），因此素材按真实 4×2
 * 窗口比例裁切后以 STRETCH 铺入，保证 App 预览里不再被二次裁切。
 */
internal object CardNo1Renderer {

    /** 设计稿里卡面本身的尺寸（244×124 画布中的 `rect x=1 y=1 w=240 h=120`） */
    private const val CARD_WIDTH = 240f
    private const val CARD_HEIGHT = 120f
    private const val REFERENCE_CANVAS_WIDTH = 250f
    private const val REFERENCE_CANVAS_HEIGHT = 110f

    // 图片容器可见外沿（含 4px 描边）：设计稿 x=1~86 / y=1~121，换算到卡面内
    // x=0~85 / y=0~120，贴齐卡面左、上、下三边。
    private const val IMAGE_LEFT = 0f / CARD_WIDTH
    private const val IMAGE_TOP = 0f / CARD_HEIGHT
    private const val IMAGE_RIGHT = 85f / CARD_WIDTH
    private const val IMAGE_BOTTOM = 120f / CARD_HEIGHT

    // 右侧白色留白区；左边给蓝色描边和抗锯齿留出呼吸位，底部不贴卡角。
    private const val TEXT_LEFT = 91f / CARD_WIDTH
    private const val TEXT_TOP = 8f / CARD_HEIGHT
    private const val TEXT_RIGHT = 232f / CARD_WIDTH
    private const val TEXT_BOTTOM = 112f / CARD_HEIGHT

    const val TEXT_BOTTOM_PADDING_DP = 4f

    // 设计稿图片容器与卡面都是直角（没有 rx）。
    private const val WINDOW_RADIUS_DP = 0f
    // 设计稿是 4px 居中描边（可见总宽 4px）。CardWindowRenderer 把描边裁在容器内部，
    // borderDp 直接表示可见宽度，所以这里给 4dp。
    private const val WINDOW_BORDER_DP = 4f
    private val WINDOW_BORDER_COLOR = Color.parseColor("#546AAB")

    /**
     * 设计稿整卡投影：`feOffset dx=1 dy=1` + `feGaussianBlur stdDeviation=1`
     * + 25% (104, 90, 90)（`#40685A5A`），滤镜包住整张卡片与图片容器。
     */
    val CARD_SHADOW = CardShadow(
        dxDp = 1f,
        dyDp = 1f,
        sigmaDp = 1f,
        color = 0x40685A5A.toInt(),
    )

    fun imageRect(outerRect: RectF): RectF =
        proportionalRect(outerRect, IMAGE_LEFT, IMAGE_TOP, IMAGE_RIGHT, IMAGE_BOTTOM)

    fun textRect(outerRect: RectF): RectF =
        proportionalRect(outerRect, TEXT_LEFT, TEXT_TOP, TEXT_RIGHT, TEXT_BOTTOM)

    /**
     * 按真实 4×2 卡面（250×110）计算容器比例。
     *
     * 设计稿卡面是 240×120，但 App 的最佳显示尺寸是 250×110；和 2 号卡片的处理口径一致，
     * 让内置素材与预览中的真实窗口比例匹配。
     */
    fun imageAspectRatio(): Float {
        val width = (IMAGE_RIGHT - IMAGE_LEFT) * REFERENCE_CANVAS_WIDTH
        val height = (IMAGE_BOTTOM - IMAGE_TOP) * REFERENCE_CANVAS_HEIGHT
        return width / height
    }

    fun drawImageWindow(scene: RenderScene) {
        CardWindowRenderer.drawImageWindow(
            scene = scene,
            rect = imageRect(scene.outerRect),
            radiusDp = WINDOW_RADIUS_DP,
            borderDp = WINDOW_BORDER_DP,
            borderColor = WINDOW_BORDER_COLOR,
            fallbackAsset = "card_no1",
            // 图片容器贴齐卡面左、上、下三边：用户调大卡面圆角时，方角容器不能探出圆角外沿。
            clipToCard = true,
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
