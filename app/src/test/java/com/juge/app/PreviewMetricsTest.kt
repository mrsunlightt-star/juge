package com.juge.app

import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.ui.PreviewMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 预览高度映射的回归测试。
 *
 * 之前正是这类尺寸映射出过问题：4×2 的组件按 4×4 的高度留白，预览被拉成近方形。
 * 这里把「行数 → 高度」和上下限都钉死；`previewHeightForStyle` 那两条再钉住
 * 产品规则「预览高度只认风格自己的最佳显示尺寸」。
 */
class PreviewMetricsTest {

    @Test
    fun `问不到行数时按默认 4x2 兜底`() {
        assertEquals(
            PreviewMetrics.previewHeightDp(WidgetShape.RECTANGLE, null),
            PreviewMetrics.previewHeightDp(WidgetShape.RECTANGLE, 2),
        )
    }

    @Test
    fun `行数越多预览越高且单调`() {
        val h2 = PreviewMetrics.previewHeightDp(WidgetShape.RECTANGLE, 2)
        val h3 = PreviewMetrics.previewHeightDp(WidgetShape.RECTANGLE, 3)
        val h4 = PreviewMetrics.previewHeightDp(WidgetShape.RECTANGLE, 4)

        assertTrue(h2 < h3 && h3 < h4)
    }

    @Test
    fun `行数被夹在 2 到 4 之间`() {
        val h2 = PreviewMetrics.previewHeightDp(WidgetShape.RECTANGLE, 2)
        assertEquals(h2, PreviewMetrics.previewHeightDp(WidgetShape.RECTANGLE, 0))
        assertEquals(h2, PreviewMetrics.previewHeightDp(WidgetShape.RECTANGLE, -5))
        assertEquals(
            PreviewMetrics.previewHeightDp(WidgetShape.RECTANGLE, 4),
            PreviewMetrics.previewHeightDp(WidgetShape.RECTANGLE, 9),
        )
    }

    @Test
    fun `高度不低于下限 180dp`() {
        // 2 行 = 60 + 100 = 160，必须被抬到 180
        assertEquals(PreviewMetrics.MIN_PREVIEW_HEIGHT_DP, PreviewMetrics.previewHeightDp(WidgetShape.RECTANGLE, 2))
    }

    @Test
    fun `横向分割卡不随行数变化`() {
        val a = PreviewMetrics.previewHeightDp(WidgetShape.SPLIT_CARD_HORIZONTAL, 2)
        val b = PreviewMetrics.previewHeightDp(WidgetShape.SPLIT_CARD_HORIZONTAL, 4)

        assertEquals(a, b)
    }

    @Test
    fun `显示盒高度固定，切换规格不移动页面`() {
        // 用户反馈：在 4×2 与 4×4 风格之间切换时，标签行/抽屉/背景图跟着上下跳。
        // 显示盒钉死（现为 254dp，2026-12 定档）后页面不再重排；4×4 位图靠 Fit 缩进盒内。
        val h2 = PreviewMetrics.previewHeightDp(WidgetShape.RECTANGLE, 2)
        val h4 = PreviewMetrics.previewHeightDp(WidgetShape.RECTANGLE, 4)

        assertEquals(PreviewMetrics.PREVIEW_BOX_BASE_DP, PreviewMetrics.previewBoxHeightDp(h2))
        assertEquals(PreviewMetrics.PREVIEW_BOX_BASE_DP, PreviewMetrics.previewBoxHeightDp(h4))
        // 极端的内部高度也不许把盒子撑大
        assertEquals(PreviewMetrics.PREVIEW_BOX_BASE_DP, PreviewMetrics.previewBoxHeightDp(400))
    }

    @Test
    fun `定档后的显示盒仍能放下 4x2 原始比例`() {
        // 盒高 2026-12 定档 254dp（真机 1080×2414 / 408dpi 下预览区占整屏 35%）。
        // 4×2 位图 250×110，预览页约 288dp 宽，按 Fit 显示后为 288×127 ——
        // 仍在 254dp 盒内，不会被裁；4×4（250×250）受盒高限制被等比缩到 254×254。
        // 这条守住「盒高固定、位图等比缩放」，不许被任何尺寸压变形。
        assertEquals(254, PreviewMetrics.PREVIEW_BOX_BASE_DP)

        val wide = PreviewMetrics.fittedPreviewSizeDp(
            availableWidthDp = 288f,
            availableHeightDp = PreviewMetrics.PREVIEW_BOX_BASE_DP.toFloat(),
            sourceWidthDp = 250,
            sourceHeightDp = 110,
        )
        assertEquals(288, wide.widthDp)
        assertEquals(127, wide.heightDp)
        assertTrue("4×2 应按宽度铺满，不被盒高压扁", wide.heightDp <= PreviewMetrics.PREVIEW_BOX_BASE_DP)

        val square = PreviewMetrics.fittedPreviewSizeDp(
            availableWidthDp = 288f,
            availableHeightDp = PreviewMetrics.PREVIEW_BOX_BASE_DP.toFloat(),
            sourceWidthDp = 250,
            sourceHeightDp = 250,
        )
        assertEquals(254, square.widthDp)
        assertEquals(254, square.heightDp)
    }

