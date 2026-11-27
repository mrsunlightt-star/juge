package com.juge.app.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.juge.app.ui.AppDialog
import com.juge.app.ui.AppDialogSurface
import com.juge.app.ui.AppPrimaryButton
import com.juge.app.ui.AppText
import com.juge.app.ui.AppTextButton
import com.juge.app.ui.AppTextField
import com.juge.app.ui.theme.AppTextRole
import com.juge.app.ui.theme.accentBlue
import com.juge.app.ui.theme.dangerRed
import com.juge.app.ui.theme.premiumGoldDeep
import com.juge.app.ui.theme.textTertiary

/**
 * 「已有激活码？」弹窗 —— 网页购买后回 App 激活的入口。
 *
 * ## 为什么必须有这个入口
 *
 * App 内直付（[ProPurchaseDialog]）在支付宝侧要求「App 已上架」作为商户材料，
 * 而上架要求软著证书（审查 60 日）。这段时间里 App 内付费墙点不出收银台，
 * 但用户可以从官网 `puretxt.cn/buy.html` 买 —— 买完拿到一串激活码，
 * 回 App 用本弹窗输入即可。没有这个入口，网页卖出去的码就无处可用。
 *
 * ## 交互上的两个刻意选择
 *
 * 1. **不做「粘贴」按钮**：`AppTextField` 本身就是原生的，长按可出现系统粘贴菜单；
 *    再放一个自绘粘贴按钮只会和系统交互打架，而输入法的剪贴板建议已经够用。
 * 2. **错误文案区分「格式错」与「码不对」**：前者是手误（重新复制即可），
 *    后者要联系客服。混成一句「激活失败」会让用户在两种完全不同的处境里
 *    做同一件没用的事。
 *
 * 状态由调用方持有（与 [ProActivationDialog] 一致的受控风格），本组件不持业务状态。
 */
@Composable
fun RedeemCodeDialog(
    show: Boolean,
    code: String,
    onCodeChange: (String) -> Unit,
    isSubmitting: Boolean,
    /** 已展示给用户的错误提示；null 表示无错误 */
    error: String?,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit
) {
    AppDialog(
        visible = show,
        onDismissRequest = { if (!isSubmitting) onDismiss() }
    ) {
        AppDialogSurface {
            androidx.compose.foundation.layout.Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.ConfirmationNumber,
                    contentDescription = null,
                    tint = premiumGoldDeep,
                    modifier = Modifier.size(24.dp)
                )
                androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
                AppText(text = "输入激活码", role = AppTextRole.hero)
            }

            AppText(
                text = "在官网购买后获得的 16 位激活码，形如 WCHX-CWTY-3CN4-HK6Y。\n也可以粘贴「完整凭证」（v1. 开头的一长串）。",
                role = AppTextRole.bodySecondary
            )

            AppTextField(
                value = code,
                onValueChange = onCodeChange,
                modifier = Modifier.fillMaxWidth(),
                enabled = !isSubmitting,
                label = "激活码",
                placeholder = "XXXX-XXXX-XXXX-XXXX",
                singleLine = true,
                isError = error != null,
                // 输入法默认小写，而码是大写 —— 自动大写省掉用户一次手动切换。
                // 服务端归一化也会处理大小写，这里只是让屏幕上与码的样子一致。
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    imeAction = ImeAction.Done
                )
            )

            if (error != null) {
                AppText(text = error, role = AppTextRole.micro, color = dangerRed)
            }

            AppPrimaryButton(
                text = if (isSubmitting) "正在激活…" else "激活",
                onClick = onSubmit,
                modifier = Modifier.fillMaxWidth(),
                // 空输入时禁用：让「点了没反应」变成「按钮是灰的」，语义更清楚
                enabled = !isSubmitting && code.isNotBlank(),
                loading = isSubmitting
            )

            AppTextButton(
                text = "稍后再说",
                onClick = onDismiss,
                enabled = !isSubmitting,
                color = textTertiary
            )

            AppText(
                text = "激活码一次有效，激活后与本机绑定；换机可用支付宝账号找回。",
                role = AppTextRole.micro
            )
        }
    }
}
