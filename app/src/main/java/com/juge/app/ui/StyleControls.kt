package com.juge.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.juge.app.ui.theme.AppMotion
import com.juge.app.ui.theme.AppShape
import com.juge.app.ui.theme.AppType
import com.juge.app.ui.theme.accentBlue
import com.juge.app.ui.theme.appFontWeight
import com.juge.app.ui.theme.chipTextInk
import com.juge.app.ui.theme.cardBg
import com.juge.app.ui.theme.selectBlue
import com.juge.app.ui.theme.surfaceSubtle

private val controlBlue: Color @Composable get() = selectBlue // 与主界面 selectBlue 同源

/**
 * 胶囊选项（加粗/倾斜/文字阴影/对齐方式，以及单选的金句字体）：
 * 未选中为浅灰胶囊 + 蓝框空心勾选框，选中变蓝底白字 + 白框对勾。
 * 纵向 16dp 内边距 + 14sp 文本让整颗胶囊达到 ~52dp，满足移动端最小触控目标。
 *
 * [showCheckBox] = false 时是**同尺寸、同配色的单选变体**：不画勾选框，只靠蓝底白字
 * 表达选中。金句字体的 4 个选项复用它，从而和「加粗 / 对齐方式」那两排选项视觉一致
 * （用户反馈字体选项比其它选项小一档）。
 *
 * 勾选框的 2dp 描边与滑块的 2dp 强调色外圈属于**状态表达**（勾没勾、可不可拖），
 * 不属于 2026-10 改版里要删掉的结构性分层描边，故保留。
 */
@Composable
fun CheckChip(
    checked: Boolean,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    showCheckBox: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val background by animateColorAsState(
        targetValue = if (checked) controlBlue else surfaceSubtle,
        animationSpec = AppMotion.color,
        label = "chipBackground"
    )
    val textColor by animateColorAsState(
        targetValue = if (checked) Color.White else chipTextInk,
        animationSpec = AppMotion.color,
        label = "chipText"
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) Color.White else accentBlue,
        animationSpec = AppMotion.color,
        label = "chipBorder"
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            // 缩放要在 clip/background 外层：否则只缩文字，胶囊底色不动
            .bouncyPress(interaction)
            .clip(AppShape.chip)
            .background(background)
            // 开关类胶囊（加粗 / 倾斜 / 阴影 / 对齐 / 字体）只靠底色表达状态，
            // TalkBack 读不出「已选中」；补上选中语义，读屏才会报「已选中 / 未选中」。
            // 带勾选框的是多选开关（复选框），不带的是互斥单选（字体），语义要分开。
            .semantics {
                role = if (showCheckBox) Role.Checkbox else Role.RadioButton
                this.selected = checked
            }
            .clickable(
                interactionSource = interaction,
                // 点按回执只由 bouncyPress 的缩放承担：水波纹会在按下的同一时刻
                // 再压暗一层，松手后缩放回弹又亮一次，读起来就是「变了两次色」。
                indication = null,
                onClick = {
                    onClick()
                }
            )
            .padding(horizontal = 12.dp, vertical = 16.dp)
    ) {
        if (showCheckBox) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(16.dp)
                    .clip(AppShape.check)
                    // 未选中用卡片底色而不是纯白：日间卡片是白，观感与原来一致；
                    // 夜里卡片是深灰，用 White 会画出一块与「选中时的白框」同色的实心方块，
                    // 看起来像已经勾上了。cardBg 恰好两个模式下都是「和卡面一样」。
                    .background(if (checked) Color.Transparent else cardBg)
                    .border(2.dp, borderColor, AppShape.check)
            ) {
                if (checked) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            label,
            style = AppType.chip.copy(
                // 覆写字重必须经过 appFontWeight（暗色模式整体 -40%），
                // 否则 AppType.chip 里 theme 算好的夜色字重会被这里的原始值盖掉。
                fontWeight = appFontWeight(if (checked) FontWeight.SemiBold else FontWeight.Medium)
            ),
            color = textColor,
            maxLines = 1
        )
    }
}
