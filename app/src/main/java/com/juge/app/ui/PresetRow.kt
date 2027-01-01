package com.juge.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.juge.app.WidgetCanvasRenderer
import com.juge.app.data.WidgetStyle
import com.juge.app.ui.AppText
import com.juge.app.ui.theme.AppTextRole
import com.juge.app.ui.theme.AppShape
import com.juge.app.ui.theme.AppSpacing
import com.juge.app.ui.theme.AppType
import com.juge.app.ui.theme.appFontWeight
import com.juge.app.ui.theme.accentBlue
import com.juge.app.ui.theme.selectBlue
import com.juge.app.ui.theme.textGray
import com.juge.app.ui.theme.textPrimary
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 缩略图卡片的统一外框：旧版 150×80 的 1.2 倍（用户定档：再大就显得整行笨重）。
 *
 * 同一行里混着 4×2 与 4×4 风格（例如萌宠行的萌宠乐园、明信片行的天气盒子），
 * 如果让每张图按自身比例决定宽高，行高会被最大的方形卡撑住，前面的横卡被顶出
 * 一大块空白。因此所有条目共用这个盒子，图在盒内等比居中。
 */
internal val PresetThumbnailBox = IntSize(180, 96)

/**
 * 按风格的最佳显示尺寸算出**实际渲染画布**，保证内容比例不变、并尽量填满
 * [PresetThumbnailBox]：4×2（250×110）→ 180×79，4×4（250×250）→ 96×96。
 *
 * 旧版所有缩略图都塞进 150×80 的横版画布：4×4 的方形组件被纵向压到 44%，
 * 在行里看起来就是一张扁卡。现在渲染画布与组件真实比例一致，方形不再被压扁。
 */
internal fun presetThumbnailSize(style: WidgetStyle): IntSize {
    val best = style.bestDisplaySize
    val aspect = best.widthDp.toFloat() / best.heightDp
    val boxAspect = PresetThumbnailBox.width.toFloat() / PresetThumbnailBox.height
    return if (aspect >= boxAspect) {
        // 比盒子更宽：贴满宽度，上下留白
        IntSize(
            PresetThumbnailBox.width,
            (PresetThumbnailBox.width / aspect).roundToInt().coerceAtLeast(1)
        )
    } else {
        // 比盒子更方：贴满高度，左右留白
        IntSize(
            (PresetThumbnailBox.height * aspect).roundToInt().coerceAtLeast(1),
            PresetThumbnailBox.height
        )
    }
}

/**
 * 通用风格预设横滑行：「个性定制」页的三行预设共用同一份缩略图渲染。
 *
 * 各行的容器、选中规则与点击行为本就不同，因此这些差异以参数形式显式表达；
 * 真正重复的部分（按最佳显示尺寸等比缩放的缩略图渲染与缓存、免费角标、名称排版）
 * 只保留这一份实现。
 *
 * @param onPresetClick 点击回调，只拿到原始 preset；是「仅预览」还是「套用并落库」
 *   （含会员拦截）由调用方决定，统一走 `previewOrApplyPreset`
 * 缩略图选中时显示 3dp `categoryChipSelected` 状态环（与「录入新句」主按钮同色），未选中时不显示环（2026-12-28 用户要求）；
 * 名称的 `accentBlue` + SemiBold 字重和读屏「已选中」同时保留。
 * @param imageContentDescription 缩略图的无障碍描述；两处文案不同，故由调用方给定
 * @param nameColor 名称配色规则（默认仅选中项用强调色；免费用角标单独表达）
 * @param titleAction 行标题右端的入口文案（如「全部 20 款 ›」）；null 不渲染入口
 * @param onTitleAction 行标题入口的点击回调
 */
