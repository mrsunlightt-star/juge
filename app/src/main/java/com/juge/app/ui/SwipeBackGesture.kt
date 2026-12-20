package com.juge.app.ui

import androidx.compose.animation.core.animate
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.juge.app.ui.theme.AppMotion
import kotlin.math.abs

/**
 * 越过 touch slop 之后，还要再右滑多少（dp）才触发翻页。
 *
 * 与旧版风格行一致：整段手势约 slop + 6dp（约 14dp）就能翻页，比 pager 默认的
 * 半屏距离轻得多，同时仍要求一次明确的横向拖动。
 */
private const val SWIPE_BACK_DISTANCE_DP = 6

/**
 * 抽屉里「自己会吃掉横向拖动」的横向滚动行在本次手势里的参与打点。
 *
 * 页面观察者靠它区分两种横向手势：
 * - 按下后行真的滚动了：位移已被行用掉，观察者让位；
 * - 按下后行没动（已经滚到最左端 / 行根本不需要滚动）：
 *   这次滑动对行没有任何作用，交给翻页。即使某些机型上行的 overscroll
 *   把剩余位移吃掉、pager 没跟手，也能照常翻页。
 *
 * 不持有任何 UI 状态，只递增计数；同一时刻只有一根手指在手势里，主线程读写即可。
 * 观察者在 DOWN 的 Initial 阶段先取基线、子控件随后打点，所以基线一定在打点之前。
 */
internal object SwipeBackControlUsage {
    /** 横向滚动行收到按下的次数（用于区分“行没滚动、让位给翻页”与“没按在行上”） */
    var downCount: Long = 0
    /** 控件的值/滚动位置真正发生变化的次数 */
    var valueChangeCount: Long = 0
    /**
     * 独占控件收到按下的次数（见 [swipeBackControlExclusive]）。
     *
     * 与滚动行的计数分开记：滚动行只在「没滚动」时才让位给翻页，
     * 独占控件则是按下即归属控件，不再走那套判据。
     */
    var exclusiveDownCount: Long = 0
    /**
     * 文本输入框收到按下的次数（见 [swipeBackTextInput]）。
     *
     * 输入框内长按拖选区 / 拖光标时 pager 不会移动，但与「斜向起手被外层纵向列表
     * 吃掉 slop」不同：那是用户在编辑文字，绝不能被当成翻页手势。
     */
    var textInputDownCount: Long = 0
}

/**
 * 横向滚动行的“手势用量”上报：与 [SwipeBackControlUsage] 配套，挂在
 * `horizontalScroll(state)` 旁边即可，不需要行自己判断翻页。
 *
 * 行滚动了 → 记一次值变化（观察者让位）；行到头了、这次右滑没让它动 →
 * 不记，观察者可以把这次右滑当翻页。
 */
@Composable
internal fun Modifier.horizontalControlUsage(state: ScrollState): Modifier =
    horizontalControlUsage(key = state) { state.value }

/**
 * 同上，给 `LazyRow` 用的重载。
 *
 * `LazyListState` 没有单一的 `value`：滚动位置是「首个可见项索引 + 该项内的像素偏移」。
 * 把它折成一个单调量（索引 * 一个足够大的步长 + 偏移）就能复用同一套「有没有动过」判定。
 * 步长取 10_000：项内偏移永远不会到这个量级（一行最宽也就几千 px），不会互相污染。
 */
@Composable
internal fun Modifier.horizontalControlUsage(state: LazyListState): Modifier =
    horizontalControlUsage(key = state) {
        state.firstVisibleItemIndex * 10_000 + state.firstVisibleItemScrollOffset
    }

