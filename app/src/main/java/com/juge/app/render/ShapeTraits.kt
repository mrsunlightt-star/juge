package com.juge.app.render

import androidx.compose.runtime.Immutable
import com.juge.app.data.WidgetShape

/**
 * 渲染管线里的「形状家族」。
 *
 * 管线只在家族粒度上分叉：新增一个风格时应该把它归入既有家族（或显式新增一个家族，
 * 并在这里、`WidgetRenderPipeline.drawFamilyChrome`、`CardTextRenderer.textBoxFor`
 * 三处各给出实现），而不是再往 render() 里插一个 `style.shape == X`。
 */
internal enum class ShapeFamily {
    /** 普通圆角矩形：形状完全由 rectF / outerRect 决定，装饰交给各自的绘制函数 */
    ROUND_RECT,

    /** 撕裂纸片：形状是从固定种子生成的撕边路径 */
    TORN_PAPER,

    /** 羽毛信纸：居中撕纸信纸，四周透出底色 */
    FEATHER_LETTER,

    /** 椭圆 */
    ELLIPSE,

    /** 手账胶带：正文画完后在左上 / 右下补两条胶带 */
    HANDBOOK_TAPE,

    /** 图文明信片（上下 / 左右分割）：一半铺图，另一半是代码绘制的文字区 */
    SPLIT_CARD,

    /** 萌宠花框：外框由素材提供，透明窗口可补代码绘制的正文承托层 */
    PET_FRAME,

    /** 蓝色便签：顶部 NOTE 区 + 底部米白签条 */
    BLUE_NOTE,

    /** 蓝色便签明信片：白卡 + 底部 #07A4FF 圆角签条与手写字 */
    BLUE_POSTCARD,

    /** 彩色便签：蓝紫圆角卡面 + 左上角矢量「#1」（卡面外侧留投影透明边） */
    COLOR_NOTE,

    /**
     * 液态玻璃：板身就是「半透明底色」本身（由管线按 backgroundColor/backgroundOpacity 铺），
     * 家族再叠镜面、反光点、底沿内阴影与高光边（[LiquidGlassRenderer.drawChrome]）；
     * 正文另走独立文字层，见 [LiquidGlassRenderer.drawTextLayer]。
     */
    GLASS,

    /** 梦想之书：橙色封套 + 奶油内衬 + 白色书页 + 居中装订线 */
    DREAM_BOOK,

    /** 书香书架：顶部书脊横板 + 底部米色摘录面板 */
    BOOKSHELF,


    /** 天气盒子：白盒挖内凹腔体，腔下留白放正文 */
    WEATHER_BOX,

    /** 画框卡片：卡纸 + 相框 + 角落点缀（比例见 `FramedCardRenderer` 的 spec 表） */
    FRAMED_CARD,

    /**
     * 卡面里嵌一块图片容器：画中世界（图片容器 + 图片下方文本板）与卡片分享
     * （图片容器 + 正文 + 底部数据栏）。几何各自在 `PictureWorldRenderer` /
     * `ShareCardRenderer` 里声明，绘制共用 `CardWindowRenderer`。
     */
    CARD_WINDOW,

    /** 弹窗提醒：白卡上沿一条绿色标题栏 + 三颗「红绿灯」圆点，栏下整片白面排正文 */
    POPUP_REMINDER,

    /** 帖文：白卡上一条「32×33 头像 + 更多菜单」顶部栏，底部一排点赞 / 评论 / 收藏 / 分享图标 */
    POST,

    /**
     * 浮动：粉色卡面 + 左侧三层白色半透明叠层相框，最内层是可替换照片。
     * 相框叠层与「投影只落在相框外沿」的画法与 [CARD_WINDOW] 的通用窗口不同，故单列。
     */
    FLOATING,

    /** 花：白色卡片 + 10% 黑投影 + 左上角多色花形矢量 */
    FLOWER,

    /** 悬浮直角：棕色底面 + 白色直角悬浮卡 + 卡外轻投影 */
    FLOATING_RIGHT_ANGLE,

    /** 福：白卡 + 左侧红色福块与黑色书法字形 + 右侧正文 */
    FU_CARD,

}

