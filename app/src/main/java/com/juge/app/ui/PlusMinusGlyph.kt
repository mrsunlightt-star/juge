package com.juge.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 加号 / 减号笔画：全 App 共用的自绘字形。
 *
 * 不用 Material 的 Add/Remove 图标：那两颗字形只占 24dp 画布的中间一半（约 14dp），
 * 落在 34dp 圆钮或方块里又细又小，长按连发时几乎看不清按的是哪一颗（用户反馈）。
 * 自定义笔画固定 2.6dp 粗、圆头端点，横竖臂各 13dp，视觉重量与数值文字同一档。
 *
 * 数值步进器与「字体颜色 / 背景颜色」的添加按钮都走这里，避免两处各画一套后再次跑偏。
 */
@Composable
internal fun PlusMinusGlyph(
    isPlus: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
    stroke: Dp = 2.6.dp,
    halfArm: Dp = 6.5.dp,
) {
    Canvas(modifier = modifier) {
        val strokePx = stroke.toPx()
        val half = halfArm.toPx()
        val center = Offset(size.width / 2f, size.height / 2f)
        // 半笔画内缩，粗线两端不会被画布裁成平口
        val arm = minOf(half, size.minDimension / 2f - strokePx / 2f)
        drawLine(
            color = color,
            start = Offset(center.x - arm, center.y),
            end = Offset(center.x + arm, center.y),
            strokeWidth = strokePx,
            cap = StrokeCap.Round,
        )
        if (isPlus) {
            drawLine(
                color = color,
                start = Offset(center.x, center.y - arm),
                end = Offset(center.x, center.y + arm),
                strokeWidth = strokePx,
                cap = StrokeCap.Round,
            )
        }
    }
}
