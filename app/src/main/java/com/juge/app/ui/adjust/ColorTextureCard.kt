package com.juge.app.ui.adjust

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.juge.app.data.WidgetStyle
import com.juge.app.ui.AddColorPresetButton
import com.juge.app.ui.AppSectionCard
import com.juge.app.ui.AppSectionHeader
import com.juge.app.ui.AppSectionLabel
import com.juge.app.ui.SaveOutcome
import com.juge.app.ui.theme.AppMotion
import com.juge.app.ui.theme.AppShape
import com.juge.app.ui.theme.AppSpacing
import com.juge.app.ui.theme.accentBlue
import com.juge.app.ui.theme.surfaceSubtle

/**
 * 色彩与质感艺术卡片：字体颜色 / 背景颜色预设。
 *
 * 预设的增删状态由调用方持有，这里只负责渲染与请求回调。
 */
@Composable
internal fun ColorTextureCard(
    selectedStyle: WidgetStyle,
    selectedContent: String,
    selectedWidgetId: Int,
    selectedReminderId: Long,
    fontColorPresets: List<Int>,
    backgroundColorPresets: List<Int>,
    onStyleStateChange: (WidgetStyle) -> Unit,
    onStyleChange: (Int, Long, String, WidgetStyle) -> SaveOutcome,
    onRequestAddFontColor: () -> Unit,
    onRequestAddBackgroundColor: () -> Unit,
    onRequestDeleteFontColor: (Int) -> Unit,
    onRequestDeleteBackgroundColor: (Int) -> Unit,
    onBackgroundColorBlocked: () -> Unit
) {
    AppSectionCard(modifier = Modifier.fillMaxWidth()) {
        AppSectionHeader(title = "色彩与质感艺术")

        // 4.1. 字体颜色设置
        AppSectionLabel("字体颜色")
        // 色板按行自动排列：一行放不下就换到下一行，新添加的颜色不会被裁在可视区外
        ColorPresetFlow(
            presets = fontColorPresets,
            selectedColor = selectedStyle.fontColor,
            onPick = { parsedColor ->
                val newStyle = selectedStyle.copy(fontColor = parsedColor)
                onStyleStateChange(newStyle)
                onStyleChange(selectedWidgetId, selectedReminderId, selectedContent, newStyle)
            },
            onLongClick = onRequestDeleteFontColor,
            onAdd = onRequestAddFontColor,
            addDescription = "添加字体颜色",
        )

        // 4.2. 卡片背景颜色设置
        // 主体四周透明且没有代码承托区的形状不支持背景色：控件常驻置灰，点击弹窗说明原因
        // 中华田园犬的中央窗口例外——背景色只作用于文本显示区，
        // 文案随之改称「文本显示区背景颜色」。
        // （与"外框圆角（此形状无需调整）"保持同一套处理方式）
        val canSetBackgroundColor = WidgetStyle.supportsBackgroundColor(selectedStyle.shape)
        val backgroundColorLabel = when {
            WidgetStyle.hasTextAreaBackground(selectedStyle.shape) -> "文本显示区背景颜色"
            canSetBackgroundColor -> "小组件背景颜色"
            else -> "小组件背景颜色（此形状无法设置）"
        }
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.alpha(if (canSetBackgroundColor) 1f else 0.45f),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
            ) {
                AppSectionLabel(backgroundColorLabel)

                // 预设背景色彩：与字体颜色同一套流式布局，颜色多了自动换行
                ColorPresetFlow(
                    presets = backgroundColorPresets,
                    selectedColor = selectedStyle.backgroundColor,
                    onPick = { colorInt ->
                        val newStyle = selectedStyle.copy(backgroundColor = colorInt)
                        onStyleStateChange(newStyle)
                        onStyleChange(selectedWidgetId, selectedReminderId, selectedContent, newStyle)
                    },
                    onLongClick = onRequestDeleteBackgroundColor,
                    onAdd = onRequestAddBackgroundColor,
                    addDescription = "添加背景颜色",
                )
            }
            if (!canSetBackgroundColor) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .combinedClickable(onClick = onBackgroundColorBlocked)
                )
            }
        }
    }
}

