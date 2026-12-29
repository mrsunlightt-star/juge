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
    // 加粗时使用的更重字重文件：句阁宋体为真 Bold，霞鹜文楷为 Medium（上游无 Bold），
    // 两款英文字体为可变字体 wght=700 的 Bold 实例。为空时渲染层继续用
    // Typeface.create(..., BOLD) 合成粗体。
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
    // 2026-12-24 下架「霞鹜新致宋」「霞鹜新晰黑 Screen」（枚举与字体文件一并删除）；
    // 旧存档按字体名读档时找不到对应枚举，会回退为 DEFAULT，其余款式字段保持不变。
    // 枚举名保持 LXGW_WENKAI 不变：旧存档按 name 序列化，改名会让老用户字体选择回退为默认
    // 上游没有 Bold，加粗时使用 Medium 字重（v1.522 同版本子集化）
    LXGW_WENKAI(
        "fonts/LXGWWenKai-Regular.ttf",
        "霞鹜文楷",
        boldFontPath = "fonts/LXGWWenKai-Medium.ttf",
    ),
    MASHAN_ZHENG("fonts/MaShanZheng-Regular.ttf", "毛笔楷书"),
    // 台湾繁体圆体，简体字库覆盖有限（约 5528/8968），冷僻与部分常用简体字会回退系统字体
    JF_OPEN_HUNINN("fonts/JFOpenHuninn-Regular.ttf", "jf open 粉圆"),
    // 以下两款是纯拉丁字体（OFL 1.1，Regular + Bold 子集后合计约 400KB）：只覆盖 ASCII 与西欧字母，
    // 中文金句仍回退系统字体，所以显示名统一带「英文」前缀。
    // 新增枚举一律追加在末尾，保持存档名称与既有枚举顺序稳定；界面展示顺序由
    // [WidgetFont.optionsInDisplayOrder] 统一分组，不依赖枚举声明位置。
    EB_GARAMOND(
        "fonts/EBGaramond-Regular.ttf",
        "英文衬线 Garamond",
        latinOnly = true,
        boldFontPath = "fonts/EBGaramond-Bold.ttf",
    ),
    CAVEAT(
        "fonts/Caveat-Regular.ttf",
        "英文手写 Caveat",
        latinOnly = true,
        boldFontPath = "fonts/Caveat-Bold.ttf",
    ),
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
    BLUE_NOTE("蓝色便签"),
    CLASSROOM_BLACKBOARD("教室黑板"),
    BOOKSHELF("书架"),
    WEATHER_BOX("天气盒子"),
    WINTER_PALACE("雪落宫墙"),
    DEEP_SEA("深海鲸歌"),
    // 春天与小狗：浅色毛绒花框 + 顶部探头小狗、树花与彩纸（整幅抠图素材）
    SPRING_DOG("春天与小狗"),
    // 萌宠乐园：整幅毛毡风插画——粉色花边毛毡框 + 框顶六只毛毡小动物（猫狗兔鼠狐熊猫），
    // 框内奶油毛毡面板放正文。素材原稿是纯白底（同样被压成无 alpha 的 RGB），已抠掉。
    PET_PARK("萌宠乐园"),
    // 蓝色鲸鱼：4×2 萌宠卡——浅灰圆角卡 + #3F7198 描边 + 右下角小鲸鱼，
    // 卡面与描边都烘在素材里（设计稿 250×110），右上/左上留白放正文。
    BLUE_WHALE("蓝色鲸鱼"),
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
    // 拟真报纸风：2048×1024 真透明报纸，四周边缘排着报纸排版文字（围成环），
    // 中央是一大块干净纸面；正文落在环内净空区。
    NEWSPAPER("拟真报纸风"),
    // 画中世界：方形卡面里嵌一块图片容器（含 1px #C9C9C9 描边、圆角 3），图片下方是
    // 文本容器。卡面与文本容器是同一块底色（`backgroundColor` 铺满整卡），
    // 图片容器只承载图片，图片可被用户替换。归类明信片风格、默认 4×4。
    PICTURE_WORLD("画中世界"),
    // 对话：2048×1024 真透明手绘对话气泡（入库已裁掉四周透明画布并补足标准横版画布），
    // 正文落在气泡内胆，左下角尾巴不参与排版。
    // 归类经典风格、默认 4×2。
    DIALOGUE("对话"),
    // 3 号卡片：整块芥末黄卡面 + 上方一条带画框投影的横幅图片容器（可换图），
    // 画面以下整片卡面排正文。设计稿 250×250（`3 号卡片.svg`），卡面底色与图片容器
    // 都由代码绘制，只有容器里的画面是一条素材。归类明信片风格、默认 4×4。
    CARD_NO3("3 号卡片"),
    // 2 号卡片：整块米色卡面 + 左侧一张竖版图片容器（带画框投影、可换图）+ 右下角圆形星标，
    // 正文排在图片右侧。设计稿 250×120（`2 号卡片.svg`，与 4×2 卡面同比例），卡面底色、
    // 图片容器与星标都由代码绘制，只有容器里的画面是一条素材。归类经典风格、默认 4×2。
    CARD_NO2("2 号卡片"),
    // 5 号卡片：整幅蓝调插画（蓝天、草地与仰躺读书的两人）铺满圆角卡面，
    // 设计稿 250×125（`5 号卡片.svg`，与 4×2 同比例），正文落在画面上半的蓝天留白里。
    // 归类经典风格、默认 4×2。
    CARD_NO5("5 号卡片"),
    // 放风筝的小女孩：2048×2048 手绘明信片——深灰底色上，左下角一位白色线稿小女孩
    // 牵着一只风筝，上半留白承载正文。卡面与线稿都在素材里，不铺背景色；
    // 归类明信片风格、默认 4×4。
    KITE_GIRL("放风筝的小女孩"),
    // 你好企鹅：2048×2048 真透明整幅贴图——木框留言板上方趴着两只企鹅与两位女孩，
    // 奶油色板面留白承载正文。卡面、木框、角色与四角螺丝都在素材里，不铺背景色；
    // 归类明信片风格、默认 4×4。
    HELLO_PENGUIN("你好企鹅"),
    // 彩色便签：258×133 设计稿——#2B5B84 蓝底圆角卡 + 左上白色「#1」矢量字形。
    // 卡面与角标都由代码绘制（路线 A），左上角标严格按设计稿字形轮廓还原；
    // 归类经典风格、默认 4×2。
    COLOR_NOTE("彩色便签"),
    // 撕边照片卡：圆角卡面，上半照片的**下边缘就是撕纸线**，下半同色纸面排正文。
    // 照片可替换，撕边由固定种子生成（换图不影响形状）；卡面底色可换。
    // 归类明信片风格、默认 4×4。
    TEAR_PHOTO("撕边照片卡"),
    // 帖文：244×254 设计稿——白色直角方卡上一条「32×33 头像 + 更多菜单」顶部栏，下面是
    // 正文留白，底部一排点赞 / 评论 / 收藏 / 分享矢量图标（1223 稿缩小图标，更多菜单与
    // 评论 / 收藏 / 分享 50% 不透明）。卡面、投影、头像框与图标都由代码绘制，
    // 只有头像是内置位图；1218 稿已移除分隔线。归类明信片风格、默认 4×4。
    POST("帖文"),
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
    // 小猫咪：2048×1024 真透明萌宠横框——奶油色圆角边框 + 右上爪印/鱼骨 +
    // 左下探头橘猫，框内窗口是透明区。由 PetFrameRenderer 在素材下面先铺一层
    // 可换色底板（默认纯白，跟随「文本显示区背景颜色」），再把素材压在最上层。
    // 归类可爱活泼风格、默认 4×2。
    LITTLE_KITTEN("小猫咪"),
    // 暗夜精灵：2048×1024 真透明萌宠横框——深色圆角边框 + 框内自带米色纸面，
    // 左上趴着黑猫、右上挂着铜铃、右侧爪印/小鱼与底部猫须都烘在素材里；
    // 不铺底板，正文直接落在米色纸面上。归类可爱活泼风格、默认 4×2。
    NIGHT_ELF("暗夜精灵"),
    // 落霞与孤鹜齐飞：235×235 设计稿——满幅灰色卡面（#4A4A4A）上方嵌一张横幅照片容器
    // （x 32~208 / y 19~89，直角无描边无投影），容器以下整片卡面排正文。
    // 卡面底色与图片容器里的照片都由代码/资产配合摆位：照片可换，按容器比例 176:70 裁切；
    // 设计稿内嵌的 2176×1088 落日海面照已按容器可见范围裁为 `sunset_postcard`。
    // 归类明信片风格、默认 4×4。
    SUNSET_POSTCARD("落霞与孤鹜齐飞"),
    // 钉钉：252×145 设计稿（`钉钉 1226.svg`）——赭石圆角外框（#B07A4A）里嵌一层浅灰卡面
    // （#F6F6F6），左上角压着一枚红色图钉（矢量 `dingding_pin`），整体带 #B07A4A 72%/σ=1
    // 10% 黑/σ=2 卡面投影（原橙色光晕已去掉）。卡面底色可换，自定义背景图只铺进内卡面；
    // 归类经典风格、默认 4×2。
    DINGDING("钉一下"),
    // 便签：254×129 设计稿（`便签.svg`）——浅黄 #FFF1AB 圆角卡（rx=5），上下两排灰蓝图标
    // （#948E8E，矢量 `note_*`）：左上返回、右上更多、底部清单 / 相机 / 调色板 / 编辑，
    // 卡外带 `dilate 1 / dy=1 / σ=0.5 / 25% 黑` 投影。卡面底色可换，自定义图只铺进卡面；
    // 归类经典风格、默认 4×2。
    NOTE("便签"),
    // 奶油闹钟：4×2 经典风格——左侧一只双铃奶油色小闹钟（奶油色圆角卡 #FFF4DC、
    // #E8C791 内虚线框、右上太阳与云、右下雏菊花枝），右侧留白排正文。
    // 表盘/时针/分针是独立位图素材，桌面由原生 AnalogClock 按系统时间走针
    // （见 layout/widget_clock_layout.xml）；App 预览由 ClockRenderer 画固定 10:10。
    // 归类经典风格、默认 4×2。
    CREAM_CLOCK("奶油闹钟"),
}

