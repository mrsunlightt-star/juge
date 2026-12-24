package com.juge.app.ui.adjust
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import com.juge.app.data.QuoteAttribution
import com.juge.app.data.QuoteText
import com.juge.app.data.QuoteLimits
import com.juge.app.ui.theme.AppShape
import com.juge.app.ui.theme.borderBlue

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import com.juge.app.data.WidgetFont
import com.juge.app.data.WidgetStyle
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

/** 同一次点击里正文失焦与出处聚焦可能先后回调；用上一次识别的输入做一次幂等保护 */
private class SourceDetectionGuard {
    var lastKey: String? = null
}

/** 文本内容与字形定制卡片：金句输入、字体、字号、加粗/倾斜/阴影、对齐方式。 */
@Composable
internal fun TextStyleCard(
    selectedStyle: WidgetStyle,
    selectedContent: String,
    selectedWidgetId: Int,
    selectedReminderId: Long,
    onStyleStateChange: (WidgetStyle) -> Unit,
    onContentStateChange: (String) -> Unit,
    onStyleChange: (Int, Long, QuoteText, WidgetStyle) -> SaveOutcome,
    /** 独立出处；与正文同在一张输入卡里，失焦时自动识别正文尾部的署名 */
    selectedSource: String = "",
    onSourceStateChange: (String) -> Unit = {},
) {
    val context = LocalContext.current
    // 超出上限时不再静默吞键：用户会以为输入法卡住了，其实每个字都被丢掉。
    // 先让文字进状态（编辑框里能看见），再在输入框下说明「只保存了前 500 字」。
    var overflowed by remember { mutableStateOf(false) }
    var sourceOverflowed by remember { mutableStateOf(false) }
    // onFocusChanged 在首次挂载时也会回调一次 isFocused=false；不能把它当成「用户离开了输入框」，
    // 否则打开编辑页的瞬间就会自动拆句并落库。
    var contentHadFocus by remember { mutableStateOf(false) }
    var sourceHadFocus by remember { mutableStateOf(false) }

    // 所有识别 / 规范化 / 样式提交都读「最新」组合值，而不是重启协程时捕获的旧闭包：
    // 之前出处行上的 pointerInput 只在正文/出处变化时重启，调完字号、字体后再点出处行，
    // 会把旧的 selectedStyle 写回数据库与桌面。这里统一用 rememberUpdatedState 兜底。
    val latestStyle by rememberUpdatedState(selectedStyle)
    val latestContent by rememberUpdatedState(selectedContent)
    val latestSource by rememberUpdatedState(selectedSource)
    val latestWidgetId by rememberUpdatedState(selectedWidgetId)
    val latestReminderId by rememberUpdatedState(selectedReminderId)
    val latestOnStyleStateChange by rememberUpdatedState(onStyleStateChange)
    val latestOnContentStateChange by rememberUpdatedState(onContentStateChange)
    val latestOnSourceStateChange by rememberUpdatedState(onSourceStateChange)
    val latestOnStyleChange by rememberUpdatedState(onStyleChange)
    val detectionGuard = remember { SourceDetectionGuard() }
    // 每次重组（状态已更新）后清掉幂等键；只拦截同一帧内连续触发的重复回调
    SideEffect { detectionGuard.lastKey = null }

    // 所有步进器 / 胶囊共用：先更新内存态（预览立即跟手），再按原有防抖链路落库
    fun applyStyle(newStyle: WidgetStyle) {
        latestOnStyleStateChange(newStyle)
        latestOnStyleChange(
            latestWidgetId, latestReminderId,
            QuoteText(latestContent, latestSource), newStyle,
        )
    }

    /**
     * 正文失焦时识别尾部署名。
     *
     * 不在每次输入时实时拆：用户按退格删到破折号附近时，实时拆会把光标
     * 和输入框内容来回搬。只在明确的离开输入框时处理一次；出处框已有内容时
     * 绝不覆盖，避免吞掉用户手填的署名。
     */
    fun detectSource() {
        val content = latestContent
        val currentSource = latestSource
        if (currentSource.isNotBlank() || content.isBlank()) return
        val (body, source) = QuoteAttribution.splitTrailing(content)
        if (source.isBlank() || body == content) return
        val key = content + "\u0000" + currentSource
        if (detectionGuard.lastKey == key) return
        detectionGuard.lastKey = key
        // 拆分只减少正文长度，不会改变「是否曾超出 500 字」这一事实，提示保持原样
        val capped = body.take(QuoteLimits.MAX_CONTENT_LENGTH)
        latestOnContentStateChange(capped)
        latestOnSourceStateChange(source)
        latestOnStyleChange(
            latestWidgetId, latestReminderId, QuoteText(capped, source), latestStyle,
        )
        Toast.makeText(context, "已识别出处，可在下方修改", Toast.LENGTH_SHORT).show()
    }

    /** 出处失焦时统一写法：去掉首尾空白与开头的破折号 */
    fun normalizeSource() {
        val currentSource = latestSource
        val normalized = QuoteAttribution.normalize(currentSource)
        if (normalized != currentSource) {
            latestOnSourceStateChange(normalized)
            latestOnStyleChange(
                latestWidgetId, latestReminderId,
                QuoteText(latestContent, normalized), latestStyle,
            )
        }
    }

    AppSectionGroupPlain {
        // 正文与出处共用一张输入卡：正文在上、字数贴底，细分隔线后接出处。
        // 拆成两张白卡时，中间还夹着字数提示，视觉上像两个互不相干的字段。
        // 2026-12-24 用户要求：整张输入卡加 0.5dp 发丝描边，让文本框从页面背景里突出出来。
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(AppShape.button)
                .background(cardBg)
                .border(width = 0.5.dp, color = borderBlue, shape = AppShape.button),
        ) {
            // 金句输入（最多 500 字）。
            // minLines = 5、maxLines 不设上限：默认就能看到五行文本，框高还会随内容继续增长，
            // 长文本在框内既不滚动也不截断（外层 LazyColumn 负责整页滚动）。
            AppTextField(
                value = selectedContent,
                onValueChange = {
                    if (it.length <= 500) {
                        overflowed = false
                        onContentStateChange(it)
                        onStyleChange(
                            selectedWidgetId, selectedReminderId,
                            QuoteText(it, selectedSource), selectedStyle,
                        )
                    } else {
                        // 截到 500 字保存，同时把「被截了」这件事说出来
                        overflowed = true
                        val capped = it.take(500)
                        onContentStateChange(capped)
                        onStyleChange(
                            selectedWidgetId, selectedReminderId,
                            QuoteText(capped, selectedSource), selectedStyle,
                        )
                    }
                },
                placeholder = "输入桌面小组件上显示的金句",
                modifier = Modifier.fillMaxWidth(),
                textStyle = AppType.body,
                singleLine = false,
                minLines = 5,
                maxLines = Int.MAX_VALUE,
                isError = overflowed,
                // 外层白卡承担输入框边界，内层不再画第二层白底
                containerColor = Color.Transparent,
                focusedContainerColor = Color.Transparent,
                onFocusChange = { focused ->
                    if (focused) {
                        contentHadFocus = true
                    } else if (contentHadFocus) {
                        contentHadFocus = false
                        detectSource()
                    }
                },
            )
            // 字数提示留在卡内、正文下方
            AppText(
                text = if (overflowed) {
                    "最多 500 字，超出的部分未保存（当前已保留 ${selectedContent.length} 字）"
                } else {
                    "已输入 ${selectedContent.length} 字"
                },
                role = AppTextRole.caption,
                color = if (overflowed) dangerRed else Color.Unspecified,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .padding(bottom = 6.dp),
                textAlign = TextAlign.End,
            )
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 14.dp),
                thickness = 1.dp,
                color = borderBlue,
            )
            // 出处：可选、单行；失焦时去掉用户可能顺手写上的破折号。
            // 识别统一由正文失焦 / 出处聚焦驱动（见 detectSource）：
            // 之前这里挂的 pointerInput 按下即识别且只按正文/出处重启，既会持有旧样式闭包，
            // 又会在从出处行起手滚动页面时误触发。不要恢复这个监听。
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppText("出处", role = AppTextRole.label)
                Spacer(Modifier.width(8.dp))
                AppTextField(
                    value = selectedSource,
                    onValueChange = {
                        if (it.length <= QuoteLimits.MAX_SOURCE_LENGTH) {
                            sourceOverflowed = false
                            latestOnSourceStateChange(it)
                            latestOnStyleChange(
                                latestWidgetId, latestReminderId,
                                QuoteText(latestContent, it), latestStyle,
                            )
                        } else {
                            // 与正文框一致：先截到上限并保存，再把「被截了」明确告诉用户
                            sourceOverflowed = true
                            val capped = it.take(QuoteLimits.MAX_SOURCE_LENGTH)
                            latestOnSourceStateChange(capped)
                            latestOnStyleChange(
                                latestWidgetId, latestReminderId,
                                QuoteText(latestContent, capped), latestStyle,
                            )
                        }
                    },
                    placeholder = "可选，如：刘慈欣《三体》",
                    modifier = Modifier.weight(1f),
                    textStyle = AppType.body,
                    singleLine = true,
                    isError = sourceOverflowed,
                    containerColor = Color.Transparent,
                    focusedContainerColor = Color.Transparent,
                    onFocusChange = { focused ->
                        if (focused) {
                            sourceHadFocus = true
                            // 点进出处框也视为「正文已经写完」：先识别，再把焦点交给用户修改
                            detectSource()
                        } else if (sourceHadFocus) {
                            sourceHadFocus = false
                            normalizeSource()
                        }
                    },
                )
            }
            if (sourceOverflowed) {
                AppText(
                    text = "最多 ${QuoteLimits.MAX_SOURCE_LENGTH} 字，超出的部分未保存（当前已保留 ${selectedSource.length} 字）",
                    role = AppTextRole.caption,
                    color = dangerRed,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .padding(bottom = 6.dp),
                    textAlign = TextAlign.End,
                )
            }
        }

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
            WidgetFont.optionsInDisplayOrder.forEach { fnt ->
                CheckChip(
                    checked = selectedStyle.font == fnt,
                    label = fnt.displayName,
                    showCheckBox = false,
                    onClick = {
                        val newStyle = selectedStyle.copy(font = fnt)
                        onStyleStateChange(newStyle)
                        onStyleChange(selectedWidgetId, selectedReminderId, QuoteText(selectedContent, selectedSource), newStyle)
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
        // 三行只展示数值，不附带单位（sp / 倍 / em）。
        AppNumberStepperRow(
            label = "字体大小",
            value = selectedStyle.fontSizeSp,
            valueRange = 12f..48f,
            step = 1f,
            format = { "${it.roundToInt()}" },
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
            format = { "%.1f".format(it) },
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
            format = { "%.2f".format(it) },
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
                    onStyleChange(selectedWidgetId, selectedReminderId, QuoteText(selectedContent, selectedSource), newStyle)
                }
            )
            CheckChip(
                checked = selectedStyle.fontItalic,
                label = "倾斜",
                onClick = {
                    val newStyle = selectedStyle.copy(fontItalic = !selectedStyle.fontItalic)
                    onStyleStateChange(newStyle)
                    onStyleChange(selectedWidgetId, selectedReminderId, QuoteText(selectedContent, selectedSource), newStyle)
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
                    onStyleChange(selectedWidgetId, selectedReminderId, QuoteText(selectedContent, selectedSource), newStyle)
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
                            onStyleChange(selectedWidgetId, selectedReminderId, QuoteText(selectedContent, selectedSource), newStyle)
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
                            onStyleChange(selectedWidgetId, selectedReminderId, QuoteText(selectedContent, selectedSource), newStyle)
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
                        onStyleChange(selectedWidgetId, selectedReminderId, QuoteText(selectedContent, selectedSource), newStyle)
                    }
                )
            }
        }

    }
}
