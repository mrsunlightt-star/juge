package com.juge.app.data

import android.graphics.Color

/**
 * 内置风格目录：全部预设，以及围绕它们的分类视图与付费判定。
 *
 * 原先是 [WidgetStyle] 的 companion 成员，模型、序列化、商品目录、付费判定挤在同一个
 * 1500 行文件里：改一款预设的配色要滚过序列化代码，改序列化又要滚过 900 行素材定义。
 * 拆出来后 [WidgetStyle] 只剩「数据结构 + JSON 读写」，目录与判定在这里。
 *
 * 对外入口仍是 `WidgetStyle.PRESETS` / `WidgetStyle.isProPreset(...)` 等（companion 里
 * 转发到这里），调用点一个都不用改。
 */
internal object WidgetStyleCatalog {

    // 内置风格预设
    // 每条都带一个手写的固定 presetId（如 p_pure_round）作为身份标识：套用后随 copy() 保留，
    // 付费判定依据身份而不是字段值（字段匹配可被"改一个字段"绕过），也不依赖列表位置。
    val PRESETS: List<WidgetStyle> = listOf(
        // 免费预设，同时是 App 的默认样式（[DEFAULT] 直接复用这一条）
        WidgetStyle(
            presetId = "p_pure_round",
            bestDisplaySize = WidgetDisplaySize.WIDE_4X2, // 无素材：跟随 App 默认落位 4×2
            shape = WidgetShape.RECTANGLE,
            cornerRadiusDp = 12f,
            backgroundColor = Color.parseColor("#FFFFFF"),
            fontColor = Color.parseColor("#1F2937"),
            font = WidgetFont.DEFAULT,
            fontSizeSp = 19f,
            fontBold = false,
            // 不加投影/描边：纯白卡面直接铺到组件边缘（投影还会带 4dp 内缩，
            // 描边会把白边压成灰边，看起来就不是纯白了）
            textAlign = "CENTER"
        ), // 0. 纯色圆角 (免费)
        WidgetStyle(
            presetId = "p_torn_paper",
            bestDisplaySize = WidgetDisplaySize.WIDE_4X2,
            shape = WidgetShape.TORN_PAPER, // 拟物撕纸
            cornerRadiusDp = 16f,
            backgroundColor = Color.parseColor("#E2EAD8"),
            fontColor = Color.parseColor("#5E6852"),
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 19f,
            textureType = "PAPER",
            authorSignature = "—— 撕纸手账"
        ), // 4. 拟物撕纸风格 (PRO)
        WidgetStyle(
            presetId = "p_handbook_tape",
            bestDisplaySize = WidgetDisplaySize.WIDE_4X2,
            shape = WidgetShape.HANDBOOK_TAPE, // 手账胶带
            cornerRadiusDp = 12f,
            backgroundColor = Color.parseColor("#FCF6E5"),
            fontColor = Color.parseColor("#8A6F4E"),
            font = WidgetFont.LXGW_WENKAI,
            fontBold = true,
            // 原先有一条 1.5dp 的米色描边（#DCD0BA）。描边改为「只画在卡面内」之后，
            // 它从"半条压在卡上、半条压在壁纸上"变成整条实心落在卡面上，可见宽度翻倍，
            // 在桌面上显成卡片外一圈浅色带。这层厚度感本来也不是必需的，直接去掉，卡片更干净。
            cardBorderWidthDp = 0f,
            authorSignature = "—— 手账心情"
        ), // 5. 复古手账风格 (PRO)
        WidgetStyle(
            presetId = "p_fight_club",
            bestDisplaySize = WidgetDisplaySize.SQUARE_4X4, // 明信片行按 4×4 设计：实景照片在 4×4 的图区里只裁 16%、4×2 下要裁掉 47%
            shape = WidgetShape.SPLIT_CARD,
            backgroundColor = Color.WHITE,
            font = WidgetFont.LXGW_WENKAI,
            fontColor = Color.parseColor("#374151"),
            authorSignature = "—— 搏击俱乐部",
            presetImageResName = "boji_julebu"
        ), // 21. 搏击俱乐部风格 (PRO)
        // 新风格：经典左右分割（会员专属）
        WidgetStyle(
            presetId = "p_fluffy_dog",
            bestDisplaySize = WidgetDisplaySize.WIDE_4X2,
            shape = WidgetShape.SPLIT_CARD_HORIZONTAL,
            backgroundColor = Color.WHITE,
            font = WidgetFont.LXGW_WENKAI,
            fontColor = Color.parseColor("#374151"),
            authorSignature = "—— 毛绒小狗",
            presetImageResName = "fluffy_dog"
        ), // 毛绒小狗 (PRO)
        // 羽毛信纸 (PRO)：信纸即卡片(信纸外透明透桌面)，文字落信纸内部
        WidgetStyle(
            presetId = "p_feather_letter",
            bestDisplaySize = WidgetDisplaySize.WIDE_4X2, // 横版素材 2051×1313：4×2 下等比铺满，横向只多铺约 45%
            shape = WidgetShape.FEATHER_LETTER,
            cornerRadiusDp = 8f,
            backgroundColor = android.graphics.Color.TRANSPARENT, // 信纸外透明
            backgroundOpacity = 1f,
            backgroundImagePath = null,
            bgImageScaleMode = ImageScaleMode.STRETCH, // 信纸图铺满卡片区
            font = WidgetFont.SOURCE_HAN_SERIF,
            fontSizeSp = 20f,
            fontColor = Color.parseColor("#5C4A3A"), // 信纸上的深褐色文字
            textAlign = "CENTER",
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            presetImageResName = "feather_letter",
            authorSignature = "—— 羽毛信纸"
        ), // 29. 羽毛信纸 (PRO)

        // 蓝色便签 (PRO)：SVG 设计稿还原 — #43A8F0 蓝底圆角 + 顶部 NOTE + 右上信息钮 + 底部米白手写签条
        WidgetStyle(
            presetId = "p_blue_note",
            bestDisplaySize = WidgetDisplaySize.WIDE_4X2, // 设计稿 578×363（横版）：NOTE 区与底部签条按它的比例现画
            shape = WidgetShape.BLUE_NOTE,
            cornerRadiusDp = 16f,
            backgroundColor = Color.parseColor("#43A8F0"),
            backgroundOpacity = 1f,
            font = WidgetFont.DEFAULT,
            fontSizeSp = 19f,
            fontColor = Color.WHITE,
            textAlign = "CENTER",
            fontBold = false,
            cardBorderWidthDp = 0f,
            authorSignature = "—— 蓝色便签"
        ), // 32. 蓝色便签 (PRO)
        // 教室黑板 (PRO)：黑板即卡片，粉笔白字写在绿色板面上
        WidgetStyle(
            presetId = "p_classroom_blackboard",
            bestDisplaySize = WidgetDisplaySize.WIDE_4X2, // 横版素材 2048×931（2.2:1）
            shape = WidgetShape.CLASSROOM_BLACKBOARD,
            cornerRadiusDp = 8f,
            backgroundColor = android.graphics.Color.TRANSPARENT,
            backgroundOpacity = 1f,
            backgroundImagePath = null,
            bgImageScaleMode = ImageScaleMode.STRETCH,
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 20f,
            fontColor = Color.parseColor("#F2F4EE"),
            textAlign = "CENTER",
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            presetImageResName = "classroom_blackboard",
            authorSignature = "—— 教室黑板"
        ), // 36. 教室黑板 (PRO)
        // 书香书架 (PRO)：书架本身就是组件——顶部一排彩色书脊立在横板上，底部米色摘录面板承载正文。
        // 四周保持透明（无底色/描边/投影），摘录面板与文字区域一起随组件尺寸缩放
        WidgetStyle(
            presetId = "p_bookshelf",
            bestDisplaySize = WidgetDisplaySize.SQUARE_4X4, // 设计为 4×3：比 4×2 更接近方形，书架多一排、正文放得下
            shape = WidgetShape.BOOKSHELF,
            cornerRadiusDp = 0f,
            backgroundColor = Color.TRANSPARENT,
            backgroundOpacity = 1f,
            backgroundImagePath = null,
            bgImageScaleMode = ImageScaleMode.STRETCH,
            font = WidgetFont.DEFAULT,
            fontSizeSp = 18f,
            fontColor = Color.parseColor("#2B2B2B"),
            textAlign = "LEFT",
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            authorSignature = "—— 书香书架"
        ), // 37. 书香书架 (PRO)
        // 毛绒森林 (PRO)：毛绒粉边卡片 + 顶部小树蘑菇，正文落在奶油色毛绒面板内
        WidgetStyle(
            presetId = "p_plush_forest",
            bestDisplaySize = WidgetDisplaySize.SQUARE_4X4, // 方版素材已交付（1536×1536）：4×4 上不再把 1.75 的横版纵向拉 76%
            shape = WidgetShape.PLUSH_FOREST,
            cornerRadiusDp = 0f,
            backgroundColor = Color.TRANSPARENT,
            backgroundOpacity = 1f,
            backgroundImagePath = null,
            bgImageScaleMode = ImageScaleMode.STRETCH,
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 18f,
            fontColor = Color.parseColor("#6B4A34"),
            textAlign = "CENTER",
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            presetImageResName = "plush_forest",
            // 方版（4×4）：真透明底 1:1 图，避免 1.75 的横版在 4×4 上被纵向拉 76%
            presetImageResNameSquare = "plush_forest_square",
            authorSignature = "—— 毛绒森林"
        ), // 40. 毛绒森林 (PRO)
        // 天气盒子 (免费)：白色盒体正面挖出一个内凹的方形小腔，腔底是蓝天微缩城市
        // （云/太阳/楼群），腔体四周留白即正文区。盒体、腔体内凹的暗角与高光全部由
        // 渲染器按当前组件尺寸现算，素材只是腔底那一块画面，因此 4×2 / 4×4 都不会拉伸。
        WidgetStyle(
            presetId = "p_weather_box",
            bestDisplaySize = WidgetDisplaySize.SQUARE_4X4, // 明信片行按 4×4 设计：腔体在上、正文在下
            shape = WidgetShape.WEATHER_BOX,
            cornerRadiusDp = 20f,
            backgroundColor = Color.parseColor("#FFFFFF"), // 盒面：白，可跟随「背景颜色」自定义
            backgroundOpacity = 1f,
            backgroundImagePath = null,
            // 腔底素材按原比例完整显示，两侧余量由盒面白色兜住，不会裁掉云和楼
            bgImageScaleMode = ImageScaleMode.CENTER_FIT,
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 18f,
            fontColor = Color.parseColor("#3A4757"), // 冷灰蓝：与腔底蓝天同一色温
            textAlign = "CENTER",
            cardBorderWidthDp = 0f,
            presetImageResName = "weather_box_cavity",
            authorSignature = "—— 天气盒子"
        ), // 49. 天气盒子 (免费)
        // 雪落宫墙 (PRO)：整卡米色卡纸，木框雪景宫墙照片按真实比例摆在上方，
        // 梅枝贴右下角。相框带羽化米边，梅枝是真透明抠图，卡纸底色由
        // 「背景颜色」绘制（默认米白），文字落在相框下方的留白带。
        WidgetStyle(
            presetId = "p_winter_palace",
            bestDisplaySize = WidgetDisplaySize.SQUARE_4X4, // 明信片行按 4×4 设计：画框在上、正文在下
            shape = WidgetShape.WINTER_PALACE,
            cornerRadiusDp = 16f,
            backgroundColor = Color.parseColor("#EEE6E2"), // 米色卡纸，与素材羽化边同色
            backgroundOpacity = 1f,
            backgroundImagePath = null,
            bgImageScaleMode = ImageScaleMode.CENTER_FIT,
            font = WidgetFont.SOURCE_HAN_SERIF,
            fontSizeSp = 16f,
            fontColor = Color.parseColor("#6B5748"), // 暖棕题字：压米色卡纸，与宫墙红同暖调
            textAlign = "CENTER",
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            textureType = "PAPER", // 卡纸的细颗粒：与素材羽化边的纸纹衔接
            presetImageResName = "winter_frame",
            authorSignature = "—— 雪落宫墙"
        ), // 50. 雪落宫墙 (PRO)
        // 深海鲸歌 (PRO)：整卡白蓝卡纸，木框日光海面照片按真实比例摆上方，
        // 鲸影淡入右下角。与雪落宫墙共用「画框卡片」分层渲染：
        // 相框带羽化卡纸边，鲸影是真透明抠图，文字落在相框下方整幅留白带。
        WidgetStyle(
            presetId = "p_deep_sea",
            bestDisplaySize = WidgetDisplaySize.SQUARE_4X4, // 明信片行按 4×4 设计：画框在上、正文在下
            shape = WidgetShape.DEEP_SEA,
            cornerRadiusDp = 16f,
            backgroundColor = Color.parseColor("#E5E5F8"), // 白蓝卡纸，与素材羽化边同色
            backgroundOpacity = 1f,
            backgroundImagePath = null,
            bgImageScaleMode = ImageScaleMode.CENTER_FIT,
            font = WidgetFont.SOURCE_HAN_SERIF,
            fontSizeSp = 16f,
            fontColor = Color.parseColor("#33475E"), // 深海蓝题字：压白蓝卡纸
            textAlign = "CENTER",
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            presetImageResName = "deepsea_frame",
            authorSignature = "—— 深海鲸歌"
        ), // 51. 深海鲸歌 (PRO)
        // 春天与小狗 (PRO)：2176×1088 真透明萌宠花框，浅色毛绒边框内是白色正文面板；
        // 顶部小狗、左侧毛绒树与花丛、右下角小人都烘在素材里。
        // 素材原生 4:2，整幅 STRETCH 铺满；框外透明，所以不铺背景色、强制直角。
        WidgetStyle(
            presetId = "p_spring_dog",
            bestDisplaySize = WidgetDisplaySize.WIDE_4X2, // 产品要求：默认 4:2
            shape = WidgetShape.SPRING_DOG,
            cornerRadiusDp = 0f,
            backgroundColor = Color.TRANSPARENT,
            backgroundOpacity = 1f,
            backgroundImagePath = null,
            bgImageScaleMode = ImageScaleMode.STRETCH,
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 18f,
            fontColor = Color.parseColor("#4D5C3F"),
            textAlign = "CENTER",
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            presetImageResName = "spring_dog",
            authorSignature = "—— 春天与小狗"
        ), // 54. 春天与小狗 (PRO)
        // 萌宠乐园 (PRO)：整幅毛毡风插画——粉色花边毛毡框 + 框顶六只毛毡小动物，框内奶油面板放正文。
        // 素材比例 1.757:1，与「毛绒森林」「春天与小狗」同一套语言，同样 STRETCH 铺满。
        // 框外已抠成透明（透出壁纸），所以不设背景色、也不跟随外框圆角。
        WidgetStyle(
            presetId = "p_pet_park",
            bestDisplaySize = WidgetDisplaySize.SQUARE_4X4, // 方版素材已交付（1536×1536）；产品明确：萌宠乐园的最佳显示尺寸是 4:4
            shape = WidgetShape.PET_PARK,
            cornerRadiusDp = 12f,
            backgroundColor = android.graphics.Color.TRANSPARENT,
            backgroundOpacity = 1f,
            backgroundImagePath = null,
            bgImageScaleMode = ImageScaleMode.STRETCH,
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 18f,
            fontColor = Color.parseColor("#7A5A55"), // 暖棕题字：压奶油毛毡面，与粉框同暖调
            textAlign = "CENTER",
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            presetImageResName = "pet_park",
            // 方版（4×4）：用户按 2048×2048 规格另出的一张真透明底方图。
            // 有了它，4×4 上不再把 1.757 的横版纵向拉 76%，毛毡小动物保持本来比例。
            presetImageResNameSquare = "pet_park_square",
            authorSignature = "—— 萌宠乐园"
        ), // 61. 萌宠乐园 (PRO)
        // 蓝色鲸鱼 (PRO)：4×2 萌宠卡——浅灰圆角卡 + #4998CD 描边 + 右下角小鲸鱼。
        // 设计稿 250×110，卡面/描边/鲸鱼都烘在 2048×1024 素材里；
        // 白框与描边本身是圆角，形状强制 0 圆角避免管线再把卡角切一刀。
        WidgetStyle(
            presetId = "p_blue_whale",
            bestDisplaySize = WidgetDisplaySize.WIDE_4X2, // 产品要求：默认 4:2
            shape = WidgetShape.BLUE_WHALE,
            cornerRadiusDp = 0f, // 设计稿的圆角在素材里；形状同时强制 0 圆角
            backgroundColor = android.graphics.Color.TRANSPARENT,
            backgroundOpacity = 1f,
            backgroundImagePath = null,
            bgImageScaleMode = ImageScaleMode.STRETCH,
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 18f,
            fontColor = Color.parseColor("#2F5D7A"), // 深蓝灰：与 #4998CD 描边同调
            textAlign = "CENTER",
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            presetImageResName = "blue_whale",
            authorSignature = "—— 蓝色鲸鱼"
        ), // 68. 蓝色鲸鱼 (PRO)
        // Q萌海盗团 (PRO)：2048×2048 真透明萌宠花框，中央透明窗口由代码补浅色承托。
        WidgetStyle(
            presetId = "p_q_pirate_crew",
            bestDisplaySize = WidgetDisplaySize.SQUARE_4X4, // 产品要求：默认 4:4
            shape = WidgetShape.Q_PIRATE_CREW,
            cornerRadiusDp = 0f,
            backgroundColor = android.graphics.Color.TRANSPARENT,
            bgImageScaleMode = ImageScaleMode.STRETCH,
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 18f,
            fontColor = Color.parseColor("#4A3027"),
            textAlign = "CENTER",
            presetImageResName = "q_pirate_crew",
            authorSignature = "—— Q萌海盗团"
        ),
        // 中华田园犬 (PRO)：2176×1088 真透明萌宠花框，黄色骨头/爪印边框 + 顶部探头小狗。
        // 中央窗口原本直接透出壁纸，正文压在桌面壁纸上很难读——现在由 PetFrameRenderer
        // 在窗口内先铺一层底板、素材随后压在最上层，底板颜色跟随「文本显示区背景颜色」，
        // 默认白色。背景色只作用于窗口内部，边框外不会露出方角色块。
        WidgetStyle(
            presetId = "p_chinese_rural_dog",
            bestDisplaySize = WidgetDisplaySize.WIDE_4X2, // 产品要求：默认 4:2
            shape = WidgetShape.CHINESE_RURAL_DOG,
            cornerRadiusDp = 0f,
            backgroundColor = Color.WHITE, // 文本显示区底板：默认白色，可换色
            bgImageScaleMode = ImageScaleMode.STRETCH,
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 18f,
            fontColor = Color.parseColor("#5A3B1F"),
            textAlign = "CENTER",
            presetImageResName = "chinese_rural_dog",
            authorSignature = "—— 中华田园犬"
        ),
        // 熊猫宝宝 (PRO)：2176×1088 真透明萌宠花框，竹框内自带米色纸面。
        WidgetStyle(
            presetId = "p_panda_baby",
            bestDisplaySize = WidgetDisplaySize.WIDE_4X2, // 产品要求：默认 4:2
            shape = WidgetShape.PANDA_BABY,
            cornerRadiusDp = 0f,
            backgroundColor = android.graphics.Color.TRANSPARENT,
            bgImageScaleMode = ImageScaleMode.STRETCH,
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 18f,
            fontColor = Color.parseColor("#3F4E2F"),
            textAlign = "CENTER",
            presetImageResName = "panda_baby",
            authorSignature = "—— 熊猫宝宝"
        ),
        // 极速 (PRO)：1872×878 真透明赛车仪表框（已裁掉原画布透明外圈，避免桌面主体偏小），
        // 顶部车模/方向盘与右下角车手都在素材里；中央浅色面板承载正文，默认 4×2。
        WidgetStyle(
            presetId = "p_speed",
            bestDisplaySize = WidgetDisplaySize.WIDE_4X2, // 产品要求：默认 4:2
            shape = WidgetShape.SPEED,
            cornerRadiusDp = 0f,
            backgroundColor = Color.TRANSPARENT,
            bgImageScaleMode = ImageScaleMode.STRETCH,
            font = WidgetFont.SOURCE_HAN_SANS,
            fontSizeSp = 18f,
            fontBold = true,
            fontColor = Color.parseColor("#202833"),
            textAlign = "CENTER",
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            presetImageResName = "speed",
            authorSignature = "—— 极速"
        ),
        // 极速机车 (PRO)：1715×862 真透明摩托车仪表框（同样裁掉透明外圈），
        // 顶部奖杯/摩托车与四周赛车装饰都在素材里；与极速共用仪表框文字安全区，默认 4×2。
        WidgetStyle(
            presetId = "p_speed_motorcycle",
            bestDisplaySize = WidgetDisplaySize.WIDE_4X2,
            shape = WidgetShape.SPEED,
            cornerRadiusDp = 0f,
            backgroundColor = Color.TRANSPARENT,
            bgImageScaleMode = ImageScaleMode.STRETCH,
            font = WidgetFont.SOURCE_HAN_SANS,
            fontSizeSp = 18f,
            fontBold = true,
            fontColor = Color.parseColor("#202833"),
            textAlign = "CENTER",
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            presetImageResName = "speed_motorcycle",
            authorSignature = "—— 极速机车"
        ),
        // 大眼猫咪 (PRO)：2176×1088 真透明毛绒花框，粉色卡面左侧留白、右侧大眼猫咪。
        // 素材原生 4:2，整幅 STRETCH 铺满；框外透明，所以不铺背景色、强制直角。
        WidgetStyle(
            presetId = "p_big_eye_cat",
            bestDisplaySize = WidgetDisplaySize.WIDE_4X2, // 产品要求：默认 4:2
            shape = WidgetShape.BIG_EYE_CAT,
            cornerRadiusDp = 0f,
            backgroundColor = Color.TRANSPARENT,
            bgImageScaleMode = ImageScaleMode.STRETCH,
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 18f,
            fontColor = Color.parseColor("#6B3F4A"),
            textAlign = "CENTER",
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            presetImageResName = "big_eye_cat",
            authorSignature = "—— 大眼猫咪"
        ),
        // 拟真报纸风 (PRO)：2048×1024 真透明报纸。报纸排版文字沿四周边缘围成一圈，
        // 中央留出大块干净纸面承载正文。
        // 素材原生 2:1，整幅 STRETCH 铺满 4×2 零变形；不铺底色、强制直角。
        WidgetStyle(
            presetId = "p_newspaper",
            bestDisplaySize = WidgetDisplaySize.WIDE_4X2, // 产品要求：默认 4:2
            shape = WidgetShape.NEWSPAPER,
            cornerRadiusDp = 0f,
            backgroundColor = Color.TRANSPARENT,
            bgImageScaleMode = ImageScaleMode.STRETCH,
            font = WidgetFont.SOURCE_HAN_SERIF,
            fontSizeSp = 18f,
            fontColor = Color.parseColor("#2E2A24"), // 近黑棕：压在泛黄报纸上
            textAlign = "CENTER",
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            presetImageResName = "newspaper",
            authorSignature = "—— 拟真报纸风"
        ),
        // 画中世界 (PRO)：设计稿 250×250（`句阁设计素材/画中世界.svg`）。
        // 卡面是白色圆角卡片，卡面里嵌一块图片容器（1px #C9C9C9 描边、圆角 3），
        // 图片容器下方整幅是文本容器——两者与卡面同一块底色，`backgroundColor` 换色时
        // 一起变（图片容器内部只放图片，不会被底色盖掉）。
        // 内置素材 `picture_world` 是插图窗口内容（1536×1144，比例与图片容器一致），
        // 由 PictureWorldRenderer 铺进容器；用户换自定义图时按容器比例裁切。
        WidgetStyle(
            presetId = "p_picture_world",
            bestDisplaySize = WidgetDisplaySize.SQUARE_4X4, // 产品要求：默认 4:4
            shape = WidgetShape.PICTURE_WORLD,
            cornerRadiusDp = 10f, // 设计稿卡面圆角 10 / 250
            backgroundColor = Color.WHITE, // 卡面 + 文本容器同一块底色，默认白
            backgroundOpacity = 1f,
            bgImageScaleMode = ImageScaleMode.STRETCH, // 素材比例已对齐图片容器，直接铺满
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 17f,
            fontColor = Color.parseColor("#3F4A56"), // 冷灰蓝：压在白色文本容器上
            textAlign = "CENTER",
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            presetImageResName = "picture_world",
            authorSignature = "—— 画中世界"
        ),
        // 现代都市 (PRO)：2048×2048 真透明手绘城市卡。上半是城市线稿，
        // 下半是素材自带的空白正文框；整幅 STRETCH 铺满 4×4，不铺底色、不叠加代码投影。
        WidgetStyle(
            presetId = "p_modern_city",
            bestDisplaySize = WidgetDisplaySize.SQUARE_4X4, // 产品要求：默认 4:4
            shape = WidgetShape.MODERN_CITY,
            cornerRadiusDp = 0f,
            backgroundColor = Color.TRANSPARENT,
            bgImageScaleMode = ImageScaleMode.STRETCH,
            font = WidgetFont.SOURCE_HAN_SANS,
            fontSizeSp = 18f,
            fontColor = Color.parseColor("#303236"),
            textAlign = "CENTER",
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            presetImageResName = "modern_city",
            authorSignature = "—— 现代都市"
        ),
        // 对话 (PRO)：2048×1024 真透明手绘对话气泡（入库已裁掉四周透明画布并补足标准横版画布）。
        // 气泡内胆留白承载正文，
        // 左下角尾巴与手绘阴影都在素材里；整幅 STRETCH 铺满 4×2。
        WidgetStyle(
            presetId = "p_dialogue",
            bestDisplaySize = WidgetDisplaySize.WIDE_4X2, // 产品要求：默认 4:2
            shape = WidgetShape.DIALOGUE,
            cornerRadiusDp = 0f,
            backgroundColor = Color.TRANSPARENT,
            bgImageScaleMode = ImageScaleMode.STRETCH,
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 18f,
            fontColor = Color.parseColor("#332F29"),
            textAlign = "CENTER",
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            presetImageResName = "dialogue",
            authorSignature = "—— 对话"
        ),
        // 情意绵绵 (PRO)：2048×2048 真透明纸雕明信片。夜景人物与米色纸面都在素材里，
        // 正文落在下半纸面；不铺底色、不叠加代码投影。
        WidgetStyle(
            presetId = "p_romantic",
            bestDisplaySize = WidgetDisplaySize.SQUARE_4X4, // 产品要求：默认 4:4
            shape = WidgetShape.ROMANTIC,
            cornerRadiusDp = 0f,
            backgroundColor = Color.TRANSPARENT,
            bgImageScaleMode = ImageScaleMode.STRETCH,
            font = WidgetFont.SOURCE_HAN_SERIF,
            fontSizeSp = 18f,
            fontColor = Color.parseColor("#4F3B2D"),
            textAlign = "CENTER",
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            presetImageResName = "romantic",
            authorSignature = "—— 情意绵绵"
        ),
        // 双栏杂志 (PRO)：设计稿 250×250（`双栏杂志.svg`，与 4×4 卡面同比例）。
        // 直角白卡上并排两扇图片窗口：左窗 x 6~121 / y 7~137 铺照片（用户可换图，
        // 按窗口比例 0.885 裁切），右窗 x 130~245 固定铺设计稿那条老鹰线稿（`magazine_art`）；
        // 两窗之间留 9px 白隙，无描边、无圆角。窗口下方 y 137~250 的整块白卡排正文。
        // 卡面、窗口与分栏全部由代码绘制，走 CARD_WINDOW 家族；设计稿没有阴影滤镜，
        // 不声明投影、不内缩。归类明信片风格、默认 4×4。
        WidgetStyle(
            presetId = "p_magazine_split",
            bestDisplaySize = WidgetDisplaySize.SQUARE_4X4, // 产品要求：默认 4:4
            shape = WidgetShape.MAGAZINE_SPLIT,
            cornerRadiusDp = 0f, // 设计稿是直角满幅白卡
            backgroundColor = Color.WHITE,
            backgroundOpacity = 1f,
            // 素材比例已对齐左窗（973×1100 ≈ 0.885），直接铺满即不裁不拉伸
            bgImageScaleMode = ImageScaleMode.STRETCH,
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 17f,
            fontColor = Color.parseColor("#2F2F2F"), // 深灰：压在白色正文区上
            textAlign = "CENTER",
            // 版式是「图在上、字紧贴图排」：默认居中会让两行字悬浮在卡片正中，
            // 窗口下沿与正文之间空出近 19% 的白（4×4 上约 210px），看起来像断层。
            // 顶部对齐后正文从安全区顶端起排，短句贴住窗口下方，长句仍向下折行。
            verticalAlign = "TOP",
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            presetImageResName = "magazine_photo",
            authorSignature = "—— 双栏杂志"
        ),
        // 3 号卡片 (PRO)：设计稿 250×250（`3 号卡片.svg`，与 4×4 卡面同比例）。
        // 整卡芥末黄 #F7B12E（圆角 5 / 250，满幅铺满组件），上方嵌一条图片容器
        // （x 1.6%~98.8% / y 3.6%~50%，圆角 5，无描边），容器按设计稿挂 dy=2 / σ=1 / 25% 黑
        // 的画框投影——投影只包住容器矩形，所以走 `CardNo3Renderer.WINDOW_SHADOW`，
        // 不进 `ShapeTraits.DESIGN_CARD_SHADOWS`（那是整卡投影）。
        // 画面以下整片卡面排正文；卡面底色**整卡可换**（图片容器里的图可被用户替换，
        // 按容器比例 2.095 裁切）。走 CARD_WINDOW 家族，容器画法共用 CardWindowRenderer。
        // 归类明信片风格、默认 4×4。
        WidgetStyle(
            presetId = "p_card_no3",
            bestDisplaySize = WidgetDisplaySize.SQUARE_4X4, // 产品要求：默认 4:4
            shape = WidgetShape.CARD_NO3,
            cornerRadiusDp = 5f, // 设计稿卡面圆角 5 / 250
            backgroundColor = Color.parseColor("#F7B12E"), // 设计稿卡面底色，整卡可换
            backgroundOpacity = 1f,
            // 素材比例已对齐图片容器（2048×978 ≈ 2.094），直接铺满即不裁不拉伸
            bgImageScaleMode = ImageScaleMode.STRETCH,
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 17f,
            fontColor = Color.parseColor("#3A2B12"), // 深棕：压在芥末黄卡面上，与底色同暖调
            textAlign = "CENTER",
            // 版式是「图在上、字紧贴图排」：居中会让正文悬浮在卡面正中，
            // 图片下沿与第一行之间空出近 20% 的黄。顶部对齐后正文从安全区顶端起排。
            verticalAlign = "TOP",
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            presetImageResName = "card_no3",
            authorSignature = "—— 3 号卡片"
        ),
        // 2 号卡片 (PRO)：设计稿 250×120（`2 号卡片.svg`，与 4×2 卡面同比例）。
        // 整卡米色 #F8E8CE（圆角 5 / 120，满幅铺满组件），左侧嵌一张竖版图片容器
        // （x 2%~39.6% / y 4.2%~95.8%，圆角 5，无描边），容器按设计稿挂
        // dx=2 / dy=2 / σ=1 / 25% 黑 的画框投影——投影只包住容器矩形，所以走
        // `CardNo2Renderer.WINDOW_SHADOW`，不进 `ShapeTraits.DESIGN_CARD_SHADOWS`（那是整卡投影）。
        // 右下角另有设计稿那枚圆形星标（1px #CAC4D0 圆环 + 矢量星，`card_no2_badge`）；
        // 正文排在容器右侧、星标上方。卡面底色**整卡可换**，容器里的图可被用户替换
        // （按容器比例 0.855 裁切）。走 CARD_WINDOW 家族，容器画法共用 CardWindowRenderer。
        // 归类经典风格、默认 4×2。
        WidgetStyle(
            presetId = "p_card_no2",
            bestDisplaySize = WidgetDisplaySize.WIDE_4X2, // 产品要求：默认 4:2
            shape = WidgetShape.CARD_NO2,
            cornerRadiusDp = 5f, // 设计稿卡面圆角 5 / 120
            backgroundColor = Color.parseColor("#F8E8CE"), // 设计稿米色卡面，整卡可换
            backgroundOpacity = 1f,
            // 素材比例已对齐图片容器（1313×1536 ≈ 0.855），直接铺满即不裁不拉伸
            bgImageScaleMode = ImageScaleMode.STRETCH,
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 17f,
            fontColor = Color.parseColor("#463A2B"), // 深棕：压在米色卡面上，星标同色一起变
            textAlign = "CENTER",
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            presetImageResName = "card_no2",
            authorSignature = "—— 2 号卡片"
        ),
        // 恐龙梦想 (PRO)：设计稿 250×250（`恐龙梦想.svg`，与 4×4 卡面同比例）。
        // 整幅是一张手绘明信片：最外层不透明粉底（#F485A1）+ 上方米色留言面板
        // （#EDE1E1，x 9~241 / y 9~136，圆角 5）+ 面板下方一只趴睡的白色线稿小恐龙
        // （x 13.9%~87.8% / y 57.6%~98.6%）与它头顶两团思考气泡。
        // ⚠️ 设计稿 SVG 的粉底带 fill-opacity=0.37，入库时已去掉：那层透明度会被烘进图片，
        // 预览与桌面各透出不同底色，同一款风格两处显示不同色（2026-12-04 用户反馈）。
        // 面板、恐龙与气泡全部烘在素材里（按 STRETCH 铺满整卡），因此不铺背景色、
        // 不叠加代码投影；正文落在米色面板内。
        // 归类明信片风格、默认 4×4。
        WidgetStyle(
            presetId = "p_dino_dream",
            bestDisplaySize = WidgetDisplaySize.SQUARE_4X4, // 产品要求：默认 4:4
            shape = WidgetShape.DINO_DREAM,
            cornerRadiusDp = 5f, // 设计稿卡面圆角 5 / 250
            backgroundColor = Color.TRANSPARENT, // 卡面在素材里，铺底色会在透明外围露出色块
            backgroundOpacity = 1f,
            bgImageScaleMode = ImageScaleMode.STRETCH, // 素材与卡面同为 1:1，铺满即不裁不拉伸
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 17f,
            fontColor = Color.parseColor("#6B4A55"), // 深玫瑰灰：压在米色面板上，与粉底同调
            textAlign = "CENTER",
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            presetImageResName = "dino_dream",
            authorSignature = "—— 恐龙梦想"
        ),
        // 放风筝的小女孩 (PRO)：设计稿 250×250（`放风筝的小女孩.svg`，与 4×4 卡面同比例）。
        // 深灰卡面（#5C5E62）+ 左下角一位白色线稿小女孩牵着一只风筝（线稿实测
        // x 39.5%~64.3% / y 64.2%~98.4%），画面上半整片留白承载正文。
        // 卡面与线稿都在素材里（按 STRETCH 铺满整卡），因此不铺背景色、不叠加代码投影；
        // 归类明信片风格、默认 4×4。
        WidgetStyle(
            presetId = "p_kite_girl",
            bestDisplaySize = WidgetDisplaySize.SQUARE_4X4, // 产品要求：默认 4:4
            shape = WidgetShape.KITE_GIRL,
            cornerRadiusDp = 5f, // 设计稿卡面圆角 5 / 250
            backgroundColor = Color.TRANSPARENT, // 卡面在素材里，铺底色会在透明外围露出色块
            backgroundOpacity = 1f,
            bgImageScaleMode = ImageScaleMode.STRETCH,
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 18f,
            fontColor = Color.parseColor("#F2F4F7"), // 近白：压在深灰卡面上
            textAlign = "CENTER",
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            presetImageResName = "kite_girl",
            authorSignature = "—— 放风筝的小女孩"
        ),
        // 你好企鹅 (PRO)：2048×2048 真透明整幅贴图，素材原生就是方图，默认 4×4。
        // 木框留言板与顶部两只企鹅、两位女孩、四角螺丝全部烘在素材里；
        // 木框内是一整片奶油色板面（约 x 6%~94% / y 33.5%~96%），正文落在板面内、
        // 四周避开木框与四角螺丝。因此不铺背景色、不叠加代码投影、强制直角。
        // 2026-12-19 按产品要求归类萌宠风格（此前在明信片风格行），素材与渲染不变。
        WidgetStyle(
            presetId = "p_hello_penguin",
            bestDisplaySize = WidgetDisplaySize.SQUARE_4X4, // 产品要求：归类萌宠风格、默认 4:4
            shape = WidgetShape.HELLO_PENGUIN,
            cornerRadiusDp = 0f, // 素材是整幅贴图，板面外没有可调的卡角
            backgroundColor = Color.TRANSPARENT, // 木框与板面都在素材里，铺底色会填掉透明外围
            backgroundOpacity = 1f,
            bgImageScaleMode = ImageScaleMode.STRETCH, // 素材与 4×4 卡面同为 1:1，铺满即不裁不拉伸
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 18f,
            fontColor = Color.parseColor("#6B4B33"), // 暖棕：压在奶油色木框板面上
            textAlign = "CENTER",
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            presetImageResName = "hello_penguin",
            authorSignature = "—— 你好企鹅"
        ),
        // 彩色便签 (PRO)：设计稿 258×133（`彩色便签.svg`，与 4×2 横版卡面同比例）。
        // 卡面 `<rect x=4 y=0 w=250 h=125 rx=5 fill=#6F8BEF>`，左右各留 4px、底部留 8px
        // 给设计稿那层 `dy=4 / σ=2 / 25% 黑` 的投影；左上角是一枚白色「#1」字形轮廓
        // （矢量 `color_note_1`，用 `tools/svg_to_vectordrawable.py` 从稿子导出，不是系统字体）。
        // 走**路线 A（无素材）**：投影、卡面与角标全部由 `ColorNoteRenderer` 现画，
        // 卡面底色跟「小组件背景颜色」走。正文落在角标下方的留白区。
        // 归类经典风格、默认 4×2。
        WidgetStyle(
            presetId = "p_color_note",
            bestDisplaySize = WidgetDisplaySize.WIDE_4X2, // 产品要求：归类经典风格、默认 4:2
            shape = WidgetShape.COLOR_NOTE,
            cornerRadiusDp = 5f, // 设计稿 rx=5 / 258
            backgroundColor = Color.parseColor("#6F8BEF"), // 设计稿卡面蓝紫，可换色
            backgroundOpacity = 1f,
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 19f,
            fontColor = Color.WHITE, // 与角标一致：压在 #6F8BEF 卡面上的白字
            textAlign = "CENTER",
            showCardShadow = false, // 投影由 ColorNoteRenderer 按设计稿 dy=4 / σ=2 画在卡面外沿
            cardBorderWidthDp = 0f,
            authorSignature = "—— 彩色便签"
        ),
        // 梦想之书 (PRO)：设计稿 259×234（`梦想之书.svg`），按产品归类明信片风格、默认 4×4。
        // 橙色封套（#F7B12E，rx=5）+ 奶油内衬（#F3CEA8）+ 白色书页（#FAF9F6）+ 居中装订线。
        // 三层卡框、描边与设计稿的封套投影全部由 `DreamBookRenderer` 现画（路线 A，无素材），
        // 因此缩略图与桌面上都保持矢量清晰。外封底色跟「小组件背景颜色」走；
        // 用户选的自定义背景图只铺进白色书页，不盖住内框。正文落在书页中央的留白区。
        WidgetStyle(
            presetId = "p_dream_book",
            bestDisplaySize = WidgetDisplaySize.SQUARE_4X4, // 产品要求：归类明信片风格、默认 4:4
            shape = WidgetShape.DREAM_BOOK,
            cornerRadiusDp = 5f, // 设计稿封套 rx=5 / 259
            backgroundColor = Color.parseColor("#F7B12E"), // 设计稿封套底色，可换色
            backgroundOpacity = 1f,
            bgImageScaleMode = ImageScaleMode.CENTER_CROP,
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 18f,
            fontColor = Color.parseColor("#4A3A2A"), // 暖棕：压在白色书页上
            textAlign = "CENTER",
            showCardShadow = false, // 封套投影由 DreamBookRenderer 按设计稿 dy=2 / σ=0.5 画
            cardBorderWidthDp = 0f,
            authorSignature = "—— 梦想之书"
        ),
        // 撕边照片卡 (PRO)：设计稿 `句阁 · 撕纸图片卡 4×4`（1000×1000，与 4×4 卡面同比例）。
        // 圆角卡面（64/1000）+ 上半可替换照片 + 撕纸线过渡 + 下半纸面排正文。
        // **照片的底边就是撕纸线**：用户换图只换图片内容，撕边路径由
        // `TearPhotoRenderer` 用固定种子生成，形状不会跟着图变。
        // 卡面底色可换（「小组件背景颜色」）；撕边下沿的纤维亮边由底色向白混 50% 得到。
        // 归类明信片风格、默认 4×4。
        WidgetStyle(
            presetId = "p_tear_photo",
            bestDisplaySize = WidgetDisplaySize.SQUARE_4X4, // 产品要求：归类明信片风格、默认 4:4
            shape = WidgetShape.TEAR_PHOTO,
            cornerRadiusDp = 16f, // 设计稿 64/1000，250dp 卡面约 16dp
            backgroundColor = Color.parseColor("#FAF5EA"), // 设计稿纸面米白，可换色
            backgroundOpacity = 1f,
            // 素材按照片区比例（约 2.354:1）出图，直接铺满即不裁不拉伸
            bgImageScaleMode = ImageScaleMode.STRETCH,
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 17f,
            fontColor = Color.parseColor("#33302A"), // 深暖灰：压在米白纸面上（对比度 12:1）
            textAlign = "CENTER",
            // 撕边阴影挂在照片下沿、由 TearPhotoRenderer 自己画，不占整卡内缩
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            presetImageResName = "tear_photo",
            authorSignature = "—— 撕边照片卡"
        ),
        // 弹窗提醒 (PRO)：设计稿 250×120（`弹窗提醒.svg`，与 4×2 卡面同比例）。
        // 白色圆角窗口卡（rx=5，满幅、**底色可换**）+ 顶部一条 #0FA463 标题栏（高 14、
        // 上沿跟随卡角）+ 栏内三颗 r=3.5 的「红绿灯」圆点（#FC5151 / #F7B12E / 白）。
        // 卡面、标题栏与圆点全部由 `PopupReminderRenderer` 现画（路线 A，无素材），
        // 正文落在标题栏以下的整片白面。归类经典风格、默认 4×2。
        WidgetStyle(
            presetId = "p_popup_reminder",
            bestDisplaySize = WidgetDisplaySize.WIDE_4X2, // 产品要求：归类经典风格、默认 4:2
            shape = WidgetShape.POPUP_REMINDER,
            cornerRadiusDp = 5f, // 设计稿卡面 rx=5 / 250
            backgroundColor = Color.WHITE, // 设计稿白卡，可换色
            backgroundOpacity = 1f,
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 19f,
            fontColor = Color.parseColor("#333A36"), // 深灰带一点绿：压在白色窗口面上
            textAlign = "CENTER",
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            authorSignature = "—— 弹窗提醒"
        ),
        // 浮动 (PRO)：设计稿 254×129（`浮动.svg`）——粉色 #FEB2B2 圆角卡（rx=5，左右各留 2px、
        // 上下留 1/3px 给 `dy=1 / σ=0.5 / 13% 灰` 投影），左侧三层白色 20% 叠层相框
        // （112×108 / 106×100 / 97×90，依次内退，各带 `dx=1 dy=1 / σ=0.5 / 25% 黑` 投影），
        // 最内层是可替换照片（内置 `floating_photo`）。卡面与相框由代码绘制（路线 A），
        // 正文落在相框右侧的粉色净空区。归类经典风格、默认 4×2。
        WidgetStyle(
            presetId = "p_floating_photo",
            bestDisplaySize = WidgetDisplaySize.WIDE_4X2, // 产品要求：归类经典风格、默认 4:2
            shape = WidgetShape.FLOATING_PHOTO,
            cornerRadiusDp = 5f, // 设计稿卡面 rx=5 / 250
            backgroundColor = Color.parseColor("#FEB2B2"), // 设计稿粉色卡面，可换色
            backgroundOpacity = 1f,
            bgImageScaleMode = ImageScaleMode.STRETCH, // 素材按相框比例出图，铺满即不裁不拉伸
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 18f,
            fontColor = Color.parseColor("#7A3B3B"), // 深玫红：压在粉色卡面上
            textAlign = "CENTER",
            showCardShadow = false, // 卡面与相框的投影都由 FloatingPhotoRenderer 按设计稿画
            cardBorderWidthDp = 0f,
            presetImageResName = "floating_photo",
            authorSignature = "—— 浮动"
        ),
        // 帖文 (PRO)：设计稿 `帖文 1223.svg`（244×254 画布）——白色方卡
        // `rect width=240 height=250 transform=translate(2 1) fill=#FCFAFA`（无 rx，
        // 预设圆角 0，圆角仍跟随用户；左右留 2px、上下留 1/3px 放
        // `dilate 1 / dy=1 / σ=0.5 / 10% (95,88,88)` 投影）。卡上一行是信息栏：
        // 左上角 32×33 圆角头像（内嵌猫咪图，带 `dy=1 / σ=0.5 / 25% 黑` 投影）、
        // 右上角竖排三点更多菜单（fill-opacity=0.5）；1218 稿已移除旧稿的细分隔线；
        // 底部一排矢量图标（爱心 #FC5151；评论 / 收藏 / 发送 #79747E 且 opacity=0.5）。
        //
        // 走**路线 A**：卡面、投影、头像框与图标都由 `PostRenderer` 现画，只有头像是一张
        // 内置位图（`post_avatar`，可被用户的自定义图替换，按 32:33 裁切后铺进头像框）。
        // 正文落在头像栏以下、
        // 动作栏以上的整片留白；归类明信片风格、默认 4×4。
        WidgetStyle(
            presetId = "p_post",
            bestDisplaySize = WidgetDisplaySize.SQUARE_4X4, // 产品要求：归类明信片风格、默认 4:4
            shape = WidgetShape.POST,
            cornerRadiusDp = 0f, // 1223 稿卡面去掉 rx（直角），圆角仍可由用户调节
            backgroundColor = Color.parseColor("#FCFAFA"), // 设计稿卡面底色，可换色
            backgroundOpacity = 1f,
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 16f,
            fontColor = Color.parseColor("#3A3A3C"), // 深灰：压在白色卡面上
            textAlign = "LEFT",
            showCardShadow = false, // 卡面投影由 PostRenderer 按设计稿画在外沿
            cardBorderWidthDp = 0f,
            authorSignature = "—— 帖文"
        ),
        // 7 天 (PRO)：245×245 设计稿（`7 天.svg` / `7 天.png`）——绿色圆角卡面
        // （`rect x=9 y=47 w=232 h=195 rx=5`，`#5FC29B`，fill-opacity 0.94）上方一排
        // 7 个表情徽章（28×21 圆角 4.5、白描边，第 7 个伸出卡面右缘）；卡面与徽章
        // 都带设计稿的 `dy=2 / σ=1 / 25% 黑` 投影，全部烘在真透明的 2048×2048 素材里。
        // 不铺背景色、不叠加代码投影、强制直角；正文落在徽章以下的绿色卡面留白。
        // 归类明信片风格、默认 4×4。
        WidgetStyle(
            presetId = "p_seven_days",
            bestDisplaySize = WidgetDisplaySize.SQUARE_4X4, // 产品要求：归类明信片风格、默认 4:4
            shape = WidgetShape.SEVEN_DAYS,
            cornerRadiusDp = 0f, // 卡面圆角已烘在素材里，再裁一刀会切掉卡角
            backgroundColor = Color.TRANSPARENT, // 徽章上方与卡面外是透明区，铺底色会露出方角
            backgroundOpacity = 1f,
            bgImageScaleMode = ImageScaleMode.STRETCH, // 素材与 4×4 卡面同为 1:1
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 18f,
            fontColor = Color.parseColor("#1F4A3A"), // 深墨绿：压在绿色卡面上
            textAlign = "CENTER",
            showCardShadow = false, // 素材自带卡面与徽章投影，再叠一层会在卡外多出一圈方角
            cardBorderWidthDp = 0f,
            presetImageResName = "seven_days",
            authorSignature = "—— 7 天"
        ),
        // 花 (PRO)：设计稿 250×121（`花.svg` / `花.png`）——白色直角卡
        // `rect x=9 y=10 w=235 h=103`，卡外留 `dy=4 / σ=2 / 10% 黑` 投影；
        // 左上角一组 30×29 的多色花形路径（`x=4~34 / y=5~34`，导出为矢量 `flower`）。
        // 卡面与投影由 `FlowerRenderer` 按设计稿比例现画，卡面底色可换、可铺自定义背景图；
        // 花形保留原稿的 5 种颜色，不做单色染色。正文落在花形下方的卡面留白区。
        // 归类经典风格、默认 4×2。
        WidgetStyle(
            presetId = "p_flower",
            bestDisplaySize = WidgetDisplaySize.WIDE_4X2, // 产品要求：归类经典风格、默认 4:2
            shape = WidgetShape.FLOWER,
            cornerRadiusDp = 0f, // 设计稿卡片为直角；仍允许用户手动调圆角
            backgroundColor = Color.WHITE, // 设计稿白卡，可换色
            backgroundOpacity = 1f,
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 19f,
            fontColor = Color.parseColor("#2F2A24"), // 暖深灰：压在白色卡面上
            textAlign = "CENTER",
            showCardShadow = false, // 投影由 FlowerRenderer 按设计稿画在卡面外沿
            cardBorderWidthDp = 0f,
            authorSignature = "—— 花"
        ),
        // 悬浮直角 (PRO)：设计稿 249×124（`悬浮直角.svg` / `悬浮直角.png`）——
        // #C3967B 满幅底面 + 一张白色直角悬浮卡（`x 4~244 / y 4~119`），
        // 卡外带 `dx=1 / dy=1 / σ=2 / 25% 黑` 投影。
        // 底面跟「小组件背景颜色」走（默认 #C3967B），白卡与投影由
        // `FloatingRightAngleRenderer` 现画；自定义背景图只铺进白卡。
        // 正文落在白卡内部，四周不贴边。归类经典风格、默认 4×2。
        WidgetStyle(
            presetId = "p_floating_right_angle",
            bestDisplaySize = WidgetDisplaySize.WIDE_4X2, // 产品要求：归类经典风格、默认 4:2
            shape = WidgetShape.FLOATING_RIGHT_ANGLE,
            cornerRadiusDp = 0f, // 设计稿白卡与底面都是直角；仍允许用户手动调圆角
            backgroundColor = Color.parseColor("#C3967B"), // 设计稿底面棕色，可换色
            backgroundOpacity = 1f,
            bgImageScaleMode = ImageScaleMode.CENTER_CROP, // 自定义图只铺进白卡，居中裁切
            font = WidgetFont.DEFAULT,
            fontSizeSp = 19f,
            fontColor = Color.parseColor("#2B2B2B"), // 暖深灰：压在白色悬浮卡上
            textAlign = "CENTER",
            showCardShadow = false, // 投影由 FloatingRightAngleRenderer 按设计稿画在白卡外沿
            cardBorderWidthDp = 0f,
            authorSignature = "—— 悬浮直角"
        ),
        // 福 (PRO)：设计稿 `福.svg` / `福.png`（258×133 画布）——白色 250×125 卡片，
        // 左侧红色 92×113 福块（#F91A1A，带 dx1 / dy2 / σ1 / 25% 黑投影），
        // 福块内是黑色书法「福」字 SVG 矢量轮廓；右侧白色留白排正文。
        // 卡面外沿带 dy4 / σ2 / 25% 黑投影；卡面、福块与投影都由 `FuCardRenderer`
        // 按设计稿比例绘制，无整幅素材。归类经典风格、默认 4×2。
        WidgetStyle(
            presetId = "p_fu",
            bestDisplaySize = WidgetDisplaySize.WIDE_4X2, // 产品要求：归类经典风格、默认 4:2
            shape = WidgetShape.FU_CARD,
            cornerRadiusDp = 0f, // 设计稿卡面为直角
            backgroundColor = Color.WHITE, // 白色卡面，可换色
            backgroundOpacity = 1f,
            bgImageScaleMode = ImageScaleMode.CENTER_CROP,
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 18f,
            fontColor = Color.parseColor("#242424"), // 近黑：压在白色右侧留白上
            textAlign = "CENTER",
            showCardShadow = false, // 卡面投影由 FuCardRenderer 按设计稿画在外沿
            cardBorderWidthDp = 0f,
            authorSignature = "—— 福"
        ),
        // 小猫咪 (PRO)：2048×1024 真透明萌宠横框——奶油色圆角边框 + 右上爪印/鱼骨 +
        // 左下探头橘猫。框内窗口原本透明，由 PetFrameRenderer 在素材下先铺一层可换色
        // 底板（默认纯白，跟随「文本显示区背景颜色」），素材随后压在最上层，框外仍透壁纸。
        // 正文落在窗口内，右上爪印鱼骨与左下橘猫登记为障碍块。归类萌宠风格、默认 4×2。
        WidgetStyle(
            presetId = "p_little_kitten",
            bestDisplaySize = WidgetDisplaySize.WIDE_4X2, // 产品要求：归类萌宠风格、默认 4:2
            shape = WidgetShape.LITTLE_KITTEN,
            cornerRadiusDp = 0f,
            backgroundColor = Color.WHITE, // 文本显示区底板：默认纯白，可换色
            backgroundOpacity = 1f,
            bgImageScaleMode = ImageScaleMode.STRETCH,
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 18f,
            fontColor = Color.parseColor("#5E4338"), // 暖棕：压在白色窗口面板上
            textAlign = "CENTER",
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            presetImageResName = "little_kitten",
            authorSignature = "—— 小猫咪"
        ),
        // 暗夜精灵 (PRO)：2048×1024 真透明萌宠横框——深色圆角边框 + 框内自带米色纸面，
        // 左上趴着黑猫、右上挂着铜铃、右侧爪印/小鱼与底部猫须都烘在素材里。
        // 不铺底板（素材自带纸面），整幅 STRETCH 铺满、框外透明；正文落在米色纸面上，
        // 左上黑猫、右上铜铃与右侧爪印/小鱼登记为障碍块。归类萌宠风格、默认 4×2。
        WidgetStyle(
            presetId = "p_night_elf",
            bestDisplaySize = WidgetDisplaySize.WIDE_4X2, // 产品要求：归类萌宠风格、默认 4:2
            shape = WidgetShape.NIGHT_ELF,
            cornerRadiusDp = 0f,
            backgroundColor = Color.TRANSPARENT,
            backgroundOpacity = 1f,
            bgImageScaleMode = ImageScaleMode.STRETCH,
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 18f,
            fontColor = Color.parseColor("#3D312E"), // 深炭棕：压在米色纸面上
            textAlign = "CENTER",
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            presetImageResName = "night_elf",
            authorSignature = "—— 暗夜精灵"
        ),
        // 5 号卡片 (PRO)：设计稿 250×125（`5 号卡片.svg`，与 4×2 卡面同比例）。
        // 整幅是一张蓝调插画：蓝天、草地与仰躺读书的两人，圆角 rx=5（fill-opacity 0.9）；
        // 素材按设计稿栅格化为 2048×1024 真透明整幅贴图（卡角外透明），因此不铺背景色、
        // 不叠加代码投影、强制直角。正文落在画面上半的蓝天留白里（仰躺的两人与草地
        // 从 y≈63% 才开始），不压插画。归类经典风格、默认 4×2。
        WidgetStyle(
            presetId = "p_card_no5",
            bestDisplaySize = WidgetDisplaySize.WIDE_4X2, // 产品要求：默认 4:2
            shape = WidgetShape.CARD_NO5,
            cornerRadiusDp = 5f, // 设计稿卡面圆角 5 / 250（渲染层强制直角，圆角已烘在素材里）
            backgroundColor = Color.TRANSPARENT, // 卡面就是整幅插画，铺底色会在卡角外露出色块
            backgroundOpacity = 1f,
            bgImageScaleMode = ImageScaleMode.STRETCH, // 素材与 4×2 卡面同为 2:1，铺满即不裁不拉伸
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 18f,
            fontColor = Color.parseColor("#2E4F6B"), // 深蓝灰：压在浅蓝天空上，与插画同调
            textAlign = "CENTER",
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            presetImageResName = "card_no5",
            authorSignature = "—— 5 号卡片"
        ),
        // 落霞与孤鹜齐飞 (PRO)：设计稿 235×235（`落霞与孤鹜齐飞.svg`，与 4×4 卡面同比例）。
        // 整卡灰 #4A4A4A（直角满幅），上方嵌一条横幅照片容器（x 32~208 / y 19~89，
        // 即 x 13.6%~88.5% / y 8.1%~37.9%，直角、无描边、无投影）；容器以下整片卡面排正文。
        // 设计稿内嵌 2176×1088 落日海面照，在容器里只显示纵向 10.23%~89.77% 的居中裁切带；
        // 入库素材 `sunset_postcard`（2048×815）已按该范围裁好，比例对齐容器（176:70 ≈ 2.514）。
        // 卡面底色**整卡可换**（图片容器里的图可被用户替换，按容器比例裁切）。
        // 走 CARD_WINDOW 家族，容器画法共用 CardWindowRenderer。
        // 归类明信片风格、默认 4×4。
        WidgetStyle(
            presetId = "p_sunset_postcard",
            bestDisplaySize = WidgetDisplaySize.SQUARE_4X4, // 产品要求：归类明信片风格、默认 4:4
            shape = WidgetShape.SUNSET_POSTCARD,
            cornerRadiusDp = 0f, // 设计稿卡面为直角满幅（圆角仍可由用户调节）
            backgroundColor = Color.parseColor("#4A4A4A"), // 设计稿灰色卡面，整卡可换
            backgroundOpacity = 1f,
            // 素材比例已对齐图片容器（2048×815 ≈ 2.513），直接铺满即不裁不拉伸
            bgImageScaleMode = ImageScaleMode.STRETCH,
            font = WidgetFont.LXGW_WENKAI,
            fontSizeSp = 18f,
            fontColor = Color.parseColor("#F3EDE4"), // 暖白：压在深灰卡面上（对比度约 7.4:1）
            textAlign = "CENTER",
            // 版式是「图在上、字紧贴图排」：顶部对齐让短句贴近照片下方，长句向下折行
            verticalAlign = "TOP",
            showCardShadow = false,
            cardBorderWidthDp = 0f,
            presetImageResName = "sunset_postcard",
            authorSignature = "—— 落霞与孤鹜齐飞"
        ),
    )