/**
 * 组件的**最佳显示尺寸**：App 内预览按它出图，不跟桌面组件的尺寸走。
 *
 * 一款风格只对应一个尺寸——素材/设计稿的原生画布（见 docs/component-style-guide.md §0.1）。
 * 预览位图与预览区高度都由它推导（ui/main/WidgetPreviewPager、ui/PreviewMetrics）。
 * 4×2 与 4×4 同时与 widget_info.xml / widget_info_compact.xml 声明的入口尺寸一致；
 * 4×3 是面向代码/矢量风格的推荐预览尺寸，桌面入口仍由用户把现有组件拉高到 3 行使用。
 */
enum class WidgetDisplaySize(val widthDp: Int, val heightDp: Int) {
    /** 4×2：250×110dp（与紧凑入口 widget_info_compact.xml 的 minWidth/minHeight 一致） */
    WIDE_4X2(250, 110),

    /** 4×3：250×180dp（推荐给不会随高度拉伸变形的代码/矢量风格） */
    WIDE_4X3(250, 180),

    /** 4×4：250×250dp（与主入口 widget_info.xml 的 minWidth/minHeight 一致） */
    SQUARE_4X4(250, 250);

    /** 网格列数（与桌面每格 70dp、头 30dp 的换算一致） */
    val columns: Int get() = (widthDp + 30) / 70

