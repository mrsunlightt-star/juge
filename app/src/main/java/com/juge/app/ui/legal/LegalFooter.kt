package com.juge.app.ui.legal

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.juge.app.data.LegalDocs
import com.juge.app.ui.AppText
import com.juge.app.ui.bouncyPress
import com.juge.app.ui.theme.AppTextRole
import com.juge.app.ui.theme.TextRole

/**
 * 「跃然纸上」「个性定制」两页底部共用的协议、许可与备案页脚。
 * 备案号需在 App 内可见，点击跳转工信部备案查询系统。
 * 链接文字纵向补 16dp 内边距，把 18sp 的行高撑到 48dp 触控热区。
 *
 * 2026-12 用户反馈：点「用户协议 / 隐私政策」时会在文字周围出现一个矩形阴影层，
 * 而不是像点文字本身。那是 `clickable` 默认的 Material 水波纹铺在整块内边距上。
 * 这里统一改成无波纹点击，按压反馈只由 [bouncyPress] 的轻微缩放承担——视觉上
 * 不再出现任何矩形底板，手指落在哪段文字上都仍能点开。
 */
@Composable
fun LegalFooter(
    onOpenDoc: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            // 让回归测试能取到页脚整块底板（含上下内边距）的边界。
            // 必须放在 padding 之前：放在之后时语义节点只覆盖内部内容区，
            // 量出来会比真实占位小 40dp，测不出与浮动按钮的净间距。
            .testTag("legal_footer")
            .padding(top = 12.dp, bottom = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LegalLinkText(
                text = "《用户协议》",
                role = AppTextRole.link,
                onClick = { onOpenDoc("user") },
            )
            LegalLinkText(
                text = "《隐私政策》",
                role = AppTextRole.link,
                onClick = { onOpenDoc("privacy") },
            )
            LegalLinkText(
                text = "《字体许可》",
                role = AppTextRole.link,
                onClick = { onOpenDoc("license") },
            )
        }
        LegalLinkText(
            text = LegalDocs.ICP_LICENSE,
            role = AppTextRole.captionSecondary,
            onClick = {
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(LegalDocs.ICP_QUERY_URL))
                    )
                }
            },
        )
    }
}

/**
 * 页脚里的一枚文字链接：无水波纹、命中区含上下 16dp 内边距、按压缩放作为唯一回执。
 *
 * 不能直接用 [clickable] 的默认 indication：Material 水波纹会按整块命中区画出一层
 * 灰色矩形，在页脚这种没有底板的位置读起来就像凭空多出一块阴影。
 */
@Composable
private fun LegalLinkText(
    text: String,
    role: TextRole,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    AppText(
        text = text,
        role = role,
        modifier = Modifier
            .bouncyPress(interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = 16.dp)
    )
}
