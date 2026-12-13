package com.juge.app.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.juge.app.data.WidgetStyle

/**
 * 液态玻璃：一块**半透明**的圆角玻璃板，压在桌面上；正文另成一层的**不透明**文字。
 *
 * 设计稿 `液态玻璃.svg` 极简（250×125 画布）：
 * `<rect width="250" height="125" rx="5" fill="white" fill-opacity="0.1"/>`
 * —— 一张 10% 白的圆角板，其余全靠「玻璃」这个语义去补。
 *
 * 三层分工写清楚，避免又踩「半透明卡面被垫成白卡」或「文字跟着玻璃一起变淡」：
 * - **板身**（设计稿那条 10% 白）由 `WidgetRenderPipeline.drawCardBackground` 铺：
 *   `backgroundColor` 管色相、`backgroundOpacity` 管浓度，**不**归这里；
 * - **玻璃质感**（高光边 / 镜面反光 / 底沿内阴影）由 [drawChrome] 叠上去；
 * - **正文**由 [drawTextLayer] 画在一张独立的透明位图上，再以满不透明贴回主画布。
 *
 * 为什么正文必须单独一层：整卡底色的 `backgroundOpacity` 是玻璃的材质浓度（默认 0.1），
 * 若正文与玻璃画在同一张位图上后再统一调 alpha，文字会跟着变到 10% —— 观感上几乎消失。
 * 设计上要求「玻璃可以很透，文字始终清晰」，所以文字走一条不读取
 * `backgroundOpacity`、不带文字阴影的绘制路径，合成时固定满不透明。
 */
internal object LiquidGlassRenderer {

    /** 设计稿画布：250×125（2:1） */
    private const val CANVAS_WIDTH = 250f
    private const val CANVAS_HEIGHT = 125f

    /**
     * 正文安全区：玻璃板内再收一圈。
     *
     * 玻璃没有花纹要避，收边只是为了不让正文压到圆角与高光边——
     * 左右各让 20/250 = 8%、上下各让 16/125 = 12.8%。
     * 比例写死，所以 4×2 与桌面上被拖成别的比例时，正文与玻璃边的相对位置都不变。
     */
    private const val TEXT_LEFT = 20f / CANVAS_WIDTH
    private const val TEXT_TOP = 16f / CANVAS_HEIGHT
    private const val TEXT_RIGHT = 230f / CANVAS_WIDTH
    private const val TEXT_BOTTOM = 109f / CANVAS_HEIGHT

    /**
     * 正文区底部余量（dp）：下沿之外只有玻璃自身的底沿内阴影，
     * 默认 8dp 会把 4×2 的两行预算白扣掉小半行（与 1/2/3 号卡片同一处结论）。
     */
    const val TEXT_BOTTOM_PADDING_DP = 4f

    /**
     * 玻璃棱：受光的上左半边画白、背光的下右半边画一圈极淡的黑。
     *
     * 为什么不是一个「白 → 更暗的白」的渐变：玻璃板本身只有 10% 白，
     * 压在浅色壁纸或 App 的浅底抽屉上时，一条白边等于没边（同色压同色），
     * 卡片看起来像根本没画出来。所以下右那半圈改用 12% 黑——
     * 浅底上勾出边界，深底上几乎看不见；两半用**两条各自渐隐描边**实现，
     * 不做成一条白到黑的渐变（中段会变成一圈脏灰边）。
     */
    private const val RIM_START_COLOR = 0xB8FFFFFF.toInt()
    private const val RIM_HIGHLIGHT_STOP = 0.62f
    private const val RIM_SHADE_COLOR = 0x1F000000
    private const val RIM_SHADE_START = 0.5f
    private const val RIM_WIDTH_DP = 1f

    /** 镜面：从顶边往里一层 18% 白，到 45% 高处收干（玻璃的上半反光） */
    private const val SHEEN_TOP_COLOR = 0x2EFFFFFF.toInt()
    private const val SHEEN_END_COLOR = 0x00FFFFFF
    private const val SHEEN_STOP = 0.45f

    /** 反光点：左上角一团柔光（径向 26% 白 → 透明），半径取卡宽 55% */
    private const val SPECULAR_COLOR = 0x26FFFFFF.toInt()
    private const val SPECULAR_END_COLOR = 0x00FFFFFF
    private const val SPECULAR_CENTER_X = 0.18f
    private const val SPECULAR_CENTER_Y = 0.12f
    private const val SPECULAR_RADIUS_FRAC = 0.55f

    /** 底沿内阴影：玻璃厚度的「体」感，从 65% 高处开始压到 8% 黑 */
    private const val INNER_SHADOW_COLOR = 0x0C000000
    private const val INNER_SHADOW_START = 0.68f

    /** 正文安全区（玻璃板内一圈） */
    fun textRect(outerRect: RectF): RectF = RectF(
        outerRect.left + outerRect.width() * TEXT_LEFT,
        outerRect.top + outerRect.height() * TEXT_TOP,
        outerRect.left + outerRect.width() * TEXT_RIGHT,
        outerRect.top + outerRect.height() * TEXT_BOTTOM,
    )

