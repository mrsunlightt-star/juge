package com.juge.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.pow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.juge.app.ui.AppDialog
import com.juge.app.ui.AppDialogSurface
import com.juge.app.ui.AppDialogTitle
import com.juge.app.ui.AppText
import com.juge.app.ui.theme.AppTextRole
import com.juge.app.ui.theme.AppShape
import com.juge.app.ui.theme.AppSpacing
import com.juge.app.ui.theme.AppType
import com.juge.app.ui.theme.accentBlue
import com.juge.app.ui.theme.borderBlue
import com.juge.app.ui.theme.cardBg
import com.juge.app.ui.theme.selectBlue
import com.juge.app.ui.theme.surfaceSubtle
import com.juge.app.ui.theme.rememberAppHaptics
import kotlin.math.roundToInt

/**
 * 预设颜色一栏末尾的「+」按钮，点击后打开取色弹窗。视觉 34dp，热区 48dp。
 *
 * 2026-10 改版：内层方块不再画 1dp 描边，改由明度台阶从卡片上分出来。
 * 2026-12 起内层改铺 [cardBg]（日间纯白）+ 0.5dp [borderBlue] 发丝描边，「+」与数值
 * 步进器共用 [PlusMinusGlyph]，笔画统一为浅蓝。纯白方块压在白卡上会消失，这条细边
 * 只勾轮廓，与分类缩略图未选中态同一条发丝级辅助线。
 *
 * 读屏：内层字形是自绘 Canvas，本就不产出语义，因此外层必须显式给出名称
 * （[contentDescription]）与 [Role.Button]——`onClickLabel` 只是动作提示，不能当名称。
 */
