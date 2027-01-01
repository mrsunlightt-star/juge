package com.juge.app.ui.adjust

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import com.juge.app.data.QuoteText
import com.juge.app.data.WidgetStyle
import com.juge.app.ui.AppSectionGroupPlain
import com.juge.app.ui.PresetRow
import com.juge.app.ui.SaveOutcome
import com.juge.app.ui.theme.AppSpacing
import com.juge.app.ui.theme.accentBlue
import com.juge.app.ui.theme.textGray
import com.juge.app.ui.theme.textPrimary

/**
 * 组件风格卡片：经典/可爱活泼横滑预设 + 明信片（含插画）行。
 *
 * 行内双向滚动；右滑返回「跃然纸上」由页面级手势层统一处理（见
 * [com.juge.app.ui.swipeBackToPage]），行本身不再各自挂手势。
 *
 * 2026-12-28 用户定档：不再有「组件风格 …… 全部 N 款」这一条顶部标题行。
 * 「全部」入口分别挂在三行分类标题（经典风格 / 可爱活泼风格 / 明信片风格）的右端，
 * 进入的是同一个「全部风格」网格页，只是预选的分类标签不同
 * （[StyleFilter.CLASSIC] / [StyleFilter.PET] / [StyleFilter.POSTCARD]）。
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
    onOpenStyleLibrary: (StyleFilter) -> Unit = {},
) {
    AppSectionGroupPlain {
        // 风格预设区：按分类展示（经典风格 → 可爱活泼风格 → 明信片风格）
        // 间距统一交给外层 Column 的 spacedBy，这里不再叠加 Spacer/分割线
        // 分类标题**不带尺寸后缀**：一行里各款风格的最佳显示尺寸本就各不相同
        // （见 WidgetStyle.bestDisplaySize），挂一个尺寸会误导。
        Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
            // 1. 经典风格（含免费款「纯色圆角」，其余为会员专属；另一款免费「天气盒子」在明信片行首）
            PresetRow(
                presets = WidgetStyle.CLASSIC_PRESETS,
                title = "经典风格",
                titleAction = "全部 ${WidgetStyle.CLASSIC_PRESETS.size} 款 ›",
                onTitleAction = { onOpenStyleLibrary(StyleFilter.CLASSIC) },
                onPresetClick = { _, preset ->
                    val newPresetStyle = preset.withInheritedUserTuningFrom(selectedStyle)
                    previewOrApplyPreset(newPresetStyle, isActivated, onStyleStateChange) {
                        onSelectPreset(selectedWidgetId, selectedReminderId, it)
                    }
                },
                // 选中态三行统一（与明信片行一致）：缩略图套 3dp 状态环 + 名称变蓝 + SemiBold。
                isSelected = { preset ->
                    preset.presetId != null && preset.presetId == selectedStyle.presetId
                },
                nameColor = { isPro, isSelected ->
                    when {
                        isSelected -> accentBlue
                        isPro -> textGray
                        else -> textPrimary
                    }
                },
                contentScale = ContentScale.Fit,
                imageContentDescription = { _, name -> name }
            )

            // 2. 可爱活泼风格（原「萌宠风格」，位于经典与明信片之间；
            //    行内已有免费款「暗夜精灵」，标题不再写「会员专属」）
            PresetRow(
                presets = WidgetStyle.PET_PRESETS,
                title = "可爱活泼风格",
                titleAction = "全部 ${WidgetStyle.PET_PRESETS.size} 款 ›",
                onTitleAction = { onOpenStyleLibrary(StyleFilter.PET) },
                onPresetClick = { _, preset ->
                    val newPresetStyle = preset.withInheritedUserTuningFrom(selectedStyle)
                    previewOrApplyPreset(newPresetStyle, isActivated, onStyleStateChange) {
                        onSelectPreset(selectedWidgetId, selectedReminderId, it)
                    }
                },
                isSelected = { preset ->
                    preset.presetId != null && preset.presetId == selectedStyle.presetId
                },
                nameColor = { isPro, isSelected ->
                    when {
                        isSelected -> accentBlue
                        isPro -> textGray
                        else -> textPrimary
                    }
                },
                contentScale = ContentScale.Fit,
                imageContentDescription = { _, name -> name }
            )

            // 3. 明信片风格（精选卡片插画）
            // 标题由行自己渲染（与经典/可爱活泼行同款），**不再写在这里**——
            // 2e9f34b 拆分 AdjustTabContent 时，正是因为标题散在调用方，整行被搬掉后标题也一起丢了。
            // 不带尺寸后缀：这一行混着各自独立的固定尺寸，挂一个尺寸会误导（见 PostcardPresetsRow 注释）；
            // 也不写「会员专属」——行首的「天气盒子」是免费款，免费/付费由条目自己的角标标（同经典行）
            PostcardPresetsRow(
                title = "明信片风格",
                titleAction = "全部 ${WidgetStyle.POSTCARD_LIBRARY_PRESETS.size} 款 ›",
                onTitleAction = { onOpenStyleLibrary(StyleFilter.POSTCARD) },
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
