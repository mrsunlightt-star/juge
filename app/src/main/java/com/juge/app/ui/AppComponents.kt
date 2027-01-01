package com.juge.app.ui

import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.juge.app.ui.theme.textTertiary
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick as semanticsOnClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.juge.app.ui.theme.AppMotion
import com.juge.app.ui.theme.AppPalette
import kotlinx.coroutines.delay
import com.juge.app.ui.theme.AppShape
import com.juge.app.ui.theme.AppShadows
import com.juge.app.ui.theme.AppSpacing
import com.juge.app.ui.theme.AppType
import com.juge.app.ui.theme.appFontWeight
import com.juge.app.ui.theme.AppTextRole
import com.juge.app.ui.theme.TextRole
import com.juge.app.ui.theme.LocalAppDarkThemeProgress
import com.juge.app.ui.theme.accentBlue
import com.juge.app.ui.theme.cardBg
import com.juge.app.ui.theme.categoryChipSelected
import com.juge.app.ui.theme.borderBlue
import com.juge.app.ui.theme.dangerRed
import com.juge.app.ui.theme.selectBlue
import com.juge.app.ui.theme.surfaceSubtle
import com.juge.app.ui.theme.textGray
import com.juge.app.ui.theme.textPrimary

/**
 * 白色区块卡片：定制页的五个设置区块、教程卡片、跃然纸上的金句卡片共用。
 *
 * 统一项：16dp 圆角、低透明度弥散软阴影、16dp 内边距、12dp 行距；
 * 高度变化默认走 [AppMotion.resize]；嵌套展开控件可关闭，避免重复执行高度动画。
 *
 * **不再画 1dp 描边**（2026-10 改版）：卡片与页面的层次由「页面底 → 卡片 → 控件面」
 * 的微明度色阶表达（见 [com.juge.app.ui.theme.AppPalette]），配合软阴影；描边属于
 * 「画线分层」的旧语言，用户明确要求去掉。
 * [contentPadding] 放宽为 [PaddingValues]：金句卡片要「左右 16 / 上下 12」的非对称
 * 内边距（用户定档的整卡瘦身 ~10%），四边同值的 Dp 表达不了。
 */
@Composable
fun AppSectionCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(AppSpacing.cardPadding),
    animateSize: Boolean = true,
    /** 卡面底色：默认亮白；多选选中态传浅蓝，与 [AppFormRow] 的选中底同一色系 */
    containerColor: Color = cardBg,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = AppShape.card
    Card(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = AppShadows.card,
                shape = shape,
                clip = false,
                ambientColor = AppShadows.ambientShadow,
                spotColor = AppShadows.spotShadow,
            )
            .then(
                if (animateSize) {
                    Modifier.animateContentSize(animationSpec = AppMotion.resize)
                } else {
                    Modifier
                }
            ),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        shape = shape,
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.controlGap),
            content = content,
        )
    }
}

/**
 * 区块标题：**墨色文案**（图标已按产品要求去掉，只留文字层级）。
 * 2026-12 方案 B：蓝色只表示「可点」，分组标题不再用蓝色——否则"能点"的语义被稀释。
 */
@Composable
fun AppSectionHeader(title: String) {
    AppText(text = title, role = AppTextRole.sectionTitle)
}

/**
 * 设置分组（补丁 6 的去卡片化容器）。
 *
 * 与 [AppSectionCard] 的关系：内容排布完全一致（16dp 内边距 + 12dp 行距），
 * 区别只在「壳」——不发弥散阴影、不铺整块白底与 16dp 圆角，改为一条
 * 由分组标题引出的发丝线。目的不是省 4dp 像素，而是把「组件库式卡片堆砌」
 * 换成「纸面上的一组设置」：布局开销从每卡 32dp 内边距降到 28dp 标题行 + 线条，
 * 同样内容占得更矮，首屏能多看到一组控件。
 *
 * 触控热区与内部控件一律不变（48dp 约定照旧），只换外层容器。
 */
