package com.juge.app.ui.adjust

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.juge.app.data.QuoteText
import com.juge.app.data.WidgetStyle
import com.juge.app.ui.AppIcon
import com.juge.app.ui.AppIcons
import com.juge.app.ui.AppSectionGroupPlain
import com.juge.app.ui.AddColorPresetButton
import com.juge.app.ui.AppSectionLabel
import com.juge.app.ui.SaveOutcome
import com.juge.app.ui.theme.AppMotion
import com.juge.app.ui.theme.AppShape
import com.juge.app.ui.theme.AppSpacing
import com.juge.app.ui.theme.accentBlue
import com.juge.app.ui.theme.cardBg
import com.juge.app.ui.theme.dangerRed
import com.juge.app.ui.theme.textTertiary

/**
 * 色彩与质感艺术卡片：字体颜色 / 背景颜色预设。
 *
 * 预设的增删状态由调用方持有，这里只负责渲染与请求回调。
 *
 * 删除交互（2026-12 用户定档）：长按任意色块 → **同一栏**所有色块右上角出现删除符号，
 * 点符号直接删除，点空白处退出。替代原先「长按一个、弹窗确认一个」的单删流程，
 * 让用户能连续清理多个颜色。删除模式的状态由页面持有（见 AdjustTabContent），
 * 这样点击本卡片以外的页面空白也能退出。
 */
