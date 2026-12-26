package com.juge.app.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.core.content.ContextCompat
import com.juge.app.R
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 钉钉：橙色圆角外框 + 浅灰内卡面 + 左上角红色图钉，内卡面里排正文。
 *
 * 设计稿 `钉钉 1226.svg`（252×145 画布）实测：
 * - 橙色外框：`<rect x=7 y=9 width=240 height=128 rx=5 fill=#FFB751>`；
 * - 浅灰内卡面：`<rect x=10 y=11 width=235 height=124 rx=5 fill=#F6F6F6>`，
 *   左侧露 3px、上/右/下各露 2px 的橙边；
 * - 图钉：左上角 5 条路径（#EF5343 主体 + 白高光 + #D84141 暗面 + 白高光 + #2D3742 轮廓），
 *   包围盒 x 4.71~22.29 / y 3.50~25.49，压在卡片左上角并探出卡面；
 *   由 `tools/svg_to_vectordrawable.py` 导出成矢量 `dingding_pin`
 *   （viewport 18×22，整体平移 (-4.5, -3.5)，即设计稿坐标 x 4.5~22.5 / y 3.5~25.5）；
 * - 橙色光晕（`filter0_d`）：`σ=1` + `#FFB751` 72% + 无偏移，包住「卡面 + 图钉」整体轮廓；
 * - 卡面投影（`filter1_d`）：`σ=2` + 10% 黑 + 无偏移，只落在橙色外框之外。
 *
 * 走路线 A：外框、卡面、两套投影与图钉都由本渲染器按设计稿比例现画，只有图钉是矢量资源。
 * 内卡面底色跟「小组件背景颜色」与「背景不透明度」走（默认 #F6F6F6）；
 * 自定义背景图只铺进内卡面，不盖住橙色外框与图钉。
 */
internal object DingdingRenderer {

    private const val CANVAS_WIDTH = 252f
    private const val CANVAS_HEIGHT = 145f

    // 橙色外框（设计稿 rect x=7 y=9 w=240 h=128 rx=5）：四周留透明边
    private const val FRAME_LEFT = 7f / CANVAS_WIDTH
    private const val FRAME_TOP = 9f / CANVAS_HEIGHT
    private const val FRAME_RIGHT = 247f / CANVAS_WIDTH
    private const val FRAME_BOTTOM = 137f / CANVAS_HEIGHT
    private const val FRAME_WIDTH_PX = 240f
    private const val FRAME_LEFT_PX = 7f
    private const val FRAME_TOP_PX = 9f
    private val FRAME_COLOR = Color.parseColor("#FFB751")

    // 浅灰内卡面（设计稿 rect x=10 y=11 w=235 h=124 rx=5），底色可换
    private const val CARD_LEFT = 10f / CANVAS_WIDTH
    private const val CARD_TOP = 11f / CANVAS_HEIGHT
    private const val CARD_RIGHT = 245f / CANVAS_WIDTH
    private const val CARD_BOTTOM = 135f / CANVAS_HEIGHT

    // 图钉矢量包围盒（设计稿坐标，对齐 `dingding_pin` 的 18×22 viewport）
    private const val PIN_LEFT_PX = 4.5f
    private const val PIN_TOP_PX = 3.5f
    private const val PIN_WIDTH_PX = 18f
    private const val PIN_HEIGHT_PX = 22f

    /** 橙色光晕：`σ=1` / `#FFB751` 72% / 无偏移，包住「卡面 + 图钉」整体轮廓 */
    private const val GLOW_SIGMA = 1f / CANVAS_HEIGHT
    private const val GLOW_ALPHA = 184 // 0.72 × 255

    /** 卡面投影：`σ=2` / 10% 黑 / 无偏移，只落在橙色外框之外 */
    private const val CARD_SHADOW_SIGMA = 2f / CANVAS_HEIGHT
    private const val CARD_SHADOW_COLOR = 0x1A000000

    /**
     * 正文安全区：内卡面里避开左上角图钉。
     *
     * 图钉最右沿在 x=22.5、下沿在 y=25.5；正文从 x=27 起排（留 4.5px 呼吸位），
     * 右侧停在 233（距内卡面右沿 12px）、上沿 21、下沿 127（距内卡面下沿 8px）。
     */
    private const val TEXT_LEFT = 27f / CANVAS_WIDTH
    private const val TEXT_TOP = 21f / CANVAS_HEIGHT
    private const val TEXT_RIGHT = 233f / CANVAS_WIDTH
    private const val TEXT_BOTTOM = 127f / CANVAS_HEIGHT