/**
 * 色板流式布局：色块自左向右排列，**一行放不下就换到下一行**（不横向滚动、不裁剪）。
 *
 * 这是色彩与质感模块的既定排布：内置 5 个色 + 用户自添加色，颜色多于一行时依次向下排，
 * 新添加的颜色永远可见。改动前这里是「单行 + horizontalScroll」，颜色一多就被裁在
 * 可视区外（既看不到、也很难滑到），用户反馈「添加的颜色不显示」即由此而来。
 *
 * 「+」不参与换行：它常驻卡片右缘、与第一行色块顶对齐（见 [AddColorPresetButtonFlushEnd]），
 * 因此字体颜色 / 背景颜色两行的「+」始终落在同一竖列，色块只占用左侧可用宽度。
 */
@Composable
private fun ColorPresetFlow(
    presets: List<Int>,
    selectedColor: Int,
    onPick: (Int) -> Unit,
    onLongClick: (Int) -> Unit,
    onAdd: () -> Unit,
    addDescription: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        // 与「+」之间留出 itemGap：色块热区（48dp）与「+」热区不贴边
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
        // 色板可能换行成多排：右缘的「+」钉在第一行，而不是整块垂直居中
        verticalAlignment = Alignment.Top
    ) {
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.Start
            // verticalArrangement 用默认的 Top + 0 间距：每格 48dp 热区自带 14dp 视觉留白，
            // 换行后的行距与行内色块间距一致
        ) {
            presets.forEach { color ->
                ColorSwatch(
                    color = color,
                    selected = selectedColor == color,
                    onClick = { onPick(color) },
                    onLongClick = { onLongClick(color) }
                )
            }
        }
        AddColorPresetButtonFlushEnd(onClick = onAdd, contentDescription = addDescription)
    }
}

/**
 * 行尾「+」添加按钮：固定在最右侧，与页面其它添加入口同一视觉列（两行 x 严格一致）。
 *
 * 可视 34dp 方块要贴齐卡片内容区右缘，但 [AddColorPresetButton] 的 48dp 热区里方块居中，
 * 方块右缘天然比热区内缩 (48 - 34) / 2 = 7dp；这里在右对齐 Box 里把按钮整体右移 7dp，
 * 方块右缘正好压在卡片内容右缘上。多出的 7dp 落在卡片 16dp 内边距内：不裁切、不越界，
 * 48×48dp 触控热区保持原样。
 */
@Composable
private fun AddColorPresetButtonFlushEnd(onClick: () -> Unit, contentDescription: String) {
    Box(
        modifier = Modifier.offset(x = 7.dp),
        contentAlignment = Alignment.CenterEnd
    ) {
        AddColorPresetButton(onClick = onClick, contentDescription = contentDescription)
    }
}

/**
 * 色板方块：未选中态只在「浅到会和白卡融在一起」的色上画 2dp [surfaceSubtle] 衬底，
 * 深色/中色不垫——衬底压在深色块外圈会被读成一圈阴影（用户反馈）。
 * 选中态 3dp accentBlue 是状态环（表达选中），内外都不再垫灰。
 */
@Composable
private fun ColorSwatch(
    color: Int,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val borderWidth by animateDpAsState(
        targetValue = if (selected || needsContrastBorder(color)) 3.dp else 0.dp,
        animationSpec = AppMotion.standard(),
        label = "swatchBorderWidth"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            selected -> accentBlue
            needsContrastBorder(color) -> surfaceSubtle
            else -> Color.Transparent
        },
        animationSpec = AppMotion.color,
        label = "swatchBorderColor"
    )
    // 视觉仍是 34dp 色块，外层 48dp 补足触控热区；相邻色块的热区不重叠
    Box(
        modifier = Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .clip(AppShape.swatch)
            // 色块本身只有颜色，TalkBack 读不出它是什么。给出十六进制值 + 选中态，
            // 读屏用户才能分辨「我现在选的是哪一个」。
            .semantics {
                contentDescription = "颜色 #%06X".format(0xFFFFFF and color)
                role = Role.RadioButton
                this.selected = selected
            }
            .combinedClickable(
                onClick = {
                    onClick()
                },
                onLongClick = {
                    onLongClick()
                },
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(AppShape.swatch)
                .background(Color(color))
                .border(width = borderWidth, color = borderColor, shape = AppShape.swatch)
        )
    }
}

/**
 * 色块是否需要一圈浅灰衬底才能看清边界。
 *
 * 只给接近白卡的浅色（亮度 > 0.88）垫；深色与中色直接落在白卡上，对比足够，
 * 再垫灰就会围出一圈像阴影的边。
 */
private fun needsContrastBorder(color: Int): Boolean {
    val r = Color(color).red
    val g = Color(color).green
    val b = Color(color).blue
    return 0.2126f * r + 0.7152f * g + 0.0722f * b > 0.88f
}
