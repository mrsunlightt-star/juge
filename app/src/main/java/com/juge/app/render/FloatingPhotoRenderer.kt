package com.juge.app.render

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/**
 * 浮动：粉色圆角卡 + 左侧三层白色半透明叠层相框 + 最内层可替换照片。
 *
 * 设计稿 `浮动.svg`（254×129 画布）实测：
 * - 卡面：`<rect x=2 y=1 width=250 height=125 rx=5 fill=#FEB2B2>`，左右各留 2px、
 *   上下各留 1/3px 给设计稿那层投影；**底色可换色**；
 * - 卡面投影：`feOffset dy=1` + `feGaussianBlur σ=0.5` + 13% 灰（#B7B6B6）；
 * - 叠层相框：三张同尺寸递退的白色 20% 圆角块，`x=5 y=10 / x=8 y=14 / x=13 y=19`，
 *   各 112×108 / 106×100 / 97×90、圆角 5，各带一层 `dx=1 dy=1 / σ=0.5 / 25% 黑` 投影；
 * - 照片：最内层 97×90（≈1.078:1）铺一张照片，`fill-opacity=0.93`。
 *
 * 与「2 号卡片」同为「卡面 + 图片容器」，但这里为了把三层相框的投影画得与设计稿一致，
 * 单独成 [ShapeFamily.FLOATING] 家族：相框叠层顺序、投影只落在**相框外沿**这两件事
 * 与通用的圆角窗口画法不同，塞进 `CardWindowRenderer` 反而会把投影画到照片上。
 *
 * **两样东西都可换**（与 2 号卡片同一体例）：
 * - 卡面底色：`backgroundColor`，默认设计稿的 #FEB2B2，整卡一起变；
 * - 相框里的照片：`backgroundImagePath`（用户自选）→ 内置 `floating_photo`，
 *   按相框宽高比 [imageAspectRatio] 裁切。
 */
internal object FloatingPhotoRenderer {

    /** 设计稿画布 254×129 */
    private const val CANVAS_WIDTH = 254f
    private const val CANVAS_HEIGHT = 129f

    /**
     * 渲染参考画布：这款风格的**最佳显示尺寸** 4×2（250×110）。
     *
     * 相框比例常量是「占卡面宽 / 卡面高的百分比」，本身不带单位；
     * 设计稿画布是 254×129（1.969:1），而真实 4×2 卡面是 250×110（2.273:1），
     * 算照片宽高比时要乘**真实卡面**，否则出的图铺进相框会被横向拉一点。
     */
    private const val REFERENCE_CANVAS_WIDTH = 250f
    private const val REFERENCE_CANVAS_HEIGHT = 110f

    // 卡面（设计稿 rect x=2 y=1 w=250 h=125，四周留投影边）
    private const val CARD_LEFT = 2f / CANVAS_WIDTH
    private const val CARD_TOP = 1f / CANVAS_HEIGHT
    private const val CARD_RIGHT = 252f / CANVAS_WIDTH
    private const val CARD_BOTTOM = 126f / CANVAS_HEIGHT

    /** 卡面投影：`dy=1 / σ=0.5 / 13% 灰`（设计稿滤镜颜色 #B7B6B6、alpha 0.13） */
    private const val CARD_SHADOW_DY = 1f / CANVAS_HEIGHT
    private const val CARD_SHADOW_SIGMA = 0.5f / CANVAS_HEIGHT
    private val CARD_SHADOW_COLOR = Color.argb(33, 0xB7, 0xB6, 0xB6)

    /**
     * 三层相框：外 → 内依次是 (x, y, w, h)。最内层同时是照片容器。
     *
     * 顺序即叠画顺序：先画最外层（含投影），再画中间层、内层，
     * 后画的那层压住前一层，形成设计稿里"三层卡纸往里退"的观感。
     */
    private val FRAME_LAYERS = arrayOf(
        floatArrayOf(5f, 10f, 112f, 108f),
        floatArrayOf(8f, 14f, 106f, 100f),
        floatArrayOf(13f, 19f, 97f, 90f),
    )

