package com.juge.app.render

import android.graphics.Color
import android.graphics.RectF

/**
 * 1 号卡片：白色卡面 + 左侧竖版图片容器（红色描边）+ 右侧正文区。
 *
 * 设计稿 `1 号卡片.svg` 是 250×120 画布：
 * - 卡面：满幅白色圆角矩形，圆角 5；
 * - 图片容器：x=4.5、y=1.5、w=79、h=117、圆角 3.5，红色 3px 描边；
 * - 正文：图片容器右侧的白色留白区。
 *
 * 和 2 号卡片一样，图片容器由 `CardWindowRenderer` 统一绘制，用户可以替换容器里的图片。
 * 设计稿是 250×120，而产品最佳显示尺寸是 4×2（250×110），因此素材按实际 4×2
 * 窗口比例裁切后以 STRETCH 铺入，保证 App 预览里不再被二次裁切。
 */
internal object CardNo1Renderer {

    private const val CANVAS_WIDTH = 250f
    private const val CANVAS_HEIGHT = 120f
    private const val REFERENCE_CANVAS_WIDTH = 250f
    private const val REFERENCE_CANVAS_HEIGHT = 110f

    // 设计稿图片容器：x=4.5~83.5 / y=1.5~118.5。
    private const val IMAGE_LEFT = 4.5f / CANVAS_WIDTH
    private const val IMAGE_TOP = 1.5f / CANVAS_HEIGHT
    private const val IMAGE_RIGHT = 83.5f / CANVAS_WIDTH
    private const val IMAGE_BOTTOM = 118.5f / CANVAS_HEIGHT

    // 右侧白色留白区；左边给红色描边和抗锯齿留出呼吸位，底部不贴卡角。
    private const val TEXT_LEFT = 91f / CANVAS_WIDTH
    private const val TEXT_TOP = 8f / CANVAS_HEIGHT
    private const val TEXT_RIGHT = 242f / CANVAS_WIDTH
    private const val TEXT_BOTTOM = 112f / CANVAS_HEIGHT

    const val TEXT_BOTTOM_PADDING_DP = 4f

    private const val WINDOW_RADIUS_DP = 3.5f
    // 设计稿是 3px 居中描边（可见总宽 3px）。CardWindowRenderer 把描边裁在容器内部，
    // borderDp 直接表示可见宽度，所以这里给 3dp，而不是只给内圈的一半。
    private const val WINDOW_BORDER_DP = 3f
    private val WINDOW_BORDER_COLOR = Color.parseColor("#ED2A2A")

    fun imageRect(outerRect: RectF): RectF =
        proportionalRect(outerRect, IMAGE_LEFT, IMAGE_TOP, IMAGE_RIGHT, IMAGE_BOTTOM)

    fun textRect(outerRect: RectF): RectF =
        proportionalRect(outerRect, TEXT_LEFT, TEXT_TOP, TEXT_RIGHT, TEXT_BOTTOM)

    /**
     * 按真实 4×2 卡面（250×110）计算容器比例。
     *
     * 设计稿高度是 120，但 App 的最佳显示尺寸是 250×110；和 2 号卡片的处理口径一致，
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
