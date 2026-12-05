# 组件风格总览与实现方案

> 这份文档回答两件事：
> 1. **现有 46 个组件风格各自是怎么实现的** —— 方便你对照着描述新风格。
> 2. **新增一个风格要动哪些地方** —— 一份可照着做的改动清单。
>
> 配套文档：`docs/component-style-guide.md`（图片处理脚本 `tools/process_component_image.py` 的用法与踩坑）。
>
> 2026-12-03 新增「恐龙梦想」与「放风筝的小女孩」（均为明信片风格，设计稿 250×250、默认 4×4）：
> 两款都是**整幅手绘贴图**——粉底留言板 + 趴睡恐龙线稿、深灰卡 + 放风筝的小女孩线稿。
> 卡面（rx=5 的粉底 / 深灰底）、线稿与思考气泡全烘在 2048×2048 素材里，
> 因此不铺背景色、不叠加代码投影、强制直角；新增 `DINO_DREAM` / `KITE_GIRL` 两个形状，
> 正文分别落在米色面板与画面上半的深灰留白里（与既有 `MODERN_CITY` / `ROMANTIC` 同一体例）。
>
> 2026-12-03 新增「3 号卡片」（明信片风格，设计稿 250×250、默认 4×4）：芥末黄 #F7B12E 满幅卡面
> + 上方一条带画框投影的横幅图片容器（可换图）+ 容器以下整片卡面排正文；卡面底色可换。
> 走 `CARD_WINDOW` 家族，容器画法共用 `CardWindowRenderer`，投影挂在容器上而不是整卡
> （新增 `drawImageWindow(shadow=)` 参数，与 `ShapeTraits.cardShadow` 的整卡投影是两件事）。
>
> 2026-12-04 新增「蓝色便签明信片」（明信片风格，设计稿 250×250、默认 4×4）：
> 白色方卡 + 底部一条 #07A4FF 圆角签条（x 2~248 / y 220~246，圆角 5、fill-opacity 0.84），
> 签条里一行白色手写字形、带设计稿的 `dx=2 / dy=2 / σ=1 / 25% 黑` 签条投影；上方整片留白承载正文。
> 卡面、签条由代码绘制（路线 A），手写字是用 `tools/svg_to_vectordrawable.py` 从稿子导出的矢量
> `blue_postcard_handwriting`（按子路径拆分，避开 Android 单条 pathData 长度上限）。
> 与既有「蓝色便签」（`BLUE_NOTE`，整卡蓝底 + 顶部 NOTE）是两款不同的风格，
> 因此新增 `BLUE_POSTCARD` 形状与 `ShapeFamily.BLUE_POSTCARD`。
>
> 2026-12-05 新增「你好企鹅」（明信片风格，素材 2048×2048、默认 4×4）：
> 木框留言板上方趴着两只企鹅与两位女孩，框内是一整片奶油色板面承载正文；
> 木框、角色、四角螺丝与板面全部烘在真透明素材里，因此不铺背景色、不叠加代码投影、强制直角。
> 入库时裁掉透明外圈并补方到 2048×2048、透明区做了颜色外扩；新增 `HELLO_PENGUIN` 形状，
> 正文落在木框内板面（x 8.5%~91.5% / y 37%~92%）。
>
> 2026-12-05 新增「彩色便签」（经典风格，设计稿 258×133、默认 4×2）：
> 卡面 `<rect x=4 y=0 w=250 h=125 rx=5 fill=#6F8BEF>`——左右各留 4px、底部留 8px 放设计稿那层
> `dy=4 / σ=2 / 25% 黑` 投影；左上角一枚白色「#1」字形轮廓（`tools/svg_to_vectordrawable.py`
> 导出的矢量 `color_note_1`，不是系统字体）。走**路线 A（无素材）**：投影、卡面与角标全部由
> `ColorNoteRenderer` 现画，卡面底色跟「小组件背景颜色」走，正文落在角标下方的留白区。
> 新增 `COLOR_NOTE` 形状与 `ShapeFamily.COLOR_NOTE` 家族。
>
> 2026-12-05 下架「便签」「波浪」「得意doro」三款风格，**预设、形状、专用渲染器与素材一并删除**：
> - 便签（`p_sticky_note` / `STICKY_NOTE` / `sticky_note`）→ 旧组件迁到复古纸张；
> - 波浪（`p_wave_photo` / `WAVE_PHOTO` / `wave_photo` + `WaveCardRenderer`）→ 旧组件迁到 3 号卡片；
> - 得意doro（`p_deyi_doro` / `deyi_doro`）→ 旧组件迁到毛绒小狗。
> 旧组件通过 `REMOVED_PRESET_FALLBACKS` 自动整份迁移，桌面上不会留下缺素材的透明坏卡。
> 「蓝色便签」「蓝色便签明信片」「彩色便签」是同名但独立的在售风格，不在本次删除范围内。
>
> **与代码对齐核对：2026-12-05（下架便签 / 波浪 / 得意doro 后）** —— `PRESETS` 46 条、`WidgetShape` 46 个取值、
> `ShapeFamily` 15 个家族、免费预设 2 款（纯色圆角 / 天气盒子）。
> 2026-12-02 下架「记忆港湾」（形状 `MEMORY_HARBOR`、素材 `memory_harbor` 一并删除，
> 旧组件整份迁到同为明信片行、同「上半画面 + 下半纸面承载正文」体例、同默认 4×4 的「情意绵绵」），
> 同日下架「图嵌分栏」及四款明信片插画（晨曦日出 / 治愈落日 / 星空森林 / 绝命毒师），
> 对应素材与专用渲染代码一并删除；旧组件分别迁移到「2 号卡片」或「搏击俱乐部」。
> 2026-11-27 删除四款风格（复古像素 / 蜡笔彩虹框 / 小霸王游戏机 / 可爱Doro）；
> 2026-11-29 新增三款「纸 + 笔」经典风格（复古纸张 / 纸条 / 便签），均 2048×1024、默认 4×2
>（其中便签已于 2026-12-05 下架）；
> 同日再下架其中一款「纸条」（与复古纸张同一套画布与构图，判定为冗余）；
> 复古纸张的正文安全区同日放宽（原来右边界写死 62%，右侧 26% 纸面白空，见 §6）；
> 2026-12-01 新增「画中世界」（明信片风格，250×250 设计稿、默认 4×4）：卡面里嵌一块
> 图片容器，图片容器下方是文本容器；家族同日改名 `CARD_WINDOW`（卡片分享共用）。
> 2026-12-01 新增「卡片分享」（明信片风格，250×250 设计稿、默认 4×4）：
> 它是图片容器 + 正文 + 底部矢量数据栏，按设计稿的
> `dy=2 / σ=2 / 25% 黑` 投影绘制（见 §3、§7.4）。2026-12-03 下架「太空小狗」与「绿色便签」：
> 前者的旧组件迁到同为 4×4 透明萌宠花框的「Q萌海盗团」，后者迁到同为 4×4 卡片正文布局的「卡片分享」。
> 2026-12-02 新增三款手绘素材：现代都市、情意绵绵归入明信片风格并默认 4×4；
> 对话归入经典风格并默认 4×2。三款都是整幅真透明贴图，不铺背景色、不叠加代码投影，
> 新增 `MODERN_CITY` / `DIALOGUE` / `ROMANTIC` 三个形状。
> 同日修掉「同尺寸下显得小一圈」的问题：三张原稿的透明画布留白过大（卡面只占 86.5%/83.2%/90.4%），
> 整幅 `STRETCH` 后透明边一起吃掉了可视面积。按 §8 的既定做法裁掉透明画布、`dialogue` 补到标准
> 2048×1024 横版画布，正文比例同步重算（`CardTextRenderer` 三处 + `HandDrawnDesignStylesTest`）。
> 2026-12-02 再新增「双栏杂志」明信片（设计稿 250×250、默认 4×4）：白卡上并排两扇图片窗口，
> 左窗可换图、右窗固定线稿。走 `CARD_WINDOW` 家族、卡面与窗口全由代码绘制，
> 设计稿没有阴影滤镜所以不声明投影、不内缩；新增 `MAGAZINE_SPLIT` 形状与 `MagazineSplitRenderer`。
> 2026-12-03 同日新增「2 号卡片」（经典风格，设计稿 250×120、默认 4×2）：米色 #F8E8CE 满幅卡面
> + 左侧一张带画框投影的竖版图片容器（可换图）+ 右下角圆形星标（矢量 `card_no2_badge`，
> 颜色跟 `fontColor`），正文排在容器右侧、星标上方；卡面底色可换。同样走 `CARD_WINDOW` 家族，
> 投影挂在容器上、不是整卡投影。
> 2026-12-03 新增「1 号卡片」（经典风格，设计稿 250×120、默认 4×2）：白色满幅卡面
> + 左侧红框竖版图片容器（可换图）+ 右侧正文区；图片按真实 4×2 容器比例裁切，
> 同样走 `CARD_WINDOW` 家族。
> 2026-12-03 同日新增「液态玻璃」（经典风格，设计稿 250×125、默认 4×2）：设计稿只有一条
> `<rect rx=5 fill=white fill-opacity=0.2>`，即一张 20% 白的圆角玻璃板。走**路线 A（无素材）**：
> 板身交给管线按「小组件背景颜色 + 背景不透明度」铺半透明底色（浓度可调，默认就是稿子的 0.2），
> 玻璃质感（上左高光边 / 上半镜面 / 左上反光点 / 底沿内阴影）由新增的 `LiquidGlassRenderer` 叠加，
> 新增 `LIQUID_GLASS` 形状与 `ShapeFamily.GLASS` 家族。
> §4 / §5 的清单是**用脚本从 `WidgetStyle.kt` / `ShapeTraits.kt` 反查核对**的，不要手抄；
> 改动预设或形状后请跑 `python3 tools/check_style_docs.py`（CI 的 `style-docs` job 也会跑），
> 并更新这一行的日期。

---

## 1. 先用「四要素」描述一个风格

跟人（或跟 AI）描述一个新风格时，把这四点说清楚就够了，剩下的都能推导出来：

| 要素 | 说明 | 取值 |
| --- | --- | --- |
| **① 路线** | 这个风格靠什么画出来 | A 纯代码卡片 / B 整卡贴图 / C 图文明信片（见 §3） |
| **② 形状** | 组件的外轮廓 | `WidgetShape` 的 43 个取值之一（见 §5） |
| **③ 素材** | 有没有图、图的透明处理方式 | 无素材 / 整幅抠图 / 实景照片不抠 |
| **④ 文字落点** | 正文压在哪个区域 | 留白区、避开装饰（见 §6） |

举例，用四要素描述「书香书架」：

> 路线 A（纯代码，无素材）；形状 `BOOKSHELF`；顶部彩色书脊立在横板上、底部是米色摘录面板，装饰按卡片矩形等比现画；文字落在底部面板的留白区内（见 §6）。

---

## 2. 一个风格由什么决定

代码上只有两个东西：

- **`WidgetShape`（枚举）** —— 外轮廓。决定裁剪路径、文字安全区、能否调圆角/背景色。
- **`WidgetStyle`（data class）** —— 所有可调参数。预设就是一堆预填好的 `WidgetStyle`。

### 2.1 WidgetStyle 字段速查

