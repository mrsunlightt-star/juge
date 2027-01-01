# App 界面设计规范（UI / 字体 / 动效）

> 适用范围：`app/src/main/java/com/juge/app/ui/`、`account/AccountDialog.kt`、`CropImageHelper.kt`
> 里的 Compose 界面。
>
> **不适用于**桌面小组件的渲染（`WidgetCanvasRenderer` / `render/*`）：组件正文字体、
> 字号、阴影是用户可调的产品能力，见 `docs/component-style-guide.md`。

## 1. 三层结构

```
ui/theme/AppColors.kt   颜色语义令牌
ui/theme/AppType.kt     字体阶梯（同时映射进 MaterialTheme.typography）
ui/theme/AppTextRole.kt 语义文字角色（字号 + 字重 + 颜色三位一体）
ui/theme/AppDimens.kt   圆角 / 间距令牌
ui/theme/AppShadows.kt  弥散阴影令牌（卡片 / 弹窗 / 控件三档）
ui/theme/AppMotion.kt   动效时长与曲线
ui/AppComponents.kt     共用组件（卡片、标题、按钮、胶囊、弹窗底板、输入框配色）
```

界面代码只引用令牌，不再写 `fontSize = 13.sp`、`Color(0xFF64748B)`、`RoundedCornerShape(8.dp)`、
`tween(durationMillis = 400)` 这类字面量。

文字优先用 `AppText(text, role = AppTextRole.xxx)`：角色自带字号、字重与语义色，
同一层级只有一个出处。`AppType` 只在需要临时覆写颜色（动态色、填充上的白字）时直接引用。

## 2. 字体

App 界面统一使用**系统中文无衬线字体**。`assets/fonts/` 下的 10 款字体只服务于
桌面组件正文（用户可选的「金句字体」），不要拿来排应用界面。
其中 EB Garamond、Caveat 是纯拉丁字体（`WidgetFont.latinOnly`），没有汉字字形，
中文金句仍走系统字体回退，选项名因此统一带「英文」前缀。
句阁宋体、霞鹜文楷、EB Garamond、Caveat 带更重字重文件（Bold / Medium），
其余字体加粗时由系统合成粗体。

| 令牌 | 字号 / 行高 | 字重 | 用途 |
| --- | --- | --- | --- |
| `AppType.brand` | 24 / 30 | Black，字距 -0.3 | 品牌字（主界面顶栏已撤，保留给营销页/分享图） |
| `AppType.brandSerif` | 22 / 26 | Bold，字距 -0.2，系统衬线 | 「纸面引文」语境的品牌字 |
| `AppType.brandSub` | 12 / 16 | SemiBold，字距 0.8 | 「DeskQuotes」 |
| `AppType.hero` | 20 / 26 | Bold，字距 -0.2 | PRO 弹窗的强调标题 |
| `AppType.dialogTitle` | 18 / 24 | SemiBold | 普通弹窗标题 |
| `AppType.title` | 16 / 22 | SemiBold | 卡片级标题（预留） |
| `AppType.sectionTitle` | 14 / 20 | SemiBold，字距 0.1 | 定制页区块标题、预设行标题 |
| `AppType.label` | 12 / 16 | SemiBold，字距 0.1 | 徽章类小字；控件标签走 `AppTextRole.label`（14sp） |
| `AppType.body` | 14 / 21 | Normal | 标准正文与说明 |
| `AppType.bodyStrong` | 14 / 21 | SemiBold | 需要强调的正文 |
| `AppType.bodyLarge` | 16 / 24 | Normal | 金句内容 |
| `AppType.quoteSerif` | 15 / 24 | Normal，系统衬线 | 书库条目的金句引文 |
| `AppType.caption` | 12 / 16 | Regular | 次要说明、空态、页脚 |
| `AppType.micro` | 11 / 16 | Regular | 备案号、支付说明等最小可读文字 |
| `AppType.badge` | 11 / 14 | SemiBold | 免费 / PRO / 分类角标 |
| `AppType.button` | 16 / 22 | SemiBold | 主/次按钮 |
| `AppType.chip` | 16 / 22 | Medium | 筛选胶囊、分段页签 |
| `AppType.link` | 16 / 22 | Medium | 文字按钮、协议链接 |

九档字号（11/12/14/15/16/18/20/22/24）覆盖全部界面文字：再想加一档之前，先确认现有档位
真的表达不了这个层级。

逐行操作弹窗的正文用 `AppTextRole.dialogBody`（16/24、Medium，比 `AppType.body` 大一档），
它不是独立字级，而是 `AppType.body` 的「设置页放大版」，只在 §6.1.4 允许的场景使用。

控件标签的实际字号是 **14sp**（`AppTextRole.label` 在 `AppType.label` 基础上放大一档）：
标签比它下面的选项还小会读成层级倒挂。`AppType.label` 的 12sp 只留给徽章。

**暗色模式字重整体 -40%**：`AppType` 的所有字级都是 `@Composable get()`，字重经
`LocalAppFontWeightScale`（日间 1f、暗色 0.6f）缩放后吸附到最近的 100 档——
Black 900→500、Bold/SemiBold→400、Medium→300、Normal→200。深色底上高字重会「发胀」，
压一档既回正观感，也让暗色层次更安静。**手写字重的地方必须套 `appFontWeight(...)`**，
否则会漏掉这条规则（见 `AppTypographyWeightTest`）。

`appTypography()` 把这些字号映射进 `MaterialTheme.typography`，未显式写 `style` 的
Material 组件也会落在同一套阶梯上。

## 3. 颜色

`ui/theme/AppColors.kt` 是一个纯数据 `AppPalette`，日/夜两套实例（`Light` / `Dark`），
运行期经 `LocalAppPalette` 下发。2026-12「纸 / 墨 / 靛」方案：

- **纸**：页面 `darkBg` `#F7F2E7`、抽屉面板 `sheetBg` `#FFFFFF`、凹槽 `panelTrack` `#F2EDE0`、
  控件面 `surfaceSubtle` `#EFE8D8`；卡片是暖白 `cardBg` `#FFFDF8`，靠「比页面亮 + 软阴影」浮起来。
  2026-12-30 暖纸优化后彩度收在旧版约 1.25 倍档，暖纸底不再偏灰黄，卡片也不再是纯白；
- **纸纹**：日间 `darkBg` / `sheetBg` 上叠一层 `paperTexture()`：256×256 无缝透明贴片
  `paper_grain_tile`（短纤维 + 细颗粒，无纸浆云雾），用 `ImageShader` 平铺，不逐帧生成噪声。
  只画在底色之上、内容之下，卡片与弹窗不压纹理；默认强度 0.55f（暖纸优化后降强，
  保留纸感但不显旧）；夜间随主题进度淡出，不进入深色界面；
- **墨**：正文与分组标题 `textWhite` `#1F2933`。蓝色**不再兼任标题色**；
- **暖灰**：次级文字 `textGray` `#625D52`（页面底 5.87:1、凹槽 5.36:1）、三级灰
  `textTertiary` `#6E675A`（页面底 5.01:1、凹槽 4.59:1），由冷灰同步暖化到暖纸色温；
- **靛**：`accentBlue` = `selectBlue` = `#2B5B84`，**唯一交互主色**（按钮、选中态、FAB、链接、开关）。
  白字 7.16:1、暖白卡 7.04:1、纸底 6.41:1；
- **琥珀**：`premiumGold` `#B45309` / `premiumGoldDeep` `#A34A08`，只表示付费；
- **朱**：`dangerRed` `#C0392B`，只表示错误/删除；
- **绿**：`successGreen` `#047857`，只表示「已激活」这类完成态。

