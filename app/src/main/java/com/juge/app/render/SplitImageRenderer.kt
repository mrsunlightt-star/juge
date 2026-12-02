package com.juge.app.render

import android.graphics.Color
import android.graphics.RectF
import com.juge.app.data.WidgetShape

/**
 * 图嵌分栏：左边一块**红框图片容器**，右边一整块白色文字栏。
 *
 * 设计稿 `图嵌分栏.svg`（画布 **250×120**，与 4×2 卡面同比例）实测：
 * - 卡面：纯白直角矩形，铺满整个 250×120 画布（设计稿那一层 `<rect width=250 height=120 fill=white>`）；
 * - 图片容器：`<rect x=1.5 y=1.5 width=79 height=117>` + `stroke #FC4C4C` **stroke-width 3**，
 *   即**描边居中**画在 x 0~81 / y 0~120 上——换算到 250 画布就是 **x 0%~32.4% / y 全高**，
 *   红框的可见宽度是 3 个设计 px，红框左右两侧各出血半个线宽到卡片外沿；
 * - 文字栏：图片容器右侧剩下的整块白卡（**x 32.4%~100%**），设计稿里除了白底什么都没有，
 *   所以正文可以直接排到安全区的边缘。
 *
 * 与「画中世界」「卡片分享」的差别：那两款的卡面是**白色圆角卡片**、图片容器在卡面内部留白；
 * 这一款是**直角满幅白卡 + 图片容器出血到卡片左边与上下边**，红框就是容器的边界。
 * 绘制仍然共用 [CardWindowRenderer.drawImageWindow]，几何各自声明。
 *
 * 图片容器里的照片可被用户替换（`backgroundImagePath`），裁切按 [imageAspectRatio] 出图，
 * 这样「裁切框里看到什么，容器里就显示什么」，不会被 CENTER_CROP 再裁一刀。
 */
internal object SplitImageRenderer {

    // 图片容器（设计稿 250×120 画布上的像素坐标换算成比例）。
    // 描边居中：rect x=1.5 / w=79 且 stroke-width=3 → 可见范围 x 0~81，
    // 所以容器左沿落在卡片最左边（出血），右沿在 81/250 = 32.4%。
    // 纵向同理：rect y=1.5 / h=117 + 3 → y 0~120，上下都出血到卡片边。
    private const val IMAGE_LEFT = 0f
    private const val IMAGE_TOP = 0f
    private const val IMAGE_RIGHT = 0.324f // 81 / 250（设计稿描边居中后的可见右沿）
    private const val IMAGE_BOTTOM = 1f

    /**
     * 正文安全区 = 图片容器右侧的整块白卡（设计稿该区域只有白底，没有任何装饰）。
     *
     * 左边从红框**外沿之后**再留一点，避免正文贴住那根 3px 红线；
     * 右侧与上下各留 4% / 7% 的呼吸位——设计稿没有给内边距，这是照 4:2 横卡上
     * 16dp 的常规留白拍的（16/250 = 6.4%，上下按卡面高度换算约 7%）。
     */
    private const val TEXT_LEFT = 0.354f // 32.4% + 3%
    private const val TEXT_TOP = 0.07f
    private const val TEXT_RIGHT = 0.96f
    private const val TEXT_BOTTOM = 0.93f

    /**
     * 正文区底部余量（dp）。
     *
     * 文字栏下沿之外就是白卡本身、再往外是卡片边，没有别的东西要避；用默认的 8dp
     * 会让 4×2 的两行预算白扣掉小半行（与画中世界 / 卡片分享同一处结论）。
     */
    const val TEXT_BOTTOM_PADDING_DP = 4f

    // 图片容器圆角与描边（设计稿：直角、3px #FC4C4C）
    private const val WINDOW_RADIUS_DP = 0f
    private const val WINDOW_BORDER_DP = 3f
    private val WINDOW_BORDER_COLOR = Color.parseColor("#FC4C4C")

    /**
     * 参考画布：整幅贴图类的 4×2 标准画布（见 style-guide §0.1 的出图规格表）。
     *
     * 只有算容器宽高比时要它——比例常量是「占卡面宽 / 高的百分比」，本身不带单位，
     * 相除得不到真实宽高比（0.324 / 1.0 = 0.324，正好差一个卡面比例 2.0）。
     */
    private const val REFERENCE_CANVAS_WIDTH = 2048f
    private const val REFERENCE_CANVAS_HEIGHT = 1024f

    /** 图片容器矩形（含红框本身占据的那一圈） */
    fun imageRect(outerRect: RectF): RectF =
        proportionalRect(outerRect, IMAGE_LEFT, IMAGE_TOP, IMAGE_RIGHT, IMAGE_BOTTOM)

    /** 正文安全区（落在红框右侧的白色文字栏内） */
    fun textRect(outerRect: RectF): RectF =
        proportionalRect(outerRect, TEXT_LEFT, TEXT_TOP, TEXT_RIGHT, TEXT_BOTTOM)

    /**
     * 图片容器的宽高比（≈0.675，即 27:40）。
     *
     * 用户自选图片时按它裁切（见 `CropImageHelper.cropTargetForWidget` 的 aspectOverride），
     * 与内置素材 `split_image_rabbit` 的比例一致（631×973）。
     *
     * ⚠️ 必须把两个比例各自乘回参考画布再相除，不能直接 `IMAGE_RIGHT / IMAGE_BOTTOM`：
     * 那两个常量是「占卡面宽 / 卡面高的百分比」，本身不带单位，相除得到的
     * 0.324 / 1.0 = 0.324 正好差一个卡面比例（2.0），拿去裁图会把竖图裁扁。
     * 画中世界 / 卡片分享能直接相除，只是因为它们的画布正好是 1:1。
     */
    fun imageAspectRatio(): Float {
        val width = (IMAGE_RIGHT - IMAGE_LEFT) * REFERENCE_CANVAS_WIDTH
        val height = (IMAGE_BOTTOM - IMAGE_TOP) * REFERENCE_CANVAS_HEIGHT
        return width / height
    }

    /** 形状 → 图片容器宽高比；入口统一留在 [CardWindowRenderer.imageAspectRatio] */
    fun imageAspectRatio(shape: WidgetShape): Float? =
        CardWindowRenderer.imageAspectRatio(shape)

    /**
     * 画图片容器：先铺卡面底色打底 → 图片铺满容器 → 容器内 3px #FC4C4C 描边。
     *
     * 绘制与卡片分享、画中世界共用 [CardWindowRenderer.drawImageWindow]，
     * 这里只提供几何与那根红线的参数。
     */
    fun drawImageWindow(scene: RenderScene) {
        CardWindowRenderer.drawImageWindow(
            scene = scene,
            rect = imageRect(scene.outerRect),
            radiusDp = WINDOW_RADIUS_DP,
            borderDp = WINDOW_BORDER_DP,
            borderColor = WINDOW_BORDER_COLOR,
            fallbackAsset = "split_image_rabbit",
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
