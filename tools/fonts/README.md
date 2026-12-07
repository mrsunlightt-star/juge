# 字体子集化

把 `app/src/main/assets/fonts/` 下的字体裁剪到常用字集，减小 APK 体积。

## 为什么需要

9 款内置字体原始合计约 72MB，体积几乎全部来自字形轮廓：`--no-hinting`
对毛笔类字体几乎无效（MaShanZheng 仅 -1.2%），因此**按字符集裁剪是唯一有效的杠杆**。

## 用法

```bash
python3 tools/fonts/subset_fonts.py          # 就地替换字体
python3 tools/fonts/subset_fonts.py --check  # 只测量并报告，不写文件
python3 tools/fonts/subset_fonts.py --dir <目录>  # 处理指定目录（默认 assets/fonts）
```

依赖 `fonttools`（`pyftsubset`）。原字体已入库，可用 `git checkout -- app/src/main/assets/fonts` 还原。
脚本同时处理 `.ttf` 与 `.otf`（思源黑体、思源宋体为 CFF/OTF，输出扩展名与源保持一致）。

## OFL 保留字体名

思源黑体与思源宋体的版权声明里声明了 Reserved Font Name `Source`。OFL 1.1 第 3 条要求
修改版（子集化即修改）不得使用保留名，因此这两款在入库前已把字体内部的 family / full /
PostScript name 改成「句阁黑体 Juge Hei CN」「句阁宋体 Juge Song CN」，**版权与授权声明原样保留**。
`LegalDocs.kt` 的开源许可页与 App 内的字体选项名同步使用「句阁黑体 / 句阁宋体」。
以后重新下载原字体再做子集时，必须重复这一步改名，否则就违反了授权。
对已裁剪过的字体重复执行是幂等的（覆盖数与体积不再变化）。

## 字符覆盖

目标字符集共 9224 个字符，由四部分组成：

1. `charset_common.txt` ——《通用规范汉字表》8105 字（一级 3500 + 二级 3000 + 三级 1605）；
2. ASCII 可打印字符；
3. 拉丁字母扩展（Latin-1 + Latin Extended-A）：`é / ñ / ü`、`© ® °`、`€ £` 等，
   英文金句常带重音字母和符号，不保留会显示成方块；
4. 中文标点、全角字符、常用标点/字母符号/箭头/带圈序号。

裁剪只删除**目标集之外**的冷僻字形：目标集内字符，字体原本能渲染的仍能渲染。
目标集之外的字符会显示为方块。

## 数据来源

