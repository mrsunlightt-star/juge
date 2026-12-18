package com.juge.app.data

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.toArgb
import org.json.JSONObject
import java.util.Locale

// 预定义字体枚举
enum class WidgetFont(
    val fontPath: String?,
    val displayName: String,
    // 纯拉丁字体：没有汉字字形，中文靠系统字体回退。选项名与界面提示据此区分，
    // 避免用户选了「英文衬线」却发现中文金句毫无变化。
    val latinOnly: Boolean = false,
    // 真 Bold 字重：只有句阁宋体同时带了 Regular / Bold 两档。
    // 为空时渲染层继续用 Typeface.create(..., BOLD) 合成粗体。
    val boldFontPath: String? = null,
) {
    DEFAULT(null, "系统默认"),
    // 文件名沿用原名（Assets 路径与老存档无关，但没必要为改名动资源）；
    // 字体内部的 family name 已按 OFL 第 3 条改成「句阁黑体 / 句阁宋体」。
    SOURCE_HAN_SANS("fonts/SourceHanSansCN-Regular.otf", "句阁黑体"),
    SOURCE_HAN_SERIF(
        "fonts/SourceHanSerifCN-Regular.otf",
        "句阁宋体",
        boldFontPath = "fonts/SourceHanSerifCN-Bold.otf",
    ),
    LXGW_NEO_ZHISONG("fonts/LXGWNeoZhiSong.ttf", "霞鹜新致宋"),
    LXGW_NEO_XIHEI_SCREEN("fonts/LXGWNeoXiHeiScreen.ttf", "霞鹜新晰黑 Screen"),
    // 枚举名保持 LXGW_WENKAI 不变：旧存档按 name 序列化，改名会让老用户字体选择回退为默认
    LXGW_WENKAI("fonts/LXGWWenKai-Regular.ttf", "霞鹜文楷"),
    MASHAN_ZHENG("fonts/MaShanZheng-Regular.ttf", "毛笔楷书"),
    // 台湾繁体圆体，简体字库覆盖有限（约 5528/8968），冷僻与部分常用简体字会回退系统字体
    JF_OPEN_HUNINN("fonts/JFOpenHuninn-Regular.ttf", "jf open 粉圆"),
    // 以下两款是纯拉丁字体（OFL 1.1，子集后合计约 200KB）：只覆盖 ASCII 与西欧字母，
    // 中文金句仍回退系统字体，所以显示名统一带「英文」前缀。
    // 新增枚举一律追加在末尾，保持存档名称与既有枚举顺序稳定；界面展示顺序由
    // [WidgetFont.optionsInDisplayOrder] 统一分组，不依赖枚举声明位置。
    EB_GARAMOND("fonts/EBGaramond-Regular.ttf", "英文衬线 Garamond", latinOnly = true),
    CAVEAT("fonts/Caveat-Regular.ttf", "英文手写 Caveat", latinOnly = true),
    // 行草书体：比「毛笔楷书」更放纵、更有飞白。字库与毛笔楷书同源（都只到 GB2312），
    // 所以目标集覆盖几乎一致——它不是「覆盖更好的毛笔字」，是「另一种笔锋」。
    ZHI_MANG_XING("fonts/ZhiMangXing-Regular.ttf", "志莽行书"),
    // 钟齐流江毛笔草体（Liu Jian Mao Cao）：毛笔草书，飞白与连笔比志莽行书更极端，
    // 长句辨识度低，只适合短句。字库仅 GB2312 6763 字，没有繁体，缺「啰」「瞭」。
    // 显示名取「流江草书」而不是全名「钟齐流江毛笔草体」：字体选项是一行横向 chips，
    // 10 字的名字会把整行挤爆。
    LIU_JIAN_MAO_CAO("fonts/LiuJianMaoCao-Regular.ttf", "流江草书"),
    // WDXL 滑油字 SC：站酷庆科黄油体的补字扩充版（补繁体 + 标点 + OpenType 特性）。
    // 与其余中文款最大的差异是字宽只有 0.765em（别家都是 1.0em）：同字号下每行多排约 4 字，
    // 但单字偏窄长，选它时字号需要视觉上放大一档。3500 常用字全覆盖，8105 覆盖 7031。
    WDXL_LUBRIFONT_SC("fonts/WDXLLubrifontSC-Regular.ttf", "WDXL 滑油字");

    fun getTypeface(context: Context, bold: Boolean = false): Typeface {
        // Bold 字库加载失败时回退到同族 Regular，而不是直接掉到系统字体
        val paths = if (bold) listOf(boldFontPath, fontPath) else listOf(fontPath)
        for (path in paths) {
            if (path == null) continue
            typefaceCache[path]?.let { return it }
            try {
                val typeface = Typeface.createFromAsset(context.assets, path)
                typefaceCache[path] = typeface
                return typeface
            } catch (e: Exception) {
                // 读取失败则优雅降级
            }
        }
        return if (this == SOURCE_HAN_SERIF) Typeface.SERIF else Typeface.DEFAULT
    }

    companion object {
        // createFromAsset 是昂贵的 IO 操作，按路径缓存避免重复创建
        private val typefaceCache = java.util.concurrent.ConcurrentHashMap<String, Typeface>()

        /**
         * 字体选项的界面顺序：系统默认与中文字体在前，纯英文字体统一在后。
         * 组内保持枚举原有顺序，避免调整分组时顺带打乱用户熟悉的字体排布。
         */
        val optionsInDisplayOrder: List<WidgetFont> by lazy {
            val (chinese, latin) = values().partition { !it.latinOnly }
            chinese + latin
        }
    }
}

