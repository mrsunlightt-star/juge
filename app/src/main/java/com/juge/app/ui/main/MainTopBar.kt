package com.juge.app.ui.main

import android.widget.Toast
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.juge.app.ReminderWidgetProvider
import com.juge.app.data.Category
import com.juge.app.data.DbHelper
import com.juge.app.data.Reminder
import com.juge.app.data.TrialManager
import com.juge.app.data.WidgetConfig
import com.juge.app.pay.ProProduct
import com.juge.app.ui.theme.AppMotion
import com.juge.app.ui.theme.AppShape
import com.juge.app.ui.theme.AppShadows
import com.juge.app.ui.theme.AppType
import com.juge.app.ui.theme.LocalAppDarkThemeProgress
import com.juge.app.ui.theme.premiumGold
import com.juge.app.ui.theme.premiumGoldEnd
import com.juge.app.ui.theme.premiumGoldInk
import com.juge.app.ui.theme.rememberAppHaptics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 顶栏图标的「白墨」：图标本体与弧线环**共用这一套**，随日夜动画进度插值。
 *
 * 为什么不再用纯白 `Color.White`（2026-12 用户反馈：图标比弧线亮太多、太突出）：
 * - 图标原本是 100% 纯白，弧线只有 30% 不透明度，两者视觉重量差了三倍多；
 * - 而且英雄图在夜间被压暗到 `dimInk #1A1A1A`（顶部 64%），背景亮度从 0.225 掉到 0.049，
 *   同一个纯白图标的对比度从 3.82:1 涨到 **10.5:1**——这就是「夜里更刺眼」的根源，
 *   不是错觉。所以跟随主题的正确方向是**夜间把墨色压暗**，而不是提亮。
 *
 * 取值不是让两边 alpha 相等：**实心形状和 0.75dp 细线的可读阈值完全不同**。
 * 弧线在 1.56:1 时仍是一道清晰的圈，而 22dp 实心图形压到同一对比度就只剩一团灰影。
 * 这里按「观感等重」取，两端实测：
 * - 日间 [HeroGlyphInkDay] #D4DDE3 → 天空上 2.77:1，仍是清楚的浅灰白字形；
 * - 夜间 [HeroGlyphInkNight] #8E9BA4 → 压暗后的插画上约 3.4:1，与日间的观感对齐，
 *   不再是夜里那团发光的白。
 *
 * 半透明白**绝对不能**用来降白度：插画会从字形里透出来，图标立刻发脏（已实测否掉）。
 * 只有不透明浅灰才有干净的轮廓——所以这里动的是色值，不是 alpha。
 */
private val HeroGlyphInkDay = Color(0xFFD4DDE3)
private val HeroGlyphInkNight = Color(0xFF909699)

/**
 * 图标背后那层「形状描边」的强度（日夜同值）。
 *
 * 墨色降到浅灰后，描边不需要原来 35% 那么重——那是给纯白图标兜底的。
 * 现在 18% 足够在任何插画区域保住轮廓，又不会让字形镶一圈黑边。
 */
private const val HeroGlyphHaloAlpha = 0.18f

/** 顶部英雄图上的白字阴影：亮色天空与深色夜空都能保持可读 */
private val HeroTextShadow = Shadow(
    color = Color.Black.copy(alpha = 0.45f),
    offset = Offset(0f, 1.5f),
    blurRadius = 7f,
)

/**
 * 顶栏图标的「形状描边」。
 *
 * 图标直接压在插画上：墨色浅灰时，在亮蓝天空段够清楚，
 * 但背景扫到树冠、白云、沙滩这些浅色区域时会整个糊进去。
 *
 * 这里不是给图标套圆底，而是**按图标自身的形状**描一圈深色：
 * 同一个 `ImageVector` 先画一份放大 8%、下移 0.5dp 的深色副本（[HeroGlyphHaloAlpha] 18% 黑），
 * 再把浅灰图标压上去。观感与「句阁 / DeskQuotes」品牌字那层文字阴影同源，
 * 且在任何背景上都保得住轮廓。
 *
 * 为什么不用 `setShadowLayer`：阴影层只对直接用带阴影的 Paint 绘制的图元生效，
 * `Icon` 的矢量绘制路径不经过它，实测在 Robolectric/真机上都画不出东西。
 *
 * @param ink 图标本体的墨色，由 [MainTopBar] 按日夜进度算好后传入——
 *   描边这一层始终是黑的，不随主题走：它承担的是「轮廓」，不是「亮度」。
 */
