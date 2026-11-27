package com.juge.app.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.juge.app.pay.ProPurchase
import com.juge.app.ui.AppDialog
import com.juge.app.ui.AppText
import com.juge.app.ui.AppDialogSurface
import com.juge.app.ui.AppPrimaryButton
import com.juge.app.ui.AppTextButton
import com.juge.app.ui.theme.AppTextRole
import com.juge.app.ui.theme.AppSpacing
import com.juge.app.ui.theme.accentBlue
import com.juge.app.ui.theme.premiumGoldDeep
import com.juge.app.ui.theme.textTertiary

@Composable
fun ProActivationDialog(
    show: Boolean,
    isActivated: Boolean,
    isPaying: Boolean,
    isRecovering: Boolean,
    onActivate: () -> Unit,
    onRecover: () -> Unit,
    onDismiss: () -> Unit,
    /**
     * 「已有激活码？」—— 官网网页购买后回 App 激活的入口。
     *
     * 为什么非要留这个入口：App 内直付被支付宝商户资质卡住（要求 App 已上架，
     * 而上架要求软著，审查 60 日）。这段时间用户唯一的购买路径是官网，
     * 拿到的是一串激活码；没有这个入口，那些码就无处可用。
     */
    onOpenRedeem: () -> Unit = {}
) {
    AppDialog(
        visible = show,
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AppDialogSurface {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.WorkspacePremium,
                    contentDescription = null,
                    tint = premiumGoldDeep,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                AppText(
                    text = "PRO 会员",
                    role = AppTextRole.hero
                )
            }
            AppText(
                text = "${ProPurchase.PRICE_TEXT} 一次性买断 · 永久有效",
                role = AppTextRole.bodyStrongAccent
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    "解锁全部内置卡片风格，后续新增免费更新",
                    "自定义背景图（本地照片）无限制使用",
                    "多组件独立配置，一次激活永久保留",
                    "导出全部金句为 Markdown 文件"
                ).forEach { benefit ->
                    AppText(
                        text = "✓ $benefit",
                        role = AppTextRole.bodySecondary
                    )
                }
            }

            if (isActivated) {
                AppText(
                    text = "✨ 您已是 PRO 会员，感谢支持！",
                    role = AppTextRole.bodyStrongAccent
                )
                AppPrimaryButton(
                    text = "好的",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                AppText(
                    // 过渡期用手机网站支付：会跳到浏览器里的支付宝收银台，
                    // 付完自动回到 App 激活。如实告知，避免用户以为点错了。
                    text = "点击下方按钮，将打开浏览器用支付宝完成付款，付完自动回到句阁激活。",
                    role = AppTextRole.micro
                )
                AppPrimaryButton(
                    text = if (isPaying) "支付确认中…" else "支付宝支付 ${ProPurchase.PRICE_TEXT}",
                    onClick = onActivate,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isPaying,
                    loading = isPaying
                )
                AppText(
                    text = "付款成功后自动激活，无需手动操作；若浏览器询问「是否打开句阁」，请点允许。",
                    role = AppTextRole.micro
                )
                AppTextButton(
                    text = "暂不需要",
                    onClick = onDismiss,
                    enabled = !isPaying,
                    color = textTertiary
                )
            }

            // 换过手机的人不该再买一次。走支付宝授权核验「当初是不是这个账号付的钱」，
            // 不需要注册、不需要密码，也不要求本机处于登录态（本来就没有登录态）。
            // 已是会员时不再展示——此时点它只会换来一句「没查到购买记录」，纯属添堵。
            if (!isActivated) {
                AppTextButton(
                    text = if (isRecovering) "正在核验…" else "已购买过？用支付宝找回",
                    onClick = onRecover,
                    enabled = !isPaying && !isRecovering,
                    color = accentBlue
                )

                // 网页购买后回 App 激活。放在「找回」下方：
                // 两者都是「已经付过钱但当前没激活」的情形，位置相邻最自然。
                AppTextButton(
                    text = "已有激活码？手动激活",
                    onClick = onOpenRedeem,
                    enabled = !isPaying && !isRecovering,
                    color = accentBlue
                )
            }
        }
    }
}
