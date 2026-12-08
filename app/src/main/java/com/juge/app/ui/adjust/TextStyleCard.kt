package com.juge.app.ui.adjust

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import com.juge.app.data.WidgetFont
import com.juge.app.data.WidgetStyle
import com.juge.app.data.WidgetShape
import com.juge.app.ui.AppSectionGroupPlain
import com.juge.app.ui.AppNumberStepperRow
import com.juge.app.ui.AppSectionLabel
import com.juge.app.ui.AppText
import com.juge.app.ui.AppTextField
import com.juge.app.ui.CheckChip
import com.juge.app.ui.SaveOutcome
import com.juge.app.ui.horizontalControlUsage
import com.juge.app.ui.theme.AppSpacing
import com.juge.app.ui.theme.AppTextRole
import com.juge.app.ui.theme.AppType
import com.juge.app.ui.theme.cardBg
import com.juge.app.ui.theme.dangerRed
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** 与 [CheckChip] 的水平内边距一致：三行步进器标签要和「系统默认」胶囊里的文字同一起点 */
private val StepperLabelIndent = 12.dp

/** 文本内容与字形定制卡片：金句输入、字体、字号、加粗/倾斜/阴影、对齐方式。 */
@Composable
internal fun TextStyleCard(
    selectedStyle: WidgetStyle,
    selectedContent: String,
    selectedWidgetId: Int,
    selectedReminderId: Long,
    onStyleStateChange: (WidgetStyle) -> Unit,
    onContentStateChange: (String) -> Unit,
    onStyleChange: (Int, Long, String, WidgetStyle) -> SaveOutcome
) {
    // 所有步进器共用：先更新内存态（预览立即跟手），再按原有防抖链路落库
    fun applyStyle(newStyle: WidgetStyle) {
        onStyleStateChange(newStyle)
        onStyleChange(selectedWidgetId, selectedReminderId, selectedContent, newStyle)
    }
    AppSectionGroupPlain {
        // 超出上限时不再静默吞键：用户会以为输入法卡住了，其实每个字都被丢掉。
        // 先让文字进状态（编辑框里能看见），再在输入框下说明「只保存了前 500 字」。
        var overflowed by remember { mutableStateOf(false) }

        // 金句输入（最多 500 字）。
        // minLines = 5、maxLines 不设上限：默认就能看到五行文本，框高还会随内容继续增长，
        // 长文本在框内既不滚动也不截断
        // （外层 LazyColumn 负责整页滚动，卡片自身的 animateContentSize 让长高过程平滑）。
        // 原来的「展开 / 收起 12 行」箭头与 textExpanded 状态已删掉——高度自适应后不再需要折叠。
        AppTextField(
            value = selectedContent,
            onValueChange = {
                if (it.length <= 500) {
                    overflowed = false
                    onContentStateChange(it)
                    onStyleChange(selectedWidgetId, selectedReminderId, it, selectedStyle)
                } else {
                    // 截到 500 字保存，同时把「被截了」这件事说出来。不把超长串塞进状态：
                    // 落库层有 500 字硬校验，状态里留着超长内容会在防抖保存时整条失败。
                    overflowed = true
                    val capped = it.take(500)
                    onContentStateChange(capped)
                    onStyleChange(selectedWidgetId, selectedReminderId, capped, selectedStyle)
                }
            },
            placeholder = "输入桌面小组件上显示的金句",
            modifier = Modifier.fillMaxWidth(),
            textStyle = AppType.body,
            singleLine = false,
            minLines = 5,
            maxLines = Int.MAX_VALUE,
            isError = overflowed,
            // 白面输入框：这一页直接铺在纸色页面底上，白框比灰纸框更干净，
            // 也与页面里的白卡、悬浮保存条同一套「纸 + 白面」语言。
            // 聚焦不变色——大段正文靠光标与逐字晕开提示正在输入，避免打字时整块变灰。
            containerColor = cardBg,
            focusedContainerColor = cardBg,
            supportingText = {
                AppText(
                    text = if (overflowed) {
                        "最多 500 字，超出的部分未保存（当前已保留 ${selectedContent.length} 字）"
                    } else {
                        "已输入 ${selectedContent.length} 字"
                    },
                    role = AppTextRole.caption,
                    color = if (overflowed) dangerRed else Color.Unspecified,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.End,
                )
            },
        )

        // 字体选择：单选胶囊。与下方「加粗 / 倾斜 / 文字阴影 / 对齐方式」共用 CheckChip 的
        // 尺寸与配色（showCheckBox=false 的单选变体），不再用更小一档的 Material FilterChip
        // ——用户反馈字体选项比对选项小一号。仍然保留横向滚动，系统放大字号时不会挤爆。
        AppSectionLabel("选择金句字体")
        val fontRowScroll = rememberScrollState()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // 行滚动了就上报“用掉了这次横向位移”，页面手势层据此让位
                .horizontalControlUsage(fontRowScroll)
                .horizontalScroll(fontRowScroll),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.iconGap)
        ) {
            WidgetFont.values().forEach { fnt ->
                CheckChip(
                    checked = selectedStyle.font == fnt,
                    label = fnt.displayName,
                    showCheckBox = false,
                    onClick = {
                        val newStyle = selectedStyle.copy(font = fnt)
                        onStyleStateChange(newStyle)
                        onStyleChange(selectedWidgetId, selectedReminderId, selectedContent, newStyle)
                    },
                )
            }
        }
        // 纯拉丁字体没有汉字字形：选它时中文金句仍由系统字体渲染。
        // 不写这句中文用户会以为「点了这个字体完全没反应」，是 bug 而不是字体选择。
        if (selectedStyle.font.latinOnly) {
            AppText(
                text = "该字体只作用于英文与数字，中文仍使用系统字体",
                role = AppTextRole.captionAccent,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // 字号 / 行距 / 字间距：数值行 + 步进器（长按连发）。
        // 不再用横向滑条——滑条会和页面级右滑返回抢手势（见 AppNumberStepperRow 注释）。
        AppNumberStepperRow(
            label = "字体大小",
            value = selectedStyle.fontSizeSp,
            valueRange = 12f..48f,
            step = 1f,
            format = { "${it.roundToInt()} sp" },
            snap = { it.roundToInt().toFloat() },
            labelIndent = StepperLabelIndent,
            onValueChange = { applyStyle(selectedStyle.copy(fontSizeSp = it)) },
        )
        AppNumberStepperRow(
            label = "行距",
            // 倍数，1.0 = 字体默认行高；与渲染端 lineSpacingMultiplier 同一口径
            value = selectedStyle.lineSpacingMultiplier,
            valueRange = 0.5f..3f,
            step = 0.1f,
            format = { "%.1fx".format(it) },
            snap = { (it * 10f).roundToInt() / 10f },
            labelIndent = StepperLabelIndent,
            onValueChange = { applyStyle(selectedStyle.copy(lineSpacingMultiplier = it)) },
        )
        AppNumberStepperRow(
            label = "字间距",
            // Paint.letterSpacing 的 em 单位，0 = 跟随字体默认
            value = selectedStyle.letterSpacing,
            valueRange = 0f..0.5f,
            step = 0.05f,
            format = { "%.2f em".format(it) },
            snap = { (it * 100f).roundToInt() / 100f },
            labelIndent = StepperLabelIndent,
            onValueChange = { applyStyle(selectedStyle.copy(letterSpacing = it)) },
        )
        AppText(
            text = "长按 − / + 可连续调整",
            role = AppTextRole.caption,
        )

        // 加粗 / 倾斜 / 文字阴影：带勾选框的胶囊选项
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
        ) {
            CheckChip(
                checked = selectedStyle.fontBold,
                label = "加粗",
                onClick = {
                    val newStyle = selectedStyle.copy(fontBold = !selectedStyle.fontBold)
                    onStyleStateChange(newStyle)
                    onStyleChange(selectedWidgetId, selectedReminderId, selectedContent, newStyle)
                }
            )
            CheckChip(
                checked = selectedStyle.fontItalic,
                label = "倾斜",
                onClick = {
                    val newStyle = selectedStyle.copy(fontItalic = !selectedStyle.fontItalic)
                    onStyleStateChange(newStyle)
                    onStyleChange(selectedWidgetId, selectedReminderId, selectedContent, newStyle)
                }
            )
            CheckChip(
                checked = selectedStyle.shadow.enabled,
                label = "文字阴影",
                onClick = {
                    // 统一阴影设置：模糊度 1，水平/垂直偏移 0，颜色跟随字体颜色
                    val newStyle = selectedStyle.copy(
                        shadow = selectedStyle.shadow.copy(
                            enabled = !selectedStyle.shadow.enabled,
                            color = selectedStyle.fontColor,
                            radius = 1f,
                            dx = 0f,
                            dy = 0f
                        )
                    )
                    onStyleStateChange(newStyle)
                    onStyleChange(selectedWidgetId, selectedReminderId, selectedContent, newStyle)
                }
            )
        }

        // 水平对齐：3+1 双排——四个胶囊在窄屏上比单行更易点，两端对齐单独成行
        AppSectionLabel("水平对齐")
        val alignments = listOf(
            "LEFT" to "左对齐",
            "CENTER" to "居中对齐",
            "RIGHT" to "右对齐",
            "JUSTIFY" to "两端对齐"
        )
        Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.iconGap)) {
            Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.iconGap)) {
                alignments.take(3).forEach { (alignKey, label) ->
                    CheckChip(
                        checked = selectedStyle.textAlign.uppercase(java.util.Locale.ROOT) == alignKey,
                        label = label,
                        onClick = {
                            val newStyle = selectedStyle.copy(textAlign = alignKey)
                            onStyleStateChange(newStyle)
                            onStyleChange(selectedWidgetId, selectedReminderId, selectedContent, newStyle)
                        }
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.iconGap)) {
                alignments.drop(3).forEach { (alignKey, label) ->
                    CheckChip(
                        checked = selectedStyle.textAlign.uppercase(java.util.Locale.ROOT) == alignKey,
                        label = label,
                        onClick = {
                            val newStyle = selectedStyle.copy(textAlign = alignKey)
                            onStyleStateChange(newStyle)
                            onStyleChange(selectedWidgetId, selectedReminderId, selectedContent, newStyle)
                        }
                    )
                }
            }
        }

        // 垂直位置：默认垂直居中；顶部对齐让短句从文本区最顶端开始排（长句仍自动折行、
        // 超出安全区仍按省略号收尾）。两个选项与上面的对齐胶囊同一套 CheckChip 样式。
        AppSectionLabel("垂直位置")
        Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.iconGap)) {
            listOf("CENTER" to "垂直居中", "TOP" to "顶部对齐").forEach { (alignKey, label) ->
                CheckChip(
                    checked = selectedStyle.verticalAlign.uppercase(java.util.Locale.ROOT) == alignKey,
                    label = label,
                    onClick = {
                        val newStyle = selectedStyle.copy(verticalAlign = alignKey)
                        onStyleStateChange(newStyle)
                        onStyleChange(selectedWidgetId, selectedReminderId, selectedContent, newStyle)
                    }
                )
            }
        }

        // 信纸：正文行距由纸上的横线决定，字号也会自动收进横线间隔；
        // 「行距 / 垂直位置」对它不生效。这里直接说明，避免用户以为调了没反应是坏了。
        if (selectedStyle.shape == WidgetShape.RULED_LETTER) {
            AppText(
                text = "信纸风格按纸上的横线逐行书写：行距由横线间距决定，字号会自动收进横线之间，" +
                    "「行距」与「垂直位置」对它不生效。",
                role = AppTextRole.captionAccent,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
