# Edge TTS 试音与对比版

这组文件是「Edge TTS 替代原 `say` 旁白」的实测版本，**没有改动主成片** `promo/juge-promo-1080x1920.mp4` 和主工程代码。

## 先听这两个

1. **四声线试听（31.2 秒）**：[`voice-audition-mixkit.mp4`](voice-audition-mixkit.mp4)
   每段取 0–7.8 秒（钩子 + 品牌），顶部有音色标签，配乐统一使用 Mixkit《Piano Reflections》。
2. **推荐完整版（42 秒）**：[`juge-edgetts-xiaoxiao-mixkit.mp4`](juge-edgetts-xiaoxiao-mixkit.mp4)
   晓晓 + Mixkit《Piano Reflections》，1080×1920 / 30fps，声音与画面时间线不变。

## 所有版本

| 文件 | 旁白 | 配乐 | 用途 |
| --- | --- | --- | --- |
| `voice-audition-mixkit.mp4` | 4 个声线各 7.8 秒 | Mixkit 真实钢琴曲 | 快速选声线 |
| `juge-edgetts-xiaoxiao-mixkit.mp4` | 晓晓（+18%，-2Hz） | Mixkit《Piano Reflections》 | **推荐完整试听版** |
| `juge-edgetts-xiaoxiao-synth.mp4` | 晓晓（同上） | 原脚本合成配乐 | 只替换旁白，隔离变量 |
| `juge-edgetts-xiaoyi-mixkit.mp4` | 晓伊（+20%，-3Hz） | Mixkit《Piano Reflections》 | 清亮女声备选 |
| `juge-edgetts-yunxi-mixkit.mp4` | 云希（+20%，-2Hz） | Mixkit《Piano Reflections》 | 阳光男声备选 |
| `juge-edgetts-yunyang-mixkit.mp4` | 云扬（+22%，0Hz） | Mixkit《Piano Reflections》 | 播音男声备选 |
| `audio/audition_*_mixkit.mp3` | 上述四个声线完整 42 秒 | Mixkit | 纯音频对比 |
| `audio/audition_*_synth.mp3` | 上述四个声线完整 42 秒 | 原合成配乐 | 纯音频对比 |

画面直接复用主成片视频流（`-c:v copy`），只替换音轨。

## Edge TTS 实现要点

- 包版本：`edge-tts 7.4.3`（7.2.8 会因 `Sec-MS-GEC` 校验返回 403，升级后正常）。
- 音色：
  - `zh-CN-XiaoxiaoNeural`：`+18%`，`-2Hz`，温暖女声，主推。
  - `zh-CN-XiaoyiNeural`：`+20%`，`-3Hz`，清亮女声。
  - `zh-CN-YunxiNeural`：`+20%`，`-2Hz`，阳光男声。
  - `zh-CN-YunyangNeural`：`+22%`，`0Hz`，播音男声。
- 逐句生成 8 段后裁掉首尾静音，按原分镜时间点排轨；第 7 句（一次买断）晓晓版做了 1.013× 的 `atempo` 微调以收进转场前。
- 旁白统一后期：高通 85Hz、减少 250/850Hz 浑浊、3.2kHz 提清晰度、7.8kHz 以上轻衰减、`deesser` 去齿音、轻压缩、`loudnorm`，再做峰值限制与 RMS 对齐。
- 与配乐混音后统一母带处理到约 **-14.0 LUFS**，真峰值约 **-1.0 ~ -1.6 dBTP**，LRA 约 1.3–2.5 LU。

## 配乐说明

- 新增对比使用的真实器乐配乐：Mixkit《Piano Reflections》— Ahjay Stelino。
  - 页面：https://mixkit.co/free-stock-music/piano-reflections-22/
  - 许可：Mixkit Stock Music Free License（https://mixkit.co/license/#musicFree），允许用于视频等商业项目；素材原件保存在 `audio/mixkit_piano_reflections.mp3`。
  - 本版截取前 42 秒，做轻度均衡、首尾淡入淡出，并按旁白自动压低约 4–5 dB。
- 若想只看“换 Edge TTS 本身”的效果，听 `juge-edgetts-xiaoxiao-synth.mp4` 或对应的 `*_synth.mp3`。

## 重要备注

- Edge TTS 调用的是 Microsoft Edge 的在线朗读接口，**不是** Azure 官方商用 SLA；内部试听、选声线没有问题，正式商用投放建议用 Azure Speech 的正式授权（同属晓晓 / 晓伊 / 云希 / 云扬音色族）或已授权的 TTS 服务再生成最终版。
- 这次没有换画面，也没有改主成片的文案与节奏；先确认音色和 BGM 方向，再决定是否把它接入正式成片。

## 重建

```bash
bash promo/try-edgetts/run.sh
```

脚本流程：`gen_candidates.py`（在线逐句生成 4 个声线的 8 段）→ 用主工程 `make_audio.py` 重建原合成配乐当对照 → `build_try.py`（排轨、后期、混音、压片）→ `build_audition.sh`（合成四声线试听视频）。需要网络、Playwright 不是必需、但需 `edge-tts`、ffmpeg。中间 WAV 已清理以节省空间，重跑会自动生成。