// 预定义形状枚举
enum class WidgetShape(val displayName: String) {
    RECTANGLE("矩形"),
    ELLIPSE("椭圆形"),
    HANDBOOK_TAPE("手账胶带"),
    TORN_PAPER("撕裂纸片"),
    SPLIT_CARD("图文明信片"),
    SPLIT_CARD_HORIZONTAL("左右分割明信片"),
    FEATHER_LETTER("羽毛信纸"),
    BLUE_NOTE("蓝色便签"),
    NIUPI_SHOUZHANG("撕边牛皮手账"),
    CLASSROOM_BLACKBOARD("教室黑板"),
    BOOKSHELF("书香书架"),
    PLUSH_FOREST("毛绒森林"),
    WEATHER_BOX("天气盒子"),
    WINTER_PALACE("雪落宫墙"),
    DEEP_SEA("深海鲸歌"),
    SUMMER_SEA("夏天的海"),
    SUMMER_LOTUS("夏日荷花"),
    // 春天与小狗：浅色毛绒花框 + 顶部探头小狗、树花与彩纸（整幅抠图素材）
    SPRING_DOG("春天与小狗"),
    // 萌宠乐园：整幅毛毡风插画——粉色花边毛毡框 + 框顶六只毛毡小动物（猫狗兔鼠狐熊猫），
    // 框内奶油毛毡面板放正文。素材原稿是纯白底（同样被压成无 alpha 的 RGB），已抠掉。
    PET_PARK("萌宠乐园"),
    // 可爱四小只（2026-10-07 改版）：四个圆形头像**横排**在卡片左下角（原来是左侧 2×2 网格），
    // 正文落在头像上方整幅留白区。头像方块几何取自设计稿 1824×912：
    // 每块 170×151、1px #C9C9C9 描边、圆角 3，横排于 x 49/239/429/619、y 689。
    CUTE_FOUR_KIDS("可爱四小只"),
    // 跨栏小子：明信片——上半是跨栏少年 + 栏杆的**真透明抠图**（不规则形状，透出壁纸），
    // 下半是素材自带的白色记分牌正文框（素材 1536×1536：牌面 x 186~1356 / y 670~1405）。
    // 牌面与牌角圆角都在素材里，不铺背景色；牌角本身是圆角，不强制直角。
    HURDLE_BOY("跨栏小子"),
    // 蓝色鲸鱼：4×2 萌宠卡——浅灰圆角卡 + #4998CD 描边 + 右下角小鲸鱼，
    // 卡面与描边都烘在素材里（设计稿 250×110），右上/左上留白放正文。
    BLUE_WHALE("蓝色鲸鱼"),
    // 春天到了：2048×2048 真透明萌宠花框，中央自带浅色卡面，正文直接落在卡面内。
    SPRING_ARRIVAL("春天到了"),
    // Q萌海盗团：2048×2048 真透明萌宠花框，中央是透明窗口；同样由代码补正文承托层。
    Q_PIRATE_CREW("Q萌海盗团"),
    // 中华田园犬：2176×1088 真透明萌宠花框，黄色骨头/爪印边框 + 顶部探头小狗；
    // 中央窗口由代码铺一层可换色的正文底板（默认白色），默认 4×2。
    CHINESE_RURAL_DOG("中华田园犬"),
    // 熊猫宝宝：2176×1088 真透明萌宠花框，竹节边框 + 顶部趴着的熊猫；
    // 框内自带米色纸面承载正文，默认 4×2。
    PANDA_BABY("熊猫宝宝"),
    // 极速：2176×1088 真透明赛车仪表框，顶部车模/方向盘与右下角车手都在素材里；
    // 中央浅色面板承载正文，默认 4×2。
    SPEED("极速"),
    // 大眼猫咪：2176×1088 真透明毛绒花框，粉色卡面左侧留白、右侧是大眼猫咪，
    // 顶部爱心气球与左下角沙发/台灯都在素材里；正文落在猫咪左侧，默认 4×2。
    BIG_EYE_CAT("大眼猫咪"),
    // 胆小者：2176×1088 整幅暗黑奇幻边框，触须、眼睛与铜色符号都在素材里。
    // 素材本身铺满 4×2 卡面，不依赖透明底；正文落在中央深色净空区。
    TIMID_ONE("胆小者"),
    // 复古纸张：2048×1024 真透明牛皮纸 + 右下角钢笔，纸面自带折痕与做旧斑点。
    // 纸的边缘不规则、四角是纸角，强制直角；正文落在左侧纸面，右侧避开钢笔。
    RETRO_PAPER("复古纸张"),
    // 拟真报纸风：2048×1024 真透明报纸，四周边缘排着报纸排版文字（围成环），
    // 中央是一大块干净纸面，左上角斜放一支铅笔；正文落在中央净空区。
    NEWSPAPER("拟真报纸风"),
    // 画中世界：方形卡面里嵌一块图片容器（含 1px #C9C9C9 描边、圆角 3），图片下方是
    // 文本容器。卡面与文本容器是同一块底色（`backgroundColor` 铺满整卡），
    // 图片容器只承载图片，图片可被用户替换。归类明信片风格、默认 4×4。
    PICTURE_WORLD("画中世界"),
    // 卡片分享：社交卡片——上方图片容器（1px #C9C9C9 描边、圆角 3、可换图），
    // 中间留白正文区，底部一条矢量「互动数据栏」（爱心/评论/转发/分享 + 数字）。
    // 卡面底色整卡可换（正文区与卡面同色），投影按设计稿 dy=2/blur=2/25% 黑。
    // 与画中世界同走「卡面 + 图片容器」路线，差别在比例与这条数据栏。归类明信片风格、默认 4×4。
    SHARE_CARD("卡片分享"),
    // 现代都市：2048×2048 真透明手绘城市卡，上半是城市线稿，下半是带细边的空白正文框。
    // 素材自带卡面、边框与投影，不铺背景色；归类明信片风格、默认 4×4。
    MODERN_CITY("现代都市"),
    // 对话：2048×1024 真透明手绘对话气泡（入库已裁掉四周透明画布并补足标准横版画布），
    // 正文落在气泡内胆，左下角尾巴不参与排版。
    // 归类经典风格、默认 4×2。
    DIALOGUE("对话"),
    // 液态玻璃：设计稿 250×125（`液态玻璃.svg`）——一块 10% 白的圆角玻璃板，
    // 其余质感（镜面、左上反光点、底沿内阴影、受光/背光棱）由 `LiquidGlassRenderer` 叠画。
    // 板身走 `backgroundColor + backgroundOpacity`，玻璃质感不跟随不透明度。
    // **正文单独成层、固定 100% 不透明**，不随玻璃浓度、投影与色彩变化；
    // 归类经典风格、默认 4×2。
    LIQUID_GLASS("液态玻璃"),
    // 情意绵绵：2048×2048 真透明纸雕明信片，上半是夜景人物，下半是米色纸面。
    // 素材自带卡框与纸面，不铺背景色；归类明信片风格、默认 4×4。
    ROMANTIC("情意绵绵"),
    // 双栏杂志：直角白卡上并排两块图片窗口（左窗可换图、右窗固定线稿），窗口下方整幅留白排正文。
    // 设计稿 250×250（`双栏杂志.svg`），窗口 x 6~121 / 130~245、y 7~137，无描边无圆角。
    // 走 CARD_WINDOW 家族，窗口画法与其他图片容器卡片共用；归类明信片风格、默认 4×4。
    MAGAZINE_SPLIT("双栏杂志"),
    // 3 号卡片：整块芥末黄卡面 + 上方一条带画框投影的横幅图片容器（可换图），
    // 画面以下整片卡面排正文。设计稿 250×250（`3 号卡片.svg`），卡面底色与图片容器
    // 都由代码绘制，只有容器里的画面是一条素材。归类明信片风格、默认 4×4。
    CARD_NO3("3 号卡片"),
    // 2 号卡片：整块米色卡面 + 左侧一张竖版图片容器（带画框投影、可换图）+ 右下角圆形星标，
    // 正文排在图片右侧。设计稿 250×120（`2 号卡片.svg`，与 4×2 卡面同比例），卡面底色、
    // 图片容器与星标都由代码绘制，只有容器里的画面是一条素材。归类经典风格、默认 4×2。
    CARD_NO2("2 号卡片"),
    // 1 号卡片：白色卡面 + 左侧竖版图片容器，容器带设计稿中的红色描边，正文排在右侧。
    // 设计稿 250×120（`1 号卡片.svg`），背景图按 4×2 实际窗口比例裁切后放入容器。
    CARD_NO1("1 号卡片"),
    // 恐龙梦想：2048×2048 手绘明信片——37% 粉底上，上方一块米色留言面板、下方一只
    // 趴睡的白色线稿小恐龙与两团思考气泡。面板、线稿与气泡都在素材里，不铺背景色；
    // 归类明信片风格、默认 4×4。
    DINO_DREAM("恐龙梦想"),
    // 放风筝的小女孩：2048×2048 手绘明信片——深灰底色上，左下角一位白色线稿小女孩
    // 牵着一只风筝，上半留白承载正文。卡面与线稿都在素材里，不铺背景色；
    // 归类明信片风格、默认 4×4。
    KITE_GIRL("放风筝的小女孩"),
    // 蓝色便签明信片：250×250 设计稿——白色方形卡面上，底部一条 #07A4FF 圆角签条
    // 写着一行白色手写字，上方整片留白承载正文。卡面与签条由代码绘制（路线 A）；
    // 与旧款 BLUE_NOTE（蓝底 + 顶部 NOTE）不是同一款，归类明信片风格、默认 4×4。
    BLUE_POSTCARD("蓝色便签明信片"),
    // 你好企鹅：2048×2048 真透明整幅贴图——木框留言板上方趴着两只企鹅与两位女孩，
    // 奶油色板面留白承载正文。卡面、木框、角色与四角螺丝都在素材里，不铺背景色；
    // 归类明信片风格、默认 4×4。
    HELLO_PENGUIN("你好企鹅"),
    // 泛黄旧纸：2048×1024 真透明整幅贴图——泛黄纸面带纤维纹理与斑驳做旧，
    // 纸面外是一圈投影留白。纸面与投影都在素材里，不铺背景色、强制直角；
    // 归类经典风格、默认 4×2。
    YELLOWED_PAPER("泛黄旧纸"),
    // 彩色便签：258×133 设计稿——#6F8BEF 蓝底圆角卡 + 左上白色「#1」矢量字形。
    // 卡面与角标都由代码绘制（路线 A），左上角标严格按设计稿字形轮廓还原；
    // 归类经典风格、默认 4×2。
    COLOR_NOTE("彩色便签"),
    // 梦想之书：259×234 设计稿——橙色封套 (rx=5) + 奶油色内衬 + 白色书页 + 居中书脊线。
    // 三层卡框与书脊线都由代码绘制（路线 A），外封底色跟 backgroundColor 走；
    // 归类明信片风格、默认 4×4。
    DREAM_BOOK("梦想之书"),
    // 撕边照片卡：圆角卡面，上半照片的**下边缘就是撕纸线**，下半同色纸面排正文。
    // 照片可替换，撕边由固定种子生成（换图不影响形状）；卡面底色可换。
    // 归类明信片风格、默认 4×4。
    TEAR_PHOTO("撕边照片卡"),
    // 弹窗提醒：250×120 设计稿——白色圆角窗口卡，顶部一条 #0FA463 标题栏，
    // 栏内是红 / 黄 / 白三颗"红绿灯"圆点，栏下整片白面承载正文。
    // 卡面与标题栏全部由代码绘制（路线 A），无素材；归类经典风格、默认 4×2。
    POPUP_REMINDER("弹窗提醒"),
    // 浮动：254×129 设计稿——粉色 #FEB2B2 圆角卡，左侧三层白色半透明叠层相框，
    // 最内层是一张可替换的照片；正文排在相框右侧。卡面、叠层与相框投影由代码绘制，
    // 只有相框里的照片是素材（`floating_photo`，可被用户替换）。
    // 归类经典风格、默认 4×2。
    FLOATING_PHOTO("浮动"),
    // 信纸：251×258 设计稿——一张带 13 条手绘横线的做旧米色信纸，纸面与
    // `dy=4 / σ=2 / 25% 黑` 投影都烘在 2048×2048 素材里。
    // 正文按横线排：每一行落在相邻两条横线之间、行首贴左，越过纸边自动换到下一行；
    // 归类明信片风格、默认 4×4。
    RULED_LETTER("信纸"),
    // 帖文：244×254 设计稿——白色方卡上一条「32×33 头像 + 更多菜单」顶部栏，下面是正文留白，
    // 底部一排点赞 / 评论 / 收藏 / 分享矢量图标。卡面、投影、头像框与图标都由代码绘制，
    // 只有头像是内置位图；1218 稿已移除分隔线。归类明信片风格、默认 4×4。
    POST("帖文"),
    // 7 天：245×245 设计稿——绿色圆角卡面（rx=5，`#5FC29B` 94%）上方一排 7 个表情徽章，
    // 第 7 个伸出卡面右缘；徽章与卡面都烘在真透明的 2048×2048 素材里，
    // 正文落在徽章以下的绿色卡面留白。归类明信片风格、默认 4×4。
    SEVEN_DAYS("7 天"),
    // 花：250×121 设计稿——白色直角卡 + 左上角多色花形矢量，卡外留投影边。
    // 卡面与投影由 FlowerRenderer 绘制，花形来自设计稿导出的矢量 `flower`；
    // 归类经典风格、默认 4×2。
    FLOWER("花"),
    // 悬浮直角：249×124 设计稿——#C3967B 底面上浮着一张白色直角卡，
    // 卡外带 `dx=1 / dy=1 / σ=2 / 25% 黑` 投影。底面底色可换，白卡与投影由
    // FloatingRightAngleRenderer 绘制；归类经典风格、默认 4×2。
    FLOATING_RIGHT_ANGLE("悬浮直角"),
    // 福：258×133 设计稿——白色卡片，左侧红底黑色书法「福」字块，右侧留白排正文；
    // 卡面、红色福块与投影都由代码绘制，书法字形是 SVG 矢量。
    // 归类经典风格、默认 4×2。
    FU_CARD("福"),
}