    /**
     * App 的默认样式：就是免费预设「纯色圆角」。
     *
     * 首次安装的默认卡片、Provider 自动创建的配置、隐私/空库兜底与空 JSON 都取这一份，
     * 所以"没做任何选择"和"选中纯色圆角"是同一个样式（含 presetId，预设行会显示选中）。
     *
     * 不要再用 `WidgetStyle()` 当默认样式：构造函数的默认值只是"空白画布"
     * （底色 #F5F5F5、无描边、无投影），与这条预设不是一回事。
     */
    val DEFAULT: WidgetStyle = PRESETS.first { it.presetId == "p_pure_round" }

    // 免费预设：按身份 id 判定，未激活用户可直接套用。
    // 当前规则：「纯色圆角」与「天气盒子」免费，其余风格一律会员专属。
    // 字体、字号、颜色、圆角、不透明度等细节调整不在此列，全部免费。
    private val FREE_PRESET_IDS = setOf(
        "p_pure_round",   // 纯色圆角
        "p_weather_box"   // 天气盒子（2026-11-25 青年雕塑下架后接手的免费名额）
    )

    // 主体四周透明的形状：这些形状的插画/装饰并不铺满整个组件位图，背景色只会在主体外围
    // 露出一圈圆角卡片（羽毛信纸/撕纸/书架），因此不支持设置背景色。
    // 与「外框圆角」的禁用名单不同（撕裂纸片圆角不可调，但背景色就是它的纸面颜色，仍可用）。
    private val SHAPES_WITHOUT_BACKGROUND_COLOR = setOf(
        WidgetShape.FEATHER_LETTER,
        WidgetShape.BOOKSHELF,
        WidgetShape.PLUSH_FOREST,
        // 春天与小狗：毛绒框与白色卡面是素材本身的一部分，框外透明处透出壁纸；
        // 再铺一层背景色会在卡外露出一圈色块
        WidgetShape.SPRING_DOG,
        // 萌宠乐园：同理——毛毡框内面板是素材自带的，框外（小动物周围）透明处透壁纸
        WidgetShape.PET_PARK,
        // 蓝色鲸鱼：浅灰卡面与蓝色描边都烘在素材里，铺底色会填掉卡外四角
        WidgetShape.BLUE_WHALE,
        // 方版萌宠花框：角色与装饰周围是透明区，铺底色会变成方形色块
        WidgetShape.Q_PIRATE_CREW,
        // 熊猫宝宝：外框与中央窗口都在素材里，铺底色会填掉透明区域。
        // 中华田园犬已从这份名单移出：它的中央窗口由代码铺可换色底板（见 PetFrameRenderer），
        // 背景色只作用于窗口内部，不会在骨头/爪印边框外露出方角色块。
        WidgetShape.PANDA_BABY,
        // 极速：赛车仪表框外已抠透明，铺底色会在轮廓外露出一圈方角
        WidgetShape.SPEED,
        // 大眼猫咪：毛绒框与粉色卡面都在素材里，框外透明处要露出壁纸
        WidgetShape.BIG_EYE_CAT,
        // 拟真报纸风：报纸与四周文字环都在素材里，纸外透明处要透出壁纸
        WidgetShape.NEWSPAPER,
        // 三款新手绘素材的卡面、边框、气泡与纸面都在图里，铺底色会填掉透明外围
        WidgetShape.MODERN_CITY,
        WidgetShape.DIALOGUE,
        WidgetShape.ROMANTIC,
        // 恐龙梦想 / 放风筝的小女孩：卡面（粉底 / 深灰底）本身就是素材的最外层，
        // 四角又是圆的（rx=5），铺底色会在圆角外露出一圈方角色块
        WidgetShape.DINO_DREAM,
        WidgetShape.KITE_GIRL,
        // 你好企鹅：木框留言板与角色就是素材主体，板外透明处要透出壁纸
        WidgetShape.HELLO_PENGUIN,
        // 7 天：卡面与 7 个徽章都在素材里，卡外透明处要透出壁纸
        WidgetShape.SEVEN_DAYS,
        // 暗夜精灵：奶油纸面与边框都在素材里，框外透明处要透出壁纸；不铺底板。
        // 小猫咪不在这份名单里：它的透明窗口由代码铺可换色底板（默认纯白），
        // 与中华田园犬同一体例，见 [TEXT_AREA_BACKGROUND_SHAPES]。
        WidgetShape.NIGHT_ELF,
        // 5 号卡片：整幅插画就是卡面，圆角外是透明区；铺底色会在卡角外露出方角色块
        WidgetShape.CARD_NO5
    )