@Composable
fun AppSectionGroup(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    // 不自己加左右边距：调用方（AdjustTabContent 的 LazyColumn）已经按 [AppSpacing.screen]
    // 对齐过页面安全区，这里再补一次会把分组挤窄，也和风格行、金句条目的左缘对不上。
    Column(modifier = modifier.fillMaxWidth()) {
        AppText(text = title, role = AppTextRole.sectionTitle)
        Spacer(modifier = Modifier.height(AppSpacing.itemGap))
        Column(
            verticalArrangement = Arrangement.spacedBy(AppSpacing.controlGap),
            content = content,
        )
        Spacer(modifier = Modifier.height(16.dp))
        HorizontalDivider(color = borderBlue, thickness = 1.dp)
    }
}

/**
 * 无标题分组：只保留内容与底部发丝线。
 *
 * 定制页精简后（2026-12）去掉了「文本内容与字形定制 / 色彩与质感艺术 /
 * 物理形状与背景材质」三个标题——它们对用户没有信息量，只占高度。
 * 内容与分隔线必须与 [AppSectionGroup] 完全一致，否则去掉标题后间距会变。
 */
@Composable
fun AppSectionGroupPlain(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(AppSpacing.controlGap),
            content = content,
        )
        Spacer(modifier = Modifier.height(16.dp))
        HorizontalDivider(color = borderBlue, thickness = 1.dp)
    }
}

/** 控件标签：12sp 半粗、板岩灰 */
@Composable
fun AppSectionLabel(text: String, modifier: Modifier = Modifier) {
    AppText(
        text = text,
        role = AppTextRole.label,
        modifier = modifier,
    )
}

/**
 * 主操作按钮：明亮浅蓝填充 + 白色文字、12dp 圆角、48dp 最小高度、按压轻微缩放。
 * 全 App 的“保存/支付/确认/添加”都用这一颗，不再各自 setShadow + background。
 */
@Composable
fun AppPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    containerColor: Color = selectBlue,
    contentColor: Color = Color.White,
    textStyle: TextStyle = AppType.button,
    /** 可选的前置线性图标（如「+ 录入新句」），尺寸与间距按主按钮口径统一 */
    leadingIconRes: Int? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    Button(
        onClick = {
            onClick()
        },
        modifier = modifier
            .heightIn(min = 48.dp)
            .bouncyPress(interaction, enabled = enabled && !loading),
        enabled = enabled && !loading,
        shape = AppShape.button,
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = containerColor.copy(alpha = 0.45f),
            disabledContentColor = contentColor.copy(alpha = 0.8f),
        ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        interactionSource = interaction,
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                color = contentColor,
                strokeWidth = 2.dp,
            )
            Spacer(modifier = Modifier.width(8.dp))
        } else if (leadingIconRes != null) {
            AppIcon(
                res = leadingIconRes,
                contentDescription = null,
                tint = contentColor,
                size = 18.dp,
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(text = text, style = textStyle)
    }
}

/**
 * 次要操作按钮：**控件面填充、无描边**，和主按钮同高、同圆角。
 * 原来的「白底 1dp 细描边」改版后由明度台阶表达：按钮底比卡片深/浅一档（surfaceSubtle），
 * 不再画线；文字色仍可由调用方用 [contentColor] 指定（如链接蓝）。
 */
