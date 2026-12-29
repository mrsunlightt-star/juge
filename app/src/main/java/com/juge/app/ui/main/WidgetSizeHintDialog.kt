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
import com.juge.app.data.WidgetDisplaySize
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
 * [target] 是网格写法（"4×4"），[styleName] 是**风格名**（「天气盒子」而不是形状名
 * 「图文明信片」），[grow] 表示需要把组件拉**高**还是收**矮**。
 *
 * [currentAspect] 只说当前组件的宽高比，不反推成 "5×4" 这种网格写法：
 * 桌面一格占多少 dp 各厂商不同，反推会得出并不存在的列数（ColorOS 上 4×4 会被算成 5×4）。
 */
internal data class WidgetSizeHint(
    /** 桌面组件当前的宽高比（宽 / 高） */
    val currentAspect: Float,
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
 * 目标尺寸**一律从 [WidgetStyle.bestDisplaySize] 现算**（4×4 款 → 4 行、4×3 款 → 3 行、
 * 4×2 款 → 2 行），和 App 内预览用的是同一个来源（见 `PreviewMetrics.previewHeightForStyle`），
 * 不在文案里写死 4/2。4×2 风格允许用户把桌面组件拉高到 4×3，不弹提示。
 *
 * 判定按**宽高比**而不是把 dp 反推成网格数：不同桌面一格占多少 dp 并不统一
 * （实测 ColorOS 一格约 92×81dp，按「每格 70dp」会把 4×4 的组件算成 5×4），
 * 而组件自身的宽高比不受这套缩放影响，套用同一款风格时也本该是同一个比例。
 *
 * [actualWidthDp] / [actualHeightDp] 是桌面宿主上报的实时尺寸（dp）。
 */
internal fun widgetSizeHintFor(
    style: WidgetStyle,
    actualWidthDp: Int,
    actualHeightDp: Int,
): WidgetSizeHint? {
    if (actualWidthDp <= 0 || actualHeightDp <= 0) return null
    val declared = style.bestDisplaySize
    val actualAspect = aspectOf(actualWidthDp, actualHeightDp)
    val targetAspect = aspectOf(declared.widthDp, declared.heightDp)
    if (aspectsMatch(actualAspect, targetAspect, aspectToleranceFor(declared))) return null
    // 4×2 风格允许用户把现有组件拉高到 4×3（不改变它的推荐尺寸，也不弹尺寸提示）；
    // 4×3 用略紧的 15% 容差，避免把 ColorOS 的 4×4 实测比例 1.15:1 误认成 4×3。
    if (declared == WidgetDisplaySize.WIDE_4X2 &&
        aspectsMatch(
            actualAspect,
            aspectOf(WidgetDisplaySize.WIDE_4X3.widthDp, WidgetDisplaySize.WIDE_4X3.heightDp),
            FOUR_BY_THREE_TOLERANCE,
        )
    ) return null
    return WidgetSizeHint(
        currentAspect = actualAspect,
        target = declared.label,
        styleName = WidgetStyle.presetDisplayName(style),
        // 比例越大越扁：目标比例更小 = 目标更高，需要把组件拉高
        grow = targetAspect < actualAspect,
    )
}

/**
 * 宽高比是否与风格声明的一致。
 *
 * 不能用「逐格推算出完全相同的整数」来判定：桌面一格占多少 dp 各厂商不同，
 * ColorOS 上 4×4 组件实测 338×294dp（1.15:1），按 70dp 推算会得到 5×4。
 *
 * 20% 的相对容差足够吞掉各厂商的网格边距差异，又远小于 4×2（2.27:1）与
 * 4×4（1:1）之间的差距；4×3 使用更紧的 15% 容差，避免把 ColorOS 上
 * 4×4 的实测比例（1.15:1）误认成 4×3。
 */
private fun aspectsMatch(actual: Float, target: Float, tolerance: Float = ASPECT_TOLERANCE): Boolean =
    kotlin.math.abs(actual - target) / target <= tolerance

private const val ASPECT_TOLERANCE = 0.2f

private const val FOUR_BY_THREE_TOLERANCE = 0.15f

private fun aspectToleranceFor(size: WidgetDisplaySize): Float =
    if (size == WidgetDisplaySize.WIDE_4X3) FOUR_BY_THREE_TOLERANCE else ASPECT_TOLERANCE

private fun aspectOf(widthDp: Int, heightDp: Int): Float = widthDp.toFloat() / heightDp.coerceAtLeast(1)

/**
 * 提示正文。抽成纯函数是为了让它能被单测逐字钉住：
 * 文案必须随**风格**（名字、目标尺寸、拉高还是收矮）而变化，
 * 不能像以前那样所有风格共用同一句、只在数字上换个位置。
 */
internal fun widgetSizeHintText(hint: WidgetSizeHint): String {
    val action = if (hint.grow) {
        "向下拖动边缘，把组件高度拉高到 ${hint.target}（${hint.targetRows} 行高）"
    } else {
        "向上拖动边缘，把组件高度缩到 ${hint.target}（${hint.targetRows} 行高）"
    }
    val reason = if (hint.grow) {
        "这款风格的画面是按 ${hint.target} 排的，当前桌面组件比它扁，正文会被挤掉。"
    } else {
        "这款风格的画面是按 ${hint.target} 排的，当前桌面组件比它高，正文下方会留出一块空档。"
    }
    return "「${hint.styleName}」${reason}\n\n" +
        "你可以在桌面长按组件，${action}，不需要删除后重新添加。"
}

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