    /**
     * 背景色**只作用于文本显示区**的形状：素材外框与透明区都在图里，
     * 代码先在正文窗口内铺一层可换色底板、再把素材压在最上层。
     *
     * 与 [supportsBackgroundColor] 的区别是「底色画在哪」：这类形状支持换色，
     * 但底色不会铺到整卡，所以界面文案要写明是「文本显示区背景颜色」。
     */
    private val TEXT_AREA_BACKGROUND_SHAPES = setOf(
        // 中华田园犬：中央窗口原始透明
        WidgetShape.CHINESE_RURAL_DOG,
        // 小猫咪：框内窗口原始透明，代码先铺纯白（可换色）底板再压素材
        WidgetShape.LITTLE_KITTEN,
    )

    /**
     * 该形状是否**有两块图片容器**（因此要出第二个图片入口）。
     *
     * 目前只有双栏杂志：左窗吃 `backgroundImagePath`、右窗吃 `secondaryImagePath`，
     * 用户要能分别替换两张图。其余「卡面 + 图片容器」款都只有一块容器，
     * 第二张图的入口既无意义（画不出来），也会让用户以为能换而实际没反应。
     */
    fun hasSecondaryImageSlot(shape: WidgetShape): Boolean =
        shape == WidgetShape.MAGAZINE_SPLIT

