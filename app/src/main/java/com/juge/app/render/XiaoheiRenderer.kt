package com.juge.app.render

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/**
 * 小黑：暖杏色圆角卡 + 左侧一张倾斜的橘边手绘照片 + 右侧留白排正文。
 *
 * 设计稿 `小黑.svg`（258×133 画布）实测：
 * - 卡面：`<rect x=4 y=4 width=250 height=125 rx=5 fill=#F7DDC3>`，四周留 4px 放投影；
 *   卡面投影 `feGaussianBlur σ=2` + 37% 灰（#A4A4A4），无偏移；
 * - 照片：白底相纸 `x=-10.1977 y=19.981 w=92.6297 h=114.128 rotate(-15.6455)`，
 *   带 `σ=1` + 25% 黑投影；内嵌 1536×1536 手绘小狗速写；
 * - 橘色描边：`x=-8.34874 y=21.0209 w=89.6297 h=111.128`，同角度旋转，`#D0651F` 宽 3；
 * - 相纸与描边都裁在圆角卡面内（`clip-path` 同卡面矩形）。
 *
 * 走路线 A：卡面、投影、倾斜相纸与橘边由 `XiaoheiRenderer` 按设计稿比例现画，
 * 只有相纸里的画面是素材（内置 `xiaohei`，可被用户自定义图替换）。
 * 卡面底色与背景不透明度跟随样式设置；自定义背景图只铺进相纸区域。
 */
internal object XiaoheiRenderer {

    /** 设计稿画布 258×133 */
    private const val CANVAS_WIDTH = 258f
    private const val CANVAS_HEIGHT = 133f

    /** 真实 4×2 参考画布：相纸比例按它换算（设计稿 258×133 与 250×110 不是同一比例） */
    private const val REFERENCE_WIDTH = 250f
    private const val REFERENCE_HEIGHT = 110f

    // 卡面可见范围：x 4~254 / y 4~129（圆角 5 由样式 cornerRadiusDp 传入）
    private const val CARD_LEFT = 4f / CANVAS_WIDTH
    private const val CARD_TOP = 4f / CANVAS_HEIGHT
    private const val CARD_RIGHT = 254f / CANVAS_WIDTH
    private const val CARD_BOTTOM = 129f / CANVAS_HEIGHT

    /** 卡面投影：σ=2 / 37% 灰（设计稿滤镜颜色 0.645→#A4A4A4，无偏移） */
    private const val CARD_SHADOW_SIGMA = 2f / CANVAS_HEIGHT
    private val CARD_SHADOW_COLOR = Color.argb(94, 164, 164, 164)

    // 白色相纸（设计稿坐标与旋转角度，绕自身左上角旋转）
    private const val PHOTO_X = -10.1977f
    private const val PHOTO_Y = 19.981f
    private const val PHOTO_WIDTH = 92.6297f
    private const val PHOTO_HEIGHT = 114.128f
    private const val PHOTO_ROTATION = -15.6455f

    // 橘色描边（设计稿坐标与旋转角度）
    private const val STROKE_X = -8.34874f
    private const val STROKE_Y = 21.0209f
    private const val STROKE_WIDTH = 89.6297f
    private const val STROKE_HEIGHT = 111.128f
    private const val STROKE_DP = 3f
    private val STROKE_COLOR = Color.parseColor("#D0651F")

    /** 相纸投影：σ=1 / 25% 黑，裁在卡面内 */
    private const val PHOTO_SHADOW_SIGMA = 1f / CANVAS_HEIGHT
    private const val PHOTO_SHADOW_COLOR = 0x40000000

    /**
     * 正文安全区：相纸右侧的杏色留白。
     *
     * 相纸旋转后最右沿在 x≈109.8，正文从 118 起排留 8px 呼吸位；
     * 右侧停在 246（距卡面右沿 8px）、上沿 12、下沿 119（距卡面下沿 10px）。
     */
    private const val TEXT_LEFT = 118f / CANVAS_WIDTH
    private const val TEXT_TOP = 12f / CANVAS_HEIGHT
    private const val TEXT_RIGHT = 246f / CANVAS_WIDTH
    private const val TEXT_BOTTOM = 119f / CANVAS_HEIGHT

    const val TEXT_BOTTOM_PADDING_DP = 4f

    /** 卡面矩形（设计稿里可见的 250×125 圆角卡，不含四周投影边） */
    fun cardRect(outerRect: RectF): RectF = mapRect(
        outerRect, CARD_LEFT, CARD_TOP, CARD_RIGHT, CARD_BOTTOM,
    )

    /** 正文安全区（相纸右侧） */
    fun textRect(outerRect: RectF): RectF = mapRect(
        outerRect, TEXT_LEFT, TEXT_TOP, TEXT_RIGHT, TEXT_BOTTOM,
    )

    /**
     * 相纸容器的屏幕宽高比。
     *
     * 相纸在 258×133 设计稿里是 92.6297×114.128（≈0.812），但真实 4×2 卡面
     * 是 250×110（比设计稿更宽）；渲染时 x/y 分别映射到组件尺寸，所以按真实
     * 4×2 卡面算出来的比例和设计稿画布不同。内置素材 `xiaohei` 已按这个比例裁好，
     * 用户自选图片也按它裁切，铺进相纸后不会被横向拉宽。
     */
    fun imageAspectRatio(): Float {
        val width = PHOTO_WIDTH * (REFERENCE_WIDTH / CANVAS_WIDTH)
        val height = PHOTO_HEIGHT * (REFERENCE_HEIGHT / CANVAS_HEIGHT)
        return width / height
    }

