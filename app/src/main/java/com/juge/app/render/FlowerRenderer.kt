package com.juge.app.render

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.core.content.ContextCompat
import com.juge.app.R

/**
 * 花：白色卡片 + 左上角多色花形矢量。
 *
 * 设计稿 `花.svg`（250×121 画布）实测：
 * - 卡片：`rect x=9 y=10 width=235 height=103 fill=white`，直角；
 * - 投影：`dy=4 / σ=2 / 10% 黑`，只落在卡片外沿；
 * - 花形：`x=4~34 / y=5~34` 的多色路径组，导出成矢量 `flower`。
 *
 * 卡面与投影由本渲染器按设计稿比例现画，卡面底色可换、可铺自定义背景图；
 * 花形始终保留设计稿多色，不做单色染色。正文落在花形下方、卡片内部的留白区。
 */
internal object FlowerRenderer {

    private const val CANVAS_WIDTH = 250f
    private const val CANVAS_HEIGHT = 121f

    private const val CARD_LEFT = 9f / CANVAS_WIDTH
    private const val CARD_TOP = 10f / CANVAS_HEIGHT
    private const val CARD_RIGHT = 244f / CANVAS_WIDTH
    private const val CARD_BOTTOM = 113f / CANVAS_HEIGHT
    private const val CARD_WIDTH_PX = 235f

    private const val FLOWER_LEFT_PX = 4f
    private const val FLOWER_TOP_PX = 5f
    private const val FLOWER_WIDTH_PX = 30f
    private const val FLOWER_HEIGHT_PX = 29f

    private const val SHADOW_DY_RATIO = 4f / CANVAS_HEIGHT
    private const val SHADOW_SIGMA_RATIO = 2f / CANVAS_HEIGHT
    private const val SHADOW_COLOR = 0x1A000000

    private const val TEXT_TOP = 0.06f
    private const val TEXT_GAP_BELOW_FLOWER = 0.04f
    private const val TEXT_BOTTOM = 0.94f
    private const val TEXT_SIDE = 0.08f
    const val TEXT_BOTTOM_PADDING_DP = 4f

    fun cardRect(outerRect: RectF): RectF = RectF(
        outerRect.left + outerRect.width() * CARD_LEFT,
        outerRect.top + outerRect.height() * CARD_TOP,
        outerRect.left + outerRect.width() * CARD_RIGHT,
        outerRect.top + outerRect.height() * CARD_BOTTOM,
    )

    /** 花形按卡片宽度等比缩放，组件横向/纵向被拖动时都不会把花压扁。 */
    fun glyphRect(outerRect: RectF): RectF {
        val card = cardRect(outerRect)
        val scale = card.width() / CARD_WIDTH_PX
        val left = card.left + (FLOWER_LEFT_PX - 9f) * scale
        val top = card.top + (FLOWER_TOP_PX - 10f) * scale
        return RectF(left, top, left + FLOWER_WIDTH_PX * scale, top + FLOWER_HEIGHT_PX * scale)
    }

    /** 正文安全区：花形下方、卡片内左右各收 8%、下沿停在卡面 94%。 */
    fun textRect(outerRect: RectF): RectF {
        val card = cardRect(outerRect)
        val flower = glyphRect(outerRect)
        val side = card.width() * TEXT_SIDE
        val top = maxOf(
            card.top + card.height() * TEXT_TOP,
            flower.bottom + card.height() * TEXT_GAP_BELOW_FLOWER,
        )
        val bottom = (card.top + card.height() * TEXT_BOTTOM).coerceAtLeast(top + 1f)
        return RectF(card.left + side, top, card.right - side, bottom)
    }

    fun drawChrome(scene: RenderScene) {
        val alpha = scene.alpha
        val canvas = scene.canvas
        val card = cardRect(scene.outerRect)
        val radius = scene.effectiveCornerRadiusDp * scene.densityScale
        val cardPath = Path().apply {
            if (radius <= 0f) addRect(card, Path.Direction.CW)
            else addRoundRect(card, radius, radius, Path.Direction.CW)
        }
        val outsideCard = Path().apply {
            addRect(scene.outerRect, Path.Direction.CW)
            op(cardPath, Path.Op.DIFFERENCE)
        }

        val fillColor = scene.style.backgroundColor
        val bg = scene.bgBitmap
        if (alpha > 0) {
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fillColor
                if (Color.alpha(color) < 255) color = color or 0xFF000000.toInt()
                setShadowLayer(
                    SHADOW_SIGMA_RATIO * scene.targetHeight / 0.57735f,
                    0f,
                    SHADOW_DY_RATIO * scene.targetHeight,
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
            }
        }
        // 自定义背景图由本次渲染持有，无论是否真的画了（含 alpha = 0 早退）都要释放；
        // 预设图由缓存统一管理，不能回收
        if (bg != null && !scene.bgFromCache && !bg.isRecycled) bg.recycle()

        val drawable = ContextCompat.getDrawable(scene.context, R.drawable.flower) ?: return
        val flower = glyphRect(scene.outerRect)
        drawable.setBounds(
            flower.left.toInt(),
            flower.top.toInt(),
            flower.right.toInt(),
            flower.bottom.toInt(),
        )
        drawable.alpha = alpha
        drawable.draw(canvas)
    }
}
