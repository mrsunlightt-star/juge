package com.juge.app.ui.main

import android.content.Context
import android.content.Intent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.juge.app.data.AppFontSize
import com.juge.app.data.CrashReporter
import com.juge.app.BuildConfig
import com.juge.app.data.ThemeMode
import com.juge.app.data.TrialManager
import com.juge.app.pay.ProProduct
import com.juge.app.ui.AppDialog
import com.juge.app.ui.AppDialogHeader
import com.juge.app.ui.AppDialogSurface
import com.juge.app.ui.AppFormRow
import com.juge.app.ui.AppPrimaryButton
import com.juge.app.ui.AppSectionGroup
import com.juge.app.ui.AppSectionGroupPlain
import com.juge.app.ui.AppSectionCard
import com.juge.app.ui.AppIcon
import com.juge.app.ui.AppIcons
import com.juge.app.ui.AppText
import com.juge.app.ui.AppTextButton
import com.juge.app.ui.legal.IcpFooter
import com.juge.app.ui.theme.AppSpacing
import com.juge.app.ui.bouncyPress
import com.juge.app.ui.theme.AppMotion
import com.juge.app.ui.theme.AppShape
import com.juge.app.ui.theme.AppShadows
import com.juge.app.ui.theme.AppTextRole
import com.juge.app.ui.theme.AppType
import com.juge.app.ui.theme.accentBlue
import com.juge.app.ui.theme.borderBlue
import com.juge.app.ui.theme.darkBg
import com.juge.app.ui.theme.disabledGray
import com.juge.app.ui.theme.premiumGold
import com.juge.app.ui.theme.premiumGoldDeep
import com.juge.app.ui.theme.premiumGoldInk
import com.juge.app.ui.theme.panelTrack
import com.juge.app.ui.theme.successGreen
import com.juge.app.ui.theme.surfaceRaised
import com.juge.app.ui.theme.surfaceSubtle
import com.juge.app.ui.theme.textPrimary
import com.juge.app.ui.theme.textSecondary
import com.juge.app.ui.theme.textGray
import com.juge.app.ui.theme.textTertiary
import com.juge.app.ui.swipeBackChrome
import com.juge.app.ui.swipeBackControlExclusive
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val ACTIVATION_TIME_PATTERN = "yyyy年M月d日 HH:mm"

/** 激活时间格式化（纯函数，便于单测）：毫秒时间戳 → 「2026年10月30日 21:30」 */
internal fun formatActivationTime(activatedAt: Long): String =
    SimpleDateFormat(ACTIVATION_TIME_PATTERN, Locale.CHINA).format(Date(activatedAt))

/**
 * 「我的」页：把原顶栏里的**激活入口**和**主题模式**合并到同一条设置页。
 *
 * 为什么合并：顶栏撤掉后，这两件事本身都不需要常驻一级入口——激活是低频的一次性动作，
 * 主题一天最多切两次。放在页签行右侧会持续挤占导航宽度，收进「我的」既不丢入口，
 * 也让页签恢复三段等宽。
 *
 * PRO 视觉权重不降：会员卡仍是整页第一块、金色徽标 + 金色主按钮；未激活时按钮直接
 * 进入付费墙，已激活时在同一位置展示购买时间与找回/导出。开发包的模拟开关只挂在
 * [onDebugToggle] 非空时（正式包传 null，页面里不会出现这一组）。
 */