    /** 该形状是否支持设置背景色 */
    fun supportsBackgroundColor(shape: WidgetShape): Boolean =
        shape !in SHAPES_WITHOUT_BACKGROUND_COLOR

    /** 背景色是否只落在文本显示区（而不是整卡） */
    fun hasTextAreaBackground(shape: WidgetShape): Boolean =
        shape in TEXT_AREA_BACKGROUND_SHAPES

    /**
     * 判断一个样式是否属于付费预设。
     * 主路径按 presetId 身份判定：套用预设后任意微调（字号、粗细、圆角等）仍能正确识别。
     * 仅当 styleJson 没有 presetId（升级前的老数据）时才回退到字段匹配兜底。
     */
    fun isProPreset(style: WidgetStyle): Boolean {
        val pid = style.presetId
        if (pid != null) {
            return pid !in FREE_PRESET_IDS
        }
        // 旧版本数据兜底：扩展到全部视觉标识字段，缩小字段微调绕过的空间
        val index = PRESETS.indexOfFirst {
            it.shape == style.shape &&
                it.backgroundColor == style.backgroundColor &&
                it.fontColor == style.fontColor &&
                it.font == style.font &&
                it.fontBold == style.fontBold &&
                it.fontItalic == style.fontItalic &&
                it.gradientColors == style.gradientColors &&
                it.presetImageResName == style.presetImageResName &&
                it.textureType == style.textureType &&
                it.authorSignature == style.authorSignature &&
                it.cardBorderWidthDp == style.cardBorderWidthDp &&
                it.cardBorderColor == style.cardBorderColor &&
                it.showCardShadow == style.showCardShadow
        }
        return index != -1 && PRESETS[index].presetId !in FREE_PRESET_IDS
    }

