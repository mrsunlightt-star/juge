package com.juge.app.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties
import com.juge.app.data.WidgetStyle
import com.juge.app.ui.AppDialog
import com.juge.app.ui.AppDialogSurface
import com.juge.app.ui.AppText
import com.juge.app.ui.AppDialogTitle
import com.juge.app.ui.AppTextButton
import com.juge.app.ui.theme.AppTextRole
import com.juge.app.ui.theme.accentBlue

/**
 * 桌面组件的当前尺寸与「这款风格是按哪个尺寸画的」对不上时给出的提示。
 *
 * [current] / [target] 都是网格写法（"4×3" / "4×4"），[styleName] 是**风格名**
 * （「天气盒子」而不是形状名「图文明信片」），[grow] 表示需要把组件拉**高**还是收**矮**。
 */
internal data class WidgetSizeHint(
    val current: String,
    val target: String,
    val styleName: String,
    /** true = 目标行数更多（要把组件拉高）；false = 目标行数更少（要把组件收矮） */
    val grow: Boolean,
) {

    /** 目标尺寸的网格高度（行数），文案里用「N 行高」把抽象的比例说成人能照做的动作 */
    val targetRows: Int get() = target.substringAfter('×', "").toIntOrNull() ?: 0
}

/**
 * 只在「组件实际行数 != 这款风格声明的行数」时返回提示；改文字/颜色等细节不会触发。
 *
 * 目标尺寸**一律从 [WidgetStyle.bestDisplaySize] 现算**（4×4 款 → 4 行、4×2 款 → 2 行），
 * 和 App 内预览用的是同一个来源（见 `PreviewMetrics.previewHeightForStyle`），
 * 不在文案里写死 4/2：新增一款 4×3 的风格时这里会自动跟着走。
 *
 * [actualSize] 是 [com.juge.app.ReminderWidgetProvider.getWidgetSizeString] 的 "4*2" 格式。
 */
internal fun widgetSizeHintFor(style: WidgetStyle, actualSize: String): WidgetSizeHint? {
    val actualRows = actualSize.substringAfter('*', "").toIntOrNull() ?: return null
    val declared = style.bestDisplaySize
    val targetRows = gridRows(declared.heightDp)
    if (actualRows == targetRows) return null
    return WidgetSizeHint(
        current = actualSize.replace('*', '×'),
        target = "${gridColumns(declared.widthDp)}×$targetRows",
        styleName = WidgetStyle.presetDisplayName(style),
        grow = targetRows > actualRows,
    )
}

/**
 * 提示正文。抽成纯函数是为了让它能被单测逐字钉住：
 * 文案必须随**风格**（名字、目标尺寸、拉高还是收矮）而变化，
 * 不能像以前那样所有风格共用同一句、只在数字上换个位置。
 */
internal fun widgetSizeHintText(hint: WidgetSizeHint): String {
    val action = if (hint.grow) {
        "把它往下拉高到 ${hint.target}（${hint.targetRows} 行高）"
    } else {
        "把它往上收窄到 ${hint.target}（${hint.targetRows} 行高）"
    }
    val reason = if (hint.grow) {
        "这款风格的画面是按 ${hint.target} 排的，再矮下去会把正文挤掉。"
    } else {
        "这款风格的画面是按 ${hint.target} 排的，撑得更大会在卡片里留出一块空档。"
    }
    return "当前桌面组件是 ${hint.current}。「${hint.styleName}」${reason}\n\n" +
        "你可以在桌面长按组件，直接拖动边缘${action}，不需要删除后重新添加。"
}

// 与 PreviewMetrics.spanYForHeightDp / WidgetDisplaySize 的取值同一套换算（每格 70dp，头 30dp）。
// 不复用 spanYForHeightDp 是因为它把结果夹在 2..4（那是「高度」的合法范围），
// 宽度方向用同一个夹取会算错。
private fun gridRows(heightDp: Int): Int = ((heightDp + 30) / 70).coerceAtLeast(1)

private fun gridColumns(widthDp: Int): Int = ((widthDp + 30) / 70).coerceAtLeast(1)

@Composable
internal fun WidgetSizeHintDialog(show: Boolean, hint: WidgetSizeHint?, onDismiss: () -> Unit) {
    // 调用方 dismiss 即置 null；退出动画还在播，留住最后一次非空的值继续渲染
    var lastHint by remember { mutableStateOf(hint) }
    if (hint != null) lastHint = hint
    val bound = lastHint ?: return
    AppDialog(
        visible = show,
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AppDialogSurface {
            // 标题带上目标尺寸：连点几个风格时，光看标题也能分清这次要调整到哪一档
            AppDialogTitle("建议把组件调整到 ${bound.target}")
            AppText(
                text = widgetSizeHintText(bound),
                role = AppTextRole.bodySecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                AppTextButton(text = "知道了", onClick = onDismiss, color = accentBlue)
            }
        }
    }
}
