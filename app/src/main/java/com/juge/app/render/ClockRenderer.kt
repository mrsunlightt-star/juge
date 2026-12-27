package com.juge.app.render

import android.graphics.RectF
import androidx.core.content.ContextCompat
import com.juge.app.R
import kotlin.math.roundToInt

/**
 * 奶油闹钟：左侧一只双铃奶油色小闹钟，右侧留白排正文。
 *
 * 走路线 A（无整卡素材）：卡面底色由管线按 `backgroundColor`（默认 #FFF4DC）画圆角矩形，
 * 装饰层 / 表盘 / 指针是四张透明底位图（`clock_decor` / `clock_dial` / `clock_hand_hour` /
 * `clock_hand_minute`，1024 级画布），由本渲染器按 `outerRect` 的比例摆放。
 *
 * **走针方式**：桌面组件自己不会刷新，时间由 RemoteViews 布局
 * `res/layout/widget_clock_layout.xml` 里的原生 `AnalogClock` 负责——
 * 它用系统时间按分钟重绘，不依赖 App 进程、不需要定时任务或闹钟权限。
 * 该布局的左侧 `AnalogClock` 占 38% 宽度，与 [CLOCK_ZONE_FRACTION] 严格一致；
 * 它只画时针/分针（`android:dial` 指向全透明占位图），表盘、喇叭铃、小脚都已经烘进
 * 位图里的 `clock_dial`，因此桌面画面 = 位图（装饰 + 表盘 + 正文） + 原生转动的指针。
 *
 * App 内预览 / 缩略图 / 单测走 [WidgetCanvasRenderer.render] 的位图路径，
 * 此时本渲染器按固定 [PREVIEW_HOUR]:[PREVIEW_MINUTE]（10:10）把指针画进位图，
 * 保证截图与渲染基线不随运行时刻变化；桌面上的 [RenderScene.nativeClockOverlay] 为 true，
 * 跳过烘焙指针，避免与原生指针重叠。
 */
internal object ClockRenderer {

    /**
     * 左侧时钟栏占整卡宽度的比例。
     *
     * 必须与 `res/layout/widget_clock_layout.xml` 里 `AnalogClock` 的 `layout_weight` 保持一致
     * （weight 38 : 62）；改这里时两处一起改，否则位图里的表盘与原生指针错位。
     */
    const val CLOCK_ZONE_FRACTION = 0.38f

    /** App 内预览固定展示 10:10（钟表广告的经典构图，两根针不相叠）。 */
    const val PREVIEW_HOUR = 10
    const val PREVIEW_MINUTE = 10

    // 右侧正文安全区（相对整卡）：左沿在 38% 时钟栏之外再留呼吸位，右沿避开右上太阳 / 云
    // 与右下花枝的装饰带（这两处另登记为障碍块，压到它们的行逐行收窄）。
    private const val TEXT_LEFT = 0.44f
    private const val TEXT_TOP = 0.17f
    private const val TEXT_RIGHT = 0.95f
    private const val TEXT_BOTTOM = 0.83f

    // 装饰障碍块（相对整卡）：右上太阳 + 云、右下雏菊花枝。坐标取自 2048×1024 的装饰层实测。
    private const val TOP_RIGHT_OBSTACLE_LEFT = 0.775f
    private const val TOP_RIGHT_OBSTACLE_BOTTOM = 0.258f
    private const val BOTTOM_RIGHT_OBSTACLE_LEFT = 0.83f
    private const val BOTTOM_RIGHT_OBSTACLE_TOP = 0.79f

    const val TEXT_BOTTOM_PADDING_DP = 4f

    /**
     * 时钟绘制区：左侧 38% 栏里居中的最大正方形。
     *
     * 与 `AnalogClock.onMeasure/onDraw` 的行为一致：它把表盘按 `min(栏宽, 卡高)` 等比缩放进
     * 自己的格子并居中——只要桌面上该 View 的格子和这里算的一样，位图表盘与原生指针就同心同径。
     */
    fun clockRect(outerRect: RectF): RectF {
        val zoneWidth = outerRect.width() * CLOCK_ZONE_FRACTION
        val side = minOf(zoneWidth, outerRect.height())
        val cx = outerRect.left + zoneWidth / 2f
        val cy = outerRect.centerY()
        return RectF(cx - side / 2f, cy - side / 2f, cx + side / 2f, cy + side / 2f)
    }

