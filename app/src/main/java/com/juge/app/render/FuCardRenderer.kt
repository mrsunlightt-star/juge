package com.juge.app.render

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.core.content.ContextCompat
import com.juge.app.R

/**
 * 福：白色方卡，左侧朱砂底米白书法「福」字块，右侧留白排正文。
 * （2026-12-28 起朱底从 #B23A2E 压到印泥朱 #B23A2E，书法字由黑改米白。）
 *
 * 设计稿 `福.svg`（258×133 画布）实测：
 * - 卡面：`<rect width=250 height=125 transform="translate(4)" fill="white">`，
 *   左右各留 4px、底部留 8px 给投影；
 * - 卡面投影：`feOffset dy=4` + `feGaussianBlur stdDeviation=2` + 25% 黑；
 * - 福块：`rect x=7 y=6 w=92 h=113 fill=#B23A2E`，
 *   带 `dx=1 / dy=2 / σ=1 / 25% 黑` 投影；
 * - 书法字形：福块内的黑色矢量轮廓，包围盒 x 12.296~93.832 / y 18.36~103，
 *   由 `tools/svg_to_vectordrawable.py` 导出为 `fu_calligraphy`。
 *
 * 走路线 A：卡面、投影与红色福块由渲染器按设计稿比例现画，只有书法字形是矢量资源。
 * 自定义背景图只铺进白色卡面，不覆盖卡外透明投影区，也不盖住红色福块。
 */
internal object FuCardRenderer {

    private const val CANVAS_WIDTH = 258f
    private const val CANVAS_HEIGHT = 133f

    private val CARD_RECT = floatArrayOf(4f, 0f, 254f, 125f)
    private val PANEL_RECT = floatArrayOf(7f, 6f, 99f, 119f)

    private const val SHADOW_DY = 4f / CANVAS_HEIGHT
    private const val SHADOW_SIGMA = 2f / CANVAS_HEIGHT
    private const val SHADOW_COLOR = 0x40000000

    /** 印泥朱：装饰色，不是 UI 语义色 dangerRed（后者只用于错误/删除）。 */
    private const val PANEL_COLOR = 0xFFB23A2E.toInt()
    private val GLYPH_COLOR = Color.parseColor("#FFF1D6")
    private const val PANEL_SHADOW_DX = 1f / CANVAS_WIDTH
    private const val PANEL_SHADOW_DY = 2f / CANVAS_HEIGHT
    private const val PANEL_SHADOW_SIGMA = 1f / CANVAS_HEIGHT

    private const val GLYPH_LEFT = 12.296f
    private const val GLYPH_TOP = 18.36f
    private const val GLYPH_RIGHT = 93.832f
    private const val GLYPH_BOTTOM = 103f
    private const val GLYPH_CENTER_X = (GLYPH_LEFT + GLYPH_RIGHT) / 2f
    private const val GLYPH_CENTER_Y = (GLYPH_TOP + GLYPH_BOTTOM) / 2f

    private const val TEXT_LEFT = 107f / CANVAS_WIDTH
    private const val TEXT_TOP = 12f / CANVAS_HEIGHT
    private const val TEXT_RIGHT = 246f / CANVAS_WIDTH
    private const val TEXT_BOTTOM = 114f / CANVAS_HEIGHT

    const val TEXT_BOTTOM_PADDING_DP = 4f

    private fun mapRect(outerRect: RectF, spec: FloatArray): RectF = RectF(
        outerRect.left + outerRect.width() * (spec[0] / CANVAS_WIDTH),
        outerRect.top + outerRect.height() * (spec[1] / CANVAS_HEIGHT),
        outerRect.left + outerRect.width() * (spec[2] / CANVAS_WIDTH),
        outerRect.top + outerRect.height() * (spec[3] / CANVAS_HEIGHT),
    )

    fun cardRect(outerRect: RectF): RectF = mapRect(outerRect, CARD_RECT)

    fun panelRect(outerRect: RectF): RectF = mapRect(outerRect, PANEL_RECT)