`charset_common.txt` 取自《通用规范汉字表》（国务院 2013 年公布），
经 [frankslin/cn-characters-standard](https://github.com/frankslin/cn-characters-standard) 的
`data.js` 提取规范字并校验码位一致（8105 条，0 处不一致）。

字体下载来源：

| 字体 | 文件 | 来源 |
|---|---|---|
| 句阁黑体（思源黑体子集） | `SourceHanSansCN-Regular.otf` | [adobe-fonts/source-han-sans](https://github.com/adobe-fonts/source-han-sans) `SubsetOTF/CN` |
| 句阁宋体（思源宋体子集） | `SourceHanSerifCN-Regular.otf` | [adobe-fonts/source-han-serif](https://github.com/adobe-fonts/source-han-serif) `SubsetOTF/CN` |
| 霞鹜新致宋 | `LXGWNeoZhiSong.ttf` | [lxgw/LxgwNeoZhiSong](https://github.com/lxgw/LxgwNeoZhiSong) v1.067 |
| 霞鹜新晰黑 Screen | `LXGWNeoXiHeiScreen.ttf` | [lxgw/LxgwNeoXiZhi-Screen](https://github.com/lxgw/LxgwNeoXiZhi-Screen) 26.08.21 |
| 霞鹜文楷 | `LXGWWenKai-Regular.ttf` | [lxgw/LxgwWenKaiGB](https://github.com/lxgw/LxgwWenkaiGB)（GB 大陆字形，PostScript 名 `LXGWWenKaiGB-Regular`） |
| 毛笔楷书 | `MaShanZheng-Regular.ttf` | [googlefonts/mashanzheng](https://github.com/googlefonts/mashanzheng) |
| 志莽行书 Zhi Mang Xing | `ZhiMangXing-Regular.ttf` | [google/fonts](https://github.com/google/fonts/tree/main/ofl/zhimangxing) v2.001（上游 [m4rc1e/zhimangxing](https://github.com/m4rc1e/zhimangxing)）；字体内嵌 OFL 1.1 正文（nameID 13） |
| 流江草书 Liu Jian Mao Cao | `LiuJianMaoCao-Regular.ttf` | [google/fonts](https://github.com/google/fonts/tree/main/ofl/liujianmaocao) `LiuJianMaoCao-Regular.ttf` v1.003（上游 [googlefonts/liujianmaocao](https://github.com/googlefonts/liujianmaocao)）；汉字刘正江书写，拉丁 Kimberly Geswein |
| WDXL 滑油字 SC | `WDXLLubrifontSC-Regular.ttf` | [google/fonts](https://github.com/google/fonts/tree/main/ofl/wdxllubrifontsc) v2.001（上游 [NightFurySL2001/WD-XL-font](https://github.com/NightFurySL2001/WD-XL-font)）；站酷庆科黄油体的补字扩充版 |
| jf open 粉圆 JF Open Huninn | `JFOpenHuninn-Regular.ttf` | [justfont/open-huninn-font](https://github.com/justfont/open-huninn-font) v2.1 |
| 英文衬线 EB Garamond | `EBGaramond-Regular.ttf` | [google/fonts](https://github.com/google/fonts/tree/main/ofl/ebgaramond) `EBGaramond[wght].ttf` v1.003，用 `fontTools.varLib.instancer` 取 wght=400 实例 |
| 英文手写 Caveat | `Caveat-Regular.ttf` | [google/fonts](https://github.com/google/fonts/tree/main/ofl/caveat) `Caveat[wght].ttf` v2.000，用 `fontTools.varLib.instancer` 取 wght=400 实例 |

## 效果

| 字体 | 原始 | 子集后 | 覆盖 |
|---|---|---|---|
| SourceHanSansCN-Regular.otf | 8.0M | 1.9M | 8723/9224 |
| SourceHanSerifCN-Regular.otf | 11.1M | 2.5M | 8723/9224 |
| LXGWNeoZhiSong.ttf | 10.0M | 2.9M | 8696/9224 |
| LXGWNeoXiHeiScreen.ttf | 7.3M | 2.1M | 8696/9224 |
| LXGWWenKai-Regular.ttf | 24.6M | 4.2M | 8765/9224 |
| MaShanZheng-Regular.ttf | 5.4M | 5.4M | 6863/9224 |
| ZhiMangXing-Regular.ttf | 3.9M | 3.7M | 6878/9224（字库上限，见下） |
| LiuJianMaoCao-Regular.ttf | 4.7M | 4.6M | 6878/9224（字库上限，见下） |
| WDXLLubrifontSC-Regular.ttf | 9.9M | 4.8M | 7560/9224 |
| JFOpenHuninn-Regular.ttf | 4.7M | 2.0M | 5528/9224 |
| EBGaramond-Regular.ttf | 0.5M | 0.1M | 514/9224（纯拉丁，见下） |
| Caveat-Regular.ttf | 0.3M | 0.1M | 353/9224（纯拉丁，见下） |
| **合计** | **90.4M** | **34.3M** | |

## 授权与注意事项

- **子集化属于「修改字体」**，脚本用 `--name-IDs=* --name-languages=* --name-legacy`
  完整保留 name 表（版权、授权、商标记录，含非英文与 Macintosh 平台），避免丢失授权声明。
- 授权分两档：
  - **OFL 1.1**：思源黑体、思源宋体、霞鹜文楷、毛笔楷书、志莽行书、jf open 粉圆、
    EB Garamond、Caveat。
    OFL 要求：再分发时保留版权与授权声明（本脚本已保留）；不得使用保留字体名
    （Source Han Sans / Source Han Serif 保留名 `Source`）另行命名衍生字体。
  - **IPA Font License 1.0**：霞鹜新致宋、霞鹜新晰黑 Screen（字体内 nameID 13/14 指向
    `https://opensource.org/licenses/IPA/`）。IPA 条款允许嵌入 App 与制作衍生字体，
    但衍生字体须继续以 IPA 条款分发，且不得使用原字体名命名衍生字体。当前仅做子集化、未改名。
- **志莽行书的商标字段**：字体内 nameID 7 为 `ZhongQiFont`、nameID 11/12 指向
  `http://www.zhongqifont.com/`，是中旗字库的商标记录，与该字体本身的中文名「志莽行书」不是同一主体。
  本应用不主张、不使用该商标；脚本的 `--name-IDs=*` 会把它原样保留，属正确行为。
  该字体版权行（nameID 0）未声明 Reserved Font Name，因此子集化后沿用原字体名不违反 OFL 第 3 条。
- **合规落地**：App 内「开源许可」页面（`LegalDocs.OPEN_SOURCE_LICENSES`，入口在页面底部页脚）
  逐款列出上表字体的版权与授权，并附 **OFL 1.1 与 IPA 1.0 的许可证全文**，
  满足 OFL「随分发附版权声明与许可证」与 IPA「附协议副本」的要求。
- **覆盖数**：思源黑体、思源宋体、霞鹜新致宋、霞鹜新晰黑、霞鹜文楷均为完整字库，
  裁剪后仍覆盖目标集 8700+ 字，常用字不会缺字；毛笔楷书与志莽行书自身字库上限较低
  （6878 与 6863，均只到 GB2312），目标集之外的字符会由**系统字体逐字回退渲染**
  ——这是字体本身的限制，与裁剪无关。
  实测：毛笔楷书一级字 3498/3500（缺「啰」「瞭」）、二级字 2812/3000、三级字 328/1605；
  志莽行书的一、二级字覆盖与之完全相同，只是多出 125 个 GB2312 独有汉字（部首与生僻字，
  不在《通用规范汉字表》内）。**两者不是「谁覆盖更好」的关系，只是两种笔锋。**
  jf open 粉圆为台湾繁体圆体，字库以繁体为主，对简体目标集仅覆盖 5528/8968
  （缺 2793 个常用简体字，如「阁、跃、纸、记、录、灵」），缺失字形由系统字体回退渲染，
  这是字体本身的覆盖范围限制，与裁剪无关。
- **纯拉丁字体**：EB Garamond、Caveat 只含拉丁字母与符号，没有汉字字形，
  因此覆盖数只有 514/9224、353/9224——这是设计如此，不是裁剪失误。
  用户用它们排中文金句时，汉字由系统字体回退渲染（`WidgetFont.latinOnly` 标记，
  选项名带「英文」前缀提示用户）。它们带来的体积成本约 200KB，可以忽略。
- `WidgetFontRenderTest` 会逐个渲染内置字体并与系统默认字体比对，
  防止子集化损坏或资源名失配导致 Android 静默回退到系统字体。
  纯拉丁字体用英文样本、并以「同一段英文」的系统默认渲染作基线比对——
  换成不同文字会让比对必然通过，测不出字体会不会其实没生效。
