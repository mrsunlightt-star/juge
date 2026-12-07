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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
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
import com.juge.app.data.UserColorPresets
import com.juge.app.data.WidgetStyle
import com.juge.app.ui.AppText
import com.juge.app.ui.AppPrimaryButton
import com.juge.app.ui.BackgroundColorBlockedDialog
import com.juge.app.ui.ColorPickerDialog
import com.juge.app.ui.SaveOutcome
import com.juge.app.ui.legal.LegalFooter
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
import com.juge.app.ui.theme.premiumGoldDeep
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
    onStyleStateChange: (WidgetStyle) -> Unit,
    onContentStateChange: (String) -> Unit,
    onSelectPreset: (Int, Long, WidgetStyle) -> Unit,
    onStyleChange: (Int, Long, String, WidgetStyle) -> SaveOutcome,
    onApplyToDesktop: (Int, Long, String, WidgetStyle) -> SaveOutcome,
    /** 非会员点「选择本地图片」时拉起付费墙（自定义背景图为 PRO 专属） */
    onRequestPro: () -> Unit,
    onOpenDoc: (String) -> Unit,
    /** 页面级右滑返回「跃然纸上」：普通区域与所有横向行统一由手势层接管 */
    onSwipeBack: () -> Unit,
    /** 外层分段 pager：手势层用它的实时位移判断“这次拖动是否真的把页面推走了” */
    pagerState: PagerState,
    initiallyTutorialExpanded: Boolean = false
) {
    val context = LocalContext.current
    val widgetCount = appWidgetIds.size

    // 待裁剪图片也要跨重建：去相册选完图、回来时若 Activity 被系统回收，
    // 用 remember 的话裁剪弹窗会凭空消失，用户得重新选一次。
    var pendingCropUriString by rememberSaveable { mutableStateOf<String?>(null) }
    val pendingCropUri: Uri? = pendingCropUriString?.let(Uri::parse)
    // 第二张图（只有双栏杂志用得上）：它走同一条裁剪链路，但结果写进 secondaryImagePath，
    // 所以「这次裁剪是给哪一窗选的」必须和 uri 一起记住——两个 launcher 共用一个弹窗状态时，
    // 只留一个 pendingCropUri 会把右侧选的图写进左侧。
    var pendingCropSlotName by rememberSaveable { mutableStateOf(ImageSlot.PRIMARY.name) }
    val pendingCropSlot: ImageSlot = runCatching { ImageSlot.valueOf(pendingCropSlotName) }
        .getOrDefault(ImageSlot.PRIMARY)
    val selectImageLauncher = rememberLauncherForActivityResult(
        // 优先走系统 Photo Picker：用户只交出选中的那一张，不必先授予整个相册的读取权限；
        // 低版本 Android 上 ActivityResultContracts 会自动回退到系统的文档选择器。
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            pendingCropSlotName = ImageSlot.PRIMARY.name
            pendingCropUriString = uri.toString()
        }
    }
    val selectSecondaryImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            pendingCropSlotName = ImageSlot.SECONDARY.name
            pendingCropUriString = uri.toString()
        }
    }

    // 折叠控制（从桌面快捷方式进入时默认展开，配合一键添加不可用时的引导）
    // 折叠状态跨重建保留：用户把教程收起来后转个屏又弹开，会以为没收住
    var isTutorialExpanded by rememberSaveable { mutableStateOf(initiallyTutorialExpanded) }

    // 颜色预设：内置色 + 用户自添加色；长按进入该栏的批量删除模式
    var fontColorPresets by remember { mutableStateOf(UserColorPresets.fontColors(context)) }
    var backgroundColorPresets by remember { mutableStateOf(UserColorPresets.backgroundColors(context)) }
    var showFontColorPicker by remember { mutableStateOf(false) }
    var showBackgroundColorPicker by remember { mutableStateOf(false) }
    var showBackgroundColorBlockedTip by remember { mutableStateOf(false) }
    // 色板删除模式：长按任一色块进入；点页面任意空白处退出（见下方 LazyColumn 的 pointerInput）
    var deleteColorSection by remember { mutableStateOf<ColorSection?>(null) }
    // 删除模式是一次临时操作态：系统返回键先退模式，而不是直接退出页面
    BackHandler(enabled = deleteColorSection != null) { deleteColorSection = null }
    var sizeHint by remember { mutableStateOf<WidgetSizeHint?>(null) }

    // 首屏入场编排：每张分区卡只在前 3 个里各播一次（滚走再滚回不重播）。
    // 只在首帧触发、滚动进入视口不触发——避免"滚动时条目不断弹入"的噪声。
    val enteredSections = remember { mutableSetOf<String>() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("adjust_list")
            // 删除模式下点页面空白（卡片外的列表背景、卡片内非色块区域）都退出。
            // 色块与删除符号的点击由子节点消费，不会冒泡到这里。
            //
            // 必须自己走指针循环、**只观察不消费**：`detectTapGestures` 会在 down 事件上
            // 抢占指针，挂到 LazyColumn 的父节点上会把整页滚动一起吃掉（只有删除模式下
            // 页面滚不动，退出模式后又正常）。这里只在「抬起时几乎没移动」时判定为轻触，
            // 拖动超过 touch slop 一律放行给列表。
            .pointerInput(deleteColorSection) {
                if (deleteColorSection != null) awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val slop = viewConfiguration.touchSlop
                    var traveled = 0f
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        traveled += change.positionChange().getDistance()
                        if (change.changedToUpIgnoreConsumed()) {
                            if (traveled <= slop) deleteColorSection = null
                            break
                        }
                    }
                }
            }
            // 页面级右滑返回：只观察、不消费；普通区域与横向行（含行到边界后的
            // 继续右滑）统一判定。放在 padding 之前，左右留白里的右滑也能响应。
            .swipeBackToPage(pagerState, onSwipeBack)
            .padding(horizontal = AppSpacing.screen)
            .imePadding(),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.sectionGap),
        flingBehavior = AppMotion.rememberAppFlingBehavior(),
    ) {
        // 1. 国产手机桌面小组件添加指南 (默认折叠)
        item(key = "tutorial_card") {
            SectionEntrance(key = "tutorial_card", index = 0, entered = enteredSections) {
                TutorialCard(
                    isExpanded = isTutorialExpanded,
                    fromShortcut = initiallyTutorialExpanded,
                    onToggleExpand = { isTutorialExpanded = !isTutorialExpanded }
                )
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
                        Icon(Icons.Default.Warning, contentDescription = null, tint = premiumGoldDeep, modifier = Modifier.size(16.dp))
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
                    isActivated = isActivated,
                    selectedWidgetId = selectedWidgetId,
                    selectedReminderId = selectedReminderId,
                    onSelectPreset = onSelectPreset,
                    onStyleStateChange = onStyleStateChange,
                    onStyleChange = onStyleChange
                )
            }
        }

        // 3. ✍️ 文本内容与字形定制
        item(key = "text_style_card") {
            SectionEntrance(key = "text_style_card", index = 2, entered = enteredSections) {
                TextStyleCard(
                    selectedStyle = selectedStyle,
                    selectedContent = selectedContent,
                    selectedWidgetId = selectedWidgetId,
                    selectedReminderId = selectedReminderId,
                    onStyleStateChange = onStyleStateChange,
                    onContentStateChange = onContentStateChange,
                    onStyleChange = onStyleChange
                )
            }
        }

        // 4. 🎨 色彩与质感艺术
        item(key = "color_texture_card") {
            ColorTextureCard(
                selectedStyle = selectedStyle,
                selectedContent = selectedContent,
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
            )
        }

        // 5. 🖼 物理形状与背景材质
        item(key = "shape_background_card") {
            ShapeBackgroundCard(
                isActivated = isActivated,
                selectedStyle = selectedStyle,
                selectedContent = selectedContent,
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
                onPickSecondaryImage = {
                    selectSecondaryImageLauncher.launch(
                        PickVisualMediaRequest(
                            ActivityResultContracts.PickVisualMedia.ImageOnly
                        )
                    )
                },
                onRequestPro = onRequestPro,
            )
        }

        // 6. 保存修改并同步按钮
        item {
            AppPrimaryButton(
                text = "保存并应用到桌面小组件",
                onClick = {
                    val outcome = onApplyToDesktop(selectedWidgetId, selectedReminderId, selectedContent, selectedStyle)
                    if (outcome == SaveOutcome.SAVED) {
                        if (selectedWidgetId != -1) {
                            val (widthDp, heightDp) = ReminderWidgetProvider.getWidgetSizeDp(context, selectedWidgetId)
                            widgetSizeHintFor(
                                selectedStyle,
                                widthDp,
                                heightDp,
                            )?.let { sizeHint = it }
                        }
                        Toast.makeText(context, "✨ 样式已成功保存并同步至手机桌面！", Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        item {
            LegalFooter(onOpenDoc)
        }

        item {
            Spacer(modifier = Modifier.height(40.dp))
        }
    }

    // 背景图裁剪 + 颜色预设弹窗（状态留在本页，弹窗实现见 AdjustDialogs.kt）。
    // 两个图片槽位共用一个弹窗：双栏杂志左右两窗等大、裁切比例都是 0.885，
    // 因此不需要按槽位换 aspectOverride，只需记住「这次裁的是哪一窗」。
    BackgroundCropDialog(
        cropUri = pendingCropUri,
        selectedWidgetId = selectedWidgetId,
        // 画中世界的图片只铺进卡面里的图片容器，裁切按容器宽高比出图
        imageAspectShape = selectedStyle.shape,
        onDismiss = {
            pendingCropUriString = null
        },
        onCropped = { path ->
            // 旧背景图不在这里删：延后到新图真正落库时再删，避免用户中途取消后原图已丢
            val newStyle = when (pendingCropSlot) {
                ImageSlot.PRIMARY -> selectedStyle.withCroppedBackgroundImage(path)
                // 右窗的图与左窗同一条链路（裁切比例也相同），只是写进另一个字段
                ImageSlot.SECONDARY -> selectedStyle.withCroppedSecondaryImage(path)
            }
            onStyleStateChange(newStyle)
            onStyleChange(selectedWidgetId, selectedReminderId, selectedContent, newStyle)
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

    BackgroundColorBlockedDialog(
        show = showBackgroundColorBlockedTip,
        onDismiss = { showBackgroundColorBlockedTip = false }
    )

    // 只在用户最终点击「保存并应用到桌面小组件」后提示尺寸偏差，风格切换不打断。
    WidgetSizeHintDialog(show = sizeHint != null, hint = sizeHint) { sizeHint = null }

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