@Composable
private fun HeroGlyph(
    imageVector: ImageVector,
    contentDescription: String?,
    ink: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = imageVector,
            contentDescription = null,
            tint = Color.Black.copy(alpha = HeroGlyphHaloAlpha),
            modifier = Modifier
                .size(22.dp)
                .graphicsLayer {
                    // 只放大 8%：让描边贴着图标轮廓约 0.6dp，再胖就成了一圈黑饼
                    scaleX = 1.08f
                    scaleY = 1.08f
                    translationY = 0.5.dp.toPx()
                },
        )
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            tint = ink,
            modifier = Modifier.size(22.dp),
        )
    }
}

/** 顶栏圆形图标的弧线环直径：与已激活态的金色 PRO 圆钮同尺寸，同排三颗控件共用一套节奏 */
private val HeroRingSize = 38.dp

/**
 * 弧线环的线宽：**发丝级**。
 *
 * 1.5dp 的版本在真机上是「一圈实心边框」，亮色插画和夜色压暗图上都很扎眼（2026-12 用户实测反馈）。
 * 收到 0.75dp 后它只作为轮廓提示存在——看得见是一颗按钮，但不参与画面构图。
 */
private val HeroRingStroke = 0.75.dp

/**
 * 静息时的弧线不透明度。
 *
 * 白弧在英雄图上的对比度天然很高（白天约 4:1，夜里插画被压暗后更高），
 * 满不透明时整圈会抢走图标本身的视觉重心。30% 是实测能读出「一个圈」的最低一档，
 * 再低（22% / 16%）在树冠的浅色斑上就断了。
 */
private const val HeroRingAlphaIdle = 0.30f

/** 按下时弧线升到 100%：短促的一次「亮起来」，是按下反馈的主体 */
private const val HeroRingAlphaPressed = 1f

/**
 * 顶栏圆形图标按钮：**透明底 + 一圈发丝级弧线**。
 *
 * 2026-12 用户反馈：去掉实心底圆后图标只剩一个白图形，看不出是可点的按钮。
 * 这里不把底圆加回来（那正是前一版被否掉的做法），只沿圆钮轮廓画一圈细弧：
 * - 环径 [_HeroRingSize]（38dp），与已激活态的金色 PRO 圆钮同尺寸，三颗控件圆心与节奏一致；
 * - 线宽 [_HeroRingStroke]（0.75dp）、静息不透明度 [_HeroRingAlphaIdle]（30%）：
 *   第一版做成 1.5dp / 90% 还垫了深色晕，真机上等于又加回一圈实心边框，
 *   日夜两种模式下都太抢眼（用户实测反馈）。现在它是轮廓提示，不是描边装饰——
 *   看得出一颗按钮，但不参与画面构图；
 * - 整圆用带 [StrokeCap.Round] 的 `drawArc` 画，两端圆头互相吃掉接缝，
 *   读起来是一条连贯的弧，不会像 `drawCircle` 那样出现封口接头；
 * - 底仍然是空的：环内不填任何颜色，[onClick] 只由外层 48dp 热区承担；
 * - 按下时弧线升到不透明、图标按 [AppMotion.PressedScale] 微缩，
 *   配合触感给出按下的回应——「可点」这件事主要靠按下反馈表达，静息态保持安静。
 */