| 字段 | 作用 | 备注 |
| --- | --- | --- |
| `shape` | 外轮廓 | 见 §5 |
| `presetId` | **身份标识**（手写语义 ID，如 `p_pure_round`） | 付费判定的唯一依据；`copy()` 后仍保留 |
| `cornerRadiusDp` | 圆角 0~30dp | 多数形状是**外框**圆角；整幅插画类强制 0、步进器禁用（见 §7.2 / §7.3） |
| `backgroundColor` | 背景色 | 部分形状强制透明（见 §7） |
| `backgroundOpacity` | 背景不透明度 | 同时作用于背景图与文本框 |
| `backgroundImagePath` | 用户自定义背景图 | 优先于预设图 |
| `bgImageScaleMode` | 图片缩放模式 | STRETCH / CENTER_CROP / CENTER_FIT / CENTER_CROP_TOP / TILE |
| `presetImageResName` | 内置素材名（= drawable 名，不带扩展名） | 空则无素材 |
| `presetImageResNameSquare` | **方版素材**（4×4 用） | 组件比例 < 1.4 时优先用它；为空则一律用横版。见 style-guide §0.1 |
| `bestDisplaySize` | **最佳显示尺寸**（App 预览按它出图） | `WIDE_4X2`（250×110）/ `SQUARE_4X4`（250×250）；按素材原生画布定，见 style-guide §0.1.2。**不落 JSON**：读档时按 `presetId` 解析当前预设定义 |
| `font` / `fontSizeSp` / `fontBold` / `fontItalic` / `fontColor` / `textAlign` | 文字排版 | `WidgetFont` 有 13 种（系统默认 + 10 款中文字体 + 2 款英文字体；英文款 `latinOnly`，中文仍回退系统字体） |
| `shadow` | 文字阴影 | 可开关；文案类风格默认关闭 |
| `gradientColors` / `gradientAngle` | 背景渐变 | **已停用**（2026-10-24 按产品要求全部组件停用：读档清零、预设不再声明、界面无入口；渲染通路保留仅作 JSON 兼容） |
| `bgBlurRadius` / `bgScrimAlpha` | 背景模糊 / 压暗 | **已停用**（同上：读档清零、预设不声明、界面无入口） |
| `showCardShadow` | 卡片投影 | **已全部关闭**（2026-10-24 按产品要求移除全部预设的卡片投影；字段保留，存档读档时以当前预设为准自动跟随）。柔度定义见 `WidgetRenderPipeline.drawCardBackground` |
| `cardBorderWidthDp` / `cardBorderColor` | 卡片描边 | 裁到卡片路径、**只画在卡面内部**，不溢出到卡片外那圈透明内缩上。字段值 = **可见宽度**：内部按两倍线宽画（居中描边裁掉外侧一半），所以填 2.0 就得到 2dp 宽的白框（见 §10） |
| `textureType` | 纸张纹理 | `PAPER` / `GRAIN` / `NONE`；用 `PAPER` 的有 4 条：拟物撕纸、雪落宫墙、夏天的海、夏日荷花 |
| `lineSpacingMultiplier` / `letterSpacing` | 行距 / 字距 | 个性定制页「文本内容与字形定制」可调：行距 0.5–3.0x 步进器、字间距 0–0.5em 步进器（字距单位是 `Paint.letterSpacing` 的 em） |

### 2.2 免费与会员

- **免费预设只有 2 个**：`FREE_PRESET_IDS = {"p_pure_round", "p_weather_box"}`（纯色圆角、天气盒子）。
- 判定走 `isProPreset(style)`：**按 `presetId` 身份**，不按字段匹配（字段匹配能被"改一个字段"绕过）。
- 字体、字号、颜色、圆角、不透明度这些**细节调整全部免费**，不在会员范围内。
- ⚠️ `PRESETS` 列表**中间删条目会导致按下标取用的地方错位**；新增一律**追加到末尾**，并在分类列表里按 `presetId`/`shape`/`presetImageResName` 定位而不是按下标。

---

## 3. 三条实现路线

### 路线 A：纯代码绘制的卡片（无素材）

**特征**：没有 `presetImageResName`，整幅组件由 `WidgetCanvasRenderer` 用 Canvas 画出来。
**适用**：极简、纯色、拟物纸感、需要随尺寸自由伸缩的风格。
**代价**：换一个新造型就得写绘制代码。

| 风格 | 画法 |
| --- | --- |
| 纯色圆角 | 圆角矩形 + 浅阴影 + 细描边 |
| 蓝色便签明信片 | `BluePostcardRenderer.drawChrome()`：白卡上画底部 #07A4FF 圆角签条（投影只落在签条外沿）与矢量手写字 `blue_postcard_handwriting` |
| 彩色便签 | `ColorNoteRenderer.drawChrome()`：蓝紫 #6F8BEF 圆角卡面（可换色、可换背景图）+ 设计稿 `dy=4 / σ=2 / 25% 黑` 卡面外沿投影 + 矢量角标 `color_note_1` |
| 拟物撕纸 | `generateTornPath()` 用固定种子 `TORN_SEED=42` 生成锯齿边 + `PAPER` 纹理 |
| 复古手账 | 内缩卡片 + `drawTape()` 在左上/右下角画两条半透明胶带 |
| 蓝色便签 | `drawBlueNoteChrome()`：顶部 NOTE 区 + 右上信息钮 + 底部米白手写签条 |
| 书香书架 | `drawBookshelfChrome()`：顶部彩色书脊立在横板上 + 底部米色摘录面板 |
| 液态玻璃 | 板身 = 管线铺的半透明底色（`backgroundColor` × `backgroundOpacity`，默认 0.2）；`LiquidGlassRenderer.drawChrome()` 再叠左上高光边、上半镜面、左上反光点与底沿内阴影 |
> 路线 A 的完整名单见 §4 表里「路线 = A」的行（当前 8 条）。
### 路线 B：整卡贴图（图即主体）

**特征**：`presetImageResName` 指向一张**已经抠好底**的图，图铺满整卡，图外透明透出桌面壁纸。
**关键约束**：整卡抠图类的形状**不能设背景色**（设了会在主体外围露出一圈圆角卡片）；
素材只占画面一部分的（天气盒子、画框卡片）例外，见下方说明。
**缩放模式**：多用 `STRETCH`（图本身就是按组件比例设计的），整幅实物模型类用 `CENTER_FIT`。

| 风格 | 形状 | 素材 | 特殊处理 |
| --- | --- | --- | --- |
| 羽毛信纸 | `FEATHER_LETTER` | `feather_letter` | 专用轮廓 `drawFeatherLetterPath()`，信纸居中、四周留边 |
| 撕边牛皮手账 | `NIUPI_SHOUZHANG` | `niupi_shouzhang` | |
| 教室黑板 | `CLASSROOM_BLACKBOARD` | `classroom_blackboard` | 粉笔白字写在绿板面上 |
| 毛绒森林 | `PLUSH_FOREST` | `plush_forest` | |
| 萌宠乐园 | `PET_PARK` | `pet_park` | 粉色花边毛毡框 + 框顶六只毛毡小动物（猫狗兔鼠狐熊猫），框内奶油面板承载正文。素材原稿是**纯白底**（同样被压成无 alpha 的 RGB），按「低饱和 + 高亮 + 与边界连通」抠掉；白猫的绒毛与白底之间原图就没有硬边，门槛提到 240 才保住耳朵 |
| 春天与小狗 **（4×2）** | `SPRING_DOG` | `spring_dog` | 萌宠横框：2176×1088 真透明素材，浅色毛绒边框 + 顶部探头小狗 + 左侧毛绒树花丛 + 右下角小人；白色面板承载正文，不铺底色、强制直角，正文避开左右装饰。归类萌宠、默认 **4×2** |
| 大眼猫咪 **（4×2）** | `BIG_EYE_CAT` | `big_eye_cat` | 萌宠横框：2176×1088 真透明素材，粉色卡面 + 米色毛绒边框 + 右侧大眼猫咪 + 左下沙发/台灯 + 右上爱心气球；正文落在猫咪左侧净空区，不铺底色、强制直角。归类萌宠、默认 **4×2** |
| 跨栏小子 **（4×4 专属）** | `HURDLE_BOY` | `hurdle_boy` | 明信片：素材原生 **1536×1536**——上半是跨栏少年 + 栏杆的**真透明抠图**（alpha=0 约 55.6%，人物/栏杆以外透出壁纸，沿人物边缘呈不规则形状），下半是素材自带的白色记分牌正文框（牌面 x 186~1356 / y 670~1405，牌角自带圆角）。卡面/牌面都烘在素材里，不铺背景色（加入 `SHAPES_WITHOUT_BACKGROUND_COLOR`）；牌角本身是圆角，**不强制直角**、圆角步进器可用。上半透明所以 `transparentTop=true`、跳过整卡投影。产品要求归类为明信片风格、默认 **4×4**，**不出 4×2 版**；4×2 上横向拉约 97% 是已知且接受的。**不要**给它补横版素材 |
| 蓝色鲸鱼 **（4×2 专属）** | `BLUE_WHALE` | `blue_whale` | 萌宠卡：浅灰圆角卡 + #4998CD 描边 + 右下角小鲸鱼。设计稿 250×110（2.27:1），按 4×2 画布渲染成 2048×1024（横向压缩约 12%，圆角和鲸鱼几乎看不出）。卡面、描边、鲸鱼都烘在素材里，不铺背景色（加入 `SHAPES_WITHOUT_BACKGROUND_COLOR`）；浅灰卡与描边自带 9.5 圆角，渲染时**强制 0 圆角**（加入 `SQUARE_CORNER_SHAPES`）避免管线再切一刀。正文落在鲸鱼上方的留白区。产品要求归类为萌宠风格、默认 **4×2** |
| 春天到了 **（4×4）** | `SPRING_ARRIVAL` | `spring_arrival` | 萌宠方框：2048×2048 真透明素材，松鼠、花枝、蝴蝶与藤蔓围绕浅色卡面；素材自带正文卡面，不铺背景色。入库已裁透明外圈并按原比例居中补方，正文安全区同步映射到新画布，归类萌宠、默认 **4×4** |
| Q萌海盗团 **（4×4）** | `Q_PIRATE_CREW` | `q_pirate_crew` | 萌宠方框：2048×2048 真透明素材，海盗角色、船与宝箱围绕透明窗口；同样由代码在窗口内补浅色承托层。入库已裁透明外圈并补方，正文安全区同步放大。归类萌宠、默认 **4×4** |
| 中华田园犬 **（4×2）** | `CHINESE_RURAL_DOG` | `chinese_rural_dog` | 萌宠横框：2176×1088 真透明素材，黄色骨头/爪印边框 + 顶部探头小狗；中央窗口由 `PetFrameRenderer` 先铺一层**可换色底板**（默认纯白，跟随「文本显示区背景颜色」）再把素材压上去，正文落在这块底板上、不再直接压壁纸。归类萌宠、默认 **4×2** |
| 熊猫宝宝 **（4×2）** | `PANDA_BABY` | `panda_baby` | 萌宠横框：2176×1088 真透明素材，竹节边框 + 顶部趴着的熊猫，框内自带米色纸面；不铺底色，正文落在纸面内并避开竹节与熊猫。归类萌宠、默认 **4×2** |
| 极速 **（4×2 专属）** | `SPEED` | `speed` | 经典：原画布 2176×1088 真透明赛车仪表框，入库时裁透明外圈到 1872×878，避免桌面主体比其他 4×2 风格小一圈。顶部黄色车模/方向盘与右下角车手都在素材里；中央浅色面板承载正文，不铺底色、强制直角，避免方角裁到碳纤维边框。产品要求归类经典风格、默认 **4×2** |
| 极速机车 **（4×2 专属）** | `SPEED` | `speed_motorcycle` | 经典：原画布 2172×1086 真透明摩托车仪表框，入库时裁透明外圈到 1715×862，避免桌面主体偏小。顶部奖杯/摩托车与四周赛车装饰都在素材里；复用极速的中央浅色面板文字安全区，不铺底色、强制直角。产品要求归类经典风格、默认 **4×2** |
| 胆小者 **（4×2 专属）** | `TIMID_ONE` | `timid_one` | 经典：2176×1088 整幅暗黑奇幻边框，绿色触须、红色眼睛与上下铜色符号都烘在素材里。素材本身完全不透明且正好是 2:1，按整幅 `STRETCH` 铺满 4×2；中央深色面板承载正文，不铺底色、强制直角。产品要求归类经典风格、默认 **4×2**，不出 4×4 版 |
| 复古纸张 **（4×2 专属）** | `RETRO_PAPER` | `retro_paper` | 经典「纸 + 笔」：原画布 2048×1056 真透明牛皮纸，满框裁到 1908×854 后再等比补成 2048×1024，避免桌面主体比其他 4×2 风格小一圈。纸面带折痕与做旧斑点、右下角压着钢笔，两者都烘在素材里；正文框 x 7%~88% / y 20%~77%——钢笔实测只占 x 67.3%~100%、y 72% 以下，正文吃到钢笔左沿为止，不再留右半幅白纸（2026-11-29 真机反馈修正），不铺底色、强制直角。产品要求归类经典风格、默认 **4×2** |
| 天气盒子 **（免费）** | `WEATHER_BOX` | `weather_box_cavity` | 白盒 + 内凹腔体；腔体几何由 `WeatherBoxRenderer` 按尺寸现算，只用 `CENTER_FIT` 摆腔底素材。2026-11-25 起接手免费名额，同时排在明信片行首位 |
| 雪落宫墙 / 深海鲸歌 / 夏天的海 / 夏日荷花 | `WINTER_PALACE` / `DEEP_SEA` / `SUMMER_SEA` / `SUMMER_LOTUS` | `winter_frame` / `deepsea_frame` / `summersea_frame` / `lotus_frame` | 「画框卡片」族：卡纸 + 相框 + 角落点缀，素材由 `FramedCardRenderer` 自己摆（见 §3 补充）。四款点缀分别是 `winter_branch` 950×360、`deepsea_whale` 915×405、`summersea_accent` 950×360、`lotus_accent` 938×398，**全部是真透明抠图**，不得带矩形卡纸底 |
| 可爱四小只 **（4×2 专属）** | `CUTE_FOUR_KIDS` | `cute_four_kids` | 2026-10-07 改版：四个头像横排在左下角，素材是透明底的「头像条」，压在背景色铺出的卡面上。设计稿就是 1824×912（2:1），**按产品决定不出 4×4 版**，4×4 上的拉伸是已知且接受的。旧存档（左右分割卡 + 等比完整显示）读档时按 `PRESET_LEGACY_LOOKS` 自动迁移到本形状与拉伸铺满，不必重新套用预设 |

