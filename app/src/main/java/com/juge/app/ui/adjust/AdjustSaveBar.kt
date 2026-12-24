package com.juge.app.ui.adjust

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.dp
import com.juge.app.ui.AppIcon
import com.juge.app.ui.AppIcons
import com.juge.app.ui.AppPrimaryButton
import com.juge.app.ui.AppText
import com.juge.app.ui.requiresProForDesktop
import com.juge.app.ui.theme.AppShadows
import com.juge.app.ui.theme.AppShape
import com.juge.app.ui.theme.AppMotion
import com.juge.app.ui.theme.AppSpacing
import com.juge.app.ui.theme.AppTextRole
import com.juge.app.ui.theme.cardBg
import com.juge.app.ui.theme.premiumGold
import com.juge.app.ui.theme.surfaceSubtle
import com.juge.app.ui.theme.textTertiary
import com.juge.app.data.WidgetStyle

/**
 * 个性定制页的吸底保存条（补丁 2）。
 *
 * 现状「保存并应用到桌面小组件」是 LazyColumn 的第 6 个 item：要滚过教程卡 + 四张设置卡
 * 才看得到，且全程没有任何「改完没」的状态反馈。这里把它从列表里移出来，固定在抽屉底部：
 *
 * - 左侧一段状态，**如实说明这批修改有没有上桌面**。现状每次微调都会防抖落库并刷新桌面，
 *   所以「已保存」和「保存并应用」不能同时出现——那会让用户以为改动只有点了按钮才生效。
 *   三种状态（见 [SaveBarMode]）：
 *   - 已落库：`已同步到桌面`，按钮只剩「完成」（负责尺寸提示收尾）；
 *   - 未绑定桌面组件：`预览中`，改动写进配置，放上桌面后自动应用；
 *   - 会员风格未激活：`预览中，保存后生效`，改动刻意不落库，点「保存并应用」才走付费拦截；
 * - 右侧一颗主按钮，不再需要滚动；
 * - **只在还有待处理的事情时出现**：没有新选择/新设置、也没有可点的动作时自动隐藏；
 *   自动落库的改动由调用方短暂展示状态后把基线跟上，条随之收起；显式保存后立即收起。
 *   仍保留两个例外——预览态需要「保存并应用」，尺寸不匹配需要「调整尺寸」入口；
 * - **悬浮在页面之上，而不是铺一条整宽矩形**：与「录入新句」FAB、分段器、卡片同一套
 *   语言——`AppShape.card` 圆角、`AppShadows.card` 弥散阴影、白卡浮在纸面底上，
 *   左右与底部留出页面安全区。原先整宽白底 + 1dp 发丝线是「结构性分隔」的旧语言，
 *   项目 2026-10 起已全面去掉，这里跟着归位；
 * - **键盘弹起时整条隐藏**（[AdjustSaveBarHost]）：正在输入时用户要的是更大的输入区，
 *   保存条贴着键盘会把正文压成一条窄缝。键盘收起后随即回来，不丢「有没有未保存」的提示。
 *
 * 协议页脚（用户协议 / 隐私政策 / 备案号）**不搬进来**：合规入口不能藏，仍留在列表末尾。
 */
internal enum class SaveBarMode {
    /** 改动已防抖落库并刷新桌面 */
    SYNCED,

    /** 改动写进了配置行，但桌面上还没有组件可刷新 */
    SAVED_NO_WIDGET,

    /** 没有配置行也没有桌面组件：改动只在内存预览里，`persistStyle` 直接返回 PREVIEW_ONLY */
    PREVIEW_UNBOUND,

    /** 会员风格 / 自定义图片未激活：改动只留在 App 内预览，不落库 */
    PREVIEW_PRO,
}

/**
 * 由当前编辑目标决定状态文案。判据与真正的落库拦截点
 * （[requiresProForDesktop] / `onApplyToDesktop`）保持同一套：
 * 状态条不能比实际行为乐观，也不能比它悲观。
 *
 * [configId] 是当前绑定配置行：没有桌面组件、也没有配置行时（都是 -1），
 * `persistStyle` 会直接返回 `PREVIEW_ONLY`，这才是真正「预览中」的场景；
 * 只有配置行、没有组件的情况仍是正常落库（放上桌面后由配置行带出来）。
 */