@Composable
private fun HeroIconButton(
    interactionSource: MutableInteractionSource,
    onClickLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    ink: Color,
    content: @Composable () -> Unit,
) {
    val pressed by interactionSource.collectIsPressedAsState()
    val ringAlpha by animateFloatAsState(
        targetValue = if (pressed && enabled) HeroRingAlphaPressed else HeroRingAlphaIdle,
        animationSpec = AppMotion.fast(),
        label = "heroRingAlpha",
    )
    val glyphScale by animateFloatAsState(
        targetValue = if (pressed && enabled) AppMotion.PressedScale else 1f,
        animationSpec = AppMotion.press,
        label = "heroGlyphScale",
    )

    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClickLabel = onClickLabel,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(HeroRingSize)
                .scale(glyphScale)
                .drawBehind {
                    // 线宽收在 38dp 盒子内侧，环不会顶出热区
                    val width = HeroRingStroke.toPx()
                    val inset = width / 2f
                    drawArc(
                        // 弧线与图标同一套墨色：只靠 alpha 拉开「轮廓 vs 主体」的层级，
                        // 不再是一个纯白、一个浅灰——那样两边永远对不上（用户反馈）。
                        color = ink.copy(alpha = ringAlpha),
                        startAngle = 0f,
                        // 359° + 圆头收口：两端圆头各伸出半个线宽，把 1° 的缝吃掉，
                        // 整圈看起来没有接头；用 360° 反而会在接缝处堆出一个小凸包。
                        sweepAngle = 359f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - width, size.height - width),
                        style = Stroke(width = width, cap = StrokeCap.Round),
                    )
                },
            contentAlignment = Alignment.Center,
            content = { content() },
        )
    }
}

/**
 * 顶部导航栏：品牌标题 + 刷新按钮 + 夜色开关 + 会员入口 + 开发开关。
 *
 * 会员入口按激活状态分流（产品要求，2026-10）：
 * - **未激活**：保持金色的「激活PRO ￥2.99」胶囊，视觉高度与同排圆钮一致；
 * - **已激活**：收成 38×38dp 金色圆钮，与刷新/日夜的尺寸和触控节奏一致。
 *
 * 刷新与日夜两颗按钮**没有填充底色圆**（2026-11 用户反馈：白色 38dp 实心圆钮压在
 * 天空插画上很突兀，希望「和背景融为一体」），只沿轮廓留一圈**发丝级**弧线：
 * - 2026-12 用户反馈其一：去掉实心圆后图标只剩一个白图形，用户看不出这是可点的按钮。
 *   于是按 [HeroIconButton] 画一圈 0.75dp 的弧线——环内仍然是透明的，不加填充底色，
 *   既保住「和背景融为一体」，又用「一个圆圈 = 一颗按钮」的通用约定把可点性说清楚；
 * - 第一版做成 1.5dp / 90% 不透明、还垫了层深色晕，真机上等于又加回一圈实心边框，
 *   亮色插画与夜色压暗图上都太抢眼。现在静息只有 30% 不透明度，
 *   它是轮廓提示而不是描边装饰；**可点性主要靠按下反馈表达**（弧线亮到 100% + 图标微缩）；
 * - 2026-12 用户反馈其二：图标是纯白、弧线只有 30%，**图标比弧线亮太多**，
 *   而且希望图标亮度**跟着日夜模式一起变**。现在两者共用一套墨色
 *   （[HeroGlyphInkDay] / [HeroGlyphInkNight]，按主题进度插值），只靠 alpha 拉开层级；
 *   夜间把墨色压暗是必须的——英雄图在夜里被压暗到 64%，同一纯白的对比度会从
 *   3.82:1 涨到 10.5:1，那正是「夜里更刺眼」的来源；
 * - 弧线环外径 38dp，与已激活态的金色 PRO 圆钮同尺寸，同排三颗控件的圆心与节奏一致；
 * - 图标 + 按自身形状的 18% 黑描边（[HeroGlyph]），与「句阁 / DeskQuotes」
 *   品牌字那层文字阴影同源：轮廓可读性由它保证，不靠外圈那条弧；
 * - 48dp 触控热区不变，不画默认圆 Ripple；
 * - 日夜切换时图标的**形状**仍是月亮 ↔ 太阳（Crossfade），**墨色**随主题进度连续插值。
 *
 * 从 MainAppScreen 原样搬出（第 3/3 步拆 MainActivity），只把内联闭包改成入参：
 * 刷新结果、激活状态变化、打开支付弹窗/账户中心四个动作交回调用方。
 */