/**
 * 组件的**最佳显示尺寸**：App 内预览按它出图，不跟桌面组件的尺寸走。
 *
 * 一款风格只对应一个尺寸——素材/设计稿的原生画布（见 docs/component-style-guide.md §0.1）。
 * 预览位图与预览区高度都由它推导（ui/main/WidgetPreviewPager、ui/PreviewMetrics）。
 * 两个取值与 widget_info.xml / widget_info_compact.xml 声明的入口尺寸一致。
 */
enum class WidgetDisplaySize(val widthDp: Int, val heightDp: Int) {
    /** 4×2：250×110dp（与紧凑入口 widget_info_compact.xml 的 minWidth/minHeight 一致） */
    WIDE_4X2(250, 110),

    /** 4×4：250×250dp（与主入口 widget_info.xml 的 minWidth/minHeight 一致） */
    SQUARE_4X4(250, 250);
}

// 图片缩放模式
enum class ImageScaleMode {
    STRETCH, // 拉伸
    CENTER_CROP, // 裁剪
    CENTER_FIT, // 等比全部完整显示(左右留透明)
    CENTER_CROP_TOP, // 等比铺满(覆盖)但顶部对齐：顶部主体(如趴着的猫)不裁切，多余高度从底部裁掉
    TILE // 平铺
}