/**
 * 一个形状在渲染管线里的全部差异。
 *
 * 这几项原先散落在 render() 的 47 处 `style.shape == X` 里，其中不少名单被抄了三四遍
 * （「不画整卡投影 / 不铺整卡底色」写了两处，「外框圆角跟随用户设置」写了两处，
 * 「素材由家族自己摆放」写了四五处）。漏改一处就是「A 风格正常、B 风格错位」的隐性 bug。
 * 集中到一处后名单只有一份，新增形状必须显式回答这里每一个问题。
 */
/**
 * 一款风格在**设计稿里**声明过的卡片投影。
 *
 * 为什么要按款声明：管线原先只有一套「环境光式柔影」（10dp 模糊 / 下移 1.5dp / 14% 黑），
 * 那是给代码绘制的卡面拍的。整幅贴图 / 按设计稿复刻的风格，设计稿自带一套量出来的投影
 * （如卡片分享使用 `feOffset dy=2` + `feGaussianBlur stdDeviation=2` + 25% 黑），
 * 用通用柔影会明显比设计稿虚、也没有那圈 2dp 的偏移硬边。
 *
 * @param dxDp  水平偏移（设计稿 px → dp，画布按 250 卡面换算）
 * @param dyDp  垂直偏移
 * @param sigmaDp 高斯模糊的标准差（SVG 的 `stdDeviation`）
 * @param color  投影颜色（含 alpha）
 *
 * 内缩由 [insetDp] 从这四个值推出来：投影画在位图内部，卡片满幅时尾部会被硬切一刀。
 */
@Immutable
internal data class CardShadow(
    val dxDp: Float,
    val dyDp: Float,
    val sigmaDp: Float,
    val color: Int,
) {
    /**
     * 卡片四周要留出的透明边距：取「偏移 + 3σ」里较大的那个方向。
     *
     * 3σ 是高斯的实际可见边界（99.7%），再往外只剩看不出的尾巴；
     * 只留 2σ 会在卡片下沿看到一道淡淡的水平切边。
     */
    val insetDp: Float
        get() = maxOf(kotlin.math.abs(dxDp) + 3f * sigmaDp, dyDp + 3f * sigmaDp)

    /**
     * 换算成 Android 的 [android.graphics.Paint.setShadowLayer] 半径。
     *
     * Skia 的 BlurMaskFilter 内部做 `sigma = 0.57735 * radius`（SkBlurMask::ConvertRadiusToSigma），
     * 所以想让 Gauss 的标准差等于设计稿的 stdDeviation，半径得给 σ / 0.57735 ≈ 1.732σ。
     */
    fun blurRadiusDp(): Float = sigmaDp / 0.57735f
}

internal class ShapeTraits(
    val family: ShapeFamily,
    /**
     * 内容**能不能**整体内缩 4dp：只适用于内容完全按 rectF / outerRect 布局、内缩不会溢出的形状。
     *
     * 注意这是「能不能」，不是「要不要」——要不要由 `RenderScene.cardInset` 决定：
     * 只有轮廓外沿真有的东西要放（投影、材质边）时才内缩。
     */
    val insetCapable: Boolean,
    /**
     * 强制直角：忽略用户的圆角设置。整幅贴图类的角上压着的就是素材画的东西，
     * 裁圆角等于"作品被切角"（逐形状理由与实测数字见 `SQUARE_CORNER_SHAPES`）。
     */
    val forcesSquareCorners: Boolean,
    /** 整幅透明底：没有卡片外框，投影与底色只跟随各自的文本框 / 文字栏 */
    val transparentCard: Boolean,
    /** 不走「整卡铺背景图」：素材由家族自己的绘制逻辑摆放 */
    val drawsOwnBackground: Boolean,
    /**
     * 上半部分透明：上半的人物抠图以外要透出壁纸，所以不能画整卡投影
     * （跨栏小子的上半是少年 + 栏杆的不规则抠图）。
     */
    val transparentTop: Boolean,
    /**
     * 设计稿里量出来的卡片投影；null 表示跟随管线的通用柔影。
     *
     * 只在 `style.showCardShadow` 打开时才画（用户/预设仍可关掉投影）。
     */
    val cardShadow: CardShadow? = null,
) {
    /**
     * 外框圆角是否跟随用户的圆角设置。
     *
     * 撕纸 / 信纸 / 椭圆的「外框」只是给投影和底色用的一个方形兜底，不是可见的卡片边框，
     * 用户也看不到它的圆角，因此固定用默认圆角。
     */
    val followsUserCornerRadius: Boolean
        get() = family != ShapeFamily.TORN_PAPER &&
            family != ShapeFamily.FEATHER_LETTER &&
            family != ShapeFamily.ELLIPSE

    /** 填充与裁剪跟随撕边路径，而不是外框 */
    val fillsAlongTornPath: Boolean get() = family == ShapeFamily.TORN_PAPER

    /** 图文明信片：底色 / 背景图只铺「图片那一半」 */
    val isSplitCard: Boolean get() = family == ShapeFamily.SPLIT_CARD
}