@Composable
fun MainTopBar(
    isActivated: Boolean,
    dbHelper: DbHelper,
    trialManager: TrialManager,
    scope: CoroutineScope,
    onReloaded: (List<Reminder>, List<Category>, List<WidgetConfig>) -> Unit,
    onActivatedChange: (Boolean) -> Unit,
    onOpenPro: () -> Unit,
    onOpenStatus: () -> Unit,
    isDarkTheme: Boolean,
    onToggleDarkTheme: () -> Unit
) {
    val context = LocalContext.current
    val haptics = rememberAppHaptics()
    var isRefreshing by remember { mutableStateOf(false) }
    // 48dp 热区保留，但不再画默认圆形 Ripple；按钮反馈由触感和图标状态承担。
    val refreshInteraction = remember { MutableInteractionSource() }
    val themeInteraction = remember { MutableInteractionSource() }
    // 刷新 / 日夜两颗按钮**不画底色圆**（用户反馈：白圆压在天空上很突兀），
    // 只留图标直接浮在英雄图上，与背景融为一体。
    //
    // 图标 + 弧线共用一套「白墨」（[HeroGlyphInkDay] / [HeroGlyphInkNight]），
    // 按日夜动画进度连续插值——**这是 2026-12 用户反馈的直接结果**：
    // 「图标比弧线亮，太突出，而且希望跟着明暗模式一起变」。
    // 必须读 LocalAppDarkThemeProgress 而不是 isDarkTheme 布尔：
    // 布尔在点击瞬间翻转，图标会先跳到终态而英雄图还在 420ms 的压暗渐变里，
    // 观感就是画面闪一下（同 MainScreenBackground 与 AppMenu 的既有约定）。
    val themeProgress = LocalAppDarkThemeProgress.current.coerceIn(0f, 1f)
    val glyphInk = lerp(HeroGlyphInkDay, HeroGlyphInkNight, themeProgress)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(
                text = "句阁",
                style = AppType.brand.copy(shadow = HeroTextShadow),
                color = Color.White
            )
            Text(
                text = "DeskQuotes",
                style = AppType.brandSub.copy(shadow = HeroTextShadow),
                color = Color.White.copy(alpha = 0.82f)
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            // 图标没有底圆后，48dp 热区自身就会撑出约 26dp 的图标间距；
            // 再叠 12dp 行距会显得两颗按钮彼此远离，这里把额外间距收掉。
            horizontalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            // 视觉只剩 22dp 图标，热区仍由外层 48dp 保证；可点性由一圈 38dp 弧线表达
            HeroIconButton(
                interactionSource = refreshInteraction,
                onClickLabel = "刷新数据",
                enabled = !isRefreshing,
                ink = glyphInk,
                onClick = {
                    haptics.click()
                    isRefreshing = true
                    scope.launch {
                        try {
                            val (rems, cats, configs) = withContext(Dispatchers.IO) {
                                Triple(
                                    dbHelper.getAllReminders(),
                                    dbHelper.getAllCategories(),
                                    dbHelper.getAllWidgetConfigs()
                                )
                            }
                            onReloaded(rems, cats, configs)
                            ReminderWidgetProvider.triggerUpdateAllWidgets(context)
                            Toast.makeText(context, "数据已同步刷新", Toast.LENGTH_SHORT).show()
                        } catch (t: Throwable) {
                            Toast.makeText(context, "刷新失败，请重试", Toast.LENGTH_SHORT).show()
                        } finally {
                            isRefreshing = false
                        }
                    }
                },
            ) {
                // 图标直接画在英雄图上（环内不填色）。尺寸从 20dp 提到 22dp，
                // 少了圆面托底时 20dp 描边图标在亮蓝天空上偏碎。
                if (isRefreshing) {
                    // 转圈与图标同一墨色：刷新中不该突然亮一圈纯白
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = glyphInk,
                        strokeWidth = 2.dp
                    )
                } else {
                    HeroGlyph(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "刷新数据",
                        ink = glyphInk,
                    )
                }
            }

            // 夜色开关：与刷新按钮同款弧线环 + 48dp 热区
            HeroIconButton(
                interactionSource = themeInteraction,
                onClickLabel = if (isDarkTheme) "切换为日间模式" else "切换为夜间模式",
                ink = glyphInk,
                onClick = {
                    haptics.tap()
                    onToggleDarkTheme()
                },
            ) {
                Crossfade(
                    targetState = isDarkTheme,
                    animationSpec = tween(AppMotion.ThemeMs),
                    label = "themeIconCrossfade",
                ) { dark ->
                    HeroGlyph(
                        imageVector = if (dark) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                        contentDescription = if (dark) "切换为日间模式" else "切换为夜间模式",
                        ink = glyphInk,
                    )
                }
            }

            if (isActivated) {
                // 已激活：收成与刷新/日夜同尺寸的金色圆钮，外层 48dp 补足触控热区。
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(
                            onClickLabel = "查看会员状态",
                            role = Role.Button,
                        ) {
                            haptics.click()
                            onOpenStatus()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .shadow(
                                elevation = AppShadows.control,
                                shape = CircleShape,
                                clip = false,
                                ambientColor = AppShadows.ambientShadow,
                                spotColor = AppShadows.spotShadow,
                            )
                            .clip(CircleShape)
                            .background(
                                Brush.horizontalGradient(listOf(premiumGold, premiumGoldEnd)),
                                CircleShape,
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WorkspacePremium,
                            contentDescription = "PRO 会员",
                            tint = premiumGoldInk,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            } else {
                // 未激活：保持原来的金色待激活胶囊（文案/配色/热区都不变，只有价格跟着定价走）
                val badgeBg = Brush.horizontalGradient(listOf(premiumGold, premiumGoldEnd))
                // 金色底用深棕字，既保留 PRO 的金色识别，又满足 4.5:1
                val badgeContent = premiumGoldInk

                // 胶囊与同排圆钮统一为 38dp 高，外层 48dp 补足触控热区
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(AppShape.pill)
                        .clickable(
                            onClickLabel = "打开 PRO 激活",
                            role = Role.Button,
                        ) {
                            haptics.click()
                            onOpenPro()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .height(38.dp)
                            .shadow(
                                elevation = AppShadows.control,
                                shape = AppShape.pill,
                                clip = false,
                                ambientColor = AppShadows.ambientShadow,
                                spotColor = AppShadows.spotShadow,
                            )
                            .clip(AppShape.pill)
                            .background(badgeBg)
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 与其他顶栏按钮保持同一视觉尺寸和线性图标语言
                        Icon(
                            imageVector = Icons.Outlined.WorkspacePremium,
                            contentDescription = null,
                            tint = badgeContent,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "激活PRO ${ProProduct.PRICE_TEXT}",
                            style = AppType.label,
                            color = badgeContent
                        )
                    }
                }
            }

            // ⚠️ 开发期临时开关：一键在「已激活 / 未激活」之间切换，用于验证付费墙与锁定态。
            // 只在 debug 构建组进 UI：注释里写的"发布前整块删除"靠人记得总会忘——
            // 它一旦随正式包发布，等于把付费墙拆了（顶部一枚开关即可全量解锁）。
            // 要恢复调试能力，构建变体选 debug 即可。
            if (com.juge.app.BuildConfig.DEBUG) {
                DevProToggle(
                    activated = isActivated,
                    onToggle = { checked ->
                        if (checked) {
                            // 只有 debug 包才能这么激活；release 里 activateDebug() 直接返回 false
                            trialManager.activateDebug()
                        } else {
                            trialManager.resetActivation()
                        }
                        onActivatedChange(checked)
                        ReminderWidgetProvider.triggerUpdateAllWidgets(context)
                        Toast.makeText(
                            context,
                            if (checked) "开发开关：已切换到 PRO" else "开发开关：已切换到免费",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                )
            }
        }
    }
}