    private const val FRAME_ALPHA = 0.2f
    private const val FRAME_RADIUS_DP = 5f
    private const val PHOTO_ALPHA = 0.93f

    /** 相框投影：`dx=1 dy=1 / σ=0.5 / 25% 黑`（三层共用） */
    private val FRAME_SHADOW = CardShadow(
        dxDp = 1f * REFERENCE_CANVAS_WIDTH / CANVAS_WIDTH,
        dyDp = 1f * REFERENCE_CANVAS_HEIGHT / CANVAS_HEIGHT,
        sigmaDp = 0.5f,
        color = 0x40000000,
    )

    /**
     * 正文安全区：相框右侧的粉色净空。
     *
     * 相框右沿在 110/254 ≈ 43.3%，正文从它再让 6% 呼吸位起排；
     * 右边留 6%、下沿停在 90%，避开卡角与投影边。
     */
    private const val TEXT_LEFT = 0.47f
    private const val TEXT_TOP = 0.10f
    private const val TEXT_RIGHT = 0.94f
    private const val TEXT_BOTTOM = 0.90f

    const val TEXT_BOTTOM_PADDING_DP = 4f

    /** 卡面矩形（设计稿里卡面本身的可见范围，不含投影） */
    fun cardRect(outerRect: RectF): RectF = RectF(
        outerRect.left + outerRect.width() * CARD_LEFT,
        outerRect.top + outerRect.height() * CARD_TOP,
        outerRect.left + outerRect.width() * CARD_RIGHT,
        outerRect.top + outerRect.height() * CARD_BOTTOM,
    )

    /** 最内层相框矩形（也就是照片容器的可见范围，不含描边） */
    fun photoRect(outerRect: RectF): RectF {
        val card = cardRect(outerRect)
        val sx = card.width() / 250f
        val sy = card.height() / 125f
        val inner = FRAME_LAYERS.last()
        return RectF(
            card.left + (inner[0] - 2f) * sx,
            card.top + (inner[1] - 1f) * sy,
            card.left + (inner[0] - 2f + inner[2]) * sx,
            card.top + (inner[1] - 1f + inner[3]) * sy,
        )
    }

    /** 正文安全区（相框右侧） */
    fun textRect(outerRect: RectF): RectF {
        val card = cardRect(outerRect)
        return RectF(
            card.left + card.width() * TEXT_LEFT,
            card.top + card.height() * TEXT_TOP,
            card.left + card.width() * TEXT_RIGHT,
            card.top + card.height() * TEXT_BOTTOM,
        )
    }

    /**
     * 照片容器的宽高比（按真实 4×2 卡面算）。
     *
     * 与 2 号卡片同一处结论：两个常量是「占卡面宽 / 卡面高的百分比」，
     * 不能直接相除，也不能照抄设计稿画布（254×129 与 250×110 差 15%）。
     */
    fun imageAspectRatio(): Float {
        val frame = FRAME_LAYERS.last()
        val width = (frame[2] / 250f) * REFERENCE_CANVAS_WIDTH
        val height = (frame[3] / 125f) * REFERENCE_CANVAS_HEIGHT
        return width / height
    }