@Composable
fun AddColorPresetButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 34.dp,
    corner: Dp = 10.dp,
    contentColor: Color = selectBlue,
    contentDescription: String = "添加颜色",
) {
    val interaction = remember { MutableInteractionSource() }
    val haptics = rememberAppHaptics()
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            // 与主按钮/分类添加一致：按下缩、松手回弹 + 一记最轻触感。
            // 外层只做回弹与热区，内层才是可见的 34dp 方块，白底不会挡住回弹。
            .bouncyPress(interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClickLabel = contentDescription,
                role = Role.Button,
            ) {
                haptics.tick()
                onClick()
            }
            // 名称挂在按钮节点本身上（与 SheetGlyphButton 同一写法），
            // 保证读屏先报「添加颜色，按钮」，再报点击动作。
            .semantics { this.contentDescription = contentDescription }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(corner))
                .background(cardBg)
                .border(0.5.dp, borderBlue, RoundedCornerShape(corner))
        ) {
            PlusMinusGlyph(
                isPlus = true,
                color = contentColor,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** 主体四周透明的形状（羽毛信纸/撕纸/书架/萌宠花框）无法设置背景色时的说明弹窗 */
@Composable
fun BackgroundColorBlockedDialog(show: Boolean, onDismiss: () -> Unit) {
    AppDialog(
        visible = show,
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
            AppDialogSurface {
            AppDialogTitle("此组件无法设置背景颜色")
            AppText(
                text = "当前风格的主体四周是透明的（如羽毛信纸、撕纸、书架、萌宠花框），" +
                    "设置背景色会在主体外围露出一圈卡片背景，因此该风格不提供背景色调整。\n" +
                    "如需更换底色，可切换到其他组件风格。",
                role = AppTextRole.bodySecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                AppTextButton(text = "我知道了", onClick = onDismiss, color = accentBlue)
            }
        }
    }
}

/** 色相条的七个锚点：首尾都是红，拖到最右端仍落在色环的接缝上 */
/**
 * 读屏可调动作每按一次的步长：5%。
 *
 * 取色是连续量，但读屏用户没有「拖到某个像素」这回事，
 * 只能靠离散地一档一档挪——5% 在 133dp 高的面板上约 6.7dp，回退也只需连点几下。
 */
private const val SATURATION_STEP = 0.05f

/**
 * 顶部预览色块与取色板的高度。
 *
 * 2026-12 按用户反馈整体缩小弹窗：「上面两个大的色块」各压低 1/3——
 * 预览 88dp → 59dp（88 × 2/3 ≈ 58.7），取色板 200dp → 133dp（200 × 2/3 ≈ 133.3）。
 * 其余尺寸（标题、色相条、颜色编码、底部动作）保持原样，两处取整到最近的整 dp。
 */
private val ColorPreviewHeight = 59.dp
private val SaturationValuePanelHeight = 133.dp

private val HueGradient = listOf(
    Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red
)

/**
 * 取色弹窗：上方是可拖动的饱和度 / 明度取色板，下方是加粗的色相条，
 * 与颜色编码输入框双向联动，确认后把颜色交给调用方保存。
 *
 * 2026-12 改版（用户反馈「只能靠数值滑杆选、面板太粗糙」）：
 * 原先只有三条 5dp 细渐变滑杆，用户看不到颜色长什么样，只能一格格拖数值。
 * 现在改成与系统 / 常见设计工具一致的 HSV 面板：
 * - 取色板：横向饱和度、纵向明度，133dp 高，点哪取哪；
 * - 色相条：24dp 胶囊轨道（原 5dp 看不清），白色滑块内嵌当前色相；
 * - 颜色编码保留，便于精确输入与复用已有色值。
 *
 * 2026-12 再调整（用户反馈「选色时视线被手指挡住，还要低头找预览」）：
 * 弹窗重排为「顶部固定预览 + 下方可滚动取色区」。预览是整块 59dp 色面 + 十六进制值，
 * 手指在下方拖动时颜色变化始终在同一视线高度；取色区限高独立滚动，
 * 因此预览和底部「取消 / 添加」永远不会被面板顶出屏幕。
 *
 * 2026-12 再调整（用户反馈弹窗整体太大太长）：预览与取色板这两个大色块高度各压低 1/3
 * （88dp → 59dp、200dp → 133dp），其它尺寸与联动逻辑全部不变。
 */
@Composable
fun ColorPickerDialog(
    show: Boolean,
    title: String,
    initialColor: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    val initialHsv = remember {
        FloatArray(3).also { android.graphics.Color.colorToHSV(initialColor, it) }
    }
    // 取色状态用 rememberSaveable：拖到一半旋转屏幕、或去相册挑完图回来，
    // 调好的颜色不能跟着 Activity 一起被重置回打开弹窗时的旧值。
    var hue by rememberSaveable { mutableStateOf(initialHsv[0]) }
    var saturation by rememberSaveable { mutableStateOf(initialHsv[1]) }
    var value by rememberSaveable { mutableStateOf(initialHsv[2]) }
    var hexInput by rememberSaveable { mutableStateOf(toHexColor(initialColor)) }
    val picked = android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, value))
    // 取色区限高独立滚动：小屏 + 系统放大字号时，预览与底部动作仍固定可见
    val pickerMaxHeight = (LocalConfiguration.current.screenHeightDp * 0.42f).dp
    val dialogMaxHeight = (LocalConfiguration.current.screenHeightDp * 0.88f).dp
    val pickerScrollState = rememberScrollState()

    // 面板、色相条、编码输入三个入口都从这里改色，hex 与三通道不会各走各的。
    // syncHex=false 只用于「输入框自己触发的改色」：边打字边把输入框重写成 #RRGGBB，
    // 会让手输在第 3 位（#RR 恰好是合法的三位简写）时被改写成 7 个字符，
    // 后续按键全被 take(7) 吞掉——只有粘贴整串才正常。输入框的文本由它自己维护。
    fun applyHsv(
        newHue: Float = hue,
        newSaturation: Float = saturation,
        newValue: Float = value,
        syncHex: Boolean = true,
    ) {
        hue = newHue
        saturation = newSaturation
        value = newValue
        if (syncHex) {
            hexInput = toHexColor(
                android.graphics.Color.HSVToColor(floatArrayOf(newHue, newSaturation, newValue))
            )
        }
    }

    AppDialog(
        visible = show,
        onDismissRequest = onDismiss,
        // 与其它子页面同一套宽度处理：关掉平台默认宽度（否则手机上只有约 280dp），
        // 交给 AppDialogSurface 撑到 420dp 上限，阴影 / 圆角 / 毛玻璃底板全部一致
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        AppDialogSurface(modifier = Modifier.heightIn(max = dialogMaxHeight)) {
            AppDialogHeader(title = title, onClose = onDismiss)

            // 顶部固定预览：不参与下方滚动，选色时始终在同一视线高度
            ColorPreview(color = picked, hex = toHexColor(picked))

            // 取色区：面板 / 色相条 / 颜色编码。限高独立滚动，预览不会跟着滚走。
            // weight(fill = false)：内容不满时卡片不被撑满，内容超高时只滚这一块，
            // 预览与底部「取消 / 添加」始终固定。
            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .heightIn(max = pickerMaxHeight)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(pickerScrollState),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.controlGap),
                ) {
                    SaturationValuePanel(
                        hue = hue,
                        saturation = saturation,
                        value = value,
                        onPick = { newSaturation, newValue ->
                            applyHsv(newSaturation = newSaturation, newValue = newValue)
                        },
                    )

                    HueBar(
                        hue = hue,
                        onHueChange = { newHue -> applyHsv(newHue = newHue) },
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.iconGap)) {
                        AppSectionLabel("颜色编码")
                        // 全 App 统一输入框：容器描边由 AppTextField 内部用明度台阶表达，
                        // 这里只保留「比卡片浅一档」的底色指定
                        AppTextField(
                            value = hexInput,
                            onValueChange = { raw ->
                                // 只接受 # 与十六进制字符，最长 #RRGGBB
                                val filtered = raw.filter { it == '#' || it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }
                                val capped = filtered.take(7)
                                hexInput = capped
                                parseHexColor(capped)?.let { parsed ->
                                    val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(parsed, it) }
                                    applyHsv(hsv[0], hsv[1], hsv[2], syncHex = false)
                                }
                            },
                            singleLine = true,
                            // 十六进制含字母，指定 ASCII 键盘并关闭联想，避免输入法把字母吞进候选词
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Ascii,
                                autoCorrect = false,
                                capitalization = KeyboardCapitalization.Characters
                            ),
                            textStyle = AppType.body,
                            modifier = Modifier.fillMaxWidth(),
                            containerColor = surfaceSubtle
                        )
                        AppText(
                            text = "H ${hue.roundToInt()}°    S ${(saturation * 100).roundToInt()}%    V ${(value * 100).roundToInt()}%",
                            role = AppTextRole.caption,
                        )
                    }
                }
            }

            // 与新增/编辑/删除等弹窗同一套收口：右下角「取消 + 主操作」，不再左右等分的两颗实心按钮
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppTextButton(text = "取消", onClick = onDismiss)
                Spacer(modifier = Modifier.width(8.dp))
                AppPrimaryButton(
                    text = "添加",
                    onClick = { onConfirm(picked) },
                )
            }
        }
    }
}