    // 明信片/画报风格可选插图（资源名 → 展示名）。
    // 主界面各分类行共用同一份列表，避免多处硬编码各自维护导致入口间素材不一致。
    // 注意：萌宠/角色类素材(guga_doro、cute_cat、fluffy_dog)归入
    // 下方的 PET_PRESETS(萌宠风格)，这里刻意排除，避免分类不干净、同一批图重复出现在明信片行。
    val ILLUSTRATION_PRESETS: List<Pair<String, String>> = listOf(
        "boji_julebu" to "搏击俱乐部"
    )

    /**
     * 插图素材 → 套用后的风格：形状、配色、字体一律取**素材自己的预设定义**，
     * 背景图改由素材资源名提供（自定义背景图路径清空）。
     *
     * 刻意不从当前样式 copy：上一个风格的底色会被带过来，明信片下半的
     * 文字显示区就会跟着变成深墨/黑色，与素材缩略图（预设原样渲染）完全对不上。
     * 明信片类预设的底色都声明为白色，只有素材本身设计成别的颜色时才不是。
     *
     * 圆角与背景不透明度仍沿用用户当前设置（与其他预设行一致），由调用方 copy 覆盖。
     */
    fun illustrationStyle(resName: String, current: WidgetStyle): WidgetStyle {
        val preset = PRESETS.firstOrNull { it.presetImageResName == resName }
            ?: return current.copy(
                shape = WidgetShape.SPLIT_CARD,
                presetImageResName = resName,
                backgroundImagePath = null,
                bgImageScaleMode = ImageScaleMode.CENTER_CROP
            )
        return preset.copy(backgroundImagePath = null)
    }

