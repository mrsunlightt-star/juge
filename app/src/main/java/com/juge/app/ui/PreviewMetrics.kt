package com.juge.app.ui

import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 预览区高度映射。
 *
 * 从 MainActivity 里那个 800+ 行的 MainAppScreen 中抽出：这是纯粹的
 * 「形状 + 网格行数 → 显示高度」计算，不依赖 Android，可以直接单测。
 * 抽出来的另一个好处是让「4×2 不该按 4×4 的高度留白」这条规则有回归保护——
 * 之前正是这类尺寸映射出过预览被拉成近方形的问题。
 */
object PreviewMetrics {

    /** 预览显示区域的最小高度 */
    const val MIN_PREVIEW_HEIGHT_DP = 180

    /**
     * 显示盒基础高度：预览区的**固定**视觉高度。
     *
     * 2026-12 渐进改造（补丁 1）：244dp → 150dp；随后用户定档「预览区占整屏 35%」，
     * 在 1080×2414 / 408dpi 的真机上从 150dp 提到 254dp（状态栏高度不变，
     * 顶部区 227dp → 331dp，正好 35%）。4×4 位图由 `ContentScale.Fit` 等比缩进盒内，
     * 4×2 仍有留白，不会被压扁。
     * 仍然是**常量**：动态高度会让切换风格时抽屉上下跳（用户反馈过「页面跟着晃」）。
     */
    const val PREVIEW_BOX_BASE_DP = 254

    /** 横向分割卡是固定高度，不随行数变化 */
    private const val SPLIT_CARD_HORIZONTAL_HEIGHT_DP = 130
    private const val BASE_HEIGHT_DP = 60
    private const val ROW_HEIGHT_DP = 50

    /** App 内没有桌面组件、或样式没声明尺寸时的兜底行数：按 4×2 */
    const val DEFAULT_SPAN_Y = 2

    /**
     * 组件高度（dp）→ 网格行数：与桌面按 dp 推行数的换算一致。
     * 4×4 款 250dp → 4 行；4×3 款 180dp → 3 行；4×2 款 110dp → 2 行。
     */
    fun spanYForHeightDp(heightDp: Int): Int = ((heightDp + 30) / 70).coerceIn(2, 4)

    /**
     * 预览高度：行数来自风格的**最佳显示尺寸**（见 WidgetStyle.bestDisplaySize，
     * 由调用方经 [spanYForHeightDp] 换算成行数），不读库里的 sizeType、
     * 也不读桌面组件入口/实时尺寸——三者都会让同一个风格的预览在「方形」与「长条」之间跳。
     *
     * @param spanY 最佳显示尺寸对应的网格行数（见 [spanYForHeightDp]）；
     *   null 按 [DEFAULT_SPAN_Y] 兜底，纯函数的兜底分支，调用方现在总能拿到声明尺寸
     */
    fun previewHeightDp(shape: WidgetShape, spanY: Int?): Int {
        val rows = (spanY ?: DEFAULT_SPAN_Y).coerceIn(2, 4)
        val adaptive = when (shape) {
            WidgetShape.SPLIT_CARD_HORIZONTAL -> SPLIT_CARD_HORIZONTAL_HEIGHT_DP
            else -> BASE_HEIGHT_DP + rows * ROW_HEIGHT_DP
        }
        return adaptive.coerceAtLeast(MIN_PREVIEW_HEIGHT_DP)
    }

    /**
     * 显示盒高度：**固定**（现值见 [PREVIEW_BOX_BASE_DP]，2026-12 定档 254dp），
     * 不随风格规格变化。
     *
     * 曾经按 4×4 撑高到 268dp，结果一切换 4×2/4×4，预览盒就带着标签行、抽屉和
     * 背景图整体上下跳（用户反馈「页面跟着晃」）。现在 4×4 位图用
     * `ContentScale.Fit` 等比缩进盒内，4×2 维持原有留白；预览比例与页面位置都稳定。
     * 盒高本身改变了三次（244 → 150dp → 254dp），但**始终是常量**——
     * 任何「按风格动态算盒高」的改动都会把页面晃动放回来。
     */
    fun previewBoxHeightDp(previewHeightDp: Int): Int = PREVIEW_BOX_BASE_DP

    /**
     * 横屏时的显示盒高度上限：屏幕高度的一个比例。
     *
     * 竖屏那套「顶栏 + 预览盒 + 信息行 + 抽屉」叠起来约 430dp，而手机横屏只剩
     * 约 360~430dp 可用高度——抽屉被压成 0 高（2026-12-07 真机复现：横屏只剩顶部插画，
     * 分段页签、分类条、金句列表全部不渲染）。横屏改按窗口高度反推上限，
     * 预览等比缩小，抽屉保住至少一半屏。
     */
    fun previewBoxHeightCapDp(screenHeightDp: Int, fraction: Float = 0.44f): Int =
        (screenHeightDp * fraction).roundToInt().coerceAtLeast(MIN_PREVIEW_HEIGHT_DP)

    /**
     * 某个风格在 App 内预览区占的高度：只认它自己的最佳显示尺寸
     * （[WidgetStyle.bestDisplaySize]，4×4 款 250dp → 4 行、4×3 款 180dp → 3 行、
     * 4×2 款 110dp → 2 行）。
     *
     * 产品规则（2026-10-08）：组件从哪个入口添加、在桌面上被拉成多大，都不影响这里的取值——
     * 预览与桌面各按各的尺寸显示。
     */
    fun previewHeightForStyle(style: WidgetStyle): Int =
        previewHeightDp(style.shape, spanYForHeightDp(style.bestDisplaySize.heightDp))

    /**
     * 预览位图实际被 `ContentScale.Fit` 显示出来的 dp 尺寸。
     *
     * 位图必须按这个尺寸出图，而不是按风格的声明尺寸出图：宽版声明宽度 250dp，
     * 但预览页在常见手机上约有 288dp 可用宽度，固定 250dp 出图再放大 15% 会让正文
     * 明显大于桌面组件。按最终显示尺寸出图后，Canvas 里的字号与桌面保持同一缩放基准。
     */
    fun fittedPreviewSizeDp(
        availableWidthDp: Float,
        availableHeightDp: Float,
        sourceWidthDp: Int,
        sourceHeightDp: Int,
    ): PreviewRenderSize {
        val sourceWidth = sourceWidthDp.coerceAtLeast(1)
        val sourceHeight = sourceHeightDp.coerceAtLeast(1)
        if (!availableWidthDp.isFinite() || !availableHeightDp.isFinite() ||
            availableWidthDp <= 0f || availableHeightDp <= 0f
        ) {
            return PreviewRenderSize(sourceWidth, sourceHeight)
        }

        val fitScale = min(
            availableWidthDp / sourceWidth,
            availableHeightDp / sourceHeight,
        )
        return PreviewRenderSize(
            widthDp = (sourceWidth * fitScale).roundToInt().coerceAtLeast(1),
            heightDp = (sourceHeight * fitScale).roundToInt().coerceAtLeast(1),
        )
    }
}

data class PreviewRenderSize(val widthDp: Int, val heightDp: Int)