@Composable
private fun Modifier.horizontalControlUsage(key: Any, value: () -> Int): Modifier {
    val currentValue by rememberUpdatedState(value)
    val usageModifier = remember(key) {
        Modifier.pointerInput(key) {
            awaitPointerEventScope {
                var wasPressed = false
                var valueAtDragStart = currentValue()
                while (true) {
                    // Initial 阶段早于行的 scrollable 处理本次事件；
                    // 上一帧滚出来的新 value 在这里一定已经写回，能及时打点
                    val pressed = awaitPointerEvent(PointerEventPass.Initial)
                        .changes.any { it.pressed }
                    if (pressed) {
                        val now = currentValue()
                        if (!wasPressed) {
                            SwipeBackControlUsage.downCount++
                            valueAtDragStart = now
                        } else if (now != valueAtDragStart) {
                            SwipeBackControlUsage.valueChangeCount++
                            valueAtDragStart = now
                        }
                    }
                    wasPressed = pressed
                }
            }
        }
    }
    return this.then(usageModifier)
}

/**
 * 文本输入框的按下标记：只观察、不消费任何指针事件。
 *
 * 观察者据此把「输入框内长按拖选区导致 pager 没动」与「斜向起手外层纵向列表先吃 slop」
 * 区分开——前者归输入框，后者才允许走斜向起手的翻页兜底。
 */
internal fun Modifier.swipeBackTextInput(): Modifier =
    this.pointerInput(Unit) {
        awaitPointerEventScope {
            var wasPressed = false
            while (true) {
                // Initial 阶段父节点先取基线、子控件后打点，见 [horizontalControlUsage]
                val pressed = awaitPointerEvent(PointerEventPass.Initial)
                    .changes.any { it.pressed }
                if (pressed && !wasPressed) {
                    SwipeBackControlUsage.textInputDownCount++
                }
                wasPressed = pressed
            }
        }
    }

/**
 * 非滚动横向控件（如「我的」页的主题三档选择器）的页级手势独占标记。
 *
 * 两件事：
 * 1. 页面级右滑返回有一条判据：「按在横向控件上、但控件没动 → 这次右滑对控件没用途，
 *    交给翻页」。这对滚到头的横向行是对的，但分段选择器不是滚动行：用户按着它横向
 *    拖动时，本意是操作这个控件，而不是离开这一页。挂上标记后，只要按下落在控件上，
 *    本次手势就归控件所有，右滑返回不再触发（纯点按本来就不会越过 slop）。
 * 2. 外层 HorizontalPager 自己也会收横向拖动：控件不是 scrollable，不消费位移，
 *    一次带速度的划动会被 pager 当成 fling——表现就是「切换主题时跳回个性定制」。
 *    这里把越过 slop 的横向拖动消费掉，pager 收不到位移。只消费横向拖动，
 *    点按与纵向滚动不受影响。
 */
internal fun Modifier.swipeBackControlExclusive(): Modifier =
    this
        // 先占住横向拖动：Main 阶段子节点先于 pager 拿到事件，消费后 pager 不再起手。
        .pointerInput(Unit) {
            detectHorizontalDragGestures { change, _ -> change.consume() }
        }
        // 必须接在调用方链上：直接返回新 Modifier 会把 width/height 等上游约束丢掉
        // （主题三档曾因此被拉满整行、顶到左边的「主题」标签）。
        .pointerInput(Unit) {
        awaitPointerEventScope {
            var wasPressed = false
            while (true) {
                // Initial 阶段父节点先取基线、子控件后打点，见 [horizontalControlUsage]
                val pressed = awaitPointerEvent(PointerEventPass.Initial)
                    .changes.any { it.pressed }
                if (pressed && !wasPressed) {
                    // 按下即视为这次手势归属控件：观察者据此让位
                    SwipeBackControlUsage.exclusiveDownCount++
                }
                wasPressed = pressed
            }
        }
    }

