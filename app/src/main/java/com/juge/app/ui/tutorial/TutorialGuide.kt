package com.juge.app.ui.tutorial

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.juge.app.R
import com.juge.app.ui.AppDialog
import com.juge.app.ui.AppIcon
import com.juge.app.ui.AppIcons
import com.juge.app.ui.AppPrimaryButton
import com.juge.app.ui.AppSecondaryButton
import com.juge.app.ui.AppText
import com.juge.app.ui.bouncyPress
import com.juge.app.ui.theme.AppMotion
import com.juge.app.ui.theme.AppShadows
import com.juge.app.ui.theme.AppShape
import com.juge.app.ui.theme.AppTextRole
import com.juge.app.ui.theme.LocalAppDarkTheme
import com.juge.app.ui.theme.accentBlue
import com.juge.app.ui.theme.borderBlue
import com.juge.app.ui.theme.cardBg
import com.juge.app.ui.theme.selectBlue
import com.juge.app.ui.theme.surfaceMuted
import com.juge.app.ui.theme.surfaceSubtle
import com.juge.app.ui.theme.textGray
import com.juge.app.ui.theme.textTertiary
import com.juge.app.ui.theme.textWhite

/**
 * 全屏图文教程（Android）：从「我的 → 使用教程」（会员卡正下方）打开。
 *
 * 版式与法务全文查看器同源（AppDialog + 20dp 圆角卡片 + 遮罩/返回键关闭），
 * 内容分七章：顶部横向章节胶囊，中间可滚动的图文步骤，底部上一章 / 下一章。
 * 文字取色走当前主题令牌，配图按 LocalAppDarkTheme 在浅色 / 深色两套截图间切换。
 *
 * 配图随包放在 res/drawable-nodpi/tut_*.webp，编号与章节 cues 一一对应。
 */
@Composable
fun TutorialDialog(show: Boolean, onDismiss: () -> Unit) {
    var chapter by rememberSaveable { mutableStateOf(0) }
    val total = TUTORIAL_SECTIONS.size
    val safeChapter = chapter.coerceIn(0, total - 1)
    val section = TUTORIAL_SECTIONS[safeChapter]
    val contentScroll = rememberScrollState()
    val chipScroll = rememberScrollState()

    // 每次重新打开都从第一章开始；旋转等重建时 show 仍为 true，不打断当前章节
    LaunchedEffect(show) {
        if (show) chapter = 0
    }
    // 换章回到本章开头；章节胶囊横向滚到当前项附近
    LaunchedEffect(safeChapter) {
        contentScroll.scrollTo(0)
        chipScroll.animateScrollTo((safeChapter * 84).coerceAtLeast(0))
    }

    AppDialog(
        visible = show,
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        TutorialCard {
            // 标题栏：固定在顶部，不随内容滚动
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(surfaceSubtle),
                    contentAlignment = Alignment.Center,
                ) {
                    AppIcon(AppIcons.book, contentDescription = null, tint = accentBlue, size = 20.dp)
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    AppText(text = "使用教程", role = AppTextRole.title)
                    AppText(
                        text = "从第一句到桌面卡片，一步步上手",
                        role = AppTextRole.micro,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(44.dp)) {
                    AppIcon(AppIcons.close, contentDescription = "关闭教程", tint = textGray, size = 18.dp)
                }
            }

            // 横向章节胶囊
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(chipScroll)
                    .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TUTORIAL_SECTIONS.forEachIndexed { index, item ->
                    ChapterChip(
                        index = index,
                        label = item.nav,
                        selected = index == safeChapter,
                        onClick = { chapter = index },
                    )
                }
            }

            HorizontalDivider(color = borderBlue, thickness = 1.dp)

            // 章节正文
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(contentScroll)
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppText(
                        text = section.eyebrow,
                        role = AppTextRole.caption,
                        color = accentBlue,
                        modifier = Modifier.weight(1f),
                    )
                    AppText(text = "${safeChapter + 1} / $total", role = AppTextRole.caption)
                }

                AppText(text = section.title, role = AppTextRole.hero)
                AppText(text = section.summary, role = AppTextRole.bodySecondary)

                SectionVisual(visual = section.visual, nav = section.nav)

                if (section.cues.isNotEmpty()) {
                    CueList(section.cues)
                }

                if (section.steps.isNotEmpty()) {
                    AppText(text = "操作步骤", role = AppTextRole.sectionTitle)
                    StepList(section.steps)
                }

                if (section.tip.isNotEmpty()) {
                    TipCard(section.tip)
                }
                Spacer(Modifier.height(4.dp))
            }

            HorizontalDivider(color = borderBlue, thickness = 1.dp)

            // 底部翻章
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (safeChapter > 0) {
                    AppSecondaryButton(
                        text = "上一章",
                        onClick = { chapter = safeChapter - 1 },
                        modifier = Modifier.weight(1f),
                    )
                }
                AppPrimaryButton(
                    text = if (safeChapter == total - 1) "开始使用" else "下一章",
                    onClick = {
                        if (safeChapter == total - 1) onDismiss() else chapter = safeChapter + 1
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun TutorialCard(content: @Composable ColumnScope.() -> Unit) {
    val shape = AppShape.dialog
    Card(
        modifier = Modifier
            .fillMaxWidth(0.94f)
            .widthIn(max = 420.dp)
            .fillMaxHeight(0.92f)
            .padding(vertical = 12.dp)
            .shadow(
                elevation = AppShadows.dialog,
                shape = shape,
                clip = false,
                ambientColor = AppShadows.ambientShadow,
                spotColor = AppShadows.spotShadow,
            ),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = cardBg),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            content()
        }
    }
}