    @Test
    fun `横屏显示盒按窗口高度封顶，抽屉不会被压成零高`() {
        // 真机复现（2026-12-07，PJF110 横屏 1080×2414 → 2414×1080）：
        // 顶栏 + 预览盒 + 标签已经占满约 400dp 的横屏高度，
        // 抽屉的 weight(1f) 分到 0，分段页签与金句列表整块不渲染。
        // 竖屏 891dp 时上限 392dp，高于当前预览盒高（254dp），不影响竖屏视觉；
        // 横屏 393dp 时上限 173dp，预览缩小，抽屉至少拿到一半屏。
        assertEquals(392, PreviewMetrics.previewBoxHeightCapDp(891))
        assertEquals(180, PreviewMetrics.previewBoxHeightCapDp(393))
        // 极端矮窗口也不能小于最小预览高度（否则预览整个消失）
        assertEquals(
            PreviewMetrics.MIN_PREVIEW_HEIGHT_DP,
            PreviewMetrics.previewBoxHeightCapDp(100),
        )
    }

    @Test
    fun `预览高度按风格自己的最佳显示尺寸`() {
        // 产品规则（2026-10-08）：预览只认风格的 bestDisplaySize，
        // 与组件从哪个入口添加、在桌面上拉成多大都无关
        val wide = WidgetStyle(bestDisplaySize = WidgetDisplaySize.WIDE_4X2)
        val tall = WidgetStyle(bestDisplaySize = WidgetDisplaySize.WIDE_4X3)
        val square = WidgetStyle(bestDisplaySize = WidgetDisplaySize.SQUARE_4X4)

        assertEquals(180, PreviewMetrics.previewHeightForStyle(wide))
        assertEquals(210, PreviewMetrics.previewHeightForStyle(tall))
        assertEquals(260, PreviewMetrics.previewHeightForStyle(square))
    }

    @Test
    fun `换形状不改高度、换尺寸才改`() {
        val square = WidgetStyle(shape = WidgetShape.RECTANGLE, bestDisplaySize = WidgetDisplaySize.SQUARE_4X4)

        assertEquals(
            PreviewMetrics.previewHeightForStyle(square),
            PreviewMetrics.previewHeightForStyle(square.copy(shape = WidgetShape.BOOKSHELF)),
        )
        assertTrue(
            PreviewMetrics.previewHeightForStyle(square) >
                PreviewMetrics.previewHeightForStyle(square.copy(bestDisplaySize = WidgetDisplaySize.WIDE_4X2)),
        )
    }

    @Test
    fun `宽版预览按 Fit 后的实际宽度出图`() {
        // 预览页可用宽度 288dp 小于盒高约束时，宽版按宽度铺满；
        // 高度随比例落到 127dp（250:110），不能用盒高代替。
        val size = PreviewMetrics.fittedPreviewSizeDp(
            availableWidthDp = 288f,
            availableHeightDp = PreviewMetrics.PREVIEW_BOX_BASE_DP.toFloat(),
            sourceWidthDp = 250,
            sourceHeightDp = 110,
        )

        assertEquals(288, size.widthDp)
        assertEquals(127, size.heightDp)
    }

    @Test
    fun `方版预览受高度限制时按 Fit 后的实际尺寸出图`() {
        val size = PreviewMetrics.fittedPreviewSizeDp(
            availableWidthDp = 288f,
            availableHeightDp = 244f,
            sourceWidthDp = 250,
            sourceHeightDp = 250,
        )

        assertEquals(244, size.widthDp)
        assertEquals(244, size.heightDp)
    }

    @Test
    fun `无效约束回退到风格声明尺寸`() {
        val size = PreviewMetrics.fittedPreviewSizeDp(
            availableWidthDp = Float.NaN,
            availableHeightDp = 0f,
            sourceWidthDp = 250,
            sourceHeightDp = 110,
        )

        assertEquals(250, size.widthDp)
        assertEquals(110, size.heightDp)
    }
}
