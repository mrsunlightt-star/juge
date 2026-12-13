package com.juge.app.ui.adjust

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Palette
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.ContentScale
import com.juge.app.data.QuoteText
import com.juge.app.data.WidgetStyle
import com.juge.app.ui.AppSectionGroupPlain
import com.juge.app.ui.AppText
import com.juge.app.ui.PresetRow
import com.juge.app.ui.SaveOutcome
import com.juge.app.ui.theme.AppTextRole
import com.juge.app.ui.theme.AppSpacing
import com.juge.app.ui.theme.accentBlue
import com.juge.app.ui.theme.textGray

/**
 * 组件风格卡片：经典/萌宠横滑预设 + 明信片（含插画）行。
 *
 * 行内双向滚动；右滑返回「跃然纸上」由页面级手势层统一处理（见
 * [com.juge.app.ui.swipeBackToPage]），行本身不再各自挂手势。
 *
 * 补丁 4：标题行右侧新增「全部 54 款」入口 → 全屏网格页（可搜索 / 按分类与免费筛选）。
 * 横滑行本身一行不改，继续作为直觉入口；网格页解决的是「找得到」。
 */
@Composable
internal fun StylePresetCard(
    selectedStyle: WidgetStyle,
    selectedContent: String,
    selectedSource: String = "",
    isActivated: Boolean,
    selectedWidgetId: Int,
    selectedReminderId: Long,
    onSelectPreset: (Int, Long, WidgetStyle) -> Unit,
    onStyleStateChange: (WidgetStyle) -> Unit,
    onStyleChange: (Int, Long, QuoteText, WidgetStyle) -> SaveOutcome,
    onOpenStyleLibrary: () -> Unit = {},
) {
    // 2026-12 定档：「组件风格」与「全部 N 款」并排同一行、同一字号同一颜色。
    // 标题走墨色，入口可点——蓝色只表示「可点」，标题不再染色。
    AppSectionGroupPlain {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppText(
                text = "组件风格",
                role = AppTextRole.sectionTitle,
                modifier = Modifier.weight(1f),
            )
            AppText(
                text = "全部 ${WidgetStyle.PRESETS.size} 款 ›",
                role = AppTextRole.sectionTitle,
                modifier = Modifier
                    .clickable(onClickLabel = "浏览全部风格") { onOpenStyleLibrary() }
                    // 热区补到 48dp：原先 vertical = 6.dp，14sp/20dp 行高只有约 32dp，
                    // 规范 §4.0 要求可点元素热区不小于 48×48dp，且**明文规定纯文字链接
                    // 用 padding 撑行高**（而不是 heightIn）。
                    // 用 heightIn 会把文字顶到 48dp 盒子的上沿，与左侧标题错开约 14dp；
                    // padding 则让文字在盒内居中，两者基线仍然对齐。
                    .padding(horizontal = 4.dp, vertical = 14.dp),
            )
        }

        // 风格预设区：按分类展示（经典风格 → 萌宠风格 → 明信片风格）
        // 间距统一交给外层 Column 的 spacedBy，这里不再叠加 Spacer/分割线
        // 分类标题**不带尺寸后缀**：一行里各款风格的最佳显示尺寸本就各不相同
        // （见 WidgetStyle.bestDisplaySize），挂一个尺寸会误导。
        Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
            // 1. 经典风格（含免费款「纯色圆角」，其余为会员专属；另一款免费「天气盒子」在明信片行首）
            PresetRow(
                presets = WidgetStyle.CLASSIC_PRESETS,
                title = "经典风格",
                onPresetClick = { _, preset ->
                    val newPresetStyle = preset.withInheritedUserTuningFrom(selectedStyle)
                    previewOrApplyPreset(newPresetStyle, isActivated, onStyleStateChange) {
                        onSelectPreset(selectedWidgetId, selectedReminderId, it)
                    }
                },
                // 选中态三行统一（与明信片行一致）：3dp 蓝色描边 + 名称变蓝。
                // 不能像以前那样关掉——用户会以为经典/萌宠行没有选中反馈
                isSelected = { preset ->
                    preset.presetId != null && preset.presetId == selectedStyle.presetId
                },
                showSelectionBorder = true,
                nameColor = { isPro, isSelected ->
                    if (isSelected || !isPro) accentBlue else textGray
                },
                contentScale = ContentScale.Fit,
                imageContentDescription = { _, name -> name }
            )

            // 2. 萌宠风格（位于经典与明信片之间）
            PresetRow(
                presets = WidgetStyle.PET_PRESETS,
                title = "萌宠风格 · 会员专属",
                onPresetClick = { _, preset ->
                    val newPresetStyle = preset.withInheritedUserTuningFrom(selectedStyle)
                    previewOrApplyPreset(newPresetStyle, isActivated, onStyleStateChange) {
                        onSelectPreset(selectedWidgetId, selectedReminderId, it)
                    }
                },
                isSelected = { preset ->
                    preset.presetId != null && preset.presetId == selectedStyle.presetId
                },
                showSelectionBorder = true,
                nameColor = { isPro, isSelected ->
                    if (isSelected || !isPro) accentBlue else textGray
                },
                contentScale = ContentScale.Fit,
                imageContentDescription = { _, name -> name }
            )

            // 3. 明信片风格（精选卡片插画）
            // 标题由行自己渲染（与经典/萌宠行同款），**不再写在这里**——
            // 2e9f34b 拆分 AdjustTabContent 时，正是因为标题散在调用方，整行被搬掉后标题也一起丢了。
            // 不带尺寸后缀：这一行混着各自独立的固定尺寸，挂一个尺寸会误导（见 PostcardPresetsRow 注释）；
            // 也不写「会员专属」——行首的「天气盒子」是免费款，免费/付费由条目自己的角标标（同经典行）
            PostcardPresetsRow(
                title = "明信片风格",
                selectedStyle = selectedStyle,
                selectedContent = selectedContent,
                selectedSource = selectedSource,
                isActivated = isActivated,
                selectedWidgetId = selectedWidgetId,
                selectedReminderId = selectedReminderId,
                onSelectPreset = onSelectPreset,
                onStyleStateChange = onStyleStateChange,
                onStyleChange = onStyleChange
            )
        }
    }
}