/**
 * 文字阴影设置。
 *
 * 标 [Immutable]：这是个 flat 的值对象（五个基本类型字段），Compose 编译器
 * 默认会对「不在本模块内声明」的类保守处理；加上注解后，[WidgetStyle] 作为
 * 参数传递时才能被判定为稳定类型，跳过不必要的重组。
 */
@Immutable
data class TextShadow(
    val enabled: Boolean = false,
    val color: Int = Color.parseColor("#80000000"),
    val radius: Float = 4f,
    val dx: Float = 2f,
    val dy: Float = 2f
) {
    fun toJson(): JSONObject {
        return JSONObject().apply {
            put("enabled", enabled)
            put("color", color)
            put("radius", radius.toDouble())
            put("dx", dx.toDouble())
            put("dy", dy.toDouble())
        }
    }

    companion object {
        fun fromJson(json: JSONObject): TextShadow {
            return TextShadow(
                enabled = json.optBoolean("enabled", false),
                color = json.optInt("color", Color.parseColor("#80000000")),
                radius = json.optDouble("radius", 4.0).toFloat(),
                dx = json.optDouble("dx", 2.0).toFloat(),
                dy = json.optDouble("dy", 2.0).toFloat()
            )
        }
    }
}

/**
 * 整体组件风格配置。
 *
 * 标 [Immutable] 是这个类能否参与 Compose 跳过重组的**前提**：它有 29 个字段、
 * 其中还带一个 `List<Int>?`（[gradientColors]），编译器无法自行证明其稳定性，
 * 于是把 [WidgetStyle] 当参数的组件（AdjustTabContent / WidgetPreviewPager /
 * PresetRow…）在父级每次重组时都全量重跑。
 *
 * 这个承诺是成立的：所有字段都是 val，`List<Int>?` 也只在这里读不写
 * （构造时传进来的列表不会被本类修改）。要改成可变集合时请同步去掉注解。
 */