> 例外：`WEATHER_BOX`（盒面）与 `WINTER_PALACE` / `DEEP_SEA` / `SUMMER_SEA` / `SUMMER_LOTUS`（卡纸）
> 虽然也吃一整张素材，但素材只占画面的一部分，**背景色就是它们的盒面 / 卡纸底色**，因此可以设
> （见 §7.1 名单）——它们的素材由家族绘制自己摆放，不走整卡铺图。
>
> `backgroundColor` 对它们来说是**盒面 / 卡纸底色**：调低不透明度时整卡褪成同色，
> 而不是露出上一个风格的底色。
>
> **中华田园犬**是透明素材上的文本区底色例外：素材四周（中央窗口之外）仍透壁纸，
> 但中央窗口内部由代码承托，`backgroundColor` 只画在那块底板上。它的颜色控件文案显示为
> 「文本显示区背景颜色」，不会给整张透明素材铺方形底色。承托层在 `PetFrameRenderer.drawTextBacking`
> 里、在铺素材**之前**画，素材随后压在最上层，因此底板可以略微探进画框内沿而不盖住边框装饰。

### 路线 C：图文明信片（图占一半，代码画另一半）

**特征**：图只占一部分，剩下的是**代码绘制**的文字区（底色 = `backgroundColor`，受 `backgroundOpacity` 控制）。
**两种朝向**：

| 形状 | 图占 | 文字区 | 预设（当前） |
| --- | --- | --- | --- |
| `SPLIT_CARD` | 上半 **48%** | 下半 | 搏击俱乐部（1 条） |
| `SPLIT_CARD_HORIZONTAL` | 左半 **33.3%** | 右半 | 毛绒小狗（1 条） |

**素材分两种**，直接决定 `bgImageScaleMode`：

- **实景照片（不抠底）** → `CENTER_CROP`，铺满图区、多出的部分裁掉。
- **透明抠图（宠物/角色）** → `CENTER_FIT`，等比完整显示，**避免裁掉头/脸**。

> ⚠️ 明信片类的 `backgroundColor` 是**文字区底色**，不是整卡底色。图区单独铺图，两处不能各写一遍矩形（共用 `splitImageRect()`）。

### 路线 D：容器式明信片（卡面 + 图片容器 + 文本区）

**特征**：卡面是一整块圆角卡片，卡片里**摆若干容器**——上方「图片容器」（只放图片，可被用户替换）、
下方「文本区/文本容器」（代码画的正文区），卡片分享还多一条底部「数据栏」。容器是布局、
不是素材：整卡铺图会把文本区一起盖掉，所以这类形状**归入 `OWN_BACKGROUND_SHAPES`**
（`drawsOwnBackground`），由家族渲染器把图片铺进图片容器。

家族名 `CARD_WINDOW`（2026-12-01 由 `PICTURE_WORLD` 改名，卡片分享共用同一条路线），
容器画法只有一份（`CardWindowRenderer.drawImageWindow`），几何各自声明。

| 形状 | 图片容器 | 文本区 | 预设（当前） |
| --- | --- | --- | --- |
| `PICTURE_WORLD` | x 4%~96.4% / y 3.2%~72%，1px #C9C9C9 描边、圆角 3（设计稿 250×250 实测） | 图片容器下方整幅（x 4%~96.4% / y 74%~97.2%，设计稿文本板实测） | 画中世界（1 条） |
| `SHARE_CARD` | **x 全宽** / y 0~56%，1px #C9C9C9 描边、圆角 3（照片出血到卡片左右边） | 图片容器与底部数据栏之间（x 4%~96.4% / y 59%~88.4%） | 卡片分享（1 条） |
| `MAGAZINE_SPLIT` | 两扇并排窗口：左 x 6~121、右 x 130~245 / y 7~137，均直角无描边（设计稿 250×250） | 两窗下方整幅白卡（x 2.4%~97.6% / y 57.6%~97.6%） | 双栏杂志（1 条） |
| `CARD_NO3` | 卡面内一条横幅容器 x 1.6%~98.8% / y 3.6%~50%，圆角 5、无描边，带设计稿的 `dy=2 / σ=1 / 25% 黑` **画框投影** | 容器以下整片卡面（x 6%~94% / y 52.8%~95%） | 3 号卡片（1 条） |
| `CARD_NO2` | 左侧竖版容器 x 2%~39.6% / y 4.17%~95.83%，圆角 5、无描边，带设计稿的 `dx=2 / dy=2 / σ=1 / 25% 黑` **画框投影**；右下角另有一枚圆形星标（1px #CAC4D0 圆环 + 矢量星） | 容器右侧、星标上方（x 42%~96% / y 8.3%~78.3%） | 2 号卡片（1 条） |
| `CARD_NO1` | 左侧竖版容器 x 1.8%~33.4% / y 1.25%~98.75%，圆角 3.5、红色 3px 描边，无整卡投影 | 容器右侧白色留白（x 36.4%~96.8% / y 6.7%~93.3%） | 1 号卡片（1 条） |

**卡片分享的数据栏**：设计稿把「爱心 20k / 评论 34 / 转发 567 / 分享 567」导出成了**矢量字形**，
不是字体也不是位图。`tools/svg_to_vectordrawable.py` 把这些 path 原样转成
`res/drawable/share_card_stats.xml`（viewport = 字形包围盒 216×20），绘制时按目标矩形现算——
位图路线（先按整卡比例栅格化再缩）在组件被拖小时会糊。颜色跟 `fontColor` 走
（`PorterDuff.SRC_IN`），用户改正文色时整条一起变。

- **底色**：卡面与文本容器**同一块底色**，`backgroundColor` 铺满整卡（界面文案是「小组件背景颜色」）。
  图片容器内部先铺同色承托、再把图片压上去，因此换色不会盖掉图片、图片缺省时也不透壁纸。
- **图片可替换**：用户选自定义图时，裁剪按**图片容器的宽高比**出图
  （`CropImageHelper.cropTargetForWidget` 的 `aspectOverride` ← `PictureWorldRenderer.imageAspectRatio(shape)`），
  避免把整卡比例的图铺进 1.34:1 的容器时被拉伸。
  各款容器比例：画中世界 1.343、卡片分享 1.786、双栏杂志 0.885、3 号卡片 2.095、2 号卡片 0.932。
- **几何只有一份**：`PictureWorldRenderer.imageRect` / `textRect`，绘制与
  `CardTextRenderer.textBoxFor` 共用，不会两处各写一遍比例。
- **双栏杂志有两扇窗、两个图片入口**（2026-12-02，同日补第二入口）：左窗吃
  `backgroundImagePath`（界面「自定义背景图 · 左侧」，兜底 `magazine_photo`），右窗吃
  `secondaryImagePath`（界面「自定义背景图 · 右侧」，兜底线稿 `magazine_art`）。
  两张图可分别替换，渲染侧由 `WidgetStyle.hasSecondaryImageSlot(shape)` 决定要不要出第二个入口
  （目前只有 `MAGAZINE_SPLIT` 为真），右窗走 `CardWindowRenderer.drawImageWindowWithAsset`
  （自定义图优先、drawn 后随本次渲染回收；没选时取内置素材、不回收）。
  **第二张图的四处配套不能漏**：落库时 `commitBackground` 要提交两条路径、替换时两条旧路径
  各自做引用检查再删、付费判定 `requiresProForDesktop` 要把它算作自定义图、预览过渡 key
  带上它（否则换右窗的图不触发重绘，用户看到的还是上一张）。
- **正文排到文本板边缘**（2026-12-01）：设计稿的文本板是纯 `#FFFFFF`、与卡面同色、屏上不可见
  （实测该区域唯一色数 = 1），所以正文按设计稿实测矩形 `x 4%~96.4% / y 74%~97.2%` 排版，
  不再自己内收一圈。旧值 `x 8.8%~91.2% / y 76%~94%` 的注释理由是「避开卡片圆角」，
  但卡面圆角只有 10/250 = 4%，正文起点 8.8% 离它还有一倍余量，理由不成立；
  代价是 4×4 每行 15→16 字、行数 2→3、容量 30→48 字。
- **行数预算的底部余量单独放宽**：`CardTextRenderer.TextBox.bottomPaddingDp` 默认 8dp，
  画中世界传 `PictureWorldRenderer.TEXT_BOTTOM_PADDING_DP = 2f`——文本板下沿之外没有装饰，
  8dp 白扣会让 4×4 的三行预算只剩 1.8px 余量，用户一动字号就掉回两行。

## 4. 全部 46 个风格清单

`PRESETS` 的顺序**就是**下表下标（新增只能追加到末尾）。名称取自 §4.1 的六份分类清单，
完整清单由脚本从 `WidgetStyle.kt` 反查生成，不要手抄。

