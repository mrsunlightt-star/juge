package com.juge.app.render

import android.graphics.Paint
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

    /**
     * 宽卡判据：组件宽高比超过它就算 4×2 那类横卡（4×2 约 2.27:1、4×4 为 1:1）。
     *
     * 与 [RenderScene] 判方版素材的阈值同源：整幅贴图类风格按 STRETCH 铺满后，
     * 横卡上纵向被压到 24%，按 4×4 设计的安全区往往连一行正文都放不下，
     * 需要在横卡上单独上探（见 MODERN_CITY / ROMANTIC 分支）。
     */
    const val WIDE_CARD_ASPECT = 1.4f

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
     *（`includePad`）。面板高度被素材画死、需要首行贴住上沿的形状把它关掉；
     * 其余形状保持开启，避免改变已经按这段留白校过的 TOP 落点。
     */
    class TextBox(
        val left: Float,
        val width: Float,
        val top: Float,
        val height: Float,
        val bottomPaddingDp: Float = LINE_BUDGET_BOTTOM_PADDING_DP,
        val includeFontPad: Boolean = true,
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
            WidgetShape.FEATHER_LETTER -> {
                // 羽毛信纸：文字落在信纸留白区（扩大区域，右侧多留避羽毛笔，顶部避开尖角）
                val verticalInset = targetHeight * 0.16f
                val leftLateral = targetWidth * 0.10f
                val rightLateral = targetWidth * 0.20f
                val paddingLeft = leftLateral
                val paddingRight = targetWidth - rightLateral
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                val cardTop = verticalInset // 顶部让出信封尖角
                TextBox(paddingLeft, textWidth, cardTop, targetHeight - cardTop - targetHeight * 0.14f)
            }
            WidgetShape.BLUE_NOTE -> {
                // 蓝色便签：顶部让出 NOTE + 信息钮，底部让出米白签条
                val footerH = targetHeight * (76f / 363f)
                val headerH = targetHeight * (76f / 363f) * 0.85f
                val lateral = targetWidth * 0.08f
                val paddingLeft = lateral
                val paddingRight = targetWidth - lateral
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                val cardTop = headerH
                TextBox(paddingLeft, textWidth, cardTop, targetHeight - cardTop - footerH - 8f * densityScale)
            }
            WidgetShape.BLUE_POSTCARD -> {
                // 蓝色便签明信片：正文落在签条上方整片白色留白里（与签条绘制共用
                // BluePostcardRenderer 的几何）。下沿之外就是签条，行数余量放到 4dp。
                val rect = BluePostcardRenderer.textRect(outerRect)
                TextBox(
                    rect.left,
                    rect.width(),
                    rect.top,
                    rect.height(),
                    BluePostcardRenderer.TEXT_BOTTOM_PADDING_DP,
                )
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
            WidgetShape.POPUP_REMINDER -> {
                // 弹窗提醒：正文落在标题栏以下的整片白面（与标题栏/圆点共用
                // PopupReminderRenderer 的几何）。栏下之外只有白卡面，行数余量放到 4dp。
                val rect = PopupReminderRenderer.textRect(outerRect)
                TextBox(
                    rect.left,
                    rect.width(),
                    rect.top,
                    rect.height(),
                    PopupReminderRenderer.TEXT_BOTTOM_PADDING_DP,
                )
            }
            WidgetShape.FLOATING_PHOTO -> {
                // 浮动：正文落在左侧三层相框右侧的粉色净空区（与卡面/相框共用
                // FloatingPhotoRenderer 的几何）。这块之外只有卡面本身，行数余量放到 4dp。
                val rect = FloatingPhotoRenderer.textRect(outerRect)
                TextBox(
                    rect.left,
                    rect.width(),
                    rect.top,
                    rect.height(),
                    FloatingPhotoRenderer.TEXT_BOTTOM_PADDING_DP,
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
            WidgetShape.DREAM_BOOK -> {
                // 梦想之书：正文落在白色书页中央，可以跨过装订线（书页就是一张摊开的纸）。
                // 几何与 DreamBookRenderer 共用一份，避免绘制和排版各写一遍比例。
                val rect = DreamBookRenderer.textRect(outerRect)
                TextBox(
                    rect.left,
                    rect.width(),
                    rect.top,
                    rect.height(),
                    DreamBookRenderer.TEXT_BOTTOM_PADDING_DP,
                )
            }
            WidgetShape.LIQUID_GLASS -> {
                // 液态玻璃：正文落在玻璃板内一圈，避开圆角、高光边与左上反光点。
                // 下沿之外只有玻璃自身的底沿内阴影，底部余量放宽到 4dp。
                // 这里只算几何；正文实际画在 LiquidGlassRenderer 的独立文字层上。
                val rect = LiquidGlassRenderer.textRect(outerRect)
                TextBox(
                    rect.left,
                    rect.width(),
                    rect.top,
                    rect.height(),
                    LiquidGlassRenderer.TEXT_BOTTOM_PADDING_DP,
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
            WidgetShape.NIUPI_SHOUZHANG -> {
                // 竹青撕纸 / 撕边牛皮手账：纸即主体，文字居中留白避开撕边与右下阴影
                val verticalInset = targetHeight * 0.11f
                val lateral = targetWidth * 0.11f
                val paddingLeft = lateral
                val paddingRight = targetWidth - lateral
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                val cardTop = verticalInset
                TextBox(paddingLeft, textWidth, cardTop, targetHeight - cardTop - verticalInset)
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
                // 书香书架：正文落在底部米色摘录面板内。书籍区高度固定，面板吃掉组件多出来的高度，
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
            WidgetShape.PLUSH_FOREST -> {
                // 毛绒森林：顶部毛绒小树/蘑菇与粉色花边不可压，正文落在奶油色毛绒面板内
                val paddingLeft = targetWidth * 0.115f
                val paddingRight = targetWidth * 0.885f
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                TextBox(paddingLeft, textWidth, targetHeight * 0.40f, targetHeight * 0.47f)
            }
            WidgetShape.SPRING_DOG -> {
                // 春天与小狗：正文落在白色面板中央，避开顶部小狗、花枝与右下角小人。
                // 白面板实测为 x 10.6%~92.0% / y 18.0%~88.1%；
                // 左侧毛绒树伸进面板约 20%，因此正文从 20% 起。
                val paddingLeft = targetWidth * 0.20f
                val paddingRight = targetWidth * 0.90f
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                TextBox(paddingLeft, textWidth, targetHeight * 0.27f, targetHeight * 0.55f)
            }
            WidgetShape.CUTE_FOUR_KIDS -> {
                // 可爱四小只：正文落在头像条**上方**的整幅留白区。
                // 头像条占设计稿 1824×912 的 y 689~840（75.5%~92%），这里留 3.5% 间隔；
                // 素材按 STRETCH 铺满，故比例与组件尺寸无关
                val paddingLeft = targetWidth * 0.08f
                val paddingRight = targetWidth * 0.92f
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                TextBox(paddingLeft, textWidth, targetHeight * 0.10f, targetHeight * 0.62f)
            }
            WidgetShape.PET_PARK -> {
                // 萌宠乐园：正文落在毛毡框内的奶油面板里。比例取自素材实测
                //（素材 2080×1184：面板内沿 x 77~1973 / y 404~1062），再各留一点余量不贴花边；
                // 素材按 STRETCH 铺满，故比例与组件尺寸无关
                val paddingLeft = targetWidth * 0.08f
                val paddingRight = targetWidth * 0.92f
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                TextBox(paddingLeft, textWidth, targetHeight * 0.38f, targetHeight * 0.49f)
            }
            WidgetShape.HURDLE_BOY -> {
                // 跨栏小子：正文落在素材自带的白色记分牌里。
                // 牌面实测（素材 1536×1536）：x 186~1356 / y 670~1405，
                // 文字区与牌边再留约 10dp（左右）/ 13dp（上下）余量，不贴牌边与内沿，
                // 牌角圆角也在此范围内。
                // 素材按 STRETCH 铺满，故比例与组件尺寸无关。
                val paddingLeft = targetWidth * 0.16f
                val paddingRight = targetWidth * 0.84f
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                TextBox(paddingLeft, textWidth, targetHeight * 0.49f, targetHeight * 0.37f)
            }
            WidgetShape.BLUE_WHALE -> {
                // 蓝色鲸鱼：素材 2048×1024，右下角鲸鱼占 x 80%~100% / y 72.7%~100%；
                // 正文落在 18%~70%，左右各留 8%，不压鲸鱼和描边
                val paddingLeft = targetWidth * 0.08f
                val paddingRight = targetWidth * 0.92f
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                TextBox(paddingLeft, textWidth, targetHeight * 0.18f, targetHeight * 0.52f)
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
            WidgetShape.TIMID_ONE -> {
                // 胆小者：文字落在素材中央的深色净空区，四周避开触须、
                // 上下铜色符号与右上眼睛。素材按 STRETCH 铺满，因此比例与组件尺寸无关。
                val paddingLeft = targetWidth * 0.11f
                val paddingRight = targetWidth * 0.89f
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                TextBox(paddingLeft, textWidth, targetHeight * 0.235f, targetHeight * 0.545f)
            }
            WidgetShape.RETRO_PAPER -> {
                // 复古纸张（2026-11-29 替换版素材）：牛皮纸 + 左上角「NOTE」字样 + 右下角钢笔。
                // 素材 2048×1024（裁到内容框后拉伸铺满，四周透明边已去掉）：
                // 「NOTE」占 x 4.6%~17.2% / y 8.0%~16.8%；
                // 钢笔实测只压右下角：x 67.3%~100%、y 72.0%~100%，且 y<84% 的那一段全在 x 88% 右侧。
                //
                // 2026-11-29 真机反馈「右侧一大片纸面没显示文字」——上一版右边界写死 62%，
                // 比钢笔的实际左沿（67.3%）还保守，右侧 26% 的纸面白空。现在改成：
                //   · 右边界放到 88%，正好落在钢笔 y<84% 区段的左沿（钢笔最左 x 67.3% 出现在 y 95%，
                //     那里已经在正文框下沿之外），正文框里一只钢笔像素都不压；
                //   · 下边界从 84% 收到 77%，给钢笔留出上沿净空，长文本走到这里也不会贴住笔尖；
                //   · 顶部仍让出 NOTE（下沿 16.8%），20% 起排。
                // 文字宽度上限仍由 StaticLayout 的换行决定：安全区变宽后一行能放更多字，
                // 不会出现「有空间但提前换行」。
                val paddingLeft = targetWidth * 0.07f
                val paddingRight = targetWidth * 0.88f
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                TextBox(paddingLeft, textWidth, targetHeight * 0.20f, targetHeight * 0.57f)
            }
            WidgetShape.NEWSPAPER -> {
                // 拟真报纸风：素材 2048×1024（裁到内容框后拉伸铺满）。
                // 报纸排版文字沿四周排成一圈：左环到 x 9.8%、右环从 x 97.1% 起、
                // 上环到 y 8.3%、下环从 y 95.7% 起；左上角铅笔占 x 0%~24.8% / y 0.2%~38.1%。
                // 正文落在环内那块干净纸面（x 19%~91% / y 15%~86%），
                // 顶部让开上环与铅笔、右侧让开右环。
                val paddingLeft = targetWidth * 0.19f
                val paddingRight = targetWidth * 0.91f
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                TextBox(paddingLeft, textWidth, targetHeight * 0.15f, targetHeight * 0.71f)
            }
            WidgetShape.YELLOWED_PAPER -> {
                // 泛黄旧纸：素材 2048×1024（设计稿 258×128 按 4×2 铺满，纸面外是一圈投影留白）。
                // 纸面占 x≈1.5%~98.5% / y 0~93.75%，纸面上没有装饰、只有纤维与斑驳。
                // 正文左右各收 7%（避开纸边与投影）、上下各收 11%，整片纸面都能排字。
                val paddingLeft = targetWidth * 0.07f
                val paddingRight = targetWidth * 0.93f
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                TextBox(paddingLeft, textWidth, targetHeight * 0.11f, targetHeight * 0.78f)
            }
            WidgetShape.MODERN_CITY -> {
                // 现代都市：素材 2048×2048（入库已裁掉四周透明画布并等比补方）。
                // 下半空白框实测 x 8.9%~89.8% / y 68.0%~93.1%，框线在 y 65.6% 与 93.1% 两条。
                // 正文从框线下方起、四周各收一圈避开细边框与四角排线。
                // 素材按 STRETCH 铺满，比例与组件尺寸无关。
                //
                // 宽卡（4×2）上整幅素材被纵向压到 24%，空白框只剩 122px，比一行 18sp 正文还矮，
                // 单行会被顶到框外压住下边框。本款是按 4×4 出的稿，宽卡属于非原生尺寸：
                // 此时把安全区上探到框线上方，保证整行仍然落在框内。
                val isWideCard = targetWidth / targetHeight >= WIDE_CARD_ASPECT
                val paddingLeft = targetWidth * 0.105f
                val paddingRight = targetWidth * 0.885f
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                if (isWideCard) {
                    TextBox(
                        left = paddingLeft,
                        width = textWidth,
                        top = targetHeight * 0.67f,
                        height = targetHeight * 0.255f,
                        bottomPaddingDp = 0f,
                        includeFontPad = false,
                    )
                } else {
                    TextBox(paddingLeft, textWidth, targetHeight * 0.685f, targetHeight * 0.235f, includeFontPad = false)
                }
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
            WidgetShape.ROMANTIC -> {
                // 情意绵绵：素材 2048×2048（入库已裁掉四周透明画布并等比补方）。
                // 下半米色纸面实测 x 8.1%~89.9% / y 70.9%~92.5%。
                // 正文向内收，避开撕纸边、金色卡框与底部暗角；纸面下沿没有额外装饰，
                // 底部余量从默认 8dp 收到 2dp，保证常见 22 字金句能排成两行而不是一行就省略。
                //
                // 宽卡（4×2）同理：纸面被压到 95px，比一行正文还矮，安全区上探到纸面上沿。
                val isWideCard = targetWidth / targetHeight >= WIDE_CARD_ASPECT
                val paddingLeft = targetWidth * 0.10f
                val paddingRight = targetWidth * 0.885f
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                if (isWideCard) {
                    TextBox(
                        left = paddingLeft,
                        width = textWidth,
                        top = targetHeight * 0.71f,
                        height = targetHeight * 0.23f,
                        bottomPaddingDp = 2f,
                        includeFontPad = false,
                    )
                } else {
                    TextBox(paddingLeft, textWidth, targetHeight * 0.725f, targetHeight * 0.19f, 2f, false)
                }
            }
            WidgetShape.DINO_DREAM -> {
                // 恐龙梦想：素材 2048×2048（`恐龙梦想.svg` 250×250 原样放大）。
                // 米色留言面板实测 x 3.6%~96.3% / y 3.6%~54.3%（设计稿 rect x 9 y 9 w 232 h 127，
                // 圆角 5）；面板下方 y 57.6%~98.6% 是趴睡的小恐龙与两团思考气泡（x 13.9%~87.9%），
                // 正文绝不能落到那一片。
                // 面板四周再让 3%（约 7.5dp/250），不贴面板圆角与粉底。
                // 素材按 STRETCH 铺满，因此比例与组件尺寸无关。
                //
                // 宽卡（4×2）上整幅素材纵向被压到 43%，面板只剩约 56dp（一行 17sp 正文约 25dp），
                // 所以把上边距收到 4%、高度放到 46%，保证面板里仍排得下一行。
                val isWideCard = targetWidth / targetHeight >= WIDE_CARD_ASPECT
                val paddingLeft = targetWidth * 0.066f
                val paddingRight = targetWidth * 0.934f
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                if (isWideCard) {
                    TextBox(paddingLeft, textWidth, targetHeight * 0.04f, targetHeight * 0.46f, 0f)
                } else {
                    TextBox(paddingLeft, textWidth, targetHeight * 0.07f, targetHeight * 0.44f, 2f)
                }
            }
            WidgetShape.KITE_GIRL -> {
                // 放风筝的小女孩：素材 2048×2048（`放风筝的小女孩.svg` 250×250 原样放大）。
                // 小女孩与风筝的线稿只占左下角（实测 x 39.5%~64.3% / y 64.2%~98.4%，
                // 风筝与线在最上一段），画面上半 60% 是整片深灰留白，正文就落在这里。
                // 四周各留 10%、底部停在 56%（线稿最高点之上 8%），保证一个字都不压到画。
                val paddingLeft = targetWidth * 0.10f
                val paddingRight = targetWidth * 0.90f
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
            WidgetShape.RULED_LETTER -> {
                // 信纸：正文落在纸面横线之间（几何与 RuledLetterRenderer 共用一份）。
                // 实际排版由 RuledLetterRenderer 接管，这里只给其他调用方一个等价的几何。
                val rect = RuledLetterRenderer.textRect(targetWidth, targetHeight)
                TextBox(rect.left, rect.width(), rect.top, rect.height(), 0f, includeFontPad = false)
            }
            WidgetShape.SEVEN_DAYS -> {
                // 7 天：素材 2048×2048（`7 天.svg` 245×245 按 8.36 倍栅格化）。
                // 绿色卡面实测 x 3.8%~98.2% / y 19.2%~98.7%；顶部一排 7 个表情徽章
                // 占到 y 18.8%，第 7 枚徽章还伸出卡面右缘。
                // 正文从徽章下方 3.5% 起（y 22%），左右各收 9%、下沿停在 93%
                // （让开卡面圆角与底部投影），保证一个字都不压到徽章或卡外透明区。
                // 素材按 STRETCH 铺满，因此比例与组件尺寸无关。
                val paddingLeft = targetWidth * 0.09f
                val paddingRight = targetWidth * 0.91f
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                TextBox(paddingLeft, textWidth, targetHeight * 0.22f, targetHeight * 0.71f, 2f)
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
            WidgetShape.SHARE_CARD -> {
                // 卡片分享：正文落在图片容器与底部数据栏之间（与图片容器共用
                // ShareCardRenderer 的几何）。正文区是一整块白卡、屏上不可见，
                // 所以正文直接排到安全区边缘，行数预算的底部余量也从默认 8dp 放宽到 2dp。
                val rect = ShareCardRenderer.textRect(outerRect)
                TextBox(
                    rect.left,
                    rect.width(),
                    rect.top,
                    rect.height(),
                    ShareCardRenderer.TEXT_BOTTOM_PADDING_DP,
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
            WidgetShape.CARD_NO2 -> {
                // 2 号卡片：正文落在左侧图片容器右侧、右下角星标上方（与容器共用 CardNo2Renderer 的几何）。
                // 这块区域之外没有装饰要避，底部余量同理放宽到 4dp。
                val rect = CardNo2Renderer.textRect(outerRect)
                TextBox(
                    rect.left,
                    rect.width(),
                    rect.top,
                    rect.height(),
                    CardNo2Renderer.TEXT_BOTTOM_PADDING_DP,
                )
            }
            WidgetShape.CARD_NO1 -> {
                // 1 号卡片：正文落在左侧红框图片容器右侧的白色留白区。
                // 这块区域之外没有装饰要避，底部余量同理放宽到 4dp。
                val rect = CardNo1Renderer.textRect(outerRect)
                TextBox(
                    rect.left,
                    rect.width(),
                    rect.top,
                    rect.height(),
                    CardNo1Renderer.TEXT_BOTTOM_PADDING_DP,
                )
            }
            WidgetShape.MAGAZINE_SPLIT -> {
                // 双栏杂志：正文落在两扇图片窗口下方的整块白卡（与窗口共用
                // MagazineSplitRenderer 的几何）。设计稿这块只有白底、没有任何装饰，
                // 所以正文直接排到安全区边缘，底部余量比默认 8dp 放宽到 4dp。
                val rect = MagazineSplitRenderer.textRect(outerRect)
                TextBox(
                    rect.left,
                    rect.width(),
                    rect.top,
                    rect.height(),
                    MagazineSplitRenderer.TEXT_BOTTOM_PADDING_DP,
                )
            }
            WidgetShape.SPRING_ARRIVAL,
            WidgetShape.Q_PIRATE_CREW,
            WidgetShape.CHINESE_RURAL_DOG,
            WidgetShape.PANDA_BABY,
            WidgetShape.BIG_EYE_CAT -> {
                // 透明花框共用 PetFrameRenderer 的窗口几何；素材按 STRETCH 铺满，
                // 因此 4×2、4×4 与桌面上的其他比例都能保持正文与外框的相对位置一致。
                val rect = PetFrameRenderer.textRect(style.shape, outerRect)
                TextBox(rect.left, rect.width(), rect.top, rect.height())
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
            WidgetShape.DEEP_SEA,
            WidgetShape.SUMMER_SEA,
            WidgetShape.SUMMER_LOTUS -> {
                // 画框卡片：正文落在相框下方的整幅留白带（与绘制层同一套布局）
                val spec = FramedCardRenderer.specFor(style.shape)
                val layout = FramedCardRenderer.framedCardRects(outerRect, densityScale, spec)
                val paddingLeft = layout.textRect.left
                val paddingRight = layout.textRect.right
                val textWidth = (paddingRight - paddingLeft).coerceAtLeast(100f)
                val cardTop = layout.textRect.top
                TextBox(paddingLeft, textWidth, cardTop, (layout.textRect.bottom - layout.textRect.top).coerceAtLeast(1f))
            }
            // 内容完全按 rectF / outerRect 布局的形状：通用内边距即可
            WidgetShape.RECTANGLE,
            WidgetShape.HANDBOOK_TAPE,
            WidgetShape.TORN_PAPER,
            WidgetShape.ELLIPSE -> {

            val paddingLeft = 16f * densityScale
            val paddingRight = targetWidth - 16f * densityScale
            // 卡片内缩后文字区域同步内缩，避免长文本越过卡片下沿
            val cardTop = scene.cardInset
            TextBox(paddingLeft, paddingRight - paddingLeft, cardTop, targetHeight - 2f * scene.cardInset)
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

        // 出处：正文安全区右下角单独让出一行小字（固定 16sp、72% 不透明度、单行省略）。
        // 没有出处时 sourceHeight = 0，布局与旧版逐像素一致。
        val hasSource = source.isNotBlank()
        // 没有出处时不创建第二支画笔：保持旧路径的分配与字体加载顺序完全不变
        val sourcePaint = if (hasSource) {
            createSourceTextPaint(scene)
        } else {
            null
        }
        val sourceGap = if (sourcePaint != null) SOURCE_GAP_DP * densityScale else 0f
        val sourceHeight = sourcePaint?.fontSpacing?.coerceAtMost(cardHeight * 0.30f)?.coerceAtLeast(1f) ?: 0f
        val contentHeight = (cardHeight - sourceHeight - sourceGap).coerceAtLeast(1f)

        // 构建 StaticLayout 处理文本自动折行。
        // 文本行数超过显示区域可容纳的行数时，超出部分用省略号代替，
        // 而不是被画布底部硬裁切；空间足够时始终完整显示全部文本。
        val lineHeight = textPaint.fontSpacing * style.lineSpacingMultiplier
        val maxLines = if (lineHeight > 0f) {
            ((contentHeight - box.bottomPaddingDp * densityScale) / lineHeight).toInt().coerceAtLeast(1)
        } else {
            1
        }
        // 先按完整文本构建，用 lineCount 判断实际折行数是否超过显示区域可容纳行数。
        // 不能用显式换行符数量判断，否则无换行符的长文本永远不会触发省略号。
        //
        // 现代都市 / 情意绵绵的窄面板关掉 includePad：它会在首行上方和末行下方
        // 各加一段字体自带留白（CJK 字体常见可达 0.6 倍字号），这段留白不在
        // fontSpacing 的行高里，却会被画进文本区——顶部凭空多出一行空白，
        // 选「顶部对齐」也顶不上去，同时让 maxLines 按 fontSpacing 算出的行数排不下。
        // 其余形状沿用旧行为，避免改变已经按字体留白校过的 TOP 落点。
        val includeFontPad = box.includeFontPad
        val fullLayout = StaticLayout.Builder.obtain(body, 0, body.length, textPaint, textWidth.toInt())
            .setAlignment(textAlignment)
            .setLineSpacing(0f, style.lineSpacingMultiplier)
            .setIncludePad(includeFontPad)
            .apply { if (isJustify) setJustificationMode(android.graphics.text.LineBreaker.JUSTIFICATION_MODE_INTER_WORD) }
            .build()
        val staticLayout = if (fullLayout.lineCount > maxLines) {
            StaticLayout.Builder.obtain(body, 0, body.length, textPaint, textWidth.toInt())
                .setAlignment(textAlignment)
                .setLineSpacing(0f, style.lineSpacingMultiplier)
                .setIncludePad(includeFontPad)
                .setMaxLines(maxLines)
                .setEllipsize(android.text.TextUtils.TruncateAt.END)
                .apply { if (isJustify) setJustificationMode(android.graphics.text.LineBreaker.JUSTIFICATION_MODE_INTER_WORD) }
                .build()
        } else {
            fullLayout
        }

        val totalContentHeight = staticLayout.height

        canvas.save()
        // 垂直落点：默认在**正文区**内垂直居中（有出处时，出处那一行已经从正文区扣掉）；
        // 用户在「垂直位置」选了顶部对齐时，从安全区最顶端 + 4dp 开始向下排。
        // 底部仍然受 maxLines/省略号保护，不会画出安全区。
        val topInset = 4f * densityScale
        val textTop = if (style.verticalAlign.equals("TOP", ignoreCase = true)) {
            box.top + topInset
        } else {
            (box.top + (contentHeight - totalContentHeight) / 2f).coerceAtLeast(box.top + topInset)
        }
        canvas.translate(box.left, textTop)
        staticLayout.draw(canvas)
        canvas.restore()

        if (sourcePaint != null) drawSource(scene, box, contentHeight, sourceGap, sourcePaint, source)
    }

    /**
     * 出处：正文安全区底边的单行小字。
     *
     * 字号固定为 16sp；字体、斜体、字间距与阴影跟随正文设置，
     * 字间距压到 60%、整体 72% 不透明度，让作者/书名退到引文之后；
     * **对齐方式固定为右下角**，不随正文的左/中/右/两端对齐移动；
     * 超长单行省略，不占用正文的折行预算。
     */
    private fun drawSource(
        scene: RenderScene,
        box: TextBox,
        contentHeight: Float,
        gap: Float,
        paint: android.text.TextPaint,
        source: String,
    ) {
        // 出处固定落在组件右下角，不跟随正文的左 / 中 / 右对齐
        val alignment = Layout.Alignment.ALIGN_OPPOSITE
        val layout = StaticLayout.Builder
            .obtain(source, 0, source.length, paint, box.width.toInt().coerceAtLeast(1))
            .setAlignment(alignment)
            .setLineSpacing(0f, 1f)
            .setIncludePad(false)
            .setMaxLines(1)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .build()
        val top = box.top + contentHeight + gap
        scene.canvas.save()
        scene.canvas.translate(box.left, top)
        layout.draw(scene.canvas)
        scene.canvas.restore()
    }

    /** 出处与正文之间留的呼吸：2dp，按渲染密度换算 */
    private const val SOURCE_GAP_DP = 2f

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

    /**
     * 正文画笔：颜色、字体、粗细/斜体、字间距与阴影。
     *
     * 抽出来给 [RuledLetterRenderer] 复用——信纸只换了字号与落点，字形设置必须与普通正文
     * 完全一致，否则「换风格后字体变粗/变斜」这类偏差会很难查。
     */
    internal fun createTextPaint(style: WidgetStyle, context: Context, textSizePx: Float): TextPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = style.fontColor
            textSize = textSizePx
            // 有真 Bold 字库时直接取 Bold 面，避免再叠一层合成粗体；
            // Bold 加载失败会回退到同一个 Regular 实例，此时仍需走合成粗体
            val regular = style.font.getTypeface(context)
            val boldFace = if (style.fontBold) style.font.getTypeface(context, bold = true) else regular
            val realBold = style.fontBold && boldFace !== regular
            typeface = boldFace

            val styleFlags = when {
                style.fontBold && style.fontItalic && !realBold -> android.graphics.Typeface.BOLD_ITALIC
                style.fontBold && !realBold -> android.graphics.Typeface.BOLD
                style.fontItalic -> android.graphics.Typeface.ITALIC
                else -> android.graphics.Typeface.NORMAL
            }
            if (styleFlags != android.graphics.Typeface.NORMAL) {
                typeface = android.graphics.Typeface.create(style.font.getTypeface(context), styleFlags)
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
