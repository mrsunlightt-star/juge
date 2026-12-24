package com.juge.app.render

import android.graphics.Color
import android.graphics.RectF
import com.juge.app.data.WidgetShape

/**
 * 落霞与孤鹜齐飞：灰卡面 + 上方一张横幅照片容器 + 下方整片卡面排正文。
 *
 * 设计稿 `落霞与孤鹜齐飞.svg`（235×235 画布，与 4×4 卡面同比例）实测：
 * - 卡面：`<rect width=235 height=235 fill=#4A4A4A>`，满幅直角卡，**底色可换**；
 * - 图片容器：`<rect width=176 height=70 transform="translate(32 19)">`，
 *   即 x 32~208 / y 19~89，换算成卡面比例 x 13.6%~88.5% / y 8.1%~37.9%，
 *   **无圆角、无描边、无投影**；
 * - 容器里的画面：设计稿内嵌 2176×1088 位图，按 pattern 以 176×88 铺进容器并上移 9px，
 *   可见范围为原图纵向 10.23%~89.77%（居中裁去上下各约 10%），
 *   入库素材 `sunset_postcard`（2048×815）已按该可见范围裁好，比例与容器一致；
 * - 正文区：容器以下 y 37.9%~100% 的灰色卡面，设计稿这里什么都没有，正文直接排在这片留白里。
 *
 * 与「画中世界」「3 号卡片」同走 `ShapeFamily.CARD_WINDOW` 路线，容器画法共用
 * [CardWindowRenderer.drawImageWindow]，本文件只声明几何。
 *
 * **两样东西都是可换的**（与同路线明信片一致）：
 * - 卡面底色：`backgroundColor`，默认取设计稿灰 #4A4A4A，整卡（含正文区）一起变；
 * - 图片容器里的图：`backgroundImagePath`（用户自选）→ 内置 `sunset_postcard`；
 *   裁切按容器宽高比 [imageAspectRatio] 出图。
 */
internal object SunsetPostcardRenderer {

    /** 设计稿画布边长（235×235），所有像素常量都以它为分母换算成比例 */
    private const val CANVAS = 235f

    // 图片容器（设计稿 rect x=32 y=19 w=176 h=70，直角无描边）
    private const val IMAGE_LEFT = 32f / CANVAS
    private const val IMAGE_TOP = 19f / CANVAS
    private const val IMAGE_RIGHT = 208f / CANVAS
    private const val IMAGE_BOTTOM = 89f / CANVAS

    /**
     * 正文安全区：图片容器以下的整片卡面。
     *
     * 左右与图片容器对齐（各让 32/235）；上沿从容器下沿再让 12px 呼吸位，下沿留 14px
     * 避开卡片底边。设计稿卡面是纯色、没有任何底部装饰，底部余量按同路线卡片放宽到 4dp。
     */
    private const val TEXT_LEFT = 32f / CANVAS
    private const val TEXT_TOP = 101f / CANVAS
    private const val TEXT_RIGHT = 208f / CANVAS
    private const val TEXT_BOTTOM = 221f / CANVAS

    const val TEXT_BOTTOM_PADDING_DP = 4f

    // 设计稿图片容器是直角、无描边
    private const val WINDOW_RADIUS_DP = 0f
    private const val WINDOW_BORDER_DP = 0f
    private val WINDOW_BORDER_COLOR = Color.TRANSPARENT

    /** 图片容器矩形（设计稿坐标换算到卡面比例） */
    fun imageRect(outerRect: RectF): RectF =
        proportionalRect(outerRect, IMAGE_LEFT, IMAGE_TOP, IMAGE_RIGHT, IMAGE_BOTTOM)

    /** 正文安全区（图片容器以下） */
    fun textRect(outerRect: RectF): RectF =
        proportionalRect(outerRect, TEXT_LEFT, TEXT_TOP, TEXT_RIGHT, TEXT_BOTTOM)

    /**
     * 图片容器的宽高比（176:70 ≈ 2.514）。
     *
     * 用户自选图片时按它裁切（见 `CropImageHelper.cropTargetForWidget` 的 aspectOverride），
     * 铺进容器时不会被 `STRETCH` 再拉扁一次。
     */
    fun imageAspectRatio(): Float =
        (IMAGE_RIGHT - IMAGE_LEFT) / (IMAGE_BOTTOM - IMAGE_TOP)

    /** 画图片容器：底 → 图片铺满（画法见 [CardWindowRenderer]） */
    fun drawImageWindow(scene: RenderScene) {
        CardWindowRenderer.drawImageWindow(
            scene = scene,
            rect = imageRect(scene.outerRect),
            radiusDp = WINDOW_RADIUS_DP,
            borderDp = WINDOW_BORDER_DP,
            borderColor = WINDOW_BORDER_COLOR,
            fallbackAsset = "sunset_postcard",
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