/**
 * **可以**内缩的形状：这些形状的内容完全按 rectF / outerRect 布局，内缩不会溢出。
 *
 * 名单只管「**能不能**内缩」；「**要不要**内缩」由 `RenderScene.cardInset` 判：看轮廓外沿有没有
 * 东西要放（样式的投影 / 形状的外侧装饰）。两件事原先混在一份名单里，结果没有投影的样式
 * 也白留了 4dp 透明边——那圈边除了透出壁纸，还给 launcher 的白色占位底留了个出风口。
 */
private val INSET_CAPABLE_SHAPES = setOf(
    WidgetShape.RECTANGLE,
    WidgetShape.HANDBOOK_TAPE,
    WidgetShape.SPLIT_CARD,
    WidgetShape.SPLIT_CARD_HORIZONTAL,
    // 液态玻璃：板身与正文区都按 outerRect 的比例算，内缩不会溢出
    WidgetShape.LIQUID_GLASS,
    // 天气盒子：盒体与腔体都按 outerRect 布局，内缩安全
    WidgetShape.WEATHER_BOX,
    WidgetShape.SHARE_CARD,
    // 3 号卡片：卡面、图片容器与正文区全部按 outerRect 的比例算，内缩不会溢出。
    // 设计稿的投影挂在**图片容器**上（CardNo3Renderer.WINDOW_SHADOW），不由整卡投影腾边，
    // 因此预设不开 showCardShadow、实际内缩为 0；这里登记的是「能不能」。
    WidgetShape.CARD_NO3,
    // 2 号卡片：卡面、左侧图片容器、正文区与星标全部按 outerRect 的比例算，内缩不会溢出。
    // 同样把投影挂在图片容器上（CardNo2Renderer.WINDOW_SHADOW），整卡投影关闭。
    WidgetShape.CARD_NO2,
    // 1 号卡片：卡面、左侧图片容器与正文区全部按 outerRect 的比例算。
    WidgetShape.CARD_NO1,
    // 蓝色便签明信片：卡面、签条与正文区都按 outerRect 的比例算，内缩不会溢出
    WidgetShape.BLUE_POSTCARD,
    // 梦想之书：三层卡框都按 outerRect 的比例算，内缩不会溢出。
    // 设计稿的投影挂在封套外沿（由 DreamBookRenderer 自己画），不占整卡内缩。
    WidgetShape.DREAM_BOOK,
    // 撕边照片卡：照片路径、纸边与正文区全部按 outerRect 的比例算，内缩不会溢出。
    // 撕边阴影画在照片下沿、不占整卡内缩，因此预设不开 showCardShadow。
    WidgetShape.TEAR_PHOTO,
    // 弹窗提醒：卡面、标题栏与正文区全部按 outerRect 的比例算，内缩不会溢出
    WidgetShape.POPUP_REMINDER,
    // 浮动：卡面、三层相框与正文区全部按 outerRect 的比例算，内缩不会溢出。
    // 设计稿的投影挂在卡面与相框外沿（由 FloatingPhotoRenderer 自己画），不占整卡内缩。
    WidgetShape.FLOATING_PHOTO,
    // 帖文：卡面、头像、动作栏与正文区全部按 outerRect 的比例算，内缩不会溢出。
    // 设计稿的投影挂在卡面外沿（由 PostRenderer 自己画），不占整卡内缩。
    WidgetShape.POST,
    // 福：卡面、红色福块、书法字形与正文区全部按 outerRect 的比例算。
    // 设计稿投影挂在卡面与福块外沿，由 FuCardRenderer 自己画。
    WidgetShape.FU_CARD,
    // 7 天：卡面与徽章都烘在整幅 2048×2048 素材里，不画代码投影，内缩不会溢出错位。
    WidgetShape.SEVEN_DAYS,
)