@Composable
fun AppSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentColor: Color = textGray,
) {
    val interaction = remember { MutableInteractionSource() }
    Button(
        onClick = {
            onClick()
        },
        modifier = modifier
            .heightIn(min = 48.dp)
            .bouncyPress(interaction, enabled = enabled),
        enabled = enabled,
        shape = AppShape.button,
        colors = ButtonDefaults.buttonColors(
            containerColor = surfaceSubtle,
            contentColor = contentColor,
            disabledContainerColor = surfaceSubtle.copy(alpha = 0.5f),
            disabledContentColor = contentColor.copy(alpha = 0.45f),
        ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        interactionSource = interaction,
    ) {
        Text(text = text, style = AppType.button)
    }
}

/** 危险操作按钮：与主按钮同形，只换颜色 */
@Composable
fun AppDangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    AppPrimaryButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        containerColor = dangerRed,
        // 夜间 dangerRed 提亮为红-400（否则红色文字在深底上不达标），白字只剩 2.8:1，
        // 换深墨字（与 Material 夜间 onPrimary=darkBg 同一约定，约 6.8:1）
        contentColor = lerp(
            Color.White,
            AppPalette.Dark.darkBg,
            LocalAppDarkThemeProgress.current,
        ),
    )
}

/** 文字按钮：链接色/灰色，统一 13sp */
@Composable
fun AppTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = textGray,
    enabled: Boolean = true,
    textStyle: TextStyle = AppType.link,
) {
    val interaction = remember { MutableInteractionSource() }
    TextButton(
        onClick = {
            onClick()
        },
        modifier = modifier.bouncyPress(interaction, enabled = enabled),
        enabled = enabled,
        interactionSource = interaction,
    ) {
        Text(text = text, style = textStyle, color = color)
    }
}

/**
 * 筛选胶囊：文字库分类、字体选择、图片填充模式共用。
 * **不画描边**：未选中用「亮白卡面」填充（与金句卡片同色，用户 2026-12 定档：
 * 分类胶囊不要浅灰底，要和文本栏一致的亮白），选中用浅蓝底白字，
 * 层次全部由明度与色相表达（2026-10 改版，用户要求去掉 1dp 边框）。
 *
 * 白底在近白抽屉上仍有可读性：抽屉是毛玻璃（日间 `drawerGlassBg` #F3F6F9），
 * 胶囊纯白仍亮一档，未选中文字用 `textGray`（白底 6.1:1）读得清；
 * 因此不再额外补描边或落影，否则又会回到「画线分层」的旧语言。
 */