| # | 名称 | presetId | 形状 | 路线 | 素材 | 会员 |
| --- | --- | --- | --- | --- | --- | --- |
| 0 |纯色圆角 | `p_pure_round` | RECTANGLE | A | — | **免费** |
| 1 |拟物撕纸 | `p_torn_paper` | TORN_PAPER | A | — | PRO |
| 2 |复古手账 | `p_handbook_tape` | HANDBOOK_TAPE | A | — | PRO |
| 3 |搏击俱乐部 | `p_fight_club` | SPLIT_CARD | C | `boji_julebu` | PRO |
| 4 |毛绒小狗 | `p_fluffy_dog` | SPLIT_CARD_HORIZONTAL | C | `fluffy_dog` | PRO |
| 5 |羽毛信纸 | `p_feather_letter` | FEATHER_LETTER | B | `feather_letter` | PRO |
| 6 |可爱四小只 | `p_cute_four_kids` | CUTE_FOUR_KIDS | B | `cute_four_kids` | PRO |
| 7 |蓝色便签 | `p_blue_note` | BLUE_NOTE | A | — | PRO |
| 8 |撕边牛皮手账 | `p_niupi_shouzhang` | NIUPI_SHOUZHANG | B | `niupi_shouzhang` | PRO |
| 9 |教室黑板 | `p_classroom_blackboard` | CLASSROOM_BLACKBOARD | B | `classroom_blackboard` | PRO |
| 10 |书香书架 | `p_bookshelf` | BOOKSHELF | A | — | PRO |
| 11 |毛绒森林 | `p_plush_forest` | PLUSH_FOREST | B | `plush_forest` | PRO |
| 12 |天气盒子 | `p_weather_box` | WEATHER_BOX | B | `weather_box_cavity` | **免费** |
| 13 |雪落宫墙 | `p_winter_palace` | WINTER_PALACE | B | `winter_frame` | PRO |
| 14 |深海鲸歌 | `p_deep_sea` | DEEP_SEA | B | `deepsea_frame` | PRO |
| 15 |夏天的海 | `p_summer_sea` | SUMMER_SEA | B | `summersea_frame` | PRO |
| 16 |夏日荷花 | `p_summer_lotus` | SUMMER_LOTUS | B | `lotus_frame` | PRO |
| 17 |春天与小狗 | `p_spring_dog` | SPRING_DOG | B | `spring_dog` | PRO |
| 18 |萌宠乐园 | `p_pet_park` | PET_PARK | B | `pet_park` | PRO |
| 19 |蓝色鲸鱼 | `p_blue_whale` | BLUE_WHALE | B | `blue_whale` | PRO |
| 20 |跨栏小子 | `p_hurdle_boy` | HURDLE_BOY | B | `hurdle_boy` | PRO |
| 21 |春天到了 | `p_spring_arrival` | SPRING_ARRIVAL | B | `spring_arrival` | PRO |
| 22 |Q萌海盗团 | `p_q_pirate_crew` | Q_PIRATE_CREW | B | `q_pirate_crew` | PRO |
| 23 |中华田园犬 | `p_chinese_rural_dog` | CHINESE_RURAL_DOG | B | `chinese_rural_dog` | PRO |
| 24 |熊猫宝宝 | `p_panda_baby` | PANDA_BABY | B | `panda_baby` | PRO |
| 25 |极速 | `p_speed` | SPEED | B | `speed` | PRO |
| 26 |极速机车 | `p_speed_motorcycle` | SPEED | B | `speed_motorcycle` | PRO |
| 27 |大眼猫咪 | `p_big_eye_cat` | BIG_EYE_CAT | B | `big_eye_cat` | PRO |
| 28 |胆小者 | `p_timid_one` | TIMID_ONE | B | `timid_one` | PRO |
| 29 |复古纸张 | `p_retro_paper` | RETRO_PAPER | B | `retro_paper` | PRO |
| 30 |拟真报纸风 | `p_newspaper` | NEWSPAPER | B | `newspaper` | PRO |
| 31 |画中世界 | `p_picture_world` | PICTURE_WORLD | 路线 D（卡面 + 图片容器 + 文本容器） | `picture_world` | PRO |
| 32 |卡片分享 | `p_share_card` | SHARE_CARD | 路线 D（卡面 + 图片容器 + 数据栏） | `share_card_image` | PRO |
| 33 |现代都市 | `p_modern_city` | MODERN_CITY | B | `modern_city` | PRO |
| 34 |对话 | `p_dialogue` | DIALOGUE | B | `dialogue` | PRO |
| 35 |情意绵绵 | `p_romantic` | ROMANTIC | B | `romantic` | PRO |
| 36 |双栏杂志 | `p_magazine_split` | MAGAZINE_SPLIT | 路线 D（白卡 + 两扇并排图片窗口 + 下方正文区） | `magazine_photo` + `magazine_art` | PRO |
| 37 |3 号卡片 | `p_card_no3` | CARD_NO3 | 路线 D（芥末黄卡面 + 横幅图片容器 + 下方正文区） | `card_no3` | PRO |
| 38 |2 号卡片 | `p_card_no2` | CARD_NO2 | 路线 D（米色卡面 + 左侧竖版图片容器 + 右下角星标 + 右侧正文区） | `card_no2` | PRO |
| 39 |1 号卡片 | `p_card_no1` | CARD_NO1 | 路线 D（白色卡面 + 左侧红框竖版图片容器 + 右侧正文区） | `card_no1` | PRO |
| 40 |液态玻璃 | `p_liquid_glass` | LIQUID_GLASS | A（玻璃板 + 代码绘制的质感层） | — | PRO |
| 41 |恐龙梦想 | `p_dino_dream` | DINO_DREAM | B（整幅手绘贴图：粉底留言板 + 趴睡恐龙线稿） | `dino_dream` | PRO |
| 42 |放风筝的小女孩 | `p_kite_girl` | KITE_GIRL | B（整幅手绘贴图：深灰卡 + 小女孩与风筝线稿） | `kite_girl` | PRO |
| 43 |蓝色便签明信片 | `p_blue_postcard` | BLUE_POSTCARD | A（白卡 + 代码绘制的蓝签条 + 矢量手写字） | — | PRO |
| 44 |你好企鹅 | `p_hello_penguin` | HELLO_PENGUIN | B（整幅贴图：木框留言板 + 顶部企鹅与女孩） | `hello_penguin` | PRO |
| 45 |彩色便签 | `p_color_note` | COLOR_NOTE | A（蓝紫卡面 + 设计稿投影 + 矢量角标 #1） | — | PRO |


### 4.1 界面上怎么分组展示

六份入口清单都定义在 `WidgetStyle` 的 companion object 里，「个性定制」页统一取用（不要在各处再写一遍）：

| 列表 | 界面标题 | 内容（当前） |
| --- | --- | --- |
| `CLASSIC_PRESETS` | 经典风格 | 纯色圆角、拟物撕纸、复古手账、羽毛信纸、蓝色便签、撕边牛皮手账、教室黑板、极速、极速机车、胆小者、复古纸张、拟真报纸风、对话、2 号卡片、1 号卡片、液态玻璃、彩色便签（17 条） |
| `PET_PRESETS` | 萌宠风格 · 会员专属 | 毛绒小狗、可爱四小只、蓝色鲸鱼、中华田园犬、熊猫宝宝、春天与小狗、大眼猫咪、毛绒森林、萌宠乐园、春天到了、Q萌海盗团（11 条） |
| `POSTCARD_LEADING_PRESETS` | 明信片风格（**行首**的整幅贴图，唯一的免费款） | 天气盒子（1 条） |
| `POSTCARD_CODE_PRESETS` | 明信片风格（代码绘制的大卡） | 书香书架、蓝色便签明信片（2 条） |
| `POSTCARD_RENDERED_PRESETS` | 明信片风格（按真实渲染的场景卡） | 雪落宫墙、深海鲸歌、夏天的海、夏日荷花、跨栏小子、画中世界、卡片分享、现代都市、情意绵绵、双栏杂志、3 号卡片、恐龙梦想、放风筝的小女孩、你好企鹅（14 条） |
| `ILLUSTRATION_PRESETS` | 明信片风格（插图素材） | 1 张插图的 `资源名 → 展示名` 映射 |

> 六份清单合计覆盖**全部 46 条**预设。

> 经典与萌宠两行都按组件最佳尺寸稳定排序：**4×2 在前、4×4 在后**；同一尺寸内保持原有顺序。

> **界面上的尺寸（2026-10-08 起）**：三行风格标题都**不带尺寸后缀**（原先「经典风格 · 4×2」的
> 后缀取的是选中组件的入口尺寸，与各款风格自己的设计尺寸并不相干）。每款风格的最佳显示尺寸
> 声明在 `WidgetStyle.bestDisplaySize` 上（见 §2.1、style-guide §0.1.2），App 内预览按它出图：
> 4×4 款始终方形、4×2 款始终长条，与组件是从哪个入口添加、在桌面上被拉成多大**都无关**。
> 一览当前取值（别手抄，以代码为准）：
> `grep -E 'presetId|bestDisplaySize' app/src/main/java/com/juge/app/data/WidgetStyle.kt`

> 萌宠/角色类素材刻意**不放进 `ILLUSTRATION_PRESETS`**，避免同一批图在明信片行重复出现。
>
> `POSTCARD_RENDERED_PRESETS` 里的场景卡（画框卡片族）与行首的天气盒子都是「素材只占画面一部分、其余由代码画」的类型。缩略图**必须按组件真实渲染**（`WidgetCanvasRenderer.renderThumbnail`，统一 **180×96dp 外框**，内容按各自 `bestDisplaySize` 等比：4×2 → 180×79、4×4 → 96×96），不能裁原图，否则形状/铺图方式的差异在缩略图上完全看不出来。按 `presetId` 定位，避免 `PRESETS` 新增条目时索引漂移。
> 行首的 `POSTCARD_LEADING_PRESETS` 同理（整幅铺贴 + 正文安全区的观感只有真实渲染才看得见）。

---

## 5. 形状清单（`WidgetShape`）

46 个取值（其中 45 个被预设实际使用），**`ELLIPSE` 是历史遗留，没有任何预设使用**。
「可内缩」列直接对应 `ShapeTraits.kt` 的 `INSET_CAPABLE_SHAPES`；其他开关
（强制直角 / 整幅透明底 / 素材自己摆放）见 §7 与 `ShapeTraits.kt` 的对应名单。

