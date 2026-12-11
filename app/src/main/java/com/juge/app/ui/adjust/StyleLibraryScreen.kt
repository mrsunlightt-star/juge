package com.juge.app.ui.adjust

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.juge.app.WidgetCanvasRenderer
import com.juge.app.data.WidgetStyle
import com.juge.app.ui.AppIcon
import com.juge.app.ui.AppIcons
import com.juge.app.ui.AppFilterChip
import com.juge.app.ui.AppPrimaryButton
import com.juge.app.ui.AppText
import com.juge.app.ui.presetThumbnailSize
import com.juge.app.ui.theme.AppShape
import com.juge.app.ui.theme.AppSpacing
import com.juge.app.ui.theme.AppTextRole
import com.juge.app.ui.theme.AppType
import com.juge.app.ui.theme.accentBlue
import com.juge.app.ui.theme.borderBlue
import com.juge.app.ui.theme.cardBg
import com.juge.app.ui.theme.darkBg
import com.juge.app.ui.theme.selectBlue
import com.juge.app.ui.theme.surfaceSubtle
import com.juge.app.ui.theme.textGray
import com.juge.app.ui.theme.textPrimary
import com.juge.app.ui.theme.textTertiary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 全部风格页（补丁 4）。
 *
 * 现状 54 款风格只能靠四组横滑行找，既看不出总数与免费款，也记不住某款在第几行第几位。
 * 这里给一个可搜索、可筛的全屏网格；横滑行本身**一行不改**，继续作为直觉入口。
 *
 * 关键约束（继承自项目已有教训）：
 * - 缩略图必须走 [PresetStyleTile] 里现有的缓存渲染入口（`renderThumbnail` 带磁盘缓存），
 *   不能在这里另起炉灶，否则 54 张图会把列表拖到掉帧；
 * - 选中即回填：点卡片后把样式交回定制页，落库路径与现状完全一致（不新建草稿）；
 * - 返回后选中态仍由父级的 `selectedStyle.presetId` 决定，本页不保留任何状态。
 */
private enum class StyleFilter(val label: String) {
    ALL("全部"),
    CLASSIC("经典"),
    POSTCARD("明信片"),
    PET("萌宠"),
    FREE("免费"),
}

/** 一款风格在网格里的展示条目：样式 + 中文名 */
private data class StyleEntry(val name: String, val style: WidgetStyle)

