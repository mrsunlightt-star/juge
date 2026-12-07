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
import androidx.compose.ui.window.DialogProperties
import com.juge.app.pay.ProProduct
import com.juge.app.ui.AppDialog
import com.juge.app.ui.AppDialogSurface
import com.juge.app.ui.AppPrimaryButton
import com.juge.app.ui.AppText
import com.juge.app.ui.AppTextButton
import com.juge.app.ui.theme.AppTextRole
import com.juge.app.ui.theme.accentBlue
import com.juge.app.ui.theme.premiumGoldDeep
import com.juge.app.ui.theme.dangerRed
import com.juge.app.ui.theme.textTertiary

/**
 * 付费墙（PRO 激活弹窗）。
 *
 * ## 为什么「买」只有一个按钮，却给了两条补救入口
 *
 * 购买只能走手机网站支付：点主按钮 → 浏览器里的支付宝收银台 → 付完 → 支付宝回跳
 * 结果页 → 结果页自动唤回本 App 激活。这是**主路径**，用户全程看不到任何码。
 *
 * 但这条路径最后一步依赖浏览器肯不肯把自定义 scheme（`juge://activate`）交给本 App：
 * 国产 ROM 会弹「用哪个应用打开」、部分浏览器会直接拒绝未知协议、用户也可能在弹窗上
 * 点了取消。一旦这一步断掉，钱已经付了，用户却停在结果页上。
 *
 * 所以结果页把凭据**同时**排成两种形态（16 位激活码 / 完整凭证），本弹窗给出对应的
 * 两条自助入口，与服务端判据完全一致：
 *
 * | 入口 | 凭据 | 有效期 | 适用 |
 * |---|---|---|---|
 * | 自动回跳（无需操作） | 结果页 URL 上的一次性 token | 首次查看后 10 分钟 | 主路径 |
 * | 手动激活码 | 16 位码或 `v1.…` 完整凭证 | **7 天** | 回跳失败 / 付款后关掉了页面 |
 * | 支付宝找回 | 付款时的支付宝账号 | 长期 | 换机、重装 |
 *
 * 第二条之所以必须在**付费墙里**（而不是藏在设置页）：用户此刻正在「想买但没生效」的
 * 情境里，这是唯一会想到它的时刻。放在设置页等于没放。
 */
@Composable
fun ProActivationDialog(
    show: Boolean,
    isActivated: Boolean,
    isRecovering: Boolean,
    onActivate: () -> Unit,
    onRecover: () -> Unit,
    onDismiss: () -> Unit,
    /**
     * 「已有激活码？」—— 网页付款后回 App 激活的入口，也是自动回跳失败时的兜底。
     */
    onOpenRedeem: () -> Unit = {},
    /**
     * 找回/兑换失败的常驻提示。Toast 几秒后就没，刚付完钱的人往往正好错过；
     * 这里把带客服邮箱的说明留在付费墙里，直到用户下次操作。
     */
    notice: String? = null,
    /** 协议 / 隐私 / 客服入口：付费墙是用户最可能想确认条款的地方 */
    onOpenLegal: ((String) -> Unit)? = null,
) {
    AppDialog(
        visible = show,
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AppDialogSurface(scrollable = true) {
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
                text = "${ProProduct.PRICE_TEXT} 一次性买断 · 永久有效",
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
                if (notice != null) {
                    AppText(
                        text = notice,
                        role = AppTextRole.micro,
                        color = dangerRed,
                    )
                }
                AppText(
                    // 如实告知会跳出 App：否则用户会以为点错了，或以为本 App 在偷跳
                    text = "点击下方按钮，将打开浏览器用支付宝完成付款，付完自动回到句阁激活。",
                    role = AppTextRole.micro
                )
                AppPrimaryButton(
                    text = "支付宝支付 ${ProProduct.PRICE_TEXT}",
                    onClick = onActivate,
                    modifier = Modifier.fillMaxWidth()
                )
                AppText(
                    text = "付款成功后自动激活，无需手动操作；若浏览器询问「是否打开句阁」，请点允许。",
                    role = AppTextRole.micro
                )
                AppTextButton(
                    text = "暂不需要",
                    onClick = onDismiss,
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
                    enabled = !isRecovering,
                    color = accentBlue
                )

                // 自动回跳失败时的兜底入口。文案直接写出失败场景（「付完没自动回来」），
                // 因为用户此刻的疑问正是「我付了，为什么没生效」——
                // 只写「已有激活码」他不会意识到这与自己刚做的付款是同一件事。
                AppTextButton(
                    text = "付完没自动回来？用激活码激活",
                    onClick = onOpenRedeem,
                    enabled = !isRecovering,
                    color = accentBlue
                )
            }

            // 协议与客服：不用跳设置页，就地能看。客服邮箱直接走系统邮件应用。
            // 调用方没提供入口时不渲染这一行——不能出现点了没反应的按钮。
            if (onOpenLegal != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppTextButton(text = "用户协议", onClick = { onOpenLegal("user") }, color = textTertiary)
                    AppTextButton(text = "隐私政策", onClick = { onOpenLegal("privacy") }, color = textTertiary)
                    AppTextButton(text = "联系客服", onClick = { onOpenLegal("contact") }, color = textTertiary)
                }
            }
        }
    }
}