    // 首页推荐预设（按风格分类）。
    // 插图类按资源名定位而不是按下标，避免在 PRESETS 中新增预设时索引漂移导致展示错位。
    val CLASSIC_PRESETS: List<Pair<String, WidgetStyle>> = listOf(
        "纯色圆角" to PRESETS[0],
        "拟物撕纸" to PRESETS[1],
        "复古手账" to PRESETS[2],
        "羽毛信纸" to (PRESETS.firstOrNull { it.shape == WidgetShape.FEATHER_LETTER } ?: PRESETS[0]),
        "蓝色便签" to (PRESETS.firstOrNull { it.shape == WidgetShape.BLUE_NOTE } ?: PRESETS[0]),
        "教室黑板" to (PRESETS.firstOrNull { it.shape == WidgetShape.CLASSROOM_BLACKBOARD } ?: PRESETS[0]),
        "极速" to (PRESETS.firstOrNull { it.presetId == "p_speed" } ?: PRESETS[0]),
        "极速机车" to (PRESETS.firstOrNull { it.presetId == "p_speed_motorcycle" } ?: PRESETS[0]),
        "拟真报纸风" to (PRESETS.firstOrNull { it.presetId == "p_newspaper" } ?: PRESETS[0]),
        "对话" to (PRESETS.firstOrNull { it.presetId == "p_dialogue" } ?: PRESETS[0]),
        "2 号卡片" to (PRESETS.firstOrNull { it.presetId == "p_card_no2" } ?: PRESETS[0]),
        "5 号卡片" to (PRESETS.firstOrNull { it.presetId == "p_card_no5" } ?: PRESETS[0]),
        "彩色便签" to (PRESETS.firstOrNull { it.presetId == "p_color_note" } ?: PRESETS[0]),
        "弹窗提醒" to (PRESETS.firstOrNull { it.presetId == "p_popup_reminder" } ?: PRESETS[0]),
        "浮动" to (PRESETS.firstOrNull { it.presetId == "p_floating_photo" } ?: PRESETS[0]),
        "花" to (PRESETS.firstOrNull { it.presetId == "p_flower" } ?: PRESETS[0]),
        "悬浮直角" to (PRESETS.firstOrNull { it.presetId == "p_floating_right_angle" } ?: PRESETS[0]),
        "福" to (PRESETS.firstOrNull { it.presetId == "p_fu" } ?: PRESETS[0]),
    ).sortedByDisplaySize()