    /** 右侧正文安全区（装饰障碍另见 [obstacleRects]）。 */
    fun textRect(outerRect: RectF): RectF =
        ratioRect(outerRect, TEXT_LEFT, TEXT_TOP, TEXT_RIGHT, TEXT_BOTTOM)

    /** 压迫正文的两处装饰块：右上太阳/云、右下雏菊花枝。 */
    fun obstacleRects(outerRect: RectF): List<RectF> = listOf(
        ratioRect(outerRect, TOP_RIGHT_OBSTACLE_LEFT, 0f, 1f, TOP_RIGHT_OBSTACLE_BOTTOM),
        ratioRect(outerRect, BOTTOM_RIGHT_OBSTACLE_LEFT, BOTTOM_RIGHT_OBSTACLE_TOP, 1f, 1f),
    )

    /**
     * 时针角度（0° 指向 12 点，顺时针）。
     *
     * 与 Android `AnalogClock` 的算法一致：时针角度包含分、秒的小数部分
     * （`hour = hour24 + (minute + second/60) / 60`），所以 3:30 的时针在 105°、
     * 而不是整点跳变；小时取 24 小时制后对 12 取模，23:30 与 11:30 同向。
     * 参数签名的 `second` / `nanoFraction` 方便与原生时钟的秒级小数对齐，单测可直接验算。
     */
    fun hourHandAngle(hour24: Int, minute: Int, second: Float = 0f, nanoFraction: Float = 0f): Float {
        val minutes = minute + (second + nanoFraction) / 60f
        val hour = Math.floorMod(hour24, 24) + minutes / 60f
        return (((hour % 12f) / 12f * 360f) % 360f + 360f) % 360f
    }

    /** 分针角度（0° 指向 12 点，顺时针）；同样包含秒的小数部分。 */
    fun minuteHandAngle(minute: Int, second: Float = 0f, nanoFraction: Float = 0f): Float {
        val minutes = minute + (second + nanoFraction) / 60f
        return (((minutes / 60f * 360f) % 360f) + 360f) % 360f
    }

    fun drawChrome(scene: RenderScene) {
        val alpha = scene.alpha
        if (alpha <= 0) return
        val canvas = scene.canvas
        val outer = scene.outerRect

        val save = canvas.save()
        // 装饰层与表盘都裁在卡面路径内（用户把圆角调大时不会露到卡外）
        canvas.clipPath(scene.outerPath)

        // 1. 整卡装饰层：内虚线框、分隔线、右上太阳/云、右下花枝、星星
        drawRes(scene, R.drawable.clock_decor, outer, alpha)

        // 2. 表盘（双铃 + 小脚 + 奶油色圆壳 + 刻度与 12/3/6/9 数字已烘进这张位图）
        val dial = clockRect(outer)
        drawRes(scene, R.drawable.clock_dial, dial, alpha)

        // 3. 指针：桌面由原生 AnalogClock 画，这里只在 App 预览 / 单测里烘焙
        if (!scene.nativeClockOverlay) {
            val cx = dial.centerX()
            val cy = dial.centerY()
            val hourSave = canvas.save()
            canvas.rotate(hourHandAngle(PREVIEW_HOUR, PREVIEW_MINUTE), cx, cy)
            drawRes(scene, R.drawable.clock_hand_hour, dial, alpha)
            canvas.restoreToCount(hourSave)

            val minuteSave = canvas.save()
            canvas.rotate(minuteHandAngle(PREVIEW_MINUTE), cx, cy)
            drawRes(scene, R.drawable.clock_hand_minute, dial, alpha)
            canvas.restoreToCount(minuteSave)
        }
        canvas.restoreToCount(save)
    }

    /**
     * 把一张 bitmap drawable 铺进目标矩形。
     *
     * 素材都在 `drawable-nodpi`（1024 / 2048 原始像素，不随密度缩放），
     * `setBounds` 后由 Drawable 自己缩放绘制——表盘、指针用同一个 [clockRect]，
     * 旋转轴心又都在各自画布的正中心，因此两者永远同心。
     */
    private fun drawRes(scene: RenderScene, resId: Int, dst: RectF, alpha: Int) {
        val drawable = ContextCompat.getDrawable(scene.context, resId) ?: return
        drawable.setBounds(
            dst.left.roundToInt(),
            dst.top.roundToInt(),
            dst.right.roundToInt(),
            dst.bottom.roundToInt(),
        )
        drawable.alpha = alpha
        drawable.draw(scene.canvas)
    }

    private fun ratioRect(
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