    /** 网格行数（与桌面每格 70dp、头 30dp 的换算一致） */
    val rows: Int get() = (heightDp + 30) / 70

    /** 尺寸标签，如 "4×3"；风格库与尺寸提示共用同一份换算 */
    val label: String get() = "${columns}×$rows"
}

// 图片缩放模式
enum class ImageScaleMode {
    STRETCH, // 拉伸
    CENTER_CROP, // 裁剪铺满（居中裁切）
    CENTER_FIT, // 适应：等比完整显示（空白处保留背景色/透明）
    CENTER_CROP_TOP, // 等比铺满(覆盖)但顶部对齐：顶部主体(如趴着的猫)不裁切，多余高度从底部裁掉
    // 历史值：2026-11-17 前的裁切流程曾把忠实裁切后的用户背景误写成 TILE，
    // 渲染端对「自定义图 + TILE」继续按整幅铺满兼容（见 BgImageRenderer），不真正重复。
    TILE,
    // 真正的自定义背景平铺：按目标区域等比缩小后重复铺满。
    // 独立成新枚举是为了不把旧存档里的 TILE 一并变成重复图案。
    TILE_REPEAT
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
    val cornerRadiusDp: Float = 5f, // 默认圆角 5dp（强制直角形状渲染时仍为 0）
    val backgroundColor: Int = Color.parseColor("#F5F5F5"), // RGB背景颜色
    val backgroundOpacity: Float = 1.0f, // 0.0 - 1.0
    val backgroundImagePath: String? = null, // 自定义背景图路径
    val bgImageScaleMode: ImageScaleMode = ImageScaleMode.CENTER_CROP,
    val font: WidgetFont = WidgetFont.DEFAULT,
    val fontSizeSp: Float = 19f, // 12-48sp
    val fontBold: Boolean = false,
    val fontItalic: Boolean = false,
    val fontColor: Int = Color.parseColor("#333333"), // 字体颜色
    /**
     * 文字背景色（逐行文字底色 / 高亮）。
     *
     * 与「卡片背景色」是两回事：只给正文每一行文字垫一条贴合文字宽度的底条，
     * 不影响卡面。默认全透明 = 不画底色，旧存档没有这个字段时读成透明，
     * 渲染结果与升级前逐像素一致。
     */
    val textBackgroundColor: Int = Color.TRANSPARENT,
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
     * [WidgetDisplaySize.WIDE_4X2]；无素材的全代码风格跟随 App 默认落位 4×2，
     * 其中确认能随高度伸展而不变形的代码/矢量风格可取 [WidgetDisplaySize.WIDE_4X3]。
     *
     * **不落 JSON**：读档时按 presetId 从当前预设定义解析（[bestDisplaySizeForPreset]），
     * 因此预设改尺寸后，已保存、已落桌面的样式立即跟着变，不必重新套用预设；
     * 无 presetId 的旧存档与自定义样式按 4×2 兜底。
     */
    val bestDisplaySize: WidgetDisplaySize = WidgetDisplaySize.WIDE_4X2
) {
    /**
     * 主体四周透明的形状（撕纸/书架）不支持背景色：
     * 统一清空为透明，否则背景色会在主体外围露出一圈包裹卡片。
     */
    fun withoutUnsupportedBackgroundColor(): WidgetStyle =
        if (supportsBackgroundColor(shape)) this else copy(backgroundColor = Color.TRANSPARENT)

    /**
     * 套用预设时把用户当前调好的圆角 / 背景不透明度接过来。
     *
     * 这两项是**用户偏好**，换风格时应当保留（把不透明度调到 70% 的用户，换一款风格还是 70%）。
     */
    fun withInheritedUserTuningFrom(previous: WidgetStyle): WidgetStyle {
        return copy(
            cornerRadiusDp = previous.cornerRadiusDp,
            backgroundOpacity = previous.backgroundOpacity,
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
        append(bgImageScaleMode.name).append('|').append(font.name).append('|')
        append(fontSizeSp).append('|').append(fontBold).append('|').append(fontItalic).append('|')
        append(fontColor).append('|').append(textBackgroundColor).append('|')
        append(textAlign).append('|').append(verticalAlign).append('|')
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
            put("bgImageScaleMode", bgImageScaleMode.name)
            put("font", font.name)
            put("fontSizeSp", fontSizeSp.toDouble())
            put("fontBold", fontBold)
            put("fontItalic", fontItalic)
            put("fontColor", fontColor)
            put("textBackgroundColor", textBackgroundColor)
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
                    cornerRadiusDp = json.optDouble("cornerRadiusDp", 5.0).toFloat(),
                    backgroundColor = json.optInt("backgroundColor", Color.parseColor("#F5F5F5")),
                    backgroundOpacity = json.optDouble("backgroundOpacity", 1.0).toFloat(),
                    backgroundImagePath = json.optString("backgroundImagePath", "").takeIf { it.isNotEmpty() },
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
                    // 旧存档没有这个字段：读成透明（不画文字底色），保持升级前观感
                    textBackgroundColor = json.optInt("textBackgroundColor", Color.TRANSPARENT),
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
            // 一并删除）；原迁到情意绵绵，情意绵绵下架后改迁同为明信片行、同默认 4×4 的深海鲸歌。
            "p_memory_harbor" to "p_deep_sea",
            // 2026-11-29 下架：纸条整款删除（形状 NOTE_SLIP 与素材 note_slip 一并删除），
            // 旧组件整份迁到同为经典行「纸 + 笔」、同画布 2048×1024、同默认 4×2 的拟真报纸风，
            // 桌面上只差一张纸的观感，正文落点也几乎不变。
            "p_note_slip" to "p_newspaper",
            // 2026-12-03 下架：太空小狗整款删除（形状 SPACE_DOG 与素材 space_dog 一并删除），
            // 原迁到同为 4×4 透明萌宠花框的 Q 萌海盗团；海盗团 2026-12-28 下架后改迁萌宠乐园。
            "p_space_dog" to "p_pet_park",
            // 2026-12-28 下架：Q萌海盗团整款删除（预设、形状 Q_PIRATE_CREW、专属窗口几何与素材
            // q_pirate_crew 一并删除），旧组件迁到同为 4×4 萌宠花框的萌宠乐园。
            "p_q_pirate_crew" to "p_pet_park",
            // 2026-12-03 下架：绿色便签整款删除（形状 GREEN_NOTE 与专属代码渲染一并删除）。
            // 原迁到卡片分享；卡片分享下架后改迁同为 4×4、可换底并带图片区与下方正文区的
            // 撕边照片卡。
            "p_green_note" to "p_tear_photo",
            // 2026-12-05 下架：便签 / 波浪 / 得意doro 三款整款删除（形状、渲染器与素材一并删除），
            // 旧组件按观感最近的在售款迁移：
            //  · 便签（「纸 + 笔」横版贴图）→ 拟真报纸风（同为经典行、2048×1024、默认 4×2）
            //  · 波浪（4×4 图片窗口 + 卡面正文）→ 3 号卡片（同为 4×4、图片窗口 + 下方正文区）
            //  · 得意doro（4×2 左图右文）→ 毛绒小狗（同为萌宠行、左右分割卡）
            "p_sticky_note" to "p_newspaper",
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
            // 2026-12-19 与鸿蒙同步下架 9 款（预设、形状、渲染器与素材一并删除）：
            //  · 液态玻璃 → 纯色圆角（不继承 0.1 的玻璃材质浓度，只保留用户可调的圆角）
            //  · 泛黄旧纸 / 复古纸张 → 拟真报纸风（同为经典行、4×2 纸面贴图款）
            //  · 撕边牛皮手账 → 复古手账（同为经典行、4×2 纸张款）
            //  · 夏天的海 → 深海鲸歌（同为明信片行、4×4 画框卡片）
            //  · 夏日荷花 → 雪落宫墙（同为明信片行、4×4 画框卡片）
            //  · 可爱四小只 → 春天与小狗（同为 4×2 萌宠行插画款）
            //  · 春天到了 → 萌宠乐园（同为 4×4 萌宠花框）
            //  · 跨栏小子 → 撕边照片卡（同为 4×4 明信片、上图下文体例）
            "p_liquid_glass" to "p_pure_round",
            "p_yellowed_paper" to "p_newspaper",
            "p_retro_paper" to "p_newspaper",
            "p_niupi_shouzhang" to "p_handbook_tape",
            "p_summer_sea" to "p_deep_sea",
            "p_summer_lotus" to "p_winter_palace",
            "p_cute_four_kids" to "p_spring_dog",
            "p_spring_arrival" to "p_pet_park",
            "p_hurdle_boy" to "p_tear_photo",
            // 2026-12-19 第二批下架 2 款：
            //  · 蓝色便签明信片 → 撕边照片卡（同为 4×4、代码绘制的纸感明信片；梦想之书下架后改迁）
            //  · 卡片分享 → 撕边照片卡（同为 4×4、可换底色并以上下分区承载图片与正文）
            "p_blue_postcard" to "p_tear_photo",
            "p_share_card" to "p_tear_photo",
            // 2026-12-19 下架：信纸整款删除（预设、形状 RULED_LETTER、逐行卡线排版
            // RuledLetterRenderer 与素材 ruled_letter 一并删除），旧组件迁到同为纸面贴图、
            // 文字落在纸上的拟真报纸风。
            "p_ruled_letter" to "p_newspaper",
            // 2026-12-23 下架：胆小者整款删除（预设、形状 TIMID_ONE、专属文字安全区与素材
            // timid_one 一并删除），旧组件迁到同为经典行、4×2 整幅贴图、正文落在中央净空区的
            // 拟真报纸风。
            "p_timid_one" to "p_newspaper",
            // 2026-12-23 下架：1 号卡片整款删除（预设、形状 CARD_NO1、CardNo1Renderer 与素材
            // card_no1 一并删除），旧组件迁到同为经典行、4×2、卡面嵌左侧竖版图片容器 + 右侧
            // 正文区的 2 号卡片。
            "p_card_no1" to "p_card_no2",
            // 2026-12-24 下架 8 款（预设、形状、专用渲染器与素材一并删除）：
            //  · 毛绒森林 → 萌宠乐园（同为 4×4 萌宠花框）
            //  · 梦想之书 → 撕边照片卡（同为 4×4 代码绘制纸感明信片）
            //  · 现代都市 → 放风筝的小女孩（同为 4×4 手绘明信片）
            //  · 情意绵绵 → 深海鲸歌（同为 4×4 上画面 + 下正文纸面明信片）
            //  · 双栏杂志 → 画中世界（同为 4×4 白色卡面嵌图片容器 + 下方正文）
            //  · 恐龙梦想 → 放风筝的小女孩（同为 4×4 手绘明信片）
            //  · 7 天 → 你好企鹅（同为 4×4 整幅贴图明信片）
            //  · 弹窗提醒 → 彩色便签（同为 4×2 代码绘制经典卡片）
            "p_plush_forest" to "p_pet_park",
            "p_dream_book" to "p_tear_photo",
            "p_modern_city" to "p_kite_girl",
            "p_romantic" to "p_deep_sea",
            "p_magazine_split" to "p_picture_world",
            "p_dino_dream" to "p_kite_girl",
            "p_seven_days" to "p_hello_penguin",
            "p_popup_reminder" to "p_color_note",
            // 2026-12-24 下架：「浮动」整款删除（预设、形状 FLOATING_PHOTO、FloatingPhotoRenderer
            // 与素材 floating_photo 一并删除），旧组件迁到同为经典行、4×2、左侧可换图片容器 +
            // 右侧正文区的 2 号卡片。
            "p_floating_photo" to "p_card_no2",
            // 2026-12-27 下架：云朵小羊整款删除（预设、形状 CLOUD_SHEEP、专属障碍块与素材
            // cloud_sheep 一并删除），旧组件迁到同为 4×2 萌宠横框、窗口由代码铺可换色底板的
            // 小猫咪。
            "p_cloud_sheep" to "p_little_kitten",
            // 2026-12-28 下架：小黑整款删除（预设、形状 XIAOHEI、XiaoheiRenderer 与素材
            // xiaohei 一并删除）。旧组件迁到同为经典行、4×2、免费款的纯色圆角，
            // 下架不会让原本免费的用户突然被要求开通会员。
            "p_xiaohei" to "p_pure_round",
        )

        /**
         * 预设改版迁移（读档时调用）：把已保存 / 已落桌面的旧样式副本追上当前预设定义。
         *
         * 为什么需要它：`safeEnum` 只兜「字段值已经不合法」（如形状被下架），兜不住
         * 「预设仍在售但字段缺省」。
         *
         * 字段的迁移边界不同，差别就在于**用户能不能自己调**：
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
                    // 液态玻璃的 0.1 是材质定义而非用户偏好，迁到纯色圆角时不带过去，
                    // 否则新卡几乎全透、看起来像没渲染。
                    backgroundOpacity = if (id == "p_liquid_glass") replacement.backgroundOpacity else backgroundOpacity
                )
            }
            val current = PRESETS.firstOrNull { it.presetId == id } ?: return this
            var out = this.copy(
                showCardShadow = current.showCardShadow,
                cardBorderWidthDp = current.cardBorderWidthDp,
                cardBorderColor = current.cardBorderColor
            )
            if (out.presetImageResNameSquare == null) {
                out = out.copy(presetImageResNameSquare = current.presetImageResNameSquare)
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

        val POSTCARD_LIBRARY_PRESETS: List<Pair<String, WidgetStyle>> get() = WidgetStyleCatalog.POSTCARD_LIBRARY_PRESETS

        val PET_PRESETS: List<Pair<String, WidgetStyle>> get() = WidgetStyleCatalog.PET_PRESETS
    }
}
