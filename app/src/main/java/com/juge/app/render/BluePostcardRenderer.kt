package com.juge.app.render

import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Path
import android.graphics.RectF
import androidx.core.content.ContextCompat

/**
 * 蓝色便签明信片：白色方卡 + 底部一条 #07A4FF 圆角签条。
 *
 * 设计稿 `蓝色便签.svg`（250×250）实测：
 * - 卡面：满幅白底、直角；
 * - 签条：x 2~248 / y 220~246，圆角 5，填充 #07A4FF、fill-opacity 0.84；
 *   投影为 `dx=2 / dy=2 / σ=1 / 25% 黑`，只挂在签条上，不是整卡投影；
 * - 签条内是一行白色手写字形（矢量 path，包围盒 x 70.9~179.9 / y 224.9~240.4），
 *   与签条中心对齐。
 *
 * 用户正文落在签条上方的整片白色留白里；卡面底色 = `backgroundColor`（默认白），
 * 因此「小组件背景颜色」改的是这张卡，而不是只改签条。
 *
 * 与旧款 `BLUE_NOTE`（蓝底 + 顶部 NOTE）是两款不同的风格：那款整卡蓝底、正文白字；
 * 这款整卡白底、正文深色，蓝只出现在底部签条上。
 */
internal object BluePostcardRenderer {

    /** 设计稿画布：250×250 */
    private const val CANVAS = 250f

    // 签条几何（设计稿像素 → 画布比例）
    private const val BAR_LEFT = 2f / CANVAS
    private const val BAR_TOP = 220f / CANVAS
    private const val BAR_RIGHT = 248f / CANVAS
    private const val BAR_BOTTOM = 246f / CANVAS
    private const val BAR_RADIUS_DP = 5f

    /** 签条填充：#07A4FF @ 0.84（叠在白卡上即设计稿的 (47,179,255)） */
    private const val BAR_COLOR = 0xD607A4FF.toInt()

    /** 签条投影：`feOffset dx=2 dy=2` + `feGaussianBlur stdDeviation=1` + 25% 黑 */
    private const val BAR_SHADOW_DX_DP = 2f
    private const val BAR_SHADOW_DY_DP = 2f
    private const val BAR_SHADOW_SIGMA_DP = 1f
    private const val BAR_SHADOW_COLOR = 0x40000000

    /** 手写字形包围盒（设计稿像素）：x 70.93~179.94 / y 224.86~240.43 */
    private const val GLYPH_LEFT = 70.93f
    private const val GLYPH_TOP = 224.86f
    private const val GLYPH_RIGHT = 179.94f
    private const val GLYPH_BOTTOM = 240.43f

    /** 字形的视觉中心比签条中心偏右 0.435px（设计稿 125.435 vs 125），按画布比例带上 */
    private const val GLYPH_CENTER_OFFSET_X = 0.435f / CANVAS

    /** 正文安全区：签条上方的整片白卡，左右各留 8%、顶部 8%、底部停在签条上沿之上 4% */
    private const val TEXT_LEFT = 0.08f
    private const val TEXT_TOP = 0.08f
    private const val TEXT_RIGHT = 0.92f
    private const val TEXT_BOTTOM = 0.84f

    /** 正文区底部余量（dp）：下沿之外就是签条，留 4dp 呼吸位即可 */
    const val TEXT_BOTTOM_PADDING_DP = 4f

    /** 正文安全区（签条上方的白色留白区） */
    fun textRect(outerRect: RectF): RectF = RectF(
        outerRect.left + outerRect.width() * TEXT_LEFT,
        outerRect.top + outerRect.height() * TEXT_TOP,
        outerRect.left + outerRect.width() * TEXT_RIGHT,
        outerRect.top + outerRect.height() * TEXT_BOTTOM,
    )

    /** 签条矩形（含设计稿里那圈圆角，不含投影） */
    fun barRect(outerRect: RectF): RectF = RectF(
        outerRect.left + outerRect.width() * BAR_LEFT,
        outerRect.top + outerRect.height() * BAR_TOP,
        outerRect.left + outerRect.width() * BAR_RIGHT,
        outerRect.top + outerRect.height() * BAR_BOTTOM,
    )