    fun drawChrome(scene: RenderScene) {
        val alpha = scene.alpha
        val canvas = scene.canvas
        val outer = scene.outerRect
        val densityScale = scene.densityScale
        val bitmap = scene.bgBitmap
            ?: WidgetRenderKernel.getPresetImage(
                scene.context,
                "xiaohei",
                scene.targetWidth,
                scene.targetHeight,
            )?.also { scene.bgFromCache = true }

        if (alpha <= 0) {
            // 背景不透明度为 0 时本函数不绘制，但自定义背景图由本次渲染持有，仍要释放
            if (bitmap != null && !scene.bgFromCache && !bitmap.isRecycled) bitmap.recycle()
            return
        }

        val card = cardRect(outer)
        val radius = scene.effectiveCornerRadiusDp * densityScale
        val cardPath = Path().apply {
            if (radius <= 0f) addRect(card, Path.Direction.CW)
            else addRoundRect(card, radius, radius, Path.Direction.CW)
        }
        val outsideCard = Path().apply {
            addRect(outer, Path.Direction.CW)
            op(cardPath, Path.Op.DIFFERENCE)
        }

        // 1. 卡面投影：设计稿滤镜用 feComposite out 挖掉被卡面盖住的部分，
        //    这里先裁到卡面外沿，半透明卡面不会透出自己的阴影。
        val fillColor = scene.style.backgroundColor
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (Color.alpha(fillColor) < 255) fillColor or 0xFF000000.toInt() else fillColor
            setShadowLayer(
                CARD_SHADOW_SIGMA * scene.targetHeight / 0.57735f,
                0f,
                0f,
                CARD_SHADOW_COLOR,
            )
            this.alpha = alpha
        }
        canvas.save()
        canvas.clipPath(outsideCard)
        canvas.drawPath(cardPath, shadowPaint)
        canvas.restore()

        // 2. 卡面
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fillColor
            this.alpha = (Color.alpha(fillColor) * alpha / 255f).toInt().coerceIn(0, 255)
        }
        canvas.drawPath(cardPath, cardPaint)

        // 3. 相纸投影 + 相纸内容：都裁在圆角卡面内
        canvas.save()
        canvas.clipPath(cardPath)
        val photoPath = photoOutlinePath(outer)
        val photoShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            setShadowLayer(
                PHOTO_SHADOW_SIGMA * scene.targetHeight / 0.57735f,
                0f,
                0f,
                PHOTO_SHADOW_COLOR,
            )
            this.alpha = alpha
        }
        canvas.drawPath(photoPath, photoShadowPaint)

        // 把设计稿坐标系映射到组件矩形（与其它 4×2 设计稿风格一致，x/y 分别映射）
        val sx = outer.width() / CANVAS_WIDTH
        val sy = outer.height() / CANVAS_HEIGHT
        canvas.save()
        canvas.translate(outer.left, outer.top)
        canvas.scale(sx, sy)

        // 相纸白底 + 内置/自定义画面
        val whitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            this.alpha = alpha
        }
        canvas.save()
        canvas.translate(PHOTO_X, PHOTO_Y)
        canvas.rotate(PHOTO_ROTATION)
        canvas.drawRect(0f, 0f, PHOTO_WIDTH, PHOTO_HEIGHT, whitePaint)
        if (bitmap != null && !bitmap.isRecycled) {
            BgImageRenderer.drawBgImage(
                canvas,
                bitmap,
                RectF(0f, 0f, PHOTO_WIDTH, PHOTO_HEIGHT),
                scene.style,
            )
        }
        canvas.restore()

        // 橘色描边
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = STROKE_DP
            color = STROKE_COLOR
            this.alpha = alpha
        }
        canvas.save()
        canvas.translate(STROKE_X, STROKE_Y)
        canvas.rotate(PHOTO_ROTATION)
        canvas.drawRect(0f, 0f, STROKE_WIDTH, STROKE_HEIGHT, strokePaint)
        canvas.restore()

        canvas.restore()
        canvas.restore()

        if (bitmap != null && !scene.bgFromCache && !bitmap.isRecycled) {
            bitmap.recycle()
        }
    }

    /** 旋转后相纸的四角轮廓，映射到组件坐标（用于画相纸投影） */
    private fun photoOutlinePath(outerRect: RectF): Path {
        val sx = outerRect.width() / CANVAS_WIDTH
        val sy = outerRect.height() / CANVAS_HEIGHT
        val rad = Math.toRadians(PHOTO_ROTATION.toDouble())
        val cos = kotlin.math.cos(rad).toFloat()
        val sin = kotlin.math.sin(rad).toFloat()
        val corners = arrayOf(
            floatArrayOf(0f, 0f),
            floatArrayOf(PHOTO_WIDTH, 0f),
            floatArrayOf(PHOTO_WIDTH, PHOTO_HEIGHT),
            floatArrayOf(0f, PHOTO_HEIGHT),
        )
        val path = Path()
        corners.forEachIndexed { index, (lx, ly) ->
            val dx = PHOTO_X + lx * cos - ly * sin
            val dy = PHOTO_Y + lx * sin + ly * cos
            val x = outerRect.left + dx * sx
            val y = outerRect.top + dy * sy
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return path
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