    const val TEXT_BOTTOM_PADDING_DP = 4f

    /** 橙色外框矩形（含设计稿四周的透明边之外的那圈圆角矩形） */
    fun frameRect(outerRect: RectF): RectF = mapRect(
        outerRect, FRAME_LEFT, FRAME_TOP, FRAME_RIGHT, FRAME_BOTTOM,
    )

    /** 内层卡面矩形（正文与自定义背景图都落在这里） */
    fun cardRect(outerRect: RectF): RectF = mapRect(
        outerRect, CARD_LEFT, CARD_TOP, CARD_RIGHT, CARD_BOTTOM,
    )

    /** 图钉按外框宽度等比缩放，组件被拖成 4×4 时不会被拉扁。 */
    fun pinRect(outerRect: RectF): RectF {
        val frame = frameRect(outerRect)
        val scale = frame.width() / FRAME_WIDTH_PX
        val left = frame.left + (PIN_LEFT_PX - FRAME_LEFT_PX) * scale
        val top = frame.top + (PIN_TOP_PX - FRAME_TOP_PX) * scale
        return RectF(left, top, left + PIN_WIDTH_PX * scale, top + PIN_HEIGHT_PX * scale)
    }

    /** 正文安全区（内卡面里，避开左上角图钉） */
    fun textRect(outerRect: RectF): RectF = mapRect(
        outerRect, TEXT_LEFT, TEXT_TOP, TEXT_RIGHT, TEXT_BOTTOM,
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
        val radius = scene.effectiveCornerRadiusDp * scene.densityScale

        val frame = frameRect(outer)
        val framePath = roundedPath(frame, radius)
        val outsideFrame = Path().apply {
            addRect(outer, Path.Direction.CW)
            op(framePath, Path.Op.DIFFERENCE)
        }
        val pin = pinRect(outer)
        val glowSigmaPx = GLOW_SIGMA * scene.targetHeight

        // 1. 设计稿整体橙色光晕（#FFB751 72% / σ=1 / 无偏移）：
        //    先画外框一圈，再补图钉探出卡面那部分的轮廓光晕，都只落在橙色外框之外。
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = FRAME_COLOR
            this.alpha = alpha
            setShadowLayer(
                (glowSigmaPx / 0.57735f).coerceAtLeast(1f),
                0f,
                0f,
                Color.argb(GLOW_ALPHA, 255, 183, 81),
            )
        }
        val glowSave = canvas.save()
        canvas.clipPath(outsideFrame)
        canvas.drawPath(framePath, glowPaint)
        canvas.restoreToCount(glowSave)
        drawPinGlow(canvas, scene, pin, outsideFrame, glowSigmaPx, alpha)