/**
 * 顶部固定预览：整块色面 + 当前十六进制值。
 *
 * 文字按底色亮度自动取深墨或白色，浅黄、纯白、深蓝上都能直接读出编码；
 * 2dp `surfaceSubtle` 衬边只为让纯白与卡片白底分得开，与取色板滑块同一套处理。
 */
@Composable
private fun ColorPreview(color: Int, hex: String) {
    // 按 WCAG 相对亮度挑墨色，而不是 YIQ 感知亮度（0.299/0.587/0.114）。
    // 旧算法把中间色（如 #7F7F7F）判成白字，实际只有 3.95:1；
    // 现在白字与近黑字各算一次对比度，取更高的那一档，4.5:1 可确定为下界。
    val ink = if (relativeLuminance(color) <= 0.179f) Color.White else Color(0xFF1F1F1F)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(ColorPreviewHeight)
            .clip(AppShape.card)
            .background(Color(color))
            .border(2.dp, surfaceSubtle, AppShape.card)
            .semantics { contentDescription = "当前颜色 $hex" },
        contentAlignment = Alignment.Center,
    ) {
        AppText(
            text = hex,
            role = AppTextRole.bodyStrong,
            color = ink,
            textAlign = TextAlign.Center,
        )
    }
}

/** 把不透明颜色格式化为 #RRGGBB */
private fun toHexColor(color: Int): String = "#%06X".format(0xFFFFFF and color)

