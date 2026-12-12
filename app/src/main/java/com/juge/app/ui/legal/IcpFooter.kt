package com.juge.app.ui.legal

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.juge.app.data.LegalDocs
import com.juge.app.ui.AppText
import com.juge.app.ui.bouncyPress
import com.juge.app.ui.theme.AppTextRole

/**
 * 「我的」页底部的 App 备案号。
 *
 * 工信部《关于开展移动互联网应用程序备案工作的通知》（工信部信管〔2023〕105 号）
 * 要求 App 在显著位置标明备案编号，并链接备案查询系统。2026-12 用户要求把
 * 用户协议、隐私政策、字体许可与备案号集中到「我的」页，其他页面不再重复展示：
 * 协议与许可在「关于」分组，备案号放在页面最底部。
 *
 * 点链接时不能出现矩形阴影层：`clickable` 的默认水波纹会铺满整块内边距，
 * 在页脚这种没有底板的位置看起来像凭空多了一块灰底。这里用无波纹点击，
 * 按压反馈只由 [bouncyPress] 的轻微缩放承担。
 */
@Composable
fun IcpFooter(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .testTag("icp_footer"),
        contentAlignment = Alignment.Center,
    ) {
        AppText(
            text = LegalDocs.ICP_LICENSE,
            role = AppTextRole.captionSecondary,
            modifier = Modifier
                .bouncyPress(interaction)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(LegalDocs.ICP_QUERY_URL))
                            )
                        }
                    },
                )
                // 小字行高撑到 48dp 触控热区。
                .padding(vertical = 16.dp),
        )
    }
}
