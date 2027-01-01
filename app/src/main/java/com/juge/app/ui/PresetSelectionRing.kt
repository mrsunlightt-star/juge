package com.juge.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.juge.app.ui.theme.AppMotion
import com.juge.app.ui.theme.AppShape
import com.juge.app.ui.theme.borderBlue
import com.juge.app.ui.theme.categoryChipSelected

/**
 * 风格缩略图的外框：选中显示状态环，未选中保留一圈极浅的暖灰边界，
 * 避免白色/浅色缩略图融进暖纸底色。
 *
 * 2026-12-28 用户定档（取代 2026-12-23 的「一律不描边」）：
 * 选中的缩略图套一圈状态环，颜色与「录入新句」主按钮同用 `categoryChipSelected`
 * （#3D7BA8，日/夜一致）；未选中时环宽收到 0（颜色同步淡到透明，
 * 不出现残影）。名称的 `accentBlue` + SemiBold 与读屏「已选中」继续保留，
 * 状态环不是唯一的选中线索。
 *
 * 行内预设统一 3dp（与色板的 3dp 选中环同宽），「全部风格」网格用 2dp
 * （网格每格较窄，3dp 会压到卡片边角）。
 *
 * 环画在外框内侧（先 `clip` 再 `border`）：不会撑大条目，同一行所有缩略图
 * 以及它们下方的名称起点都保持原样，选中 / 未选中切换时不会跳动。
 *
 * @param selected 当前是否选中这一款
 * @param selectedRingWidth 选中时的环宽；未选中一律 0dp
 * @param content 缩略图与「免费」角标；由本组件负责按 [AppShape.thumbnail] 裁圆角
 */
@Composable
internal fun PresetSelectionRingBox(
    selected: Boolean,
    modifier: Modifier = Modifier,
    selectedRingWidth: Dp = 3.dp,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    val ringWidth by animateDpAsState(
        targetValue = if (selected) selectedRingWidth else 0.dp,
        animationSpec = AppMotion.standard(),
        label = "presetRingWidth",
    )
    val ringColor by animateColorAsState(
        targetValue = if (selected) categoryChipSelected else Color.Transparent,
        animationSpec = AppMotion.color,
        label = "presetRingColor",
    )
    Box(
        modifier = modifier
            .clip(AppShape.thumbnail)
            .border(width = 1.dp, color = borderBlue.copy(alpha = 0.55f), shape = AppShape.thumbnail)
            .border(width = ringWidth, color = ringColor, shape = AppShape.thumbnail),
        contentAlignment = contentAlignment,
        content = content,
    )
}