@Composable
internal fun MineTabContent(
    isActivated: Boolean,
    themeMode: ThemeMode,
    activationRecord: TrialManager.ActivationRecord?,
    isRecovering: Boolean,
    isExportingQuotes: Boolean,
    isImportingQuotes: Boolean = false,
    onThemeModeChange: (ThemeMode) -> Unit,
    onActivate: () -> Unit,
    onRecover: () -> Unit,
    /** 未激活时直接打开「激活码兑换」弹窗：网页付款回跳失败的人不必先点支付 */
    onOpenRedeem: (() -> Unit)? = null,
    onExportQuotes: () -> Unit,
    onImportQuotes: () -> Unit = {},
    // 字号三档：与主题同属外观偏好，默认值让既有调用方无需改动
    fontSize: AppFontSize = AppFontSize.STANDARD,
    onFontSizeChange: (AppFontSize) -> Unit = {},
    onOpenDoc: (String) -> Unit,
    modifier: Modifier = Modifier,
    onDebugToggle: ((Boolean) -> Unit)? = null,
    /** Design Lab 专用：抽屉实底 / 毛玻璃对照开关 */
    isSolidAdjustSheet: Boolean = true,
    onSolidAdjustSheetChange: ((Boolean) -> Unit)? = null,
    /** 页面级右滑返回：与另外两页同一条手势口径 */
    onSwipeBack: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    var showQuoteTransferDialog by rememberSaveable { mutableStateOf(false) }
    // 只有本机确实存过崩溃记录才显示这一组：绝大多数用户看不到额外节点，
    // 也不打扰正常使用；每次进入页面重新查一次目录。
    var hasCrashReports by remember {
        mutableStateOf(CrashReporter.pendingReports(context).isNotEmpty())
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .then(if (onSwipeBack != null) Modifier.swipeBackChrome(onSwipeBack) else Modifier)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AppSpacing.screen)
            // targetSdk 37 在 Android 15+ 强制 edge-to-edge：底部内容让出系统导航栏
            .navigationBarsPadding()
            .padding(top = 4.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.sectionGap),
    ) {
        AppSectionGroup(title = "会员") {
            // 会员是整页唯一的付费转化区，刻意用白卡从扁平分组里抬出来；
            // 「会员」标题仍留在卡外，和「外观 / 关于」保持同一条左缘与节奏。
            // 这是设计系统里「我的」页唯一的卡片例外，其余分组不跟着套卡。
            // 卡片底部留白按用户定档减半：最后一行动作与卡片下缘更收
            AppSectionCard(
                contentPadding = PaddingValues(
                    start = AppSpacing.cardPadding,
                    top = AppSpacing.cardPadding,
                    end = AppSpacing.cardPadding,
                    bottom = AppSpacing.cardPadding / 2,
                )
            ) {
                MembershipCard(
                    isActivated = isActivated,
                    activationRecord = activationRecord,
                    isRecovering = isRecovering,
                    onActivate = onActivate,
                    onRecover = onRecover,
                    onOpenRedeem = onOpenRedeem,
                )
            }
        }

        // 分组标题已去掉（2026-12 用户要求）：只保留内容与分组底部发丝线。
        // 主题、字号、金句导入/导出同属「外观与本机数据」；
        // 导入和导出都读写本机数据，不是 PRO 权益。
        AppSectionGroupPlain {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppText(text = "主题", role = AppTextRole.bodyStrong)
                Spacer(modifier = Modifier.weight(1f))
                ThemeModeSelector(
                    selected = themeMode,
                    onSelect = onThemeModeChange,
                    modifier = Modifier.width(204.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppText(text = "字体大小", role = AppTextRole.bodyStrong)
                Spacer(modifier = Modifier.weight(1f))
                FontSizeSelector(
                    selected = fontSize,
                    onSelect = onFontSizeChange,
                    modifier = Modifier.width(204.dp),
                )
            }
            QuoteTransferRow(
                isExporting = isExportingQuotes,
                isImporting = isImportingQuotes,
                onClick = { showQuoteTransferDialog = true },
            )
        }

        AppSectionGroupPlain {
            // 三行之间不再画分割线（2026-12 用户要求）：整组只由分组底部的发丝线收边。
            Column {
                AppFormRow(label = "用户协议", horizontalPadding = 0.dp, onClick = { onOpenDoc("user") })
                AppFormRow(label = "隐私政策", horizontalPadding = 0.dp, onClick = { onOpenDoc("privacy") })
                AppFormRow(label = "字体许可", horizontalPadding = 0.dp, onClick = { onOpenDoc("license") })
            }
            // 设计稿「关于」里加了版本号：放在分组底部的小字，不占行高也不可点
            Spacer(modifier = Modifier.height(8.dp))
            AppText(
                text = "版本 ${BuildConfig.VERSION_NAME}",
                role = AppTextRole.micro,
            )
        }

        if (hasCrashReports) {
            AppSectionGroup(title = "诊断") {
                AppText(
                    text = "检测到上次运行的崩溃记录。导出后发给客服可帮助定位问题；" +
                        "记录只存在本机，不会自动上传。",
                    role = AppTextRole.micro,
                    color = textTertiary,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppTextButton(
                        text = "导出诊断信息",
                        onClick = { shareCrashReport(context) },
                        color = accentBlue,
                    )
                    AppTextButton(
                        text = "清除记录",
                        onClick = {
                            CrashReporter.clear(context)
                            hasCrashReports = false
                        },
                        color = textTertiary,
                    )
                }
            }
        }

        if (onDebugToggle != null || onSolidAdjustSheetChange != null) {
            AppSectionGroup(title = "开发") {
                if (onDebugToggle != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(
                                value = isActivated,
                                role = Role.Switch,
                                onValueChange = onDebugToggle,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            AppText(text = "模拟 PRO 激活", role = AppTextRole.bodyStrong)
                            Spacer(modifier = Modifier.height(2.dp))
                            AppText(
                                text = "仅实验包可用，直接读写真实激活状态",
                                role = AppTextRole.caption,
                                color = textTertiary,
                            )
                        }
                        Switch(
                            checked = isActivated,
                            onCheckedChange = null,
                            colors = SwitchDefaults.colors(
                                // 滑块用页面底色而不是纯白：夜间轨道是 successGreen #34D399，
                                // 白滑块压上去只有 1.92:1（非文字元素要求 3:1）。
                                // 页面底（日 #F4F1EA / 夜 #1A1A1A）对两种轨道都远超 3:1。
                                checkedThumbColor = darkBg,
                                checkedTrackColor = successGreen,
                                // 未选中轨道是浅灰 disabledGray，滑块不能用页面底色
                                // （日间只有 1.35:1）；换成二级灰，日 3.77:1 / 夜 3.47:1。
                                uncheckedThumbColor = textGray,
                                uncheckedTrackColor = disabledGray,
                                uncheckedBorderColor = Color.Transparent,
                            ),
                        )
                    }
                }
                if (onSolidAdjustSheetChange != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(
                                value = isSolidAdjustSheet,
                                role = Role.Switch,
                                onValueChange = onSolidAdjustSheetChange,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            AppText(text = "抽屉实底", role = AppTextRole.bodyStrong)
                            Spacer(modifier = Modifier.height(2.dp))
                            AppText(
                                text = "关闭后切回毛玻璃，重启 App 也保留选择",
                                role = AppTextRole.caption,
                                color = textTertiary,
                            )
                        }
                        Switch(
                            checked = isSolidAdjustSheet,
                            onCheckedChange = null,
                            colors = SwitchDefaults.colors(
                                // 与上面的激活开关同一套：滑块用页面底色，夜间不靠纯白
                                checkedThumbColor = darkBg,
                                checkedTrackColor = accentBlue,
                                uncheckedThumbColor = textGray,
                                uncheckedTrackColor = disabledGray,
                                uncheckedBorderColor = Color.Transparent,
                            ),
                        )
                    }
                }
            }
        }

        // 备案号：「我的」页是全 App 唯一的展示位置（协议与字体许可在上面的「关于」分组）。
        IcpFooter()
    }

    QuoteTransferDialog(
        show = showQuoteTransferDialog,
        onDismiss = { showQuoteTransferDialog = false },
        onImport = {
            showQuoteTransferDialog = false
            onImportQuotes()
        },
        onExport = {
            showQuoteTransferDialog = false
            onExportQuotes()
        },
    )
}