    // 明信片行**首位**的整幅贴图预设：按产品要求排在明信片风格第一个。
    // 与 POSTCARD_RENDERED_PRESETS 同样按组件真实渲染缩略图——整幅铺贴 + 正文面板的观感，
    // 裁原图是看不出来的。与代码绘制组分开列，避免"这组都是代码画的"的说法被说破。
    //
    // 2026-11-25：「青年雕塑」下架，行首的免费款换成**天气盒子**（免费身份一并接手）。
    // 它是明信片行里唯一的免费风格，所以放在行首；为避免同一款在行里出现两次，
    // 它**只在本组**出现，POSTCARD_RENDERED_PRESETS 里已去掉。
    val POSTCARD_LEADING_PRESETS: List<Pair<String, WidgetStyle>> = listOf(
        "天气盒子" to (PRESETS.firstOrNull { it.presetId == "p_weather_box" } ?: PRESETS[0])
    )

    // 明信片风格行里的代码绘制预设：没有插图素材，由 WidgetCanvasRenderer 直接绘制整幅组件。
    // 与插图素材项同排展示，排在插图之前。缩略图统一 180×96 外框，
    // 内容按各自 bestDisplaySize 等比（见 presetThumbnailSize），4×4 款不再被压扁。
    val POSTCARD_CODE_PRESETS: List<Pair<String, WidgetStyle>> = listOf(
        "书香书架" to (PRESETS.firstOrNull { it.shape == WidgetShape.BOOKSHELF } ?: PRESETS[0]),
        // 帖文：2026-12-06 新增的代码绘制明信片，2026-12-18 按 1218 稿放大头像并移除分隔线，
        // 2026-12-23 按 1223 稿改为直角卡面、缩小底部图标并降低次要图标透明度。
        // 卡面、头像与底部动作栏
        // 都在渲染时按比例现画，归在「代码绘制」组。
        "帖文" to (PRESETS.firstOrNull { it.presetId == "p_post" } ?: PRESETS[0]),
        "梦想之书" to (PRESETS.firstOrNull { it.presetId == "p_dream_book" } ?: PRESETS[0]),
        "撕边照片卡" to (PRESETS.firstOrNull { it.presetId == "p_tear_photo" } ?: PRESETS[0])
    )

