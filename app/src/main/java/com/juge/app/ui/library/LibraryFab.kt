package com.juge.app.ui.library

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.juge.app.ui.theme.AppShadows

/**
 * 「录入新句」浮动按钮的几何口径。
 *
 * 列表底部留白必须从同一组值推导，不能另写一个魔法数：按钮高度 + 距底边距 +
 * 外扩阴影 + 呼吸间距，正好是列表滚到底时页脚需要让出的高度。
 * 只按按钮矩形（50 + 24）留白时，16dp 的弥散阴影仍会压到《字体许可》上；
 * 只按视觉留白时，换一台设备/换一档字号又会对不上。
 */
internal object LibraryFabMetrics {
    val height: Dp = 50.dp
    val margin: Dp = 24.dp
    val horizontalPadding: Dp = 24.dp
    val shadow: Dp = AppShadows.dialog
    val breathingGap: Dp = 16.dp

    /** 按钮整体占位高度（含 16dp 弥散阴影的外扩量） */
    val shadowExtent: Dp = height + shadow

    /**
     * 列表最后一项的底部留白。
     *
     * 必须作为 item 的一部分（而不是 contentPadding）存在：内容恰好略低于一屏时
     * 列表不可滚动，contentPadding 只会在末尾预留一块被裁掉的空白，页脚仍会停在
     * 浮动按钮下方；而 item 留白会真实撑高内容，把页脚顶到按钮之上。
     */
    val listBottomClearance: Dp = shadowExtent + margin + breathingGap
}
