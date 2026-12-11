package com.juge.app.ui

import com.juge.app.data.WidgetStyle

/**
 * 付费拦截的唯一判据：**有桌面目标 + 未激活 + 当前样式属于付费功能**。
 *
 * 编辑/预览期也用这个判据判断"是否只更新 App 内预览"；真正弹付费框只发生在
 * 「保存并应用到桌面小组件」那一步（见 MainAppScreen 的 onApplyToDesktop）。
 *
 * 付费功能只有两个：会员专属风格、自定义背景图。字体/字号/颜色/圆角/不透明度
 * 等细节调整全部免费，不参与判定。
 */
internal fun requiresProForDesktop(
    style: WidgetStyle,
    isActivated: Boolean,
    widgetId: Int,
): Boolean = !isActivated && widgetId != -1 && usesProFeature(style)

/**
 * 样式本身是否使用了会员专属能力。
 *
 * 与「要不要拦截」分开：没有桌面目标时不会拦截，但预览页仍要据此判断
 * 当前样式是否还没真正落库（例如付费成功后的补保存）。
 */
internal fun usesProFeature(style: WidgetStyle): Boolean =
    WidgetStyle.isProPreset(style) ||
        !style.backgroundImagePath.isNullOrEmpty() ||
        // 第二张图同样是「上传自定义图片」，漏掉它等于给非会员开了个后门
        !style.secondaryImagePath.isNullOrEmpty()

/**
 * 真正画到桌面之前该用的样式。
 *
 * 与「保存时拦截」互补：PRO 样式可能通过系统备份 / 换机恢复 / 历史配置进入本机，
 * 而激活状态不参与备份。未激活时回落到默认样式，避免第二台设备在未「找回」前
 * 继续渲染会员桌面组件。App 内预览不走这里——用户仍可先看效果再决定买不买。
 */
internal fun styleForDesktop(style: WidgetStyle, isActivated: () -> Boolean): WidgetStyle =
    if (usesProFeature(style) && !isActivated()) WidgetStyle.DEFAULT else style