/**
 * 页级「向右滑 → 返回上一页」手势层。**只观察，不消费**任何指针事件。
 * 左滑翻下一页由 [swipeForwardToPage] 复用同一个观察者，判据方向对称。
 *
 * 旧版把翻页逻辑挂在风格行上，导致只有那一行有 6dp 的灵敏度，其余区域（字体行、
 * 色板行、卡片、页签栏……）要么走 pager 的半屏阈值，要么根本收不到手势。这里改成
 * 页面级观察者，所有区域共用同一套判定：
 *
 * - 手势方向：横向、向右，越过 slop 后再走 6dp。方向按**整段手势**判，
 *   起手带纵向抖动或斜向弧线时不立即放弃，累计位移里横向占优即可；
 * - 关键判据：这次拖动要让 pager 真的被推动才翻页（普通区域、滚到左端的横向行）；
 *   行“有没有动”由 [SwipeBackControlUsage] 打点。例外只有两个：横向滚动行
 *   自己消费了指针但没有滚动（已到左端）、以及斜向起手时外层纵向列表先吃掉 slop
 *   导致 pager 没跟手（仅限非文本输入区域）。输入框内拖选区 / 光标时 pager 不会动，
 *   不会触发翻页。
 *
 * 因为不消费事件，pager 的跟手、行的回卷、文本选择全部保持原样；
 * 我们只在松手瞬间决定要不要把“本来会弹回去”的拖动补成一次完整翻页。
 * 动画用 [animateToPageOnUserInput] 的手势优先级启动，能压过 pager 松手后的回弹。
 */
@Composable
internal fun Modifier.swipeBackToPage(
    pagerState: PagerState,
    onSwipeBack: () -> Unit,
    /**
     * true：抽屉内容区——这次拖动要真的推动 pager 才翻页（横向行自己滚动时让位；
     * 斜向起手被外层纵向列表先吃掉 slop 时放宽判据，但文本输入框内不适用）。
     * false：顶部预览区——只有 pager **没动** 才翻页（预览轮播还能翻时
     * 让轮播自己翻，单个组件或已在第一个预览时右滑返回）。
     */
    requirePagerMovement: Boolean = true
): Modifier = swipePageObserver(
    pagerState = pagerState,
    onSwipeBack = onSwipeBack,
    onSwipeForward = null,
    requirePagerMovement = requirePagerMovement
)

/**
 * 页级「向左滑 → 下一页」手势层，与 [swipeBackToPage] 完全对称。
 *
 * 右滑返回有一条 6dp 的轻量判据，左滑却没有：它只能靠 pager 自己的半页距离 /
 * fling 阈值。结果是同一页上「右滑一下就回去了，左滑同样距离却毫无反应」——
 * 用户在不同模块里反复试，体验就是「时而有效、时而无效」。
 *
 * 这里把同一个观察者挂到 pager 上处理左滑，判据与右滑返回一致：
 * - 累计位移横向占优、越过 slop 后再走 6dp；
 * - 且这次左滑真的推动了 pager、或落在已到最右端的横向行上 / 斜向起手被外层
 *   纵向列表吃掉 slop（输入框内拖选区不翻页）。
 * 行自己滚动了就让位；独占控件（如「我的」页的三档选择器）按下即归属控件。
 * 不消费指针事件，pager 的跟手与行的回卷保持原样。
 */
@Composable
internal fun Modifier.swipeForwardToPage(
    pagerState: PagerState,
    onSwipeForward: () -> Unit,
): Modifier = swipePageObserver(
    pagerState = pagerState,
    onSwipeBack = null,
    onSwipeForward = onSwipeForward,
    requirePagerMovement = true
)

/**
 * 抽屉顶栏（拖拽把手 + 分段页签）专用：它们不在 pager 内，右滑不会让 pager 跟手，
 * 所以这里不要求 pager 位移，只做方向 + 距离判定。
 *
 * 只包住把手和页签本身，不包 pager；因此不会和内容层的观察者重复。
 */
@Composable
internal fun Modifier.swipeBackChrome(onSwipeBack: () -> Unit): Modifier =
    swipePageObserver(
        pagerState = null,
        onSwipeBack = onSwipeBack,
        onSwipeForward = null,
        requirePagerMovement = true
    )

