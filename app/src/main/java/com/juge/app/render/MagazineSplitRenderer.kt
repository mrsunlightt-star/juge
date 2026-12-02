package com.juge.app.render

import android.graphics.RectF
import com.juge.app.data.WidgetShape

/**
 * 双栏杂志：白色卡面上并排两块图片窗口（左：照片，右：线稿），窗口下方整幅留白承载正文。
 *
 * 设计稿 `双栏杂志.svg`（250×250 画布，与 4×4 卡面同比例）实测：
 * - 卡面：纯白直角矩形，铺满整个 250×250 画布；
 * - 左窗：`<rect x=6 y=7 width=115 height=130>`，即 x 6~121 / y 7~137；
 * - 右窗：`<path d="M130 7H245V137H187.5H130V7Z">`，即 x 130~245 / y 7~137；
 * - 两窗之间留 9px 白隙，上下各 7 / 113 px，**没有描边、没有圆角**；
 * - 窗口下方（y 137~250）是整块白卡，设计稿里没有任何装饰，正文直接排在这块留白里。
 *
 * 与「图嵌分栏」的差别：那款是一张图 + 一整块文字栏（左右分栏）；
 * 这款是**两栏图并排在上、正文在下**的杂志版式，走的是同一条
 * 「卡面里嵌图片容器」路线（`ShapeFamily.CARD_WINDOW`），窗口画法共用
 * [CardWindowRenderer.drawImageWindow]。
 *
 * 两窗的素材各有一个独立入口：
 * - 左窗吃 `backgroundImagePath`（界面「选择本地图片」）→ 缺省内置 `magazine_photo`；
 * - 右窗吃 `secondaryImagePath`（界面「更换右侧图片」）→ 缺省内置线稿 `magazine_art`。
 * 两张图可以分别替换，裁切按同一份窗口比例（0.885）出图。
 */
internal object MagazineSplitRenderer {

    /** 设计稿画布边长（250×250），所有像素常量都以它为分母换算成比例 */
    private const val CANVAS = 250f

    // 左窗（设计稿 rect x=6 y=7 w=115 h=130）
    private const val LEFT_WINDOW_LEFT = 6f / CANVAS
    private const val LEFT_WINDOW_TOP = 7f / CANVAS
    private const val LEFT_WINDOW_RIGHT = 121f / CANVAS
    private const val LEFT_WINDOW_BOTTOM = 137f / CANVAS

    // 右窗（设计稿 path M130 7 H245 V137 H187.5 H130 V7 Z）
    private const val RIGHT_WINDOW_LEFT = 130f / CANVAS
    private const val RIGHT_WINDOW_TOP = 7f / CANVAS
    private const val RIGHT_WINDOW_RIGHT = 245f / CANVAS
    private const val RIGHT_WINDOW_BOTTOM = 137f / CANVAS

    /**
     * 正文安全区：两个窗口下方的整块白卡。
     *
     * 设计稿没有给内边距（下方是纯白、什么都没有），左右沿用窗口的 6px / 5px 边距取
     * 卡面 2.4%（≈6/250），顶部从窗口下沿（y 137）再让 7px 呼吸位（y 144/250），
     * 底部留 2.4%（y 244/250）。比例写死，所以 4×4 与桌面上被拉成别的比例时，
     * 正文与窗口的相对位置都不变。
     *
     * 顶部只让 7px（而不是 15px）：预设走 `verticalAlign = "TOP"`，正文从安全区顶端起排，
     * 这段留白会原样出现在窗口与第一行之间。4×4 预览实测，留 15px 时窗口下沿到正文
     * 还有 9.1% 的空当（约 102px），收到 7px 后是 5.8%，与设计稿「图—字」紧凑的版式一致。
     */
    private const val TEXT_LEFT = 6f / CANVAS
    private const val TEXT_TOP = 144f / CANVAS
    private const val TEXT_RIGHT = 244f / CANVAS
    private const val TEXT_BOTTOM = 244f / CANVAS