| 形状 | 外轮廓怎么来的 | 可内缩 | 备注 |
| --- | --- | --- | --- |
| `RECTANGLE` | 圆角矩形 | ✅ |  |
| `ELLIPSE` | 椭圆 | ❌ |  |
| `HANDBOOK_TAPE` | 圆角矩形 | ✅ |  |
| `TORN_PAPER` | `generateTornPath()` 固定种子锯齿 | ❌ |  |
| `SPLIT_CARD` | 圆角矩形 | ✅ |  |
| `SPLIT_CARD_HORIZONTAL` | 圆角矩形 | ✅ |  |
| `FEATHER_LETTER` | `drawFeatherLetterPath()` | ❌ |  |
| `BLUE_NOTE` | 圆角矩形 | ❌ |  |
| `NIUPI_SHOUZHANG` | 圆角矩形 | ❌ |  |
| `CLASSROOM_BLACKBOARD` | 圆角矩形 | ❌ |  |
| `BOOKSHELF` | 圆角矩形（**自身即组件**，无外框） | ❌ | 圆角步进器不生效 |
| `PLUSH_FOREST` | 圆角矩形（**强制 0 圆角**） | ❌ |  |
| `WEATHER_BOX` | 圆角矩形（白盒 + 内凹腔体） | ✅ | 素材由家族自己摆放；背景色是盒面底色（见 §7.1） |
| `WINTER_PALACE` | 圆角矩形（卡纸 + 相框 + 角落点缀） | ❌ | 素材由家族自己摆放；背景色是卡纸底色（见 §7.1） |
| `DEEP_SEA` | 圆角矩形（卡纸 + 相框 + 角落点缀） | ❌ | 素材由家族自己摆放；背景色是卡纸底色（见 §7.1） |
| `SUMMER_SEA` | 圆角矩形（卡纸 + 相框 + 角落点缀） | ❌ | 素材由家族自己摆放；背景色是卡纸底色（见 §7.1） |
| `SUMMER_LOTUS` | 圆角矩形（卡纸 + 相框 + 角落点缀） | ❌ | 素材由家族自己摆放；背景色是卡纸底色（见 §7.1） |
| `SPRING_DOG` | 圆角矩形（**强制 0 圆角**） | ❌ | 2176×1088 真透明萌宠花框；毛绒框、白色面板与角色装饰都在素材里 |
| `PET_PARK` | 圆角矩形（**强制 0 圆角**） | ❌ | 整幅毛毡风插画：粉色花边毛毡框 + 框顶六只小动物，框外已抠透明 |
| `CUTE_FOUR_KIDS` | 圆角矩形（**强制 0 圆角**） | ❌ | 四个头像**横排**在左下角（2026-10-07 从「左侧 2×2 网格」改版），卡面由背景色铺；圆角会啃掉最左侧头像的下角 |
| `HURDLE_BOY` | 圆角矩形 | ❌ | 上半跨栏少年/栏杆真透明抠图 + 下半白色记分牌都在素材里；牌角自带圆角，不铺背景色、不强制直角 |
| `BLUE_WHALE` | 圆角矩形（**强制 0 圆角**） | ❌ | 浅灰卡面 + #4998CD 描边 + 右下角鲸鱼都在素材里；卡面/描边自带圆角，不铺背景色 |
| `SPRING_ARRIVAL` | 圆角矩形（**强制 0 圆角**） | ❌ | 2048×2048 真透明萌宠花框，中央自带浅色卡面；不铺背景色 |
| `Q_PIRATE_CREW` | 圆角矩形（**强制 0 圆角**） | ❌ | 2048×2048 真透明萌宠花框，中央透明窗口由 `PetFrameRenderer` 补正文承托 |
| `CHINESE_RURAL_DOG` | 圆角矩形（**强制 0 圆角**） | ❌ | 2176×1088 真透明萌宠横框，中央窗口由 `PetFrameRenderer` 补可换色底板（默认白）；正文几何复用同一套 `textRect` |
| `PANDA_BABY` | 圆角矩形（**强制 0 圆角**） | ❌ | 2176×1088 真透明萌宠横框，框内自带米色纸面；正文几何复用 `PetFrameRenderer` |
| `BIG_EYE_CAT` | 圆角矩形（**强制 0 圆角**） | ❌ | 2176×1088 真透明萌宠横框，右侧猫咪与房间装饰都在素材里；正文几何复用 `PetFrameRenderer` |
| `SPEED` | 圆角矩形（**强制 0 圆角**） | ❌ | 真透明赛车 / 摩托车仪表框，中央浅色面板承载正文；不铺背景色 |
| `TIMID_ONE` | 圆角矩形（**强制 0 圆角**） | ❌ | 2176×1088 不透明暗黑奇幻边框，触须、眼睛与铜色符号都在素材里；中央深色面板承载正文 |
| `RETRO_PAPER` | 圆角矩形（**强制 0 圆角**） | ❌ | 2048×1024 真透明牛皮纸 + 右下角钢笔；折痕、做旧斑点与笔都在素材里；纸边不规则，不铺背景色 |
| `NEWSPAPER` | 圆角矩形（**强制 0 圆角**） | ❌ | 2048×1024 真透明报纸；四周排版文字围成环、左上角斜放铅笔，中央干净纸面承载正文；不铺背景色 |
| `PICTURE_WORLD` | 圆角矩形（圆角跟随用户，预设 10） | ❌ | 250×250 设计稿：卡面里嵌一块图片容器（1px #C9C9C9 描边、圆角 3），下方是整幅文本容器；两者与卡面**同一块底色**，图片只铺进容器、可被用户替换 |
| `SHARE_CARD` | 圆角矩形（圆角跟随用户，预设 3） | ✅ | 250×250 设计稿：图片容器**出血到左右边**（1px #C9C9C9 描边、圆角 3）、y 0~56%；下方正文区；底部 `share_card_stats` 矢量数据栏。卡面底色整卡可换，图可被替换，投影按稿子 dy=2 / σ=2 / 25% 黑 |
| `MODERN_CITY` | 圆角矩形（**强制 0 圆角**） | ❌ | 2048×2048 真透明手绘城市卡；上半城市线稿、下半细边空白正文框都在素材里，不铺背景色。入库已裁掉四周透明画布并等比补方（原稿卡面只占 86.5%×87.3%） |
| `DIALOGUE` | 圆角矩形（**强制 0 圆角**） | ❌ | 2048×1024 真透明手绘对话气泡；内胆、左下角尾巴与手绘阴影都在素材里，不铺背景色。入库裁透明画布到 2470×1211 后补到标准横版画布 |
| `ROMANTIC` | 圆角矩形（**强制 0 圆角**） | ❌ | 2048×2048 真透明纸雕明信片；夜景人物、金色卡框与下半米色纸面都在素材里，不铺背景色。入库已裁掉四周约 4.8% 的透明画布并等比补方 |
| `MAGAZINE_SPLIT` | 直角满幅白卡（预设 0，圆角步进器可用） | ❌ | 250×250 设计稿：白卡上并排两扇图片窗口（左 x 6~121、右 x 130~245 / y 7~137，无描边无圆角），窗口下方整幅白卡排正文。卡面/窗口/分栏全由代码绘制，左窗可换图（973×1100，按窗口比例 0.885 裁切）、右窗固定线稿 `magazine_art`。设计稿无阴影滤镜，不声明投影、不内缩 |
| `CARD_NO2` | 圆角矩形（圆角跟随用户，预设 5） | ✅ | 250×120 设计稿：米色 #F8E8CE 满幅卡面（可换色） + 左侧竖版图片容器（x 5~99 / y 5~115，圆角 5，无描边）带设计稿的 `dx=2 / dy=2 / σ=1 / 25% 黑` 画框投影（`CardNo2Renderer.WINDOW_SHADOW`，**不是整卡投影**），右下角另绘设计稿那枚圆形星标（`card_no2_badge` 矢量 + #CAC4D0 圆环）；正文排在容器右侧、星标上方。卡面/容器/星标由代码绘制，只有容器里的画面是素材（1432×1536 ≈ 0.932，可换图） |
| `CARD_NO3` | 圆角矩形（圆角跟随用户，预设 5） | ✅ | 250×250 设计稿：芥末黄 #F7B12E 满幅卡面（可换色） + 上方横幅图片容器（x 4~247 / y 9~125，圆角 5，无描边，**在卡面内部**不从卡片边出血），容器带设计稿的 `dy=2 / σ=1 / 25% 黑` 画框投影（`CardNo3Renderer.WINDOW_SHADOW`，**不是整卡投影**）；容器以下整片卡面排正文。卡面与容器由代码绘制，只有容器里的画面是素材（2048×978 ≈ 2.095，可换图） |
| `CARD_NO1` | 圆角矩形（圆角跟随用户，预设 5） | ✅ | 250×120 设计稿：白色满幅卡面（可换色） + 左侧红框竖版图片容器（x 4.5~83.5 / y 1.5~118.5，圆角 3.5，红色 3px 描边），右侧正文区。卡面与容器由代码绘制，只有容器里的画面是素材（1060×1440 ≈ 0.737，可换图） |
| `LIQUID_GLASS` | 圆角矩形（圆角跟随用户，预设 5） | ✅ | 250×125 设计稿：`rect rx=5 fill=white fill-opacity=0.2`——一张 20% 白圆角玻璃板。**板身不归渲染器画**：由管线按 `backgroundColor`（默认白）× `backgroundOpacity`（默认 0.2）铺，所以浓度与色相都可调；`LiquidGlassRenderer.drawChrome` 只叠玻璃质感（上左 1dp 高光边、上半镜面、左上径向反光点、底沿内阴影）。无素材 |
| `DINO_DREAM` | 圆角矩形（**强制 0 圆角**） | ❌ | 2048×2048 手绘明信片：最外层**不透明**粉底 #F485A1（设计稿 SVG 写的是 `fill-opacity="0.37"`，入库时已去掉，否则透明度会被烘进图片、预览与桌面各透出一层不同底色）+ 上方米色留言面板（#EDE1E1，x 3.6%~96.3% / y 3.6%~54.3%）+ 面板下一只趴睡的白色线稿小恐龙（x 13.9%~87.9% / y 57.6%~98.6%）与两团思考气泡。卡面、面板、线稿与气泡都在素材里，不铺背景色、不叠加代码投影 |
| `KITE_GIRL` | 圆角矩形（**强制 0 圆角**） | ❌ | 2048×2048 手绘明信片：深灰卡面（#5C5E62）+ 左下角一位白色线稿小女孩牵着一只风筝（线稿实测 x 39.5%~64.3% / y 64.2%~98.4%），画面上半整片留白承载正文。卡面与线稿都在素材里，不铺背景色、不叠加代码投影 |
| `BLUE_POSTCARD` | 圆角矩形（圆角跟随用户，预设 0） | ❌ | 250×250 设计稿：白色方卡 + 底部一条 #07A4FF 圆角签条（x 2~248 / y 220~246，圆角 5、fill-opacity 0.84），签条里一行白色手写字形（矢量 `blue_postcard_handwriting`）；签条带设计稿的 `dx=2 / dy=2 / σ=1 / 25% 黑` **签条投影**（`BluePostcardRenderer` 自己画，不是整卡投影）。卡面与签条由代码绘制，无素材；正文落在签条上方的白色留白里 |
| `HELLO_PENGUIN` | 圆角矩形（**强制 0 圆角**） | ❌ | 2048×2048 真透明整幅贴图：木框留言板上方趴着两只企鹅与两位女孩，框内是奶油色板面（实测 x 6.0%~93.8% / y 33.4%~96.0%）。木框、角色、四角螺丝与板面都在素材里，不铺背景色、不叠加代码投影。入库裁掉透明外圈并补方到 2048×2048，透明区做了颜色外扩 |
| `COLOR_NOTE` | 圆角矩形（圆角跟随用户，预设 5） | ❌ | 258×133 设计稿：`rect x=4 y=0 w=250 h=125 rx=5 fill=#6F8BEF`，左右各留 4px、底部留 8px 放投影；左上角矢量 `#1`（`color_note_1`）。卡面、投影与角标都由 `ColorNoteRenderer` 绘制，卡面可换色/换图，卡外透明。无素材 |

**「可内缩」（`CARD_INSET_DP = 4dp`）**：名单在 `ShapeTraits.kt` 的 `INSET_CAPABLE_SHAPES`——`RECTANGLE` / `HANDBOOK_TAPE` / `SPLIT_CARD` / `SPLIT_CARD_HORIZONTAL` / `WEATHER_BOX` / `SHARE_CARD` / `CARD_NO3` / `CARD_NO2` / `CARD_NO1`。