@Composable
private fun Modifier.swipePageObserver(
    pagerState: PagerState?,
    onSwipeBack: (() -> Unit)?,
    onSwipeForward: (() -> Unit)?,
    requirePagerMovement: Boolean,
): Modifier {
    val extraPx = with(LocalDensity.current) { SWIPE_BACK_DISTANCE_DP.dp.toPx() }
    val latestOnSwipeBack by rememberUpdatedState(onSwipeBack)
    val latestOnSwipeForward by rememberUpdatedState(onSwipeForward)
    val latestRequirePagerMovement by rememberUpdatedState(requirePagerMovement)
    return pointerInput(pagerState, extraPx) {
        awaitEachGesture {
            // 在 Initial 阶段取 DOWN：比横向滚动行等子控件先看到按下，
            // 这样“本次手势是否按在控件上”的基线一定落在子控件打点之前
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val controlDownBaseline = SwipeBackControlUsage.downCount
            val controlValueBaseline = SwipeBackControlUsage.valueChangeCount
            val exclusiveDownBaseline = SwipeBackControlUsage.exclusiveDownCount
            val textInputDownBaseline = SwipeBackControlUsage.textInputDownCount
            val startPosition = pagerState?.let {
                it.currentPage + it.currentPageOffsetFraction
            } ?: 0f
            val pagePx = pagerState?.let {
                (it.layoutInfo.pageSize + it.layoutInfo.pageSpacing).toFloat()
            } ?: 0f
            var deltaX = 0f
            var deltaY = 0f
            val slop = viewConfiguration.touchSlop
            var slopDirectionDecided = false
            var verticalFirst = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                // 只观察、不仲裁：横向行会消费位移，positionChange() 会被清零，
                // 必须读忽略消费的原始位移
                val delta = change.positionChangeIgnoreConsumed()
                deltaX += delta.x
                deltaY += delta.y
                if (!slopDirectionDecided) {
                    if (abs(deltaY) > slop && abs(deltaY) > abs(deltaX)) {
                        verticalFirst = true
                        slopDirectionDecided = true
                    } else if (abs(deltaX) > slop) {
                        slopDirectionDecided = true
                    }
                }
            }
            // 方向按**整段手势**判，而不是「谁先越过 slop」。
            // 真机起手常常先往下沉几像素再横向划（从按钮、文字上起手尤其如此）；
            // 旧逻辑一旦看到纵向先过 slop 就永久放弃，同一段手势时灵时不灵。
            // 现在只要累计位移横向占优、越过 slop 后再走 6dp 就按横向处理；
            // 以纵向为主的手势仍然留给列表滚动。
            if (abs(deltaX) <= slop || abs(deltaX) <= abs(deltaY)) return@awaitEachGesture
            if (abs(deltaX) - slop < extraPx) return@awaitEachGesture
            val swipeRight = deltaX > 0f
            // 这个观察者只处理调用方关心的一侧；另一侧直接让位
            if (swipeRight && latestOnSwipeBack == null) return@awaitEachGesture
            if (!swipeRight && latestOnSwipeForward == null) return@awaitEachGesture
            // 起手落在独占控件（如「我的」页的主题三档）上：这次手势归控件，
            // 页面级翻页一律让位。点按（没越过 slop）本来就走不到这里。
            if (SwipeBackControlUsage.exclusiveDownCount > exclusiveDownBaseline) {
                return@awaitEachGesture
            }
            // 横向行真的滚动了：位移已经被行用掉，让位
            if (SwipeBackControlUsage.valueChangeCount > controlValueBaseline) {
                return@awaitEachGesture
            }
            if (pagerState != null) {
                if (pagePx <= 0f) return@awaitEachGesture
                val currentPosition = pagerState.currentPage + pagerState.currentPageOffsetFraction
                val pagerMovedPx = if (swipeRight) {
                    (startPosition - currentPosition) * pagePx
                } else {
                    (currentPosition - startPosition) * pagePx
                }
                val pagerMoved = pagerMovedPx >= extraPx
                if (latestRequirePagerMovement) {
                    // 内容区：pager 必须真的被这次拖动推动。两个例外——
                    // 1) 横向滚动行自己消费了指针、pager 不会动：只有行没滚动（已到左端）
                    //    才把这次滑动交给翻页；行滚动了就继续让行回卷；
                    // 2) 斜向起手：手指先纵向越过 slop，外层纵向列表吃掉了手势导致 pager
                    //    没跟手——只限非文本输入区域。输入框内长按拖选区同样让 pager 不动，
                    //    但那是编辑文字，不能当成翻页。
                    if (!pagerMoved) {
                        val controlPressed = SwipeBackControlUsage.downCount > controlDownBaseline
                        val controlChanged = SwipeBackControlUsage.valueChangeCount > controlValueBaseline
                        val handoffFromScrollRow = controlPressed && !controlChanged
                        val startedInTextInput =
                            SwipeBackControlUsage.textInputDownCount > textInputDownBaseline
                        val outerVerticalListAteSlop = verticalFirst && !startedInTextInput
                        if (!handoffFromScrollRow && !outerVerticalListAteSlop) return@awaitEachGesture
                    }
                } else {
                    // 顶部预览区：预览轮播自己被推动时让给轮播
                    if (pagerMoved) return@awaitEachGesture
                }
            }
            if (swipeRight) latestOnSwipeBack?.invoke() else latestOnSwipeForward?.invoke()
        }
    }
}