@Composable
fun AppFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = AppType.chip,
    containerColor: Color = cardBg,
    /** 选中态填充色：默认主色靛蓝；金句分类标签可传 [categoryChipSelected] 统一日/夜底色 */
    selectedContainerColor: Color = selectBlue,
    /** 选中态文字色：默认白色；浅色选中底可传深墨色 */
    selectedContentColor: Color = Color.White,
    /** 选中底色块的圆角：分类条用 9dp，与顶部分段器的滑块同心 */
    shape: Shape = AppShape.chip,
) {
    val interaction = remember { MutableInteractionSource() }
    val background by animateColorAsState(
        targetValue = if (selected) selectedContainerColor else containerColor,
        animationSpec = AppMotion.color,
        label = "filterChipBackground",
    )
    val labelColor by animateColorAsState(
        targetValue = if (selected) selectedContentColor else textGray,
        animationSpec = AppMotion.color,
        label = "filterChipLabel",
    )
    // 自绘而不是 Material FilterChip：后者的按压前景会在选中变色之外再压暗一层，
    // 与 bouncyPress 的回弹叠在一起读成「变了两次色」。这里点按回执只由缩放承担。
    //
    // 外层 48dp 只负责触控热区，内层 32dp 才是可见胶囊：分类条本身高 48dp，
    // 视觉尺寸不变，但命中区从 32dp 补到 48dp。之前手指稍偏就点到隔壁分类。
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics {
                // 筛选胶囊是**互斥单选**（一次只能选一个分类），报 Checkbox 会让 TalkBack
                // 念成「勾选框」，与「单选」不符。真多选场景走 CheckChip（它才用 Checkbox）。
                role = Role.RadioButton
                this.selected = selected
                semanticsOnClick {
                    onClick()
                    true
                }
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                // 缩放要在 clip/background 外层：否则只缩文字，胶囊底色不动
                .bouncyPress(interaction)
                .clip(shape)
                .background(background)
                // 可见胶囊高度基准 32dp（原 Material FilterChip 的高度），
                // 但用 heightIn **最小**高度而不是固定高度：文字是 sp、会随系统字体缩放，
                // 写死 32dp 时 1.3x 下文字会被上下内边距截断。
                .heightIn(min = 32.dp)
                // 垂直内边距收到 4dp，把 32dp 高度尽量让给 16sp 文字
                .padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            Text(
                text = label,
                style = textStyle.copy(
                    fontWeight = if (selected) appFontWeight(FontWeight.Bold) else textStyle.fontWeight,
                ),
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 弹窗标题：18sp 加粗墨色 */
@Composable
fun AppDialogTitle(text: String, modifier: Modifier = Modifier) {
    AppText(
        text = text,
        role = AppTextRole.dialogTitle,
        modifier = modifier,
    )
}

/**
 * 子页面（页面型弹窗）统一头部：标题 + 右侧关闭。
 *
 * 取色、分类管理、协议全文、背景图裁剪等「有自己内容的子页面」一律用这颗头部，
 * 同一层级不再出现「X 图标 / '< 关闭' / 只有底部取消」三种收口方式；
 * 简单确认框（新增/删除确认）没有自己的内容，不需要 X，继续用底部取消按钮。
 */
@Composable
fun AppDialogHeader(title: String, onClose: (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppDialogTitle(title)
        if (onClose != null) {
            IconButton(onClick = onClose) {
                AppIcon(
                    res = AppIcons.close,
                    contentDescription = "关闭",
                    tint = textTertiary,
                    size = 20.dp,
                )
            }
        }
    }
}

/**
 * 语义文字：界面文字的统一入口。字号/字重/颜色由 [role] 一次给定
 * （见 [AppTextRole]），不要再用 `Text(style = …, color = …)` 手工配对。
 * [color] 只给极少数颜色随状态变化的场景覆写用，字级字重仍从角色取。
 */
@Composable
fun AppText(
    text: String,
    role: TextRole,
    modifier: Modifier = Modifier,
    color: Color? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    textAlign: TextAlign? = null,
) {
    Text(
        text = text,
        style = role.style,
        color = color ?: role.color,
        modifier = modifier,
        maxLines = maxLines,
        overflow = overflow,
        textAlign = textAlign,
    )
}

/**
 * 弹窗底板：20dp 圆角、白底、宽而淡的弥散阴影，统一弹窗的边界感；
 * API 31+ 上弹窗背后的 App 内容会被实时高斯模糊（iOS 式材质），低版本自动退化为纯压暗。
 *
 * - 宽度上限 420dp：`usePlatformDefaultWidth = false` 时平板上不会被拉成一整条横幅；
 * - [imePadding]：输入框获得焦点、键盘弹起时整块弹窗上移，不遮住底部按钮；
 * - [scrollable]：小屏 + 系统放大字号时内容可滚动；内部已有 LazyColumn 的弹窗不要开。
 */
@Composable
fun AppDialogSurface(
    modifier: Modifier = Modifier,
    contentPadding: Dp = 24.dp,
    scrollable: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    DialogBackdropBlur()
    Surface(
        modifier = modifier
            .padding(horizontal = 24.dp, vertical = 12.dp)
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .imePadding()
            .shadow(
                elevation = AppShadows.dialog,
                shape = AppShape.dialog,
                clip = false,
                ambientColor = AppShadows.ambientShadow,
                spotColor = AppShadows.spotShadow,
            ),
        shape = AppShape.dialog,
        color = cardBg,
    ) {
        Column(
            modifier = Modifier
                .padding(contentPadding)
                .then(
                    if (scrollable) {
                        Modifier.verticalScroll(rememberScrollState())
                    } else {
                        Modifier
                    }
                ),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.controlGap),
            content = content,
        )
    }
}

/**
 * 纵向滚动条（可拖动）：与滚动内容**同层绘制**的独立覆盖层，用法：
 *
 * ```
 * Box(modifier = Modifier.heightIn(max = …)) {
 *     Column(Modifier.fillMaxWidth().verticalScroll(state).padding(end = 14.dp)) { … }
 *     AppScrollbar(state, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
 * }
 * ```
 *
 * - 覆盖层在滚动容器**之外**：滑块画在视口坐标系里，不会随内容滚动被裁断（此前
 *   把 drawBehind 挂在 verticalScroll 之后的教训）；
 * - 正文需预留 `end` 内边距，滑块落在留白里，不压文字；
 * - 整条 24dp 触摸带支持按住上下拖动直接滚动内容（拖满一圈 = 滚完全程）；
 * - 内容不溢出（maxValue == 0）时滑块与拖动都不响应；
 * - **动效**：滚动/拖动时淡入，松手静止 [SCROLLBAR_FADE_DELAY_MS] 后淡出（iOS 同款行为），
 *   初始不显示——滚动条只在用户正在动的时候存在，不再常驻占视觉。
 */
@Composable
fun AppScrollbar(
    state: ScrollState,
    modifier: Modifier = Modifier,
    color: Color = textPrimary.copy(alpha = 0.55f), // 墨色 55%（夜色下随主文字转为霜白 55%）
    barWidth: Dp = 6.dp,
    touchWidth: Dp = 24.dp,
) {
    var viewportHeight by remember { mutableFloatStateOf(0f) }
    // 滚动条自身的「活动」判定：内容在滚（手势/惯性/程序滚动）或用户正按住滑块
    var dragging by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    val active = state.isScrollInProgress || dragging
    LaunchedEffect(active) {
        if (active) {
            visible = true
        } else {
            delay(SCROLLBAR_FADE_DELAY_MS)
            visible = false
        }
    }
    // 透明度过渡走 fast 档令牌：不再写 tween(200) 这种两头不靠的字面量
    val thumbAlpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = AppMotion.fast(),
        label = "scrollbarAlpha",
    )
    Box(
        modifier = modifier
            .onSizeChanged { viewportHeight = it.height.toFloat() }
            .pointerInput(state) {
                detectVerticalDragGestures(
                    onDragStart = { dragging = true },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false },
                ) { change, dragAmount ->
                    change.consume()
                    if (state.maxValue > 0 && viewportHeight > 0f) {
                        // 拖动条带全程 = 滚完全部内容
                        state.dispatchRawDelta(dragAmount * state.maxValue / viewportHeight)
                    }
                }
            }
            .drawBehind {
                if (state.maxValue <= 0 || thumbAlpha <= 0.01f) return@drawBehind
                val trackHeight = size.height
                val thumbHeight = (trackHeight * trackHeight / (trackHeight + state.maxValue))
                    .coerceIn(56.dp.toPx(), trackHeight)
                val progress = state.value.toFloat() / state.maxValue
                val bar = barWidth.toPx()
                val touch = touchWidth.toPx()
                drawRoundRect(
                    color = color.copy(alpha = color.alpha * thumbAlpha),
                    topLeft = Offset(touch - bar - 3.dp.toPx(), (trackHeight - thumbHeight) * progress),
                    size = Size(bar, thumbHeight),
                    cornerRadius = CornerRadius(bar / 2f, bar / 2f),
                )
            },
    )
}