> ⚠️ 这一列说的是「内容按 `rectF`/`outerRect` 布局，内缩**不会溢出**」，即**能不能**内缩；
> **要不要**内缩由 `RenderScene.cardInset` 另判：`traits.insetCapable && style.showCardShadow`——
> 2026-10-24 起多数预设关闭了投影，那些款当前不内缩；卡片分享按设计稿打开了投影
> （`traits.cardShadow`），内缩量取「偏移 + 3σ」，正好容得下那层投影。
> 投影画在位图内部，满幅会被位图边界硬切、卡片看起来"贴平"。
>
> 两件事原先混在一份名单里，结果一批**没有投影**的风格（明信片插图、萌宠卡、天空之蓝等）
> 也白留了 4dp 透明边——那圈边除了透出壁纸，还给 launcher 重新挂载组件时垫的白色占位底留了个出风口。
> 其余形状有各自按整幅位图绘制的装饰，保持满幅以免错位。

**未列入「跟随用户圆角」名单的形状**，外框圆角统一用 `DEFAULT_OUTER_CORNER_RADIUS_DP = 16dp`（即 `TORN_PAPER` / `FEATHER_LETTER` / `ELLIPSE`）。

---

## 6. 各形状的「文字安全区」

文字区不是写死的像素，而是**按比例算出来的矩形**（`cardTop` / `cardHeight` / `paddingLeft` / `paddingRight`），这样 4×2 和 4×4 都不会错位。
超出可容纳行数时用省略号（`TruncateAt.END`），不会被画布硬裁。

| 形状 | 上边 | 下边 / 可用高 | 左 | 右 | 说明 |
| --- | --- | --- | --- | --- | --- |
| RECTANGLE / HANDBOOK_TAPE / TORN_PAPER / ELLIPSE | 卡片内缩 | 卡片内缩 | 16dp | 16dp | 默认分支 |
| SPLIT_CARD | 48% + 12dp | 12dp | 16dp | 16dp | 落下半 |
| SPLIT_CARD_HORIZONTAL | 12dp | 12dp | 33.3% + 12dp | 12dp | 落右半 |
| FEATHER_LETTER | 16% | 14% | 10% | 20% | 右侧多留避羽毛笔 |
| BLUE_NOTE | 高度×76/363×0.85 | 高度×76/363 | 8% | 8% | 避 NOTE 与底部签条 |
| NIUPI_SHOUZHANG | 11% | 11% | 11% | 11% | 避撕边 |
| CLASSROOM_BLACKBOARD | 12% | 高 70%（止于 82%） | 9% | 9% | 避木框与粉笔槽 |
| BOOKSHELF | 面板内 + 6dp | 面板内 − 6dp | 面板内 + 14dp | 面板内 − 14dp | 与摘录面板同一矩形 |
| PLUSH_FOREST | 40% | 高 47% | 11.5% | 88.5% | 避顶部毛绒小树 |
| SPRING_DOG | 27% | 高 55% | 20% | 90% | 白色面板中央；左侧避开毛绒树，上下避开小狗与小人的装饰（白面板实测 x 10.6%~92.0% / y 18.0%~88.1%） |
| PET_PARK | 38% | 高 49% | 8% | 92% | 毛毡框内的奶油面板（素材 2080×1184：面板内沿 x 77~1973 / y 404~1062，再留余量不贴花边） |
| CUTE_FOUR_KIDS | 10% | 高 62% | 8% | 92% | 头像条**上方**的整幅留白区（头像条占设计稿 1824×912 的 y 689~840，再留 3.5% 间隔） |
| HURDLE_BOY | 49% | 高 37% | 16% | 84% | 白色记分牌内（素材 1536×1536：牌面 x 186~1356 / y 670~1405，距牌边左右约 10dp、上下约 13dp，不贴牌边与内沿） |
| BLUE_WHALE | 18% | 高 52% | 8% | 92% | 鲸鱼上方的留白区（素材 2048×1024：鲸鱼占 x 80%~100% / y 72.7%~100%，正文底部到 70% 为止） |
| SPRING_ARRIVAL | 23.4% | 高 64.0% | 17.4% | 84.8% | 松鼠花框内的浅色卡面（透明外圈裁除后重新映射） |
| Q_PIRATE_CREW | 29.2% | 高 56.8% | 15.6% | 77.6% | 海盗角色与船饰之间的透明窗口；正文区与承托层对齐画框中心，代码补承托层 |
| CHINESE_RURAL_DOG | 30% | 高 56% | 9% | 91% | 黄色骨头/爪印框中央窗口；底板取 x 7.5%~92.5% / y 27.8%~88.3%（整块落在透明窗口内），正文再向内收 |
| PANDA_BABY | 30% | 高 56% | 10% | 90% | 竹框内米色纸面；正文避开顶部熊猫与四周竹节 |
| SPEED | 30% | 高 48% | 16% | 83% | 赛车 / 摩托车仪表框中央浅色面板；右侧避开边框装饰 |
| TIMID_ONE | 23.5% | 高 54.5% | 11% | 89% | 中央深色净空区；避开触须、上下铜色符号与右上眼睛 |
| RETRO_PAPER | 20% | 高 57% | 7% | 88% | 牛皮纸正文整幅；左上「NOTE」到 y 16.8%，右侧钢笔实测只占 x 67.3%~100% / y 72% 以下，正文吃到 88% 也不压笔 |
| PICTURE_WORLD | 74% | 高 23.2% | 4% | 96.4% | 图片容器（下沿 72%）下方的文本容器，直接排到设计稿文本板边缘（该区域纯 #FFFFFF、屏上不可见）。几何见 `PictureWorldRenderer.textRect`，与绘制共用一份 |
| SHARE_CARD | 59% | 高 29.4% | 4% | 96.4% | 图片容器（下沿 56%）与底部数据栏（上沿 91.6%）之间的整幅白卡。几何见 `ShareCardRenderer.textRect`，与绘制共用一份 |
| MAGAZINE_SPLIT | 57.6% | 高 40% | 2.4% | 97.6% | 两扇图片窗口（下沿 54.8%）下方的整块白卡，顶部只让 7px；设计稿这块只有白底，正文直接排到安全区边缘，行数余量放宽到 4dp。预设走 `verticalAlign = "TOP"`（见下方说明）。几何见 `MagazineSplitRenderer.textRect`，与窗口绘制共用一份 |
| CARD_NO2 | 8.3% | 高 70% | 42% | 96% | 图片容器（右沿 39.6%）右侧的米色留白，左边再让 6px 呼吸位、避开画框投影往右探出的 2px；下沿收在 78%（右下角星标上沿 82% 之上），行数余量放宽到 4dp。几何见 `CardNo2Renderer.textRect`，与容器/星标绘制共用一份 |
| CARD_NO3 | 52.8% | 高 42.2% | 6% | 94% | 图片容器（下沿 50%）以下再让 7px 呼吸位、避开画框投影的尾巴（dy=2 / σ=1）；左右各留 6% 不贴卡片圆角。预设走 `verticalAlign = "TOP"`（见下方说明），下沿外是卡面本身，行数余量放宽到 4dp。几何见 `CardNo3Renderer.textRect`，与容器绘制共用一份 |
| CARD_NO1 | 6.7% | 高 86.7% | 36.4% | 96.8% | 左侧红框图片容器右侧的白色留白；左边避开红色描边，右边与上下不贴卡片圆角。几何见 `CardNo1Renderer.textRect`，与容器绘制共用一份 |
| LIQUID_GLASS | 12.8% | 高 74.4% | 8% | 92% | 玻璃板内收一圈，避开圆角与高光边；板内没有花纹要避。几何见 `LiquidGlassRenderer.textRect`；底部余量放宽到 4dp（下沿外只有底沿内阴影） |
| MODERN_CITY | 68.5% | 高 23.5% | 10.5% | 88.5% | 下半细边空白框内（框线 y 65.6%/93.1%），左右与上下都留出余量避开细边框和四角排线 |
| DINO_DREAM | 7% | 高 44% | 6.6% | 93.4% | 米色留言面板内（实测 x 3.6%~96.3% / y 3.6%~54.3%），四周再让 3% 不贴面板圆角与粉底；下沿停在 51%，恐龙线稿最高点在 57.6%。宽卡（4×2）上面板被压到约 56dp，安全区改取 4%~50%，保证面板里仍排得下一行，行数余量 2dp |
| KITE_GIRL | 8% | 高 48% | 10% | 90% | 画面上半的深灰留白：线稿只占左下角（x 39.5%~64.3% / y 64.2%~98.4%），正文下沿停在 56%、仍留 8% 净空；行数余量 2dp |
| BLUE_POSTCARD | 8% | 高 76% | 8% | 92% | 签条（上沿 88%）上方的整片白色留白；左右各留 8%，下沿停在 84%、不压签条，行数余量 4dp。几何见 `BluePostcardRenderer.textRect`，与签条绘制共用一份 |
| HELLO_PENGUIN | 37% | 高 55% | 8.5% | 91.5% | 木框内奶油色板面（实测 x 6.0%~93.8% / y 33.4%~96.0%）：上沿让开木框横梁与投影、下沿停在 92% 不压底框与四角螺丝；行数余量 2dp |
| COLOR_NOTE | 24% | 高 68% | 8% | 92% | 左上角标（下沿 24/125）下方的整片卡面留白；左右各留 8%，下沿停在 92% 不贴卡边，行数余量 4dp。几何见 `ColorNoteRenderer.textRect`，与卡面/角标绘制共用一份 |
| DIALOGUE | 15.5% | 高 57% | 9.5% | 90.5% | 气泡内胆（实测 x 6.9%~92.8% / y 14.2%~73.9%）里再收一圈，避开手绘边框与左下角尾巴 |
| ROMANTIC | 72.5% | 高 19% | 10% | 88.5% | 下半米色纸面内（实测 x 8.1%~89.9% / y 70.9%~92.5%），避开撕纸边、金色卡框与底部暗角；底部预留收到 2dp 以承载两行 |
| WEATHER_BOX | 腔体下沿 + 8dp | 盒底 − 8dp | 16dp | 16dp | 腔体下方的白留白区，组件变高只加文字不加腔体 |
| WINTER_PALACE / DEEP_SEA / SUMMER_SEA / SUMMER_LOTUS | 相框下沿 + 3dp | 底 − max(5dp, 高×2.5%) | max(14dp, 宽×5%) | max(12dp, 宽×3.5%) | 相框下方整幅留白带（与 `FramedCardRenderer` 同一份布局） |

---

> **面板高度被素材画死的风格要关掉 `includePad`**（2026-12-04）：现代都市、情意绵绵的正文区
> 是素材里的一圈窄面板，`StaticLayout` 默认会在首行上方补一段字体自带留白
>（CJK 字体常见 0.6 倍字号），看起来就是「顶部多一行空白」——设成 `TOP` 也顶不到面板上沿，
> 还会让按 `fontSpacing` 算出的行数预算少排一行。这两款的 `TextBox` 因此传
> `includeFontPad = false`，行框、墨迹与行数预算回到同一把尺子；默认仍为 `true`，
> 双栏杂志等已按字体留白校准过 7px 呼吸位的风格不受影响。

> **「图在上、字紧贴图」的版式要显式声明顶部对齐**（2026-12-02）：`verticalAlign` 默认是
> `CENTER`（历史行为，短句在安全区内垂直居中）。双栏杂志的正文安全区占了卡片下半部的
> 三成以上，居中会让两行字悬浮在正中，图片下沿到正文之间空出 13%~19% 的白（4×4 预览约 210px），
> 看起来像断层。该预设因此显式声明 `verticalAlign = "TOP"`，并把安全区上界收到距图片区 7px，
> 实测落差降到 5.9%（与既有明信片款同档：画中世界 8.1%、卡片分享 10.7%）。
> 用户仍可在「个性定制 → 文本内容与字形定制 → 垂直位置」切回垂直居中。

