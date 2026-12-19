package com.juge.app.ui.main

import android.content.Context
import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.juge.app.CropImageHelper
import com.juge.app.BuildConfig
import com.juge.app.JugeApplication
import com.juge.app.ReminderWidgetProvider
import com.juge.app.data.AppFontSize
import com.juge.app.data.AppPrefs
import com.juge.app.data.Category
import com.juge.app.data.DbHelper
import com.juge.app.data.QuoteImportFile
import com.juge.app.data.QuoteImportFileTooLargeException
import com.juge.app.data.QuoteMarkdownImporter
import com.juge.app.data.QuoteMarkdownExporter
import com.juge.app.data.QuoteText
import com.juge.app.data.Reminder
import com.juge.app.data.ThemeMode
import com.juge.app.data.TrialManager
import com.juge.app.data.WidgetConfig
import com.juge.app.data.WidgetStyle
import com.juge.app.pay.ProProduct
import com.juge.app.pay.PayFlow
import com.juge.app.pay.WebCheckout
import com.juge.app.ui.AppIcons
import com.juge.app.ui.PreviewMetrics
import com.juge.app.ui.SaveOutcome
import com.juge.app.ui.animateToPageOnUserInput
import com.juge.app.ui.requiresProForDesktop
import com.juge.app.ui.swipeBackChrome
import com.juge.app.ui.swipeBackToPage
import com.juge.app.ui.swipeForwardToPage
import com.juge.app.ui.adjust.AdjustTabContent
import com.juge.app.ui.adjust.SaveBarMode
import com.juge.app.ui.theme.AppShape
import com.juge.app.ui.theme.AppSpacing
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.hazeEffect
import com.juge.app.ui.theme.drawerGlassBg
import com.juge.app.ui.theme.drawerGlassTint
import com.juge.app.ui.theme.sheetBg
import com.juge.app.ui.theme.sheetHandle
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

/** 半页兜底吸附的静默判定：位移停止这么久、且没有手指/动画，才认为真的停在了半页 */
private const val PAGE_SETTLE_DEBOUNCE_MS = 120L