/**
 * 强制 0 圆角的形状：渲染时**忽略**用户的圆角设置（见 [ShapeTraits.forcesSquareCorners]）。
 *
 * **① 为什么必须由渲染层决定**：靠"预设自己把圆角写成 0"兜不住——套用预设时圆角是**继承**来的
 * （`ui/adjust/StylePresetCard.kt` 里 `preset.copy(cornerRadiusDp = selectedStyle.cornerRadiusDp)`），
 * 用户还能把圆角调到 30dp。整幅贴图类的角上往往就是素材画的东西，裁一刀就是"作品缺了个角"。
 *
 * **② 圆角会切掉什么**（口径：预览位图 1125px 宽 = 4.5px/dp，数"画面上已有的不透明像素"落在圆角
 * 遮罩外的部分；斜杠后只数非卡面白的图案/笔画像素。4×4 只有 SPRING_DOG 另算——见它那一行，
 * CUTE_FOUR_KIDS 与 4×2 相同，其余 4×4 均为 0）：
 *  · SPRING_DOG     绿框四个角——**12dp 就会切到**：4×2 653/280px，4×4 273/34px；30dp 6473/4154px
 *  · PET_PARK       毛毡框下沿两角：12dp 0，30dp 1053/684px
 *  · PLUSH_FOREST   底部毛绒草地：12dp 0，30dp 780/775px
 *  · CUTE_FOUR_KIDS 白卡四角——切到的是**卡面**，不是头像（12dp 头像 0px、30dp 仅 10px）。
 *                   直角是这款的设计选择（整卡留白到边），别写成"保护头像条"
 *
 * **③ 别照 ② 的数字删条目**：上表是标准 4×2 / 4×4 预览下测的。用户在桌面上把组件**拖小**（占的格数
 * 变少）时，同一个圆角在卡片上占的比例更大、切得更多；再加上"从上一个风格继承来一个大圆角"
 * 这条路径，切到的东西都跟着变。删一条**不会让任何测试变红**（`ShapeCornerAdjustTest`
 * 只核对"强制直角 ⇒ 圆角步进器禁用"），而桌面上的老组件会当场多一刀。
 */
private val SQUARE_CORNER_SHAPES = setOf(
    WidgetShape.PLUSH_FOREST,
    WidgetShape.SPRING_DOG,
    WidgetShape.PET_PARK,
    WidgetShape.CUTE_FOUR_KIDS,
    // 蓝色鲸鱼：浅灰卡面与 #4998CD 描边本身的圆角都在素材里，管线再裁圆角会切到描边
    WidgetShape.BLUE_WHALE,
    // 方版萌宠花框：外框四角都有角色、花枝或船饰，裁圆角会直接切掉素材
    WidgetShape.SPRING_ARRIVAL,
    WidgetShape.Q_PIRATE_CREW,
    // 中华田园犬 / 熊猫宝宝：边框和角色都贴到素材边缘，圆角会切掉骨头、爪印与竹节
    WidgetShape.CHINESE_RURAL_DOG,
    WidgetShape.PANDA_BABY,
    // 极速：赛车仪表框四角都在素材里，圆角会切掉碳纤维边框
    WidgetShape.SPEED,
    // 大眼猫咪：毛绒框、爱心气球、沙发与猫咪都贴着素材边缘，圆角会切掉装饰
    WidgetShape.BIG_EYE_CAT,
    // 胆小者：触须、眼睛与铜色符号都贴着素材四角，圆角会切掉画面
    WidgetShape.TIMID_ONE,
    // 复古纸张：纸边本身就是不规则的自然纸边，裁圆角等于把纸角切平、
    // 切到纸的毛边与右下角的笔
    WidgetShape.RETRO_PAPER,
    // 拟真报纸风：报纸文字环与左上角铅笔都贴着画布边缘，圆角会切掉文字与笔尖
    WidgetShape.NEWSPAPER,
    // 三款新手绘素材的卡角、气泡边与纸雕外框都在素材里，再裁圆角会切掉画面
    WidgetShape.MODERN_CITY,
    WidgetShape.DIALOGUE,
    WidgetShape.ROMANTIC,
    // 恐龙梦想 / 放风筝的小女孩：素材自己画了 rx=5 的卡角（粉底 / 深灰底），
    // 而卡角外是透明区；管线再按用户圆角裁一刀，会在四角切掉素材的圆角留白
    WidgetShape.DINO_DREAM,
    WidgetShape.KITE_GIRL,
    // 你好企鹅：木框与四角螺丝贴着素材边缘，裁圆角会切掉木框
    WidgetShape.HELLO_PENGUIN,
    // 泛黄旧纸：纸边与投影都贴着素材边缘，裁圆角会把纸角与投影一起切平
    WidgetShape.YELLOWED_PAPER,
    // 信纸：纸边与投影贴着素材边缘，裁圆角会把纸角与投影一起切平
    WidgetShape.RULED_LETTER,
    // 7 天：卡面 rx=5 的四个圆角已经烘在素材里，再按用户圆角裁会切掉圆角外的透明留白
    WidgetShape.SEVEN_DAYS,
)