    /**
     * 玻璃质感：镜面 → 反光点 → 底沿内阴影 → 高光边。
     *
     * 顺序是有讲究的：先铺大面积的柔光，再压局部阴影，最后画那条 1dp 边——
     * 边压在所有渐变之上，否则会被底沿内阴影吃掉下半边、玻璃看起来「没封口」。
     *
     * ⚠️ 这一层**不读** `backgroundOpacity`：不透明度说的是「玻璃里掺了多少白」，
     * 而高光是玻璃本身的形状语言。滑到 0% 时应当剩下一圈空玻璃边，
     * 而不是连同边缘一起消失、组件读起来像没渲染。
     */
    fun drawChrome(scene: RenderScene) {
        val canvas = scene.canvas
        val rect = scene.outerRect
        if (rect.width() <= 0f || rect.height() <= 0f) return

        // 镜面：上半部一层白，向下收干
        val sheen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left, rect.top, rect.left, rect.bottom,
                intArrayOf(SHEEN_TOP_COLOR, SHEEN_END_COLOR),
                floatArrayOf(0f, SHEEN_STOP),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.save()
        canvas.clipPath(scene.outerPath)
        canvas.drawRect(rect, sheen)
        canvas.restore()

        // 反光点：左上角一团柔光。径向渐变铺满一个正方形再裁到卡面，
        // 用卡宽算半径（卡高更小时按卡高收，避免 4×4 上变成一片白雾）
        val radius = minOf(rect.width(), rect.height()) * SPECULAR_RADIUS_FRAC +
            kotlin.math.abs(rect.width() - rect.height()) * 0.25f
        val cx = rect.left + rect.width() * SPECULAR_CENTER_X
        val cy = rect.top + rect.height() * SPECULAR_CENTER_Y
        val specular = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, cy, radius.coerceAtLeast(1f),
                intArrayOf(SPECULAR_COLOR, SPECULAR_END_COLOR),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.save()
        canvas.clipPath(scene.outerPath)
        canvas.drawRect(rect, specular)
        canvas.restore()

        // 底沿内阴影：模拟玻璃的厚度，只在贴底部那一带出现
        val innerShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left, rect.top + rect.height() * INNER_SHADOW_START,
                rect.left, rect.bottom,
                intArrayOf(Color.TRANSPARENT, INNER_SHADOW_COLOR),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.save()
        canvas.clipPath(scene.outerPath)
        canvas.drawRect(rect, innerShadow)
        canvas.restore()

        // 玻璃棱：沿外轮廓一圈 1dp。居中描边会被卡面裁掉外侧一半，
        // 所以线宽给两倍——与 cardBorderWidthDp 的口径一致（字段 = 可见宽度）。
        val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = RIM_WIDTH_DP * 2f * scene.densityScale
        }
        val highlightShader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(RIM_START_COLOR, 0x00FFFFFF),
            floatArrayOf(0f, RIM_HIGHLIGHT_STOP),
            Shader.TileMode.CLAMP,
        )
        val shadeShader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(0x00000000, 0x00000000, RIM_SHADE_COLOR),
            floatArrayOf(0f, RIM_SHADE_START, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.save()
        canvas.clipPath(scene.path)
        canvas.drawPath(scene.path, rimPaint.apply { shader = highlightShader })
        canvas.drawPath(scene.path, rimPaint.apply { shader = shadeShader })
        canvas.restore()
    }

    /**
     * 正文层样式：只关阴影，其余用户设置（颜色、字体、字号、对齐）原样保留。
     *
     * 旧款用白色发光阴影托字，发光强度会随玻璃质感/底色变化——用户要求
     * 「文字的亮度与清晰度与玻璃分开、保持不变」，所以文字层不再画阴影。
     */
    fun textLayerStyle(style: WidgetStyle): WidgetStyle =
        style.copy(
            fontColor = if (Color.alpha(style.fontColor) < 255) {
                style.fontColor or 0xFF000000.toInt()
            } else {
                style.fontColor
            },
            shadow = style.shadow.copy(enabled = false),
        )

    /**
     * 正文层：画在独立的透明位图上，保证它**不继承**玻璃的 `backgroundOpacity`
     * 与整卡合成透明度。返回的位图由调用方负责 `recycle()`。
     */
    fun drawTextLayer(scene: RenderScene): Bitmap? {
        val width = scene.targetWidth
        val height = scene.targetHeight
        if (width <= 0 || height <= 0) return null

        val layer = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            val layerScene = RenderScene(
                context = scene.context,
                content = scene.content,
                style = textLayerStyle(scene.style),
                source = scene.source,
                scale = scene.scale,
                densityScale = scene.densityScale,
                targetWidth = width,
                targetHeight = height,
                bitmap = layer,
            )
            CardTextRenderer.drawContent(layerScene)
        } catch (t: Throwable) {
            layer.recycle()
            throw t
        }
        return layer
    }

    /** 把文字层以**满不透明**合成到主画布；玻璃与文字的透明度互不影响。 */
    fun compositeTextLayer(canvas: Canvas, textLayer: Bitmap) {
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
            alpha = TEXT_LAYER_ALPHA
        }
        canvas.drawBitmap(textLayer, 0f, 0f, paint)
    }

    /**
     * 文字层的 alpha 口径：与 `WidgetStyle.backgroundOpacity` 完全无关。
     * 单独暴露给测试，防止以后为了「统一透明度」把这里改回读样式。
     */
    const val TEXT_LAYER_ALPHA = 255
}