## 7. 可调项开关（哪些形状禁用哪些控件）

这三份名单**必须同步维护**，它们各自独立：

### 7.1 不能设背景色的形状（`SHAPES_WITHOUT_BACKGROUND_COLOR`）

主体四周透明、插画不铺满整幅位图 —— 设了背景色会在主体外围露出一圈圆角卡片。

`FEATHER_LETTER`、`NIUPI_SHOUZHANG`、`BOOKSHELF`、`PLUSH_FOREST`、`SPRING_DOG`、`PET_PARK`、`HURDLE_BOY`、`BLUE_WHALE`、`SPRING_ARRIVAL`、`Q_PIRATE_CREW`、`PANDA_BABY`、`SPEED`、`TIMID_ONE`、`RETRO_PAPER`、`NEWSPAPER`、`MODERN_CITY`、`DIALOGUE`、`ROMANTIC`、`DINO_DREAM`、`KITE_GIRL`、`HELLO_PENGUIN`

> **`BLUE_POSTCARD` 不在这份名单里**：它的卡面就是整幅白底，背景色是这张卡的底色（界面文案是
> 「小组件背景颜色」），签条颜色是设计稿固定的 #07A4FF，不跟背景色走。

> **`CHINESE_RURAL_DOG` 不在这份名单里**：它的中央窗口有代码底板（`PetFrameRenderer.textBackingRect`），
> 背景色只画在窗口内部，不会在骨头/爪印边框外露出方角色块，
> 界面上文案是「文本显示区背景颜色」（判定入口 `WidgetStyle.hasTextAreaBackground(shape)`）。

> `SHARE_CARD` 与画中世界一样：卡面与正文区同一块底色，文案仍是「小组件背景颜色」。
>
> `CARD_NO3` 同理：芥末黄卡面（默认 #F7B12E）铺满整卡、含容器以下的正文区，界面文案同样是「小组件背景颜色」；容器里的画面先铺同色承托再压图，换色不会盖掉图片。
>
> `CARD_NO2` 同理：米色卡面（默认 #F8E8CE）铺满整卡、含容器右侧的正文区，界面文案同样是「小组件背景颜色」；容器里的画面先铺同色承托再压图，换色不会盖掉图片，右下角星标颜色跟 `fontColor` 走。

> 判定入口是 `WidgetStyle.supportsBackgroundColor(shape)`；渲染时也会强制按透明处理，所以**旧组件不用重新保存**也不会露出包裹卡片。

### 7.2 圆角步进器禁用的形状

在 `ui/adjust/ShapeBackgroundCard.kt` 一处维护（桌面快捷面板已移除，不再有需要同步的第二处）：

`ELLIPSE`、`TORN_PAPER`、`BOOKSHELF`、`PLUSH_FOREST`、`SPRING_DOG`、`PET_PARK`、`CUTE_FOUR_KIDS`、`BLUE_WHALE`、`SPRING_ARRIVAL`、`Q_PIRATE_CREW`、`CHINESE_RURAL_DOG`、`PANDA_BABY`、`SPEED`、`TIMID_ONE`、`RETRO_PAPER`、`NEWSPAPER`、`MODERN_CITY`、`DIALOGUE`、`ROMANTIC`、`DINO_DREAM`、`KITE_GIRL`、`HELLO_PENGUIN`

步进器**永远渲染**（只是置灰，右侧显示「此形状无需调整」），避免切换形状时控件消失导致列表高度突变、页面自动上滑。

> 注意这份名单与 7.1 **不是一回事**：`TORN_PAPER` 圆角不可调，但背景色就是它的纸面颜色，仍然可用。
>
> 这份名单**必须覆盖 §7.3 的全部形状**（渲染层强制直角 ⇒ 步进器置灰）。`ShapeCornerAdjustTest`
> 逐形状核对这条蕴含关系——它历史上漏登记过多次，
> 三次的表现都是「步进器看着能动、点起来画面没反应」，而当时的测试全绿。

### 7.3 渲染层强制外框圆角为 0 的形状

`PLUSH_FOREST`、`SPRING_DOG`、`PET_PARK`、`CUTE_FOUR_KIDS`、`BLUE_WHALE`、`SPRING_ARRIVAL`、`Q_PIRATE_CREW`、`CHINESE_RURAL_DOG`、`PANDA_BABY`、`SPEED`、`TIMID_ONE`、`RETRO_PAPER`、`NEWSPAPER`、`MODERN_CITY`、`DIALOGUE`、`ROMANTIC`、`DINO_DREAM`、`KITE_GIRL`、`HELLO_PENGUIN`

原因：整幅贴图类的角上压着的就是**素材自己画的东西**，裁圆角等于"作品被切角"；
而套用预设时圆角是**继承**上一个风格的（`StylePresetCard` 里 `preset.copy(cornerRadiusDp = …)`），
用户还能把步进器加到 30dp，靠"预设自己写 0 圆角"兜不住，所以统一在渲染层强制。

> `BLUE_WHALE` 的圆角也画在素材里（浅灰卡 + #4998CD 描边都是 9.5 圆角）；管线再裁 12dp/30dp
> 会切到描边，因此同样强制 0 圆角，让素材自己的圆角生效。

下面这张表是**实测**的"用户真把圆角调大时会切掉多少"（口径：4×2 预览位图 1125px 宽 = 4.5px/dp，
数画面上已有的不透明像素落在圆角遮罩外的部分；括号里只数非卡面白的图案/笔画像素）：

| 形状 | 圆角会切掉什么 | 12dp | 30dp |
| --- | --- | --- | --- |
| `SPRING_DOG` | 毛绒框四个角 | 需按新素材重新测量 | 需按新素材重新测量 |
| `PET_PARK` | 毛毡框下沿两角 | 0 | 1053px（笔画 684px） |
| `PLUSH_FOREST` | 底部毛绒草地 | 0 | 780px（笔画 775px） |
| `CUTE_FOUR_KIDS` | **白卡四角**——切到的是卡面，不是头像（12dp 头像 0px、30dp 仅 10px）。直角是这款的设计选择 | 2568px（笔画 0px） | 15792px（笔画 10px） |

> 4×4 下除 `SPRING_DOG`（12dp 273px/34px、30dp 5647px/3661px）与 `CUTE_FOUR_KIDS`（同 4×2）外，其余均与上表一致或为 0。
>
> ⚠️ **这张表不是删条目的依据**：它是标准 4×2 / 4×4 预览下的数字。用户在桌面上把组件**拖小**（占的
> 格数变少）时，同一个圆角在卡片上占的比例更大、切得更多；再加上"从上一个风格继承来一个大圆角"
> 这条路径，切到的东西都跟着变。
> 删一条**不会让任何测试变红**（`ShapeCornerAdjustTest` 只核对"强制直角 ⇒ 步进器置灰"），而桌面上的老组件会当场多一刀。

### 7.4 图片缩放模式怎么选

| 模式 | 什么时候用 |
| --- | --- |
| `STRETCH` | 图就是按组件比例设计的（整卡贴图类），直接铺满 |
| `CENTER_CROP` | 实景照片，铺满、多余裁掉；会先自动裁掉素材四周的近白相框（`detectLightBorder()`，阈值 228，相框占比 >30% 时回退原图） |
| `CENTER_FIT` | **透明抠图**，或整幅实物模型 / 腔底素材（天气盒子）：等比完整显示，绝不裁主体 |
| `CENTER_CROP_TOP` | 等比铺满且**顶部对齐**：顶部主体（如趴着的猫）不被裁，多余高度从底部裁；自定义背景图可选 |
| `TILE` | 平铺 |

### 7.5 按设计稿画投影的形状（`ShapeTraits.cardShadow`）

管线默认只有一套「环境光式柔影」（10dp 模糊 / 下移 1.5dp / 14% 黑），那是给纯代码卡面拍的。
整幅贴图或按设计稿复刻的风格，设计稿自带一套量出来的投影，用通用柔影会明显比稿子虚、
也没有那圈偏移硬边。这类形状在 `ShapeTraits.DESIGN_CARD_SHADOWS` 里声明参数：

| 形状 | 设计稿滤镜 | 换算 |
| --- | --- | --- |
| `SHARE_CARD` | `feOffset dy=2` + `feGaussianBlur stdDeviation=2` + 25% 黑 | `dx=0 / dy=2dp / σ=2dp / #40000000` |

- **σ → Skia 半径**：`BlurMaskFilter` 内部做 `sigma = 0.57735 × radius`，所以
  `setShadowLayer` 的半径给 `σ / 0.57735 ≈ 1.732σ`（`CardShadow.blurRadiusDp()`）。
- **内缩**：`CardShadow.insetDp = |dx| + 3σ`（方向取 max），3σ 是高斯的实际可见边界；
  只留 2σ 会在卡片下沿看到一道水平切边。内缩量参与 `RenderScene.cardInset` 的取值，
  所以这两款在 4×4 下卡片本体比位图小约 6dp，投影才画得开。

---

## 8. 新增一个风格：改动清单

### 8.1 先走一遍决策树

```
新风格有素材吗？
├─ 没有 → 路线 A：写绘制代码（参考 drawBookshelfChrome / drawBlueNoteChrome）
└─ 有 → 图铺满整卡吗？
         ├─ 铺满整卡（图即主体）→ 路线 B
         │    └─ 素材按卡面比例设计？→ STRETCH；
         │       透明抠图 / 实物模型？→ CENTER_FIT；实景照片？→ CENTER_CROP
         └─ 只占一半（另一半放文字）→ 路线 C
              └─ 实景照片 → CENTER_CROP；透明抠图 → CENTER_FIT
```

特殊到套不进 A/B/C 的（整幅透明底、多元素分层、有独立文本框）→ 在
`WidgetRenderPipeline.drawFamilyChrome` 里新增一个家族分支；若这类形状还要共享一张「形状 → 参数」表，照 `FramedCardRenderer.specFor` 的写法办。

如果透明窗口需要在素材前后插入承托层（如 `Q_PIRATE_CREW`），承托层应在
`drawBackgroundImage` 铺素材之前绘制，避免盖住伸进窗口的角色边缘；文字安全区仍由
`PetFrameRenderer.textRect` 统一提供，绘制与排版共用同一份几何。

### 8.2 改动点（4 个文件）

**① `app/src/main/res/drawable/`** —— 放素材
- 文件名 = `presetImageResName`，**只能小写 a-z / 数字 / 下划线**（中文/大写/空格会编译失败）。
- 统一 WebP：照片类有损 q95，带透明通道的做颜色外扩消彩边。
- 图片处理脚本见 `docs/component-style-guide.md`。

