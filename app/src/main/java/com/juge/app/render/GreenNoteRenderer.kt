package com.juge.app.render

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import androidx.core.content.ContextCompat
import com.juge.app.data.WidgetShape

/**
 * 绿色便签：白色卡面 + 底部一条绿色标题条，正文落在标题条上方，正文区可以铺图当背景。
 *
 * 设计稿（`句阁设计素材/绿色便签.svg`，258×258 画布，卡片本体 250×250，偏移 (4,2)）实测：
 * - 卡面：纯白矩形（直角，**没有**圆角），1px #E5E5E5 分割线在 y 226.75 / 250；
 * - 标题条：y 228~252 / 250（高 24），纯色 #3BD177，内嵌白色矢量字「便签」
 *   （字形 bbox x 115.5~142.5 / y 232.4~245.4）；
 * - 投影：`feOffset dy=2` + `feGaussianBlur stdDeviation=2` + 25% 黑，
 *   即「下移 2、模糊 2、25% 黑」，与卡片分享同一个滤镜。
 *
 * **三样东西都可换**（产品要求）：
 * - 卡面底色：`backgroundColor`，整卡一起变（默认白，与设计稿一致）；
 * - 正文区背景：`backgroundImagePath`（用户从相册选的照片），只在正文区里铺、
 *   不盖标题条，所以换图不会把绿色条吃掉；没选图时正文区就跟随卡面底色；
 * - 标题条颜色：固定取设计稿的 #3BD177。它是这款的识别色，跟着卡面底色变会让
 *   「绿色便签」名不副实；需要别的颜色请换风格。
 */
internal object GreenNoteRenderer {

    // 卡片本体在 258 画布上的位置：偏移 (4,2)、边长 250。
    // 标题条 y 228~252（画布坐标）→ 卡面内 y 226~250，即底部 24/250。
    private const val FOOTER_HEIGHT = 24f / 250f

    // 分割线在卡片内的位置：画布 y 226.75 → 卡面 224.75 / 250
    private const val DIVIDER_Y = 224.75f / 250f

    /**
     * 正文区底部余量（dp）。
     *
     * 标题条上方还有一条分割线，正文区下沿本身已经收在分割线上方 5%，再扣通用的 8dp
     * 等于白扣一行——这里给 2dp（与画中世界、卡片分享同一处结论）。
     */
    const val TEXT_BOTTOM_PADDING_DP = 2f

    private val FOOTER_COLOR = Color.parseColor("#3BD177")
    private val DIVIDER_COLOR = Color.parseColor("#E5E5E5")

    /**
     * 标题条上沿到卡面下沿的高度（像素）。正文安全区的下界用它。
     */
    fun footerHeight(outerRect: RectF): Float = outerRect.height() * FOOTER_HEIGHT

    /** 标题条矩形：贴着卡片下沿 */
    fun footerRect(outerRect: RectF): RectF =
        RectF(outerRect.left, outerRect.bottom - footerHeight(outerRect), outerRect.right, outerRect.bottom)

    /** 正文区矩形（标题条上方的整幅卡面，含内置/自定义填充图的范围） */
    fun bodyRect(outerRect: RectF): RectF =
        RectF(outerRect.left, outerRect.top, outerRect.right, outerRect.bottom - footerHeight(outerRect))

    /** 正文安全区：在 [bodyRect] 里四边各留一点，不贴分割线也不贴卡边 */
    fun textRect(outerRect: RectF): RectF {
        val body = bodyRect(outerRect)
        val padX = body.width() * 0.06f
        val padTop = body.height() * 0.06f
        val padBottom = body.height() * 0.05f
        return RectF(
            body.left + padX,
            body.top + padTop,
            body.right - padX,
            body.bottom - padBottom,
        )
    }

    /**
     * 正文区背景图的宽高比（≈1.09，正文区比整卡扁一点）。
     *
     * 用户自选图片时按它裁切，裁切框里看到什么，正文区里就显示什么。
     */
    fun bodyAspectRatio(): Float {
        val rect = RectF(0f, 0f, 250f, 250f * (1f - FOOTER_HEIGHT))
        return rect.width() / rect.height()
    }

    /** 形状 → 正文填充图的宽高比；没有正文填充区的形状返回 null */
    fun bodyAspectRatio(shape: WidgetShape): Float? =
        if (shape == WidgetShape.GREEN_NOTE) bodyAspectRatio() else null

    /**
     * 画正文区的填充图：只在正文区里铺，**不盖标题条**。
     *
     * 只在用户确实选了图（`backgroundImagePath`）时才画，**没有内置兜底素材**：
     * 设计稿的正文区是整片白卡，那些留白正是让用户自己写字的地方。
     * 若默认就压一层纸纹，卡面的「组件背景颜色」会被整片盖住——用户换色看不到任何变化，
     * 等于这个功能失效。所以底色永远是可见的底，填充图是用户主动加的「纸」。
     */
    fun drawBodyFill(scene: RenderScene) {
        val bitmap = scene.bgBitmap ?: return
        val body = bodyRect(scene.outerRect)

        val canvas = scene.canvas
        canvas.save()
        canvas.clipPath(scene.outerPath)
        canvas.clipRect(body)
        BgImageRenderer.drawBgImage(canvas, bitmap, body, scene.style)
        canvas.restore()

        if (!scene.bgFromCache && !bitmap.isRecycled) {
            bitmap.recycle()
        }
    }

    /**
     * 家族装饰：分割线 + 绿色标题条 + 标题条上的白色矢量字「便签」。
     *
     * 顺序是先线后条：分割线在标题条上沿略上方，条本身不透明，先画条会把线盖掉。
     * 字形是设计稿导出的 VectorDrawable（`green_note_label`），按**整卡**比例缩放，
     * 任意尺寸下都与标题条的相对位置一致。这里不走字体：设计稿是字形轮廓，
     * 用系统字体会立刻跑形。
     */
    fun drawChrome(scene: RenderScene) {
        val canvas = scene.canvas
        val outerRect = scene.outerRect
        val densityScale = scene.densityScale

        val dividerY = outerRect.top + outerRect.height() * DIVIDER_Y
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = DIVIDER_COLOR
            strokeWidth = 1f * densityScale
            style = Paint.Style.STROKE
            alpha = scene.alpha
        }
        canvas.save()
        canvas.clipPath(scene.outerPath)
        canvas.drawLine(outerRect.left, dividerY, outerRect.right, dividerY, dividerPaint)

        val footer = footerRect(outerRect)
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = FOOTER_COLOR
            alpha = scene.alpha
        }
        canvas.drawRect(footer, footerPaint)
        canvas.restore()

        drawFooterLabel(scene, outerRect)
    }

    /**
     * 标题条上的「便签」二字。
     *
     * 素材 viewport 是 250×250 的设计稿卡片坐标系（字形本身就落在 y 230~243 一带），
     * 所以直接按**整卡**矩形铺，不必单独算字号或基线：卡面多大，字就跟着多大，
     * 与标题条 24/250 的相对关系始终正确。
     */
    private fun drawFooterLabel(scene: RenderScene, outerRect: RectF) {
        val drawable: Drawable = ContextCompat.getDrawable(scene.context, com.juge.app.R.drawable.green_note_label)
            ?: return
        val alpha = scene.alpha
        if (alpha <= 0) return
        drawable.alpha = alpha
        drawable.setBounds(
            Rect(
                outerRect.left.toInt(),
                outerRect.top.toInt(),
                outerRect.right.toInt(),
                outerRect.bottom.toInt(),
            )
        )
        drawable.draw(scene.canvas)
    }
}
