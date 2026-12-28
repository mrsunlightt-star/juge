#!/usr/bin/env python3
"""Generate Edge TTS voice candidates for the promo. Not part of the main build."""
import asyncio, subprocess, json, sys
from pathlib import Path
import edge_tts

HERE = Path(__file__).resolve().parent
OUT = HERE / "raw"
OUT.mkdir(parents=True, exist_ok=True)
SEGS = [
    ("01_hook", "有没有一句话，想每天看见？"),
    ("02_brand", "句阁，把喜欢的句子，变成桌面上的一张卡片。"),
    ("03_library", "随手收录，按分类整理。喜欢的每一句，都有地方安放。"),
    ("04_styles", "五十四款风格，五十四种形状，十二款字体。换一张纸，就换一种心情。"),
    ("05_widget", "选一句，调成喜欢的样子，一键同步到桌面。每天解锁，都能和它碰面。"),
    ("06_trust", "没有广告，没有统计 SDK，不设账号，金句只存在你的手机里。"),
    ("07_price", "一次买断，永久有效。之后新增的风格，也直接免费拥有。"),
    ("08_outro", "句阁，Desk Quotes。把阳光与力量，留在每天看得见的地方。"),
]
VARIANTS = {
    "xiaoxiao": ("zh-CN-XiaoxiaoNeural", "+18%", "-2Hz"),
    "xiaoyi":   ("zh-CN-XiaoyiNeural",   "+20%", "-3Hz"),
    "yunxi":    ("zh-CN-YunxiNeural",    "+20%", "-2Hz"),
    "yunyang":  ("zh-CN-YunyangNeural",  "+22%", "+0Hz"),
}

async def synth(variant, voice, rate, pitch, name, text, sem):
    mp3 = OUT / f"{variant}_{name}.mp3"
    wav = OUT / f"{variant}_{name}.wav"
    async with sem:
        for attempt in range(4):
            try:
                await edge_tts.Communicate(text, voice, rate=rate, pitch=pitch).save(str(mp3))
                break
            except Exception as e:
                if attempt == 3: raise
                await asyncio.sleep(1.5 * (attempt + 1))
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", str(mp3), "-ar", "48000", "-ac", "1", str(wav)], check=True)
    return wav

async def main():
    sem = asyncio.Semaphore(3)
    all_tasks = []
    for vn, (voice, rate, pitch) in VARIANTS.items():
        for name, text in SEGS:
            all_tasks.append(synth(vn, voice, rate, pitch, name, text, sem))
    await asyncio.gather(*all_tasks)
    print("generated", len(all_tasks), "files")
    meta = {}
    for vn, (voice, rate, pitch) in VARIANTS.items():
        rows = []
        for name, _ in SEGS:
            wav = OUT / f"{vn}_{name}.wav"
            raw = subprocess.check_output(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", str(wav)], text=True).strip()
            rows.append({"name": name, "wav": str(wav), "raw": float(raw)})
        meta[vn] = {"voice": voice, "rate": rate, "pitch": pitch, "segments": rows}
    (HERE / "candidates.json").write_text(json.dumps(meta, ensure_ascii=False, indent=2))
    print("meta written")

if __name__ == "__main__":
    asyncio.run(main())
