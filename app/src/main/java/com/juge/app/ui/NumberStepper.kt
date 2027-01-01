package com.juge.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.juge.app.ui.theme.AppMotion
import com.juge.app.ui.theme.AppTextRole
import com.juge.app.ui.theme.LocalAppDarkThemeProgress
import com.juge.app.ui.theme.TextRole
import com.juge.app.ui.theme.accentBlue
import com.juge.app.ui.theme.borderBlue
import com.juge.app.ui.theme.cardBg
import com.juge.app.ui.theme.categoryChipSelected
import com.juge.app.ui.theme.disabledGray
import com.juge.app.ui.theme.rememberAppHaptics
import com.juge.app.ui.theme.selectBlue
import kotlinx.coroutines.delay

/** 长按开始连发前的等待，和系统长按阈值接近 */
private const val STEP_REPEAT_DELAY_MS = 420L

/** 连发间隔：约 14 步/秒，视觉上能跟上，又不会一步跨太多 */
private const val STEP_REPEAT_INTERVAL_MS = 70L

/**
 * 连发期间**触感**的最小间隔：约 7 下/秒。
 *
 * 14 步/秒若逐格都震，即便强度已经压到最低，手指也会把一串轻震读成连续的「嗡」——
 * 那是音效，不是刻度。人类的触觉分辨上限大约在 5–10 下/秒，取 7 下/秒：
 * 数值照旧每 70ms 前进一步（画面跟手），触感只按这个间隔补一下，
 * 读起来仍是「一格一格」，但不会糊成一片。
 */
private const val STEP_REPEAT_HAPTIC_INTERVAL_MS = 140L

/** 按下时视觉圆钮的缩放：比全局按钮的 0.97 更明显一点——它只有 34dp，动作小了看不出来 */
private const val STEP_BUTTON_PRESSED_SCALE = 0.9f

/**
 * 行内文字统一样式：关闭字体自带的顶部填充。
 *
 * 各角色样式的 lineHeight 都大于 fontSize，Compose 默认把额外行高全部垫在
 * 第一行上方，文字会显得比右侧 48dp 圆钮「下沉」半格（视觉重心偏低）；
 * includeFontPadding = false 让额外空间上下均分，文字视觉中心与圆钮中心对齐。
 */
private fun tightVertical(role: TextRole): TextStyle = role.style.copy(
    platformStyle = PlatformTextStyle(includeFontPadding = false),
)

/**
 * 数值行 + 步进器：「标签 …… − 当前值 +」。
 *
 * 「个性定制」页不再使用横向滑条：滑条在越过 touch slop 后会吃掉横向位移，
 * 和页面级「右滑返回跃然纸上」天然冲突。这里改成纯点击控件——点一下走一步，
 * 长按 `−/+` 连续调整，页面里任何位置右滑都不再需要给滑条让路。
 *
 * **指尖回执**：这是全 App 唯一有触感的地方（别处一律不震，见 `AppHaptics`）。
 * 分两层给，两者同时到，缺一样都会读成「点了没反应」：
 * - 每走一格：一下最轻的 `haptics.tick()`——值跨档了才震，按下去没改值就不震；
 * - 按下 / 调整中：内侧 34dp 圆钮缩到 0.9、底色加深一档，右侧数值转强调蓝。
 *
 * @param format 当前值的展示文案（含单位，如 `30 sp`、`85%`）
 * @param snap 把浮点运算结果吸附到合法格点，避免 1.2000001 这类值
 */
