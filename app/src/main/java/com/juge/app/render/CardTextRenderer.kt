package com.juge.app.render

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.content.Context
import com.juge.app.data.WidgetStyle
import com.juge.app.data.WidgetShape
import com.juge.app.render.BookshelfRenderer.SHELF_PANEL_TEXT_PAD_X_DP
import com.juge.app.render.BookshelfRenderer.SHELF_PANEL_TEXT_PAD_Y_DP
import com.juge.app.render.BookshelfRenderer.bookshelfPanelRect
import com.juge.app.render.SplitCardRenderer.SPLIT_CARD_HORIZONTAL_RATIO
import com.juge.app.render.SplitCardRenderer.SPLIT_CARD_RATIO
import com.juge.app.render.WeatherBoxRenderer.WEATHER_BOX_TEXT_PAD_X_DP
import com.juge.app.render.WeatherBoxRenderer.WEATHER_BOX_TEXT_PAD_Y_DP
import com.juge.app.render.WeatherBoxRenderer.weatherBoxCavityRect
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 正文排版：把样式 + 几何换算成一段落在安全区里的文字，画到卡片上。
 *
 * 从 WidgetCanvasRenderer 的 render() 里抽出，只做「搬家 + 传参」：
 * 绘制顺序、每一处数值、每一支画笔都保持原样。
 */
internal object CardTextRenderer {

    const val FONT_SIZE_SCALE = 1.2f
    /** 出处默认字号：固定 16sp，不随正文字号 / 对齐 / 垂直位置变化 */
    const val SOURCE_FONT_SIZE_SP = 16f
    /** 默认文字安全区四周统一内边距（dp） */
    const val DEFAULT_TEXT_SAFE_PADDING_DP = 5f

    /**
     * 行数预算的默认底部余量（dp）：算「安全区能排几行」时先从可用高度里扣掉这一点，
     * 免得最后一行贴着安全区下沿、看起来像被切。
     *
     * 这是**默认值**，不是定值：各风格的正文区下沿之外还压着多少装饰并不一样，
     * 需要更紧（下沿外什么都没有，如画中世界的纯色文本板）或更松的形状，
     * 在 [textBoxFor] 里给 [TextBox] 传自己的值。
     */
    const val LINE_BUDGET_BOTTOM_PADDING_DP = 8f

    /**
     * 正文安全排版区：左上角与可用宽高（宽已按风格收过 100px 下限）。
     *
     * [bottomPaddingDp] 只影响「能排几行」的行数预算，不改变安全区本身的几何。
     *
     * [includeFontPad] 控制是否让 `StaticLayout` 在首行上方 / 末行下方补字体自带留白
     *（`includePad`）。默认关闭：开启后会在正文上、下各凭空多出一截空白（思源系列
     * 字体可达 0.6 倍字号以上），既占掉安全区又让按 `fontSpacing` 算的行数预算少排一行。
     * 所有风格统一走紧贴墨迹的行框，保住「文本有更多空间显示」。
     */
    class TextBox(
        val left: Float,
        val width: Float,
        val top: Float,
        val height: Float,
        val bottomPaddingDp: Float = LINE_BUDGET_BOTTOM_PADDING_DP,
        val includeFontPad: Boolean = false,
        /** 压在安全区内的右下角装饰块（组件位图坐标）；逐行排版与出处都要让到它左侧 */
        val obstacles: List<RectF> = emptyList(),
        /**
         * 只约束出处的右下角装饰块，默认与 [obstacles] 相同。
         *
         * 画框卡片的梅枝 / 鲸影很淡，正文可以按设计压在虚影上，但出处小字必须停在
         * 装饰左侧（不能被装饰盖住，也不能悬在装饰上方占正文的行）。
         */
        val sourceObstacles: List<RectF> = obstacles,
        /**
         * 出处的落点框（组件位图坐标）；为空时与正文安全区共用右下角。
         *
         * 放风筝的小女孩这类「正文在上方、下方整片是插画」的风格，正文安全区停在线稿上方，
         * 出处则单独锚在卡面最底一行的右端，不再悬在线稿 / 风筝上方。
         */
        val sourceFrame: RectF? = null,
    )