/**
 * 只在本机把崩溃文本交给系统分享面板，由用户自己决定发给谁。
 * 不上传、不写外部存储、不申请额外权限——这也是隐私政策里的承诺。
 */
private fun shareCrashReport(context: Context) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "句阁 崩溃诊断信息")
        putExtra(Intent.EXTRA_TEXT, CrashReporter.buildReport(context))
    }
    val chooser = Intent.createChooser(send, "导出诊断信息")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    // 某些定制系统没有可处理 ACTION_SEND 的组件，不能让页面崩掉
    runCatching { context.startActivity(chooser) }
}

/**
 * 主题三档选择器：系统 / 浅色 / 深色。
 *
 * 视觉沿用 App 里已有的分段控件语言——[panelTrack] 凹槽 + 浮起的白色滑块，
 * 但尺寸按「我的」页的一行收紧（视觉 36dp、外层 48dp 触控热区），右对齐在「主题」标签之后。
 * 滑块用 [surfaceRaised] 而不是 cardBg：夜间卡片本身就是深灰，只有再亮一档才浮得起来。
 */
@Composable
private fun ThemeModeSelector(
    selected: ThemeMode,
    onSelect: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options = listOf(
        ThemeMode.SYSTEM to "系统",
        ThemeMode.LIGHT to "浅色",
        ThemeMode.DARK to "深色",
    )
    val trackShape = AppShape.track
    val sliderShape = AppShape.slider

    BoxWithConstraints(
        modifier = modifier
            .height(48.dp)
            .selectableGroup()
            // 主题三档是横向分段控件：落在它上面的拖动归控件，不能让页面级右滑返回
            // 把「我的」退回「个性定制」（用户点/拖三档时页面被带走）
            .swipeBackControlExclusive(),
    ) {
        val segmentWidth = maxWidth / options.size
        val sliderOffset by animateFloatAsState(
            targetValue = options.indexOfFirst { it.first == selected }
                .coerceAtLeast(0) * segmentWidth.value,
            animationSpec = AppMotion.standard(),
            label = "themeModeSliderOffset",
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .align(Alignment.Center)
                .background(panelTrack, trackShape)
        )
        Box(
            modifier = Modifier
                .offset(x = sliderOffset.dp, y = 9.dp)
                .width(segmentWidth)
                .height(30.dp)
                .padding(horizontal = 2.dp)
                .shadow(
                    elevation = AppShadows.control,
                    shape = sliderShape,
                    clip = false,
                    ambientColor = AppShadows.ambientShadow,
                    spotColor = AppShadows.spotShadow,
                )
                .background(surfaceRaised, sliderShape)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            options.forEach { (mode, label) ->
                val isSelected = mode == selected
                val labelColor by animateColorAsState(
                    targetValue = if (isSelected) textPrimary else textSecondary,
                    animationSpec = AppMotion.color,
                    label = "themeModeLabel",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .selectable(
                            selected = isSelected,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.RadioButton,
                            onClick = { onSelect(mode) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    AppText(
                        text = label,
                        role = AppTextRole.chip,
                        color = labelColor,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * 应用内字号三档：小 / 标准 / 大号。
 *
 * 与主题选择器同一套分段控件语言，只有标签变短；同样独占横向拖动，
 * 避免调字号时被页面级右滑返回带走。
 */
@Composable
private fun FontSizeSelector(
    selected: AppFontSize,
    onSelect: (AppFontSize) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options = listOf(
        AppFontSize.SMALL to "小",
        AppFontSize.STANDARD to "标准",
        AppFontSize.LARGE to "大号",
    )
    val trackShape = AppShape.track
    val sliderShape = AppShape.slider

    BoxWithConstraints(
        modifier = modifier
            .height(48.dp)
            .selectableGroup()
            .swipeBackControlExclusive(),
    ) {
        val segmentWidth = maxWidth / options.size
        val sliderOffset by animateFloatAsState(
            targetValue = options.indexOfFirst { it.first == selected }
                .coerceAtLeast(0) * segmentWidth.value,
            animationSpec = AppMotion.standard(),
            label = "fontSizeSliderOffset",
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .align(Alignment.Center)
                .background(panelTrack, trackShape)
        )
        Box(
            modifier = Modifier
                .offset(x = sliderOffset.dp, y = 9.dp)
                .width(segmentWidth)
                .height(30.dp)
                .padding(horizontal = 2.dp)
                .shadow(
                    elevation = AppShadows.control,
                    shape = sliderShape,
                    clip = false,
                    ambientColor = AppShadows.ambientShadow,
                    spotColor = AppShadows.spotShadow,
                )
                .background(surfaceRaised, sliderShape)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            options.forEach { (size, label) ->
                val isSelected = size == selected
                val labelColor by animateColorAsState(
                    targetValue = if (isSelected) textPrimary else textSecondary,
                    animationSpec = AppMotion.color,
                    label = "fontSizeLabel",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .selectable(
                            selected = isSelected,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.RadioButton,
                            onClick = { onSelect(size) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    AppText(
                        text = label,
                        role = AppTextRole.chip,
                        color = labelColor,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** 导入、导出共用一个入口，具体操作在弹窗里二选一。 */
@Composable
private fun QuoteTransferRow(
    isExporting: Boolean,
    isImporting: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val busy = isExporting || isImporting
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                enabled = !busy,
                role = Role.Button,
                onClickLabel = "打开金句导入或导出选项",
                onClick = onClick,
            )
            .bouncyPress(interaction, enabled = !busy)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            AppText(
                text = when {
                    isExporting -> "正在导出…"
                    isImporting -> "正在导入…"
                    else -> "金句导入/导出"
                },
                role = AppTextRole.bodyStrong,
                color = if (busy) textTertiary else textPrimary,
            )
            AppText(
                text = "Markdown / 文本文件",
                role = AppTextRole.caption,
                color = textTertiary,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        AppIcon(
            res = AppIcons.chevronRight,
            contentDescription = null,
            tint = if (busy) textTertiary else accentBlue,
            size = 18.dp,
        )
    }
}

@Composable
private fun QuoteTransferDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    onImport: () -> Unit,
    onExport: () -> Unit,
) {
    AppDialog(
        visible = show,
        onDismissRequest = onDismiss,
    ) {
        AppDialogSurface {
            AppDialogHeader(
                title = "金句导入 / 导出",
                onClose = onDismiss,
            )
            AppText(
                text = "请选择要执行的操作",
                role = AppTextRole.bodySecondary,
            )
            QuoteTransferOption(
                glyph = "↓",
                title = "导入金句",
                description = "从 Markdown 或文本文件导入，重复项自动跳过",
                onClick = onImport,
            )
            QuoteTransferOption(
                glyph = "↑",
                title = "导出金句",
                description = "将全部金句导出为 Markdown 文件",
                onClick = onExport,
            )
        }
    }
}

@Composable
private fun QuoteTransferOption(
    glyph: String,
    title: String,
    description: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(AppShape.track)
            .background(surfaceSubtle)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                role = Role.Button,
                onClickLabel = title,
                onClick = onClick,
            )
            .bouncyPress(interaction)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(AppShape.button)
                .background(panelTrack),
            contentAlignment = Alignment.Center,
        ) {
            AppText(
                text = glyph,
                role = AppTextRole.bodyStrong,
                color = accentBlue,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            AppText(text = title, role = AppTextRole.bodyStrong)
            AppText(
                text = description,
                role = AppTextRole.caption,
                color = textSecondary,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        AppIcon(
            res = AppIcons.chevronRight,
            contentDescription = null,
            tint = accentBlue,
            size = 18.dp,
        )
    }
}

@Composable
private fun MembershipCard(
    isActivated: Boolean,
    activationRecord: TrialManager.ActivationRecord?,
    isRecovering: Boolean,
    onActivate: () -> Unit,
    onRecover: () -> Unit,
    onOpenRedeem: (() -> Unit)?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.controlGap)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    // 琥珀实心只留给支付按钮，徽标改描边——同页不再两次抢注意力
                    .border(1.5.dp, premiumGoldDeep, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                AppIcon(
                    res = AppIcons.crown,
                    contentDescription = null,
                    tint = premiumGoldDeep,
                    size = 22.dp,
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                AppText(
                    text = if (isActivated) "PRO 永久会员" else "免费版",
                    role = AppTextRole.sectionTitleInk,
                )
                Spacer(modifier = Modifier.height(2.dp))
                AppText(
                    text = if (isActivated) "全部风格与自定义背景图已解锁" else "升级后解锁全部内置风格",
                    role = AppTextRole.caption,
                    color = textTertiary,
                )
            }
            AppText(
                text = if (isActivated) "已激活" else "待激活",
                role = AppTextRole.label,
                color = if (isActivated) successGreen else textTertiary,
            )
        }

        if (isActivated) {
            Spacer(modifier = Modifier.height(2.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(borderBlue)
            )
            MineInfoRow(
                label = "购买时间",
                value = activationRecord?.let { formatActivationTime(it.activatedAt) }
                    ?: "更早版本激活，未记录",
            )
            MineInfoRow(
                label = "激活方式",
                value = activationRecord?.payMethod ?: "未记录",
            )
            MineInfoRow(label = "有效期", value = "永久，无订阅费用")

            // 导出读的是本机金句，不依赖 PRO：入口统一放在上方的外观分组里。
            // 方案 B：找回是付费用户的关键路径，改成文字按钮——实心按钮只留给支付。
            AppTextButton(
                text = if (isRecovering) "正在核验…" else "已购买过？用支付宝找回",
                onClick = onRecover,
                enabled = !isRecovering,
                color = accentBlue,
            )
        } else {
            AppText(
                text = "一次性买断，永久有效；权益绑定付款时使用的支付宝账号。",
                role = AppTextRole.micro,
                color = textTertiary,
            )
            // 权益与付款说明从支付弹窗搬进卡片（2026-12 用户要求）：点卡片上的支付按钮
            // 直接拉起支付宝，不再先弹一个内容重复的付费墙。付费墙仍保留给
            // 「选中会员风格」和浏览器回跳等入口。
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                listOf(
                    "解锁全部内置卡片风格，后续新增免费更新",
                    "自定义背景图（本地照片）无限制使用",
                    "多组件独立配置，一次激活永久保留",
                ).forEach { benefit ->
                    AppText(
                        text = "✓ $benefit",
                        role = AppTextRole.bodySecondary,
                    )
                }
            }
            AppText(
                text = "点「支付宝支付」将打开浏览器付款，付完自动回到句阁激活；" +
                    "若浏览器询问「是否打开句阁」，请点允许。",
                role = AppTextRole.micro,
                color = textTertiary,
            )
            AppPrimaryButton(
                text = "支付宝支付 ${ProProduct.PRICE_TEXT}",
                onClick = onActivate,
                modifier = Modifier.fillMaxWidth(),
                // 方案 B：琥珀只在付费场景出现一次，白字 5.0:1
                containerColor = premiumGold,
                contentColor = premiumGoldInk,
                textStyle = AppType.button,
            )
            // 找回与兑换是同一组次级动作：两者间距按用户定档再减半（12dp → 3dp）
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.controlGap / 4)) {
                // 找回不做实心底：浅底 + 蓝字看起来比主按钮还像禁用态，文字按钮更明确
                MembershipTextAction(
                    text = if (isRecovering) "正在核验…" else "已购买过？用支付宝找回",
                    onClick = onRecover,
                    enabled = !isRecovering,
                )
                if (onOpenRedeem != null) {
                    MembershipTextAction(
                        text = "已有激活码？去激活",
                        onClick = onOpenRedeem,
                    )
                }
            }
        }
    }
}

/**
 * 会员卡里的次级文字动作。
 *
 * 不用 Material `TextButton`：它为了 48dp 触控热区会在文字上下各留约 14dp，
 * 两行并排时视觉空隙远大于调用方设置的 3dp 行距。这里用同一套 `AppType.link`
 * 绘制，显式只留 6dp 上下内边距，让两条动作看起来是一组而不是两段。
 */
@Composable
private fun MembershipTextAction(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    Text(
        text = text,
        style = AppType.link,
        color = if (enabled) accentBlue else textTertiary,
        modifier = Modifier
            .clip(AppShape.chip)
            // 视觉上仍是 32dp 高的一行文字，但命中区补到 Material 的 48dp：
            // 这两条是付费用户“付了钱但没生效”时唯一能点的自助入口，不能靠运气。
            .minimumInteractiveComponentSize()
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
                onClickLabel = text,
                onClick = onClick,
            )
            .bouncyPress(interaction, enabled = enabled)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
private fun MineInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppText(
            text = label,
            role = AppTextRole.bodySecondary,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(12.dp))
        AppText(text = value, role = AppTextRole.bodyStrong)
    }
}