@Composable
private fun ChapterChip(index: Int, label: String, selected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(17.dp))
            .background(if (selected) selectBlue else surfaceSubtle)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.RadioButton,
                onClickLabel = "第 ${index + 1} 章，$label",
                onClick = onClick,
            )
            .bouncyPress(interaction)
            .semantics { stateDescription = if (selected) "已选中" else "未选中" }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        AppText(
            text = "${index + 1}",
            role = AppTextRole.caption,
            color = if (selected) Color.White else textTertiary,
        )
        AppText(
            text = label,
            role = AppTextRole.caption,
            color = if (selected) Color.White else textGray,
            maxLines = 1,
        )
    }
}

@Composable
private fun SectionVisual(visual: String, nav: String) {
    when (visual) {
        "flow" -> FlowVisual()
        "widget" -> WidgetVisual()
        "syncflow" -> SyncFlowVisual()
        "home", "library", "adjust", "mine" -> ScreenshotVisual(visual, nav)
    }
}

@Composable
private fun RowScope.FlowCard(order: String, title: String, detail: String, icon: Int) {
    Column(
        modifier = Modifier
            .weight(1f)
            .height(124.dp)
            .background(surfaceMuted, RoundedCornerShape(14.dp))
            .padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        AppText(text = order, role = AppTextRole.micro, color = accentBlue)
        Spacer(Modifier.height(4.dp))
        AppIcon(icon, contentDescription = null, tint = accentBlue, size = 22.dp)
        Spacer(Modifier.height(4.dp))
        AppText(text = title, role = AppTextRole.bodyStrong, maxLines = 1)
        AppText(
            text = detail,
            role = AppTextRole.micro,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FlowVisual() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FlowCard("1", "选一句", "从金句库点选，或录入新句", AppIcons.book)
        AppIcon(AppIcons.chevronRight, contentDescription = null, tint = textTertiary, size = 12.dp)
        FlowCard("2", "调样式", "风格、文字、颜色、背景", AppIcons.tune)
        AppIcon(AppIcons.chevronRight, contentDescription = null, tint = textTertiary, size = 12.dp)
        FlowCard("3", "上桌面", "保存并同步到桌面小组件", AppIcons.list)
    }
}

@Composable
private fun RowScope.WidgetStep(number: String, title: String, detail: String) {
    Column(
        modifier = Modifier
            .weight(1f)
            .background(surfaceMuted, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(selectBlue),
                contentAlignment = Alignment.Center,
            ) {
                AppText(text = number, role = AppTextRole.micro, color = Color.White)
            }
            Spacer(Modifier.width(6.dp))
            AppText(text = title, role = AppTextRole.bodyStrong, maxLines = 2)
        }
        AppText(text = detail, role = AppTextRole.micro)
    }
}

@Composable
private fun WidgetVisual() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            WidgetStep("1", "回到手机桌面", "回到主屏幕，准备进入桌面编辑")
            WidgetStep("2", "双指捏合或长按空白处", "打开桌面菜单，找「小部件 / 卡片 / 插件」")
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            WidgetStep("3", "找到句阁并添加", "搜索「句阁 / DeskQuotes」，选尺寸拖到桌面")
            WidgetStep("4", "回到句阁选金句", "点一下金句，套用到当前组件并切到「个性定制」")
        }
    }
}