    /**
     * 各风格的正文安全边界，防止文字遮挡人物/装饰。
     *
     * 这是「加风格要显式决定文字落点」的唯一入口：新形状要么落进默认分支，
     * 要么在这里补一个分支，不必回头改 render() 的主管线。
     */
    fun textBoxFor(scene: RenderScene): TextBox {
        val style = scene.style
        val densityScale = scene.densityScale
        val targetWidth = scene.targetWidth.toFloat()
        val targetHeight = scene.targetHeight.toFloat()
        val outerRect = scene.outerRect

        // 穷举 when 且不写 else：新增形状时编译器强制在这里给出文字安全区，
        // 不会静默落进通用布局、把正文压到人物或装饰上。
        return when (style.shape) {
            WidgetShape.SPLIT_CARD_HORIZONTAL -> {
                val paddingLeft = targetWidth * SPLIT_CARD_HORIZONTAL_RATIO + 12f * densityScale
                val paddingRight = targetWidth - 12f * densityScale
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                TextBox(paddingLeft, textWidth, 12f * densityScale, targetHeight - 24f * densityScale)
            }
            WidgetShape.SPLIT_CARD -> {
                val paddingLeft = 16f * densityScale
                val paddingRight = targetWidth - 16f * densityScale
                val cardTop = targetHeight * SPLIT_CARD_RATIO + 12f * densityScale
                TextBox(paddingLeft, paddingRight - paddingLeft, cardTop, targetHeight - cardTop - 12f * densityScale)
            }
            WidgetShape.BLUE_NOTE -> {
                // 蓝色便签：顶部让出 NOTE，底部让出米白签条（右上信息钮已删除）
                val footerH = targetHeight * (76f / 363f)
                val headerH = targetHeight * (76f / 363f) * 0.85f
                val lateral = targetWidth * 0.08f
                val paddingLeft = lateral
                val paddingRight = targetWidth - lateral
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                val cardTop = headerH
                TextBox(paddingLeft, textWidth, cardTop, targetHeight - cardTop - footerH - 8f * densityScale)
            }
            WidgetShape.COLOR_NOTE -> {
                // 彩色便签：正文落在左上「#1」角标下方的留白区（与卡面/角标共用
                // ColorNoteRenderer 的几何）。下沿之外只有纯色卡面，行数余量放到 4dp。
                val rect = ColorNoteRenderer.textRect(outerRect)
                TextBox(
                    rect.left,
                    rect.width(),
                    rect.top,
                    rect.height(),
                    ColorNoteRenderer.TEXT_BOTTOM_PADDING_DP,
                )
            }
            WidgetShape.FU_CARD -> {
                // 福：正文落在红色福块右侧的白色留白区（与 FuCardRenderer 共用几何）。
                val rect = FuCardRenderer.textRect(outerRect)
                TextBox(
                    rect.left,
                    rect.width(),
                    rect.top,
                    rect.height(),
                    FuCardRenderer.TEXT_BOTTOM_PADDING_DP,
                )
            }
            WidgetShape.DINGDING -> {
                // 钉一下：正文落在浅灰内卡面里、避开左上角图钉（与 DingdingRenderer 共用几何）。
                val rect = DingdingRenderer.textRect(outerRect)
                TextBox(
                    rect.left,
                    rect.width(),
                    rect.top,
                    rect.height(),
                    DingdingRenderer.TEXT_BOTTOM_PADDING_DP,
                )
            }
            WidgetShape.NOTE -> {
                // 便签：正文落在上下两排图标之间的卡面留白（与 NoteRenderer 共用几何）。
                val rect = NoteRenderer.textRect(outerRect)
                TextBox(
                    rect.left,
                    rect.width(),
                    rect.top,
                    rect.height(),
                    NoteRenderer.TEXT_BOTTOM_PADDING_DP,
                )
            }
            WidgetShape.FLOWER -> {
                // 花：正文落在花形下方、卡片内部的留白区（与 FlowerRenderer 共用几何）。
                // 下沿之外只有纯色卡面，行数余量放到 4dp。
                val rect = FlowerRenderer.textRect(outerRect)
                TextBox(
                    rect.left,
                    rect.width(),
                    rect.top,
                    rect.height(),
                    FlowerRenderer.TEXT_BOTTOM_PADDING_DP,
                )
            }
            WidgetShape.CREAM_CLOCK -> {
                // 奶油闹钟：正文落在左侧闹钟右边的留白区（与 ClockRenderer 共用几何）。
                // 太阳/云/花枝已去除，障碍列表为空，各行可用满宽。
                val rect = ClockRenderer.textRect(outerRect)
                TextBox(
                    rect.left,
                    rect.width(),
                    rect.top,
                    rect.height(),
                    ClockRenderer.TEXT_BOTTOM_PADDING_DP,
                    obstacles = ClockRenderer.obstacleRects(outerRect),
                )
            }
            WidgetShape.FLOATING_RIGHT_ANGLE -> {
                // 悬浮直角：正文落在白色悬浮卡内部（与白卡/投影共用几何）。
                // 下沿之外只有白卡本身，行数余量放到 4dp。
                val rect = FloatingRightAngleRenderer.textRect(outerRect)
                TextBox(
                    rect.left,
                    rect.width(),
                    rect.top,
                    rect.height(),
                    FloatingRightAngleRenderer.TEXT_BOTTOM_PADDING_DP,
                )
            }
            WidgetShape.POST -> {
                // 帖文：正文落在头像栏以下、底部动作栏以上的整片卡面留白（与卡面/图标
                // 共用 PostRenderer 的几何）。下沿之外只有卡面本身，行数余量放到 4dp。
                val rect = PostRenderer.textRect(outerRect)
                TextBox(
                    rect.left,
                    rect.width(),
                    rect.top,
                    rect.height(),
                    PostRenderer.TEXT_BOTTOM_PADDING_DP,
                )
            }
            WidgetShape.TEAR_PHOTO -> {
                // 撕边照片卡：正文落在撕纸线以下的纸面（与照片路径/纤维线共用
                // TearPhotoRenderer 的几何）。下沿之外就是纸面本身，行数余量放宽到 4dp。
                val rect = TearPhotoRenderer.textRect(outerRect)
                TextBox(
                    rect.left,
                    rect.width(),
                    rect.top,
                    rect.height(),
                    TearPhotoRenderer.TEXT_BOTTOM_PADDING_DP,
                )
            }
            WidgetShape.CLASSROOM_BLACKBOARD -> {
                // 教室黑板：文字写在绿色板面上，四周避开木框，底部让出粉笔槽
                val lateral = targetWidth * 0.09f
                val paddingLeft = lateral
                val paddingRight = targetWidth - lateral
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                TextBox(paddingLeft, textWidth, targetHeight * 0.12f, targetHeight * 0.70f)
            }
            WidgetShape.BOOKSHELF -> {
                // 书架：正文落在底部米色摘录面板内。书籍区高度固定，面板吃掉组件多出来的高度，
                // 因此组件变高时只有文本区域变大（面板与正文区域用同一个面板矩形，保证文字不越界）
                val panel = bookshelfPanelRect(outerRect, densityScale)
                val textPadX = SHELF_PANEL_TEXT_PAD_X_DP * densityScale
                val textPadY = SHELF_PANEL_TEXT_PAD_Y_DP * densityScale
                val paddingLeft = panel.left + textPadX
                val paddingRight = panel.right - textPadX
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                val cardTop = panel.top + textPadY
                TextBox(paddingLeft, textWidth, cardTop, (panel.bottom - textPadY - cardTop).coerceAtLeast(1f))
            }
            WidgetShape.SPRING_DOG -> {
                // 春天与小狗：正文落在白色面板中央，避开顶部小狗、花枝与右下角小人。
                // 白面板实测为 x 10.6%~92.0% / y 18.0%~88.1%；
                // 左侧毛绒树伸进面板约 20%，因此正文从 20% 起。
                // 右下角小人占 x 82%~91% / y 63%~89%：正文与出处在底行遇到小人时
                // 退到小人左侧；正文区下沿放到白面板底部（87.5%），出处不再悬在
                // 小人上方占用正文行。
                val paddingLeft = targetWidth * 0.20f
                val paddingRight = targetWidth * 0.90f
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                val topFrac = 0.27f
                val bottomFrac = 0.875f
                val littlePerson = RectF(
                    targetWidth * 0.82f, targetHeight * 0.63f,
                    targetWidth * 0.92f, targetHeight * 0.90f,
                )
                TextBox(
                    paddingLeft,
                    textWidth,
                    targetHeight * topFrac,
                    targetHeight * (bottomFrac - topFrac),
                    obstacles = listOf(littlePerson),
                )
            }
            WidgetShape.PET_PARK -> {
                // 萌宠乐园（2026-12-19 修正）：正文落在毛毡框内的奶油面板里，不再压到底部花边。
                // 方版 1536² 面板 y 约 34.6%~79.6%，右下毛绒小人占 x 78.5%~94% / y 67%~81%；
                // 宽版 2080×1184 面板 y 约 33.8%~92%，右下同样有毛绒小人（x 82.5%~97% / y 70%~90%）。
                // 正文与出处纵向压到小人时退到其左侧，出处留在面板最底一行。
                val useSquare = scene.useSquareAsset
                val paddingLeft = targetWidth * 0.08f
                val paddingRight = targetWidth * 0.92f
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                val topFrac = 0.38f
                val bottomFrac = if (useSquare) 0.78f else 0.89f
                val obstacles = if (useSquare) {
                    listOf(RectF(
                        targetWidth * 0.785f, targetHeight * 0.67f,
                        targetWidth * 0.94f, targetHeight * 0.81f,
                    ))
                } else {
                    listOf(RectF(
                        targetWidth * 0.825f, targetHeight * 0.70f,
                        targetWidth * 0.97f, targetHeight * 0.90f,
                    ))
                }
                TextBox(
                    paddingLeft,
                    textWidth,
                    targetHeight * topFrac,
                    targetHeight * (bottomFrac - topFrac),
                    obstacles = obstacles,
                )
            }
            WidgetShape.BLUE_WHALE -> {
                // 蓝色鲸鱼：素材 2048×1024，右下角鲸鱼占 x 83.5%~97% / y 66.5%~95%；
                // 正文安全区覆盖卡面留白（x 8%~92% / y 18%~93%），把鲸鱼登记为障碍块：
                // 只有纵向压到鲸鱼的行和出处退到鲸鱼左侧，出处留在卡面最底一行，
                // 不再悬在鲸鱼上方多占一行正文。
                val paddingLeft = targetWidth * 0.08f
                val paddingRight = targetWidth * 0.92f
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                val topFrac = 0.18f
                val bottomFrac = 0.93f
                val whale = RectF(
                    targetWidth * 0.835f, targetHeight * 0.665f,
                    targetWidth * 0.97f, targetHeight * 0.95f,
                )
                TextBox(
                    paddingLeft,
                    textWidth,
                    targetHeight * topFrac,
                    targetHeight * (bottomFrac - topFrac),
                    obstacles = listOf(whale),
                )
            }
            WidgetShape.SPEED -> {
                // 极速 / 极速机车：透明外圈已在入库时裁掉，仪表框会铺满整卡。
                // 文字落在两张素材共同的中央面板内：左侧避开碳纤维/赛车边框，
                // 右侧避开极速里的车手；纵向从奖杯/摩托车下方落到下边框上方。
                // 素材按 STRETCH 铺满，因此比例与组件尺寸无关。
                val paddingLeft = targetWidth * 0.08f
                val paddingRight = targetWidth * 0.85f
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                TextBox(paddingLeft, textWidth, targetHeight * 0.29f, targetHeight * 0.59f)
            }
            WidgetShape.NEWSPAPER -> {
                // 拟真报纸风：素材 2048×1024，四周排版文字围成一圈、纸外透明。
                // 2026-12-19 换素材后左上角铅笔已移除，纸面四周透明边与文字环内沿实测：
                // 纸面 alpha 包围盒 x 2.9%~97.1% / y 6.4%~93.8%；
                // 文字环内沿 x 5.5%~95.2% / y 13.7%~90.3%。
                // 正文落在环内净空，并相对环内沿左右、上下各留约 3% / 2.3% 呼吸位
                // （框中心 50.35% / 52% 与净空中心一致，不再为已移除的铅笔偏左留空）。
                val paddingLeft = targetWidth * 0.085f
                val paddingRight = targetWidth * 0.922f
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                TextBox(paddingLeft, textWidth, targetHeight * 0.16f, targetHeight * 0.72f)
            }
            WidgetShape.DIALOGUE -> {
                // 对话：素材 2048×1024（入库已裁掉四周透明画布，并按 2048×1024 标准横版画布补足）。
                // 气泡内胆实测 x 6.9%~92.8% / y 14.2%~73.9%；正文从内胆里再收一圈，
                // 左下角的尾巴与手绘阴影不参与排版。
                val paddingLeft = targetWidth * 0.095f
                val paddingRight = targetWidth * 0.905f
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                TextBox(paddingLeft, textWidth, targetHeight * 0.155f, targetHeight * 0.57f)
            }
            WidgetShape.KITE_GIRL -> {
                // 放风筝的小女孩：素材 2048×2048（`放风筝的小女孩.svg` 250×250 原样放大）。
                // 小女孩与风筝的线稿只占左下角（实测 x 39.5%~64.3% / y 64.2%~98.4%，
                // 风筝与线在最上一段），画面上半 60% 是整片深灰留白，正文就落在这里。
                // 四周各留 10%、底部停在 56%（线稿最高点之上 8%），保证一个字都不压到画。
                // 出处单独锚在卡面最底一行右端（y 80%~93.5%），位于风筝下方、小女孩右侧，
                // 既不在装饰上方，也不与线稿相交。
                val paddingLeft = targetWidth * 0.10f
                val paddingRight = targetWidth * 0.90f
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                TextBox(
                    paddingLeft,
                    textWidth,
                    targetHeight * 0.08f,
                    targetHeight * 0.48f,
                    2f,
                    sourceFrame = RectF(
                        targetWidth * 0.10f,
                        targetHeight * 0.80f,
                        targetWidth * 0.90f,
                        targetHeight * 0.935f,
                    ),
                )
            }
            WidgetShape.CARD_NO5 -> {
                // 5 号卡片：素材 2048×1024（`5 号卡片.svg` 250×125 原样栅格化）。
                // 整幅是蓝调插画：上半是整片浅蓝天空，仰躺读书的两人与草地从 y≈64% 才开始
                // （实测人物与草地最上沿 y 64.2%）。正文落在天空留白里：左右各留 8%、
                // 上沿 8%、下沿停在 56%（插画最高点之上 7% 以上），不压到人物与草地。
                // 素材按 STRETCH 铺满，因此比例与组件尺寸无关。
                val paddingLeft = targetWidth * 0.08f
                val paddingRight = targetWidth * 0.92f
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                TextBox(paddingLeft, textWidth, targetHeight * 0.08f, targetHeight * 0.48f, 2f)
            }
            WidgetShape.HELLO_PENGUIN -> {
                // 你好企鹅：素材 2048×2048（入库已裁掉透明外圈并补方）。
                // 木框内奶油色板面实测 x 6.0%~93.8% / y 33.4%~96.0%；木框横梁、
                // 四角螺丝与顶部角色都不参与排版。正文在板面内再收一圈：
                // 左右各留 8.5%，上沿从 37% 起（让开木框与横梁投影）、下沿停在 92%
                // （让开底框与四角螺丝）。素材按 STRETCH 铺满，因此比例与组件尺寸无关。
                val paddingLeft = targetWidth * 0.085f
                val paddingRight = targetWidth * 0.915f
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                TextBox(paddingLeft, textWidth, targetHeight * 0.37f, targetHeight * 0.55f, 2f)
            }
            WidgetShape.PICTURE_WORLD -> {
                // 画中世界：正文落在图片容器下方的文本容器里（与图片容器共用
                // PictureWorldRenderer 的几何，绘制与排版不会各写一遍）。
                // 文本容器与卡面同色、屏幕上不可见，正文直接排到设计稿文本板的边缘
                // （x 4%~96.4% / y 74%~97.2%）；下沿之外没有任何装饰，行数预算的
                // 底部余量也从默认 8dp 放宽到 2dp，否则 4×4 的 3 行预算会被白扣掉。
                val rect = PictureWorldRenderer.textRect(outerRect)
                TextBox(
                    rect.left,
                    rect.width(),
                    rect.top,
                    rect.height(),
                    PictureWorldRenderer.TEXT_BOTTOM_PADDING_DP,
                )
            }
            WidgetShape.CARD_NO3 -> {
                // 3 号卡片：正文落在图片容器以下的整片卡面（与容器共用 CardNo3Renderer 的几何）。
                // 这块区域之外没有任何装饰，底部余量同理放宽到 4dp。
                val rect = CardNo3Renderer.textRect(outerRect)
                TextBox(
                    rect.left,
                    rect.width(),
                    rect.top,
                    rect.height(),
                    CardNo3Renderer.TEXT_BOTTOM_PADDING_DP,
                )
            }
            WidgetShape.SUNSET_POSTCARD -> {
                // 落霞与孤鹜齐飞：正文落在照片容器以下的整片灰色卡面（与容器共用
                // SunsetPostcardRenderer 的几何）。下沿之外只有纯色卡面，底部余量放宽到 4dp。
                val rect = SunsetPostcardRenderer.textRect(outerRect)
                TextBox(
                    rect.left,
                    rect.width(),
                    rect.top,
                    rect.height(),
                    SunsetPostcardRenderer.TEXT_BOTTOM_PADDING_DP,
                )
            }
            WidgetShape.CARD_NO2 -> {
                // 2 号卡片：正文落在左侧图片容器右侧的整片卡面（与容器共用 CardNo2Renderer 的几何）。
                // 右下角圆形星标登记为障碍块：正文与出处压到星标时退到星标左侧，
                // 出处留在卡面最底一行而不是躲到星标上方。
                val rect = CardNo2Renderer.textRect(outerRect)
                TextBox(
                    rect.left,
                    rect.width(),
                    rect.top,
                    rect.height(),
                    CardNo2Renderer.TEXT_BOTTOM_PADDING_DP,
                    obstacles = listOf(CardNo2Renderer.badgeRect(outerRect)),
                )
            }
            WidgetShape.CHINESE_RURAL_DOG,
            WidgetShape.PANDA_BABY,
            WidgetShape.BIG_EYE_CAT,
            WidgetShape.LITTLE_KITTEN,
            WidgetShape.NIGHT_ELF -> {
                // 透明花框共用 PetFrameRenderer 的窗口几何；素材按 STRETCH 铺满，
                // 因此 4×2、4×4 与桌面上的其他比例都能保持正文与外框的相对位置一致。
                val rect = PetFrameRenderer.textRect(style.shape, outerRect)
                TextBox(
                    rect.left,
                    rect.width(),
                    rect.top,
                    rect.height(),
                    obstacles = PetFrameRenderer.obstacleRects(style.shape, outerRect),
                )
            }
            WidgetShape.WEATHER_BOX -> {
                // 天气盒子：正文落在腔体下方的白色留白区。留白区从腔体下沿切起，
                // 因此组件变高时多出来的高度全给正文，腔体本身不会被拉长变形
                val cavity = weatherBoxCavityRect(outerRect, densityScale)
                val textPadX = WEATHER_BOX_TEXT_PAD_X_DP * densityScale
                val textPadY = WEATHER_BOX_TEXT_PAD_Y_DP * densityScale
                val paddingLeft = outerRect.left + textPadX
                val paddingRight = outerRect.right - textPadX
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                val cardTop = cavity.bottom + textPadY
                TextBox(paddingLeft, textWidth, cardTop, (outerRect.bottom - textPadY - cardTop).coerceAtLeast(1f))
            }
            WidgetShape.WINTER_PALACE,
            WidgetShape.DEEP_SEA -> {
                // 画框卡片：正文落在相框下方的整幅留白带（与绘制层同一套布局）。
                // 右下角梅枝 / 鲸影只约束出处：出处停在装饰墨迹左侧、留在留白带最底一行；
                // 正文仍按原设计压在极淡的虚影上，不因出处让位而整体缩窄。
                val spec = FramedCardRenderer.specFor(style.shape)
                val layout = FramedCardRenderer.framedCardRects(outerRect, densityScale, spec)
                val paddingLeft = layout.textRect.left
                val paddingRight = layout.textRect.right
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                val cardTop = layout.textRect.top
                val accentInk = FramedCardRenderer.accentInkRect(layout, spec)
                TextBox(
                    paddingLeft,
                    textWidth,
                    cardTop,
                    (layout.textRect.bottom - layout.textRect.top).coerceAtLeast(1f),
                    sourceObstacles = listOf(accentInk),
                )
            }
            // 内容完全按 rectF / outerRect 布局的形状：默认文字安全区四周统一 5dp
            WidgetShape.RECTANGLE,
            WidgetShape.HANDBOOK_TAPE,
            WidgetShape.TORN_PAPER,
            WidgetShape.ELLIPSE -> {

            val padding = DEFAULT_TEXT_SAFE_PADDING_DP * densityScale
            val paddingLeft = padding
            val paddingRight = targetWidth - padding
            // 手账胶带：右下角粉色胶带压在卡面上（中心 W-24dp/H-16dp、70×18dp、旋转 18°），
            // 用它的旋转外接矩形当障碍块，出处与末行停在胶带左侧。
            val obstacles = if (style.shape == WidgetShape.HANDBOOK_TAPE) {
                listOf(RectF(
                    targetWidth - 60f * densityScale,
                    targetHeight - 35.5f * densityScale,
                    targetWidth,
                    targetHeight,
                ))
            } else {
                emptyList()
            }
            TextBox(
                paddingLeft,
                paddingRight - paddingLeft,
                padding,
                targetHeight - 2f * padding,
                obstacles = obstacles,
            )
            }
        }
    }

