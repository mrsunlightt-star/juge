package com.juge.app.ui.adjust

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.juge.app.CropImageHelper
import com.juge.app.ReminderWidgetProvider
import com.juge.app.data.AppPrefs
import com.juge.app.data.ImageScaleMode
import com.juge.app.data.QuoteText
import com.juge.app.data.UserColorPresets
import com.juge.app.data.WidgetStyle
import com.juge.app.ui.AppIcon
import com.juge.app.ui.AppIcons
import com.juge.app.ui.AppText
import com.juge.app.ui.BackgroundColorBlockedDialog
import com.juge.app.ui.ColorPickerDialog
import com.juge.app.ui.SaveOutcome
import com.juge.app.ui.usesProFeature
import com.juge.app.ui.main.WidgetSizeHint
import com.juge.app.ui.main.WidgetSizeHintDialog
import com.juge.app.ui.main.widgetSizeHintFor
import com.juge.app.ui.swipeBackToPage
import com.juge.app.ui.theme.AppTextRole
import com.juge.app.ui.theme.AppShape
import com.juge.app.ui.theme.AppMotion
import com.juge.app.ui.theme.AppSpacing
import com.juge.app.ui.theme.AppType
import com.juge.app.ui.theme.warningBg
import com.juge.app.ui.theme.warningInk
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdjustTabContent(
    isActivated: Boolean,
    /**
     * 桌面组件 id 列表：由 MainAppScreen 持有并在 ON_RESUME 刷新。
     * 这里不再另取快照——运行期增删组件时两份列表会各自为政
     */
    appWidgetIds: IntArray,
    selectedWidgetId: Int,
    selectedReminderId: Long,
    selectedStyle: WidgetStyle,
    selectedContent: String,
    /** 独立出处；与正文一起提交与落库，渲染在卡片底部一行小字 */
    selectedSource: String = "",
    onStyleStateChange: (WidgetStyle) -> Unit,
    onContentStateChange: (String) -> Unit,
    onSourceStateChange: (String) -> Unit = {},
    onSelectPreset: (Int, Long, WidgetStyle) -> Unit,
    onStyleChange: (Int, Long, QuoteText, WidgetStyle) -> SaveOutcome,
    onApplyToDesktop: (Int, Long, QuoteText, WidgetStyle) -> SaveOutcome,
    /** 非会员点「选择本地图片」时拉起付费墙（自定义背景图为 PRO 专属） */
    onRequestPro: () -> Unit,
    onOpenDoc: (String) -> Unit,
    /** 页面级右滑返回「跃然纸上」：普通区域与所有横向行统一由手势层接管 */
    onSwipeBack: () -> Unit,
    /** 下拉同步（B 方案：顶栏刷新搬进抽屉后保留的同链路入口） */
    onPullToSync: (() -> Unit)? = null,
    isSyncing: Boolean = false,
    /** 外层分段 pager：手势层用它的实时位移判断“这次拖动是否真的把页面推走了” */
    pagerState: PagerState,
    initiallyTutorialExpanded: Boolean = false
) {
    val context = LocalContext.current
    val widgetCount = appWidgetIds.size
    // 只要检测到过任一桌面组件，就把「已完成添加组件引导」永久记下：
    // 之后即使用户把组件全删掉，教程也不再回来——老用户不该反复看到首次上手说明。
    var widgetTutorialDone by remember {
        mutableStateOf(AppPrefs.isWidgetTutorialDone(context))
    }
    LaunchedEffect(widgetCount) {
        if (widgetCount > 0 && !widgetTutorialDone) {
            AppPrefs.setWidgetTutorialDone(context)
            widgetTutorialDone = true
        }
    }

    // 选图后打开图片弹窗（裁切 / 适应 / 平铺 / 拉伸都在弹窗里选）：
    // 用字符串保存 Uri，跨重建不丢弹窗
    var pendingCropUriString by rememberSaveable { mutableStateOf<String?>(null) }
    val pendingCropUri: Uri? = pendingCropUriString?.let(Uri::parse)
    val selectImageLauncher = rememberLauncherForActivityResult(
        // 优先走系统 Photo Picker：用户只交出选中的那一张，不必先授予整个相册的读取权限；
        // 低版本 Android 上 ActivityResultContracts 会自动回退到系统的文档选择器。
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            pendingCropUriString = uri.toString()
        }
    }

    // 折叠控制（从桌面快捷方式进入时默认展开，配合一键添加不可用时的引导）
    // 折叠状态跨重建保留：用户把教程收起来后转个屏又弹开，会以为没收住
    var isTutorialExpanded by rememberSaveable { mutableStateOf(initiallyTutorialExpanded) }

    // 颜色预设：内置色 + 用户自添加色；长按进入该栏的批量删除模式
    var fontColorPresets by remember { mutableStateOf(UserColorPresets.fontColors(context)) }
    var backgroundColorPresets by remember { mutableStateOf(UserColorPresets.backgroundColors(context)) }
    var textBackgroundColorPresets by remember { mutableStateOf(UserColorPresets.textBackgroundColors(context)) }
    var showFontColorPicker by remember { mutableStateOf(false) }
    var showBackgroundColorPicker by remember { mutableStateOf(false) }
    var showTextBackgroundColorPicker by remember { mutableStateOf(false) }
    var showBackgroundColorBlockedTip by remember { mutableStateOf(false) }
    // 色板删除模式：长按任一色块进入；点页面任意空白处退出（见下方 LazyColumn 的 pointerInput）
    var deleteColorSection by remember { mutableStateOf<ColorSection?>(null) }
    // 删除模式是一次临时操作态：系统返回键先退模式，而不是直接退出页面
    BackHandler(enabled = deleteColorSection != null) { deleteColorSection = null }
    var sizeHint by remember { mutableStateOf<WidgetSizeHint?>(null) }
    // 点了尺寸提示「知道了」后，同一组件、同一份偏差不再继续在底部挂「调整尺寸」。
    // 换组件或偏差本身变化（换风格 / 尺寸变了）时会重新提示。
    var acknowledgedSizeHint by remember(selectedWidgetId) { mutableStateOf<WidgetSizeHint?>(null) }
    // 全部风格页（补丁 4）：全屏网格，点选后回填并退出；落库仍走 onSelectPreset。
    var showStyleLibrary by rememberSaveable { mutableStateOf(false) }
    // 从哪个分类标题的「全部 N 款」进来：决定风格页初次打开的预选标签。
    var styleLibraryFilter by rememberSaveable { mutableStateOf(StyleFilter.ALL) }

    // 吸底保存条的状态源（补丁 2）：以「进入本页时的样式/正文」为基线，
    // 与当前值比较得出未确认的修改。保存成功后基线跟上，状态行回到「已保存」。
    // 刻意不新建一份「草稿」状态：现状每次微调都会落库并刷新桌面，草稿制反而增加
    // 「忘了应用」的风险（方案 §03 明确不做）。
    var savedStyle by remember(selectedWidgetId, selectedReminderId) { mutableStateOf(selectedStyle) }
    var savedContent by remember(selectedWidgetId, selectedReminderId) { mutableStateOf(selectedContent) }
    var savedSource by remember(selectedWidgetId, selectedReminderId) { mutableStateOf(selectedSource) }
    val unsavedChanges = remember(selectedStyle, selectedContent, selectedSource, savedStyle, savedContent, savedSource) {
        countChangedGroups(savedStyle, selectedStyle, savedContent, selectedContent, savedSource, selectedSource)
    }

    // 付费激活前选中会员风格 / 自定义背景图时，onStyleChange 只会返回 PREVIEW_ONLY，
    // 样式只活在内存里。激活成功后若不补一次真实落库，saveBarMode 会立刻因为
    // isActivated=true 落到 SYNCED，显示「已同步到桌面」，但桌面其实没变。
    // 这里在「未激活 → 已激活」的瞬间，把当前预览样式补保存一次（幂等，已保存也无害）。
    var wasActivated by rememberSaveable(selectedWidgetId, selectedReminderId) {
        mutableStateOf(isActivated)
    }
    LaunchedEffect(isActivated) {
        val justActivated = !wasActivated && isActivated
        wasActivated = isActivated
        if (!justActivated || !usesProFeature(selectedStyle)) return@LaunchedEffect
        when (onApplyToDesktop(
            selectedWidgetId,
            selectedReminderId,
            QuoteText(selectedContent, selectedSource),
            selectedStyle,
        )) {
            SaveOutcome.SAVED -> {
                savedStyle = selectedStyle
                savedContent = selectedContent
                savedSource = selectedSource
                val toast = if (selectedWidgetId != -1) {
                    "会员已生效，当前样式已同步到桌面"
                } else {
                    "会员已生效，当前样式已保存"
                }
                Toast.makeText(context, toast, Toast.LENGTH_SHORT).show()
            }
            SaveOutcome.REQUIRES_PRO, SaveOutcome.PREVIEW_ONLY -> Unit
        }
    }

    // 首屏入场编排：每张分区卡只在前 3 个里各播一次（滚走再滚回不重播）。
    // 只在首帧触发、滚动进入视口不触发——避免"滚动时条目不断弹入"的噪声。
    val enteredSections = remember { mutableSetOf<String>() }

    // 保存条状态提前算：列表末尾的页脚留白要按「条是否会出现」动态决定。
    // 自动收起后若仍保留 96dp，用户滚到底会看到一整条空白。
    val saveBarState = saveBarMode(
        style = selectedStyle,
        isActivated = isActivated,
        widgetId = selectedWidgetId,
        configId = selectedReminderId,
    )
    // 桌面组件尺寸和当前风格对不上时，「已同步」旁边唯一还值得点的动作是看调整建议。
    // 只在有真实桌面组件时计算：预览态没有可比较的宿主尺寸。
    // 用户点过「知道了」的那份提示视为已知，不再重复占用底部入口。
    val sizeMismatch = remember(selectedWidgetId, selectedStyle, acknowledgedSizeHint) {
        if (selectedWidgetId == -1) {
            false
        } else {
            val (widthDp, heightDp) = ReminderWidgetProvider.getWidgetSizeDp(context, selectedWidgetId)
            val hint = widgetSizeHintFor(selectedStyle, widthDp, heightDp)
            hint != null && hint != acknowledgedSizeHint
        }
    }
    val saveBarVisible = shouldShowSaveBar(unsavedChanges, saveBarState, sizeMismatch)

    // 补齐缩进：整页主体放进 Box，风格库作为同级的全屏覆盖层——
    // 若和列表放进同一个 Column，它会按剩余空间被压缩成 0 高（点进去像没反应）。
    Box(modifier = Modifier.fillMaxSize()) {
    Column(modifier = Modifier.fillMaxSize()) {
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
        isRefreshing = isSyncing,
        onRefresh = { onPullToSync?.invoke() },
        modifier = Modifier.weight(1f),
    ) {
    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxSize()
            .testTag("adjust_list")
            // 删除模式下点页面空白（卡片外的列表背景、卡片内非色块区域）都退出。
            //
            // 必须自己走指针循环、**只观察不消费**：`detectTapGestures` 会在 down 事件上
            // 抢占指针，挂到 LazyColumn 的父节点上会把整页滚动一起吃掉（只有删除模式下
            // 页面滚不动，退出模式后又正常）。这里只在「抬起时几乎没移动」时判定为轻触，
            // 拖动超过 touch slop 一律放行给列表。
            //
            // 判定放在 **Final** 阶段并检查是否已被消费：色块、删除符号、步进器这些
            // 可点击节点会在 Main 阶段消费抬起事件，此时不该算「点空白」。若在 Initial
            // 阶段判定，点删除符号后仍会把删除模式一起关掉，连续清理被打断。
            .pointerInput(deleteColorSection) {
                if (deleteColorSection != null) awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val slop = viewConfiguration.touchSlop
                    var traveled = 0f
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        traveled += change.positionChange().getDistance()
                        if (change.changedToUpIgnoreConsumed()) {
                            if (traveled <= slop && !change.isConsumed) deleteColorSection = null
                            break
                        }
                    }
                }
            }
            // 页面级右滑返回：只观察、不消费；普通区域与横向行（含行到边界后的
            // 继续右滑）统一判定。放在 padding 之前，左右留白里的右滑也能响应。
            .swipeBackToPage(pagerState, onSwipeBack)
            // 主面板已铺到屏幕底部，列表视口自己避让系统导航栏（面板纸面仍留在导航栏下面）
            .navigationBarsPadding()
            .padding(horizontal = AppSpacing.screen),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.sectionGap),
        flingBehavior = AppMotion.rememberAppFlingBehavior(),
    ) {
        // 1. 安卓桌面小组件添加指南（默认折叠）
        //    只在该机还没有任何桌面组件时出现：成功添加第一个组件后，用户已经走过
        //    这条路，教程自动收起离场，把首屏空间还给风格预览。
        if (widgetCount == 0 && !widgetTutorialDone) {
            item(key = "tutorial_card") {
                SectionEntrance(key = "tutorial_card", index = 0, entered = enteredSections) {
                    TutorialCard(
                        isExpanded = isTutorialExpanded,
                        fromShortcut = initiallyTutorialExpanded,
                        onToggleExpand = { isTutorialExpanded = !isTutorialExpanded }
                    )
                }
            }
        }

        // 仅在桌面未检测到任何组件时展示轻量警告提示
        // 2026-10 改版：去掉 1dp warningBorder，警示感由 warningBg 填充 + 琥珀字色表达，
        // 卡片内不再出现任何 1dp 描边。
        if (widgetCount == 0) {
            item(key = "no_widget_warning") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(warningBg, AppShape.button)
                        .padding(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(
                            res = AppIcons.warning,
                            contentDescription = null,
                            // 琥珀（premiumGold*）只表示付费；警示必须用 warning 三件套的字色，
                            // 否则同一条横幅里图标与文字是两种不同的琥珀。
                            tint = warningInk,
                            size = 16.dp,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        AppText(
                            text = "未检测到已放置桌面小组件。您可在下方进行“模拟预览设计”，添加后将自动应用！",
                            role = AppTextRole.body,
                            color = warningInk
                        )
                    }
                }
            }
        }

        // 2. 🎨 组件风格（先选风格，再到下方微调文字/字体/颜色等细节）
        item(key = "style_preset_card") {
            SectionEntrance(key = "style_preset_card", index = 1, entered = enteredSections) {
                StylePresetCard(
                    selectedStyle = selectedStyle,
                    selectedContent = selectedContent,
                    selectedSource = selectedSource,
                    isActivated = isActivated,
                    selectedWidgetId = selectedWidgetId,
                    selectedReminderId = selectedReminderId,
                    onSelectPreset = onSelectPreset,
                    onStyleStateChange = onStyleStateChange,
                    onStyleChange = onStyleChange,
                    onOpenStyleLibrary = { filter ->
                        styleLibraryFilter = filter
                        showStyleLibrary = true
                    },
                )
            }
        }

        // 3. ✍️ 文本内容与字形定制
        item(key = "text_style_card") {
            SectionEntrance(key = "text_style_card", index = 2, entered = enteredSections) {
                TextStyleCard(
                    selectedStyle = selectedStyle,
                    selectedContent = selectedContent,
                    selectedSource = selectedSource,
                    selectedWidgetId = selectedWidgetId,
                    selectedReminderId = selectedReminderId,
                    onStyleStateChange = onStyleStateChange,
                    onContentStateChange = onContentStateChange,
                    onSourceStateChange = onSourceStateChange,
                    onStyleChange = onStyleChange
                )
            }
        }

        // 4. 🎨 色彩与质感艺术
        item(key = "color_texture_card") {
            ColorTextureCard(
                selectedStyle = selectedStyle,
                selectedContent = selectedContent,
                selectedSource = selectedSource,
                selectedWidgetId = selectedWidgetId,
                selectedReminderId = selectedReminderId,
                fontColorPresets = fontColorPresets,
                backgroundColorPresets = backgroundColorPresets,
                onStyleStateChange = onStyleStateChange,
                onStyleChange = onStyleChange,
                onRequestAddFontColor = { showFontColorPicker = true },
                onRequestAddBackgroundColor = { showBackgroundColorPicker = true },
                onDeleteFontColor = { fontColorPresets = UserColorPresets.deleteFontColor(context, it) },
                onDeleteBackgroundColor = { backgroundColorPresets = UserColorPresets.deleteBackgroundColor(context, it) },
                onBackgroundColorBlocked = { showBackgroundColorBlockedTip = true },
                deleteSection = deleteColorSection,
                onDeleteSectionChange = { deleteColorSection = it },
                textBackgroundColorPresets = textBackgroundColorPresets,
                onRequestAddTextBackgroundColor = { showTextBackgroundColorPicker = true },
                onDeleteTextBackgroundColor = {
                    textBackgroundColorPresets = UserColorPresets.deleteTextBackgroundColor(context, it)
                },
            )
        }

        // 5. 🖼 物理形状与背景材质
        item(key = "shape_background_card") {
            ShapeBackgroundCard(
                isActivated = isActivated,
                selectedStyle = selectedStyle,
                selectedContent = selectedContent,
                selectedSource = selectedSource,
                selectedWidgetId = selectedWidgetId,
                selectedReminderId = selectedReminderId,
                onStyleStateChange = onStyleStateChange,
                onStyleChange = onStyleChange,
                onPickImage = {
                    selectImageLauncher.launch(
                        PickVisualMediaRequest(
                            ActivityResultContracts.PickVisualMedia.ImageOnly
                        )
                    )
                },
                onRequestPro = onRequestPro,
            )
        }

        item {
            // 只有保存条真的会出现时才留足它的高度 + 阴影余量，让最后一张卡片能滚到条上方；
            // 条自动收起后回落成普通底部留白，不再留下一条 96dp 的空带。
            // 协议、许可与备案入口已集中到「我的」页，这里不再挂页脚。
            Spacer(modifier = Modifier.height(if (saveBarVisible) 96.dp else 24.dp))
        }
    }
    }

    // 6. 保存修改并同步：键盘弹起时由宿主隐藏，让出正文输入区（见 AdjustSaveBarHost）
    // saveBarState / sizeMismatch 已在列表前算好（页脚留白要用）。
    // 自动落库的改动到这里就算「已应用」：先让保存条把「已同步 / 已保存」说清楚，
    // 停留 [SAVE_BAR_APPLIED_LINGER_MS] 后把基线跟上，条自动收起；下一次改设置再出现。
    // 预览态（会员风格 / 未绑定）没有自动落库路径，必须等用户显式「保存并应用」，
    // 不能替他们把基线推平，否则按钮会被误收走。
    LaunchedEffect(unsavedChanges, saveBarState, selectedStyle, selectedContent, selectedSource) {
        if (unsavedChanges == 0) return@LaunchedEffect
        if (saveBarState == SaveBarMode.PREVIEW_PRO ||
            saveBarState == SaveBarMode.PREVIEW_UNBOUND
        ) {
            return@LaunchedEffect
        }
        delay(SAVE_BAR_APPLIED_LINGER_MS)
        savedStyle = selectedStyle
        savedContent = selectedContent
        savedSource = selectedSource
    }
    AdjustSaveBarHost(
        unsavedChanges = unsavedChanges,
        mode = saveBarState,
        showSizeHintAction = sizeMismatch,
        onSave = {
            // 已同步时这颗按钮只负责「看调整建议」：改动早就落库了，不再重复写一次。
            // 只有预览态（会员风格 / 未绑定）才走真正的保存链路。
            if (saveBarState == SaveBarMode.SYNCED) {
                if (selectedWidgetId != -1) {
                    val (widthDp, heightDp) =
                        ReminderWidgetProvider.getWidgetSizeDp(context, selectedWidgetId)
                    widgetSizeHintFor(selectedStyle, widthDp, heightDp)?.let { sizeHint = it }
                }
                return@AdjustSaveBarHost
            }
            val outcome = onApplyToDesktop(
                selectedWidgetId,
                selectedReminderId,
                QuoteText(selectedContent, selectedSource),
                selectedStyle,
            )
            when (outcome) {
                SaveOutcome.SAVED -> {
                    savedStyle = selectedStyle
                    savedContent = selectedContent
                    savedSource = selectedSource
                    if (selectedWidgetId != -1) {
                        val (widthDp, heightDp) = ReminderWidgetProvider.getWidgetSizeDp(context, selectedWidgetId)
                        widgetSizeHintFor(
                            selectedStyle,
                            widthDp,
                            heightDp,
                        )?.let { sizeHint = it }
                    }
                    val toast = if (saveBarState == SaveBarMode.SYNCED) {
                        "✨ 样式已成功保存并同步至手机桌面！"
                    } else {
                        "已保存，放上桌面小组件后自动生效"
                    }
                    Toast.makeText(context, toast, Toast.LENGTH_SHORT).show()
                }
                // 付费拦截：付费墙已由上层弹出，基线保持不动，状态仍是「未确认」
                SaveOutcome.REQUIRES_PRO -> Unit
                // 预览态点了保存但没能落库（如尚未创建配置行）：给一次明确回执，不做假成功
                SaveOutcome.PREVIEW_ONLY -> {
                    Toast.makeText(context, "当前只能预览，请先录入一句金句", Toast.LENGTH_SHORT).show()
                }
            }
        },
    )
    }
    if (showStyleLibrary) {
        // 全屏页：用全屏 Dialog 而不是同层 Box——本组件活在页签 pager 里，
        // 同层绘制只能盖住抽屉，顶部插画与页签仍会露在外面（设计稿是全屏改版）。
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showStyleLibrary = false },
            properties = androidx.compose.ui.window.DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            StyleLibraryScreen(
                selectedStyle = selectedStyle,
                initialFilter = styleLibraryFilter,
                onApply = { preset ->
                    val withTuning = preset.withInheritedUserTuningFrom(selectedStyle)
                    previewOrApplyPreset(withTuning, isActivated, onStyleStateChange) {
                        onSelectPreset(selectedWidgetId, selectedReminderId, it)
                    }
                    showStyleLibrary = false
                },
                onDismiss = { showStyleLibrary = false },
            )
        }
        // 覆盖期间拦截系统返回键：先退出风格页，而不是直接退出定制页
        BackHandler { showStyleLibrary = false }
    }
    }

    // 背景图裁剪 + 颜色预设弹窗（状态留在本页，弹窗实现见 AdjustDialogs.kt）。
    BackgroundCropDialog(
        cropUri = pendingCropUri,
        selectedWidgetId = selectedWidgetId,
        // 画中世界的图片只铺进卡面里的图片容器，裁切按容器宽高比出图
        imageAspectShape = selectedStyle.shape,
        onDismiss = {
            pendingCropUriString = null
        },
        onConfirmed = { path, scaleMode ->
            // 旧背景图不在这里删：延后到新图真正落库时再删，避免用户中途取消后原图已丢
            val newStyle = selectedStyle.copy(
                backgroundImagePath = path,
                bgImageScaleMode = scaleMode,
            )
            onStyleStateChange(newStyle)
            onStyleChange(selectedWidgetId, selectedReminderId, QuoteText(selectedContent, selectedSource), newStyle)
            pendingCropUriString = null
        }
    )

    AddColorPresetDialog(
        show = showFontColorPicker,
        title = "添加字体颜色预设",
            initialColor = selectedStyle.fontColor,
            existingPresets = fontColorPresets,
            onDismiss = { showFontColorPicker = false },
        onNewColor = { fontColorPresets = UserColorPresets.addFontColor(context, it) }
    )

    AddColorPresetDialog(
        show = showBackgroundColorPicker,
        title = "添加背景颜色预设",
            initialColor = selectedStyle.backgroundColor,
            existingPresets = backgroundColorPresets,
            onDismiss = { showBackgroundColorPicker = false },
        onNewColor = { backgroundColorPresets = UserColorPresets.addBackgroundColor(context, it) }
    )

    AddColorPresetDialog(
        show = showTextBackgroundColorPicker,
        title = "添加文字背景颜色预设",
        // 当前是「无背景」（透明）时，取色弹窗从第一个不透明的内置色起步，
        // 否则 HSV 面板会以黑色为起点，不像在调文字底色
        initialColor = selectedStyle.textBackgroundColor.takeIf { android.graphics.Color.alpha(it) != 0 }
            ?: android.graphics.Color.parseColor(
                com.juge.app.data.ColorPresets.TEXT_BACKGROUND_COLORS.first {
                    android.graphics.Color.alpha(android.graphics.Color.parseColor(it)) != 0
                }
            ),
        existingPresets = textBackgroundColorPresets,
        onDismiss = { showTextBackgroundColorPicker = false },
        onNewColor = { textBackgroundColorPresets = UserColorPresets.addTextBackgroundColor(context, it) }
    )

    BackgroundColorBlockedDialog(
        show = showBackgroundColorBlockedTip,
        onDismiss = { showBackgroundColorBlockedTip = false }
    )

    // 只在用户最终点击「保存并应用到桌面小组件」后提示尺寸偏差，风格切换不打断。
    // 关闭弹窗（含点「知道了」）即视为用户已知，底部的「调整尺寸」入口一起收起。
    WidgetSizeHintDialog(show = sizeHint != null, hint = sizeHint) {
        acknowledgedSizeHint = sizeHint
        sizeHint = null
    }

}

