package com.juge.app.ui.main

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.annotation.DrawableRes
import com.juge.app.ui.AppIcon
import com.juge.app.ui.bouncyPress
import com.juge.app.ui.theme.AppMotion
import com.juge.app.ui.theme.accentBlue
import com.juge.app.ui.theme.cardBg

/**
 * 抽屉内的小圆形图标按钮（36dp 视觉 + 48dp 热区）。
 *
 * 现状顶栏上的刷新 / 日夜两颗按钮已经移到这里（2026-12 产品决定：顶栏整行让给预览，
 * 插画从状态栏直接开始）。之所以不做成纯图标：抽屉里没有插画做对比，
 * 需要一层极浅的底色把它和分段页签的白轨道分开。
 *
 * 视觉尺寸 36dp 与标题、页签的节奏一致；热区仍是 48dp（Material 最小触控尺寸），
 * 由外层 Box 承担，不靠阴影/描边伪装。
 */
@Composable
internal fun SheetGlyphButton(
    @DrawableRes icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = accentBlue,
    /** 小圆钮底色：默认纯白（2026-12 用户定档：控件底一律白） */
    containerColor: Color = cardBg,
    /** 覆盖在图标上的额外绘制（如刷新中的转圈）；不影响图标本身的语义节点 */
    overlay: (@Composable () -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val bg by animateColorAsState(
        targetValue = if (enabled) containerColor else cardBg.copy(alpha = 0.6f),
        animationSpec = AppMotion.color,
        label = "sheetGlyphBg",
    )
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClickLabel = contentDescription,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .bouncyPress(interaction, enabled = enabled)
                .clip(CircleShape)
                .background(bg),
            contentAlignment = Alignment.Center,
        ) {
            // 图标始终保留：无障碍标签与像素断言都落在它身上；
            // 刷新中的转圈作为覆盖层叠上来，而不是替换图标。
            AppIcon(
                res = icon,
                contentDescription = contentDescription,
                tint = if (enabled) tint else tint.copy(alpha = 0.38f),
                size = 18.dp,
            )
            overlay?.invoke()
        }
    }
}
