package com.juge.app.ui.library

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 「录入新句」悬浮主按钮的几何口径。
 *
 * 按钮本体复用 [com.juge.app.ui.AppPrimaryButton]（最小高度 48dp、12dp 圆角、无投影），
 * 这里只保留定位与列表避让需要的尺寸：高度与主按钮最小高度一致，列表底部留白从同一组值推导，
 * 不能另写一个魔法数，否则按钮会压住最后一条金句或页脚。
 */
internal object LibraryFabMetrics {
    /** 与 AppPrimaryButton 的 heightIn(min = 48.dp) 对齐 */
    val height: Dp = 48.dp
    val margin: Dp = 24.dp
    val breathingGap: Dp = 16.dp

    /** 列表最后一项的底部留白：按钮高度 + 距底边距 + 呼吸间距 */
    val listBottomClearance: Dp = height + margin + breathingGap
}