@Composable
internal fun ColorTextureCard(
    selectedStyle: WidgetStyle,
    selectedContent: String,
    selectedSource: String = "",
    selectedWidgetId: Int,
    selectedReminderId: Long,
    fontColorPresets: List<Int>,
    backgroundColorPresets: List<Int>,
    onStyleStateChange: (WidgetStyle) -> Unit,
    onStyleChange: (Int, Long, QuoteText, WidgetStyle) -> SaveOutcome,
    onRequestAddFontColor: () -> Unit,
    onRequestAddBackgroundColor: () -> Unit,
    onDeleteFontColor: (Int) -> Unit,
    onDeleteBackgroundColor: (Int) -> Unit,
    onBackgroundColorBlocked: () -> Unit,
    /** 当前处于删除模式的色板栏；null = 普通浏览模式 */
    deleteSection: ColorSection?,
    onDeleteSectionChange: (ColorSection?) -> Unit,
    // 文字背景色（逐行文字底色）是后加的一栏：给默认值，旧调用方（含既有单测）不必全改签名
    textBackgroundColorPresets: List<Int> = emptyList(),
    onRequestAddTextBackgroundColor: () -> Unit = {},
    onDeleteTextBackgroundColor: (Int) -> Unit = {},
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            // 删除模式下点卡片内的空白（标题、标签、卡片内边距）也退出。
            // 与页面级一样只观察不消费，否则会在删除模式下吃掉列表滚动。
            //
            // 「点空白」判定在 **Final** 阶段做：删除符号与色块都是普通 clickable，
            // 它们会在 Main 阶段消费抬起事件。若在 Initial 阶段就判定，点删除符号后
            // 仍会被这里读成一次轻触、把删除模式一起关掉（连续清理被打断）。
            // Final 阶段读到「已被消费」说明这一下属于符号/色块，交给子节点处理。
            .pointerInput(deleteSection) {
                if (deleteSection != null) awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val slop = viewConfiguration.touchSlop
                    var traveled = 0f
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        traveled += change.positionChange().getDistance()
                        if (change.changedToUpIgnoreConsumed()) {
                            if (traveled <= slop && !change.isConsumed) onDeleteSectionChange(null)
                            break
                        }
                    }
                }
            }
    ) {
        AppSectionGroupPlain {
            // 4.1. 字体颜色设置
            AppSectionLabel("字体颜色")
            // 色板按行自动排列：一行放不下就换到下一行，新添加的颜色不会被裁在可视区外
            ColorPresetFlow(
                presets = fontColorPresets,
                selectedColor = selectedStyle.fontColor,
                deleteMode = deleteSection == ColorSection.FONT,
                onPick = { parsedColor ->
                    val newStyle = selectedStyle.copy(fontColor = parsedColor)
                    onStyleStateChange(newStyle)
                    onStyleChange(selectedWidgetId, selectedReminderId, QuoteText(selectedContent, selectedSource), newStyle)
                },
                onLongClick = {
                    onDeleteSectionChange(ColorSection.FONT)
                },
                onDelete = onDeleteFontColor,
                onExitDeleteMode = {
                    if (deleteSection == ColorSection.FONT) onDeleteSectionChange(null)
                },
                onAdd = {
                    onDeleteSectionChange(null)
                    onRequestAddFontColor()
                },
                addDescription = "添加字体颜色",
            )

            // 4.2. 文字背景颜色（逐行文字底色）：只垫在正文文字背后，与整卡/文本区背景色区分开
            AppSectionLabel("文字背景颜色")
            ColorPresetFlow(
                presets = textBackgroundColorPresets,
                selectedColor = selectedStyle.textBackgroundColor,
                deleteMode = deleteSection == ColorSection.TEXT_BACKGROUND,
                onPick = { parsedColor ->
                    val newStyle = selectedStyle.copy(textBackgroundColor = parsedColor)
                    onStyleStateChange(newStyle)
                    onStyleChange(
                        selectedWidgetId, selectedReminderId,
                        QuoteText(selectedContent, selectedSource), newStyle,
                    )
                },
                onLongClick = {
                    onDeleteSectionChange(ColorSection.TEXT_BACKGROUND)
                },
                onDelete = onDeleteTextBackgroundColor,
                onExitDeleteMode = {
                    if (deleteSection == ColorSection.TEXT_BACKGROUND) onDeleteSectionChange(null)
                },
                onAdd = {
                    onDeleteSectionChange(null)
                    onRequestAddTextBackgroundColor()
                },
                addDescription = "添加文字背景颜色",
            )

            // 4.3. 卡片背景颜色设置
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
                        deleteMode = deleteSection == ColorSection.BACKGROUND,
                        onPick = { colorInt ->
                            val newStyle = selectedStyle.copy(backgroundColor = colorInt)
                            onStyleStateChange(newStyle)
                            onStyleChange(selectedWidgetId, selectedReminderId, QuoteText(selectedContent, selectedSource), newStyle)
                        },
                        onLongClick = {
                            if (canSetBackgroundColor) onDeleteSectionChange(ColorSection.BACKGROUND)
                        },
                        onDelete = onDeleteBackgroundColor,
                        onExitDeleteMode = {
                            if (deleteSection == ColorSection.BACKGROUND) onDeleteSectionChange(null)
                        },
                        onAdd = {
                            onDeleteSectionChange(null)
                            onRequestAddBackgroundColor()
                        },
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
}

/** 删除模式作用的色板栏：字体颜色 / 文字背景颜色 / 背景颜色各自独立 */
internal enum class ColorSection { FONT, TEXT_BACKGROUND, BACKGROUND }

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
    deleteMode: Boolean,
    onPick: (Int) -> Unit,
    onLongClick: () -> Unit,
    onDelete: (Int) -> Unit,
    onExitDeleteMode: () -> Unit,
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
            // 色块可见边长 34dp，在 48dp 热区里居中 → 天然比内容左缘缩进 7dp。
            // 整列左移 7dp，让**最左色块的可见左缘**贴齐标签（字体颜色 / 小组件背景颜色）
            // 与页面内容左缘；热区不缩小，多出的 7dp 落在页面留白里（与末尾「+」的
            // 右移 7dp 对称，见 AddColorPresetButtonFlushEnd）。
            modifier = Modifier.weight(1f).offset(x = (-7).dp),
            horizontalArrangement = Arrangement.Start
            // verticalArrangement 用默认的 Top + 0 间距：每格 48dp 热区自带 14dp 视觉留白，
            // 换行后的行距与行内色块间距一致
        ) {
            presets.forEach { color ->
                // 全透明代表「无背景」：固定保留、不参与长按删除，否则用户删掉后再也回不去
                val isNoneOption = android.graphics.Color.alpha(color) == 0
                ColorSwatch(
                    color = color,
                    selected = selectedColor == color,
                    deleteMode = deleteMode,
                    deleteAllowed = !isNoneOption,
                    // 删除模式下点色块本身不换色，只退出删除模式：
                    // 此时的点击意图是「退出」，误触不应该顺带改掉当前样式。
                    onClick = { if (deleteMode) onExitDeleteMode() else onPick(color) },
                    onLongClick = { if (!deleteMode && !isNoneOption) onLongClick() },
                    onDelete = { onDelete(color) },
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
 * 色板方块：未选中态一律不画描边或衬底（用户反馈：浅色预设外的灰圈像是选中/阴影，
 * 要求去掉）；只有选中态保留 3dp accentBlue 状态环。
 */
@Composable
private fun ColorSwatch(
    color: Int,
    selected: Boolean,
    deleteMode: Boolean,
    deleteAllowed: Boolean = true,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val isTransparent = android.graphics.Color.alpha(color) == 0
    val borderWidth by animateDpAsState(
        targetValue = if (selected) 3.dp else 0.dp,
        animationSpec = AppMotion.standard(),
        label = "swatchBorderWidth"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) accentBlue else Color.Transparent,
        animationSpec = AppMotion.color,
        label = "swatchBorderColor"
    )
    // 视觉仍是 34dp 色块，外层 48dp 补足触控热区；相邻色块的热区不重叠
    //
    // 删除符号必须是色块的**兄弟节点**而不是子节点：子节点会被
    // `combinedClickable` 的可点击语义合并成一个节点，读屏和测试都只能命中
    // 外层「颜色 #xxxxxx」，删除符号既读不到、点下去也会命中色块。
    Box(
        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        // 点击层：铺满 48dp 热区但不画任何东西，避免把灰层画在色块上
        Box(
            modifier = Modifier
                .matchParentSize()
                .semantics {
                    // 色块本身只有颜色，TalkBack 读不出它是什么。给出十六进制值 + 选中态，
                    // 读屏用户才能分辨「我现在选的是哪一个」。
                    contentDescription = if (isTransparent) {
                        "无文字背景"
                    } else {
                        "颜色 #%06X".format(0xFFFFFF and color)
                    }
                    role = Role.RadioButton
                    this.selected = selected
                }
                .combinedClickable(
                    // 色块不画水波纹：按下反馈由选中描边的颜色过渡承担，避免 48dp 热区上
                    // 出现一块矩形灰色按压层（与页脚链接同一类问题）。
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {
                        onClick()
                    },
                    onLongClick = {
                        onLongClick()
                    },
                )
        )
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(AppShape.swatch)
                .background(if (isTransparent) Color.Transparent else Color(color))
                .border(width = borderWidth, color = borderColor, shape = AppShape.swatch)
                // 视觉色块不参与点击：命中由上面的 48dp 点击层负责
                .clearAndSetSemantics { }
        ) {
            if (isTransparent) {
                // 「无背景」用一条斜杠表示（与设计工具里的无颜色一致）；
                // 不给底色：未选中色块不垫衬底是色板既定规则
                val slashColor = textTertiary
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawLine(
                        color = slashColor,
                        start = Offset(size.width * 0.24f, size.height * 0.76f),
                        end = Offset(size.width * 0.76f, size.height * 0.24f),
                        strokeWidth = 1.6.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
        // 删除符号压在 34dp 色块的右上角；24dp 命中区比图形大一圈，仍落在本格 48dp 内
        if (deleteMode && deleteAllowed) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    // 22dp 圆压在 34dp 色块的右上角。右移满格缘、下移 2dp：
                    // 命中区不覆盖 48dp 格的中心（用户点色块中心是「退出」，
                    // 不能被删除符号抢走），也不跨到相邻色块。
                    .offset(y = 2.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(dangerRed)
                    .border(1.5.dp, cardBg, CircleShape)
                    .clickable(onClick = onDelete)
                    .semantics {
                        contentDescription = "删除颜色 #%06X".format(0xFFFFFF and color)
                    },
                contentAlignment = Alignment.Center
            ) {
                AppIcon(
                    res = AppIcons.close,
                    contentDescription = null,
                    tint = Color.White,
                    size = 13.dp,
                )
            }
        }
    }
}
