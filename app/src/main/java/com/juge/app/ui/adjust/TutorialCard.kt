package com.juge.app.ui.adjust

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.juge.app.ui.AppIcon
import com.juge.app.ui.AppIcons
import com.juge.app.ui.AppText
import com.juge.app.ui.bouncyPress
import com.juge.app.ui.AppPrimaryButton
import com.juge.app.ui.AppSectionCard
import com.juge.app.ui.findHostActivity
import com.juge.app.ui.theme.AppTextRole
import com.juge.app.ui.theme.AppMotion
import com.juge.app.ui.theme.AppSpacing
import com.juge.app.ui.theme.AppType
import com.juge.app.ui.theme.accentBlue
import com.juge.app.ui.theme.textGray

/**
 * 桌面组件添加教程卡片。
 *
 * [isExpanded] 折叠状态由调用方持有（从桌面快捷方式进入时默认展开）；
 * [fromShortcut] 为 true 时附带「回到桌面」按钮，配合一键添加不可用时的引导。
 */
@Composable
internal fun TutorialCard(
    isExpanded: Boolean,
    fromShortcut: Boolean,
    onToggleExpand: () -> Unit
) {
    val context = LocalContext.current
    // 同一个 interactionSource 既交给 clickable 报事件、也交给 bouncyPress 听按压缩放
    val interaction = remember { MutableInteractionSource() }
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = AppMotion.standard(),
        label = "tutorialChevron"
    )
    AppSectionCard(
        modifier = Modifier.fillMaxWidth(),
        // 纵向内边距交给头部行与展开区自己控制：收起时卡面只保留一条紧凑标题，
        // 高度约为旧版的一半；展开后再由内容区补回底部留白。
        contentPadding = PaddingValues(horizontal = AppSpacing.cardPadding),
        animateSize = false,
    ) {
        // 头部与展开区包在同一个 Column 里：AnimatedVisibility 收起时是零高度，
        // 若作为 AppSectionCard 的直接子项，卡片的内层 spacedBy 仍会留出一条空隙。
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // 关掉水波纹后必须换成缩放回弹，否则按下那一帧毫无回执
                    // （规范要求可点性由按压缩放 / 底色变化 / 水波纹三者之一表达）。
                    .bouncyPress(interaction)
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                    ) {
                        onToggleExpand()
                    }
                    // 热区补到 48dp：20dp 行高 + 上下各 14dp；原先 10dp 只有 40dp。
                    .padding(vertical = 14.dp)
                    .semantics {
                        stateDescription = if (isExpanded) "已展开" else "已收起"
                    },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppText(
                    text = "桌面组件添加教程",
                    role = AppTextRole.sectionTitleInk
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppText(
                        text = if (isExpanded) "收起" else "展开",
                        role = AppTextRole.captionAccent
                    )
                    AppIcon(
                        res = AppIcons.chevronDown,
                        contentDescription = null,
                        tint = accentBlue,
                        size = 16.dp,
                        modifier = Modifier.rotate(chevronRotation),
                    )
                }
            }

            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically(animationSpec = AppMotion.emphasized(), expandFrom = Alignment.Top) +
                    fadeIn(animationSpec = AppMotion.standard()),
                exit = shrinkVertically(animationSpec = AppMotion.emphasized(), shrinkTowards = Alignment.Top) +
                    fadeOut(animationSpec = AppMotion.fast())
            ) {
                Column(
                    modifier = Modifier.padding(bottom = AppSpacing.cardPadding),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
                ) {
                    Spacer(modifier = Modifier.height(AppSpacing.itemGap))
                    AppText(
                        text = "安卓系统的桌面组件添加入口通常比较隐蔽，且大多不允许 App 内一键添加到桌面，请在桌面通过系统入口手动添加：",
                        role = AppTextRole.bodyStrongSecondary
                    )
                    AppText(
                        text = "通用步骤：回到桌面 → 双指捏合（或长按桌面空白处）→ 点击「小部件 / 卡片 / 插件」→ 找到「句阁 / DeskQuotes」→ 拖动到桌面。",
                        role = AppTextRole.bodyStrongAccent
                    )

                    // 从桌面快捷方式引导进入时附带一键回桌面：
                    // 系统组件列表页没有对外入口，回桌面长按是唯一路径，帮用户省掉切回桌面的操作
                    if (fromShortcut) {
                        AppPrimaryButton(
                            text = "回到桌面，长按空白处添加",
                            onClick = { context.findHostActivity()?.moveTaskToBack(true) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // 2026-10 改版：删掉这里的分隔线（连同上下两个 tight Spacer），
                    // 两个内容组之间只留 Column 的 spacedBy 间距，不再画 1dp 线。

                    // 上方通用链路已覆盖各安卓桌面；这里只留一条 OPPO 的具体入口示例
                    AppText(
                        text = "• 以 OPPO 为例：桌面双指捏合 → 选择「卡片」→ 滑到最底部找到「插件」→ 在插件列表中找到「句阁」添加。\n" +
                            "• 点击桌面组件没有反应？请确保在手机的「应用设置 → 权限管理」中，为本应用开启【后台弹出界面】和【悬浮窗】权限，防止系统拦截从桌面组件打开主界面的跳转。",
                        role = AppTextRole.bodySecondary
                    )
                }
            }
        }
    }
}
