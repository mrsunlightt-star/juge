package com.juge.app.render

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.juge.app.data.WidgetShape

/**
 * 波浪：照片占上半、下沿是一条手绘波浪，波浪以下整块浅灰卡面承载正文。
 *
 * 设计稿 `波浪.svg`（250×250 画布，与 4×4 卡面同比例）实测：
 * - 卡面：`#EAE5E5` 直角矩形，铺满 250×250；
 * - 图片区：`M0 152.962 V0 H250 V152.962` 起笔，下沿是四段三次贝塞尔画出来的波浪
 *   （波谷最深到 y≈163、波峰回到 y≈140），照片**出血到上 / 左 / 右三边**；
 * - 波浪下沿有一道 1px 黑色描边（设计稿 `stroke="black"`），是这款的识别线；
 * - 波浪以下（y 163~250）是整块浅灰卡面，正文落在这里。
 *
 * 与「现代都市」等整幅贴图风格的差别：那类把「卡面 + 画面」烘进一张 PNG；
 * 这款的卡面、波浪路径与黑线都**由代码绘制**，只有照片是一条素材
 * （`wave_photo`，可按窗口比例替换）。这样换色时卡面能跟着变，
 * 而波浪仍然逐点还原设计稿的贝塞尔曲线，不会被位图缩放出毛边。
 */
internal object WaveCardRenderer {

    /** 设计稿画布边长（250×250） */
    private const val CANVAS = 250f

    /**
     * 波浪下沿在设计稿里的四个锚点（x, y），与 SVG 的 path 逐点一致。
     *
     * 起点 (0, 152.962) 与终点 (250, 152.962) 左右对称；
     * 段与段之间是 SVG 的三次贝塞尔：`C x1 y1, x2 y2, x y`。
     */
    private const val START_Y = 152.962f

    /** 四段贝塞尔：[c1x, c1y, c2x, c2y, x, y]，坐标为设计稿 250 画布 */
    private val WAVE_SEGMENTS: List<FloatArray> = listOf(
        floatArrayOf(250f, 152.962f, 247.984f, 160.908f, 217.742f, 162.895f),
        floatArrayOf(187.5f, 164.881f, 168.347f, 138.063f, 149.194f, 143.029f),
        floatArrayOf(130.04f, 147.996f, 71.5726f, 152.962f, 54.4355f, 143.029f),
        floatArrayOf(37.2984f, 133.097f, 21.2584f, 149.083f, 0f, 152.962f),
    )

    /**
     * 图片窗口的**名义高度**：取波浪的最低点（≈163）而不是平均波线。
     *
     * 两个用处：① 裁切比例（用户换图时按它裁，见 [imageAspectRatio]）——
     * 若按平均波线 152 裁，波谷那一段会被压得更扁；② 正文安全区的上界。
     */
    private const val WAVE_BOTTOM = 163f

    /**
     * 正文安全区：波浪以下整块浅灰卡面。
     *
     * 上界从波浪最低点（y 163）再让 7px 到 y 170/250，保证正文**任何一行**都落在波浪下方、
     * 不贴波谷的黑线；左右各留 6.4%（16/250，与仓库里 4×2 卡的常规内边距同量级），
     * 底部留 1.6%（y 246/250）。比例写死，4×4 与桌面上的其他比例都与设计稿一致。
     *
     * 只让 7px（而不是 12px）：预设走 `verticalAlign = "TOP"`，这段留白会原样出现在
     * 波浪与第一行之间。4×4 预览实测，留 12px 时波浪到正文还有 8.0% 的空当，收到 7px 后约 6.2%。
     */
    private const val TEXT_LEFT = 16f / CANVAS
    private const val TEXT_TOP = 170f / CANVAS
    private const val TEXT_RIGHT = 234f / CANVAS
    private const val TEXT_BOTTOM = 246f / CANVAS

    /**
     * 正文区底部余量（dp）。
     *
     * 下沿之外就是卡面本身，没有别的装饰；默认 8dp 会把 4×4 的行数预算白扣掉半行
     * （与画中世界 / 卡片分享同一处结论），这里给 2dp。
     */
    const val TEXT_BOTTOM_PADDING_DP = 2f

    private val OUTLINE_COLOR = Color.BLACK

    /** 图片窗口的矩形（按波浪最低点收边，仅用于裁切比例与素材铺放的外框） */
    fun imageRect(outerRect: RectF): RectF = RectF(
        outerRect.left,
        outerRect.top,
        outerRect.right,
        outerRect.top + outerRect.height() * (WAVE_BOTTOM / CANVAS),
    )

    /** 正文安全区（波浪以下） */
    fun textRect(outerRect: RectF): RectF = RectF(
        outerRect.left + outerRect.width() * TEXT_LEFT,
        outerRect.top + outerRect.height() * TEXT_TOP,
        outerRect.left + outerRect.width() * TEXT_RIGHT,
        outerRect.top + outerRect.height() * TEXT_BOTTOM,
    )

    /**
     * 图片窗口的宽高比（250:163 ≈ 1.534）。
     *
     * 用户自选图片时按它裁切（见 `CropImageHelper.cropTargetForWidget` 的 aspectOverride），
     * 内置素材 `wave_photo` 就是按这个比例出的（1100×717）。
     */
    fun imageAspectRatio(): Float = CANVAS / WAVE_BOTTOM

    /** 形状 → 窗口宽高比；入口统一留在 [CardWindowRenderer.imageAspectRatio] */
    fun imageAspectRatio(shape: WidgetShape): Float? =
        CardWindowRenderer.imageAspectRatio(shape)

    /**
     * 波浪形状的路径：上 / 左 / 右三边贴卡片边，下沿按设计稿的四段贝塞尔。
     *
     * @param outerRect 卡片矩形（含内缩），整条路径都在它内部
     */
    fun wavePath(outerRect: RectF): Path {
        val sx = outerRect.width() / CANVAS
        val sy = outerRect.height() / CANVAS
        fun px(x: Float) = outerRect.left + x * sx
        fun py(y: Float) = outerRect.top + y * sy

        return Path().apply {
            moveTo(px(0f), py(START_Y))
            lineTo(px(0f), py(0f))
            lineTo(px(CANVAS), py(0f))
            lineTo(px(CANVAS), py(START_Y))
            WAVE_SEGMENTS.forEach { s ->
                cubicTo(px(s[0]), py(s[1]), px(s[2]), py(s[3]), px(s[4]), py(s[5]))
            }
            close()
        }
    }

    /** 图片区的兜底素材（设计稿那张山峦落日照片；用户换图时被自定义图顶替） */
    const val PHOTO_ASSET = "wave_photo"

    /**
     * 画图片区：按波浪路径裁剪 → 图片铺满 → 补那道 1px 黑线。
     *
     * 图片走 [CardWindowRenderer.drawImageWindow] 的同一条路（用户图优先、内置兜底、
     * 缺省时透出卡面底色），只是把裁剪形状换成本文件的 [wavePath]。
     */
    fun drawChrome(scene: RenderScene) {
        CardWindowRenderer.drawImageWindow(
            scene = scene,
            rect = imageRect(scene.outerRect),
            radiusDp = 0f,
            borderDp = 0f,
            borderColor = Color.TRANSPARENT,
            fallbackAsset = PHOTO_ASSET,
            clipPath = wavePath(scene.outerRect),
            outlineDp = 1f,
            outlineColor = OUTLINE_COLOR,
            // 照片出血到卡片上 / 左 / 右三边：先裁到卡面，圆角调大时不会从圆角外探出
            clipToCard = true,
        )
    }
}