    /**
     * 画投影、卡面、三层相框与照片。
     *
     * 卡面底色跟「小组件背景颜色」与「背景不透明度」走（默认 #FEB2B2）；
     * 自定义背景图只铺进最内层相框，不盖到卡面与三层卡纸。
     */
    fun drawChrome(scene: RenderScene) {
        val alpha = scene.alpha
        val canvas = scene.canvas
        val card = cardRect(scene.outerRect)
        val densityScale = scene.densityScale
        val radius = scene.effectiveCornerRadiusDp * densityScale
        val cardPath = Path().apply {
            if (radius <= 0f) addRect(card, Path.Direction.CW)
            else addRoundRect(card, radius, radius, Path.Direction.CW)
        }
        val outsideCard = Path().apply {
            addRect(scene.outerRect, Path.Direction.CW)
            op(cardPath, Path.Op.DIFFERENCE)
        }

        if (alpha > 0) {
            val fillColor = scene.style.backgroundColor
            // 卡面投影只落在卡面外沿：设计稿滤镜用 `feComposite out` 挖掉了被卡面盖住的那部分
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fillColor
                if (Color.alpha(color) < 255) color = color or 0xFF000000.toInt()
                setShadowLayer(
                    CARD_SHADOW_SIGMA * scene.targetHeight / 0.57735f,
                    0f,
                    CARD_SHADOW_DY * scene.targetHeight,
                    CARD_SHADOW_COLOR,
                )
                this.alpha = alpha
            }
            canvas.save()
            canvas.clipPath(outsideCard)
            canvas.drawPath(cardPath, shadowPaint)
            canvas.restore()

            val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fillColor
                this.alpha = (Color.alpha(fillColor) * alpha / 255f).toInt().coerceIn(0, 255)
            }
            canvas.drawPath(cardPath, cardPaint)
        }

        // 三层相框：每层先在外沿画投影、再铺白色 20% 卡纸；最内层再压照片
        val photo = photoRect(scene.outerRect)
        val cardSx = card.width() / 250f
        val cardSy = card.height() / 125f
        FRAME_LAYERS.forEachIndexed { index, layer ->
            val rect = RectF(
                card.left + (layer[0] - 2f) * cardSx,
                card.top + (layer[1] - 1f) * cardSy,
                card.left + (layer[0] - 2f + layer[2]) * cardSx,
                card.top + (layer[1] - 1f + layer[3]) * cardSy,
            )
            val frameRadius = FRAME_RADIUS_DP * densityScale
            val framePath = Path().apply {
                addRoundRect(rect, frameRadius, frameRadius, Path.Direction.CW)
            }

            if (alpha > 0) {
                val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    this.alpha = alpha
                    setShadowLayer(
                        FRAME_SHADOW.blurRadiusDp() * densityScale,
                        FRAME_SHADOW.dxDp * densityScale,
                        FRAME_SHADOW.dyDp * densityScale,
                        FRAME_SHADOW.color,
                    )
                }
                // 投影只落在这一层卡纸的外沿：设计稿用 `feComposite out` 挖掉了
                // 被卡纸自身盖住的部分。这里若只裁 outerPath，shadowPaint 的白色
                // 填充会整块盖在相框上——三层叠下来就是纯白，20% 透明的卡纸观感消失。
                val outsideFrame = Path().apply {
                    addPath(scene.outerPath)
                    op(framePath, Path.Op.DIFFERENCE)
                }
                canvas.save()
                canvas.clipPath(outsideFrame)
                canvas.drawPath(framePath, shadowPaint)
                canvas.restore()

                val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    this.alpha = (FRAME_ALPHA * 255f * alpha / 255f).toInt().coerceIn(0, 255)
                }
                canvas.save()
                canvas.clipPath(scene.outerPath)
                canvas.drawPath(framePath, framePaint)
                canvas.restore()
            }

            if (index == FRAME_LAYERS.lastIndex) {
                // 照片：用户自选图 → 内置素材；只铺进最内层相框
                val bitmap = scene.bgBitmap
                    ?: WidgetRenderKernel.getPresetImage(
                        scene.context,
                        "floating_photo",
                        scene.targetWidth,
                        scene.targetHeight,
                    )?.also { scene.bgFromCache = true }
                if (bitmap != null) {
                    val photoPath = Path().apply {
                        addRoundRect(photo, frameRadius, frameRadius, Path.Direction.CW)
                    }
                    canvas.save()
                    canvas.clipPath(photoPath)
                    BgImageRenderer.drawBgImage(canvas, bitmap, photo, scene.style)
                    // 设计稿照片带 fill-opacity=0.93：压在白色卡纸上，观感是"照片略被冲淡"。
                    // 直接给照片 alpha 会连同白卡一起变半透、透出粉色，因此在照片上再盖一层 7% 白。
                    val washPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.WHITE
                        this.alpha = ((1f - PHOTO_ALPHA) * 255f * alpha / 255f).toInt().coerceIn(0, 255)
                    }
                    canvas.drawRect(photo, washPaint)
                    canvas.restore()
                    if (!scene.bgFromCache && !bitmap.isRecycled) bitmap.recycle()
                }
            }
        }
    }

}