@Composable
private fun RowScope.SyncPill(title: String, detail: String, active: Boolean) {
    Column(
        modifier = Modifier
            .weight(1f)
            .height(66.dp)
            .background(if (active) selectBlue else surfaceMuted, RoundedCornerShape(12.dp))
            .padding(horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        AppText(
            text = title,
            role = AppTextRole.bodyStrong,
            color = if (active) Color.White else textWhite,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        AppText(
            text = detail,
            role = AppTextRole.micro,
            color = if (active) Color.White else textGray,
            maxLines = 2,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun SyncFlowVisual() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SyncPill("预览中", "改哪里，看哪里", true)
            AppIcon(AppIcons.chevronRight, contentDescription = null, tint = textTertiary, size = 12.dp)
            SyncPill("保存并应用", "写入本机并刷新桌面", false)
            AppIcon(AppIcons.chevronRight, contentDescription = null, tint = textTertiary, size = 12.dp)
            SyncPill("已同步到桌面", "桌面小组件已更新", false)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AppText(
                text = "已保存",
                role = AppTextRole.bodyStrong,
                modifier = Modifier
                    .background(surfaceMuted, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
            AppText(
                text = "内容存好了，但桌面还没有句阁小组件 → 按第 3 章路径添加组件",
                role = AppTextRole.micro,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** 截图宽 / 高，必须与 tools/capture_tutorial_android.py 裁切后的比例一致 */
private fun imageAspect(visual: String): Float = when (visual) {
    "home" -> 0.7347f
    "library" -> 0.7552f
    "adjust" -> 0.5023f
    "mine" -> 0.5199f
    else -> 0.7347f
}

private fun imageWidthFraction(visual: String): Float =
    if (visual == "adjust" || visual == "mine") 0.68f else 0.76f

private fun imageMaxWidth(visual: String): Int =
    if (visual == "adjust" || visual == "mine") 240 else 292

private fun imageResource(visual: String, dark: Boolean): Int = when (visual) {
    "home" -> if (dark) R.drawable.tut_home_dark else R.drawable.tut_home_light
    "library" -> if (dark) R.drawable.tut_library_dark else R.drawable.tut_library_light
    "adjust" -> if (dark) R.drawable.tut_adjust_dark else R.drawable.tut_adjust_light
    "mine" -> if (dark) R.drawable.tut_mine_dark else R.drawable.tut_mine_light
    else -> if (dark) R.drawable.tut_home_dark else R.drawable.tut_home_light
}

@Composable
private fun ScreenshotVisual(visual: String, nav: String) {
    val dark = LocalAppDarkTheme.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            val targetWidth = (maxWidth * imageWidthFraction(visual))
                .coerceAtMost(imageMaxWidth(visual).dp)
            Image(
                painter = painterResource(imageResource(visual, dark)),
                contentDescription = "${nav}界面示意图",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .width(targetWidth)
                    .aspectRatio(imageAspect(visual))
                    .clip(RoundedCornerShape(16.dp))
                    .background(surfaceMuted),
            )
        }
    }
}

@Composable
private fun CueList(cues: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        cues.forEachIndexed { index, cue ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(selectBlue),
                    contentAlignment = Alignment.Center,
                ) {
                    AppText(text = "${index + 1}", role = AppTextRole.micro, color = Color.White)
                }
                Spacer(Modifier.width(8.dp))
                AppText(
                    text = cue,
                    role = AppTextRole.caption,
                    color = textGray,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun StepList(steps: List<TutorialStep>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        steps.forEachIndexed { index, step ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(surfaceMuted, RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(selectBlue),
                    contentAlignment = Alignment.Center,
                ) {
                    AppText(text = "${index + 1}", role = AppTextRole.micro, color = Color.White)
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    AppText(text = step.title, role = AppTextRole.bodyStrong)
                    Spacer(Modifier.height(3.dp))
                    AppText(text = step.detail, role = AppTextRole.bodySecondary)
                }
            }
        }
    }
}

@Composable
private fun TipCard(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(surfaceMuted, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        AppIcon(
            AppIcons.tips,
            contentDescription = null,
            tint = accentBlue,
            size = 15.dp,
            modifier = Modifier.padding(top = 1.dp),
        )
        Spacer(Modifier.width(8.dp))
        AppText(
            text = text,
            role = AppTextRole.caption,
            color = textGray,
            modifier = Modifier.weight(1f),
        )
    }
}

// ============================================================================
// 独立「常见问题」页
// ============================================================================

/** 从「我的 → 常见问题」（「字体许可」下方）打开，与教程同样走 AppDialog 浮层。 */
@Composable
fun FaqDialog(show: Boolean, onDismiss: () -> Unit) {
    var openIndex by rememberSaveable { mutableStateOf(0) }
    // 每次重新打开都默认展开第一条
    LaunchedEffect(show) {
        if (show) openIndex = 0
    }
    AppDialog(
        visible = show,
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        FaqCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(surfaceSubtle),
                    contentAlignment = Alignment.Center,
                ) {
                    AppIcon(AppIcons.tips, contentDescription = null, tint = accentBlue, size = 20.dp)
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    AppText(text = "常见问题", role = AppTextRole.title)
                    AppText(text = "遇到问题，先看这里", role = AppTextRole.micro)
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(44.dp)) {
                    AppIcon(AppIcons.close, contentDescription = "关闭常见问题", tint = textGray, size = 18.dp)
                }
            }

            HorizontalDivider(color = borderBlue, thickness = 1.dp)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AppText(
                    text = "多数情况都能在保存条或桌面小组件上找到原因。点按问题即可展开答案。",
                    role = AppTextRole.bodySecondary,
                )
                Spacer(Modifier.height(2.dp))
                TUTORIAL_FAQS.forEachIndexed { index, faq ->
                    FaqRow(
                        faq = faq,
                        index = index,
                        open = openIndex == index,
                        onToggle = { openIndex = if (openIndex == index) -1 else index },
                    )
                }
                Spacer(Modifier.height(2.dp))
                TipCard(TUTORIAL_FAQ_TIP)
                Spacer(Modifier.height(2.dp))
            }

            HorizontalDivider(color = borderBlue, thickness = 1.dp)

            AppPrimaryButton(
                text = "我知道了",
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 12.dp),
            )
        }
    }
}

@Composable
private fun FaqCard(content: @Composable ColumnScope.() -> Unit) {
    val shape = AppShape.dialog
    Card(
        modifier = Modifier
            .fillMaxWidth(0.94f)
            .widthIn(max = 420.dp)
            .fillMaxHeight(0.86f)
            .padding(vertical = 12.dp)
            .shadow(
                elevation = AppShadows.dialog,
                shape = shape,
                clip = false,
                ambientColor = AppShadows.ambientShadow,
                spotColor = AppShadows.spotShadow,
            ),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = cardBg),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            content()
        }
    }
}