**② `data/WidgetStyle.kt`** —— 5 处
```kotlin
// a. WidgetShape 枚举加一行（如果现有形状都不合适）
NEW_SHAPE("新形状名")

// b. PRESETS 末尾追加（不要插在中间！）
WidgetStyle(
    presetId = "p_new_style",            // 手写语义 ID，是付费判定的身份
    // 最佳显示尺寸：App 预览按它出图。4×4 款（方版素材/方形设计）填 SQUARE_4X4，
    // 横版素材（≈2:1）或无素材的代码风格填 WIDE_4X2，见 style-guide §0.1.2
    bestDisplaySize = WidgetDisplaySize.WIDE_4X2,
    shape = WidgetShape.NEW_SHAPE,
    backgroundColor = ...,
    bgImageScaleMode = ImageScaleMode.CENTER_FIT,
    presetImageResName = "new_style",     // = drawable 名
    // 要同时上 4×2 / 4×4 的整幅贴图风格：横版放 presetImageResName，
    // 方版放 presetImageResNameSquare（见 style-guide §0.1）
    ...
)

// c. 分类列表登记（按 presetId/shape/资源名定位，别按下标）
"新风格" to (PRESETS.firstOrNull { it.presetId == "p_new_style" } ?: PRESETS[0])

// d. 若主体四周透明 → 加进 SHAPES_WITHOUT_BACKGROUND_COLOR

// e. 若这款风格有外部依据的尺寸（文档写明 / 方版素材已交付），补进
//    PresetDisplaySizeTest 的表，把决策钉住
```

**③ `render/ShapeTraits.kt` + `render/CardTextRenderer.kt`** —— 最多 3 处
```kotlin
// a. WidgetShape.family()：穷举 when，给新形状认领一个家族
//    （不写 else，编译器会强制你为每个新形状选家族）
// b. ShapeTraits 的名单：INSET_CAPABLE_SHAPES（内容可内缩 4dp；要不要内缩看投影）/
//    SQUARE_CORNER_SHAPES（整幅插画强制直角）/ TRANSPARENT_CARD_SHAPES（整幅透明底）/
//    OWN_BACKGROUND_SHAPES（素材由家族自己摆，不走整卡铺图）/
//    BOTTOM_PANEL_SHAPES（底色只铺下半代码面板）/ TRANSPARENT_TOP_SHAPES（上半透明、跳过整卡投影）
// c. CardTextRenderer.textBoxFor()：加一个文字安全区分支   ← 见 §6
// 有专属装饰（NOTE 区、书脊、腔体…）才需要在 render/ 下新写 drawXxx，
// 并在 WidgetRenderPipeline.drawFamilyChrome 的 when 里挂上
```

**④ `ui/adjust/ShapeBackgroundCard.kt`** —— 只有需要禁用圆角步进器时才改（见 7.2）

### 8.3 改完自检

- [ ] 免费/会员是否符合预期？（默认新风格都是 PRO，除非加进 `FREE_PRESET_IDS`）
- [ ] 4×2 和 4×4 下文字都没被裁、没压住主体？
- [ ] 背景色/不透明度是否符合预期（整卡贴图类应不可设背景色）？
- [ ] 「个性定制」页的分类行里出现了（经典 / 萌宠 / 明信片，见 §8.2 ②）？
- [ ] `bestDisplaySize` 定了吗？App 预览区显示的正是这款风格自己的比例（4×4 款方形、4×2 款长条）？
- [ ] 素材四角透明是否正确（`process_component_image.py info`）？

---

## 9. 验证方式

### 9.1 不连真机：JVM 上批量渲染预览图

```bash
./gradlew :app:testDebugUnitTest --tests "com.juge.app.WidgetPreviewRenderTest"
# 产物：app/build/widget-previews/{4x2,4x4}/<风格>.png
```

这个测试用 Robolectric 的 **NATIVE 图形模式**（走真实 Skia），字体、圆角、阴影、贴图与真机一致，density 用 xxhdpi。它会遍历**所有 `PRESETS` + 所有插图**，是加新风格后最快的肉眼检查手段。

### 9.2 真机

```bash
./gradlew :app:assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

> ⚠️ debug 包与 release 包**无法共存**（相同 applicationId、不同签名），装 release 前要先卸载 debug。
> ⚠️ 支付宝 APP 支付**只有 release 包能跑通**（开放平台登记的是正式包名 + 正式签名）。
> ⚠️ 换签名 = 同包名无法覆盖安装 + 备案信息不符，必须始终用同一个 keystore。

---

## 10. 踩过的坑（改风格时最容易复发的）

| 现象 | 根因 | 解法 |
| --- | --- | --- |
| 透明形状外一圈黑底 | 底色填充时 `alpha` 被强制成 `backgroundOpacity*255`，透明背景也被画黑 | 透明背景不填充（`Color.alpha(effectiveBgColor) > 0` 才画） |
| 透明 PNG 解码后变黑 | `BitmapFactory` 采样后透明区变成 RGB_565 | `inPreferredConfig = ARGB_8888` |
| 桌面组件外有深色卡片框 | widget 根布局用了系统 id `@android:id/background` | 换普通 id；改完布局要**删除并重新添加**组件 |
| 圆角裁剪切掉主体 | 整幅插画形状继承了上一个风格的圆角值 | 加进 `render/ShapeTraits.kt` 的 `SQUARE_CORNER_SHAPES` |
| 删掉的风格在旧组件上崩掉 | 存档里 shape 名已不存在 | `fromJsonString` 的 `safeEnum` 降级为 `RECTANGLE`（字段全保留），老组件变普通圆角卡 |
| 预设改版后，桌面上的老组件还是旧造型（形状 / 铺图方式 / 素材都停在上一版） | 存档里是套用当时那份样式副本：字段**合法、只是过时**，`safeEnum` 只兜「值已非法」，兜不住这一类 | 读档时按 `presetId` 迁移（`WidgetStyle.caughtUpWithPreset`）：形状用户不可调、是旧值就换成当前预设的；铺图方式用户可调，仅当存档值仍等于上一版预设值才迁移；方版素材字段缺失时补齐。某款预设改到「形状 / 铺图方式」这一层时，往 `PRESET_LEGACY_LOOKS` 追加一条旧值 |
| 背景色在主体外围露一圈 | 透明抠图形状被设了背景色 | 加进 `SHAPES_WITHOUT_BACKGROUND_COLOR` |
| 窗口类风格正文压在壁纸上读不清（或想给窗口换个底色） | 透明窗口内没有代码承托层，正文直接透出桌面 | 在 `PetFrameRenderer.textBackingRect` 里给出承托矩形、`drawTextBacking` 里按「文本显示区背景色」铺（参考 `CHINESE_RURAL_DOG`），并把形状从 `SHAPES_WITHOUT_BACKGROUND_COLOR` 移出、登记进 `TEXT_AREA_BACKGROUND_SHAPES` |
| 宽横幅两侧露白边 | 素材自带近白相框 | `CENTER_CROP` 会自动 `detectLightBorder()` 裁掉（阈值 228，相框 >30% 时回退原图） |
| 明信片底色叠两遍、不透明度失真 | 图区和文字区各铺了一次底色 | 图区只铺图，文字区单独画（共用 `splitImageRect()`） |
| 新增/删除预设后免费风格错乱 | 按下标取用 `PRESETS` | 一律追加到末尾 + 按 `presetId`/`shape`/资源名定位 |
| 半透明卡面被画成白卡 | 管线为投影先补一层**不透明**底色，玻璃被垫实 | 卡面交家族自己画（归入 `TRANSPARENT_CARD_SHAPES`），投影只画卡外（裁掉卡内）；液态玻璃走的是另一条：**它不开投影**（`showCardShadow = false`）就不会有那层垫底，板身照旧由管线按 `backgroundOpacity` 铺半透明底色 |
| 液态玻璃在风格行缩略图里是一张纯白卡 | 缩略图底是近白面板（`surfaceMuted` #F6F8FB），20% 白的玻璃叠上去同色相叠，屏上等于没画 | 只给这类**半透明板身**的形状在缩略图底下垫一层柔和渐变「壁纸」（`WidgetStyle.needsPreviewBackdrop` → `PresetRow`），其余风格不垫、保持透明留白的原观感。首页预览压在 illustration 背景上，本来就有壁纸透出来，不受影响 |
| 套用液态玻璃后它变成不透明白卡 | 套用预设的四个入口原先一律 `copy(backgroundOpacity = selectedStyle.backgroundOpacity)`——把上一个风格的 100% 继承过来；而玻璃的 20% **是设计稿的材质定义**，不是用户偏好 | 收口成 `WidgetStyle.withInheritedUserTuningFrom()` + `WidgetStyle.inheritsBackgroundOpacity()`：圆角与不透明度照旧继承，唯独液态玻璃保留预设自己的 0.2 |
| 玻璃的高光边在 0% 不透明度时一起消失，组件看起来像没渲染 | 把高光 / 镜面 / 反光点也乘上了 `backgroundOpacity`——那条不透明度说的是「玻璃里掺多少白」，不是「玻璃在不在」 | 玻璃质感层固定按自身 alpha 画，只有板身浓度跟 `backgroundOpacity` 走 |
| 卡片四周多出一圈透壁纸的透明带，launcher 重挂载组件时还会在那圈里闪白 | 内缩原先按**形状**一刀切，没有投影的样式也留了 4dp——那圈边除了透出壁纸别无用处，正好给 launcher 的白色占位底当出风口 | 内缩条件改绑「轮廓外沿有东西要放」：`traits.insetCapable && style.showCardShadow`（`RenderScene.cardInset`）——当前只有投影需要外沿空间 |
| 卡片外多出一圈白框（深色壁纸上尤其明显） | 描边是 STROKE，**居中**画在路径上：一半落在卡片外那圈透明内缩上、压在壁纸里。设计稿里的边框本来在图片内部，这条边是凭空多出来的 | 描边前 `clipPath(scene.path)`，整条描边落在卡面内（`WidgetRenderPipeline.drawBorderInsideCard`） |
| 描边比设定值细一半（如 `cardBorderWidthDp = 1` 只画出 0.5dp） | 上一条的代价：裁掉外侧后只剩一半线宽可见，而字段名说的是"描边宽度" | 卡片描边处标称线宽按 `cardBorderWidthDp * 2` 给，让字段等于**可见宽度**；撕纸那条白边是内部固定宽度，按原样给 |
| 组件画面被拉扁/拉长，描边沿拉伸方向变粗 | 位图按 `OPTION_APPWIDGET_MIN/MAX_WIDTH/HEIGHT` 渲染，ImageView 是 `fitXY` 会把它拉满组件视图——两者比例不一致时就是非等比拉伸。实测（PJF110 / ColorOS）：launcher 自报的 `OPTION_APPWIDGET_SIZES` 与 MIN/MAX 都是 304×158dp，却按 ~370×192dp 布局，**它自己的两个数就对不上**，App 侧无从校正 | 当前无解，只能靠 `RENDER_DENSITY_SCALE = 1.5` 的过采样吸收**均匀**缩放（实测两轴 0.2% 差，肉眼无碍）。比例真出问题时看 `JuGeWidget` 那条日志（渲染尺寸 / 比例 / launcher 声明的候选尺寸） |
| App 内预览的比例与风格的设计尺寸对不上（长条风格显示成方形、或反之） | 预览原按组件的入口 / 实时尺寸出图，而每款风格只在**一个**尺寸上设计 | 每款预设显式声明 `bestDisplaySize`，预览按它出图（见 §4.1 与 style-guide §0.1.2）；新增风格时一起定这个值 |
| 切形状时页面自动上滑 | 控件被移除导致列表高度突变 | 控件常驻渲染，只置灰 |

---

## 11. 一句话总结

> 一个风格 = **形状（外轮廓）** + **一组参数** + **可能一张素材**；
> 三条路线决定"图从哪来、文字落哪"；
> 新增风格只动 `WidgetStyle.kt`（枚举 + PRESETS + 分类 + 名单）、`render/ShapeTraits.kt`（家族 + 名单）
> 和 `render/CardTextRenderer.kt`（文字安全区），
> 有专属装饰才需要新写绘制函数；改完用 `WidgetPreviewRenderTest` 出图肉眼验一遍。