@Composable
internal fun StyleLibraryScreen(
    selectedStyle: WidgetStyle,
    onApply: (WidgetStyle) -> Unit,
    onDismiss: () -> Unit,
) {
    val classic = remember {
        WidgetStyle.CLASSIC_PRESETS.map { StyleEntry(it.first, it.second) }
    }
    val pet = remember {
        WidgetStyle.PET_PRESETS.map { StyleEntry(it.first, it.second) }
    }
    val postcard = remember {
        // 三行明信片各自独立成组；去重按「素材名 + presetId」——三组里同一款风格
        // （如天气盒子）会以不同展示名出现，直接 distinctBy(name) 会把总数算少。
        (WidgetStyle.POSTCARD_LEADING_PRESETS +
            WidgetStyle.POSTCARD_CODE_PRESETS +
            WidgetStyle.POSTCARD_RENDERED_PRESETS)
            .distinctBy { it.second.presetId ?: it.second.presetImageResName ?: it.first }
            .map { StyleEntry(it.first, it.second) } +
            // 插画款（搏击俱乐部）只走「换插图」入口，不在任何横滑行里，但它是
            // PRESETS 的一员——否则入口写「54 款」、网格只有 53 款。
            WidgetStyle.ILLUSTRATION_PRESETS.map {
                StyleEntry(it.second, WidgetStyle.illustrationStyle(it.first, WidgetStyle.DEFAULT))
            }
    }

    var filter by remember { mutableStateOf(StyleFilter.ALL) }
    var query by remember { mutableStateOf("") }

    val allEntries = remember(classic, pet, postcard) {
        (classic + pet + postcard).distinctBy {
            it.style.presetId ?: it.style.presetImageResName ?: it.name
        }
    }
    val visible = remember(filter, query, allEntries) {
        val base = when (filter) {
            StyleFilter.ALL -> allEntries
            StyleFilter.CLASSIC -> classic
            StyleFilter.POSTCARD -> postcard
            StyleFilter.PET -> pet
            StyleFilter.FREE -> allEntries.filter { !WidgetStyle.isProPreset(it.style) }
        }
        val q = query.trim()
        if (q.isEmpty()) base else base.filter { it.name.contains(q, ignoreCase = true) }
    }
    val selectedEntry = allEntries.firstOrNull {
        it.style.presetId != null && it.style.presetId == selectedStyle.presetId
    }
    // 本页的选中草稿：点格子只「选中」，底部「套用风格」才回填并关闭。
    // 以前格子一点就 onApply + dismiss，底部按钮永远只能重复套用当前款，
    // 两步确认形同虚设；这里把选择与套用拆开。
    //
    // 保存 key（presetId 或展示名）而不是 WidgetStyle 本体：本页是全屏 Dialog，
    // Activity 重建/旋转后 showStyleLibrary 会 rememberSaveable 恢复，草稿也必须一起回来。
    // WidgetStyle 不是 Saveable，直接 remember 会让用户选到一半的选择凭空消失。
    val initialDraftKey = selectedEntry?.let { it.style.presetId ?: it.name }
    var draftKey by rememberSaveable { mutableStateOf(initialDraftKey) }
    val draftEntry = allEntries.firstOrNull { (it.style.presetId ?: it.name) == draftKey }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(darkBg)
            // 全屏 Dialog 里补上状态栏安全区，标题不会顶进刘海
            .statusBarsPadding()
            // 底部「套用风格」也不能压在手势条/导航栏下
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .height(48.dp)
                    .clickable(onClickLabel = "返回个性定制") { onDismiss() }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                AppIcon(
                    res = AppIcons.arrowBack,
                    contentDescription = "返回个性定制",
                    tint = textPrimary,
                )
            }
            AppText(
                text = "全部风格",
                role = AppTextRole.title,
                modifier = Modifier.weight(1f)
            )
        }

        // 搜索：本地过滤，不发请求。占位文案点明可搜什么，避免用户以为只能搜 presetId。
        BasicTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            textStyle = AppType.body.copy(color = textPrimary),
            cursorBrush = SolidColor(accentBlue),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AppSpacing.screen)
                .padding(bottom = 10.dp)
        ) { inner ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(surfaceSubtle, AppShape.button)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = "搜索风格名，如「书架」「企鹅」",
                        style = AppType.caption,
                        color = textTertiary,
                    )
                } else {
                    inner()
                }
            }
        }

        // 筛选条横向可滚：最窄机型上也放得下 5 颗芯片，不会被截成「免…」
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = AppSpacing.screen),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StyleFilter.entries.forEach { item ->
                val count = when (item) {
                    StyleFilter.ALL -> allEntries.size
                    StyleFilter.CLASSIC -> classic.size
                    StyleFilter.POSTCARD -> postcard.size
                    StyleFilter.PET -> pet.size
                    StyleFilter.FREE -> allEntries.count { !WidgetStyle.isProPreset(it.style) }
                }
                AppFilterChip(
                    selected = filter == item,
                    label = "${item.label} $count",
                    // 芯片文字保持单行：横向滚动而不是省略号，计数永远读得全
                    textStyle = AppType.badge,
                    onClick = { filter = item },
                )
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = AppSpacing.screen,
                end = AppSpacing.screen,
                top = 12.dp,
                bottom = 12.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(visible, key = { it.name + (it.style.presetId ?: "") }) { entry ->
                StyleGridCell(
                    entry = entry,
                    isSelected = entry.sameStyleAs(draftEntry),
                    onSelect = { draftKey = entry.style.presetId ?: entry.name },
                )
            }
            if (visible.isEmpty()) {
                item(span = { GridItemSpan(2) }) {
                    AppText(
                        text = "没有匹配的风格",
                        role = AppTextRole.bodySecondary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                    )
                }
            }
        }

        // 吸底：当前选中款 + 套用。选中态直接来自父级，本页不做草稿。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(cardBg)
                .padding(horizontal = AppSpacing.screen, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.iconGap),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                AppText(
                    text = draftEntry?.name ?: "未选择风格",
                    role = AppTextRole.bodyStrong,
                )
                AppText(
                    text = draftEntry?.let { entry ->
                        val size = if (entry.style.bestDisplaySize.widthDp == entry.style.bestDisplaySize.heightDp) {
                            "4×4"
                        } else {
                            "4×2"
                        }
                        if (WidgetStyle.isProPreset(entry.style)) "$size · 会员专属" else "$size · 免费"
                    } ?: "在网格中点选一款",
                    role = AppTextRole.micro,
                )
            }
            AppPrimaryButton(
                text = "套用风格",
                onClick = {
                    draftEntry?.let { onApply(it.style.copy()) }
                    onDismiss()
                },
                enabled = draftEntry != null,
                modifier = Modifier.height(48.dp),
            )
        }
    }
}