internal fun saveBarMode(
    style: WidgetStyle,
    isActivated: Boolean,
    widgetId: Int,
    configId: Long,
): SaveBarMode = when {
    requiresProForDesktop(style, isActivated, widgetId) -> SaveBarMode.PREVIEW_PRO
    widgetId == -1 && configId == -1L -> SaveBarMode.PREVIEW_UNBOUND
    // 有配置行但没有桌面组件：`persistStyle` 会更新配置，却不会触发任何桌面刷新。
    // 这时说「已同步到桌面」是假话，只能说「已保存」。
    widgetId == -1 -> SaveBarMode.SAVED_NO_WIDGET
    else -> SaveBarMode.SYNCED
}

/** 自动落库的改动展示「已同步 / 已保存」的停留时长：到点后基线跟上，悬浮条收起。 */
internal const val SAVE_BAR_APPLIED_LINGER_MS = 2_000L

/**
 * 悬浮条何时出现：只在「还有一件事要做」时。
 *
 * - 有新改动（[unsavedChanges] > 0）：需要展示「改了没 / 存了没」；
 * - 会员预览（[SaveBarMode.PREVIEW_PRO]）：改动没有自动落库路径，必须留「保存并应用」；
 * - 尺寸不匹配（[showSizeHintAction]）：条上还挂着「调整尺寸」入口。
 *
 * 其余情况（刚进页面、改完并应用完）一律隐藏——常驻的「已保存」条只会挡住内容。
 */
internal fun shouldShowSaveBar(
    unsavedChanges: Int,
    mode: SaveBarMode,
    showSizeHintAction: Boolean,
): Boolean = unsavedChanges > 0 ||
    showSizeHintAction ||
    mode == SaveBarMode.PREVIEW_PRO