/**
 * 整幅透明底：背景色只作用于各自的文本框 / 文字栏。
 *
 * 萌宠花框都在用这份名单：素材外框之外没有整卡底色，投影也不应包住整个组件。
 * [ShapeTraits.transparentCard] 与这份名单一并保留，方便后续同类透明素材复用。
 */
private val TRANSPARENT_CARD_SHAPES = setOf(
    // 方版萌宠花框都是真透明素材，外框之外没有整卡底色，投影不应包住整个组件
    WidgetShape.SPRING_ARRIVAL,
    WidgetShape.Q_PIRATE_CREW,
    // 中华田园犬中央透明、熊猫宝宝框外透明，背景色都不能铺到整卡
    WidgetShape.CHINESE_RURAL_DOG,
    WidgetShape.PANDA_BABY,
    // 极速：整幅透明赛车仪表框，框外没有整卡底色
    WidgetShape.SPEED,
    // 大眼猫咪：毛绒框外透明，背景色不能铺到整卡
    WidgetShape.BIG_EYE_CAT,
    // 复古纸张：纸外的透明区透出壁纸，背景色不能铺到整卡
    WidgetShape.RETRO_PAPER,
    // 拟真报纸风：报纸四周透明，背景色不能铺到整卡
    WidgetShape.NEWSPAPER,
    // 三款新手绘素材主体四周透明，底色不能铺到整卡
    WidgetShape.MODERN_CITY,
    WidgetShape.DIALOGUE,
    WidgetShape.ROMANTIC,
    // 恐龙梦想 / 放风筝的小女孩：卡面（37% 粉底 / 深灰底）是素材里的一层，
    // 圆角之外是透明区；铺底色会在圆角外露出一圈方角色块
    WidgetShape.DINO_DREAM,
    WidgetShape.KITE_GIRL,
    // 你好企鹅：木框留言板外是透明区，铺底色会在框外露出一圈方角
    WidgetShape.HELLO_PENGUIN,
    // 泛黄旧纸：纸外是一圈投影留白，铺底色会在纸外露出方角
    WidgetShape.YELLOWED_PAPER,
    // 信纸：纸外是一圈投影留白，铺底色会在纸外露出方角
    WidgetShape.RULED_LETTER,
    // 彩色便签：卡面按设计稿在左右留 4px、底部留 8px 放投影，卡外那圈必须透壁纸
    WidgetShape.COLOR_NOTE,
    // 梦想之书：封套按设计稿在四周留投影边，卡外那圈必须透壁纸
    WidgetShape.DREAM_BOOK,
    // 浮动：卡面按设计稿在四周留投影边，卡外那圈必须透壁纸
    WidgetShape.FLOATING_PHOTO,
    // 花：卡面按设计稿在四周留投影边，卡外那圈必须透壁纸
    WidgetShape.FLOWER,
    // 帖文：卡面按设计稿在四周留投影边，卡外那圈必须透壁纸
    WidgetShape.POST,
    // 福：卡面按设计稿在左右留 4px、底部留 8px 放投影，卡外那圈必须透壁纸
    WidgetShape.FU_CARD,
    // 7 天：徽章上方与卡面外侧都是透明区，铺底色会在卡外露出方角色块
    WidgetShape.SEVEN_DAYS,
)

