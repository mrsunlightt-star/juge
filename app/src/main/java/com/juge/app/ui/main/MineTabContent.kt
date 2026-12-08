package com.juge.app.ui.main

import android.content.Context
import android.content.Intent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.juge.app.data.CrashReporter
import com.juge.app.BuildConfig
import com.juge.app.data.ThemeMode
import com.juge.app.data.TrialManager
import com.juge.app.pay.ProProduct
import com.juge.app.ui.AppFormGroup
import com.juge.app.ui.AppFormRow
import com.juge.app.ui.AppPrimaryButton
import com.juge.app.ui.AppSecondaryButton
import com.juge.app.ui.AppSectionCard
import com.juge.app.ui.AppSectionGroup
import com.juge.app.ui.AppIcon
import com.juge.app.ui.AppIcons
import com.juge.app.ui.AppText
import com.juge.app.ui.AppTextButton
import com.juge.app.ui.theme.AppSpacing
import com.juge.app.ui.theme.AppMotion
import com.juge.app.ui.theme.AppShadows
import com.juge.app.ui.theme.AppTextRole
import com.juge.app.ui.theme.AppType
import com.juge.app.ui.theme.accentBlue
import com.juge.app.ui.theme.borderBlue
import com.juge.app.ui.theme.disabledGray
import com.juge.app.ui.theme.premiumGold
import com.juge.app.ui.theme.premiumGoldDeep
import com.juge.app.ui.theme.premiumGoldInk
import com.juge.app.ui.theme.panelTrack
import com.juge.app.ui.theme.successGreen
import com.juge.app.ui.theme.surfaceRaised
import com.juge.app.ui.theme.textPrimary
import com.juge.app.ui.theme.textSecondary
import com.juge.app.ui.theme.textTertiary
import com.juge.app.ui.swipeBackChrome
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
    onThemeModeChange: (ThemeMode) -> Unit,
    onActivate: () -> Unit,
    onRecover: () -> Unit,
    onExportQuotes: () -> Unit,
    onOpenDoc: (String) -> Unit,
    modifier: Modifier = Modifier,
    onDebugToggle: ((Boolean) -> Unit)? = null,
    /** 页面级右滑返回：与另外两页同一条手势口径 */
    onSwipeBack: (() -> Unit)? = null,
) {
    val context = LocalContext.current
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
            .padding(top = 4.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.sectionGap),
    ) {
        AppSectionGroup(title = "会员") {
            MembershipCard(
                isActivated = isActivated,
                activationRecord = activationRecord,
                isRecovering = isRecovering,
                isExportingQuotes = isExportingQuotes,
                onActivate = onActivate,
                onRecover = onRecover,
                onExportQuotes = onExportQuotes,
            )
        }

        AppSectionGroup(title = "外观") {
            AppSectionCard {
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
            }
        }

        AppSectionGroup(title = "关于") {
            AppFormGroup {
                AppFormRow(label = "用户协议", onClick = { onOpenDoc("user") })
                AppFormRow(label = "隐私政策", onClick = { onOpenDoc("privacy") })
                AppFormRow(label = "字体许可", onClick = { onOpenDoc("license") })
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
                AppSectionCard {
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
        }

        if (onDebugToggle != null) {
            AppSectionGroup(title = "开发") {
                AppSectionCard {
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
                                checkedThumbColor = Color.White,
                                checkedTrackColor = successGreen,
                                uncheckedThumbColor = Color.White,
                                uncheckedTrackColor = disabledGray,
                                uncheckedBorderColor = Color.Transparent,
                            ),
                        )
                    }
                }
            }
        }
    }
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
    val trackShape = RoundedCornerShape(12.dp)
    val sliderShape = RoundedCornerShape(9.dp)

    BoxWithConstraints(
        modifier = modifier
            .height(48.dp)
            .selectableGroup(),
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

@Composable
private fun MembershipCard(
    isActivated: Boolean,
    activationRecord: TrialManager.ActivationRecord?,
    isRecovering: Boolean,
    isExportingQuotes: Boolean,
    onActivate: () -> Unit,
    onRecover: () -> Unit,
    onExportQuotes: () -> Unit,
) {
    AppSectionCard {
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

            AppSecondaryButton(
                text = if (isExportingQuotes) "正在导出…" else "导出全部金句 (.md)",
                onClick = onExportQuotes,
                modifier = Modifier.fillMaxWidth(),
                enabled = !isExportingQuotes,
                contentColor = accentBlue,
            )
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
            AppPrimaryButton(
                text = "支付宝支付 ${ProProduct.PRICE_TEXT}",
                onClick = onActivate,
                modifier = Modifier.fillMaxWidth(),
                // 方案 B：琥珀只在付费场景出现一次，白字 5.0:1
                containerColor = premiumGold,
                contentColor = premiumGoldInk,
                textStyle = AppType.button,
            )
            // 找回不做实心底：浅底 + 蓝字看起来比主按钮还像禁用态，文字按钮更明确
            AppTextButton(
                text = if (isRecovering) "正在核验…" else "已购买过？用支付宝找回",
                onClick = onRecover,
                enabled = !isRecovering,
                color = accentBlue,
            )
        }
    }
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