@Immutable
data class WidgetStyle(
    val shape: WidgetShape = WidgetShape.RECTANGLE,
    val cornerRadiusDp: Float = 12f, // 圆角设置 0-30dp
    val backgroundColor: Int = Color.parseColor("#F5F5F5"), // RGB背景颜色
    val backgroundOpacity: Float = 1.0f, // 0.0 - 1.0
    val backgroundImagePath: String? = null, // 自定义背景图路径
    /**
     * **第二张**自定义图片的路径：只有「卡面里有两块图片容器」的风格会用到。
     *
     * 目前是双栏杂志（`MAGAZINE_SPLIT`）：左窗吃 [backgroundImagePath]、右窗吃本字段，
     * 因此用户可以把两扇窗换成两张各自挑的照片。为空时右窗铺内置线稿
     * （`MagazineSplitRenderer.ARTWORK_ASSET`），外观与只有一张图时完全一致。
     *
     * 其余风格忽略本字段（渲染侧不问、界面也不出第二个入口），所以老存档读档后取值恒为 null。
     */
    val secondaryImagePath: String? = null,
    val bgImageScaleMode: ImageScaleMode = ImageScaleMode.CENTER_CROP,
    val font: WidgetFont = WidgetFont.DEFAULT,
    val fontSizeSp: Float = 19f, // 12-48sp
    val fontBold: Boolean = false,
    val fontItalic: Boolean = false,
    val fontColor: Int = Color.parseColor("#333333"), // 字体颜色
    val textAlign: String = "CENTER", // LEFT, CENTER, RIGHT, JUSTIFY（两端对齐，API 26+ 生效）
    /**
     * 垂直对齐：CENTER（默认，文本在安全区内垂直居中）/ TOP（从安全区最顶端开始向下排）。
     *
     * 老存档没有这个字段时读成 CENTER，保证升级后排版与旧版完全一致；
     * 只有用户在「个性定制 → 文本内容与字形定制 → 垂直位置」显式选择顶部对齐才会变成 TOP。
     */
    val verticalAlign: String = "CENTER", // CENTER, TOP
    val shadow: TextShadow = TextShadow(),
    val gradientColors: List<Int>? = null,
    val gradientAngle: Float = 45f,
    val bgBlurRadius: Float = 0f,
    val bgScrimAlpha: Float = 0f,
    val showCardShadow: Boolean = false,
    val cardBorderWidthDp: Float = 0f,
    val cardBorderColor: Int = android.graphics.Color.TRANSPARENT,
    val textureType: String = "NONE",
    val authorSignature: String? = null,
    val presetImageResName: String? = null,
    // 方版（4×4）专用素材。组件比例接近方形时优先用它，否则用 presetImageResName（横版）。
    //
    // **一款风格只出一份素材的代价是免不了的变形**：4×2 卡面 1.97:1、4×4 卡面 1:1，
    // 拿一张 1.75:1 的素材两边用，4×4 上要纵向拉 76%——熊猫会被拉成瘦高条。
    // 所以整幅贴图类风格要同时上两个尺寸，就得各出一份，方版放这里。
    //
    // ⚠️ 方版素材的**正文安全区必须落在与横版相同的相对位置**（见对应形状在
    // CardTextRenderer.textBoxFor 里的比例），这样切换两张素材时文字不用重排、也不用改代码。
    val presetImageResNameSquare: String? = null,
    val lineSpacingMultiplier: Float = 1.0f,
    val letterSpacing: Float = 0f,
    // 预设身份标识：套用内置预设时携带，copy() 微调后依然保留，
    // 用于精确判定样式是否源自 PRO 预设（字段匹配可被微调绕过）
    val presetId: String? = null,
    /**
     * 组件的**最佳显示尺寸**：App 内预览按它出图，与桌面组件的入口/实时尺寸无关。
     *
     * 一款风格只对应一个尺寸——素材/设计稿的原生画布（见 docs/component-style-guide.md §0.1）：
     * 整幅方版素材（2048×2048）的风格取 [WidgetDisplaySize.SQUARE_4X4]，横版素材（≈2:1）的取
     * [WidgetDisplaySize.WIDE_4X2]；无素材的全代码风格跟随 App 默认落位 4×2。
     *
     * **不落 JSON**：读档时按 presetId 从当前预设定义解析（[bestDisplaySizeForPreset]），
     * 因此预设改尺寸后，已保存、已落桌面的样式立即跟着变，不必重新套用预设；
     * 无 presetId 的旧存档与自定义样式按 4×2 兜底。
     */
    val bestDisplaySize: WidgetDisplaySize = WidgetDisplaySize.WIDE_4X2
) {
    /**
     * 主体四周透明的形状（羽毛信纸/撕纸/牛皮/书架）不支持背景色：
     * 统一清空为透明，否则背景色会在主体外围露出一圈包裹卡片。
     */
    fun withoutUnsupportedBackgroundColor(): WidgetStyle =
        if (supportsBackgroundColor(shape)) this else copy(backgroundColor = Color.TRANSPARENT)

    /**
     * 套用预设时把用户当前调好的圆角 / 背景不透明度接过来。
     *
     * 这两项是**用户偏好**，换风格时应当保留（把不透明度调到 70% 的用户，换一款风格还是 70%）。
     *
     * 唯一例外是液态玻璃：0.1 是设计稿的材质定义，套用它不能被上一个风格的 100% 垫成白卡，
     * 玻璃的浓度也不能反向带给别的风格。所以只有双方都不把不透明度当材质定义时才继承。
     */
    fun withInheritedUserTuningFrom(previous: WidgetStyle): WidgetStyle {
        val inheritOpacity =
            WidgetStyle.inheritsBackgroundOpacity(shape) &&
                WidgetStyle.inheritsBackgroundOpacity(previous.shape)
        return copy(
            cornerRadiusDp = previous.cornerRadiusDp,
            backgroundOpacity = if (inheritOpacity) previous.backgroundOpacity else backgroundOpacity,
        )
    }

    /**
     * 渲染指纹：把参与绘制的字段按**固定顺序**拼成一个稳定字符串，用作预览位图的缓存 key。
     *
     * 刻意不用 [toJsonString]：org.json 的 key 顺序跨进程不稳定，拿它的哈希当缓存 key，
     * 同一份样式在两次冷启动之间会算出不同的值，缓存永远不命中。
     * 这里只依赖字段值本身，因此跨进程、跨版本都稳定。
     */
    fun cacheFingerprint(): String = buildString {
        append(shape.name).append('|').append(presetId ?: "").append('|')
        append(cornerRadiusDp).append('|').append(backgroundColor).append('|')
        append(backgroundOpacity).append('|').append(backgroundImagePath ?: "").append('|')
        append(secondaryImagePath ?: "").append('|')
        append(bgImageScaleMode.name).append('|').append(font.name).append('|')
        append(fontSizeSp).append('|').append(fontBold).append('|').append(fontItalic).append('|')
        append(fontColor).append('|').append(textAlign).append('|').append(verticalAlign).append('|')
        append(shadow.enabled).append('|').append(shadow.color).append('|')
        append(shadow.radius).append('|').append(shadow.dx).append('|').append(shadow.dy).append('|')
        append(gradientColors?.joinToString(",") ?: "").append('|')
        append(gradientAngle).append('|').append(bgBlurRadius).append('|')
        append(bgScrimAlpha).append('|').append(showCardShadow).append('|')
        append(cardBorderWidthDp).append('|').append(cardBorderColor).append('|')
        append(textureType).append('|').append(presetImageResName ?: "").append('|')
        append(presetImageResNameSquare ?: "").append('|')
        append(lineSpacingMultiplier).append('|').append(letterSpacing)
    }

    fun toJsonString(): String {
        return JSONObject().apply {
            put("shape", shape.name)
            put("presetId", presetId ?: JSONObject.NULL)
            put("cornerRadiusDp", cornerRadiusDp.toDouble())
            put("backgroundColor", backgroundColor)
            put("backgroundOpacity", backgroundOpacity.toDouble())
            put("backgroundImagePath", backgroundImagePath ?: "")
            put("secondaryImagePath", secondaryImagePath ?: "")
            put("bgImageScaleMode", bgImageScaleMode.name)
            put("font", font.name)
            put("fontSizeSp", fontSizeSp.toDouble())
            put("fontBold", fontBold)
            put("fontItalic", fontItalic)
            put("fontColor", fontColor)
            put("textAlign", textAlign)
            put("verticalAlign", verticalAlign)
            put("shadow", shadow.toJson())
            
            // 序列化新增字段
            if (gradientColors != null) {
                put("gradientColors", org.json.JSONArray(gradientColors))
            } else {
                put("gradientColors", JSONObject.NULL)
            }
            put("gradientAngle", gradientAngle.toDouble())
            put("bgBlurRadius", bgBlurRadius.toDouble())
            put("bgScrimAlpha", bgScrimAlpha.toDouble())
            put("showCardShadow", showCardShadow)
            put("cardBorderWidthDp", cardBorderWidthDp.toDouble())
            put("cardBorderColor", cardBorderColor)
            put("textureType", textureType)
            put("authorSignature", authorSignature ?: JSONObject.NULL)
            put("presetImageResName", presetImageResName ?: JSONObject.NULL)
            put("presetImageResNameSquare", presetImageResNameSquare ?: JSONObject.NULL)
            put("lineSpacingMultiplier", lineSpacingMultiplier.toDouble())
            put("letterSpacing", letterSpacing.toDouble())
        }.toString()
    }

    companion object {

        // 单个枚举字段非法（旧版本数据、被篡改）时仅降级该字段，不影响整体样式
        private inline fun <reified T : Enum<T>> safeEnum(name: String, fallback: T): T =
            try { enumValueOf<T>(name) } catch (e: IllegalArgumentException) { fallback }

        fun fromJsonString(jsonStr: String?): WidgetStyle {
            if (jsonStr.isNullOrEmpty()) return DEFAULT
            return try {
                val json = JSONObject(jsonStr)
                val parsedPresetId = if (json.has("presetId") && !json.isNull("presetId")) {
                    json.optString("presetId").takeIf { it.isNotEmpty() }
                } else {
                    null
                }
                val parsed = WidgetStyle(
                    shape = safeEnum(json.optString("shape", WidgetShape.RECTANGLE.name), WidgetShape.RECTANGLE),
                    presetId = parsedPresetId,
                    bestDisplaySize = bestDisplaySizeForPreset(parsedPresetId),
                    cornerRadiusDp = json.optDouble("cornerRadiusDp", 12.0).toFloat(),
                    backgroundColor = json.optInt("backgroundColor", Color.parseColor("#F5F5F5")),
                    backgroundOpacity = json.optDouble("backgroundOpacity", 1.0).toFloat(),
                    backgroundImagePath = json.optString("backgroundImagePath", "").takeIf { it.isNotEmpty() },
                    secondaryImagePath = json.optString("secondaryImagePath", "").takeIf { it.isNotEmpty() },
                    bgImageScaleMode = safeEnum(json.optString("bgImageScaleMode", ImageScaleMode.CENTER_CROP.name), ImageScaleMode.CENTER_CROP),
                    font = try {
                        val fontStr = json.optString("font", WidgetFont.DEFAULT.name)
                        val mappedFontStr = when (fontStr) {
                            "SERIF" -> "SOURCE_HAN_SERIF"
                            // 旧版本曾用 "SANS_SERIF" 表示系统默认字体，并非思源黑体
                            // （思源黑体的枚举名为 SOURCE_HAN_SANS），这里保持映射到 DEFAULT。
                            "SANS_SERIF" -> "DEFAULT"
                            else -> fontStr
                        }
                        WidgetFont.valueOf(mappedFontStr)
                    } catch (e: Exception) {
                        WidgetFont.DEFAULT
                    },
                    fontSizeSp = json.optDouble("fontSizeSp", 19.0).toFloat(),
                    fontBold = json.optBoolean("fontBold", false),
                    fontItalic = json.optBoolean("fontItalic", false),
                    fontColor = json.optInt("fontColor", Color.parseColor("#333333")),
                    textAlign = json.optString("textAlign", "CENTER"),
                    // 未知值（旧版本/手改数据）一律降级为 CENTER，与旧版排版一致
                    verticalAlign = when (json.optString("verticalAlign", "CENTER").uppercase(Locale.ROOT)) {
                        "TOP" -> "TOP"
                        else -> "CENTER"
                    },
                    shadow = if (json.has("shadow")) {
                        TextShadow.fromJson(json.getJSONObject("shadow"))
                    } else {
                        TextShadow()
                    },
                    // 反序列化新增字段并兼容处理默认值
                    // gradientColors 逐元素尽力解析：数组里混入一个非整型（旧版本/手改数据）
                    // 只丢掉颜色数组这一项，不再让整个 catch 把全份样式替换成默认
                    gradientColors = if (json.has("gradientColors") && !json.isNull("gradientColors")) {
                        runCatching {
                            val arr = json.getJSONArray("gradientColors")
                            List(arr.length()) { arr.getInt(it) }
                        }.getOrNull()
                    } else {
                        null
                    },
                    gradientAngle = json.optDouble("gradientAngle", 45.0).toFloat(),
                    bgBlurRadius = json.optDouble("bgBlurRadius", 0.0).toFloat(),
                    bgScrimAlpha = json.optDouble("bgScrimAlpha", 0.0).toFloat(),
                    showCardShadow = json.optBoolean("showCardShadow", false),
                    cardBorderWidthDp = json.optDouble("cardBorderWidthDp", 0.0).toFloat(),
                    cardBorderColor = json.optInt("cardBorderColor", android.graphics.Color.TRANSPARENT),
                    textureType = json.optString("textureType", "NONE"),
                    authorSignature = if (json.has("authorSignature") && !json.isNull("authorSignature")) {
                        json.getString("authorSignature")
                    } else {
                        null
                    },
                    presetImageResName = if (json.has("presetImageResName") && !json.isNull("presetImageResName")) {
                        json.getString("presetImageResName")
                    } else {
                        null
                    },
                    presetImageResNameSquare = if (json.has("presetImageResNameSquare") && !json.isNull("presetImageResNameSquare")) {
                        json.getString("presetImageResNameSquare")
                    } else {
                        null
                    },
                    lineSpacingMultiplier = json.optDouble("lineSpacingMultiplier", 1.0).toFloat().coerceIn(0.5f, 3.0f),
                    letterSpacing = json.optDouble("letterSpacing", 0.0).toFloat().coerceIn(0f, 20f)
                )
                parsed.caughtUpWithPreset()
                    // 2026-10-24 按产品要求所有组件停用背景渐变 / 背景模糊 / 背景压暗：
                    // 读档一律清零，存档里遗留的取值不再生效（渲染通路与字段保留，仅作
                    // JSON 兼容；预设也已全部不声明这三项）。指纹串仍包含它们，取值恒定
                    // 不影响缩略图缓存命中。
                    .copy(gradientColors = null, bgBlurRadius = 0f, bgScrimAlpha = 0f)
            } catch (e: Exception) {
                DEFAULT
            }
        }

        /**
         * 读档时解析最佳显示尺寸（**不落 JSON** 的派生属性）：
         * 按 presetId 查当前预设定义，预设改了尺寸即对所有已保存/已落桌面的样式生效；
         * 无 presetId 的旧存档与自定义样式按 4×2 兜底。
         */
        private fun bestDisplaySizeForPreset(presetId: String?): WidgetDisplaySize {
            if (presetId == null) return WidgetDisplaySize.WIDE_4X2
            return PRESETS.firstOrNull { it.presetId == presetId }?.bestDisplaySize
                ?: WidgetDisplaySize.WIDE_4X2
        }

        /**
         * 预设改版记录：一款预设被重新设计后，**上一版**的形状与铺图方式。
         *
         * 只用来识别旧存档——当前预设定义里已经不再有这些取值，命中即说明这份存档
         * 来自改版之前。新增一条 = 某款预设改到了「形状 / 铺图方式」这一层，
         * 需要已落桌面的旧组件跟着走（见 [caughtUpWithPreset]）。
         */
        private data class PresetLegacyLook(
            val presetId: String,
            /** 上一版的形状；只作为识别特征，不再被任何预设使用 */
            val shape: WidgetShape,
            /** 上一版的铺图方式；null 表示这次改版没动它，不参与迁移 */
            val bgImageScaleMode: ImageScaleMode? = null
        )

        private val PRESET_LEGACY_LOOKS = listOf(
            // 可爱四小只 2026-10-07 改版：四个头像从「左侧 2×2 网格」的左右分割卡
            // （SPLIT_CARD_HORIZONTAL + 等比完整显示）改成「左下角横排一排」
            // （CUTE_FOUR_KIDS + 拉伸铺满整卡）。presetId 不变，老组件靠这条迁移跟上。
            PresetLegacyLook(
                presetId = "p_cute_four_kids",
                shape = WidgetShape.SPLIT_CARD_HORIZONTAL,
                bgImageScaleMode = ImageScaleMode.CENTER_FIT
            ),
        )

        /**
         * 已下架预设的就近替代款（旧 presetId → 替代预设的 presetId）。
         *
         * 预设从列表删除后，已保存 / 已落桌面的旧样式副本还拿着旧 id：渲染器按存档字段
         * 兜底渲染会得到「隐形卡片 + 悬浮文字」（如萌宠猫咪趴：形状枚举已删、底色透明），
         * 引用到的素材文件也已随下架删除。读档时（[caughtUpWithPreset]）整份换成替代预设，
         * 只保留用户可调的圆角与背景不透明度。
         */
        private val REMOVED_PRESET_FALLBACKS = mapOf(
            // 萌宠猫咪趴、可爱猫咪 2026-10-24 下架 → 同为萌宠主题的毛绒小狗
            "p_pet_cat_nap" to "p_fluffy_dog",
            "p_cute_cat" to "p_fluffy_dog",
            // 信纸 2026-10-24 下架 → 观感最接近的白底居中卡片（纯色圆角，免费款）
            "p_ruled_paper" to "p_pure_round",
            // 2026-11-16 下架：旧组件整份迁移到观感最接近的现有预设，避免素材删除后渲染成透明坏卡
            "p_sky_blue" to "p_pure_round",
            "p_giant_sword" to "p_spring_dog",
            "p_texture_landscape" to "p_pure_round",
            "p_happy_dog" to "p_fluffy_dog",
            "p_panda_bamboo" to "p_pet_park",
            // p_boy_room / p_after_school 原先迁到「青年雕塑」，2026-11-25 青年雕塑下架后
            // 改迁同为 4×4 明信片体例、且同样是免费款的天气盒子
            "p_boy_room" to "p_weather_box",
            "p_postcard_note" to "p_bookshelf",
            "p_v_for_vendetta" to "p_fight_club",
            "p_la_la_land" to "p_fight_club",
            // 2026-11-17 下架：旧组件迁移到同形象家族的现有预设
            "p_fluffy_cat" to "p_fluffy_dog",
            "p_keep_smiling" to "p_pure_round",
            "p_after_school" to "p_weather_box",
            // 时序天空下架后，已保存的试装组件回到免费默认款
            "p_time_sky" to "p_pure_round",
            // 2026-11-25 下架：青年雕塑整款删除（免费身份转给天气盒子），
            // 已落库/已落桌面的旧组件整份换成同为 4×4 明信片、同样免费的天气盒子
            "p_youth_sculpture" to "p_weather_box",
            // 2026-11-27 下架：复古像素 / 蜡笔彩虹框 / 小霸王游戏机 / 可爱Doro
            // 四款连形状、渲染器与素材一起删除，旧组件按观感最近的在售款迁移：
            //  · 复古像素（薄荷绿卡片 + 描边）→ 教室黑板（同为经典行、深色板面 + 描边字）
            //  · 蜡笔彩虹框（框内白纸面）→ 纯色圆角（免费白卡，正文可读性最好）
            //  · 小霸王游戏机（4×4 实物模型 + 屏幕）→ 天气盒子（4×4、免费、屏幕类构图）
            //  · 可爱Doro（4×4 萌宠 + 下方留言板）→ 萌宠乐园（4×4 萌宠花框）
            "p_pixel_retro" to "p_classroom_blackboard",
            "p_crayon_frame" to "p_pure_round",
            "p_subor_console" to "p_weather_box",
            "p_cute_doro" to "p_pet_park",
            // 2026-12-02 下架：记忆港湾整款删除（形状 MEMORY_HARBOR 与素材 memory_harbor
            // 一并删除），旧组件整份迁到同为明信片行、同样是「上半画面 + 下半纸面承载正文」
            // 体例、同默认 4×4 的情意绵绵，正文落点几乎不变。
            "p_memory_harbor" to "p_romantic",
            // 2026-11-29 下架：纸条整款删除（形状 NOTE_SLIP 与素材 note_slip 一并删除），
            // 旧组件整份迁到同为经典行「纸 + 笔」、同画布 2048×1024、同默认 4×2 的复古纸张，
            // 桌面上只差一张纸的观感，正文落点也几乎不变。
            "p_note_slip" to "p_retro_paper",
            // 2026-12-03 下架：太空小狗整款删除（形状 SPACE_DOG 与素材 space_dog 一并删除），
            // 旧组件迁到同为 4×4 透明萌宠花框、中央窗口承载正文的 Q 萌海盗团。
            "p_space_dog" to "p_q_pirate_crew",
            // 2026-12-03 下架：绿色便签整款删除（形状 GREEN_NOTE 与专属代码渲染一并删除），
            // 旧组件迁到同为 4×4 卡片 + 正文区、支持卡面投影与图片容器的卡片分享。
            "p_green_note" to "p_share_card",
            // 2026-12-05 下架：便签 / 波浪 / 得意doro 三款整款删除（形状、渲染器与素材一并删除），
            // 旧组件按观感最近的在售款迁移：
            //  · 便签（「纸 + 笔」横版贴图）→ 复古纸张（同为经典行、2048×1024、默认 4×2）
            //  · 波浪（4×4 图片窗口 + 卡面正文）→ 3 号卡片（同为 4×4、图片窗口 + 下方正文区）
            //  · 得意doro（4×2 左图右文）→ 毛绒小狗（同为萌宠行、左右分割卡）
            "p_sticky_note" to "p_retro_paper",
            "p_wave_photo" to "p_card_no3",
            "p_deyi_doro" to "p_fluffy_dog",
            // 2026-12-03 下架：图嵌分栏整款删除（形状 SPLIT_IMAGE 与素材 split_image_rabbit
            // 一并删除），旧组件迁到同为 4×2 卡面嵌图片容器、正文排在图片右侧的 2 号卡片。
            "p_split_image" to "p_card_no2",
            // 2026-12-03 下架：四款旧明信片插画及其素材一并删除；保留同为 SPLIT_CARD
            // 图文明信片形状的搏击俱乐部，避免旧组件因资源消失变成空卡。
            "p_dawn_sunrise" to "p_fight_club",
            "p_healing_sunset" to "p_fight_club",
            "p_starry_forest" to "p_fight_club",
            "p_breaking_bad" to "p_fight_club",
        )

        /**
         * 预设改版迁移（读档时调用）：把已保存 / 已落桌面的旧样式副本追上当前预设定义。
         *
         * 为什么需要它：`safeEnum` 只兜「字段值已经不合法」（如形状被下架），兜不住
         * 「字段合法但过时」。预设改版后，桌面上的老组件会拿着旧形状去渲染**新素材**——
         * 可爱四小只就是这么坏掉的：存档里还是左右分割卡，素材却已换成头像条。
         *
         * 字段的迁移边界不同，差别就在于**用户能不能自己调**：
         * - **形状**不是用户可调项（界面上没有形状选择器，形状只随预设来），
         *   存档里只要还是上一版的形状，就一定是过时的，直接换成当前预设的形状；
         * - **铺图方式**用户可调，仅在形状尚未迁移且铺图方式仍为旧预设值时追平；
         * - **方版素材字段**（presetImageResNameSquare）用户不可调、又是后加的字段，
         *   旧存档没有它就会在 4×4 上继续用横版素材（纵向拉 76%），从当前预设补齐即可；
         * - **投影 / 描边**（showCardShadow、cardBorderWidthDp、cardBorderColor）用户不可调，
         *   始终以当前预设为准：纯色圆角去掉了这两项之后，桌面上已落位的旧组件读档即跟随，
         *   不会继续带着灰边和 4dp 内缩。
         *
         * 找不到 presetId 对应的预设时：已下架的走 [REMOVED_PRESET_FALLBACKS] 换成替代款，
         * 用户的自定义样式（无 id 或 id 不认识）整体跳过。
         */
        private fun WidgetStyle.caughtUpWithPreset(): WidgetStyle {
            val id = presetId ?: return this
            // 已下架预设：整份换成替代预设，只保留用户可调的圆角与背景不透明度
            REMOVED_PRESET_FALLBACKS[id]?.let { fallbackId ->
                val replacement = PRESETS.firstOrNull { it.presetId == fallbackId }
                    ?: return this
                return replacement.copy(
                    cornerRadiusDp = cornerRadiusDp,
                    backgroundOpacity = backgroundOpacity
                )
            }
            val current = PRESETS.firstOrNull { it.presetId == id } ?: return this
            var out = this.copy(
                showCardShadow = current.showCardShadow,
                cardBorderWidthDp = current.cardBorderWidthDp,
                cardBorderColor = current.cardBorderColor
            )
            PRESET_LEGACY_LOOKS.firstOrNull { it.presetId == id && it.shape == out.shape }?.let { legacy ->
                out = out.copy(shape = current.shape)
                val legacyMode = legacy.bgImageScaleMode
                if (legacyMode != null &&
                    out.bgImageScaleMode == legacyMode &&
                    current.bgImageScaleMode != legacyMode
                ) {
                    out = out.copy(bgImageScaleMode = current.bgImageScaleMode)
                }
            }
            if (out.presetImageResNameSquare == null) {
                out = out.copy(presetImageResNameSquare = current.presetImageResNameSquare)
            }
            // 液态玻璃曾以 0.2 上架、随后下架，现按新设计稿以 0.1 重新上架。
            // 老存档里的 0.2 是旧稿的材质定义，追平到当前预设，避免同一款风格
            // 在桌面与 App 内预览里浓度不一致。
            if (id == "p_liquid_glass" && out.backgroundOpacity == 0.2f) {
                out = out.copy(backgroundOpacity = current.backgroundOpacity)
            }
            // 中华田园犬的底板是 2026-11-27 才加的：此前它的中央窗口完全透壁纸，
            // 预设与存档里的 backgroundColor 都是全透明。底板加进来后，旧存档读档时若底色
            // 仍是全透明，就补成当前预设的白色底板——否则底板上了线、老组件还是正文压壁纸。
            // 只在 alpha == 0 时兜底，用户自己选过实色的存档不动。
            if (current.shape == WidgetShape.CHINESE_RURAL_DOG && Color.alpha(out.backgroundColor) == 0) {
                out = out.copy(backgroundColor = current.backgroundColor)
            }
            return out
        }

        // ── 内置风格目录已拆到 WidgetStyleCatalog（见 WidgetStyleCatalog.kt）──────
        // 这里保留同名入口，调用点无需改动。

        val PRESETS: List<WidgetStyle> get() = WidgetStyleCatalog.PRESETS

        val DEFAULT: WidgetStyle get() = WidgetStyleCatalog.DEFAULT

        fun supportsBackgroundColor(shape: WidgetShape): Boolean =
            WidgetStyleCatalog.supportsBackgroundColor(shape)

        fun hasTextAreaBackground(shape: WidgetShape): Boolean =
            WidgetStyleCatalog.hasTextAreaBackground(shape)

        fun hasSecondaryImageSlot(shape: WidgetShape): Boolean =
            WidgetStyleCatalog.hasSecondaryImageSlot(shape)

        /** 套用预设时是否继承用户当前的背景不透明度（见 [withInheritedUserTuningFrom]） */
        fun inheritsBackgroundOpacity(shape: WidgetShape): Boolean =
            WidgetStyleCatalog.inheritsBackgroundOpacity(shape)

        /** 缩略图是否需要一层壁纸衬托（半透明板身的形状，见 [WidgetStyleCatalog.needsPreviewBackdrop]） */
        fun needsPreviewBackdrop(shape: WidgetShape): Boolean =
            WidgetStyleCatalog.needsPreviewBackdrop(shape)

        fun isProPreset(style: WidgetStyle): Boolean = WidgetStyleCatalog.isProPreset(style)

        /**
         * 风格名（「天气盒子」「萌宠乐园」…），供需要指名道姓提到某一款风格的地方使用。
         *
         * 不要用 `style.shape.displayName` 代替：形状是渲染家族，多款风格共用
         * （`SPLIT_CARD` 一 shape 就对应五款明信片），尺寸提示弹窗曾因此对所有明信片
         * 说同一句「图文明信片」。
         */
        fun presetDisplayName(style: WidgetStyle): String =
            WidgetStyleCatalog.presetDisplayName(style)

        fun presetDisplayNames(): Map<String, String> = WidgetStyleCatalog.presetDisplayNames()

        val ILLUSTRATION_PRESETS: List<Pair<String, String>> get() = WidgetStyleCatalog.ILLUSTRATION_PRESETS

        fun illustrationStyle(resName: String, current: WidgetStyle): WidgetStyle =
            WidgetStyleCatalog.illustrationStyle(resName, current)

        val CLASSIC_PRESETS: List<Pair<String, WidgetStyle>> get() = WidgetStyleCatalog.CLASSIC_PRESETS

        val POSTCARD_LEADING_PRESETS: List<Pair<String, WidgetStyle>> get() = WidgetStyleCatalog.POSTCARD_LEADING_PRESETS

        val POSTCARD_CODE_PRESETS: List<Pair<String, WidgetStyle>> get() = WidgetStyleCatalog.POSTCARD_CODE_PRESETS

        val POSTCARD_RENDERED_PRESETS: List<Pair<String, WidgetStyle>> get() = WidgetStyleCatalog.POSTCARD_RENDERED_PRESETS

        val PET_PRESETS: List<Pair<String, WidgetStyle>> get() = WidgetStyleCatalog.PET_PRESETS
    }
}