@Composable
fun AppNumberStepperRow(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    step: Float,
    format: (Float) -> String,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** 不可调整时在右侧替代步进器显示的说明（例如「此形状无需调整」） */
    disabledHint: String? = null,
    snap: (Float) -> Float = { it },
    decrementDescription: String = "减小$label",
    incrementDescription: String = "增大$label",
) {
    // 端点用半格判定：当前值是 0.05 之类的不在格点上时，减到下限仍可用一次
    val canDecrement = enabled && value > valueRange.start + step / 2f
    val canIncrement = enabled && value < valueRange.endInclusive - step / 2f

    // 本行是否正有一根手指按在 −/+ 上：数值文字据此换强调色
    var adjusting by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val labelRole = AppTextRole.label
        Text(
            text = label,
            style = tightVertical(labelRole),
            color = labelRole.color,
            modifier = Modifier
                // 标签与分组标签 / 分区标题同一条左缘：不另加缩进。
                // （此前按胶囊文字起点缩进 12dp，会让字号/行距/字间距三行比
                // 外框圆角、背景不透明度两行更靠右，整页左缘参差不齐。）
                .weight(1f),
        )
        if (!enabled && disabledHint != null) {
            val hintRole = AppTextRole.caption
            Text(
                text = disabledHint,
                style = tightVertical(hintRole),
                color = hintRole.color,
                modifier = Modifier.padding(end = 4.dp),
            )
        } else {
            StepButton(
                enabled = canDecrement,
                contentDescription = decrementDescription,
                isPlus = false,
                onPressChange = { adjusting = it },
                onStep = {
                    onValueChange(snap((value - step).coerceIn(valueRange.start, valueRange.endInclusive)))
                },
            )
            val valueRole = AppTextRole.bodyStrong
            // 调整中数值换成强调蓝：长按连发时视线在这里，颜色是「正在生效」的即时回执
            val valueColor by animateColorAsState(
                targetValue = if (adjusting) accentBlue else valueRole.color,
                animationSpec = AppMotion.color,
                label = "stepperValueColor",
            )
            Text(
                text = format(value),
                style = tightVertical(valueRole),
                color = valueColor,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier
                    .widthIn(min = 74.dp)
                    .padding(horizontal = 2.dp),
            )
            // 右侧「+」的可见圆钮直径 34dp，在 48dp 热区里居中，天然比内容右缘缩进 7dp。
            // 整颗按钮右移 7dp 让可见圆钮贴齐内容右缘——与色板末尾的「+」方块同一条右缘；
            // 48dp 热区保持原尺寸，多出的 7dp 落在页面留白里，不裁切、不越界。
            Box(modifier = Modifier.offset(x = 7.dp)) {
                StepButton(
                    enabled = canIncrement,
                    contentDescription = incrementDescription,
                    isPlus = true,
                    onPressChange = { adjusting = it },
                    onStep = {
                        onValueChange(snap((value + step).coerceIn(valueRange.start, valueRange.endInclusive)))
                    },
                )
            }
        }
    }
}

/**
 * 单颗步进按钮：48dp 触控热区 + 34dp 视觉圆钮；短按走一步，长按连发。
 *
 * 用 [clickable] 的按下状态做长按计时，而不是另写 pointerInput：
 * 这样拖动取消、无障碍点击、水波纹语义都由标准按钮行为兜住——手指横向拖动时
 * clickable 会取消点击，不会误改数值，页面 pager 仍能拿到这次右滑。
 *
 * 触感只挂「走了一格」这一个时机：值没变就不震。按下去有没有被接住，由
 * 圆钮缩放 + 底色变化 + 数值转色三道视觉回执表达——这三样在手指落下的那一帧就到，
 * 比等 onClick 还快。
 *
 * 加减号走 [PlusMinusGlyph]（与颜色添加按钮共用同一套笔画）。
 */