/**
 * 个性定制页首屏分段入场：fade + 轻微上滑，按 [index] 交错 60ms。
 * [entered] 记录已播过的 key——滚走再滚回不重播；只对前 3 张卡生效。
 */
@Composable
private fun SectionEntrance(
    key: String,
    index: Int,
    entered: MutableSet<String>,
    content: @Composable () -> Unit,
) {
    val shouldAnimate = index < 3 && key !in entered
    if (shouldAnimate) SideEffect { entered.add(key) }
    val visibleState = remember(key) {
        MutableTransitionState(initialState = !shouldAnimate)
    }.apply { targetState = true }
    if (shouldAnimate) {
        LaunchedEffect(key) {
            delay(index * 60L)
            visibleState.targetState = true
        }
    }
    AnimatedVisibility(
        visibleState = visibleState,
        enter = slideInVertically(animationSpec = AppMotion.entrance()) { it / 5 } +
            fadeIn(animationSpec = AppMotion.entrance()),
    ) {
        content()
    }
}

/**
 * 保存条状态（补丁 2）：把「改了哪些设置」按用户能理解的组界数一数。
 *
 * 只报组数而不是字段数：一次拖动不透明度步进器会触发几十次字段变化，报「37 项未保存」
 * 只会让人以为坏了。组与界面上设置卡的划分一致——
 * 文字内容 / 字形 / 颜色与质感 / 形状 / 风格 / 背景图，一处改到就计 1。
 * 纯函数，便于单测。
 */