    // 明信片风格行里的「立体场景」预设：缩略图必须**按组件真实渲染**
    // （而非裁原图），否则形状/铺图方式的差异在缩略图上完全看不出来。按 presetId 定位，
    // 避免 PRESETS 新增条目时索引漂移。
    // 天气盒子不在这里：它是免费款、排在行首（POSTCARD_LEADING_PRESETS），重复列出会在行里出两遍
    val POSTCARD_RENDERED_PRESETS: List<Pair<String, WidgetStyle>> = listOf(
        "雪落宫墙" to (PRESETS.firstOrNull { it.presetId == "p_winter_palace" } ?: PRESETS[0]),
        "深海鲸歌" to (PRESETS.firstOrNull { it.presetId == "p_deep_sea" } ?: PRESETS[0]),
        "画中世界" to (PRESETS.firstOrNull { it.presetId == "p_picture_world" } ?: PRESETS[0]),
        "现代都市" to (PRESETS.firstOrNull { it.presetId == "p_modern_city" } ?: PRESETS[0]),
        "情意绵绵" to (PRESETS.firstOrNull { it.presetId == "p_romantic" } ?: PRESETS[0]),
        // 双栏杂志 / 3 号卡片：2026-12-02 起新增的「图片窗口 + 卡面正文区」明信片，
        // 卡面与窗口都由代码绘制，只有窗口里的照片是素材，所以按真实渲染出缩略图
        "双栏杂志" to (PRESETS.firstOrNull { it.presetId == "p_magazine_split" } ?: PRESETS[0]),
        "3 号卡片" to (PRESETS.firstOrNull { it.presetId == "p_card_no3" } ?: PRESETS[0]),
        // 恐龙梦想 / 放风筝的小女孩：2026-12-03 新增的两款手绘整幅贴图明信片。
        // 素材自带卡面（粉底留言板 / 深灰留白卡）与手绘线稿，正文落点也在素材划分好的区域里，
        // 因此同样按组件真实渲染出缩略图——裁原图看不出正文安全区在哪。
        "恐龙梦想" to (PRESETS.firstOrNull { it.presetId == "p_dino_dream" } ?: PRESETS[0]),
        "放风筝的小女孩" to (PRESETS.firstOrNull { it.presetId == "p_kite_girl" } ?: PRESETS[0]),
        // 7 天：2026-12-06 新增整幅贴图明信片。绿色卡面 + 顶部 7 个表情徽章，
        // 正文安全区在徽章以下，同样按组件真实渲染出缩略图。
        "7 天" to (PRESETS.firstOrNull { it.presetId == "p_seven_days" } ?: PRESETS[0]),
        // 落霞与孤鹜齐飞：2026-12-24 新增的「灰色卡面 + 上方照片容器 + 下方正文」明信片，
        // 与 3 号卡片同走 CARD_WINDOW 家族，按组件真实渲染出缩略图。
        "落霞与孤鹜齐飞" to (PRESETS.firstOrNull { it.presetId == "p_sunset_postcard" } ?: PRESETS[0])
    )

    // 萌宠风格：动物/角色类卡通插画
    val PET_PRESETS: List<Pair<String, WidgetStyle>> = listOf(
        "毛绒小狗" to (PRESETS.firstOrNull { it.presetImageResName == "fluffy_dog" } ?: PRESETS[0]),
        "毛绒森林" to (PRESETS.firstOrNull { it.shape == WidgetShape.PLUSH_FOREST } ?: PRESETS[0]),
        "萌宠乐园" to (PRESETS.firstOrNull { it.presetId == "p_pet_park" } ?: PRESETS[0]),
        "蓝色鲸鱼" to (PRESETS.firstOrNull { it.presetId == "p_blue_whale" } ?: PRESETS[0]),
        "Q萌海盗团" to (PRESETS.firstOrNull { it.presetId == "p_q_pirate_crew" } ?: PRESETS[0]),
        // 你好企鹅：2026-12-19 从明信片行移入萌宠行（整幅贴图木框留言板 + 企鹅与女孩）。
        "你好企鹅" to (PRESETS.firstOrNull { it.presetId == "p_hello_penguin" } ?: PRESETS[0]),
        "中华田园犬" to (PRESETS.firstOrNull { it.presetId == "p_chinese_rural_dog" } ?: PRESETS[0]),
        "熊猫宝宝" to (PRESETS.firstOrNull { it.presetId == "p_panda_baby" } ?: PRESETS[0]),
        "春天与小狗" to (PRESETS.firstOrNull { it.presetId == "p_spring_dog" } ?: PRESETS[0]),
        "大眼猫咪" to (PRESETS.firstOrNull { it.presetId == "p_big_eye_cat" } ?: PRESETS[0]),
        // 小猫咪 / 暗夜精灵：2026-12-19 新增的两款 4×2 萌宠横框，归入萌宠风格行。
        "小猫咪" to (PRESETS.firstOrNull { it.presetId == "p_little_kitten" } ?: PRESETS[0]),
        "暗夜精灵" to (PRESETS.firstOrNull { it.presetId == "p_night_elf" } ?: PRESETS[0]),
    ).sortedByDisplaySize()

    /** 产品排序：经典与萌宠行都先展示 4×2，再展示 4×4；同一尺寸内保持原列表顺序。 */
    private fun List<Pair<String, WidgetStyle>>.sortedByDisplaySize(): List<Pair<String, WidgetStyle>> =
        sortedBy { if (it.second.bestDisplaySize == WidgetDisplaySize.WIDE_4X2) 0 else 1 }

    /**
     * 预设的**风格名**（「天气盒子」「萌宠乐园」…），逐条手写，不与其他字段推导。
     *
     * 为什么不复用 [WidgetShape.displayName]：形状是**渲染家族**，一款形状被多款风格共用
     * （`RECTANGLE` = 纯色圆角，`SPLIT_CARD` = 搏击俱乐部等多款明信片）。拿形状名当风格名，
     * 界面上就会把这些风格说成同一种东西——
     * 尺寸提示弹窗曾经因此对五款明信片风格说同一句「图文明信片」，看起来像是文案写死了。
     *
     * 与各风格行的展示名（[CLASSIC_PRESETS] / [PET_PRESETS] / [POSTCARD_*]）保持一致；
     * 行里没有出过面的是插图素材款（如 `boji_julebu`）与未上架行位的老款，
     * 用设计师给的中文名补上。新增预设必须在这里加一行，[presetDisplayNames] 有回归测试兜底。
     */
    private val PRESET_DISPLAY_NAMES: Map<String, String> = mapOf(
        "p_pure_round" to "纯色圆角",
        "p_torn_paper" to "拟物撕纸",
        "p_handbook_tape" to "复古手账",
        "p_fight_club" to "搏击俱乐部",
        "p_fluffy_dog" to "毛绒小狗",
        "p_feather_letter" to "羽毛信纸",
        "p_blue_note" to "蓝色便签",
        "p_classroom_blackboard" to "教室黑板",
        "p_bookshelf" to "书香书架",
        "p_plush_forest" to "毛绒森林",
        "p_weather_box" to "天气盒子",
        "p_winter_palace" to "雪落宫墙",
        "p_deep_sea" to "深海鲸歌",
        "p_spring_dog" to "春天与小狗",
        "p_pet_park" to "萌宠乐园",
        "p_blue_whale" to "蓝色鲸鱼",
        "p_q_pirate_crew" to "Q萌海盗团",
        "p_chinese_rural_dog" to "中华田园犬",
        "p_panda_baby" to "熊猫宝宝",
        "p_speed" to "极速",
        "p_speed_motorcycle" to "极速机车",
        "p_big_eye_cat" to "大眼猫咪",
        "p_newspaper" to "拟真报纸风",
        "p_picture_world" to "画中世界",
        "p_modern_city" to "现代都市",
        "p_dialogue" to "对话",
        "p_romantic" to "情意绵绵",
        "p_magazine_split" to "双栏杂志",
        "p_card_no3" to "3 号卡片",
        "p_card_no2" to "2 号卡片",
        "p_dino_dream" to "恐龙梦想",
        "p_kite_girl" to "放风筝的小女孩",
        "p_hello_penguin" to "你好企鹅",
        "p_color_note" to "彩色便签",
        "p_dream_book" to "梦想之书",
        "p_tear_photo" to "撕边照片卡",
        "p_popup_reminder" to "弹窗提醒",
        "p_floating_photo" to "浮动",
        "p_post" to "帖文",
        "p_seven_days" to "7 天",
        "p_flower" to "花",
        "p_floating_right_angle" to "悬浮直角",
        "p_fu" to "福",
        "p_little_kitten" to "小猫咪",
        "p_night_elf" to "暗夜精灵",
        "p_card_no5" to "5 号卡片",
        "p_sunset_postcard" to "落霞与孤鹜齐飞",
    )

    /**
     * 一个样式的**风格名**：优先按 [WidgetStyle.presetId] 查预设名，
     * 自定义样式（无 presetId / 预设已下架）退回形状名。
     *
     * 供「尺寸提示」这类需要指名道姓说清楚是哪一款风格的地方使用——
     * 界面上的风格行标题已经各自带名字，这里只解决「事后要回指某一款」的场景。
     */
    fun presetDisplayName(style: WidgetStyle): String {
        val id = style.presetId
        if (id != null) PRESET_DISPLAY_NAMES[id]?.let { return it }
        return style.shape.displayName
    }

    /** 全部预设的 presetId → 风格名映射（回归测试用：确认没有漏写的预设） */
    fun presetDisplayNames(): Map<String, String> = PRESET_DISPLAY_NAMES
}
