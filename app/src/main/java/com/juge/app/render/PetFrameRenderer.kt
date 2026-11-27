package com.juge.app.render

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.juge.app.data.WidgetShape
import kotlin.math.min

/**
 * 透明花框：素材负责外框、角色与装饰，正文落在中央或下方窗口。
 *
 * 春天到了、熊猫宝宝自带浅色卡面；太空小狗和 Q 萌海盗团的中央是真透明窗口，
 * 因此在正文下方补一层半透明浅色承托。中华田园犬的窗口同样由代码补一层底板，
 * 底板跟随「文本显示区背景颜色」（默认白色），让正文不再直接压在壁纸上；
 * 记忆港湾的留言框内透明，同样以可配置的底板保证正文可读。
 *
 * 底板（textBackingRect）在铺素材**之前**画，素材随后压在最上层，
 * 因此底板可以略微探进画框内沿而不会盖住框上的骨头、爪印与角色。
 */
internal object PetFrameRenderer {

    private const val PANEL_ALPHA = 0.94f

    // 三张萌宠方版入库时已裁掉透明外圈并补成 2048×2048，记忆港湾保持原生 1536×1536；
    // 两张萌宠横版保持原生 2176×1088。下列比例均按各自画布实测，避免文字落偏。
    fun textRect(shape: WidgetShape, outerRect: RectF): RectF = when (shape) {
        WidgetShape.SPRING_ARRIVAL ->
            proportionalRect(outerRect, 0.1744f, 0.2339f, 0.8481f, 0.8739f)
        WidgetShape.SPACE_DOG ->
            proportionalRect(outerRect, 0.1747f, 0.2868f, 0.7716f, 0.8251f)
        WidgetShape.Q_PIRATE_CREW ->
            proportionalRect(outerRect, 0.156f, 0.292f, 0.776f, 0.860f)
        // 2176×1088 横版素材：透明窗口实测 x 7.4%~92.6% / y 27.6%~88.4%，
        // 正文再向内留一点，避免贴住骨头、爪印与窗口圆角。
        // 窗口内由 [textBackingRect] 铺可换色底板（默认白色），正文落在这块底板上。
        WidgetShape.CHINESE_RURAL_DOG ->
            proportionalRect(outerRect, 0.09f, 0.30f, 0.91f, 0.86f)
        WidgetShape.PANDA_BABY ->
            proportionalRect(outerRect, 0.10f, 0.30f, 0.90f, 0.86f)
        // 2176×1088 横版素材：猫咪占右侧约 54%~91%，左下沙发与台灯占约 x 4%~18%；
        // 正文落在粉色卡面左中部的净空区。
        WidgetShape.BIG_EYE_CAT ->
            proportionalRect(outerRect, 0.19f, 0.17f, 0.53f, 0.82f)
        // 1536×1536 方版：下半米色留言框内沿约 x 10%~90% / y 67%~93%，
        // 正文再向内收，避开波浪边框与四角。
        WidgetShape.MEMORY_HARBOR ->
            proportionalRect(outerRect, 0.16f, 0.71f, 0.84f, 0.90f)
        else -> error("PetFrameRenderer 只处理透明花框形状：$shape")
    }

    fun drawTextBacking(scene: RenderScene) {
        val panel = textBackingRect(scene.style.shape, scene.outerRect) ?: return

        val canvas = scene.canvas
        // 底板跟随「文本显示区背景颜色」的形状：底色由用户选，且必须实心——
        // 半透明底板会让壁纸从正文后面透出来，白底也就白得不够彻底。
        val followsTextAreaColor = scene.style.shape == WidgetShape.MEMORY_HARBOR ||
            scene.style.shape == WidgetShape.CHINESE_RURAL_DOG
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (followsTextAreaColor) {
                scene.style.backgroundColor
            } else {
                when (scene.style.shape) {
                    WidgetShape.SPACE_DOG -> Color.parseColor("#FFFCF3")
                    else -> Color.parseColor("#FFF8F1")
                }
            }
            val panelAlpha = if (followsTextAreaColor) 1f else PANEL_ALPHA
            alpha = (scene.alpha * panelAlpha).toInt().coerceIn(0, 255)
        }
        val cornerRadius = min(panel.width(), panel.height()) * 0.075f
        canvas.save()
        canvas.clipPath(scene.outerPath)
        canvas.drawRoundRect(panel, cornerRadius, cornerRadius, paint)
        canvas.restore()
    }

    /**
     * 透明窗口的承托层。承托层先画、素材后压，因此可以贴近画框内沿，
     * 伸进窗口的角色、绳索和旗杆仍由素材覆盖，不会被面板挡住。
     * 记忆港湾与中华田园犬使用用户选择的文本区背景色，其余花框保持固定浅色。
     */
    fun textBackingRect(shape: WidgetShape, outerRect: RectF): RectF? = when (shape) {
        WidgetShape.SPACE_DOG ->
            proportionalRect(outerRect, 0.1513f, 0.2458f, 0.795f, 0.8719f)
        WidgetShape.Q_PIRATE_CREW ->
            proportionalRect(outerRect, 0.111f, 0.255f, 0.821f, 0.900f)
        // 比正文区略大，伸到米色边框下方；素材随后压在最上层，遮住承托层外缘。
        WidgetShape.MEMORY_HARBOR ->
            proportionalRect(outerRect, 0.10f, 0.66f, 0.90f, 0.935f)
        // 中华田园犬的窗口实测 x 7.4%~92.6% / y 27.6%~88.4%（四角是圆角）；
        // 底板取 7.5%~92.5% / 27.8%~88.3%，整块落在窗口内，边缘由素材盖住。
        WidgetShape.CHINESE_RURAL_DOG ->
            proportionalRect(outerRect, 0.075f, 0.278f, 0.925f, 0.883f)
        else -> null
    }

    private fun proportionalRect(
        outerRect: RectF,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
    ): RectF = RectF(
        outerRect.left + outerRect.width() * left,
        outerRect.top + outerRect.height() * top,
        outerRect.left + outerRect.width() * right,
        outerRect.top + outerRect.height() * bottom,
    )
}