    /**
     * 5. 正文：构建 StaticLayout 处理折行与省略号，垂直居中落在安全区里。
     *
     * 新付费规则：预览任意风格、桌面默认免费、仅在"同步到桌面"时弹付费，渲染层不感知会员状态。
     */
    // Lint 的 InlinedApi 在此函数内是误报，逐条核实结论：
    //   LineBreaker.JUSTIFICATION_MODE_INTER_WORD 声明在 API 29，但它是
    //   static final int，编译期内联成字面量 1；真正调用的
    //   StaticLayout.Builder.setJustificationMode 自 API 26 起存在
    //   （已查 android-37 的 api-versions.xml：since="26"）。
    //   而 isJustify 自带 SDK_INT >= O(26) 守卫，26/27/28 上只会传入合法值 1。
    @Suppress("InlinedApi")
    fun drawContent(scene: RenderScene) {
        val canvas = scene.canvas
        val context = scene.context
        val style = scene.style
        val scale = scene.scale
        val densityScale = scene.densityScale

        val textPaint = createTextPaint(style, context, style.fontSizeSp * scale * FONT_SIZE_SCALE)

        // 两端对齐（JUSTIFY）依赖 StaticLayout 的 justification 能力（API 26+），
        // 低版本回退为左对齐；词间距拉伸只在折行行生效，末行保持正常排布（标准行为）
        val alignKey = style.textAlign.uppercase(Locale.ROOT)
        // Lint 会报 InlinedApi：JUSTIFICATION_MODE_INTER_WORD 声明在 API 29。
        // 已核实为误报——它是 static final int，编译期内联成字面量 1；
        // 真正的调用 setJustificationMode 自 API 26 起存在（api-versions.xml: since="26"），
        // 而这里的 SDK_INT >= O 守卫正好覆盖 26+。26/27/28 上传的是合法值 1，不会崩。
        val isJustify = alignKey == "JUSTIFY" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
        val textAlignment = when {
            alignKey == "LEFT" -> Layout.Alignment.ALIGN_NORMAL
            alignKey == "RIGHT" -> Layout.Alignment.ALIGN_OPPOSITE
            isJustify -> Layout.Alignment.ALIGN_NORMAL
            else -> Layout.Alignment.ALIGN_CENTER
        }

        val box = textBoxFor(scene)
        val textWidth = box.width
        val cardHeight = box.height
        val body = scene.quoteBody
        val source = scene.quoteSource

        // 出处：固定叠在正文安全区右下角（固定 16sp、72% 不透明度、单行省略）。
        // 底部最后一行不再整行让给出处：正文也可以排到这一行，但末行遇到出处时
        // 会收窄到出处左侧，保证出处始终留在右下角、不被正文挤掉。
        val hasSource = source.isNotBlank()
        // 没有出处时不创建第二支画笔：保持旧路径的分配与字体加载顺序完全不变
        val sourcePaint = if (hasSource) {
            createSourceTextPaint(scene)
        } else {
            null
        }
        val sourceGap = if (sourcePaint != null) SOURCE_SHARED_GAP_DP * densityScale else 0f
        // 出处固定 16sp：行高就是画笔的 fontSpacing。旧实现按 cardHeight 的 30% 截断，
        // 在扁小安全区（如天气盒子拖成 4×2）会把行高算小、出处底边被画到安全区外。
        val sourceHeight = sourcePaint?.fontSpacing?.coerceAtLeast(1f) ?: 0f
        val obstacleGap = OBSTACLE_TEXT_GAP_DP * densityScale
        val sourceFrame = box.sourceFrame ?: RectF(
            box.left,
            box.top,
            box.left + box.width,
            box.top + cardHeight,
        )
        // 出处默认贴安全区右下角；安全区内有右下装饰块（小羊 / 毛绒小人 / 鲸鱼 / 星标…）
        // 时退到装饰块左侧，绝不压在装饰上，也不为它另起一行悬在装饰上方。
        val sourceTop = sourceFrame.bottom - sourceHeight
        var sourceRight = sourceFrame.right
        var sourceLeft = sourceFrame.left
        val sourceCenterX = (sourceFrame.left + sourceFrame.right) / 2f
        for (obstacle in box.sourceObstacles) {
            val verticallyOverlaps = sourceTop < obstacle.bottom + obstacleGap &&
                sourceFrame.bottom > obstacle.top - obstacleGap
            if (!verticallyOverlaps) continue
            val obstacleIsOnRight = (obstacle.left + obstacle.right) / 2f >= sourceCenterX
            if (obstacleIsOnRight) {
                sourceRight = minOf(sourceRight, obstacle.left - obstacleGap)
            } else {
                // 左半侧障碍（大眼猫咪的沙发、小猫咪的橘猫）同样收窄左边界，
                // 否则长出处会压到插画上
                sourceLeft = maxOf(sourceLeft, obstacle.right + obstacleGap)
            }
        }
        sourceLeft = sourceLeft.coerceAtMost(sourceFrame.right - 1f)
        sourceRight = sourceRight.coerceAtLeast(sourceLeft + 1f)
        val sourceBoxWidth = (sourceRight - sourceLeft).coerceAtLeast(1f)
        val sourceLayout = if (sourcePaint != null) {
            buildSourceLayout(source, sourcePaint, sourceBoxWidth)
        } else {
            null
        }
        val sourceWidth = sourceLayout?.getLineWidth(0)?.coerceAtMost(sourceBoxWidth) ?: 0f
        val sourceRect = if (sourceLayout != null) {
            RectF(sourceRight - sourceWidth, sourceTop, sourceRight, sourceTop + sourceHeight)
        } else {
            null
        }

        // 构建 StaticLayout 处理文本自动折行。
        // 文本行数超过显示区域可容纳的行数时，超出部分用省略号代替，
        // 而不是被画布底部硬裁切；空间足够时始终完整显示全部文本。
        val lineHeight = textPaint.fontSpacing * style.lineSpacingMultiplier
        // 2026-12-19：正文通常可以使用整块正文区，底行与出处共享（只让出出处那段宽度）。
        // 但出处被右侧装饰挤到左边、以致它左侧连约 3 个字都排不下时（画框卡片的
        // 梅枝 / 鲸影、2 号卡片的星标），共享底行没有意义：正文改为排在出处行上方，
        // 避免出现 1~2 个字的碎片行，也避免正文画到出处上。
        val minShareWidth = textPaint.textSize * 3f
        val bodyReachesSourceBand = sourceRect != null &&
            box.top + cardHeight > sourceRect.top - sourceGap
        val canShareSourceRow = sourceRect == null ||
            !bodyReachesSourceBand ||
            (sourceRect.left - sourceGap - box.left) >= minShareWidth
        val contentHeight = if (canShareSourceRow) {
            cardHeight
        } else {
            (cardHeight - sourceHeight - sourceGap).coerceAtLeast(1f)
        }
        // 有出处时不再为出处预留底部余量：正文可以占用最底一行；
        // 出处占据的是同一行的右端，由下方碰撞检测让出横向位置。
        val bottomReserve = if (hasSource) 0f else box.bottomPaddingDp * densityScale
        val maxLines = if (lineHeight > 0f) {
            ((contentHeight - bottomReserve) / lineHeight).toInt().coerceAtLeast(1)
        } else {
            1
        }
        // 先按完整文本构建，用 lineCount 判断实际折行数是否超过显示区域可容纳行数。
        // 不能用显式换行符数量判断，否则无换行符的长文本永远不会触发省略号。
        //
        // 全风格统一关掉 includePad：开启时 StaticLayout 会在首行上方和末行下方
        // 各加一段字体自带留白（CJK 字体常见可达 0.6 倍字号以上），这段留白不在
        // fontSpacing 的行高里，却会被画进文本区——上下凭空多出一截空白，
        // 选「顶部对齐」也顶不上去，同时让 maxLines 按 fontSpacing 算出的行数排不下。
        // 关掉后行框、墨迹与行数预算回到同一把尺子，正文可以多吃一行。
        val includeFontPad = box.includeFontPad
        var flowLineCapacity = maxLines
        fun fittedLayout(width: Float): StaticLayout {
            flowLineCapacity = maxLines
            val unrestricted = buildBodyLayout(
                body = body,
                paint = textPaint,
                width = width,
                alignment = textAlignment,
                lineSpacingMultiplier = style.lineSpacingMultiplier,
                includeFontPad = includeFontPad,
                isJustify = isJustify,
                maxLines = null,
            )
            if (!hasSource) {
                // 无出处：保持旧版「超出可容纳行数才省略」的判定，长文渲染与历史版本逐像素一致
                return if (unrestricted.lineCount > maxLines) {
                    buildBodyLayout(
                        body = body,
                        paint = textPaint,
                        width = width,
                        alignment = textAlignment,
                        lineSpacingMultiplier = style.lineSpacingMultiplier,
                        includeFontPad = includeFontPad,
                        isJustify = isJustify,
                        maxLines = maxLines,
                    )
                } else {
                    unrestricted
                }
            }
            if (unrestricted.lineCount <= maxLines && unrestricted.height <= contentHeight) {
                return unrestricted
            }
            var limit = maxLines
            var limited = buildBodyLayout(
                body = body,
                paint = textPaint,
                width = width,
                alignment = textAlignment,
                lineSpacingMultiplier = style.lineSpacingMultiplier,
                includeFontPad = includeFontPad,
                isJustify = isJustify,
                maxLines = limit,
            )
            while (limit > 1 && limited.height > contentHeight) {
                limit--
                limited = buildBodyLayout(
                    body = body,
                    paint = textPaint,
                    width = width,
                    alignment = textAlignment,
                    lineSpacingMultiplier = style.lineSpacingMultiplier,
                    includeFontPad = includeFontPad,
                    isJustify = isJustify,
                    maxLines = limit,
                )
            }
            flowLineCapacity = limit
            return limited
        }
        var staticLayout = fittedLayout(textWidth)

        // 垂直落点：默认在**整块正文安全区**内垂直居中（底行可与出处共享，不再预扣一行）；
        // 用户在「垂直位置」选了顶部对齐时，从安全区最顶端 + 4dp 开始向下排。
        // 底部仍然受 maxLines/省略号保护，不会画出安全区。
        val topInset = 4f * densityScale
        fun textTopFor(layoutHeight: Float): Float =
            if (style.verticalAlign.equals("TOP", ignoreCase = true)) {
                box.top + topInset
            } else {
                (box.top + (contentHeight - layoutHeight) / 2f).coerceAtLeast(box.top + topInset)
            }
        var textTop = textTopFor(staticLayout.height.toFloat())

        // 普通短句仍走原 StaticLayout；一旦某一行会压到装饰块或出处，就逐行按
        // 可用宽度重排：只有与装饰块 / 出处纵向重叠的那一行才收窄，其余行继续
        // 用完整安全区宽度。旧实现遇到出处碰撞会把**整个 StaticLayout**收窄到
        // 出处左侧，导致每一行右侧都空出一大块。
        fun lineConflictsWithObstaclesOrSource(): Boolean {
            for (line in 0 until staticLayout.lineCount) {
                val lineTopAbs = textTop + staticLayout.getLineTop(line)
                val lineBottomAbs = textTop + staticLayout.getLineBottom(line)
                val lineLeftAbs = box.left + staticLayout.getLineLeft(line)
                val lineRightAbs = box.left + staticLayout.getLineRight(line)
                if (sourceRect != null &&
                    lineBottomAbs > sourceRect.top && lineTopAbs < sourceRect.bottom &&
                    lineRightAbs > sourceRect.left - sourceGap
                ) {
                    return true
                }
                for (obstacle in box.obstacles) {
                    if (lineBottomAbs <= obstacle.top || lineTopAbs >= obstacle.bottom) continue
                    val onRight =
                        (obstacle.left + obstacle.right) / 2f >= box.left + box.width / 2f
                    if (onRight && lineRightAbs > obstacle.left - obstacleGap) return true
                    if (!onRight && lineLeftAbs < obstacle.right + obstacleGap) return true
                }
            }
            return false
        }

        val useObstacleLineFlow = lineConflictsWithObstaclesOrSource()

        if (useObstacleLineFlow) {
            /** 某一行的可用横向区间：右半障碍收右边界，左半障碍（如沙发）推左边界 */
            fun slotHorizontalBounds(slotTop: Float, slotBottom: Float): Pair<Float, Float> {
                var left = box.left
                var right = box.left + box.width
                if (sourceRect != null &&
                    slotBottom > sourceRect.top && slotTop < sourceRect.bottom
                ) {
                    right = minOf(right, sourceRect.left - sourceGap)
                }
                for (obstacle in box.obstacles) {
                    if (slotBottom > obstacle.top && slotTop < obstacle.bottom) {
                        val onRight =
                            (obstacle.left + obstacle.right) / 2f >= box.left + box.width / 2f
                        if (onRight) {
                            right = minOf(right, obstacle.left - obstacleGap)
                        } else {
                            left = maxOf(left, obstacle.right + obstacleGap)
                        }
                    }
                }
                return left to right
            }

            // Triple<行文本, 行宽, 行左起点>；常规行左起点是 box.left，压到左侧障碍的行右缩
            fun flowBody(startY: Float): List<Triple<String, Float, Float>> {
                val lines = ArrayList<Triple<String, Float, Float>>()
                var cursor = 0
                var lastStart = 0
                var lastWidth = 0f
                var lastLeft = box.left
                fun ellipsize(text: String, width: Float): String =
                    android.text.TextUtils.ellipsize(
                        text, textPaint, width, android.text.TextUtils.TruncateAt.END,
                    ).toString()
                for (slot in 0 until flowLineCapacity) {
                    if (cursor >= body.length) break
                    val slotTop = startY + slot * lineHeight
                    val slotBottom = slotTop + lineHeight
                    val (slotLeft, slotRight) = slotHorizontalBounds(slotTop, slotBottom)
                    val rawWidth = slotRight - slotLeft
                    // 这一行被装饰 / 出处挤得连一个字都放不下（例如深海鲸歌的鲸影
                    // 几乎占满底行）：不再硬塞 1 个字，改为把省略号收在上一行末尾。
                    if (rawWidth < textPaint.textSize) {
                        if (lines.isNotEmpty()) {
                            lines[lines.size - 1] = Triple(
                                ellipsize(body.substring(lastStart), lastWidth),
                                lastWidth,
                                lastLeft,
                            )
                        }
                        return lines
                    }
                    val width = rawWidth
                    val rest = body.substring(cursor)
                    // 用不带 maxLines/省略号限制的排版探测这一行真正能放下的字符数
                    val probe = buildBodyLayout(
                        body = rest,
                        paint = textPaint,
                        width = width,
                        alignment = textAlignment,
                        lineSpacingMultiplier = style.lineSpacingMultiplier,
                        includeFontPad = includeFontPad,
                        isJustify = false,
                        maxLines = null,
                    )
                    val lineEnd = probe.getLineEnd(0).coerceAtLeast(1).coerceAtMost(rest.length)
                    if (lineEnd >= rest.length) {
                        lines += Triple(rest, width, slotLeft)
                        cursor = body.length
                        break
                    }
                    if (slot == flowLineCapacity - 1) {
                        lines += Triple(ellipsize(rest, width), width, slotLeft)
                        cursor = body.length
                        break
                    }
                    lastStart = cursor
                    lastWidth = width
                    lastLeft = slotLeft
                    lines += Triple(rest.substring(0, lineEnd), width, slotLeft)
                    cursor += lineEnd
                }
                return lines
            }

            val isTopAligned = style.verticalAlign.equals("TOP", ignoreCase = true)
            var startY = if (isTopAligned) box.top + topInset else textTop
            var flowed = flowBody(startY)
            if (!isTopAligned) {
                // 重新按实际行数居中；区域宽度依赖纵向位置，最多收敛几轮
                for (round in 0 until 4) {
                    val nextStart = (box.top + (contentHeight - flowed.size * lineHeight) / 2f)
                        .coerceAtLeast(box.top + topInset)
                    val nextFlow = flowBody(nextStart)
                    startY = nextStart
                    val stable = nextFlow.size == flowed.size &&
                        nextFlow.map { it.first } == flowed.map { it.first }
                    flowed = nextFlow
                    if (stable) break
                }
            }
            val baselineOffset = if (staticLayout.lineCount > 0) {
                staticLayout.getLineBaseline(0).toFloat()
            } else {
                -textPaint.fontMetrics.ascent
            }
            val textBgPaint = buildTextBackgroundPaint(style)
            val fontMetrics = textPaint.fontMetrics
            val boxRight = box.left + box.width
            canvas.save()
            for ((index, flowedLine) in flowed.withIndex()) {
                val (text, width, left) = flowedLine
                if (text.isEmpty()) continue
                val baseline = startY + baselineOffset + index * lineHeight
                // 逐行避障时每行都是独立的单行布局，Android 的段末行不参与两端对齐，
                // 单行布局的唯一一行就是末行——必须自己把非末行拉伸到可用宽度。
                if (isJustify && index < flowed.lastIndex &&
                    !text.endsWith("\n") && text.isNotBlank()
                ) {
                    if (textBgPaint != null) {
                        drawLineBackground(
                            canvas, textBgPaint, left, left + width, baseline,
                            fontMetrics, densityScale, box.left, boxRight,
                        )
                    }
                    drawJustifiedLine(canvas, text, textPaint, left, baseline, width)
                    continue
                }
                val lineLayout = buildBodyLayout(
                    body = text,
                    paint = textPaint,
                    width = width,
                    alignment = textAlignment,
                    lineSpacingMultiplier = style.lineSpacingMultiplier,
                    includeFontPad = includeFontPad,
                    isJustify = isJustify,
                    maxLines = 1,
                )
                val lineTop = baseline - lineLayout.getLineBaseline(0)
                if (textBgPaint != null) {
                    drawLineBackground(
                        canvas, textBgPaint,
                        left + lineLayout.getLineLeft(0),
                        left + lineLayout.getLineRight(0),
                        baseline, fontMetrics, densityScale, box.left, boxRight,
                    )
                }
                canvas.save()
                canvas.translate(left, lineTop)
                lineLayout.draw(canvas)
                canvas.restore()
            }
            canvas.restore()
        } else {
            val textBgPaint = buildTextBackgroundPaint(style)
            if (textBgPaint != null) {
                val fontMetrics = textPaint.fontMetrics
                val boxRight = box.left + box.width
                for (line in 0 until staticLayout.lineCount) {
                    val lineLeft = staticLayout.getLineLeft(line)
                    val lineRight = staticLayout.getLineRight(line)
                    if (lineRight <= lineLeft) continue
                    drawLineBackground(
                        canvas, textBgPaint,
                        box.left + lineLeft,
                        box.left + lineRight,
                        textTop + staticLayout.getLineBaseline(line),
                        fontMetrics, densityScale, box.left, boxRight,
                    )
                }
            }
            canvas.save()
            canvas.translate(box.left, textTop)
            staticLayout.draw(canvas)
            canvas.restore()
        }

        if (sourceLayout != null) {
            drawSource(scene, sourceLeft, sourceTop, sourceLayout)
        }
    }