夜空不是夜色模式的配色。夜间是中性深灰阶梯：页面 `#1A1A1A` → 抽屉纸面 `#1C1C1C` →
卡片 `#252525` → 控件面 `#303030`；凹槽 `#121212` 再下沉一档，主色提亮到
`#3D7BA8`（白字 4.57:1）。任何带蓝紫偏的底色都会被
`AppColorContrastTest` 的通道差断言挡下。

语义色：`textPrimary` / `textSecondary` / `textTertiary`（由 `textWhite` / `textGray` /
`textTertiary` 派生）、`borderBlue`、`surfaceSubtle`、`surfaceMuted`、`dangerRed`、
`disabledGray`、`warning*`、`successGreen`、`brandInk*`。

规则：

1. 文字只用 `textPrimary` / `textSecondary` / `textTertiary` 三档，不再出现 #1F2937、#6B7280、
   #9CA3AF 等近似灰；
2. **App 内部页面不再画 1dp 结构性边框**（2026-10 改版，用户明确要求）：页面、卡片、
   控件之间的层次全部由微明度色阶表达，配合软阴影与留白。日间台阶是 页面 `darkBg`(#F7F2E7)
   → 卡片 `cardBg`(#FFFDF8) → 控件面 `surfaceSubtle`(#EFE8D8)；夜间是 页面 `darkBg`(#1A1A1A)
   → 卡片 `cardBg`(#252525)
   → 控件面 `surfaceSubtle`(#303030)。输入框用 `fieldBg` / `fieldBgFocused` 表达静息与聚焦，
   不再用聚焦描边。`borderBlue` 只留给「必须勾边才成立」的功能性场景（如图片上的白色控件、
   裁剪框），不作为默认分层手段；组件风格缩略图**只在选中时显示状态环**（2026-12-28 用户要求）：
   选中为 3dp `accentBlue`（「全部风格」网格 2dp），未选中环宽 0、不描边；名称的
   `accentBlue` + SemiBold 字重继续保留；
   另一类功能性细线是 `AppSectionGroup` / `AppSectionGroupPlain` 分组末尾的
   `HorizontalDivider(borderBlue, 1dp)`——它分隔「纸面上的一组设置」，不算卡片外框。
   **另一处例外（2026-12 用户定档）**：顶部「跃然纸上 / 个性定制 / 我的」分段页签轨道用
   `panelTrack` 暖纸减淡 20% 的 #F2EDE0（与全 App 其他凹槽轨道统一），
   选中滑块用 `subTabSlider`（日间纯白 #FFFFFF、夜间 #252525）
   + `AppShadows.control` 落在槽里；轨道本身不描边、不落影。
   曾经的「纯白轨道 + 1dp 发丝边」已随方案 B 下线；
   「全部/文学/诗歌/激励」分类条轨道与「我的」页主题切换轨道一致：日间纯白底 + 1dp
   `borderBlue` 描边、夜间 `panelTrack` 凹槽；未选中 chip 透明让轨道底透出来，
   两排控件因此仍是同一套「白面 + 槽」语言，而不是两套；
3. 选中态与主按钮使用靛填充 `selectBlue`，其上文字/图标一律白色（不再按偏好切换）；
   **状态环**（选中色板的 3dp `accentBlue`、勾选框的 2dp）保留——这是状态而不是分层描边；
   危险操作统一 `dangerRed`；
4. **暗色模式是中性深灰，不再使用蓝紫夜空**：`AppPalette.Dark` 的所有底色/抽屉玻璃令牌
   三通道近似相等；页面底 `#1A1A1A`、抽屉纸面 `#1C1C1C`、卡片 `#252525`、控件面 `#303030`、
   浮起控件 `#313131`、凹槽 `#121212`
   （2026-10 二次反馈：不做接近纯黑的底，中性色阶整体上移一档；再往上会被
   `textTertiary` 在卡片上的 4.5:1 卡住）。不要往暗色调色板里加带蓝/紫偏色的底；
   夜间英雄图压暗也用页面底做 veil，而不是纯黑。`AppColorContrastTest` 锁定中性色与明度台阶；
5. 新增颜色先加进 `AppColors.kt` 并写清语义，不在界面里直接 `Color(0x…)`；
6. **三级灰 `textTertiary` 保持「卡片 / 页面 / 抽屉纸面」的用法约定**：它是 12sp 说明文字
   的最小可用灰（日 #6E675A、夜 #9A9A9A）；暖纸优化后日间在**凹槽面**上分别为
   `surfaceSubtle` `#EFE8D8` 4.59:1、`panelTrack` `#F2EDE0` 4.79:1，虽已过 AA，但凹槽面里的文字
   仍一律用 `textSecondary`（5.36:1 / 5.60:1），保持层级约定。`AppColorContrastTest` 的
   「辅助文字在各类底色上满足 AA」按底色成组断言这条约定。
7. **琥珀分两档用**：`premiumGold` 只作**填充**（其上白字 5.02:1），`premiumGoldDeep`
   才是文字/图标档（夜间 #D9A05B，日间 #A34A08）。把 `premiumGold` 直接当文字用，
   夜间只有 3.05:1。
8. **对比度是硬门槛，仅一处已确认例外**：正文/标题/链接在其背景上 ≥ 4.5:1，图标、状态描边、
   开关等非文字元素 ≥ 3:1。靛主色白字日 7.16:1、夜 4.57:1；历史上 `#42B8EC` 配白字
   2.26:1 的「产品例外」已随方案 B 下线，不要再加回来。2026-12-30 暖纸优化后，
   日间状态色 `dangerRed` / `successGreen` 在暖纸凹槽面 `surfaceSubtle` `#EFE8D8` 上
   分别为 4.46:1 / 4.49:1，略低于 4.5——为保持语义色和凹槽色值不动，经用户拍板接受这条例外；
   `AppColorContrastTest` 以 4.45 / 4.49 下限单独锁定，其余配对（含夜间同组）仍按 4.5 / 3:1
   逐对卡死，不要把例外复制到新用途。

## 4. 形状与间距

| 令牌 | 值 | 用途 |
| --- | --- | --- |
| `AppShape.card` | 16dp | 所有内容卡片 |
| `AppShape.button` | 12dp | 主/次按钮、输入框、提示条 |
| `AppShape.chip` | 50%（全胶囊） | 筛选胶囊、勾选 chip |
| `AppShape.swatch` | 10dp | 方形缩略色块、直角变体 |
| `AppShape.thumbnail` | 10dp | 预设缩略图 |
| `AppShape.badge` | 6dp | 免费/分类角标 |
| `AppShape.dialog` | 20dp | 弹窗底板 |
| `AppShape.menu` | 14dp | 长按/溢出菜单底板 |
| `AppShape.sheet` | 顶部 32dp | 主界面底部抽屉 |
| `AppShape.pill` | 50% | 浮动「录入新句」按钮、选中勾选角标 |
| `AppShape.track` | 12dp | 凹槽轨道（分类筛选条 / 顶部分段页签 / 主题三档） |
| `AppShape.slider` | 9dp | 轨道内的滑块（与轨道同心：12 − 3dp 内边距） |
| `AppShape.check` | 5dp | 勾选框 |
| `AppShape.handle` | 2dp | 抽屉把手 |

间距：`AppSpacing.screen`(20) / `cardPadding`(16) / `sectionGap`(16) / `itemGap`(12) /
`controlGap`(12) / `iconGap`(8) / `tight`(4)。

阴影只有三档（`ui/theme/AppShadows.kt`）：`card` 10dp（区块卡片贴在页面上）、
`dialog` 16dp（弹窗与浮层）、`control` 3dp（页签滑块等小控件）。基色是中性黑
（ambient 10% / spot 18%），圆角外围必须 `clip = false`，否则阴影会被自己的容器裁掉。

### 4.0 触控热区

- 所有可点击元素的**热区不小于 48×48dp**（Android / Material 标准）。
- 视觉可以更小，但必须把 `clickable` 放在 48dp 的外层容器上，或使用自带 48dp 热区的
  `IconButton` / `RadioButton` / `Slider`；**不要**用 `Modifier.size(28.dp)` 直接压小 `IconButton`。
- 相邻热区之间至少留 8dp；空间不够时收进溢出菜单（参考分类管理里的「更多」），不要并排塞四颗小图标。
- 纯文字链接（协议、备案号）用 `padding(vertical = 16.dp)` 把行高撑到 48dp；
  **不铺水波纹**（`indication = null`），否则内边距上会显出一块矩形灰层，
  看起来像文字外多了一圈阴影。按压回执只由 `bouncyPress` 的轻微缩放承担。
- 分类筛选胶囊视觉 32dp，**外层容器 48dp 承担热区**（`AppFilterChip`）：分类条本身高 48dp，
  改成 48dp 热区不会把行撑高，只是命中范围从 32dp 补到 48dp（2026-12 审查发现原来手指稍偏就点错分类）。
- **浮动菜单行 48dp**（`AppMenuItemRow`，见 §6）。2026-12 起取消原先 44dp 的例外：
  删除金句是菜单第一屏的破坏性动作，按 48dp 走；行内边距 16dp 仍是标准值。

## 4.1 顶部主视觉

主界面顶部（状态栏 → 页签行 → 组件预览）固定铺一张本地森林草地插画。
**顶栏整行已撤掉**（2026-12）：品牌字、刷新、会员入口都不再常驻插画顶部，
插画从状态栏直接开始。

- **全版本统一 edge-to-edge**：`MainActivity.onCreate` 显式调用 `enableEdgeToEdge()`，
  Android 7–14 与 Android 15+ 行为一致（状态栏透明、插画延伸到状态栏后面）。
  `MainScreenBackground` 的 `Scaffold` 用默认 `contentWindowInsets = systemBars` 消费
  顶部/底部安全区，插画画在 Scaffold 之外；各页签底部自行 `navigationBarsPadding()`
  （文库 FAB、保存条、「我的」页内容），键盘由抽屉的 `imePadding()` 让位；
  全屏 Dialog 是独立窗口，自行 `decorFitsSystemWindows = false` 并由
  `DialogSystemBarsFollowTheme()` 同步系统栏图标明暗，页面内用 `statusBarsPadding()` /
  `navigationBarsPadding()` 避让；
- 素材：`app/src/main/res/drawable-nodpi/meadow_preview_background.webp`（1536×1536，WebP q90，约 421KB）。
  App 背景选择模块已移除，主界面不提供背景切换；
- 布局：`MainScreenBackground(heroHeight = 实测抽屉上沿)`，图片从屏幕最顶端开始，
  运行时 `ContentScale.Crop` + `TopCenter` 保留左侧树冠、月亮和天空留白；绘制盒比可见 hero 多一个
  32dp 抽屉圆角，保证圆角缺口露出的是图而不是页面底色；图片底部不做渐隐、不做额外压暗，
  插画直接以明暗落差与抽屉分界；
- 可读性：图片顶部是亮蓝天空，页面再叠 38%→20%→透明的黑色暗压；日间插画由 `Image` 的
  `ColorFilter`（`ColorMatrix.setToSaturation(0.85f)`）降饱和 15%，与暖纸底、暖灰文字同温；
  夜间饱和度随主题进度插值回 1.0（原图），夜间 hero 与基线不变（代码滤镜，不重编码素材；
  液态玻璃采样源录制同一绘制结果，圆钮观感同步）；
- **背景只有插画与纯色**：插画以下铺平坦的页面底色 `darkBg`；
- **抽屉是实底**：正式包恒用 `sheetBg` 不透明面板（`solidSheet` 恒为 true），
  `AppShape.sheet` 顶部 32dp 圆角，不画外描边、顶部高光、内阴影，也不给 elevation 落影。
  毛玻璃路径（`hazeEffect` + `HazeStyle`，24dp 模糊、`noiseFactor = 0`、
  `HazeInputScale.Fixed(0.5f)`）只保留在 Design Lab 包里做对照，不要按正式包描述它；
- 抽屉里的控件位置：
  - 同步数据：预览盒右下角的 36dp 白色圆钮（`SheetGlyphButton`，48dp 热区），
    转圈叠在同一颗按钮上；
  - 激活 / 主题：都在「我的」页（会员卡第一块、外观分组里的三档主题），不再占顶栏；
- 主界面固定使用「上方是天空、下方是草地」的森林构图，中间不放主体细节——组件预览卡会盖住画面中部。
- 主界面固定使用「上方是天空、下方是草地」的森林构图，中间不放主体细节——组件预览卡会盖住画面中部。

### 4.2 主视觉预览区液态玻璃控件（2026-12-23）

**只限预览区这几颗，不扩散成全屏材质。** 主视觉同步钮、多组件时的左右切换箭头
使用内部组件 `LiquidGlassIconButton`，左下角的「组件 N」提示使用同一个
`LiquidGlassSurface` 的胶囊版本 `LiquidGlassLabel`。它们都叠在 hero 插画和天空上，
是现在既有真实背景可采样、又不挤占正文阅读的位置。抽屉仍是实底，正文卡片、列表、
弹窗和底部「录入新句」按钮都不改成玻璃。

- **形状与尺寸**：图标按钮仍是 36dp 圆片、48dp 热区、18dp 图标，不改布局、不压预览卡；
  「组件 N」保持 10×4dp 内边距、12sp Medium 的胶囊尺寸，多组件才出现、单组件不占位。
- **真正的折射**：Android 13（API 33）及以上，用 `LiquidGlassBackdropHost` 只录制
  hero 一屏宽 × hero 高，交给圆角 SDF 折射着色器在轮廓边缘弯折背景，辅以轻微色散；
  色散强度压到 0.8，避免小控件边缘出现明显的红蓝重影。圆钮与胶囊共用同一着色器，
  胶囊的圆角半径取高度的一半。
- **表面**：`cardBg` 派生的半透明乳白 tint（0.68）+ 左上斜向反光 + 1dp 细亮边 +
  `AppShadows.control`。图标继续跟主题用 `accentBlue`；胶囊提示在玻璃态用主题墨字
  `textPrimary`，不新增第二套交互色。
- **回退**：API 24–32、Robolectric 像素基线与 Android Studio 预览保持旧观感：
  图标按钮是实底白圆钮，与旧 `SheetGlyphButton` 同尺寸同语义；「组件 N」仍是原来的
  半透明黑胶囊 + 白字；不绘制采样层、不加影，现有主界面基线的像素保持一致。
  API 33+ 但仍不满足条件（着色器创建失败）也走同一条回退。
- **点击与可读性**：`bouncyPress` 沿用现有按压弹性；同步中转圈替换图标而非叠加，
  三个图标入口保留各自无障碍标签与禁用态；「组件 N」胶囊继续带
  「当前第 X 个组件，共 Y 个」描述，不变成可点击控件。
- **性能护栏**：只录 hero 而不是全屏；预览区最多同时三颗小玻璃片（同步、当前方向的
  左右箭头、「组件 N」），不在正文列表或滚动内容上重复；每次绘制前只在尺寸变化时
  更新 uniform。不要把它当成抽屉毛玻璃回退路径复活：那次下线的原因是整屏每帧模糊与
  文字透底，和预览区这几颗小控件不是同一个成本量级。

## 5. 动效

统一入口 `AppMotion`：

| 令牌 | 值 | 用途 |
| --- | --- | --- |
| `FastMs` | 140ms | 退出/淡出 |
| `StandardMs` | 220ms | 颜色、边框、按压缩放、预览 Crossfade |
| `ThemeMs` | 420ms | 全屏日夜切换（大块明暗变化要比控件颜色过渡更从容） |
| `easing` | FastOutSlowIn | 大多数状态切换 |
| `decelerate` | LinearOutSlowIn | 进场 |
| `PressedScale` | 0.97 | 按压反馈（步进器圆钮用 0.90，见 `AppNumberStepperRow`） |

位移类动效不走固定时长，走四档弹簧：`standard()`（临界阻尼、380 刚度，选中态与指示器）、
`emphasized()`（低刚度，展开/收起这类大块内容）、`entrance()`（带一点柔和过冲的入场）、
`reorder()`（900 刚度、不回弹，拖拽让位专用）。颜色与透明度才用 tween。

**点击回弹（`Modifier.bouncyPress`）**：按下缩到 0.97，松手先弹到 1.03 再落回 1，
给「这一下已经触发」一个可读的收尾动作。与只做按压缩放的 `pressScale` 并存：
主/次按钮、文字按钮、筛选胶囊、`CheckChip` 等可点控件用回弹；拖走取消不弹，
禁用或加载中不弹。步进器圆钮保留自己的 0.90 缩放与浅蓝回执。

**胶囊的点按回执只有缩放这一种**：胶囊不再使用 Material 水波纹/按压高亮。
水波纹会在按下时把底色压暗，松手后回弹又亮一次，与选中态变色叠在一起读成
「变了两次色」。分类胶囊自绘（不再用 `FilterChip`），`CheckChip` 用
`indication = null`，两者的选中态都只用 220ms 的颜色过渡，点按只由回弹表达。

已统一的交互：

- **分段页签**：指示器跟手位移；文字/图标颜色按 pager 实时位移在 `textGray` 与 `textPrimary`
  之间插值，不再“块滑到一半、字还是全灰”；轨道是 `panelTrack` 减淡暖纸凹槽（12dp 圆角、48dp 高、
  上下各留 3dp 热区），滑块是 36dp `subTabSlider` 纯白底 + `AppShadows.control` 3dp 软影（9dp 圆角、
  与轨道同心）。导航不再用实心靛把注意力从内容上抢走——主色只留给真正的操作按钮；
- **筛选胶囊 / 勾选胶囊**：底色与文字色平滑过渡；`AppFilterChip` 在分类条里未选中填
  `Color.Transparent`，让 `panelTrack` 凹槽透出来（不要填 `cardBg`：白胶囊与白卡片同色，
  日/夜都会糊成一片）；选中是 `selectBlue` 靛底白字；
- **预设缩略图**：**选中显示状态环，未选中不显示环**（2026-12-28 用户定档，取代 2026-12-23 的
  「一律不描边」）。统一封装在 `PresetSelectionRingBox`：环宽 0dp ↔ 3dp `accentBlue`
  （「全部风格」网格 2dp）按 `AppMotion` 过渡，画在圆角裁切内侧，不撑大条目、切换选中不跳动。
  缩略图本身保持圆角裁切，透明区域直接透出页面底色；名称同时变 `accentBlue` + SemiBold，
  **不再叠加「蓝底白勾」角标**。非颜色线索是描边宽度与字重（Normal → SemiBold），读屏侧由
  `onClickLabel = "已选中"`（行内）与 `Role.RadioButton` + `semantics { selected }`（网格）承担。
  横滑行、明信片行、插画行和「全部风格」网格统一这一种规则。
- **风格卡标题**（2026-12-28）：不再有单独的「组件风格」标题行；三个分类标题
  （经典风格 / 可爱活泼风格 / 明信片风格）各自在**同一行右端**挂「全部 N 款 ›」入口，进入的是
  同一个「全部风格」网格页，只是预选标签不同（经典 / 可爱活泼 / 明信片）。入口用
  `sectionTitleAccent`，热区 48dp，右缘与内容右缘对齐。
- **色板**：未选中色块一律不描边、不垫衬底（2026-12 用户反馈：浅色预设外的灰圈像描边/阴影，
  要求去掉）；选中态仍是 3dp `accentBlue` 状态环（色板不属于「组件缩略图」，保留其选中环）。
  「免费」角标仍固定在左下角；
  色块本身不画水波纹（`indication = null`），按压不再铺出矩形灰层；
- **色板批量删除**（2026-12 用户定档）：长按任一色块 → **同一栏**所有色块右上角浮出
  22dp 红底圆形删除符号（白色 X、1.5dp `cardBg` 描边，压在 34dp 色块右上角、整体收在
  本格 48dp 内），
  点符号直接删除、可连续删多个；点空白、点任一色块、按系统返回键都退出。
  字体颜色 / 背景颜色两栏各自独立，删一栏不会点亮另一栏。原先「长按一个、弹窗确认一个」
  的单删流程与确认弹窗已下线。删除符号是色块的兄弟节点而非子节点：作为子节点时会
  被 `combinedClickable` 合并进色块语义，读屏与触摸都只能命中色块；
- **数值步进器（`AppNumberStepperRow`）**：静息圆钮为 `cardBg` 纯白 + 0.5dp `borderBlue`
  发丝描边勾出圆形、`−/+` 用浅蓝 `selectBlue` 粗笔画；按下缩到 0.90、底色铺 `selectBlue` 22%、
  当前值文字转强调蓝，
  每走一格给一记**最轻档**触感（长按连发时限流到约 7 下/秒）。这是全 App 唯一保留触感的地方，
  取舍与强度见 §6 组件条目；
- **颜色预设添加按钮**：字体颜色 / 背景颜色两行的「+」与主按钮一致——按下回弹
  （`bouncyPress`），点击给一记最轻档触感。这是步进器之外唯一给触感的入口（用户定档）。
- **个性定制页吸底保存条（`AdjustSaveBar`）**：悬浮圆角卡片，不铺整宽矩形。
  `AppShape.card` 16dp 圆角 + `AppShadows.card` 弥散阴影、`cardBg` 白底，
  左右与底部按 `AppSpacing.screen` 留边；内部是「28dp 圆形状态图标 + 两行状态 + 可选主按钮」，
  与「录入新句」FAB、内容卡片同一套纸面语言。
  **状态文案必须与真实落库行为一致**（`SaveBarMode`）：
  - `SYNCED`（已防抖落库、桌面已刷新）：`已同步到桌面` + 对勾，安静三级灰；没有待办按钮，
    除非组件尺寸与风格不匹配，这时才出现「调整尺寸」；
  - `SAVED_NO_WIDGET`（有配置行、但桌上还没有组件）：`已保存`，副文案说明放上组件即可显示；
  - `PREVIEW_UNBOUND`（尚未绑定任何配置行）：`预览中`，说明要先录入金句；
  - `PREVIEW_PRO`（会员风格/自定义图片未激活）：`预览中，保存后生效` + 「保存并应用」，
    点击才走付费拦截。
  禁止出现「已保存」与「保存并应用」同屏——那会让人以为改动只有点了按钮才生效。
  **2026-12 起不再常驻**：没有新改动且没有待办动作时整条隐藏；自动落库的改动先显示
  「已同步 / 已保存」约 2 秒，随后基线跟上、条自动收起；点「保存并应用」成功后立即收起。
  只保留两个例外——会员预览要留「保存并应用」，组件尺寸与风格不符要留「调整尺寸」。
  原先的整宽白底 + 1dp 发丝线是结构性分隔的旧语言，已下线；
  **键盘弹起时整条隐藏**（`AdjustSaveBarHost` 读 `WindowInsets.isImeVisible`），
  键盘高度仍由外层 `imePadding` 占位，输入区因此能完整露出；收起键盘后随即恢复。
- **风格预设行**：缩略图统一 180×96dp 卡片盒（`PresetThumbnailBox`，旧版 150×80 的 1.2 倍），内容按
  `WidgetStyle.bestDisplaySize` 等比渲染（4×2 → 180×79、4×4 → 96×96），方形风格不再被压扁。
  行内可双向滚动；右滑返回「跃然纸上」不再由行自己判断（旧版 `pageBackAtRowStart` 已删除），
  而是统一交给页面级观察者 `swipeBackToPage`（`SwipeBackGesture.kt`）：
  - **只观察、不消费**指针事件：pager 的跟手、行回卷、文本选择全部保持原样，
    观察者只在松手瞬间决定要不要把“本来会弹回去”的拖动补成一次完整翻页；
  - 判定：横向向右、累计位移里横向占优后越过 touch slop，再走 6dp，
    且这次位移没有被横向滚动行用掉——普通区域、滚到最左端的横向行都交给翻页。
    “行有没有动”由 `SwipeBackControlUsage` 打点：挂了 `horizontalControlUsage(state)`
    的横向行自动上报；行滚动了就让位，否则接管。
    **方向按整段手势判，不按“谁先越过 slop”判**：真机起手常先往下沉几像素再横划，
    斜向起手时外层纵向列表会先吃掉 slop、pager 根本不跟手；旧逻辑据此永久放弃，
    同一段手势就时灵时不灵。现在只要整段位移横向占优即可，不要求 pager 真的动过；
  - 「个性定制」页的连续值不再用横向滑条：字号、行距、字间距、外框圆角、背景不透明度
    全部改为 `AppNumberStepperRow`（数值行 + `−/+`，长按连发）。步进器只响应点击，
    不参与横向拖动，页面里任何位置右滑都不需要再给滑条让路；取色弹窗里的
    取色板 / 色相条不在 pager 内，自带 `pointerInput` 拖动，不受此限制；
  - 抽屉顶栏（拖拽把手 + 分段页签）不在 pager 内，单独挂同一个观察者、不要求 pager
    位移；它只包住顶栏，不包 pager，避免与内容层重复触发；
  - 顶部区域（顶栏、预览轮播、组件标签）同样纳入：观察者以**预览 pager** 为参照，
    预览轮播还能往右翻时让轮播自己翻；单个组件或已在第一个预览时右滑返回。
  - **左滑翻下一页与右滑返回同一条判据**（2026-12 补）：`swipeForwardToPage` 挂在
    内容区 pager 上，整段手势横向占优、越过 slop 再走 6dp 即可翻页；横向行自己
    滚动了就让行自己滚，行没动（到边 / 不需要滚）才交给翻页。此前左滑只能靠
    pager 的半页距离 / fling，同样短距离的左滑毫无反应，与右滑不对等，表现在
    「字体 / 颜色」两个模块里就是时而有效、时而无效；
    独占控件（如「我的」页的三档选择器）对两个方向一样让位。
  - 松手后的翻页动画以 `MutatePriority.UserInput` 进入（`animateToPageOnUserInput`）：
    pager 自身的回弹事务还握着滚动锁，标准 `animateScrollToPage`（Default）会被它
    打断；页签点击共用同一入口，所以翻页动画途中点另一个页签仍立即生效；
  - 兜底不变量：pager 只要「位移停止 120ms、无程序化滚动、手指已离开」，就自动吸到
    最近页（`MainAppScreen` 的 settle 看门狗）——任何路径造成的半页状态都不会永久卡死；
- **主/次按钮**：按压缩放到 0.97，松开回弹；
- **教程卡片**：箭头旋转 180°，内容展开/收起带高度与淡入淡出；
- **预览区**：仅预设/形状/背景素材身份切换时 Crossfade 220ms；正文、颜色和数值调整直接更新；
- **列表**：仅前四条首次出现或新增到前四条的金句卡片进场 360ms（滑入 + 淡入）；普通滚动不重复播放。
  金句卡片与区块卡片一样不画描边（层次靠页面/卡片明度台阶 + 软阴影），
  内边距上下 12dp——整卡高度比旧版收约 10%（用户定档）；
- **长按上下文菜单（iOS 式）**：金句卡片长按弹「编辑金句 / 删除金句」，分类 chip 长按弹「重命名 / 删除」
  （`ContextMenuOverlay`）。菜单是**同窗口非模态浮层**（不用 Dialog：弹出后那根手指继续拖动要能立刻
  取消菜单进入排序），页面背景保持原亮度 + 菜单卡（`AppShape.menu` 14dp 圆角 + `surfaceRaised` 明度分层 +
  `AppShadows.dialog` 弥散阴影，不画 1dp 描边），从指尖方向 scale 0.9→1 弹出；原地松手菜单保持打开，点空白处关闭。菜单项 48dp 行高、
  20dp 图标、破坏性项红色，无波纹按压高亮。检测器是
  `longPressMenuDragGestures` 单一状态机——**不能**用 detectTapGestures + detectDragGesturesAfterLongPress
  并行拼装：后者的 onDragStart 在长按超时那一刻就触发（不等移动），会把同时弹出的菜单瞬间关掉（踩过的坑）；
- **⋮ 溢出菜单**：分类管理弹窗每行右侧的「更多」按钮弹「重命名 / 删除」（`AppDropdownMenu`）。
  分类行用 `AppFormRow(verticalPadding = 6.dp)` 收紧上下留白（默认 12dp），行高约 60dp，
  列表区上限 300dp——一屏正好放出 5 个分类；分类再多也在分组内滚动，不把弹窗撑高。
  卡片与行与长按菜单**同一个出处**（`ui/AppMenu.kt`：`AppMenuCard` + `AppMenuItemRow`），
  区别只在浮出方式：它贴在按钮下方（`Popup`，右边缘对齐、下方放不下翻到上方、四周 8dp 钳制），
  **不压暗背景**——菜单卡自身用底色、圆角与阴影建立层级。
  与长按菜单同宽的 176dp 卡片；弹出时 0.9→1 缩放、从靠近按钮的那一角长出来（关闭即时，
  与长按菜单一致，不做退出动画）。
  **不要再用 Material3 `DropdownMenu`**：容器色取 `MenuDefaults.containerColor`（`surfaceContainer`），
  而本项目 `colorScheme` 没接这个槽位，会落回 M3 基线淡紫 #F3EDF7（夜间是另一个灰紫），
  再加 4dp 圆角、无 App 弥散阴影——在白色/深色弹窗上都是一块外来贴纸（2026-10 修复）；
- **长按拖拽排序**：菜单弹出后继续拖动越过 touch slop = 菜单取消、卡片「抬起」（scale 1.03 + 实影）进入排序。
  金句竖列与分类横排共用 `ReorderDragState`。**拖拽期间列表顺序保持不变**，只记录目标下标：
  - 被拖卡片用 graphicsLayer 钉在指尖，并把位移钳在列表视口内（Lazy 会裁掉出视口的子项，
    不钳制的话拖到上沿时整卡会消失）；
  - 被跨过的相邻卡片按「被拖卡片高度 + 行距」整体让开一格，只做绘制位移，不参与布局；
  - 松手时让位收回、被拖卡片滑进目标槽位，动画结束才提交新顺序。

  **不要**再改回「每越过一格就重排列表顺序」：Lazy 会以首个可见项为锚点重排滚动位置，
  拖到上方时整张列表被平移（上方内容消失、下方被顶开），且卡片高度不等时上下两个方向
  平移量不同——这正是 2026-12「上拖和下拖体验不一致」的根因。交换阈值只比较
  「视觉中心 vs 邻居槽位中心」，相邻项按逻辑顺序取，一次手势可连续跨多格，
  快速拖动不会因为等布局回写而丢事件。金句 v8 起有 sort_order 列，升级时按旧显示顺序回填；
  贴近列表边缘自动滚动，手指抬起即停（`isDragging`），避免归位动画追着移动中的槽位。
  分类 chip 与「金句分类管理中心」弹窗内的分类行都支持长按拖拽排序，
  两处共用同一个状态机，弹窗里松手同样走事务化重排序落库。

- **分类筛选条**：整条收进一个 48dp 高的胶囊轨道（`CategoryTabRow`），轨道与「我的」页主题切换
  一致：日间纯白底 + 1dp `borderBlue` 描边，夜间 `panelTrack` 凹槽（**不要**用 `cardBg`：
  选中 chip 与亮白卡片同色，日/夜都会糊成一片）。
  轨道左段是横向滚动的 chip（未选中 chip 填 `Color.Transparent`，让凹槽本色透出来），
  右段固定「→（全部金句）」一颗 48dp 图标按钮，不参与滚动——分类再多、名字再长也挤不掉。
  分类管理不再单设入口：新建走录入/编辑弹窗，重命名/删除/排序都在 chip 长按手势上。
  图标本身不带文字，语义由 `contentDescription`（「全部金句」）承担；
  **它是导航，不是第二条录入路径**，录入金句只有右下角 FAB 一个入口。
  LazyRow 末尾留 8dp `contentPadding`：末位 chip 滚到最右时不能与这颗按钮热区相接。
- **多选批处理**：入口是金句长按菜单里的「多选」（不再占用分类条右段，也不再用底部浮动按钮）。
  进入后筛选条原地换成工具条（取消 / 已选择 N 条 / 全选，下排「移到目录 / 删除」），
  「录入新句」收起。
  - 「录入新句」浮在右下角，高度/边距/阴影集中在 `LibraryFabMetrics`（`ui/library/LibraryFab.kt`）；
    文库列表末尾留白必须由 `LibraryFabMetrics.listBottomClearance` 推导（按钮高 + 边距 + 阴影 + 呼吸区，
    = 106dp），**不要另写魔法数**。页脚滚到底时必须整块停在这条线以上，包括 16dp 弥散阴影与
    页脚自身的下内边距；回归见 `LibraryFooterClearanceTest`。
  - 卡片单击切换勾选：**选中不染整卡底色**，只把右上角复选框换成蓝底白勾
    （未选是空心浅灰圆角方框；**不画灰勾**：缩略尺寸下灰勾会被读成已选，
    而这是批量删除场景）；
  - 全选只作用于**当前筛选**的金句，切换分类不清空已选（可以先选诗歌再补选文学）；
  - 批量移动只改 `category_id`、保留各自 `sort_order`；批量删除与移动都在单个事务内完成；
  - 删除与移动都要二次确认；删除弹窗逐条列出前三条文案，避免「以为只选了三条」；
  - 选择模式下返回键先退出选择，拖拽排序与长按菜单停用。

- **文本输入（流式输出）**：所有文本框在键入时逐字「blur 晕开」——新字符先以约 5dp 高斯模糊 +
  45% 透明度、向下 2dp 出现，在约 420ms 内以温和 ease-out 曲线收拢为清晰墨色并落位，形成流式吐字
  的观感；静止文本不参与动画，系统关闭动画时直接清晰落位。实现在 `ui/AppTextField.kt`
  （BasicTextField 负责光标/选区/IME，文字由 Canvas 逐字绘制）。
  多行框还会按光标位置 `bringIntoView`，把正在输入的行滚进可视区（键盘弹起后同样生效）——
  金句框随内容长高时，不能让新文字落到屏幕或键盘后面。

**系统关闭动画时必须降级。** 用户在开发者选项把「动画时长缩放」关掉、或在无障碍里开
「移除动画」时，`Settings.Global.ANIMATOR_DURATION_SCALE` 为 0。`JugeApplication.onCreate`
会读一次并写进 `AppMotion.systemAnimationsEnabled`；为 false 时：
按压回弹（`bouncyPress`）直接不缩放、长按菜单与 ⋮ 菜单用 `snap()` 落位、
翻页用 `scrollBy` 一帧落位。新增动效时**不能绕过这个开关**，否则「移除动画」在 App 里等于没生效。

**时长只从令牌取。** 全仓不许再出现 `tween(200)`、`tween(160)`、裸 `spring()` 这类字面量：
透明/颜色用 `fast()` / `color`，位移用四档弹簧之一。裸 `spring()` 的默认刚度是 1500，
是 `standard()`（380）的近 4 倍，混进来会让同一次交互的手感明显断层。

`pressScale` 已删除（它一个调用点都没有）。**按压动效只有 `bouncyPress` 一种实现**；
需要「按住内缩、松手平滑复位、不带过冲」时，直接用 `animateFloatAsState` +
`AppMotion.press` 取 `AppMotion.PressedScale`（金句卡片的按下态就是这么写的）。

不要新增超过 400ms 的动画（`ThemeMs = 420` 是唯一例外，专供全屏日夜切换），
也不要给同一次交互叠加两套不同时长的动画。需要新动效时，先在 `AppMotion.kt` 里加令牌，
再在界面引用。

## 6. 共用组件

- `AppSectionCard`：白色圆角卡片 + 16dp 内边距 + 12dp 行距，默认高度变化自动动画；嵌套展开控件可关闭尺寸动画以避免叠加。跃然纸上的金句卡片同样走它
  （左右 16 / 上下 12 的瘦身内边距 + 整卡可点，卡面法律只有这一个出处）。**不画 1dp 描边**：
  卡片与页面的层次靠页面/卡片明度台阶 + 软阴影；
- `AppSectionHeader`：**墨色**区块标题（图标已按产品要求去掉）。2026-12 方案 B 起分组标题
  不再用蓝色——蓝色只表示「可点」，否则"能点"的语义被稀释；
- `AppSectionGroup` / `AppSectionGroupPlain`：去卡片化的设置分组（标题行 + 内容 + 16dp 留白 +
  1dp `borderBlue` 分隔线），内容排布与 `AppSectionCard` 一致但不发阴影、不铺白底；
- `AppSectionLabel`：控件标签，走 `AppTextRole.label`（14sp、`textSecondary`）；
- `AppPrimaryButton` / `AppSecondaryButton` / `AppDangerButton` / `AppTextButton`：
  统一 48dp 最小高度、12dp 圆角、16sp 按钮字、按压缩放（`AppMotion.PressedScale`）。
  按钮文字加大时不再增高按钮，而是把垂直内边距从 12dp 收到 8dp，把高度让给文字。
  **不震**——全 App 只有数值步进器给触感；
- `AppFilterChip`：统一筛选胶囊，**外层 48dp 热区、内层 32dp 可视胶囊**；分类条里未选中填
  `Color.Transparent`（让 `panelTrack` 凹槽透出来），选中为 `selectBlue` 靛底白字，不画描边；
- `CheckChip`：带勾选框的胶囊选项（加粗/倾斜/文字阴影/对齐方式）。金句字体选择复用
  `showCheckBox = false` 的单选变体——同尺寸、同配色，只去掉勾选框，保证「字体选项」与
  「加粗/对齐」两排选项视觉一致（用户反馈字体选项小一档）；
- 「文本内容与字形定制」的对齐控制分两组：**水平对齐**（左/中/右/两端）与**垂直位置**
  （垂直居中 / 顶部对齐），都复用 `CheckChip`；垂直位置对应 `WidgetStyle.verticalAlign`；
- `AppDialogSurface` / `AppDialogTitle`：统一弹窗底板与标题；
- `AppTextField`：全 App 唯一的输入框（原 `appTextFieldColors()` 已下线）。容器不画描边，
  用 `fieldBg`→`fieldBgFocused` 明度台阶表达静息/聚焦；输入时新键入字符**逐字 blur 晕开**
  （约 320ms 内从模糊 + 低透明度收拢清晰）。`minLines`/`maxLines` 由调用方决定，多行框可随
  内容长高、不在框内滚动藏文本（个性定制的金句框就是这种用法：默认 `minLines = 5` 五行，
  让用户一眼看到更多内容，输入超过五行后继续长高）；
- 「个性定制」的金句输入是一张白卡（2026-12-24 起整卡加 0.5dp `borderBlue` 发丝描边，让文本框从页面里突出出来）：正文在上、字数贴底，1dp `borderBlue` 细分隔线后接
  「出处」单行输入框（可选，最长 120 字）。正文失焦（或点进出处行）时，
  `QuoteAttribution.splitTrailing` 会把最后一行尾部的「——作者《书名》」拆进出处框并提示
  「已识别出处，可在下方修改」；出处框已有内容时绝不覆盖。出处与正文一起落库
  （`widget_config.source`，DB v11），组件渲染时在正文安全区最底一行右端用小字展示
  （字号固定 16sp、72% 不透明度、单行省略）。**出处固定在卡片右下角**，
  不随正文的左 / 中 / 右 / 两端对齐移动；底行不再整行专属于出处——正文也可以使用底行，
  末行遇到出处时自动收窄让出右侧位置，保证出处不被挤掉。旧配置仍把署名写在正文里的，
  渲染端用 `QuoteAttribution.resolve` 兼容拆开。
- `AppNumberStepperRow`：数值行 + `−/+` 步进器（48dp 触控热区、长按连发、端点禁用、
  不可调整时用 `disabledHint` 替代按钮）。字号 1sp、行距 0.1x、字间距 0.05em、
  圆角 1dp、不透明度 5% 一档。「个性定制」页**所有步进器标签与分区标签同一条左缘**
  （2026-12-28 对齐收口）：不再按胶囊文字起点另加 12dp 缩进（此前字号 / 行距 / 字间距
  三行比外框圆角、背景不透明度两行靠右）；右侧「+」的可见圆钮右移 7dp 贴齐内容右缘，
  与色板末尾的「+」同列；最左色块的可见左缘与标签同列（48dp 热区保持原尺寸）。
  **这是全 App 唯一保留触感（振动）的控件**（2026-12 用户定档）。此前触感铺满了按钮、
  链接、菜单项、页签与胶囊，用户反馈「所有按钮都震，这个是不对的」——触感一旦处处都有，
  就从「值动了」的信号退化成背景噪音。现在只留这五条数值调节，其余可点性全部由
  按压缩放、底色变化、水波纹表达。
  - 视觉回执三道，都在手指落下那一帧到（不等抬指）：
    内侧 34dp 圆钮缩到 **0.90**（比全局 `PressedScale` 0.97 狠一档——34dp 的小圆钮
    动作小了根本看不见）、静息 `cardBg` 纯白底换成 `selectBlue.copy(alpha = 0.22f)`、
    右侧当前值文字转 `accentBlue`；
  - 圆钮静息态带 **0.5dp `borderBlue` 发丝描边**：纯白圆钮压在白色卡片上会与卡片融成
    一片、读不出「圆形」，这条细边只勾轮廓，不是改版里去掉的 1dp 结构性分层描边；
    禁用态描边同步降到 `disabledGray` 45%；
  - `−/+` 字形由 `PlusMinusGlyph` 用 `Canvas` 直接画（横/竖臂各 13dp、2.6dp 圆头笔画、
    浅蓝 `selectBlue`），**不用** Material 的 `Add`/`Remove` 图标：那两颗字形只占 24dp
    画布的中间一半，落进 34dp 圆钮后只有约 14dp，用户反馈「又小又细、看不清按的是哪一颗」。
    「字体颜色 / 背景颜色」的添加按钮也复用同一笔画与配色，纯白底 + 0.5dp `borderBlue`
    发丝描边勾出方形边界；
  - 触感只挂「走了一格」这一个时机：`haptics.tick()` 一记**最轻档**，
    `VibrationEffect.createOneShot(8ms, amplitude = 1)`——振幅 1/255 是硬件允许的最小非零档。
    不走系统常量，因为厂商映射压不到最低（一加把 `SEGMENT_TICK` 映射成 TICK(STRONG)）；
    无振幅控制的设备退回 `CLOCK_TICK`（系统最轻的一档）。用户关掉系统触感时整条静默；
  - 长按连发：数值照旧每 70ms 进一步（画面跟手），**触感限流到约 7 下/秒**——
    14 步/秒逐格震，即使最轻也会被读成连续的「嗡」，人的触觉分辨上限大约 5–10 下/秒；
  - 端点禁用的按钮不发触感（`clickable(enabled = false)` 不收交互事件）：
    「按了有震动但值不动」比没震动更糟；按下去但值没变（连发被 420ms 阈值吃掉）同样不震。
  真机实测（PJF110 / 一加 Android 16，`dumpsys vibrator_manager`）：
  短按一次 = 1 记；按住 2s = 10 记，间隔约 143ms，全部为最轻档波形（`mWaveformId=1`、35ms）。
- `SaturationValuePanel` / `HueBar`（`ui/ColorPresetControls.kt`）：取色弹窗专用。
  - 弹窗结构（2026-12 用户反馈「手指挡住视线、还得低头看预览」）：顶部固定 59dp
    整块色面预览（自动黑/白文字显示当前 `#RRGGBB`），下方取色区限高 42% 屏高独立滚动，
    面板 / 色相条 / 颜色编码都在滚动区里；预览与底部「取消 / 添加」始终固定可见；
    （2026-12 再调整：按用户反馈「弹窗太大太长」，预览 88dp→59dp、取色板 200dp→133dp，
    两个大色块高度各压低 1/3，其余尺寸不变）
  - 取色板：横向饱和度 0→100%、纵向明度 100%→0%，133dp 高的 `Canvas`，
    底图 =「白→当前纯色相」横向渐变叠「透明→黑」纵向渐变；点按与拖动共用一套坐标换算，连续量不吸附；
    滑块 = 22dp 白环 + 当前色内芯 + 1dp 18% 黑描边，落在白角 / 黑角 / 纯色上都读得出位置；
  - 色相条：24dp 胶囊渐变轨道（七锚点首尾都是红）+ 26dp 白色滑块。
    原先是 5dp 细轨道，用户反馈看不清色阶、按不住，已整体加粗；
  - 两者都挂 `pointerInput` + `awaitEachGesture`，按下即取色、手指移出边界按位置夹取，
    与颜色编码输入框、预览色块、HSV 读数四向联动。
- `AppMenuCard` / `AppMenuItemRow` / `AppDropdownMenu`（`ui/AppMenu.kt`）：浮动菜单的唯一出处。
  卡片 = `surfaceRaised`（日间即 `cardBg` 纯白，夜间比 `cardBg` 亮一档，浮在弹窗上才看得出是另一层）
  + `AppShape.menu` 14dp + `AppShadows.dialog` 弥散阴影 + 上下 4dp 内边距，不画描边；
  行 = 48dp 高、20dp 图标、16dp 行内边距、无波纹按压高亮（日间 `surfaceSubtle`，夜间压到 `cardBg`）。
  长按菜单用它做同窗口浮层（`ContextMenuOverlay`），⋮ 菜单用它做贴按钮的 `Popup`
  （`AppDropdownMenu`，卡片四周留 20dp 阴影空间，否则 Popup 窗口会裁掉弥散阴影）。
  菜单项字号可由调用方给 `labelRole`：普通页 `AppTextRole.body`，16sp 弹窗传 `AppTextRole.dialogBody`；
- ~~`AppDivider`~~：已随「不画 1dp 分割线」改版下线，区块内分组改用 `Arrangement.spacedBy`
  留白与明度台阶表达。

### 6.1 子页面（弹窗）统一规范

二级 / 三级 / 四级页面（从页面逐层打开的弹窗）必须长得像「同一套系统的下一页」，
不能每一层各写一套壳子。规则：

1. **底板统一用 `AppDialogSurface`**：20dp 圆角、`cardBg` 明度底、`AppShadows.dialog`
   弥散阴影、宽度上限 420dp、`usePlatformDefaultWidth = false`、API 31+ 毛玻璃背景。
   不要在弹窗里自己 `clip + background(cardBg)` 拼一个无阴影、窄窗口的壳子
   （取色弹窗曾经这么写，已统一）。
2. **有自己内容的子页面用 `AppDialogHeader(title, onClose)`**：标题 + 右侧 X。
   取色、分类管理、协议全文、背景图裁剪都用它；不要再出现「< 关闭」文字按钮或
   各写一个 `IconButton(Close)`。简单确认框没有自己的内容，不需要 X，用底部取消。
3. **动作收口统一在右下角**：`AppTextButton("取消")` + `AppPrimaryButton(主操作)`；
   危险操作用 `AppDangerButton`。不再使用左右等分的两颗实心按钮。
   **例外——设置页形态**：设置类子页面（如金句分类管理中心）把动作放回内容流里，
   不硬塞到右下角——这类页面本来就靠「列表行 + 分组底」读层级，右下角悬浮按钮反而割裂。
4. **字号随层级一致**：标题一律 `AppDialogTitle`（18/24），正文 `AppType.body`；
   逐行操作的设置页（如金句分类管理中心）用 `AppTextRole.dialogBody`（16sp/Medium），
   但同一弹窗内的菜单、输入、按钮要一起放大（同一个 `style` 传下去），不能只放大某一行。
5. **特殊页面的例外要收窄到内容区**：首启隐私弹窗是合规专用的居中版式，
   且动作区**刻意采用左右等宽并排**（`不同意并退出` / `同意并继续`，各 `weight(1f)`），
   而不是 §6.1.3 的「右下角收口」——拒绝的通路必须与同意同等大小，
   否则会被读成 dark pattern。这是**规范内的例外**，不要照 §6.1.3 把它改成右下角；
   图片裁剪只有「取景画面」是深色（图片编辑惯例），弹窗底板仍跟随主题，
   不允许整屏铺黑、白字标题、自带一套按钮。
6. 新增弹窗前先对照这一页：如果它不能直接复用 `AppDialogSurface` + `AppDialogHeader`
   + 右下角动作，先说明为什么，不要静默另起炉灶。

新增界面时优先复用这些组件；确实需要自绘时，颜色、字号、圆角、时长仍从令牌取。

### 6.2 账户中心「我的」（页签第三页）

账户中心「我的」**不是推入式整屏页面**，而是抽屉顶部分段页签的第三页
（「跃然纸上 / 个性定制 / 我的」三页同构，`MainAppScreen` 的 `subTabPager` 里共用一个 pager）。
它因此**没有左上角返回按钮**，也没有「从右侧滑入」的层叠关系：右滑返回与另外两页是同一条手势
（`swipeBackToPage` → 翻回上一页），返回键同理。此前本节写成「从右侧滑入 + 左上角返回」，
与代码不符，已按现状更正（2026-12 审查）。

已激活用户的会员状态、账户昵称与账号操作都在这一页。

- 与「跃然纸上 / 个性定制」同一套扁平分组：`AppSectionGroup` 的标题 + 内容 + 发丝线，
  **不再套 `AppSectionCard` 白卡**（2026-12 统一）；「关于」的入口行也直接落在纸面上，
  行间用 `borderBlue` 发丝线分隔，行内左右留白为 0，和分组标题左缘对齐；
- **会员块是唯一例外**（2026-12）：外层用 `AppSectionCard` 白卡 + 弥散阴影把付费区抬一档，
  不再另画「会员」分组标题，卡片直接作为页首第一块；其余分组继续保持扁平，不跟着套卡；
  已激活时默认收起为一行头部（36dp 描边皇冠 +「永久会员」+「已激活」+ 随展开旋转的箭头），
  点开后才展示购买时间、激活方式、有效期、授权范围与支付宝找回入口；
  **头部点击只做展开/收起与箭头旋转，不挂 `bouncyPress` 弹动**（2026-12-23 用户要求）；
  未激活保留完整购买引导
  与主按钮；调试包（`BuildConfig.DEBUG`）默认拥有内存会员身份，页底显示「会员状态」开关，
  只改内存、不读写本机激活记录（跟随鸿蒙版 2026-12-19 会员模块改进）；
- **主题切换在「外观」组内，用右侧三档分段控件**（系统 / 浅色 / 深色），不回到开关形态：
  `panelTrack` 凹槽 + `surfaceRaised` 浮起滑块、12dp/9dp 同心圆角，整块 48dp 触控热区、
  可见高度 36dp；三档各有单选语义（`Role.RadioButton`），滑块随状态 220ms 弹簧位移。
  偏好存 `user_prefs.ui_theme_mode`；旧 `ui_theme_dark` 布尔键读取时迁移为浅色/深色，
  **默认仍是浅色**而不是跟随系统，避免深色设备上的老用户升级后突然变黑；
- **没有页内头部**：作为页签页，导航由抽屉顶栏的分段页签承担，
  不再画「返回 + 居中标题」那一行（旧文档的那一条对应的是已下线的推入式形态）；
- **协议入口不在页面内重复**：各页底部 `LegalFooter` 是协议的唯一入口；
- 破坏性动作（注销账号）是**独立按钮**，点它弹独立确认弹窗（`AppDialogSurface` +
  `AppDialogTitle` + 右下角 `取消`/`AppDangerButton`），不在页面里内联展开确认区；
- 整屏页面必须用 `Modifier.pointerInput` 把空区域的手势接住（不能让点击穿透到下层主界面），
  并按需 `statusBarsPadding()` / `navigationBarsPadding()`。

## 7. 验证

- `./gradlew :app:testDebugUnitTest`：包含主界面与首启隐私弹窗的截图 + 语义基线；
- 适配回归：`UiAdaptationTest` 覆盖 100%–200% 系统字体、360dp 小屏、横屏、小屏长文本，
  `LargeFontSaveBarTest` 锁住保存条按钮在 200% 字体下完整可见、不越界；
- 无障碍语义回归：`AccessibilitySemanticsTest` 断言「添加颜色」按钮名称与 `Role.Button`、
  取色弹窗取色板/色相条的 `stateDescription` + `progressBarRangeInfo` + 可调动作、
  单选/复选/开关胶囊与开关控件的角色和状态；`MainClickableLabelAuditTest` 扫描主界面
  三个页签，要求所有可点击节点都有文本或无障碍名称；
- UI 改动确认无误后，删除 `app/src/test/resources/ui-baseline/main.tsv`、`main/`、
  `privacy.tsv`、`privacy/`，先跑一次生成、人工看 `app/build/ui-shots/*.png`，再跑一次通过；
- 小组件渲染基线（`widget-render-baseline.tsv`）不受本规范影响。