/**
 * 全 App 弹窗统一挂载器：iOS 式缩放淡入（92% → 原尺寸，弹簧）、快速缩小淡出。
 *
 * 裸 `Dialog` 没有任何窗口动画，内容瞬间出现/消失；调用方 `showX = false` 时
 * Dialog 立即摘除，退出动画根本没机会播。这里把「逻辑可见」与「窗口存活」拆开：
 * 退出时窗口多活 [EXIT_MS]，动画播完才真正摘除。
 *
 * 与 [AppDialogSurface] 配对使用：`AppDialog(visible = showX, onDismissRequest = { showX = false })`
 */
@Composable
fun AppDialog(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    properties: DialogProperties = DialogProperties(),
    content: @Composable () -> Unit,
) {
    // 窗口实际存活 = 正在显示 或 退出动画未播完
    var windowAlive by remember { mutableStateOf(visible) }
    LaunchedEffect(visible) {
        if (visible) {
            windowAlive = true
        } else {
            // 等 exit 动画（fast 档 140ms）播完再摘窗口；多留 40ms 余量防丢帧截尾
            delay((EXIT_MS + 40).toLong())
            windowAlive = false
        }
    }
    if (windowAlive) {
        Dialog(onDismissRequest = onDismissRequest, properties = properties) {
            AnimatedVisibility(
                visible = visible,
                enter = fadeIn(tween(AppMotion.StandardMs)) +
                    scaleIn(
                        animationSpec = AppMotion.entrance(),
                        initialScale = 0.92f,
                        transformOrigin = TransformOrigin.Center,
                    ),
                exit = fadeOut(tween(AppMotion.FastMs)) +
                    scaleOut(
                        animationSpec = tween(AppMotion.FastMs, easing = AppMotion.easing),
                        targetScale = 0.96f,
                        transformOrigin = TransformOrigin.Center,
                    ),
                modifier = modifier,
            ) {
                content()
            }
        }
    }
}

