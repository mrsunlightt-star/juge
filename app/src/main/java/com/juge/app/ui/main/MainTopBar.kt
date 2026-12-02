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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Shadow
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 顶栏图标的墨色，随日夜动画进度连续插值。
 *
 * 2026-12 用户第六次反馈（当前取值，也是方向最彻底的一次）：用户给了两张参考图，
 * 要的是那套 icon 语言本身——**线性描边、圆头、中性灰、图形周围什么都没有**。
 * 所以这一版不只是改色值，形状与「图标外层那圈东西」一起换掉了：
 *
 * - 图形换成 [TopBarGlyphs]（手写的线性矢量），不再用 Material 的实心图标；
 * - **去掉弧线环**：参考图两张里，图标周围都是干净背景，一个圈都没有。
 *   环是为了回答「这能不能点」而加的，代价是两颗按钮始终挂着一道框；
 *   现在可点性由 48dp 热区 + 按下反馈承担（见 [HeroIconButton]）；
 * - **去掉描边晕**：那是给纯白实心图标兜底的补丁。线性图标笔画只有 2.2/24，
 *   四周留白本身就把它从插画里分出来了，再描一圈只会让细线糊掉。
 *
 * 色值取「与参考图同档的中性色」，而不是插画配色的深墨：
 * - 日间 [HeroGlyphInkDay] #2A3136：参考图亮色底的墨是 #656566（中性、不带蓝调），
 *   但那是压在白纸上的；这里压在饱和度很高的天空/树冠上，直接取 #656566 只有 1.0:1
 *   （实测），等于消失。所以保持中性（三通道几乎相等），只把明度压到天空段约 4:1；
 * - 夜间 [HeroGlyphInkNight] #F2F4F5：参考图深色底的墨 #A7A8AA 压在 #17191A 上约 6:1，
 *   而这个 App 的夜色英雄图被压暗到 0.05~0.17 的亮度带、且头顶还有一层黑渐变，
 *   取 #A7A8AA 只剩 2.6:1 上下。折中到接近白但留一丝灰（不是纯白），
 *   与参考图「浅灰而非纯白」的取舍一致。
 *
 * 半透明**绝对不能**用来降存在感：插画会从笔画里透出来，图标立刻发脏（已实测否掉）。
 * 只有不透明色才有干净轮廓——所以这里动的是色值，不是 alpha。
 */
private val HeroGlyphInkDay = Color(0xFF2A3136)
private val HeroGlyphInkNight = Color(0xFFF2F4F5)

/** 顶部英雄图上的白字阴影：亮色天空与深色夜空都能保持可读 */
private val HeroTextShadow = Shadow(
    color = Color.Black.copy(alpha = 0.45f),
    offset = Offset(0f, 1.5f),
    blurRadius = 7f,
)

/**
 * 顶栏图标本身。
 *
 * 2026-12 用户第六次反馈后，这里**只剩一次 `Icon`**：不再画放大 8% 的描边副本。
 * 那层晕是给纯白实心图标兜底的（实心色块一旦落进浅色树冠就糊成一片），
 * 而现在的矢量是 2.2/24 的线性描边、四周留白，本身就与插画分得开；
 * 再叠一圈只会把细线压成一团灰（参考图里也没有任何描边）。
 *
 * 尺寸 22dp 保持不变：24 的 viewport 缩到 22dp，笔画约 2.0dp，
 * 与参考图 38dp 图标上 4px 的笔画（≈ 2.1dp @ 22dp）同档。
 */
@Composable
private fun HeroGlyph(
    imageVector: ImageVector,
    contentDescription: String?,
    ink: Color,
    modifier: Modifier = Modifier,
) {
    Icon(
        imageVector = imageVector,
        contentDescription = contentDescription,
        tint = ink,
        modifier = modifier.size(22.dp),
    )
}

/**
 * 顶栏图标按钮：**只有图标 + 48dp 热区，没有底圆、没有弧线环**。
 *
 * 2026-12 用户第六次反馈（参考图两张）：图标周围是干净背景，不挂任何框。
 * 之前那圈 0.75dp / 30% 的弧线是回答「这能不能点」的补丁，代价是两颗按钮
 * 始终挂着一道框，且在不同插画区域上粗细观感不一致。现在把可点性交回按下反馈：
 * - 按下时图标按 [AppMotion.PressedScale] 微缩并压深/提亮（[ink] 由调用方按进度算），
 *   配合触感——这是 iOS 工具栏图标的常规做法，静息态完全干净；
 * - 48dp 热区不变，仍满足 Material 的最小触控尺寸；
 * - 不再画默认圆形 Ripple（`indication = null`），按下反馈只由缩放承担，
 *   避免在插画上闪出一圈灰色涟漪。
 *
 * ⚠️ 不要为了「看得出是按钮」再把环加回来：参考图与用户这次的诉求都是「干净」。
 * 可点性的兜底放在**按下反馈**与**语义标签**（[onClickLabel]）上。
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
            modifier = Modifier.scale(glyphScale),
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
    var isRefreshing by remember { mutableStateOf(false) }
    // 48dp 热区保留，但不再画默认圆形 Ripple；按钮反馈由触感和图标状态承担。
    val refreshInteraction = remember { MutableInteractionSource() }
    val themeInteraction = remember { MutableInteractionSource() }
    // 刷新 / 日夜两颗按钮**不画底色圆**（用户反馈：白圆压在天空上很突兀），
    // 只留图标直接浮在英雄图上，与背景融为一体。
    //
    // 图标墨色（[HeroGlyphInkDay] / [HeroGlyphInkNight]）按日夜动画进度**连续插值**。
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
            // 视觉只剩 22dp 线性图标，热区仍由外层 48dp 保证；可点性靠按下反馈表达
            HeroIconButton(
                interactionSource = refreshInteraction,
                onClickLabel = "刷新数据",
                enabled = !isRefreshing,
                ink = glyphInk,
                onClick = {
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
                // 图标直接浮在英雄图上。尺寸保持 22dp（= 参考图 38dp 图标里 4px 笔画的等效值）。
                if (isRefreshing) {
                    // 转圈与图标同一墨色：刷新中不该突然亮一圈纯白
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = glyphInk,
                        strokeWidth = 2.dp
                    )
                } else {
                    HeroGlyph(
                        imageVector = TopBarGlyphs.Refresh,
                        contentDescription = "刷新数据",
                        ink = glyphInk,
                    )
                }
            }

            // 夜色开关：与刷新按钮同款线性图标 + 48dp 热区
            HeroIconButton(
                interactionSource = themeInteraction,
                onClickLabel = if (isDarkTheme) "切换为日间模式" else "切换为夜间模式",
                ink = glyphInk,
                onClick = {
                    onToggleDarkTheme()
                },
            ) {
                Crossfade(
                    targetState = isDarkTheme,
                    animationSpec = tween(AppMotion.ThemeMs),
                    label = "themeIconCrossfade",
                ) { dark ->
                    HeroGlyph(
                        // 用户给的 routine 图标本身就是「半明半暗 + 光芒」，
                        // 一枚就表达了双向切换，不再按模式换形状。
                        imageVector = TopBarGlyphs.Theme,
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