    /** 文字背景色（逐行底色）画笔；颜色全透明时返回 null，整条分支与旧版逐像素一致。 */
    private fun buildTextBackgroundPaint(style: WidgetStyle): Paint? =
        if (Color.alpha(style.textBackgroundColor) == 0) {
            null
        } else {
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = style.textBackgroundColor }
        }

    /**
     * 给一行正文垫一条底色色条。
     *
     * 横向按本行实际文字左右缘（居中 / 右对齐时不会拉成整行宽），左右各留 3dp 呼吸位并
     * 收在正文安全区左右界内；纵向用当前画笔的 ascent / descent 贴住字身高、上下各留 1dp，
     * 不用 StaticLayout 的行框（行框含额外行距，行距调大时底色会把字顶到色条上半部）。
     */
    private fun drawLineBackground(
        canvas: Canvas,
        paint: Paint,
        lineLeft: Float,
        lineRight: Float,
        baseline: Float,
        fontMetrics: Paint.FontMetrics,
        densityScale: Float,
        boundsLeft: Float,
        boundsRight: Float,
    ) {
        if (lineRight <= lineLeft) return
        val padX = 3f * densityScale
        val padY = 1f * densityScale
        val left = (lineLeft - padX).coerceAtLeast(boundsLeft)
        val right = (lineRight + padX).coerceAtMost(boundsRight)
        if (right <= left) return
        val top = baseline + fontMetrics.ascent - padY
        val bottom = baseline + fontMetrics.descent + padY
        val radius = minOf(4f * densityScale, (bottom - top) / 2f)
        canvas.drawRoundRect(left, top, right, bottom, radius, radius, paint)
    }

    /**
     * 把一行文字按 [targetWidth] 两端对齐画到画布上（逐行避障路径专用）。
     *
     * Android 的 `JUSTIFICATION_MODE_INTER_WORD` 不拉伸段落末行；逐行路径每行都是
     * `maxLines = 1` 的独立布局，唯一一行永远是末行，直接交给 StaticLayout 会让
     * JUSTIFY 静默退化成左对齐。这里对非末行自己分配剩余空间：有空白时把余量均分到
     * 空白间隙（拉丁按词、中文按空格分组），没有空白时（中文逐字）均分到字与字之间。
     */
    private fun drawJustifiedLine(
        canvas: android.graphics.Canvas,
        text: String,
        paint: TextPaint,
        left: Float,
        baseline: Float,
        targetWidth: Float,
    ) {
        val visible = text.trimEnd(' ', '\t', '\u3000', '\n', '\r')
        if (visible.isEmpty()) return
        val extra = targetWidth - paint.measureText(visible)
        if (extra <= 0f) {
            canvas.drawText(visible, left, baseline, paint)
            return
        }
        val tokens = ArrayList<String>()
        val isSpace = ArrayList<Boolean>()
        val word = StringBuilder()
        fun flushWord() {
            if (word.isNotEmpty()) {
                tokens += word.toString()
                isSpace += false
                word.setLength(0)
            }
        }
        var cursor = 0
        while (cursor < visible.length) {
            val ch = visible[cursor]
            when {
                ch.isWhitespace() -> {
                    flushWord()
                    while (cursor < visible.length && visible[cursor].isWhitespace()) cursor++
                    // 跳过行首空白；行内连续空白合并成一个可拉伸间隙
                    if (tokens.isNotEmpty()) {
                        tokens += " "
                        isSpace += true
                    }
                }
                ch.code < 128 -> {
                    word.append(ch)
                    cursor++
                }
                else -> {
                    // 中文与全角标点逐字可断
                    flushWord()
                    tokens += ch.toString()
                    isSpace += false
                    cursor++
                }
            }
        }
        flushWord()
        while (tokens.isNotEmpty() && isSpace.last()) {
            tokens.removeAt(tokens.lastIndex)
            isSpace.removeAt(isSpace.lastIndex)
        }
        if (tokens.isEmpty()) return
        val hasSpaces = isSpace.any { it }
        val gapCount = if (hasSpaces) {
            isSpace.count { it }
        } else {
            (tokens.size - 1).coerceAtLeast(0)
        }
        val extraPerGap = if (gapCount > 0) extra / gapCount else 0f
        var x = left
        for (index in tokens.indices) {
            if (!isSpace[index]) {
                canvas.drawText(tokens[index], x, baseline, paint)
                x += paint.measureText(tokens[index])
            }
            if (hasSpaces) {
                if (isSpace[index]) {
                    x += paint.measureText(" ") + extraPerGap
                }
            } else if (index < tokens.lastIndex) {
                x += extraPerGap
            }
        }
    }

    /** 正文的 StaticLayout 构建：保留对齐、行距、两端对齐与超行省略号的原规则 */
    private fun buildBodyLayout(
        body: String,
        paint: TextPaint,
        width: Float,
        alignment: Layout.Alignment,
        lineSpacingMultiplier: Float,
        includeFontPad: Boolean,
        isJustify: Boolean,
        maxLines: Int?,
    ): StaticLayout =
        StaticLayout.Builder.obtain(body, 0, body.length, paint, width.toInt().coerceAtLeast(1))
            .setAlignment(alignment)
            .setLineSpacing(0f, lineSpacingMultiplier)
            .setIncludePad(includeFontPad)
            .apply {
                if (maxLines != null) {
                    setMaxLines(maxLines)
                    setEllipsize(android.text.TextUtils.TruncateAt.END)
                }
                applyJustificationIfNeeded(isJustify)
            }
            .build()

    /**
     * API 26 才有的词间两端对齐。调用方 [isJustify] 已带 `SDK_INT >= O` 守卫，
     * 这里单独收成小函数并抑制 Lint 的跨函数误报（NewApi / InlinedApi）。
     */
    @SuppressLint("NewApi", "InlinedApi")
    private fun StaticLayout.Builder.applyJustificationIfNeeded(isJustify: Boolean): StaticLayout.Builder {
        if (isJustify) {
            setJustificationMode(android.graphics.text.LineBreaker.JUSTIFICATION_MODE_INTER_WORD)
        }
        return this
    }

    /** 出处的单行 StaticLayout：固定右下对齐、16sp 画笔、单行省略 */
    private fun buildSourceLayout(
        source: String,
        paint: android.text.TextPaint,
        width: Float,
    ): StaticLayout =
        StaticLayout.Builder
            .obtain(source, 0, source.length, paint, width.toInt().coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_OPPOSITE)
            .setLineSpacing(0f, 1f)
            .setIncludePad(false)
            .setMaxLines(1)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .build()

    /**
     * 出处：正文安全区底边的单行小字。
     *
     * 字号固定为 16sp；字体、斜体、字间距与阴影跟随正文设置，
     * 字间距压到 60%、整体 72% 不透明度，让作者/书名退到引文之后；
     * **对齐方式固定为右下角**，不随正文的左/中/右/两端对齐移动；
     * 超长单行省略；底行与正文共享，正文遇到出处时已在排版阶段让出右侧宽度。
     * 落点由 `sourceFrame` 的底边与右端给出（大多数风格即正文安全区底行）。
     */
    private fun drawSource(
        scene: RenderScene,
        left: Float,
        top: Float,
        layout: StaticLayout,
    ) {
        scene.canvas.save()
        scene.canvas.translate(left, top)
        layout.draw(scene.canvas)
        scene.canvas.restore()
    }

    /** 正文末行与出处共享底行时，两段文字之间保留的水平间距：6dp */
    internal const val SOURCE_SHARED_GAP_DP = 6f

    /** 正文 / 出处遇到右下装饰块时保留的间距：4dp */
    private const val OBSTACLE_TEXT_GAP_DP = 4f

    /** 出处的不透明度：比正文退后一档，但仍保持可读 */
    private const val SOURCE_ALPHA = 0.72f

    /**
     * 出处画笔：固定 16sp，字体族跟随正文，只收紧字间距并降低不透明度。
     *
     * 字号不再从正文画笔按比例推算，否则正文调大时出处也会跟着变成大字号，
     * 挤占正文排版空间，并让不同风格之间的出处视觉不一致。
     */
    internal fun createSourceTextPaint(scene: RenderScene): TextPaint =
        createTextPaint(
            style = scene.style,
            context = scene.context,
            textSizePx = SOURCE_FONT_SIZE_SP * scene.scale,
        ).apply {
            letterSpacing = scene.style.letterSpacing * 0.6f
            alpha = (SOURCE_ALPHA * 255f).roundToInt().coerceIn(0, 255)
        }

    /** 正文画笔：颜色、字体、粗细/斜体、字间距与阴影。 */
    internal fun createTextPaint(style: WidgetStyle, context: Context, textSizePx: Float): TextPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = style.fontColor
            textSize = textSizePx
            // 有更重字重文件（Bold / Medium）时直接取该字重面，避免再叠一层合成粗体；
            // 加载失败会回退到同一个 Regular 实例，此时仍需走合成粗体
            val regular = style.font.getTypeface(context)
            val boldFace = if (style.fontBold) style.font.getTypeface(context, bold = true) else regular
            val realBold = style.fontBold && boldFace !== regular
            typeface = when {
                // 真 Bold 字库 + 斜体：以 Bold 面为基底合成斜体。
                // 用 Regular 合成 BOLD_ITALIC / ITALIC 会把真 Bold 覆盖回普通字重。
                realBold && style.fontItalic ->
                    android.graphics.Typeface.create(boldFace, android.graphics.Typeface.ITALIC)
                realBold -> boldFace
                style.fontBold && style.fontItalic ->
                    android.graphics.Typeface.create(regular, android.graphics.Typeface.BOLD_ITALIC)
                style.fontBold ->
                    android.graphics.Typeface.create(regular, android.graphics.Typeface.BOLD)
                style.fontItalic ->
                    android.graphics.Typeface.create(regular, android.graphics.Typeface.ITALIC)
                else -> regular
            }

            // 字间距
            letterSpacing = style.letterSpacing

            // 阴影设置
            if (style.shadow.enabled) {
                setShadowLayer(
                    style.shadow.radius,
                    style.shadow.dx,
                    style.shadow.dy,
                    style.shadow.color
                )
            }
        }
}