/** 解析 #RGB / #RRGGBB / #AARRGGBB，非法输入返回 null */
private fun parseHexColor(input: String): Int? {
    val digits = input.removePrefix("#").trim()
    if (digits.length != 3 && digits.length != 6 && digits.length != 8) return null
    if (!digits.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }) return null
    return try {
        android.graphics.Color.parseColor("#$digits")
    } catch (e: Exception) {
        null
    }
}

/** 三通道 → ARGB int（面板滑块内芯用，与确认时提交的值同一套换算） */
private fun hsvColor(hue: Float, saturation: Float, value: Float): Int =
    android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, value))

/**
 * 饱和度 / 明度取色板：横向 0→100% 饱和度，纵向 100%→0% 明度。
 *
 * 底图是两层渐变叠出来的标准 HSV 面板：先按当前色相从白过渡到纯色，
 * 再自上而下压一层透明→黑。按下与拖动走同一套坐标换算，取色是连续量、不吸附格点。
 */
@Composable
private fun SaturationValuePanel(
    hue: Float,
    saturation: Float,
    value: Float,
    onPick: (saturation: Float, value: Float) -> Unit,
) {
    val pureHue = hueColor(hue)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(SaturationValuePanelHeight)
            .clip(AppShape.card)
            // 自绘面板对读屏必须补语义，否则 TalkBack 只能读到一个名字、既改不了值也拿不到当前值：
            // progressBarRangeInfo 报取值范围与当前位置，stateDescription 报「饱和度 x% / 明度 y%」，
            // 再加四个可调动作，让读屏用户不必靠手指拖像素也能改色。
            .semantics {
                contentDescription = "饱和度与明度取色板"
                stateDescription = "饱和度 ${(saturation * 100).toInt()}%，明度 ${(value * 100).toInt()}%"
                progressBarRangeInfo = ProgressBarRangeInfo(saturation, 0f..1f)
                customActions = listOf(
                    CustomAccessibilityAction("加大饱和度") {
                        onPick((saturation + SATURATION_STEP).coerceAtMost(1f), value)
                        true
                    },
                    CustomAccessibilityAction("减小饱和度") {
                        onPick((saturation - SATURATION_STEP).coerceAtLeast(0f), value)
                        true
                    },
                    CustomAccessibilityAction("提高明度") {
                        onPick(saturation, (value + SATURATION_STEP).coerceAtMost(1f))
                        true
                    },
                    CustomAccessibilityAction("降低明度") {
                        onPick(saturation, (value - SATURATION_STEP).coerceAtLeast(0f))
                        true
                    },
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    fun pickAt(position: Offset) {
                        onPick(
                            (position.x / size.width).coerceIn(0f, 1f),
                            (1f - position.y / size.height).coerceIn(0f, 1f),
                        )
                    }
                    pickAt(down.position)
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        pickAt(change.position)
                        change.consume()
                        if (!change.pressed) break
                    }
                }
            }
    ) {
        drawRect(
            brush = Brush.horizontalGradient(listOf(Color.White, pureHue)),
            size = size,
        )
        drawRect(
            brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black)),
            size = size,
        )

        // 滑块：白环 + 当前色内芯 + 极淡黑描边。白环保证落在任何底色上都读得出位置，
        // 内芯让用户一眼看到「取到的是这个颜色」。
        val radius = 11.dp.toPx()
        // 滑块中心夹在半径以内：取到 0% 饱和度或 100% 明度时，圆环不会被面板圆角裁掉半边
        val center = Offset(
            (saturation * size.width).coerceIn(radius, size.width - radius),
            ((1f - value) * size.height).coerceIn(radius, size.height - radius),
        )
        drawCircle(color = Color.White, radius = radius, center = center)
        drawCircle(
            color = Color(hsvColor(hue, saturation, value)),
            radius = radius - 4.dp.toPx(),
            center = center,
        )
        drawCircle(
            color = Color.Black.copy(alpha = 0.18f),
            radius = radius,
            center = center,
            style = Stroke(width = 1.dp.toPx()),
        )
    }
}