/**
 * 以**手势优先级**把 pager 动画到 [targetPage]。
 *
 * 不能直接调 `animateScrollToPage`：松手那一刻 pager 自身的回弹事务还占着滚动锁，
 * 标准实现以 Default 优先级进入，动画刚启动就被打断——表现就是「右滑后页面弹回」。
 *
 * 这里以 UserInput 优先级接管同一把锁，并沿用 pager 默认的 spring 曲线：
 * 此时手指已抬起，没有需要跟随的真实拖拽，而**新的用户操作仍能以同等优先级打断它**——
 * 页签点击也走这里，所以「翻页动画播到一半点另一个页签」照样立即生效。
 *
 * 位移按「当前页 + 页内偏移」折算：与 [PagerState.animateScrollToPage] 在相邻页上一致；
 * 分段 pager 只有两页，本 App 的用途（右滑返回、页签点击、预览卡编辑）都是相邻页。
 */
internal suspend fun PagerState.animateToPageOnUserInput(targetPage: Int) {
    val pageStep = layoutInfo.pageSize + layoutInfo.pageSpacing
    if (pageStep <= 0) {
        // 首帧还没量出页宽：退回标准实现（它会等首次布局完成）
        animateScrollToPage(targetPage)
        return
    }
    val distance = (targetPage - (currentPage + currentPageOffsetFraction)) * pageStep
    if (distance == 0f) return
    // 系统关了动画：同样以 UserInput 优先级接管滚动锁，但一帧内落位，不播弹簧
    if (!AppMotion.systemAnimationsEnabled) {
        scroll(MutatePriority.UserInput) { scrollBy(distance) }
        return
    }
    scroll(MutatePriority.UserInput) {
        var scrolled = 0f
        // 用 standard() 令牌（380 刚度）而不是裸 spring()：
        // Compose 的 spring() 默认是 DampingRatioNoBouncy + StiffnessMedium = 1500，
        // 比全 App 其余弹簧硬近 4 倍，翻页会比按钮回弹明显更「急」。
        animate(0f, distance, animationSpec = AppMotion.standard()) { value, _ ->
            scrolled += scrollBy(value - scrolled)
        }
    }
}