@Composable
internal fun AdjustSaveBar(
    unsavedChanges: Int,
    mode: SaveBarMode,
    showSizeHintAction: Boolean = false,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dirty = unsavedChanges > 0
    // 琥珀只留给「需要用户再做一步」的预览态；落库（含「已保存未上桌」）都是完成态，
    // 用对勾 + 安静的三级灰。
    val needsAttention = mode == SaveBarMode.PREVIEW_UNBOUND || mode == SaveBarMode.PREVIEW_PRO
    val statusColor by animateColorAsState(
        targetValue = if (needsAttention) premiumGold else textTertiary,
        animationSpec = AppMotion.color,
        label = "saveBarStatus",
    )
    val statusText = when (mode) {
        SaveBarMode.SYNCED -> "已同步到桌面"
        SaveBarMode.SAVED_NO_WIDGET -> "已保存"
        SaveBarMode.PREVIEW_UNBOUND -> "预览中"
        SaveBarMode.PREVIEW_PRO -> "预览中，保存后生效"
    }
    val detailText = when (mode) {
        SaveBarMode.SYNCED ->
            if (dirty) "本次 $unsavedChanges 项修改已生效" else "桌面小组件已是最新"
        SaveBarMode.SAVED_NO_WIDGET ->
            if (dirty) "本次 $unsavedChanges 项修改已存入书库" else "添加桌面组件后即可显示"
        // 没绑桌面目标时改动只在内存预览里，既没落库也不会自己生效——不能写「自动应用」
        SaveBarMode.PREVIEW_UNBOUND -> "先录入一句金句，再把它放到桌面"
        SaveBarMode.PREVIEW_PRO -> "升级会员后可应用到桌面"
    }
    val shape = AppShape.card
    Row(
        modifier = modifier
            .fillMaxWidth()
            // 保存条自身吃底部系统栏 inset：MainActivity 在所有版本 enableEdgeToEdge() 后，
            // 抽屉延伸进导航栏，按钮不能跟着沉下去。
            // 放在条内而不是 Host：条隐藏时不再额外预留导航栏高度。
            .navigationBarsPadding()
            .padding(
                horizontal = AppSpacing.screen,
                vertical = AppSpacing.itemGap,
            )
            .shadow(
                elevation = AppShadows.card,
                shape = shape,
                clip = false,
                ambientColor = AppShadows.ambientShadow,
                spotColor = AppShadows.spotShadow,
            )
            .clip(shape)
            .background(cardBg)
            .padding(
                start = AppSpacing.cardPadding,
                end = AppSpacing.controlGap,
                top = AppSpacing.cardPadding,
                bottom = AppSpacing.cardPadding,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.controlGap),
    ) {
        // 状态图标：把「待确认 / 已保存」从文字颜色里再抬一层，扫一眼就能分辨。
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(AppShape.pill)
                .background(surfaceSubtle),
            contentAlignment = Alignment.Center,
        ) {
            AppIcon(
                // 预览 = 还需一步（提示），已落库 = 完成（对勾）；与文字颜色同一语义
                res = if (needsAttention) AppIcons.info else AppIcons.check,
                contentDescription = null,
                tint = statusColor,
                size = 16.dp,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            AppText(
                text = statusText,
                role = AppTextRole.captionSecondary,
                color = statusColor,
            )
            AppText(
                text = detailText,
                role = AppTextRole.micro,
            )
        }
        // 只在「确实还有一步要做」时给按钮：
        // - 预览态（会员风格/自定义图片）：保存并应用，点下去走付费拦截；
        // - 已同步但组件尺寸和风格对不上：给「调整尺寸」，否则这条保存条只剩说明作用。
        // 没有按钮时状态行自己把话说完，不再出现「已保存 + 保存并应用」的自相矛盾。
        when {
            mode == SaveBarMode.PREVIEW_UNBOUND || mode == SaveBarMode.PREVIEW_PRO -> AppPrimaryButton(
                text = "保存并应用",
                onClick = onSave,
                modifier = Modifier
                    // 固定宽 132dp 在 1.5x 字体下装不下「保存并应用」（5 字 ≈105dp + 内边距 40dp），
                    // 会被 Material Button 折成两行；改最小宽，让它随字号自然长宽。
                    .widthIn(min = 132.dp)
                    .heightIn(min = 44.dp),
            )

            showSizeHintAction -> AppPrimaryButton(
                text = "调整尺寸",
                onClick = onSave,
                modifier = Modifier
                    .width(112.dp)
                    .heightIn(min = 44.dp),
            )
        }
    }
}

/**
 * 吸底保存条的挂载点：负责「键盘弹起时隐藏」与键盘高度的让位。
 *
 * 隐藏的是整条保存条（含顶部发丝线），但 [imePadding] 仍留在外层——键盘高度要照常占位，
 * 否则列表会被键盘直接盖住，反而看不到正在编辑的正文。
 * [imeVisible] 默认读真实 IME 状态，测试里可直接注入两态。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AdjustSaveBarHost(
    unsavedChanges: Int,
    mode: SaveBarMode,
    showSizeHintAction: Boolean = false,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
    imeVisible: Boolean = WindowInsets.isImeVisible,
) {
    AnimatedVisibility(
        visible = !imeVisible && shouldShowSaveBar(unsavedChanges, mode, showSizeHintAction),
        enter = fadeIn(animationSpec = AppMotion.fast()) +
            expandVertically(animationSpec = AppMotion.fast()),
        exit = fadeOut(animationSpec = AppMotion.fast()) +
            shrinkVertically(animationSpec = AppMotion.fast()),
        // 底部的键盘高度与安全区都在外层保留：保存条隐藏后列表仍能贴到键盘上沿
        modifier = modifier.imePadding(),
    ) {
        AdjustSaveBar(
            unsavedChanges = unsavedChanges,
            mode = mode,
            showSizeHintAction = showSizeHintAction,
            onSave = onSave,
        )
    }
}