/** 退出动画时长：与 AppMotion.fast() 一致 */
private val EXIT_MS = AppMotion.FastMs

/** 滚动静止后滚动条保持可见的时长，超过后淡出 */
private const val SCROLLBAR_FADE_DELAY_MS = 800L

/**
 * 点击回弹：按下缩到 [AppMotion.PressedScale]，松手后先弹到
 * [AppMotion.PressedReleaseOvershoot] 再落回 1——「按钮被触发」的落点反馈。
 *
 * **全 App 唯一的按压动效实现**：Material 按钮、自绘胶囊、色块、文字链接都走它。
 * 只在完整点击（Release）时回弹，拖走取消（Cancel）不弹；[enabled] = false 时完全不缩放。
 *
 * 这里不再提供「只缩不复位」的第二种变体（旧 pressScale 已删除）：它一个调用点都没有，
 * 留着只会让人以为存在两条按压路径。需要纯按压缩放时直接用 animateFloatAsState +
 * [AppMotion.press] 取值 [AppMotion.PressedScale]。
 */
@Composable
fun Modifier.bouncyPress(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
): Modifier {
    // 系统关掉动画时直接不缩放：可点性仍由 clickable 保证，只是不再播放位移。
    if (!AppMotion.systemAnimationsEnabled) return this
    var pressScale by remember { mutableFloatStateOf(1f) }
    val latestEnabled by rememberUpdatedState(enabled)
    LaunchedEffect(interactionSource) {
        interactionSource.interactions.collect { event ->
            when (event) {
                is PressInteraction.Press -> if (latestEnabled) {
                    // 新一轮按下：从当前值出发缩到按下比例
                    AnimationState(initialValue = pressScale).animateTo(
                        targetValue = AppMotion.PressedScale,
                        animationSpec = AppMotion.press,
                    ) {
                        pressScale = value
                    }
                }
                is PressInteraction.Release -> if (latestEnabled) {
                    // 松手先弹过 1，再落回 1：两段方向不同，必须分两次 animate，
                    // 单段弹簧只会在 0.97 与 1.03 之间来回，永远落不到 1。
                    AnimationState(initialValue = pressScale).animateTo(
                        targetValue = AppMotion.PressedReleaseOvershoot,
                        animationSpec = AppMotion.press,
                    ) {
                        pressScale = value
                    }
                    AnimationState(initialValue = pressScale).animateTo(
                        targetValue = 1f,
                        animationSpec = AppMotion.releaseBounce,
                    ) {
                        pressScale = value
                    }
                }
                is PressInteraction.Cancel -> {
                    AnimationState(initialValue = pressScale).animateTo(
                        targetValue = 1f,
                        animationSpec = AppMotion.press,
                    ) {
                        pressScale = value
                    }
                }
            }
        }
    }
    return scale(pressScale)
}

