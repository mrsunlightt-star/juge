# 句阁 DeskQuotes · 安卓宣传片

成片：[`juge-promo-1080x1920.mp4`](juge-promo-1080x1920.mp4) · 封面：[`cover-1080x1920.jpg`](cover-1080x1920.jpg) · 分镜文案：[`脚本与分镜.md`](脚本与分镜.md)

## 成片规格

| 项目 | 参数 |
| --- | --- |
| 画幅 | 竖版 9:16 · 1080×1920 · 30 fps |
| 时长 | 42.0 秒 |
| 视频 | H.264 High@4.2 · yuv420p · BT.709 · CRF 17 · 约 3.7 Mbps |
| 音频 | AAC-LC · 48 kHz · 双声道 256 kbps · 约 -14 LUFS |
| 大小 | 约 20 MB |
| 字幕 | 关键文案已直接做进画面，无外挂字幕依赖 |

竖版适合抖音、视频号、小红书、B 站竖屏和手机端官网首屏。画面内的核心口径均取自项目现有官网与安装包：54 款风格 / 54 种形状 / 12 款字体、Android 7.0+、v1.4.0、一次买断 ¥2.99、零广告 / 无统计 SDK / 本地保存 / 不设账号，官网 `puretxt.cn`。

## 内容结构

1. **00:00–00:03** 钩子：有没有一句话，想每天看见？
2. **00:03–00:07** 品牌：句阁 DeskQuotes，把喜欢的句子变成桌面卡片。
3. **00:07–00:12** 收录与整理：真实 App 文库页。
4. **00:12–00:19** 风格玩具箱：54 / 54 / 12 数字动画 + 10 款风格轮播。
5. **00:19–00:25** 桌面组件：从真实定制页切到主屏 4×2 组件，展示同步与换风格。
6. **00:25–00:31** 小承诺：零广告、无统计 SDK、不设账号、本地保存。
7. **00:31–00:36** 买断：¥2.99 永久会员与新增风格免费获得。
8. **00:36–00:42** 品牌落版：官网免费下载 `puretxt.cn`。

## 素材说明

- 风格画面来自项目官网 `juge-website/assets/styles/` 的真实风格素材，使用项目自带字体重新排版为宣传卡片（`src/make_cards.py`）。
- App 文库页、定制页截图由 1.4.0 正式包在 Android 模拟器上实际启动后截取，保存在 `assets/app_library.png`、`assets/app_adjust.png`。
- 主屏与组件演示为按真实桌面组件比例制作的动态示意（4×2 卡片），用于展示“保存后出现在桌面”的效果，不冒充实机录屏。
- 配音为 macOS `say` 中文语音 Tingting 合成（`src/make_vo.py`）；背景音乐、环境音与界面提示音由 `src/make_audio.py` 用 NumPy/SciPy 合成，无第三方曲库版权依赖。

## 源文件与重建

- `src/index.html`：1080×1920 时间线动画页面；`window.renderAt(t)` 是确定性渲染入口。
- `src/make_cards.py`：生成 10 张风格卡片。
- `src/make_vo.py`：生成 8 段中文配音。
- `src/make_audio.py`：合成配乐、转场/提示音、混音与旁白闪避。
- `src/capture.py`：Playwright 逐帧截图。
- `src/preview.py`：抽帧预览（如 `python3 promo/src/preview.py 2.8 14.6 40.5`）。
- `src/build.sh`：一键重建（macOS，需 `say`、Chrome、Playwright、NumPy/SciPy、Pillow、ffmpeg）。
- `audio/`：旁白分段、分轨与混音 WAV。

```bash
# 完整重建（约 3–5 分钟）
bash promo/src/build.sh

# 只重新生成并检查关键帧
python3 promo/src/make_cards.py
python3 promo/src/preview.py 2.8 6.8 14.6 24.9 40.5
```

## Edge TTS 试音对比

主成片仍保留原版本；Edge TTS 的四个声线试音、真实配乐对比版与完整替换样例放在 [`try-edgetts/`](try-edgetts/README.md)。