@Composable
fun PresetRow(
    presets: List<Pair<String, WidgetStyle>>,
    title: String? = null,
    titleAction: String? = null,
    onTitleAction: (() -> Unit)? = null,
    onPresetClick: (presetName: String, preset: WidgetStyle) -> Unit,
    modifier: Modifier = Modifier,
    isSelected: (WidgetStyle) -> Boolean = { false },
    contentScale: ContentScale = ContentScale.Crop,
    imageContentDescription: (index: Int, presetName: String) -> String = { _, presetName -> presetName },
    titleColor: Color = textGray,
    titleBottomSpacing: Dp = AppSpacing.itemGap,
    nameFontWeight: FontWeight? = FontWeight.Normal,
    itemSpacing: Dp = AppSpacing.itemGap,
    nameTopPadding: Dp = 4.dp,
    // @Composable 函数类型：lambda 体里要读主题感知令牌（夜色模式下名称色随调色板切换）
    nameColor: @Composable (isPro: Boolean, isSelected: Boolean) -> Color = { isPro, isSelected ->
        when {
            isSelected -> accentBlue
            isPro -> textGray
            else -> textPrimary
        }
    }
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    Column(modifier = modifier) {
        if (title != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppText(
                    text = title,
                    role = AppTextRole.sectionTitleNeutral,
                    color = titleColor,
                    modifier = Modifier.weight(1f),
                )
                if (titleAction != null && onTitleAction != null) {
                    AppText(
                        text = titleAction,
                        role = AppTextRole.sectionTitleNeutral,
                        modifier = Modifier
                            .clickable(onClickLabel = "浏览全部风格") { onTitleAction() }
                            // 热区补到 48dp：与行标题同一行、垂直居中；右缘贴齐内容右缘，
                            // 文本自身不加左右留白，避免右侧出现一条只属于链接的缩进。
                            .padding(start = 8.dp, top = 14.dp, bottom = 14.dp),
                    )
                }
            }
            if (titleBottomSpacing > 0.dp) {
                Spacer(modifier = Modifier.height(titleBottomSpacing))
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // 行滚动了就上报“用掉了这次横向位移”，页面手势层据此让位
                .horizontalControlUsage(scrollState)
                .horizontalScroll(scrollState),
            horizontalArrangement = Arrangement.spacedBy(itemSpacing),
            // 统一盒子后各条目同高，名称自然对齐；居中与底部对齐等价，保留居中
            verticalAlignment = Alignment.CenterVertically
        ) {
            presets.forEachIndexed { index, (presetName, preset) ->
                val isProPreset = WidgetStyle.isProPreset(preset)
                val selected = isSelected(preset)
                // 宽高都按风格的最佳显示尺寸来：4×2 矮宽、4×4 为正方形，
                // 不再把方形组件硬塞进横版画布
                val thumbSize = presetThumbnailSize(preset)
                val presetBitmap by produceState<Bitmap?>(
                    // 缓存已在则同帧就有图：滚动回来看不到空白帧
                    initialValue = WidgetCanvasRenderer.cachedThumbnail(
                        thumbSize.width, thumbSize.height, preset
                    ),
                    preset, presetName
                ) {
                    value = withContext(Dispatchers.Default) {
                        try {
                            WidgetCanvasRenderer.renderThumbnail(
                                context = context,
                                widthDp = thumbSize.width,
                                heightDp = thumbSize.height,
                                // 缩略图内不写风格名：名称以独立文本显示在缩略图下方
                                content = "",
                                style = preset
                            )
                        } catch (t: Throwable) {
                            Bitmap.createBitmap(
                                thumbSize.width, thumbSize.height, Bitmap.Config.ARGB_8888
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .width(PresetThumbnailBox.width.dp)
                        // 图片和名称属于同一个选择项：点到名称也要立即选中。
                        // 只给缩略图挂 clickable 时，4×4 风格的名称落在图片下方，
                        // 第一次点名称会被当成空白区吃掉，表现为“要点两次”。
                        // 不额外画整条目的按压反馈，视觉仍以选中描边为准。
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            // 选中态不只靠描边颜色：读屏也要听得出「已选中」。
                            onClickLabel = if (selected) "已选中" else null,
                        ) {
                            onPresetClick(presetName, preset)
                        },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    PresetSelectionRingBox(
                        selected = selected,
                        modifier = Modifier
                            .width(PresetThumbnailBox.width.dp)
                            .height(PresetThumbnailBox.height.dp),
                    ) {
                        if (presetBitmap != null) {
                            Image(
                                bitmap = presetBitmap!!.asImageBitmap(),
                                contentDescription = imageContentDescription(index, presetName),
                                modifier = Modifier.fillMaxSize(),
                                contentScale = contentScale
                            )
                        }

                        // 免费风格角标：当前只有「纯色圆角」一款免费，单独标出来避免与分类标题的"会员专属"混淆
                        if (!isProPreset) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(4.dp)
                                    .background(selectBlue, AppShape.badge)
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            ) {
                                AppText("免费", role = AppTextRole.badgeOnFill)
                            }
                        }

                        // 选中态由外框的状态环表达（未选中不显示环），不叠角标；
                        // 下方名称的 accentBlue + SemiBold 与 onClickLabel「已选中」同时保留。
                    }
                    Text(
                        text = presetName,
                        // AppType.body 自带的字重是 theme 算好的；这里覆写 nameFontWeight 后必须再过
                        // appFontWeight：它是 @Composable 的按模式缩放函数（暗色 -40%），
                        // 直接 copy(fontWeight = 原始值) 会在暗色里把这条规则漏掉。
                        style = AppType.body.copy(
                            fontWeight = appFontWeight(
                                if (selected) FontWeight.SemiBold
                                else nameFontWeight ?: FontWeight.Normal
                            )
                        ),
                        color = nameColor(isProPreset, selected),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = nameTopPadding)
                    )
                }
            }
        }
    }
}