@Composable
private fun FaqRow(faq: TutorialFaq, index: Int, open: Boolean, onToggle: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val chevronRotation by animateFloatAsState(
        targetValue = if (open) 180f else 0f,
        animationSpec = AppMotion.standard(),
        label = "faqChevron",
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(surfaceMuted, RoundedCornerShape(14.dp)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Button,
                    onClickLabel = if (open) "收起答案" else "展开答案",
                    onClick = onToggle,
                )
                .bouncyPress(interaction)
                .semantics { stateDescription = if (open) "已展开" else "已收起" }
                .padding(horizontal = 12.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(cardBg),
                contentAlignment = Alignment.Center,
            ) {
                AppText(text = "问", role = AppTextRole.micro, color = accentBlue)
            }
            Spacer(Modifier.width(10.dp))
            AppText(
                text = faq.question,
                role = AppTextRole.bodyStrong,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            AppIcon(
                AppIcons.chevronDown,
                contentDescription = null,
                tint = textGray,
                size = 14.dp,
                modifier = Modifier.rotate(chevronRotation),
            )
        }
        AnimatedVisibility(
            visible = open,
            enter = expandVertically(animationSpec = AppMotion.emphasized()) + fadeIn(animationSpec = AppMotion.standard()),
            exit = shrinkVertically(animationSpec = AppMotion.emphasized()) + fadeOut(animationSpec = AppMotion.fast()),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 14.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(cardBg),
                    contentAlignment = Alignment.Center,
                ) {
                    AppText(text = "答", role = AppTextRole.micro, color = textGray)
                }
                Spacer(Modifier.width(10.dp))
                AppText(
                    text = faq.answer,
                    role = AppTextRole.bodySecondary,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