    /** 手写字形的矩形（按设计稿包围盒与签条的相对比例，居中铺进签条） */
    fun glyphRect(outerRect: RectF): RectF {
        val bar = barRect(outerRect)
        val barHeightPx = (BAR_BOTTOM - BAR_TOP) * CANVAS
        val glyphHeight = bar.height() * ((GLYPH_BOTTOM - GLYPH_TOP) / barHeightPx)
        // 按高度定比例、宽度由字形自身宽高比推出：4×4 上与设计稿逐点一致；
        // 组件被拖成 4×2 时字仍保持原形，不再横向拉成扁字。
        val glyphWidth = glyphHeight * ((GLYPH_RIGHT - GLYPH_LEFT) / (GLYPH_BOTTOM - GLYPH_TOP))
        val centerX = bar.centerX() + outerRect.width() * GLYPH_CENTER_OFFSET_X
        val centerY = bar.centerY()
        return RectF(
            centerX - glyphWidth / 2f,
            centerY - glyphHeight / 2f,
            centerX + glyphWidth / 2f,
            centerY + glyphHeight / 2f,
        )
    }

    /**
     * 画底部签条与手写字。
     *
     * 顺序：投影 → 签条 → 矢量手写字。投影画在签条外沿、先于签条，不会被签条本身压住；
     * 手写字用 VectorDrawable 现算，组件被拖小时仍是矢量精度。
     */
    fun drawChrome(scene: RenderScene) {
        val alpha = scene.alpha
        if (alpha <= 0) return

        val canvas = scene.canvas
        val bar = barRect(scene.outerRect)
        val scale = scene.densityScale
        val radius = BAR_RADIUS_DP * scale
        val barPath = Path().apply { addRoundRect(bar, radius, radius, Path.Direction.CW) }

        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = BAR_COLOR
            setShadowLayer(
                BAR_SHADOW_SIGMA_DP / 0.57735f * scale,
                BAR_SHADOW_DX_DP * scale,
                BAR_SHADOW_DY_DP * scale,
                BAR_SHADOW_COLOR,
            )
        }

        // 投影只画在签条**外沿**：设计稿滤镜用 feComposite operator="out" 把
        // 「被源图形盖住的那部分阴影」挖掉了。签条本身只有 84% 不透明度，
        // 若把整块阴影垫在下面，会透出来把签条压深（实测从设计稿的 (47,179,255)
        // 变成 (36,168,245)）。所以先把画布裁到「签条之外」再画阴影。
        val outsideBar = Path().apply {
            addRect(scene.outerRect, Path.Direction.CW)
            op(barPath, Path.Op.DIFFERENCE)
        }
        val save = canvas.save()
        canvas.clipPath(scene.outerPath)
        canvas.clipPath(outsideBar)
        canvas.drawPath(barPath, shadowPaint)
        canvas.restoreToCount(save)

        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = BAR_COLOR
            // BAR_COLOR 自带 0.84 的不透明度（设计稿 fill-opacity）。
            // Paint.alpha 会**覆盖**颜色自己的 alpha，所以这里必须按两者乘积重算，
            // 既不能直接写 alpha（0.84 会被冲掉），也不能再乘一次 0.84。
            this.alpha = (Color.alpha(BAR_COLOR) * alpha / 255f).toInt().coerceIn(0, 255)
        }
        val barSave = canvas.save()
        canvas.clipPath(scene.outerPath)
        canvas.drawPath(barPath, barPaint)
        canvas.restoreToCount(barSave)

        val drawable = ContextCompat.getDrawable(
            scene.context,
            com.juge.app.R.drawable.blue_postcard_handwriting,
        ) ?: return
        val glyph = glyphRect(scene.outerRect)
        drawable.setBounds(
            glyph.left.toInt(),
            glyph.top.toInt(),
            glyph.right.toInt(),
            glyph.bottom.toInt(),
        )
        // 设计稿字形是白色；签条本身已经带 84% 不透明度，字形同样跟随整体不透明度
        drawable.alpha = alpha
        // 手写字用 SRC_IN 上色（与卡片分享的数据栏同一套做法）：直接把字形轮廓整体染成白色。
        drawable.setColorFilter(
            PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN),
        )

        val glyphSave = canvas.save()
        canvas.clipPath(scene.outerPath)
        drawable.draw(canvas)
        canvas.restoreToCount(glyphSave)
    }
}