/** 素材由家族自己摆放的形状：整卡铺图会与家族布局打架 */
private val OWN_BACKGROUND_SHAPES = setOf(
    WidgetShape.WEATHER_BOX,
    // 画中世界 / 卡片分享 / 3 号卡片：图片只铺进卡面里的图片容器，整卡铺图会把正文区一起盖掉
    WidgetShape.PICTURE_WORLD,
    WidgetShape.SHARE_CARD,
    WidgetShape.CARD_NO3,
    // 2 号卡片：图片只铺进左侧容器，整卡铺图会把右侧正文区的米色卡面一起盖掉
    WidgetShape.CARD_NO2,
    // 1 号卡片：图片只铺进左侧容器，整卡铺图会把右侧正文区的白色卡面一起盖掉
    WidgetShape.CARD_NO1,
    // 双栏杂志：两张图各铺进自己的窗口，右窗还是固定线稿，整卡铺图会把两窗与正文区一起盖掉
    WidgetShape.MAGAZINE_SPLIT,
    WidgetShape.WINTER_PALACE,
    WidgetShape.DEEP_SEA,
    WidgetShape.SUMMER_SEA,
    WidgetShape.SUMMER_LOTUS,
    // 彩色便签：卡面比画布窄一圈（留给投影），整卡铺图会盖掉那圈透明边
    WidgetShape.COLOR_NOTE,
    // 梦想之书：封套、内衬与书页由 DreamBookRenderer 分层绘制；
    // 用户背景图只铺进白色书页，整卡铺图会盖掉橙色封套与内框
    WidgetShape.DREAM_BOOK,
    // 撕边照片卡：照片只铺进撕边路径，纸面与正文区由管线铺底色；
    // 整卡铺图会把下半的纸面正文区一起盖掉
    WidgetShape.TEAR_PHOTO,
    // 浮动：照片只铺进最内层相框，整卡铺图会把粉色卡面与三层白卡纸一起盖掉
    WidgetShape.FLOATING_PHOTO,
    // 花：卡面比画布小一圈（留给投影），自定义图只能铺进卡面
    WidgetShape.FLOWER,
    // 悬浮直角：自定义图只铺进白色悬浮卡，整卡铺图会把棕色底面一起盖掉
    WidgetShape.FLOATING_RIGHT_ANGLE,
    // 帖文：卡面、头像与动作栏由 PostRenderer 分层画，自定义图只铺进头像框
    WidgetShape.POST,
    // 福：同样把卡面收在 258×133 画布内，自定义图只铺进白卡
    WidgetShape.FU_CARD,
)

/** 上半透明的底部面板型明信片：不能画整卡投影，否则会在抠图周围露出一圈圆角矩形 */
private val TRANSPARENT_TOP_SHAPES = setOf(
    // 跨栏小子：上半是少年 + 栏杆的不规则抠图、下半是记分牌；整卡投影会在人物周围
    // 画出圆角矩形阴影（虽然预设默认不投影，用户/旧存档打开时也要跳过）
    WidgetShape.HURDLE_BOY,
)

/**
 * 设计稿自带投影的形状 → 投影参数。
 *
 * 卡片分享的 SVG 用的是这个滤镜：
 * `<feOffset dy="2"/><feGaussianBlur stdDeviation="2"/>` + 25% 黑（alpha 0.25）。
 * 画布 258 / 卡片 250，比例 1:1，所以 px 直接当 dp 用。
 *
 * 量出来的对照：设计稿效果图上卡片下沿的投影在 y 下移约 2px 处最浓、到 6px 处基本消失，
 * 与 dy=2 / σ=2 一致；通用柔影（σ≈5.8dp、下移 1.5dp）会把这条边糊成一团浅灰。
 */
private val DESIGN_CARD_SHADOWS: Map<WidgetShape, CardShadow> = mapOf(
    WidgetShape.SHARE_CARD to CardShadow(
        dxDp = 0f, dyDp = 2f, sigmaDp = 2f, color = 0x40000000,
    ),
)