/** 网格选中态：优先按 presetId 认同一款；没有 presetId 的插画款退回展示名。 */
private fun StyleEntry.sameStyleAs(other: StyleEntry?): Boolean {
    if (other == null) return false
    val id = style.presetId
    return if (id != null) id == other.style.presetId else name == other.name
}

/**
 * 网格中的一款风格：缩略图 + 名称 + 尺寸 + 免费/PRO 角标。
 *
 * 缩略图必须走现有缓存入口 [WidgetCanvasRenderer.cachedThumbnail] / `renderThumbnail`：
 * 54 张图若各自新渲染一次，打开本页会明显卡顿（项目已有这条教训：
 * 见 PresetImageDecodeSizeTest 与 PresetRow 的组合期注释）。
 */
@Composable
private fun StyleGridCell(
    entry: StyleEntry,
    isSelected: Boolean,
    onSelect: () -> Unit,
) {
    val context = LocalContext.current
    val isPro = WidgetStyle.isProPreset(entry.style)
    val thumbSize = remember(entry.style) { presetThumbnailSize(entry.style) }
    val bitmap by produceState<android.graphics.Bitmap?>(
        // 内存/磁盘已有缓存则同帧出图：滚动回来看不到空白帧
        initialValue = WidgetCanvasRenderer.cachedThumbnail(
            thumbSize.width, thumbSize.height, entry.style
        ),
        entry.style,
    ) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                WidgetCanvasRenderer.renderThumbnail(
                    context = context,
                    widthDp = thumbSize.width,
                    heightDp = thumbSize.height,
                    // 缩略图内不写风格名：名称以独立文本显示在缩略图下方
                    content = "",
                    style = entry.style,
                )
            }.getOrNull() ?: value
        }
    }
    val interactionSource = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            // 用 clickable 而不是 selectable：当前 Compose 版本的 selectable 没有
            // onClickLabel 参数（只有 selected + interactionSource/indication 的版本），
            // 直接写会编译失败。selected 语义单独补，TalkBack 仍能听出“已选中”。
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClickLabel = "选择${entry.name}",
                role = Role.RadioButton,
                onClick = onSelect,
            )
            .semantics { selected = isSelected },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp)
                .background(cardBg, AppShape.card)
                .border(
                    width = if (isSelected) 2.dp else 0.5.dp,
                    color = if (isSelected) selectBlue else borderBlue,
                    shape = AppShape.card,
                ),
            contentAlignment = Alignment.Center,
        ) {
            bitmap?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = entry.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(96.dp)
                        .padding(6.dp),
                )
            }
            // 选中角标：全屏网格里缩略图更大、底色更杂，2dp 描边同样不够读，
            // 右上角补一颗实心勾，与「个性定制」页的预设行同一套选中语言。
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(20.dp)
                        .background(selectBlue, AppShape.pill),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(AppIcons.check),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppText(
                text = entry.name,
                role = AppTextRole.body,
                color = if (isSelected) accentBlue else textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            AppText(
                text = if (isPro) "PRO" else "免费",
                role = AppTextRole.micro,
                color = if (isPro) textGray else accentBlue,
            )
        }
    }
}
