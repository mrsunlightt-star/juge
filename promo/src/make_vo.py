#!/usr/bin/env python3
"""Generate the eight Mandarin voiceover segments with macOS Tingting (rate 205)."""
import subprocess
from pathlib import Path
ROOT = Path(__file__).resolve().parents[2]
AUDIO = ROOT / "promo/audio"
AUDIO.mkdir(parents=True, exist_ok=True)
SEGS = [
    ("01_hook", "有没有一句话，想每天看见？"),
    ("02_brand", "句阁，把喜欢的句子，变成桌面上的一张卡片。"),
    ("03_library", "随手收录，按分类整理。喜欢的每一句，都有地方安放。"),
    ("04_styles", "五十四款风格，五十四种形状，十二款字体。换一张纸，就换一种心情。"),
    ("05_widget", "选一句，调成喜欢的样子，一键同步到桌面。每天解锁，都能和它碰面。"),
    ("06_trust", "没有广告，没有统计 SDK，不设账号，金句只存在你的手机里。"),
    ("07_price", "一次买断，永久有效。之后新增的风格，也直接免费拥有。"),
    ("08_outro", "句阁，DeskQuotes。把阳光与力量，留在每天看得见的地方。"),
]
for name, text in SEGS:
    aiff = AUDIO / f"{name}.aiff"
    wav = AUDIO / f"{name}.wav"
    subprocess.run(["say", "-v", "Tingting", "-r", "205", "-o", str(aiff), text], check=True)
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", str(aiff), "-ar", "48000", "-ac", "1", str(wav)], check=True)
    aiff.unlink(missing_ok=True)
    print("VO", name, wav.stat().st_size)