private data class QuoteImportOutcome(
    val message: String,
    val categories: List<Category>? = null,
    val reminders: List<Reminder>? = null,
)

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalHazeApi::class
)
@Composable
fun MainAppScreen(
    dbHelper: DbHelper,
    trialManager: TrialManager,
    activity: ComponentActivity,
    startOnActivate: Boolean,
    targetEditConfigId: Long,
    /**
     * 网页付款后由深度链接带回的一次性 token。
     *
     * 非空时本屏负责兑换并激活（见下方 LaunchedEffect）。用 State 而不是普通参数：
     * 用户可能在 App 已运行的情况下被浏览器唤起（singleTask → onNewIntent），
     * 那时本屏不会重建，只有观察到值变化才能触发。
     */
    webToken: String? = null,
    /**
     * token 已兑换（成功、失败、或确认无需兑换）后回调，由持有方清空。
     *
     * 必须清空的原因：兑换接口按来源 IP 限流（每分钟 60 次）。留着不清，每次重组
     * （切换页签、任何状态变化）都会重新进入 LaunchedEffect 发起请求，
     * 几秒内就能把配额打满，反而把真正需要兑换的那一次挡在门外。
     */
    onWebTokenConsumed: () -> Unit = {},
    startOnAdjust: Boolean = false,
    startTutorialExpanded: Boolean = false,
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    fontSize: AppFontSize = AppFontSize.STANDARD,
    onFontSizeChange: (AppFontSize) -> Unit = {},
) {
    val context: Context = activity
    // 「跃然纸上 / 个性定制」翻页状态：页签点击、预览卡片点击与内容区左右滑动共用。
    // 指示器与文字颜色都直接读 pager（currentPage 越过一半即切换），避免等落定才变色
    val subTabPagerState = rememberPagerState(initialPage = if (startOnAdjust) 1 else 0, pageCount = { 3 })
    // 半页兜底吸附：pager 不允许静止在非整页位置。
    // 风格行的手势被横向 scrollable 截住，pager 只能被嵌套滚动 dispatchRawDelta 推着走，
    // 松手时没有 fling 帮它 settle；和页签翻页动画叠在一起时就会停在两页正中间（实测卡死）。
    // 只要「位移停止一段时间、没有程序化滚动、手指也已离开 pager」，就吸到最近页。
    var pagerTouchDown by remember { mutableStateOf(false) }
    // 吸附动画不能跑在 collectLatest 回调里：动画自己会把 isScrollInProgress 置真，
    // 新 emission 会把“旧回调”连同动画一起取消（实测每 120ms 自杀一次）。放到独立
    // scope 执行，collectLatest 只负责防抖。
    val settleScope = rememberCoroutineScope()
    var settleJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    LaunchedEffect(subTabPagerState) {
        snapshotFlow {
            Triple(
                subTabPagerState.currentPageOffsetFraction,
                subTabPagerState.isScrollInProgress,
                pagerTouchDown
            )
        }.collectLatest { (fraction, scrolling, touching) ->
            if (fraction == 0f || scrolling || touching) return@collectLatest
            delay(PAGE_SETTLE_DEBOUNCE_MS)
            if (!pagerTouchDown &&
                !subTabPagerState.isScrollInProgress &&
                subTabPagerState.currentPageOffsetFraction != 0f &&
                settleJob?.isActive != true
            ) {
                settleJob = settleScope.launch {
                    subTabPagerState.animateToPageOnUserInput(subTabPagerState.currentPage)
                }
            }
        }
    }
    var isActivatedState by remember { mutableStateOf(trialManager.isActivated()) }
    val payState by PayFlow.state.collectAsStateWithLifecycle()
    // 会员状态的进程内快照：切换风格等热路径要反复判权限，每次都读 prefs + 验签
    // 没必要。激活是单向的（激活后不会自己变回未激活），所以缓存成 true 即安全；
    // 缓存 false 时仍走一次 trialManager（这样另一条路径刚激活时能立刻生效）。
    var activatedSnapshot by rememberSaveable { mutableStateOf(isActivatedState) }
    fun isPro(): Boolean {
        if (activatedSnapshot) return true
        return trialManager.isActivated().also { activatedSnapshot = it }
    }
    // 激活后 isActivatedState 变了，但 activatedSnapshot 只在上面几个回调里写；
    // 从别处（如桌面恢复流程）改状态时也要跟上，否则权限判定会一直读旧快照。
    // 同样用 rememberSaveable：旋转重建后 isActivatedState 会重新从 TrialManager 读回 true，
    // 但快照是 false 的那一帧会白跑一次验签（不致命，只是没必要）。
    LaunchedEffect(isActivatedState) {
        if (isActivatedState) activatedSnapshot = true
    }
    // 支付 / 找回的「进行中」不在这里保存：那是进程级状态（见 PayFlow），
    // 存在 composition 里的话，旋转重建会让按钮在两个流程都还在跑的时候重新可点。
    // 「我的」页的激活记录：只在已激活时读一次 prefs，切换主题/重组不重复验签。
    val activationRecord = remember(isActivatedState) {
        if (isActivatedState) trialManager.activationRecord() else null
    }
    // 协议行打开的协议全文：null / "user" / "privacy" / "license"
    var showLegalDoc by rememberSaveable { mutableStateOf<String?>(null) }

    // 网页付款后浏览器唤起本 App：用 token 换凭证并激活。
    //
    // 这是「App 内点支付 → 网页收银台 → 回 App 已激活」全自动链路的最后一环，
    // 用户全程不需要看到激活码。
    //
    // key 用 webToken 本身：同一个 token 只兑换一次。兑换结束后由调用方清空它，
    // 否则每次重组都会再发一次请求（那是个按来源 IP 限流的接口）。
    // Activity 重建（旋转屏幕等）不会再把启动 Intent 里的 token 取出来，
    // 见 WebCheckout.pendingToken。
    LaunchedEffect(webToken) {
        val token = webToken ?: return@LaunchedEffect

        // 已经是会员就不再兑换：token 是一次性的，白白消费掉会让
        // 「想给第二台设备激活」的用户失去凭据。
        if (trialManager.isActivated()) {
            onWebTokenConsumed()
            return@LaunchedEffect
        }

        when (val outcome = WebCheckout.redeemByToken(context, token)) {
            WebCheckout.Outcome.Activated -> {
                isActivatedState = true
                activatedSnapshot = true
                ReminderWidgetProvider.triggerUpdateAllWidgets(context)
                Toast.makeText(context, "🎉 PRO 已激活，全部风格已解锁！", Toast.LENGTH_SHORT).show()
            }
            // 下面几种都不是「钱白花了」，而是「钱付了、这一次自动激活没走完」。
            // 文案必须把人领到那条**自助**的路上（结果页重查 / 激活码 / 找回），
            // 否则用户会以为只能找客服 —— 而客服也只能让他再做一遍同样的事。
            //
            // 文案要短：系统 toast 最多显示两行，多了会被截掉，而这几句恰恰是
            // 刚付完钱、最需要看清下一步的人读的。
            WebCheckout.Outcome.NotPaidYet -> Toast.makeText(
                context,
                "还没收到付款结果。若已扣款，请回浏览器结果页点「重新查询」，或点「已购买过？用支付宝找回」。",
                Toast.LENGTH_LONG,
            ).show()
            WebCheckout.Outcome.Expired -> Toast.makeText(
                context,
                "自动激活没成功：结果页链接已失效。请用结果页上的 16 位激活码，或点「已购买过？用支付宝找回」。",
                Toast.LENGTH_LONG,
            ).show()
            // 订单已关闭 / 用户放弃支付：明确告诉用户这是终态，别再去结果页重试。
            // 若确实扣了款，唯一正路是支付宝找回（客服核单）。
            WebCheckout.Outcome.Closed -> Toast.makeText(
                context,
                "这笔订单已关闭或未支付。若已被扣款，请点「已购买过？用支付宝找回」核对。",
                Toast.LENGTH_LONG,
            ).show()
            is WebCheckout.Outcome.Failed ->
                Toast.makeText(context, outcome.message, Toast.LENGTH_LONG).show()
        }

        // 无论结果如何都清空：同一个 token 重复提交没有意义
        // （服务端在结果页首次打开后只留 10 分钟重试窗口，之后一律失效），
        // 留着只会重复打限流配额。想再试一次，由浏览器结果页重新唤起（onNewIntent）。
        onWebTokenConsumed()
    }

    // 这里原先有一段「启动时复查待查订单队列」（ProPurchase.recoverPending），
    // 兜底「App 支付途中被杀，回来时没人接结果」。
    // 2026-11-27 App 支付下线后该队列不再存在：网页付款的结论由服务端订单表持有，
    // 断掉的只有「浏览器 → App」那一次跳转，而它有两种更稳的补法 ——
    //   1. 结果页的「打开句阁并完成激活」按钮（token 仍在 10 分钟重试窗口内）
    //   2. 付费墙里的「已有激活码？手动激活」（凭据换成 16 位码，7 天有效）
    // 两者都不依赖本机留存任何东西，所以启动时无需再偷偷发请求
    // （那还会白吃一次 60 次/分钟的查单限流配额）。

    // 换机找回走「付费墙 → 支付宝授权」那条路（见 AlipayRecovery），
    // 启动时不再有任何账号对账动作：没有登录态，也就没有可对账的东西。

    var categories by remember { mutableStateOf(emptyList<Category>()) }
    var reminders by remember { mutableStateOf(emptyList<Reminder>()) }
    var widgetConfigs by remember { mutableStateOf(emptyList<WidgetConfig>()) }
    var isLibraryLoaded by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            dbHelper.migrateLegacyDataIfNeeded()
            val cats = dbHelper.getAllCategories()
            val rems = dbHelper.getAllReminders()
            val configs = dbHelper.getAllWidgetConfigs()
            withContext(Dispatchers.Main) {
                categories = cats
                reminders = rems
                widgetConfigs = configs
                isLibraryLoaded = true
            }
        }
    }
    // 选中的分类只存 id：旋转/进程重建后 categories 会被重新读库，
    // 存对象的话新实例与恢复出来的旧对象不是同一个，筛选条会显示"没有选中任何分类"。
    // null 表示「全部」。
    var selectedCategoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    val selectedCategory = selectedCategoryId?.let { id -> categories.find { it.id == id } }

    // 编辑状态弹窗控制 (专属于书库内容编辑)。存 id 而不是对象：
    // 重建后 reminders 会重新读库，对象换了实例，按 id 查回来才是同一条。
    var editingReminderId by rememberSaveable { mutableStateOf<Long?>(null) }
    val editingReminderForContent = editingReminderId?.let { id -> reminders.find { it.id == id } }

    // Pager 核心状态与桌面小组件映射。
    // 组件集合必须是**状态**并在 ON_RESUME 重读：用户会一边把 App 留在后台一边在桌面
    // 添加/删除组件，一次性快照会让预览 Pager 排布旧数量——新组件永远不出现在列表里，
    // 删掉的组件留在页面上，其样式还会被写进指向死组件的 prefs
    val appWidgetIdsState = remember {
        mutableStateOf(ReminderWidgetProvider.getAllAppWidgetIds(context))
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val appWidgetIds = appWidgetIdsState.value
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val latest = ReminderWidgetProvider.getAllAppWidgetIds(context)
                if (!latest.contentEquals(appWidgetIdsState.value)) {
                    appWidgetIdsState.value = latest
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 预览 Pager 每页的「绑定关系 + 组件级样式 + 正文」快照。
    // 这三个值原先都在组合函数体里现算（synchronized + 读 prefs + 解析 29 字段 JSON），
    // 而 Pager 的 content lambda 每重组一次、每滑一页都会跑一遍——等于把磁盘/锁的开销
    // 摊到每一帧上。改成在 IO 上一次性拍好，组合阶段只做下标查表（见 WidgetPageSnapshot）。
    // key 带 widgetConfigs：配置行写库后要重新拍，否则预览停在旧内容上。
    val widgetPages by produceState(
        initialValue = emptyList<WidgetPage>(),
        appWidgetIds,
        widgetConfigs
    ) {
        value = withContext(Dispatchers.IO) {
            buildWidgetPages(context, appWidgetIds, widgetConfigs)
        }
    }

    var selectedWidgetId by remember(appWidgetIds) {
        mutableStateOf(appWidgetIds.firstOrNull() ?: -1)
    }

    val pagerState = rememberPagerState(
        initialPage = 0,
        // 读状态而非捕获值：组件数量变化后 pageCount 必须跟着走，否则新页不可滑入
        pageCount = { appWidgetIdsState.value.size.coerceAtLeast(1) }
    )

    LaunchedEffect(pagerState.currentPage, appWidgetIds) {
        if (appWidgetIds.isNotEmpty()) {
            val page = pagerState.currentPage.coerceIn(0, appWidgetIds.size - 1)
            selectedWidgetId = appWidgetIds[page]
        }
    }

    // 「点击桌面组件 → 打开 App」的定位请求（MainActivity 带上被点组件的 config_id）。
    // 反查绑定关系找到对应的 appWidgetId，选中它并直接落在「个性定制」页——
    // 用户点组件的目的就是改这个组件，所以直接定位到它的编辑页。
    //
    // 之所以靠 config_id 而不是 appWidgetId 反查：真正决定显示内容与样式的是配置行，
    // 而绑定关系（appWidgetId → configId）存在 SharedPreferences 里，可以不依赖数据库就完成定位。
    //
    // 一次性消费：消费后立刻置 -1，否则用户在 App 内左右切页时会被反复拉回个性定制页。
    var pendingTargetConfigId by rememberSaveable { mutableStateOf(targetEditConfigId) }
    LaunchedEffect(pendingTargetConfigId) {
        val target = pendingTargetConfigId
        if (target == -1L) return@LaunchedEffect
        pendingTargetConfigId = -1L
        // 反查要走 bindingLock + 读 prefs，放到 IO 上做：这是一次性定位请求，
        // 但没必要让主线程在启动首帧等它（组件多时就是 N 次锁 + N 次 prefs 读）
        val index = withContext(Dispatchers.IO) {
            appWidgetIds.indexOfFirst {
                ReminderWidgetProvider.getBoundConfigId(context, it) == target
            }
        }
        if (index >= 0) {
            selectedWidgetId = appWidgetIds[index]
            // 翻预览 Pager：currentPage 变化后会触发上面的 LaunchedEffect 同步 selectedWidgetId。
            // 用动画翻页而非瞬跳——从桌面点编辑进来时，预览卡滑动到位比"闪现"更明确
            if (pagerState.currentPage != index) scope.launch { pagerState.animateScrollToPage(index) }
        }
        scope.launch { subTabPagerState.animateScrollToPage(1) }
    }

    // 这两处仍在组合期同步读 prefs（getBoundConfigId / getWidgetStyle），是有意保留：
    // remember/rememberSaveable 的 key 门控让它们只在「切换组件 / 配置写库」时各跑一次，
    // 不是每帧执行。P1-11 真正每帧付代价的那部分（Pager 每页 content lambda 里
    // 现算绑定 + 解析 29 字段 JSON）已由上面的 widgetPages 快照挪到 IO。
    // 若把这里也改成异步派生，首帧 selectedConfig / selectedConfig?.id 会先给出兜底值
    // 再跳变，而 textContentState 与 currentStyleJson 都以 selectedConfig?.id 为
    // rememberSaveable 的 key —— 跳变会重置用户正在编辑的草稿，得不偿失。
    val selectedConfigId = remember(selectedWidgetId, widgetConfigs) {
        if (selectedWidgetId != -1) {
            ReminderWidgetProvider.getBoundConfigId(context, selectedWidgetId)
        } else {
            -1L
        }
    }
    val selectedConfig = remember(selectedConfigId, widgetConfigs) {
        if (selectedConfigId != -1L) {
            widgetConfigs.find { it.id == selectedConfigId } ?: widgetConfigs.firstOrNull()
        } else {
            widgetConfigs.firstOrNull()
        }
    }

    // key 使用 config.id 而非对象本身：写库后刷新 configs 会产生新实例，
    // 若以对象为 key 会把用户正在编辑的样式重置回数据库旧值
    // 样式草稿同样要跨重建存活：见上面 textContentState 的说明。
    // 存 JSON 而不是 WidgetStyle 本身：rememberSaveable 只认 Bundle 能装的东西。
    var currentStyleJson by rememberSaveable(selectedWidgetId, selectedConfig?.id) {
        mutableStateOf(
            if (selectedWidgetId != -1) {
                ReminderWidgetProvider.getWidgetStyle(context, selectedWidgetId, selectedConfig?.styleJson).toJsonString()
            } else {
                WidgetStyle.fromJsonString(selectedConfig?.styleJson).toJsonString()
            }
        )
    }
    var currentStyle by remember(currentStyleJson) {
        mutableStateOf(WidgetStyle.fromJsonString(currentStyleJson))
    }
    fun updateCurrentStyle(newStyle: WidgetStyle) {
        currentStyle = newStyle
        currentStyleJson = newStyle.toJsonString()
    }

    // 预览区高度随**当前风格的最佳显示尺寸**自适应：4×2 的卡片矮，盒内下方自然留白；
    // 但显示盒本身高度固定（见 PreviewMetrics.previewBoxHeightDp）——切换 4×2/4×4 时
    // 标签行、抽屉和背景图都不再跟着上下跳（用户反馈的「页面晃动」）。
    // 下限保住最小可见高度，封顶到盒高避免 4×4 页内容溢出预览盒。
    // 只做纯计算：样式由调用方给（Pager 页内已经拿到快照，外层传 currentStyle）。
    // 之前这个函数自己去读 getBoundConfigId / getWidgetStyle，等于每次重组都要
    // 拿锁 + 读 prefs + 解析 JSON —— 见 WidgetPageSnapshot 里的说明。
    fun previewHeightForPage(@Suppress("UNUSED_PARAMETER") page: Int, style: WidgetStyle): Int {
        // 高度取风格的**最佳显示尺寸**（每款风格在 WidgetStyle.bestDisplaySize 上声明：
        // 4×4 款 250×250、4×2 款 250×110），与 WidgetPreviewPager 的出图尺寸同一来源，
        // 预览图与显示盒不会各算一套。
        // 不读桌面组件的入口/实时尺寸：同一个风格挂在不同入口、被拉成不同大小，
        // 预览都要按它自己的尺寸显示（产品规则，2026-10-08）。
        // 高度映射本身是纯函数，已抽到 PreviewMetrics 并有单测覆盖
        // （下限 180dp、4×4 上限 260dp、横向分割卡固定 130dp 等规则都在那边）。
        // 这里再封顶到显示盒高度：页内盒不得高于预览盒，否则 4×4 会顶着盒底被裁。
        return PreviewMetrics.previewHeightForStyle(style)
            .coerceAtMost(PreviewMetrics.PREVIEW_BOX_BASE_DP)
    }
    // 放在 currentStyle 与 previewHeightForPage 声明之后，保证内部引用均已初始化
    // 显示盒高度固定（现值见 PreviewMetrics.PREVIEW_BOX_BASE_DP，2026-12 定档 254dp）：
    // 预览位图按真实比例等比渲染后以 ContentScale.Fit 贴顶显示在盒内，4×2 铺满宽度、
    // 4×4 缩到盒高。渲染比例正确的前提下，盒子只提供"预览区域"的视觉高度，不影响卡片形状。
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.screenWidthDp > configuration.screenHeightDp
    // 横屏可用高度只有竖屏的一半左右（约 423dp），把「顶栏 + 预览 + 标签」
    // 原样搬过去会占满整屏，抽屉被压成 0 高——2026-12-07 真机复现：
    // 横屏只剩顶部插画与半截页签，分类条、金句列表整块不渲染。
    // 所以横屏不按比例缩小预览（缩到 180dp 仍然不够），而是收起大预览与标签，
    // 只留顶栏，把高度全部让给内容区——横屏的价值本来就是横向读长列表。
    // 竖屏保持原来的固定高度，视觉不变。
    val showHeroPreview = !isLandscape
    val previewBoxHeightDp = PreviewMetrics.previewBoxHeightDp(
        previewHeightForPage(pagerState.currentPage, currentStyle)
    )

    // 抽屉上沿在 root 坐标中的位置（px）：顶部插画按它精确收边，图片下缘正好落在抽屉上沿，
    // 两者之间不再露出一条底色缝；抽屉圆角下面也由底板的 darkBg 兜底。
    // 用实测值而不是固定 dp：状态栏高度、字体缩放、4×4/4×2 预览高度都会挪动抽屉上沿。
    var drawerTopPx by remember { mutableStateOf(0) }
    val density = LocalDensity.current
    // 首帧还没量到抽屉位置时沿用原经验值，量到后立即贴合（只在首帧生效，通常不可见）
    val heroHeight = if (!showHeroPreview) {
        // 横屏不画预览区，插画只铺在顶栏后面
        120.dp
    } else if (drawerTopPx > 0) {
        with(density) { drawerTopPx.toDp() }
    } else {
        // 首帧兜底估算：状态栏 + 页签行 + 预览盒 + 抽屉上沿留白
        previewBoxHeightDp.dp + 96.dp
    }

    // rememberSaveable 而不是 remember：Manifest 里没有 android:configChanges，
    // 旋转 / 折叠屏展开 / 改系统字号都会重建 Activity。用 remember 的话
    // 用户刚敲的一半文案会当场消失，而 currentStyle 又会从库里重读旧 JSON，
    // 表现为「刚调好的字号和背景自己回滚了」。
    // key 仍带 selectedConfig?.id：切换到另一个组件时必须换一份草稿。
    var textContentState by rememberSaveable(selectedConfig?.id) {
        mutableStateOf(selectedConfig?.content ?: "")
    }
    // 出处与正文同属一份草稿：旋转 / 切换组件时一起保存与恢复
    var textSourceState by rememberSaveable(selectedConfig?.id) {
        mutableStateOf(selectedConfig?.source ?: "")
    }

    // 防抖写库任务：声明在 LaunchedEffect 之前，切换组件时可 join 等待未落库的写入完成
    var persistJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    // 防抖任务当前针对的配置行：只有「同一配置」的新写入才允许重置它的 400ms 窗口，
    // 换了配置就各自独立排队，避免互相取消丢编辑
    var pendingPersistConfigId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(selectedWidgetId) {
        if (selectedWidgetId != -1) {
            // 等待 400ms 防抖写入落库后再读取，避免切换组件时读到数据库旧值覆盖用户草稿
            persistJob?.join()
            val boundConfigId = ReminderWidgetProvider.getBoundConfigId(context, selectedWidgetId)
            val config = widgetConfigs.find { it.id == boundConfigId } ?: widgetConfigs.firstOrNull()
            textContentState = config?.content ?: ""
            textSourceState = config?.source ?: ""
            val loadedStyle = ReminderWidgetProvider.getWidgetStyle(context, selectedWidgetId, config?.styleJson)
            updateCurrentStyle(loadedStyle)
        }
    }

    val selectedReminder = selectedConfig

    var showProDialog by rememberSaveable { mutableStateOf(startOnActivate) }
    // 「我的」会员区点「已有激活码」时自增；MainOverlays 监听后打开兑换弹窗
    var redeemOpenRequest by remember { mutableStateOf(0L) }
    // 顶栏刷新搬进抽屉后，刷新状态与重读回调都提到这里（页签行的快捷区要用）
    var isRefreshing by remember { mutableStateOf(false) }
    val reloadAll: () -> Unit = {
        if (!isRefreshing) {
            isRefreshing = true
            scope.installPullToSync(
                context = context,
                dbHelper = dbHelper,
                onReloaded = { rems, cats, configs ->
                    reminders = rems
                    categories = cats
                    widgetConfigs = configs
                },
                onSettled = { isRefreshing = false },
            )
        }
    }
    var isExportingQuotes by rememberSaveable { mutableStateOf(false) }
    var isImportingQuotes by rememberSaveable { mutableStateOf(false) }
    val quoteExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(QuoteMarkdownExporter.MIME_TYPE),
    ) { uri: Uri? ->
        if (uri == null) {
            isExportingQuotes = false
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            try {
                val markdown = withContext(Dispatchers.IO) {
                    QuoteMarkdownExporter.buildMarkdown(
                        categories = dbHelper.getAllCategories(),
                        reminders = dbHelper.getAllReminders(),
                    )
                }
                withContext(Dispatchers.IO) {
                    QuoteMarkdownExporter.write(context, uri, markdown)
                }
                Toast.makeText(context, "金句已导出为 Markdown 文件", Toast.LENGTH_SHORT).show()
            } catch (error: Exception) {
                Timber.e(error, "export quotes markdown failed")
                Toast.makeText(context, "导出失败，请重试", Toast.LENGTH_SHORT).show()
            } finally {
                isExportingQuotes = false
            }
        }
    }
    val quoteImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) {
            isImportingQuotes = false
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            try {
                val outcome = withContext(Dispatchers.IO) {
                    val text = QuoteImportFile.read(context, uri)
                    val parsed = QuoteMarkdownImporter.parse(text)
                    if (parsed.quotes.isEmpty()) {
                        return@withContext QuoteImportOutcome("没有找到可导入的金句")
                    }

                    val stats = dbHelper.importQuotes(parsed.quotes)
                    val skipped = parsed.duplicates + stats.duplicates
                    if (stats.inserted == 0) {
                        val message = if (skipped > 0) {
                            "这些金句都已在文库里"
                        } else {
                            "没有找到可导入的金句"
                        }
                        return@withContext QuoteImportOutcome(message)
                    }

                    var message = "已导入 ${stats.inserted} 条金句"
                    if (stats.categories > 0) {
                        message += "、新建 ${stats.categories} 个分类"
                    }
                    if (skipped > 0) {
                        message += "，跳过 $skipped 条重复"
                    }
                    QuoteImportOutcome(
                        message = message,
                        categories = dbHelper.getAllCategories(),
                        reminders = dbHelper.getAllReminders(),
                    )
                }
                outcome.categories?.let { categories = it }
                outcome.reminders?.let { reminders = it }
                Toast.makeText(context, outcome.message, Toast.LENGTH_SHORT).show()
            } catch (error: QuoteImportFileTooLargeException) {
                Toast.makeText(context, "文件超过 8MB，请拆分后再导入", Toast.LENGTH_SHORT).show()
            } catch (error: Exception) {
                Timber.e(error, "import quotes failed")
                Toast.makeText(context, "导入失败，请重试", Toast.LENGTH_SHORT).show()
            } finally {
                isImportingQuotes = false
            }
        }
    }

    // 先确认库里有金句，避免让用户先选完保存位置才被告知「没有可导出的内容」。
    val startExportQuotes: () -> Unit = {
        if (!isExportingQuotes && !isImportingQuotes) {
            scope.launch {
                try {
                    val hasQuotes = withContext(Dispatchers.IO) {
                        dbHelper.getAllReminders().any { it.content.isNotBlank() }
                    }
                    if (hasQuotes) {
                        isExportingQuotes = true
                        quoteExportLauncher.launch(QuoteMarkdownExporter.SUGGESTED_FILE_NAME)
                    } else {
                        Toast.makeText(context, "还没有金句可导出", Toast.LENGTH_SHORT).show()
                    }
                } catch (error: Exception) {
                    isExportingQuotes = false
                    Timber.e(error, "prepare quotes markdown export failed")
                    Toast.makeText(context, "导出失败，请重试", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    val startImportQuotes: () -> Unit = {
        if (!isImportingQuotes && !isExportingQuotes) {
            isImportingQuotes = true
            try {
                quoteImportLauncher.launch(arrayOf("text/*"))
            } catch (error: Exception) {
                isImportingQuotes = false
                Timber.e(error, "open quote import document picker failed")
                Toast.makeText(context, "导入失败，请重试", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // 编辑/预览期真正落库。调用前已经判断过付费权限。
    // 尺寸提示不放这里：风格切换也会走这条保存路径，提前弹窗会打断用户比较风格。
    val persistStyle: (Int, Long, QuoteText, WidgetStyle) -> SaveOutcome = persist@{ widgetId, configId, text, style ->
        val target = try {
            if (widgetId != -1) {
                ReminderWidgetProvider.ensureIndependentConfig(context, widgetId, configId)
            } else {
                widgetConfigs.find { it.id == configId }
            }
        } catch (e: Exception) {
            Timber.e(e, "prepare widget config failed")
            Toast.makeText(context, "保存失败，请重试", Toast.LENGTH_SHORT).show()
            null
        } ?: return@persist SaveOutcome.PREVIEW_ONLY
        // 编辑期背景图先落在 bg_tmp；走到这里说明用户确实在保存，提交为正式资源（可重复调用）。
        // 两张图各提交一次：双栏杂志左右两窗是两条独立路径，漏掉第二张会让右窗在
        // 下次清理临时文件（24h）之后变回内置线稿——用户以为自己的照片丢了。
        val committedPath = CropImageHelper.commitBackground(context, style.backgroundImagePath)
        val committedSecondaryPath = CropImageHelper.commitBackground(context, style.secondaryImagePath)
        val finalStyle = style.copy(
            backgroundImagePath = committedPath,
            secondaryImagePath = committedSecondaryPath,
        )
        if ((committedPath != style.backgroundImagePath ||
                committedSecondaryPath != style.secondaryImagePath) &&
            widgetId == selectedWidgetId
        ) {
            // 路径已变更，同步内存态，避免预览继续引用已被移走的临时文件
            updateCurrentStyle(finalStyle)
        }
        if (widgetId != -1) {
            ReminderWidgetProvider.saveWidgetStyle(context, widgetId, finalStyle)
        }
        // 防抖写库：同一配置的连续编辑只保留末次（取消一个正在等待中的任务重新排期）；
        // **不同配置之间不能互相取消**——快速切到另一个组件再改动时，上一个组件的
        // 末次编辑说不定还没等到 400ms，被取消就永远丢了
        if (pendingPersistConfigId == target.id) {
            persistJob?.cancel()
        }
        // 用进程级 scope 而非 lifecycleScope：Activity 销毁（返回键/最近任务划掉）
        // 正常会取消 lifecycleScope 的 delay(400)，与防抖机制的本意背道而驰。
        pendingPersistConfigId = target.id
        persistJob = (context.applicationContext as JugeApplication).appScope.launch {
            kotlinx.coroutines.delay(400)
            try {
                withContext(Dispatchers.IO) {
                    dbHelper.updateWidgetConfig(
                        target.copy(
                            content = text.content,
                            source = text.source,
                            styleJson = finalStyle.toJsonString()
                        )
                    )
                    val updatedConfigs = dbHelper.getAllWidgetConfigs()
                    withContext(Dispatchers.Main) {
                        widgetConfigs = updatedConfigs
                    }
                }
                // 新背景已落库，才删除被替换掉的旧背景文件；
                // 两条配置行/组件级样式缓存可能共用同一张图，删前必须查引用，
                // 否则先保存的那次替换会删掉另一个组件还在用的文件
                val oldStyle = runCatching {
                    WidgetStyle.fromJsonString(target.styleJson)
                }.getOrNull()
                // 两张图分别判：被替换掉的那张才删（引用检查同时覆盖两个字段）
                listOf(
                    oldStyle?.backgroundImagePath to finalStyle.backgroundImagePath,
                    oldStyle?.secondaryImagePath to finalStyle.secondaryImagePath,
                ).forEach { (oldPath, newPath) ->
                    if (!oldPath.isNullOrEmpty() && oldPath != newPath &&
                        !CropImageHelper.isBackgroundFileStillReferenced(context, oldPath, target.id)
                    ) {
                        runCatching { File(oldPath).delete() }
                    }
                }
                ReminderWidgetProvider.triggerUpdateAllWidgets(context)
            } catch (e: Exception) {
                Timber.e(e, "persist widget style failed")
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, "保存失败，请重试", Toast.LENGTH_SHORT).show()
                }
            }
        }
        SaveOutcome.SAVED
    }

    // 编辑回调（输入文字、改字体/颜色/圆角/不透明度等）：
    // 未激活时如果当前是付费风格/自定义背景图，只更新 App 内预览，
    // 不落库、不触发桌面更新，也不弹付费框；等用户点「保存并应用到桌面」时再拦截。
    val onStyleChange: (Int, Long, QuoteText, WidgetStyle) -> SaveOutcome = onStyleChange@{ widgetId, configId, text, newStyle ->
        // 主体四周透明的形状不支持背景色，落库前统一清空，避免旧配色残留导致外围露出包裹卡片
        val style = newStyle.withoutUnsupportedBackgroundColor()
        if (requiresProForDesktop(style, isPro(), widgetId)) {
            return@onStyleChange SaveOutcome.PREVIEW_ONLY
        }
        persistStyle(widgetId, configId, text, style)
    }

    // 唯一付费拦截点：点「保存并应用到桌面小组件」时才判断。
    // 没有桌面目标（widgetId == -1）时不拦截，保持与旧逻辑一致。
    val onApplyToDesktop: (Int, Long, QuoteText, WidgetStyle) -> SaveOutcome = apply@{ widgetId, configId, text, newStyle ->
        val style = newStyle.withoutUnsupportedBackgroundColor()
        if (requiresProForDesktop(style, isPro(), widgetId)) {
            showProDialog = true
            return@apply SaveOutcome.REQUIRES_PRO
        }
        persistStyle(widgetId, configId, text, style)
    }

    MainOverlays(
        showProDialog = showProDialog,
        isActivated = isActivatedState,
        activity = activity,
        onActivatedChange = {
            isActivatedState = it
            if (it) activatedSnapshot = true
        },
        onProDialogDismiss = { showProDialog = false },
        legalDoc = showLegalDoc,
        onLegalDismiss = { showLegalDoc = null },
        onOpenLegal = { key ->
            if (key == "contact") {
                // 客服入口统一复制邮箱并给出明确回执，不依赖设备是否装了邮件应用。
                val email = com.juge.app.data.LegalDocs.EMAIL
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                if (clipboard != null) {
                    clipboard.setPrimaryClip(ClipData.newPlainText("句阁客服邮箱", email))
                    Toast.makeText(context, "客服邮箱已复制：$email", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(context, "请联系 $email", Toast.LENGTH_LONG).show()
                }
            } else {
                showLegalDoc = key
            }
        },
        openRedeemRequest = redeemOpenRequest,
    )

    // 抽屉材质（补丁 5）：默认实底。毛玻璃每帧要实时模糊整屏，低端机可感；
    // 插画饱和度高时还会从卡片缝隙透出来干扰文字。灰度开关写进 AppPrefs，
    // 在 Design Lab 包里可随时切回毛玻璃做对照；正式包不暴露该开关，恒为实底。
    // 灰度开关只进 Design Lab 包：正式包恒为实底（毛玻璃令牌随后下线）。
    // 只在进入页面时读一次 prefs：之前每帧重组都读一次 SharedPreferences。
    // Design Lab 内的开关会同步更新内存状态并落盘，正式包恒为实底。
    var solidSheetPref by remember { mutableStateOf(AppPrefs.isSolidAdjustSheet(context)) }
    val solidSheet = !BuildConfig.DESIGN_LAB || solidSheetPref
    // 只有退回毛玻璃时才需要背景模糊源与状态；实底时传 null，背景层完全不做模糊相关绘制。
    val hazeState: HazeState? = if (solidSheet) null else remember { HazeState() }
    val composeView = LocalView.current
    SideEffect {
        hazeState?.blurEnabled = composeView.isHardwareAccelerated && Build.FINGERPRINT != "robolectric"
    }

    // 「我的」页是全屏页面（不是弹窗）：作为同一窗口里的上层页面盖在主界面之上，
    // 从右侧滑入；协议/登录/付费墙仍是独立 Dialog 窗口，天然盖在它上面。
    Box(modifier = Modifier.fillMaxSize()) {
        MainScreenBackground(
            heroHeight = heroHeight,
            hazeState = hazeState,
        ) {
            // 顶部区域（顶栏 + 预览轮播 + 组件标签）不在抽屉里，也纳入右滑返回：
            // 预览轮播还能往右翻时让轮播自己翻；单个组件/已在第一个预览时右滑返回。
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .swipeBackToPage(
                        pagerState = pagerState,
                        onSwipeBack = {
                            scope.launch { subTabPagerState.animateToPageOnUserInput(0) }
                        },
                        requirePagerMovement = false
                    )
            ) {
                // 顶栏整行（含品牌字）已撤掉：插画从状态栏直接开始。
                // 页签行现在只有三段导航；激活与日夜在「我的」，同步在预览盒右下角。
                // 只在状态栏下留 6dp：否则预览卡片的白色圆角会贴着状态栏图标。
                Spacer(modifier = Modifier.height(6.dp))
                if (showHeroPreview) {
                    WidgetPreviewPager(
                        pagerState = pagerState,
                        appWidgetIds = appWidgetIds,
                        widgetPages = widgetPages,
                        widgetConfigs = widgetConfigs,
                        selectedWidgetId = selectedWidgetId,
                        currentStyle = currentStyle,
                        textContentState = textContentState,
                        textSourceState = textSourceState,
                        previewBoxHeightDp = previewBoxHeightDp,
                        previewHeightForPage = ::previewHeightForPage,
                        onEditClick = { scope.launch { subTabPagerState.animateToPageOnUserInput(1) } },
                        isSyncing = isRefreshing,
                        onSync = reloadAll,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }
            }

            // 下 2/3 面板容器 (苹果风格大抽屉)
            val sheetModifier = if (solidSheet) {
                // 实底（补丁 5）：不透明卡片底由 Card 的 containerColor 负责，
                // 与背景的底部渐隐一起交代边界，这里不需要再叠一层绘制
                Modifier
            } else {
                // 灰度回退：保留原毛玻璃路径（hazeEffect 自带 tint）
                Modifier.hazeEffect(
                    state = hazeState!!,
                    style = HazeStyle(
                        backgroundColor = drawerGlassBg,
                        tint = HazeTint(drawerGlassTint),
                        blurRadius = 24.dp,
                        noiseFactor = 0f,
                    ),
                ) {
                    inputScale = HazeInputScale.Fixed(0.5f)
                    blurredEdgeTreatment = BlurredEdgeTreatment(AppShape.sheet)
                }
            }
            Card(
                colors = CardDefaults.cardColors(
                    // 面板底色用户指定 #F7F8FA（见 sheetBg）：比白卡深半档，
                    // 白卡与白底控件才能从面板上浮起来。
                    containerColor = if (solidSheet) sheetBg else Color.Transparent
                ),
                shape = AppShape.sheet,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    // 先裁剪再模糊：haze 的模糊层默认是矩形，不裁的话会从抽屉圆角
                    // 外面露出一圈方角（用户反馈的「矩形渲染层」）
                    .clip(AppShape.sheet)
                    .then(sheetModifier)
                    .onGloballyPositioned { coordinates ->
                        // 取抽屉上沿的绝对位置交给背景图收边；只在变化时写回，避免无谓重组
                        val top = coordinates.positionInRoot().y.roundToInt()
                        if (top != drawerTopPx) drawerTopPx = top
                    },
                // 不给任何 elevation（Card 默认还有 1dp，必须显式归零）：
                // 用户要求去掉描边、高光、落影，面板与背景的边界只由毛玻璃 tint 区分
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                // 顶缘不画白色「唇线」高光，也不画深灰外描边与落影（用户要求去掉），
                // 原先托住唇线的 4% 内阴影一并移除。
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        // targetSdk 37 强制 edge-to-edge 后，窗口不再跟着键盘收缩：
                        // 不主动让出 IME 高度，输入框下方的内容会整块压在键盘底下，
                        // 光标跟随也就没有可滚动的空间（「个性定制」文本框被键盘遮住）。
                        .imePadding()
                        .padding(top = 7.dp)
                ) {
                    // 抽屉顶栏（把手 + 分段页签）不在 pager 内：右滑返回单独接一层观察者。
                    // 只包住顶栏，不包 pager，避免和内容层的观察者重复触发。
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .swipeBackChrome {
                                scope.launch {
                                    subTabPagerState.animateToPageOnUserInput(
                                        (subTabPagerState.currentPage - 1).coerceAtLeast(0)
                                    )
                                }
                            }
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .width(40.dp)
                                .height(4.dp)
                                .clip(AppShape.handle)
                                .background(sheetHandle)
                        )

                        Spacer(modifier = Modifier.height(AppSpacing.controlGap))

                        // 苹果风分段控制器 Segmented Control (全动态测量)
                        SubTabSwitcher(
                            pagerState = subTabPagerState,
                            onSelectTab = { scope.launch { subTabPagerState.animateToPageOnUserInput(it) } },
                            tabs = listOf(
                                SubTab("跃然纸上", AppIcons.book),
                                SubTab("个性定制", AppIcons.tune),
                                SubTab("我的", AppIcons.person),
                            ),
                        )

                        Spacer(modifier = Modifier.height(AppSpacing.sectionGap))
                    }

                    // 内容区：左右滑动即可切换「跃然纸上 / 个性定制 / 我的」。
                    // beyondViewportPageCount=1 让相邻页常驻组合，保住各自的滚动位置与内部状态
                    HorizontalPager(
                        state = subTabPagerState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            // 左滑翻下一页与右滑返回同一条轻量判据（6dp）：三页共用，
                            // 横向滚动行滚到头之后也交给翻页。此前左滑只能靠 pager 的
                            // 半页距离 / fling，短一点的左滑毫无反应，和右滑不对等。
                            .swipeForwardToPage(pagerState = subTabPagerState) {
                                if (subTabPagerState.currentPage < 2) {
                                    scope.launch {
                                        subTabPagerState.animateToPageOnUserInput(
                                            subTabPagerState.currentPage + 1
                                        )
                                    }
                                }
                            }
                            // 只观察、不消费：给半页兜底吸附提供“手指是否还在 pager 上”
                            .pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) {
                                        val pressed = awaitPointerEvent(PointerEventPass.Initial)
                                            .changes.any { it.pressed }
                                        if (pressed != pagerTouchDown) pagerTouchDown = pressed
                                    }
                                }
                            },
                        beyondViewportPageCount = 1
                    ) { page ->
                        when (page) {
                            0 -> {
                            LibraryPane(
                                dbHelper = dbHelper,
                                scope = scope,
                                categories = categories,
                                reminders = reminders,
                                widgetConfigs = widgetConfigs,
                                isLoaded = isLibraryLoaded,
                                selectedCategory = selectedCategory,
                                editingReminder = editingReminderForContent,
                                onEditReminderRequest = { editingReminderId = it?.id },
                                onCategorySelect = { selectedCategoryId = it?.id },
                                onCategoriesChanged = { cats ->
                                    categories = cats
                                    // 当前选中的分类被删除后保持 id 会让筛选条死掉：
                                    // 没有呈选中态的 chip、列表却筛出空集，与「金句全没了」无异。
                                    // 列表刷新处统一对账（新建/改名/排序也会走到这里，均无害）
                                    if (selectedCategoryId != null && cats.none { it.id == selectedCategoryId }) {
                                        selectedCategoryId = null
                                    }
                                },
                                onRemindersChanged = { reminders = it },
                                onWidgetConfigsChanged = { widgetConfigs = it },
                                selectedWidgetId = selectedWidgetId,
                                selectedConfigId = selectedConfigId,
                                currentStyle = currentStyle,
                                onContentChanged = {
                                    textContentState = it.content
                                    textSourceState = it.source
                                },
                                onStyleChange = onStyleChange,
                                onOpenDoc = { showLegalDoc = it },
                                onPullToSync = reloadAll,
                                isSyncing = isRefreshing,
                            )
                            }
                            1 -> {
                            AdjustTabContent(
                                isActivated = isActivatedState,
                                appWidgetIds = appWidgetIds,
                                selectedWidgetId = selectedWidgetId,
                                selectedReminderId = selectedReminder?.id ?: -1L,
                                selectedStyle = currentStyle,
                                selectedContent = textContentState,
                                selectedSource = textSourceState,
                                onStyleStateChange = { updateCurrentStyle(it) },
                                onContentStateChange = { textContentState = it },
                                onSourceStateChange = { textSourceState = it },
                                onSelectPreset = { wId, rId, newStyle ->
                                    updateCurrentStyle(newStyle)
                                    onStyleChange(wId, rId, QuoteText(textContentState, textSourceState), newStyle)
                                },
                                onStyleChange = { wId, rId, text, newStyle ->
                                    onStyleChange(wId, rId, text, newStyle)
                                },
                                onApplyToDesktop = { wId, rId, text, newStyle ->
                                    onApplyToDesktop(wId, rId, text, newStyle)
                                },
                                onRequestPro = { showProDialog = true },
                                onOpenDoc = { showLegalDoc = it },
                                // 页面级右滑返回：内容区与抽屉顶栏共用同一入口
                                onSwipeBack = {
                                    scope.launch { subTabPagerState.animateToPageOnUserInput(0) }
                                },
                                onPullToSync = reloadAll,
                                isSyncing = isRefreshing,
                                pagerState = subTabPagerState,
                                initiallyTutorialExpanded = startTutorialExpanded
                            )
                            }
                            else -> MineTabContent(
                                isActivated = isActivatedState,
                                themeMode = themeMode,
                                activationRecord = activationRecord,
                                isRecovering = payState == PayFlow.State.Recovering,
                                isExportingQuotes = isExportingQuotes,
                                isImportingQuotes = isImportingQuotes,
                                onThemeModeChange = onThemeModeChange,
                                fontSize = fontSize,
                                onFontSizeChange = onFontSizeChange,
                                // 会员卡已经写清权益、价格与付款说明：这里直接拉起支付宝，
                                // 不再先弹内容重复的付费墙。付费墙保留给锁定风格、深链等入口。
                                onActivate = { PayFlow.startWebCheckout(activity) },
                                onRecover = { PayFlow.startRecovery(activity) },
                                onOpenRedeem = { redeemOpenRequest++ },
                                onExportQuotes = { startExportQuotes() },
                                onImportQuotes = { startImportQuotes() },
                                onOpenDoc = { showLegalDoc = it },
                                onSwipeBack = {
                                    scope.launch {
                                        subTabPagerState.animateToPageOnUserInput(
                                            (subTabPagerState.currentPage - 1).coerceAtLeast(0)
                                        )
                                    }
                                },
                                onDebugToggle = if (BuildConfig.DEBUG) {
                                    { enabled ->
                                        val changed = if (enabled) {
                                            trialManager.activateDebug()
                                        } else {
                                            trialManager.resetActivation()
                                            true
                                        }
                                        if (changed) {
                                            isActivatedState = trialManager.isActivated()
                                            activatedSnapshot = isActivatedState
                                            ReminderWidgetProvider.triggerUpdateAllWidgets(context)
                                        }
                                    }
                                } else {
                                    null
                                },
                                isSolidAdjustSheet = solidSheetPref,
                                onSolidAdjustSheetChange = if (BuildConfig.DESIGN_LAB) {
                                    { enabled ->
                                        solidSheetPref = enabled
                                        AppPrefs.setSolidAdjustSheet(context, enabled)
                                    }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