/**
 * iOS 分组列表（inset grouped）容器：白底圆角卡，配合 [AppFormRow] 使用。
 * 录入/编辑弹窗的分类单选、分类管理列表、协议入口等「设置页式」内容的统一底座。
 */
@Composable
fun AppFormGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(AppShape.swatch)
            .background(cardBg),
        content = content,
    )
}

/**
 * iOS 分组列表行：左侧标签、右侧勾选/控件，整行 44dp+ 可点。
 *
 * 按压反馈是 iOS 式的灰底高亮（surfaceSubtle 渐入），不是 Material 波纹——
 * 波纹在全宽行上会拉出一道矩形光晕，与圆角分组卡割裂。
 * [selected] 为 true 时右侧显示强调色对勾（iOS 单选行的惯例）。
 * [labelRole] 允许个别设置页（如分类管理）放大标签字号/字重，默认仍是正文角色。
 * [verticalPadding] 允许个别设置页收紧行高（分类管理要在一屏里多放一行），默认 12dp。
 * 行间不再画 1dp 分隔线（2026-10 改版）：分组的边界由圆角分组底 + 行内边距表达。
 */
@Composable
fun AppFormRow(
    label: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    labelRole: TextRole = AppTextRole.body,
    verticalPadding: Dp = 12.dp,
    /** 行内左右留白：分组卡里用默认值；在扁平分组（无卡片底）里传 0，与标题左缘对齐 */
    horizontalPadding: Dp = AppSpacing.cardPadding,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // 选中 = 浅蓝底（selectBlue 低透明度，与筛选胶囊选中态同色系）+ 右侧勾号；
    // 按压仍是全 app 统一的浅灰高亮，二者同帧叠加时选中色优先
    val background by animateColorAsState(
        targetValue = when {
            selected -> selectBlue.copy(alpha = 0.12f)
            pressed -> surfaceSubtle
            else -> Color.Transparent
        },
        animationSpec = AppMotion.color,
        label = "formRowBackground",
    )
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(background)
                .then(
                    if (onClick != null) {
                        Modifier.clickable(
                            interactionSource = interaction,
                            indication = null,
                        ) {
                            onClick()
                        }
                    } else {
                        Modifier
                    }
                )
                .padding(horizontal = horizontalPadding, vertical = verticalPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppText(
                text = label,
                role = labelRole,
                modifier = Modifier.weight(1f),
            )
            if (selected) {
                Spacer(modifier = Modifier.width(AppSpacing.iconGap))
                AppIcon(
                    res = AppIcons.check,
                    contentDescription = "已选择",
                    tint = accentBlue,
                    size = 20.dp,
                )
            }
            trailing()
        }
    }
}

/**
 * 弹窗背景实时模糊（iOS 式材质）：在 Compose Dialog 所在的 window 上开
 * FLAG_BLUR_BEHIND，让弹窗背后的 App 内容变成高斯模糊的背景层——弹窗因此
 * 「浮」在界面之上而不是把界面遮黑。只在 API 31+ 生效；系统无障碍关闭了
 * 「模糊效果」或设备不支持时静默退化为默认压暗，无需分支。
 */
@Composable
private fun DialogBackdropBlur() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val view = LocalView.current
    val density = LocalDensity.current
    LaunchedEffect(view) {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@LaunchedEffect
        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        window.attributes = window.attributes.also { attrs ->
            attrs.blurBehindRadius = with(density) { 24.dp.toPx() }.toInt()
        }
    }
}