        // 2. 卡面投影（10% 黑 / σ=2 / 无偏移），只落在橙色外框之外
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = FRAME_COLOR
            this.alpha = alpha
            setShadowLayer(
                CARD_SHADOW_SIGMA * scene.targetHeight / 0.57735f,
                0f,
                0f,
                CARD_SHADOW_COLOR,
            )
        }
        val shadowSave = canvas.save()
        canvas.clipPath(outsideFrame)
        canvas.drawPath(framePath, shadowPaint)
        canvas.restoreToCount(shadowSave)

        // 3. 橙色外框
        val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = FRAME_COLOR
            this.alpha = alpha
        }
        canvas.drawPath(framePath, framePaint)

        // 4. 内层卡面（底色跟「小组件背景颜色」走）
        val card = cardRect(outer)
        val cardPath = roundedPath(card, radius)
        val fillColor = scene.style.backgroundColor
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fillColor
            this.alpha = (Color.alpha(fillColor) * alpha / 255f).toInt().coerceIn(0, 255)
        }
        canvas.drawPath(cardPath, cardPaint)

        // 自定义背景图只铺进内卡面；预设图由缓存管理，自定义图随本次渲染释放
        if (bg != null && !bg.isRecycled) {
            val bgSave = canvas.save()
            canvas.clipPath(cardPath)
            BgImageRenderer.drawBgImage(canvas, bg, card, scene.style)
            canvas.restoreToCount(bgSave)
            if (!scene.bgFromCache) bg.recycle()
        }

        // 5. 左上角红色图钉：保留设计稿多色，不整枚染色
        val drawable = ContextCompat.getDrawable(scene.context, R.drawable.dingding_pin) ?: return
        drawable.setBounds(
            pin.left.toInt(),
            pin.top.toInt(),
            pin.right.toInt(),
            pin.bottom.toInt(),
        )
        drawable.alpha = alpha
        drawable.draw(canvas)
    }

    /**
     * 图钉外圈的橙色光晕。
     *
     * VectorDrawable 没法直接挂 `BlurMaskFilter`，这里把图钉画进一张小蒙版位图，
     * 对 alpha 做三遍盒式模糊近似高斯（σ≈[sigmaPx]），整体染成 #FFB751 后压在卡面下方。
     * 只画在橙色外框之外：压在卡面上的那半枚图钉不需要光晕。
     */
    private fun drawPinGlow(
        canvas: Canvas,
        scene: RenderScene,
        pin: RectF,
        outsideFrame: Path,
        sigmaPx: Float,
        alpha: Int,
    ) {
        if (sigmaPx <= 0f || pin.width() <= 0f || pin.height() <= 0f) return
        val pad = ceil(sigmaPx * 3f).toInt().coerceAtLeast(2)
        val left = floor(pin.left).toInt() - pad
        val top = floor(pin.top).toInt() - pad
        val width = ceil(pin.right).toInt() + pad - left
        val height = ceil(pin.bottom).toInt() + pad - top
        if (width <= 0 || height <= 0) return

        val drawable = ContextCompat.getDrawable(scene.context, R.drawable.dingding_pin) ?: return
        val mask = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            drawable.setBounds(
                (pin.left - left).roundToInt(),
                (pin.top - top).roundToInt(),
                (pin.right - left).roundToInt(),
                (pin.bottom - top).roundToInt(),
            )
            drawable.alpha = 255
            drawable.draw(Canvas(mask))

            val pixels = IntArray(width * height)
            mask.getPixels(pixels, 0, width, 0, 0, width, height)
            val blurred = IntArray(pixels.size) { (pixels[it] ushr 24) and 0xFF }
            boxBlur(blurred, width, height, sigmaPx)

            val glowAlpha = (alpha * GLOW_ALPHA / 255f).toInt().coerceIn(0, 255)
            val rgb = FRAME_COLOR and 0x00FFFFFF
            for (i in blurred.indices) {
                val a = (blurred[i] * glowAlpha / 255).coerceIn(0, 255)
                pixels[i] = (a shl 24) or rgb
            }
            mask.setPixels(pixels, 0, width, 0, 0, width, height)

            val save = canvas.save()
            canvas.clipPath(outsideFrame)
            canvas.drawBitmap(mask, left.toFloat(), top.toFloat(), null)
            canvas.restoreToCount(save)
        } finally {
            mask.recycle()
        }
    }

    /** 三遍盒式模糊近似高斯（σ≈[sigmaPx]）：每遍先横向后纵向，窗口外按透明（0）计。 */
    private fun boxBlur(data: IntArray, width: Int, height: Int, sigmaPx: Float) {
        val radius = ((sqrt(4.0 * sigmaPx * sigmaPx + 1.0) - 1.0) / 2.0).roundToInt().coerceAtLeast(1)
        val temp = IntArray(data.size)
        repeat(3) {
            blurAxis(data, temp, width, height, radius, horizontal = true)
            blurAxis(temp, data, width, height, radius, horizontal = false)
        }
    }

    private fun blurAxis(
        src: IntArray,
        dst: IntArray,
        width: Int,
        height: Int,
        radius: Int,
        horizontal: Boolean,
    ) {
        val window = 2 * radius + 1
        if (horizontal) {
            for (y in 0 until height) {
                val row = y * width
                var sum = 0
                for (x in 0 until radius) sum += src[row + x]
                for (x in 0 until width) {
                    val add = x + radius
                    if (add < width) sum += src[row + add]
                    val remove = x - radius - 1
                    if (remove >= 0) sum -= src[row + remove]
                    dst[row + x] = sum / window
                }
            }
        } else {
            for (x in 0 until width) {
                var sum = 0
                for (y in 0 until radius) sum += src[y * width + x]
                for (y in 0 until height) {
                    val add = y + radius
                    if (add < height) sum += src[add * width + x]
                    val remove = y - radius - 1
                    if (remove >= 0) sum -= src[remove * width + x]
                    dst[y * width + x] = sum / window
                }
            }
        }
    }

    private fun roundedPath(rect: RectF, radius: Float): Path = Path().apply {
        if (radius <= 0f) addRect(rect, Path.Direction.CW)
        else addRoundRect(rect, radius, radius, Path.Direction.CW)
    }

    private fun mapRect(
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
