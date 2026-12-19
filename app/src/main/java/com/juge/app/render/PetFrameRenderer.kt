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
 * 熊猫宝宝、大眼猫咪与暗夜精灵自带浅色纸面 / 卡面；Q 萌海盗团的中央是真透明窗口，
 * 因此在正文下方补一层半透明浅色承托。中华田园犬与小猫咪的窗口同样由代码补一层底板，
 * 底板跟随「文本显示区背景颜色」（默认白色），让正文不再直接压在壁纸上。
 *
 * 底板（textBackingRect）在铺素材**之前**画，素材随后压在最上层，
 * 因此底板可以略微探进画框内沿而不会盖住框上的骨头、爪印与角色。
 */
internal object PetFrameRenderer {

    private const val PANEL_ALPHA = 0.94f

    // 萌宠方版入库时已裁掉透明外圈并补成 2048×2048，
    // 三张萌宠横版保持原生 2176×1088。下列比例均按各自画布实测，避免文字落偏。
    fun textRect(shape: WidgetShape, outerRect: RectF): RectF = when (shape) {
        // 2176×…：右下角海盗少女从 x 73.5% / y 60% 起压进奶油面板，底部面板留白到 y 88.5%；
        // 正文与出处压到她时退到左侧，出处留在面板最底一行而不是悬在她上方。
        WidgetShape.Q_PIRATE_CREW ->
            proportionalRect(outerRect, 0.156f, 0.292f, 0.776f, 0.885f)
        // 2176×1088 横版素材：透明窗口实测 x 7.4%~92.6% / y 27.6%~88.4%，
        // 正文再向内留一点，避免贴住骨头、爪印与窗口圆角。
        // 窗口内由 [textBackingRect] 铺可换色底板（默认白色），正文落在这块底板上。
        WidgetShape.CHINESE_RURAL_DOG ->
            proportionalRect(outerRect, 0.09f, 0.30f, 0.91f, 0.86f)
        WidgetShape.PANDA_BABY ->
            proportionalRect(outerRect, 0.10f, 0.30f, 0.90f, 0.86f)
        // 2176×1088 横版素材：猫咪占右侧约 54%~91%，左侧毛绒边框内沿在 x 约 12%；
        // 左下沙发占 x 7%~18.5% / y 69%~87.5%，台灯在 x 12% 以左。
        // 2026-12-19：正文不再统一从 19% 起排（那会在正文左侧留下一条明显空白），
        // 改为从粉色卡面左沿 13% 起排；沙发登记为左侧障碍块，纵向压到沙发的行
        // 自动缩进到沙发右侧。
        WidgetShape.BIG_EYE_CAT ->
            proportionalRect(outerRect, 0.13f, 0.17f, 0.53f, 0.82f)
        // 2048×1024 横版素材：框内透明窗口实测 x 7.0%~92.95% / y 9.75%~91.7%，
        // 正文再向内收一点避开圆角边框；右上爪印鱼骨与左下橘猫登记为障碍块。
        WidgetShape.LITTLE_KITTEN ->
            proportionalRect(outerRect, 0.09f, 0.13f, 0.91f, 0.89f)
        // 2048×1024 横版素材：框内米色纸面实测 x 5.75%~94.4% / y 15.5%~94.2%，
        // 正文收在纸面内：左上黑猫、右上铜铃与右侧爪印/小鱼登记为障碍块；
        // 下沿停在底部猫须（y 87.5% 起）上方。
        WidgetShape.NIGHT_ELF ->
            proportionalRect(outerRect, 0.085f, 0.185f, 0.91f, 0.87f)
        else -> error("PetFrameRenderer 只处理透明花框形状：$shape")
    }

    /**
     * 压在正文安全区内的右下角装饰块（比例按各自素材实测）。
     *
     * 目前只有 Q 萌海盗团：右下角海盗少女的帽子、旗杆与身体从 x 73.5% / y 60% 起
     * 伸进奶油面板；正文行与出处遇到她时退到左侧，不会被她挡住。
     */
    fun obstacleRects(shape: WidgetShape, outerRect: RectF): List<RectF> = when (shape) {
        WidgetShape.Q_PIRATE_CREW -> listOf(
            proportionalRect(outerRect, 0.735f, 0.60f, 1.0f, 1.0f),
        )
        // 大眼猫咪：左下角沙发伸进左侧正文区（台灯在 x 12% 以左，不进入 13% 起排的正文区）
        WidgetShape.BIG_EYE_CAT -> listOf(
            proportionalRect(outerRect, 0.07f, 0.69f, 0.185f, 0.875f),
        )
        WidgetShape.LITTLE_KITTEN -> listOf(
            // 右上爪印、缎带与鱼骨（实测 x 83.1%~92.95% / y 9.75%~24.0%）
            proportionalRect(outerRect, 0.825f, 0.0f, 1.0f, 0.245f),
            // 左下探头橘猫（实测 x 7.0%~20.2% / y 70.7%~91.7%）
            proportionalRect(outerRect, 0.0f, 0.70f, 0.205f, 1.0f),
        )
        WidgetShape.NIGHT_ELF -> listOf(
            // 左上趴着的黑猫（实测伸进纸面 x 5.75%~19.8% / y 15.5%~24.2%）
            proportionalRect(outerRect, 0.0f, 0.0f, 0.205f, 0.25f),
            // 右上悬挂的铜铃（实测 x 88.1%~92.2% / y 15.5%~24.8%）
            proportionalRect(outerRect, 0.875f, 0.0f, 1.0f, 0.255f),
            // 右侧爪印与小鱼（实测 x 90.4%~94.8% / y 31.3%~49.1%）
            proportionalRect(outerRect, 0.897f, 0.29f, 1.0f, 0.50f),
        )
        else -> emptyList()
    }

    fun drawTextBacking(scene: RenderScene) {
        val panel = textBackingRect(scene.style.shape, scene.outerRect) ?: return

        val canvas = scene.canvas
        // 底板跟随「文本显示区背景颜色」的形状：底色由用户选，且必须实心——
        // 半透明底板会让壁纸从正文后面透出来，白底也就白得不够彻底。
        val followsTextAreaColor = scene.style.shape == WidgetShape.CHINESE_RURAL_DOG ||
            scene.style.shape == WidgetShape.LITTLE_KITTEN
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (followsTextAreaColor) {
                scene.style.backgroundColor
            } else {
                Color.parseColor("#FFF8F1")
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
     * 中华田园犬使用用户选择的文本区背景色，其余花框保持固定浅色。
     */
    fun textBackingRect(shape: WidgetShape, outerRect: RectF): RectF? = when (shape) {
        WidgetShape.Q_PIRATE_CREW ->
            proportionalRect(outerRect, 0.111f, 0.255f, 0.821f, 0.900f)
        // 中华田园犬的窗口实测 x 7.4%~92.6% / y 27.6%~88.4%（四角是圆角）；
        // 底板取 7.5%~92.5% / 27.8%~88.3%，整块落在窗口内，边缘由素材盖住。
        WidgetShape.CHINESE_RURAL_DOG ->
            proportionalRect(outerRect, 0.075f, 0.278f, 0.925f, 0.883f)
        // 小猫咪的窗口实测 x 7.0%~92.95% / y 9.75%~91.7%（四角是圆角）；
        // 底板取 5.5%~94.5% / 6.0%~95.0%，略探进边框内沿由素材盖住，
        // 圆角（min(w,h)×0.075）仍完整落在素材外框轮廓内，不会溢出到壁纸。
        WidgetShape.LITTLE_KITTEN ->
            proportionalRect(outerRect, 0.055f, 0.06f, 0.945f, 0.95f)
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