@Composable
private fun StepButton(
    enabled: Boolean,
    contentDescription: String,
    isPlus: Boolean,
    onPressChange: (Boolean) -> Unit,
    onStep: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val latestOnStep by rememberUpdatedState(onStep)
    val latestOnPressChange by rememberUpdatedState(onPressChange)
    val haptics = rememberAppHaptics()
    var repeating by remember { mutableStateOf(false) }

    // 交互事件统一在这一处处理：按下回报本行（数值文字换强调色）、并立刻给一下触感；
    // 抬起/取消回报本行复位。
    //
    // 为什么挂在交互事件上而不是 pressed 的派生态上：取消路径上 pressed 未必来得及回调，
    // 数值文字会卡在强调色里。
    //
    // **Release 只复位本行状态，绝不动 [repeating]。** [repeating] 由 onClick 清；
    // 在这里提前清掉，长按连发后正常松手会被 onClick 当成「没连发过」多补一步
    // （实测 31→32，见 .scratch/adjust-tap-latency/spec.md）。只有真正被取消的
    // 手势才复位它——那条路径没有 onClick 来清，旗标会泄漏到下一次点击。
    LaunchedEffect(interaction) {
        interaction.interactions.collect { event ->
            when (event) {
                // 按下当场就换文字色：靠 pressed 的派生态会晚一帧，快速点击看不到
                is PressInteraction.Press -> latestOnPressChange(true)
                is PressInteraction.Release -> latestOnPressChange(false)
                is PressInteraction.Cancel -> {
                    latestOnPressChange(false)
                    repeating = false
                }
            }
        }
    }

    LaunchedEffect(pressed, enabled) {
        if (!pressed || !enabled) return@LaunchedEffect
        repeating = false
        delay(STEP_REPEAT_DELAY_MS)
        repeating = true
        // 初值给满间隔：连发第一格立刻震一下（手指按住 420ms 才等到这一格，
        // 这一下是「开始连发了」的回执），之后按 [STEP_REPEAT_HAPTIC_INTERVAL_MS] 限流。
        // 初值给 0 会让前两格静音，读起来像「按住了没反应」。
        var sinceLastTick = STEP_REPEAT_HAPTIC_INTERVAL_MS
        while (true) {
            latestOnStep()
            if (sinceLastTick >= STEP_REPEAT_HAPTIC_INTERVAL_MS) {
                haptics.tick()
                sinceLastTick = 0L
            }
            delay(STEP_REPEAT_INTERVAL_MS)
            sinceLastTick += STEP_REPEAT_INTERVAL_MS
        }
    }

    // 视觉圆钮：日间静息态纯白底 + 1dp borderBlue 描边（与未选中选项按钮、输入框同一套语言），
    // 夜间保留原深色 cardBg。两枚同款圆钮 + 主色号：步进是微调动作，不抢主按钮注意力。
    val isDark = LocalAppDarkThemeProgress.current >= 0.5f
    val restingBg = if (isDark) cardBg else Color.White
    val background by animateColorAsState(
        targetValue = when {
            !enabled -> restingBg.copy(alpha = 0.45f)
            pressed -> selectBlue.copy(alpha = 0.22f)
            else -> restingBg
        },
        animationSpec = AppMotion.color,
        label = "stepButtonBackground",
    )
    val outlineColor by animateColorAsState(
        targetValue = if (enabled) borderBlue else disabledGray.copy(alpha = 0.45f),
        animationSpec = AppMotion.color,
        label = "stepButtonOutline",
    )
    // 按下时圆钮微缩：0.9 比全局按钮的 0.97 狠一档，34dp 的小圆钮动作小了看不见
    val buttonScale by animateFloatAsState(
        targetValue = if (pressed && enabled) STEP_BUTTON_PRESSED_SCALE else 1f,
        animationSpec = AppMotion.press,
        label = "stepButtonScale",
    )
    // 「＋」「−」符号用与「录入新句」主按钮同色的 categoryChipSelected（#3D7BA8）；
    // 圆钮底色、灰色描边、按下/禁用回执全部保持原样。
    val tint = if (enabled) categoryChipSelected else disabledGray

    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
            ) {
                // 长按已经连发过，松手不再补一步
                if (!repeating) {
                    latestOnStep()
                    haptics.tick()
                }
                repeating = false
            }
            .semantics {
                this.contentDescription = contentDescription
                role = Role.Button
                if (!enabled) disabled()
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .scale(buttonScale)
                .clip(CircleShape)
                .background(background)
                .border(if (isDark) 0.5.dp else 1.dp, outlineColor, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            PlusMinusGlyph(
                isPlus = isPlus,
                color = tint,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