internal fun countChangedGroups(
    savedStyle: WidgetStyle,
    currentStyle: WidgetStyle,
    savedContent: String,
    currentContent: String,
    savedSource: String = "",
    currentSource: String = "",
): Int {
    var groups = 0
    if (savedContent != currentContent || savedSource != currentSource) groups++
    if (savedStyle.font != currentStyle.font ||
        savedStyle.fontSizeSp != currentStyle.fontSizeSp ||
        savedStyle.fontBold != currentStyle.fontBold ||
        savedStyle.fontItalic != currentStyle.fontItalic ||
        savedStyle.textAlign != currentStyle.textAlign ||
        savedStyle.verticalAlign != currentStyle.verticalAlign ||
        savedStyle.lineSpacingMultiplier != currentStyle.lineSpacingMultiplier ||
        savedStyle.letterSpacing != currentStyle.letterSpacing ||
        savedStyle.shadow != currentStyle.shadow
    ) {
        groups++
    }
    if (savedStyle.fontColor != currentStyle.fontColor ||
        savedStyle.textBackgroundColor != currentStyle.textBackgroundColor ||
        savedStyle.backgroundColor != currentStyle.backgroundColor ||
        savedStyle.backgroundOpacity != currentStyle.backgroundOpacity ||
        savedStyle.gradientColors != currentStyle.gradientColors ||
        savedStyle.gradientAngle != currentStyle.gradientAngle ||
        savedStyle.bgBlurRadius != currentStyle.bgBlurRadius ||
        savedStyle.bgScrimAlpha != currentStyle.bgScrimAlpha ||
        savedStyle.textureType != currentStyle.textureType
    ) {
        groups++
    }
    if (savedStyle.shape != currentStyle.shape ||
        savedStyle.cornerRadiusDp != currentStyle.cornerRadiusDp ||
        savedStyle.showCardShadow != currentStyle.showCardShadow ||
        savedStyle.cardBorderWidthDp != currentStyle.cardBorderWidthDp ||
        savedStyle.cardBorderColor != currentStyle.cardBorderColor
    ) {
        groups++
    }
    if (savedStyle.presetId != currentStyle.presetId ||
        savedStyle.presetImageResName != currentStyle.presetImageResName ||
        savedStyle.presetImageResNameSquare != currentStyle.presetImageResNameSquare
    ) {
        groups++
    }
    if (savedStyle.backgroundImagePath != currentStyle.backgroundImagePath ||
        savedStyle.bgImageScaleMode != currentStyle.bgImageScaleMode
    ) {
        groups++
    }
    return groups
}