/** 色相 → 全饱和全明度颜色 */
private fun hueColor(hue: Float): Color = Color(hsvColor(hue, 1f, 1f))

/**
 * 色相条：24dp 胶囊轨道 + 白色滑块（内嵌当前色相）。
 *
 * 轨道厚度是有意加粗的：用户反馈原先 5dp 的细线既难看清色阶，也难用手指按住。
 * 整条 48dp 高，热区满足移动端最小触控目标；横向拖动与点按都直接改色相。
 */
@Composable
private fun HueBar(
    hue: Float,
    onHueChange: (Float) -> Unit,
) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            // 同取色板：报当前色相 + 提供可调动作，读屏用户不必依赖拖动像素
            .semantics {
                contentDescription = "色相"
                stateDescription = "色相 ${hue.toInt()} 度"
                progressBarRangeInfo = ProgressBarRangeInfo(hue, 0f..360f)
                customActions = listOf(
                    CustomAccessibilityAction("色相增加 15 度") {
                        onHueChange((hue + 15f) % 360f)
                        true
                    },
                    CustomAccessibilityAction("色相减少 15 度") {
                        onHueChange((hue - 15f + 360f) % 360f)
                        true
                    },
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    // 与绘制一致：轨道左右各留 13dp，手指落在端点时滑块中心也正好在端点
                    val inset = 13.dp.toPx()
                    val trackWidth = (size.width - inset * 2).coerceAtLeast(1f)
                    fun pickAt(position: Offset) {
                        onHueChange(((position.x - inset) / trackWidth).coerceIn(0f, 1f) * 360f)
                    }
                    pickAt(down.position)
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        pickAt(change.position)
                        change.consume()
                        if (!change.pressed) break
                    }
                }
            }
    ) {
        val trackHeight = 24.dp.toPx()
        val trackTop = (size.height - trackHeight) / 2f
        // 轨道两端各留出滑块半径：滑块中心走到端点时不会被画布裁掉
        val inset = 13.dp.toPx()
        val trackLeft = inset
        val trackWidth = (size.width - inset * 2).coerceAtLeast(1f)
        drawRoundRect(
            brush = Brush.horizontalGradient(
                colors = HueGradient,
                startX = trackLeft,
                endX = trackLeft + trackWidth,
            ),
            topLeft = Offset(trackLeft, trackTop),
            size = Size(trackWidth, trackHeight),
            cornerRadius = CornerRadius(trackHeight / 2f, trackHeight / 2f),
        )

        val center = Offset(
            trackLeft + (hue / 360f).coerceIn(0f, 1f) * trackWidth,
            size.height / 2f,
        )
        val radius = 13.dp.toPx()
        drawCircle(color = Color.White, radius = radius, center = center)
        drawCircle(
            color = hueColor(hue),
            radius = radius - 4.dp.toPx(),
            center = center,
        )
        drawCircle(
            color = Color.Black.copy(alpha = 0.18f),
            radius = radius,
            center = center,
            style = Stroke(width = 1.dp.toPx()),
        )
    }
}

/**
 * WCAG 相对亮度（sRGB 线性化后按 0.2126/0.7152/0.0722 加权），取值 0..1。
 *
 * 与 YIQ 感知亮度（0.299/0.587/0.114）不是同一个量：后者是「看起来多亮」，
 * 前者才是对比度公式里用的那个。自动墨色必须用它。
 *
 * 判据阈值 0.179 是「白字与近黑字对比度相等」的那个点：
 * 白字 (1.05)/(L+0.05) 与黑字 (L+0.05)/0.05 在 L≈0.179 处相交，
 * 交点两侧的对比度都 ≥ 4.58:1，因此按它二分会自动落在达标的半边。
 */
private fun relativeLuminance(color: Int): Float {
    fun linear(c: Int): Double {
        val v = (c and 0xFF) / 255.0
        return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }
    val r = linear(color shr 16)
    val g = linear(color shr 8)
    val b = linear(color)
    return (0.2126 * r + 0.7152 * g + 0.0722 * b).toFloat()
}
