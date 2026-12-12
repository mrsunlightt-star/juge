package com.juge.app.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.juge.app.R
import com.juge.app.ui.AppSectionCard
import com.juge.app.ui.AppText
import com.juge.app.ui.bouncyPress
import com.juge.app.ui.theme.AppShape
import com.juge.app.ui.theme.AppSpacing
import com.juge.app.ui.theme.AppTextRole
import com.juge.app.ui.theme.accentBlue
import com.juge.app.ui.theme.dangerRed
import com.juge.app.ui.theme.surfaceSubtle
import com.juge.app.ui.theme.textGray

/**
 * 多选工具条：选择模式下顶替分类筛选条。
 *
 * 为什么替换而不是加一行：文库首屏本来就只剩一张卡的高度余量，再叠一行工具条，
 * 用户点第一条时列表已经贴底。筛选条与它天然互斥（选择时切换分类会让「选了几条」
 * 的语义变模糊），原地替换最省空间，也让「现在处于另一种模式」一眼可见。
 *
 * 布局沿用 iOS 编辑态的节奏：左「取消」、中计数、右「全选」；
 * 下方一排动作按钮（移到目录 / 删除），未选中任何条目时置灰。
 */
@Composable
internal fun SelectionToolbar(
    count: Int,
    allSelected: Boolean,
    canMove: Boolean,
    onExit: () -> Unit,
    onToggleAll: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
) {
    val hasSelection = count > 0
    AppSectionCard(
        modifier = Modifier.padding(horizontal = AppSpacing.screen),
        contentPadding = PaddingValues(
            horizontal = AppSpacing.cardPadding,
            vertical = 10.dp,
        ),
        animateSize = false,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            ToolbarTextAction(text = "取消", onClick = onExit)
            AppText(
                text = if (hasSelection) "已选择 $count 条" else "选择金句",
                role = AppTextRole.bodyStrong,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            ToolbarTextAction(
                text = if (allSelected) "取消全选" else "全选",
                onClick = onToggleAll,
                enabled = canMove,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
        ) {
            SelectionAction(
                iconRes = R.drawable.ic_symbol_checklist,
                label = "移到目录",
                enabled = hasSelection,
                tint = accentBlue,
                modifier = Modifier.weight(1f),
                onClick = onMove,
            )
            SelectionAction(
                iconRes = R.drawable.ic_symbol_delete,
                label = "删除",
                enabled = hasSelection,
                tint = dangerRed,
                modifier = Modifier.weight(1f),
                onClick = onDelete,
            )
        }
    }
}

/**
 * 批处理动作按钮：浅底胶囊 + 图标 + 文案。
 *
 * 与主按钮不同，这里是**并列的次要动作**，不需要抢视觉焦点；禁用态只降透明度，
 * 保留位置不跳动——切到选择模式时工具条高度必须稳定，否则首张卡片会被挤着跳一下。
 *
 * 外观**不随勾选数量变化**：两颗按钮进入选择模式就固定成这一种浅底胶囊。
 * 早先是「未选中=透明、选中=浅底 + 彩色」，结果每点一张卡片，工具条也跟着闪一下，
 * 用户会误以为按钮本身被一起选中了。是否可点只由 [enabled] 控制。
 * 未选中时整颗按钮降到 45% 不透明度（无过渡动画），一眼可辨「现在还不能点」，
 * 但不会跟着每次勾选来回变色。
 */
@Composable
private fun SelectionAction(
    iconRes: Int,
    label: String,
    enabled: Boolean,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .height(48.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(AppShape.button)
            .background(surfaceSubtle)
            // 关掉水波纹后必须换成缩放，否则按下这一帧毫无回执
            .bouncyPress(interaction, enabled = enabled)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        AppText(
            text = label,
            role = AppTextRole.bodyStrong,
            color = tint,
            maxLines = 1,
        )
    }
}

/** 工具条左右两侧的纯文字按钮：48dp 热区，无底色，避免两侧出现两块抢眼的色块 */
@Composable
private fun ToolbarTextAction(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .height(48.dp)
            .clip(AppShape.pill)
            // 与上面的工具条按钮一致：水波纹关掉后由回弹承担按压回执
            .bouncyPress(interaction, enabled = enabled)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppText(
            text = text,
            role = AppTextRole.bodyStrong,
            color = if (enabled) accentBlue else textGray.copy(alpha = 0.5f),
            maxLines = 1,
        )
    }
}
