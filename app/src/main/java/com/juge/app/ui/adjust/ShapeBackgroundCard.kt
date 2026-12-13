package com.juge.app.ui.adjust

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.juge.app.data.ImageScaleMode
import com.juge.app.data.WidgetShape
import com.juge.app.data.QuoteText
import com.juge.app.data.WidgetStyle
import com.juge.app.ui.AppSectionGroupPlain
import com.juge.app.ui.AppNumberStepperRow
import com.juge.app.ui.AppSecondaryButton
import com.juge.app.ui.AppSectionLabel
import com.juge.app.ui.AppText
import com.juge.app.ui.AppTextButton
import com.juge.app.ui.SaveOutcome
import com.juge.app.ui.theme.AppTextRole
import com.juge.app.ui.theme.accentBlue
import com.juge.app.ui.theme.dangerRed
import kotlin.math.roundToInt

/** 物理形状与背景材质卡片：圆角、不透明度与自定义背景图。 */
@Composable
internal fun ShapeBackgroundCard(
    isActivated: Boolean,
    selectedStyle: WidgetStyle,
    selectedContent: String,
    selectedSource: String = "",
    selectedWidgetId: Int,
    selectedReminderId: Long,
    onStyleStateChange: (WidgetStyle) -> Unit,
    onStyleChange: (Int, Long, QuoteText, WidgetStyle) -> SaveOutcome,
    onPickImage: () -> Unit,
    /** 第二张图（卡面里有两块图片容器的风格才需要，见 [WidgetStyle.hasSecondaryImageSlot]） */
    onPickSecondaryImage: () -> Unit = {},
    /** 「上传自定义背景图」为 PRO 专属：非会员点击时拉起付费墙，而不是只弹一句 Toast */
    onRequestPro: () -> Unit = {},
) {
    val hasImage = !selectedStyle.backgroundImagePath.isNullOrEmpty()
    val hasSecondaryImage = !selectedStyle.secondaryImagePath.isNullOrEmpty()
    // 有两块图片容器的形状（目前只有双栏杂志）要出两个独立入口，
    // 用户才能把两扇窗换成各自的照片；文案按「左侧 / 右侧」区分，避免两个「选择图片」按钮分不清
    val dualImageSlots = WidgetStyle.hasSecondaryImageSlot(selectedStyle.shape)
    // 两个步进器共用：先更新内存态（预览立即跟手），再按原有防抖链路落库
    fun applyStyle(newStyle: WidgetStyle) {
        onStyleStateChange(newStyle)
        onStyleChange(selectedWidgetId, selectedReminderId, QuoteText(selectedContent, selectedSource), newStyle)
    }
    AppSectionGroupPlain {
        // 外框圆角（适用于卡片类形状）。
        // 无论形状是否可调圆角都常驻渲染，避免切换形状时控件移除导致列表高度突变跳动（“页面自动上滑”）：
        // 不可调时右侧显示说明，行高与可调时一致。
        val canAdjustCorner = canAdjustCardCorner(selectedStyle.shape)
        AppNumberStepperRow(
            label = "外框圆角大小",
            value = selectedStyle.cornerRadiusDp,
            valueRange = 0f..30f,
            step = 1f,
            format = { "${it.roundToInt()} dp" },
            snap = { it.roundToInt().toFloat() },
            enabled = canAdjustCorner,
            disabledHint = "此形状无需调整",
            onValueChange = { applyStyle(selectedStyle.copy(cornerRadiusDp = it)) },
        )

        // 背景不透明度：按 5% 一档，既够细也不会从 0 点到 100 点上百次
        AppNumberStepperRow(
            label = "背景不透明度",
            value = selectedStyle.backgroundOpacity,
            valueRange = 0f..1f,
            step = 0.05f,
            format = { "${(it * 100f).roundToInt()}%" },
            snap = { (it * 100f).roundToInt() / 100f },
            onValueChange = { applyStyle(selectedStyle.copy(backgroundOpacity = it)) },
        )

        // 2026-10 改版：此处不再画 1dp 分隔线，分组感由 AppSectionCard 内层 Column 的
        // spacedBy(controlGap) 间距承担（明度层次取代线条）。

        // 上传本地背景图
        if (dualImageSlots) {
            // 双栏杂志：两扇窗各一个入口。左窗吃 backgroundImagePath、右窗吃 secondaryImagePath，
            // 两者互不影响；没选图的那一窗铺内置素材（照片 / 线稿）。
            ImageSlotBlock(
                title = "自定义背景图 · 左侧",
                hasImage = hasImage,
                pickText = "+ 选择左侧图片",
                replaceText = "更换左侧图片",
                clearText = "清除左侧图片",
                isActivated = isActivated,
                onPick = onPickImage,
                onRequestPro = onRequestPro,
                onClear = {
                    val newStyle = selectedStyle.copy(backgroundImagePath = null)
                    onStyleStateChange(newStyle)
                    onStyleChange(selectedWidgetId, selectedReminderId, QuoteText(selectedContent, selectedSource), newStyle)
                },
            )
            ImageSlotBlock(
                title = "自定义背景图 · 右侧",
                hasImage = hasSecondaryImage,
                pickText = "+ 选择右侧图片",
                replaceText = "更换右侧图片",
                clearText = "清除右侧图片",
                isActivated = isActivated,
                onPick = onPickSecondaryImage,
                onRequestPro = onRequestPro,
                onClear = {
                    // 清掉路径后右窗回退到设计稿那条线稿，外观与「没选过图」一致
                    val newStyle = selectedStyle.copy(secondaryImagePath = null)
                    onStyleStateChange(newStyle)
                    onStyleChange(selectedWidgetId, selectedReminderId, QuoteText(selectedContent, selectedSource), newStyle)
                },
            )
        } else {
            AppSectionLabel("自定义背景图")
            if (!hasImage) {
                AppSecondaryButton(
                    text = "+ 选择本地图片",
                    onClick = {
                        if (!isActivated) {
                            // 只弹 Toast 等于把付费墙藏起来：用户知道「要钱」，
                            // 但没有任何按钮通向能付钱的地方。这里直接把付费墙拉起来。
                            onRequestPro()
                        } else {
                            onPickImage()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    contentColor = accentBlue
                )
            } else {
                AppSecondaryButton(
                    text = "更换图片",
                    onClick = onPickImage,
                    modifier = Modifier.fillMaxWidth()
                )
                AppTextButton(
                    text = "清除背景图",
                    onClick = {
                        // 只把路径从样式里摘掉，交给 onStyleChange 的落库流程处理文件：
                        // 1) 保存可能被付费墙拦下，先删文件会让 DB/组件指向已消失的文件；
                        // 2) 落库成功后由 persist 按引用计数决定删不删。
                        val newStyle = selectedStyle.copy(backgroundImagePath = null)
                        onStyleStateChange(newStyle)
                        onStyleChange(selectedWidgetId, selectedReminderId, QuoteText(selectedContent, selectedSource), newStyle)
                    },
                    modifier = Modifier.align(Alignment.End),
                    color = dangerRed,
                )
            }
        }
    }
}

/**
 * 一块图片槽位的三态按钮组（未选 / 已选 / 清除）。
 *
 * 双栏杂志用它出两个入口。抽取出来是为了两块的文案与付费拦截完全一致——
 * 第二张图万一漏了 `isActivated` 检查，非会员就能绕过「上传自定义图为 PRO 专属」这条线。
 */
@Composable
private fun ColumnScope.ImageSlotBlock(
    title: String,
    hasImage: Boolean,
    pickText: String,
    replaceText: String,
    clearText: String,
    isActivated: Boolean,
    onPick: () -> Unit,
    onRequestPro: () -> Unit,
    onClear: () -> Unit,
) {
    AppSectionLabel(title)
    if (!hasImage) {
        AppSecondaryButton(
            text = pickText,
            onClick = {
                if (!isActivated) {
                    onRequestPro()
                } else {
                    onPick()
                }
            },
            modifier = Modifier.fillMaxWidth(),
            contentColor = accentBlue,
        )
    } else {
        AppSecondaryButton(
            text = replaceText,
            onClick = onPick,
            modifier = Modifier.fillMaxWidth(),
        )
        AppTextButton(
            text = clearText,
            onClick = onClear,
            modifier = Modifier.align(Alignment.End),
            color = dangerRed,
        )
    }
}

/**
 * 裁切结果已经包含用户选择的完整画面，直接铺满组件即可。
 *
 * 不能用 [ImageScaleMode.TILE]：平铺按位图原始像素尺寸重复绘制，而桌面渲染画布会
 * 按设备密度和像素预算重新放大，导致裁切框里的一块画面在组件上只显示左上局部并重复。
 */
internal fun WidgetStyle.withCroppedBackgroundImage(path: String): WidgetStyle =
    copy(
        backgroundImagePath = path,
        bgImageScaleMode = ImageScaleMode.STRETCH,
    )

/** 第二张图（双栏杂志右窗）走同一条裁剪链路，只换写入的字段 */
internal fun WidgetStyle.withCroppedSecondaryImage(path: String): WidgetStyle =
    copy(
        secondaryImagePath = path,
        bgImageScaleMode = ImageScaleMode.STRETCH,
    )

/**
 * 图片槽位：一个组件可能有不止一块图片容器（双栏杂志两扇窗）。
 *
 * 裁剪弹窗靠它决定裁完的图该写进 `backgroundImagePath` 还是 `secondaryImagePath`。
 */
internal enum class ImageSlot { PRIMARY, SECONDARY }

/**
 * 「外框圆角大小」步进器是否可用。
 *
 * 两个理由会让步进器失去意义：
 * 1. **渲染层强制直角**（`ShapeTraits.SQUARE_CORNER_SHAPES`）：整幅插画或素材自带的框角
 *    被圆角裁切会切掉主体，渲染时不读用户的圆角值——按钮能点但画面上没有任何变化；
 * 2. 形状本身没有可调的外框（椭圆/撕纸/书架各自的外轮廓另有来源）。
 *
 * 名单**必须覆盖第 1 类**，`ShapeCornerAdjustTest` 会逐形状核对这一点：
 * 这份名单历史上漏登记过多次，表现为「按钮能点、画面无反应」。
 */
internal fun canAdjustCardCorner(shape: WidgetShape): Boolean =
    shape != WidgetShape.ELLIPSE &&
        // 书香书架本身就是组件、四周透明，没有外框可调圆角
        shape != WidgetShape.BOOKSHELF &&
        shape != WidgetShape.TORN_PAPER &&
        // 以下全部在渲染层强制直角：整幅插画/自带框角的素材，裁圆角会切掉剑身、
        // 毛绒小树、竹框、毛毡框与头像条
        shape != WidgetShape.PLUSH_FOREST &&
        shape != WidgetShape.SPRING_DOG &&
        shape != WidgetShape.PET_PARK &&
        shape != WidgetShape.CUTE_FOUR_KIDS &&
        // 素材里的浅灰卡面与蓝色描边自带圆角，管线再裁会切到描边
        shape != WidgetShape.BLUE_WHALE &&
        shape != WidgetShape.SPRING_ARRIVAL &&
        shape != WidgetShape.Q_PIRATE_CREW &&
        // 横版萌宠花框：骨头、爪印与竹节贴着圆角，裁圆角会切掉素材
        shape != WidgetShape.CHINESE_RURAL_DOG &&
        shape != WidgetShape.PANDA_BABY &&
        // 极速：赛车仪表框四角自带碳纤维边框，裁圆角会切掉素材
        shape != WidgetShape.SPEED &&
        // 胆小者：素材四角的触须、眼睛与铜色符号都贴着画布边缘
        shape != WidgetShape.TIMID_ONE &&
        // 大眼猫咪：毛绒框与房间装饰贴着素材四角，裁圆角会切掉素材
        shape != WidgetShape.BIG_EYE_CAT &&
        // 复古纸张：纸边是素材自带的自然纸边，
        // 裁圆角会把纸角切平、切到毛边与右下角的笔
        shape != WidgetShape.RETRO_PAPER &&
        // 拟真报纸风：报纸四角的排版文字与铅笔贴着画布边缘，裁圆角会切掉内容
        shape != WidgetShape.NEWSPAPER &&
        // 三款新手绘素材的卡角、气泡边与纸雕外框都在素材里
        shape != WidgetShape.MODERN_CITY &&
        shape != WidgetShape.DIALOGUE &&
        shape != WidgetShape.ROMANTIC &&
        // 恐龙梦想 / 放风筝的小女孩：rx=5 的卡角与透明外围都在素材里，
        // 裁圆角会把粉底 / 深灰底的圆角留白切掉
        shape != WidgetShape.DINO_DREAM &&
        shape != WidgetShape.KITE_GIRL &&
        // 你好企鹅：木框与四角螺丝贴着素材边缘，裁圆角会切掉木框
        shape != WidgetShape.HELLO_PENGUIN &&
        // 泛黄旧纸：纸角与投影都贴着素材边缘，裁圆角会把纸边切平
        shape != WidgetShape.YELLOWED_PAPER &&
        // 信纸：纸角与投影都贴着素材边缘，裁圆角会把纸边切平
        shape != WidgetShape.RULED_LETTER &&
        // 7 天：绿色卡面 rx=5 的圆角已烘在素材里，裁圆角会切掉卡角与徽章
        shape != WidgetShape.SEVEN_DAYS