    /**
     * 正文区底部余量（dp）。
     *
     * 正文区下沿之外就是白卡本身、再往外是卡片边，没有别的东西要避开；
     * 用默认的 8dp 会把 4×4 的三行预算白扣掉小半行（与画中世界 / 卡片分享同一处结论）。
     */
    const val TEXT_BOTTOM_PADDING_DP = 4f

    /** 左窗的兜底照片素材（设计稿左栏那张山景照片；用户换图时被自定义图顶替） */
    const val PHOTO_ASSET = "magazine_photo"

    /** 右窗固定的线稿素材（设计稿右栏那张老鹰线稿） */
    const val ARTWORK_ASSET = "magazine_art"

    /** 左窗（照片）矩形 */
    fun imageRect(outerRect: RectF): RectF =
        proportionalRect(outerRect, LEFT_WINDOW_LEFT, LEFT_WINDOW_TOP, LEFT_WINDOW_RIGHT, LEFT_WINDOW_BOTTOM)

    /** 右窗（线稿）矩形 */
    fun artworkRect(outerRect: RectF): RectF =
        proportionalRect(outerRect, RIGHT_WINDOW_LEFT, RIGHT_WINDOW_TOP, RIGHT_WINDOW_RIGHT, RIGHT_WINDOW_BOTTOM)

    /** 正文安全区（两个窗口下方） */
    fun textRect(outerRect: RectF): RectF =
        proportionalRect(outerRect, TEXT_LEFT, TEXT_TOP, TEXT_RIGHT, TEXT_BOTTOM)

    /**
     * 图片窗口的宽高比（115:130 ≈ 0.885，两窗同尺寸）。
     *
     * 用户自选图片时按它裁切（见 `CropImageHelper.cropTargetForWidget` 的 aspectOverride），
     * 裁切框里看到什么、左窗里就显示什么，不会被子窗口的 STRETCH 再拉扁。
     */
    fun imageAspectRatio(): Float =
        (LEFT_WINDOW_RIGHT - LEFT_WINDOW_LEFT) / (LEFT_WINDOW_BOTTOM - LEFT_WINDOW_TOP)

    /** 形状 → 窗口宽高比；入口统一留在 [CardWindowRenderer.imageAspectRatio] */
    fun imageAspectRatio(shape: WidgetShape): Float? =
        CardWindowRenderer.imageAspectRatio(shape)

    /**
     * 画两扇窗：左窗铺照片（用户图优先，缺省内置 `magazine_photo`），右窗固定线稿。
     *
     * 两窗都是直角、无描边（设计稿既没有 `rx` 也没有 `stroke`），所以圆角与线宽都给 0。
     * 窗口底色跟随卡面（`backgroundColor`），图片缺省时左窗只是一块与卡面同色的空窗，
     * 不会透出壁纸。
     */
    fun drawChrome(scene: RenderScene) {
        CardWindowRenderer.drawImageWindow(
            scene = scene,
            rect = imageRect(scene.outerRect),
            radiusDp = 0f,
            borderDp = 0f,
            borderColor = android.graphics.Color.TRANSPARENT,
            fallbackAsset = PHOTO_ASSET,
            // 左窗上沿出血到卡片边：先裁到卡面，圆角调大时不会从圆角外探出
            clipToCard = true,
        )
        // 右窗：用户给这一窗选了图就用它（scene.secondaryBitmap，随本次渲染回收），
        // 没选时回退到内置线稿（素材来自预设缓存，不能回收）
        val secondary = scene.secondaryBitmap
        CardWindowRenderer.drawImageWindowWithAsset(
            scene = scene,
            rect = artworkRect(scene.outerRect),
            radiusDp = 0f,
            borderDp = 0f,
            borderColor = android.graphics.Color.TRANSPARENT,
            assetName = ARTWORK_ASSET,
            bitmap = secondary,
        )
        if (secondary != null && !secondary.isRecycled) secondary.recycle()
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