    /** 书法字形按设计稿等比缩放，不随 4×2 横向拉伸变形。 */
    fun glyphRect(outerRect: RectF): RectF {
        val scale = minOf(
            outerRect.width() / CANVAS_WIDTH,
            outerRect.height() / CANVAS_HEIGHT,
        )
        val width = (GLYPH_RIGHT - GLYPH_LEFT) * scale
        val height = (GLYPH_BOTTOM - GLYPH_TOP) * scale
        val cx = outerRect.left + outerRect.width() * (GLYPH_CENTER_X / CANVAS_WIDTH)
        val cy = outerRect.top + outerRect.height() * (GLYPH_CENTER_Y / CANVAS_HEIGHT)
        return RectF(cx - width / 2f, cy - height / 2f, cx + width / 2f, cy + height / 2f)
    }

    fun textRect(outerRect: RectF): RectF = RectF(
        outerRect.left + outerRect.width() * TEXT_LEFT,
        outerRect.top + outerRect.height() * TEXT_TOP,
        outerRect.left + outerRect.width() * TEXT_RIGHT,
        outerRect.top + outerRect.height() * TEXT_BOTTOM,
    )

    fun drawChrome(scene: RenderScene) {
        val alpha = scene.alpha
        val bg = scene.bgBitmap
        if (alpha <= 0) {
            // 背景不透明度为 0 时本函数不绘制，但自定义背景图由本次渲染持有，仍要释放
            if (bg != null && !scene.bgFromCache && !bg.isRecycled) bg.recycle()
            return
        }
        val canvas = scene.canvas
        val outer = scene.outerRect
        val card = cardRect(outer)
        val densityScale = scene.densityScale
        val radius = scene.effectiveCornerRadiusDp * densityScale
        val cardPath = Path().apply {
            if (radius <= 0f) addRect(card, Path.Direction.CW)
            else addRoundRect(card, radius, radius, Path.Direction.CW)
        }
        val outsideCard = Path().apply {
            addRect(outer, Path.Direction.CW)
            op(cardPath, Path.Op.DIFFERENCE)
        }

        val fillColor = scene.style.backgroundColor
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fillColor
            if (Color.alpha(color) < 255) color = color or 0xFF000000.toInt()
            setShadowLayer(
                SHADOW_SIGMA * outer.height() / 0.57735f,
                0f,
                SHADOW_DY * outer.height(),
                SHADOW_COLOR,
            )
            this.alpha = alpha
        }
        val shadowSave = canvas.save()
        canvas.clipPath(outsideCard)
        canvas.drawPath(cardPath, shadowPaint)
        canvas.restoreToCount(shadowSave)

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fillColor
            this.alpha = (Color.alpha(fillColor) * alpha / 255f).toInt().coerceIn(0, 255)
        }
        canvas.drawPath(cardPath, cardPaint)

        if (bg != null && !bg.isRecycled) {
            val bgSave = canvas.save()
            canvas.clipPath(cardPath)
            BgImageRenderer.drawBgImage(canvas, bg, card, scene.style)
            canvas.restoreToCount(bgSave)
            if (!scene.bgFromCache) bg.recycle()
        }

        val panel = panelRect(outer)
        val panelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PANEL_COLOR
            this.alpha = alpha
            setShadowLayer(
                PANEL_SHADOW_SIGMA * outer.height() / 0.57735f,
                PANEL_SHADOW_DX * outer.width(),
                PANEL_SHADOW_DY * outer.height(),
                SHADOW_COLOR,
            )
        }
        val panelSave = canvas.save()
        canvas.clipPath(cardPath)
        canvas.drawRect(panel, panelPaint)
        canvas.restoreToCount(panelSave)

        val drawable = ContextCompat.getDrawable(scene.context, R.drawable.fu_calligraphy) ?: return
        val glyph = glyphRect(outer)
        drawable.setBounds(
            glyph.left.toInt(),
            glyph.top.toInt(),
            glyph.right.toInt(),
            glyph.bottom.toInt(),
        )
        drawable.setTint(GLYPH_COLOR)
        drawable.alpha = alpha
        drawable.draw(canvas)
    }
}