private val TRAITS: Map<WidgetShape, ShapeTraits> = WidgetShape.entries.associateWith { shape ->
    ShapeTraits(
        family = shape.family(),
        insetCapable = shape in INSET_CAPABLE_SHAPES,
        forcesSquareCorners = shape in SQUARE_CORNER_SHAPES,
        transparentCard = shape in TRANSPARENT_CARD_SHAPES,
        drawsOwnBackground = shape in OWN_BACKGROUND_SHAPES,
        transparentTop = shape in TRANSPARENT_TOP_SHAPES,
        cardShadow = DESIGN_CARD_SHADOWS[shape],
    )
}

/** 形状在管线里的全部差异，见 [ShapeTraits]。 */
internal fun WidgetShape.traits(): ShapeTraits = TRAITS.getValue(this)

/**
 * 形状 → 家族。这里刻意穷举而不写 `else`：新增形状时编译器会强制在这里要一个归属，
 * 不会悄悄落进默认分支、被当成普通圆角矩形渲染。
 */
internal fun WidgetShape.family(): ShapeFamily = when (this) {
    WidgetShape.RECTANGLE,
    WidgetShape.NIUPI_SHOUZHANG,
    WidgetShape.CLASSROOM_BLACKBOARD,
    WidgetShape.PLUSH_FOREST,
    // 春天与小狗：素材自带绿框与卡面，装饰由素材提供，走普通圆角矩形（无内缩、不额外绘制）
    // 春天与小狗：毛绒框、白卡与角色装饰都由素材提供，走普通圆角矩形（实际强制直角）
    WidgetShape.SPRING_DOG -> ShapeFamily.ROUND_RECT

    // 萌宠乐园：毛毡框与六只小动物全在素材里，同上
    WidgetShape.PET_PARK,
    // 可爱四小只：头像条压在卡面左下角，走普通圆角矩形（卡面由背景色铺、头像条由背景图铺）
    WidgetShape.CUTE_FOUR_KIDS -> ShapeFamily.ROUND_RECT

    // 跨栏小子：少年/栏杆抠图 + 白色记分牌全在素材里，装饰由素材提供
    WidgetShape.HURDLE_BOY,
    // 极速：赛车仪表框、车模、方向盘与车手全在素材里，装饰由素材提供
    WidgetShape.SPEED,
    // 胆小者：暗黑边框、触须、眼睛与铜色符号全在素材里，装饰由素材提供
    WidgetShape.TIMID_ONE,
    // 蓝色鲸鱼：浅灰卡面 + 蓝描边 + 右下鲸鱼全在素材里，装饰由素材提供
    WidgetShape.BLUE_WHALE,
    // 复古纸张：纸面、折痕、横线与右下角的笔全在素材里，
    // 没有任何代码绘制的装饰，走普通圆角矩形（实际强制直角）
    WidgetShape.RETRO_PAPER,
    // 拟真报纸风：报纸文字环、铅笔与纸面纹理全在素材里，装饰由素材提供
    WidgetShape.NEWSPAPER,
    // 现代都市 / 对话 / 情意绵绵：卡面、边框、气泡与纸雕装饰全在素材里
    WidgetShape.MODERN_CITY,
    WidgetShape.DIALOGUE,
    WidgetShape.ROMANTIC,
    // 恐龙梦想 / 放风筝的小女孩：粉底留言板与恐龙线稿、深灰卡与风筝线稿全在素材里，
    // 没有任何代码绘制的装饰，走普通圆角矩形（实际强制直角）
    WidgetShape.DINO_DREAM,
    WidgetShape.KITE_GIRL,
    // 你好企鹅：木框、角色与奶油板面都在素材里，装饰由素材提供
    WidgetShape.HELLO_PENGUIN,
    // 泛黄旧纸：纸面纹理与投影全在素材里，没有任何代码绘制的装饰
    WidgetShape.YELLOWED_PAPER,
    // 信纸：纸面、横线与投影全在素材里；正文排版由 RuledLetterRenderer 单独接管
    WidgetShape.RULED_LETTER,
    // 7 天：绿色卡面、7 个表情徽章与投影全在素材里，没有任何代码绘制的装饰
    WidgetShape.SEVEN_DAYS -> ShapeFamily.ROUND_RECT

    // 弹窗提醒：白卡 + 绿色标题栏 + 三颗圆点全部由 PopupReminderRenderer 绘制
    WidgetShape.POPUP_REMINDER -> ShapeFamily.POPUP_REMINDER

    // 浮动：粉色卡面 + 三层白色叠层相框 + 照片，由 FloatingPhotoRenderer 绘制
    WidgetShape.FLOATING_PHOTO -> ShapeFamily.FLOATING

    // 花：白色卡面 + 投影 + 左上角花形矢量，由 FlowerRenderer 绘制
    WidgetShape.FLOWER -> ShapeFamily.FLOWER

    // 悬浮直角：棕色底面 + 白色直角悬浮卡 + 卡外投影，由 FloatingRightAngleRenderer 绘制
    WidgetShape.FLOATING_RIGHT_ANGLE -> ShapeFamily.FLOATING_RIGHT_ANGLE

    // 帖文：白卡 + 32×33 顶部头像栏 + 底部动作栏，由 PostRenderer 绘制
    WidgetShape.POST -> ShapeFamily.POST

    // 福：白卡 + 左侧红色福块与黑色书法字形，由 FuCardRenderer 绘制
    WidgetShape.FU_CARD -> ShapeFamily.FU_CARD

    // 液态玻璃：板身由管线按背景色/不透明度铺（半透明），家族再叠玻璃质感
    WidgetShape.LIQUID_GLASS -> ShapeFamily.GLASS

    // 画中世界 / 卡片分享 / 双栏杂志 / 3 号卡片 / 2 号卡片 / 1 号卡片：
    // 图片容器与文本区由代码按比例摆，图片是容器里的内容（可替换）
    WidgetShape.PICTURE_WORLD,
    WidgetShape.SHARE_CARD,
    WidgetShape.CARD_NO3,
    WidgetShape.CARD_NO2,
    WidgetShape.CARD_NO1,
    // 撕边照片卡：照片只铺进撕边路径裁剪的照片区，整卡铺图会把下方的纸面正文区一起盖掉
    WidgetShape.TEAR_PHOTO,
    WidgetShape.MAGAZINE_SPLIT -> ShapeFamily.CARD_WINDOW

    // 萌宠花框：外框与角色都在素材里；需要时由家族在透明窗口补正文承托
    WidgetShape.SPRING_ARRIVAL,
    WidgetShape.Q_PIRATE_CREW,
    WidgetShape.CHINESE_RURAL_DOG,
    WidgetShape.PANDA_BABY,
    // 大眼猫咪：毛绒框、猫咪与房间装饰都由素材提供，正文几何走萌宠花框
    WidgetShape.BIG_EYE_CAT -> ShapeFamily.PET_FRAME

    WidgetShape.TORN_PAPER -> ShapeFamily.TORN_PAPER
    WidgetShape.FEATHER_LETTER -> ShapeFamily.FEATHER_LETTER
    WidgetShape.ELLIPSE -> ShapeFamily.ELLIPSE
    WidgetShape.HANDBOOK_TAPE -> ShapeFamily.HANDBOOK_TAPE
    WidgetShape.SPLIT_CARD,
    WidgetShape.SPLIT_CARD_HORIZONTAL -> ShapeFamily.SPLIT_CARD
    WidgetShape.BLUE_NOTE -> ShapeFamily.BLUE_NOTE
    WidgetShape.BLUE_POSTCARD -> ShapeFamily.BLUE_POSTCARD
    WidgetShape.COLOR_NOTE -> ShapeFamily.COLOR_NOTE
    WidgetShape.DREAM_BOOK -> ShapeFamily.DREAM_BOOK
    WidgetShape.BOOKSHELF -> ShapeFamily.BOOKSHELF
    WidgetShape.WEATHER_BOX -> ShapeFamily.WEATHER_BOX
    WidgetShape.WINTER_PALACE,
    WidgetShape.DEEP_SEA,
    WidgetShape.SUMMER_SEA,
    WidgetShape.SUMMER_LOTUS -> ShapeFamily.FRAMED_CARD

}
