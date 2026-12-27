#!/usr/bin/env python3
"""合成 Android 版「使用教程」的标注配图。

原始截图来自 1080×2400 的安卓模拟器（juge_api35）：home_light_raw.png 等六张，
默认放在 tmp/tutorial-raw/android/。浅色 / 深色各三张；library 复用 home 原图，
裁掉上半部分只留页签、分类条、列表与「录入新句」。

用法：
    python3 tools/compose_tutorial_shots.py [--raw-dir DIR]

输出写回 app/src/main/res/drawable-nodpi/tut_*.webp。裁切后的宽高比必须与
TutorialGuide.kt 的 imageAspect(...) 一致；编号顺序与 TutorialContent.kt 的 cues 一致。
"""
from __future__ import annotations

import argparse
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parents[1]
OUT_DIR = ROOT / "app" / "src" / "main" / "res" / "drawable-nodpi"
RAW_DIR = ROOT / "tmp" / "tutorial-raw" / "android"
TARGET_WIDTH = 720
FONT_PATHS = [
    "/System/Library/Fonts/Supplemental/Arial Bold.ttf",
    "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",
]
LIGHT_BADGE = (43, 91, 132)   # 浅色 selectBlue #2B5B84
DARK_BADGE = (61, 123, 168)   # 深色 selectBlue #3D7BA8

# (输出名, 原图, 主题, 裁切框 x1,y1,x2,y2, 编号圆心 [(编号, x, y)])
SPECS = [
    ("tut_home_light", "home_light_raw.png", "light",
     (0, 110, 1080, 1580), [(1, 300, 430), (2, 540, 1035), (3, 1000, 1248)]),
    ("tut_home_dark", "home_dark_raw.png", "dark",
     (0, 110, 1080, 1580), [(1, 300, 430), (2, 540, 1035), (3, 1000, 1248)]),
    ("tut_library_light", "home_light_raw.png", "light",
     (0, 860, 1080, 2290), [(1, 840, 1119), (2, 960, 1035), (3, 1000, 1248), (4, 670, 2020)]),
    ("tut_library_dark", "home_dark_raw.png", "dark",
     (0, 860, 1080, 2290), [(1, 840, 1119), (2, 960, 1035), (3, 1000, 1248), (4, 670, 2020)]),
    ("tut_adjust_light", "adjust_light_raw.png", "light",
     (0, 100, 1080, 2250),
     [(1, 300, 430), (2, 540, 1035), (3, 700, 1118), (4, 950, 1350), (5, 760, 1495)]),
    ("tut_adjust_dark", "adjust_dark_raw.png", "dark",
     (0, 100, 1080, 2250),
     [(1, 300, 430), (2, 540, 1035), (3, 700, 1118), (4, 950, 1350), (5, 760, 1495)]),
    ("tut_mine_light", "mine_light_raw.png", "light",
     (0, 100, 1080, 2177), [(1, 580, 1182), (2, 820, 1420), (3, 300, 1630), (4, 830, 1955)]),
    ("tut_mine_dark", "mine_dark_raw.png", "dark",
     (0, 100, 1080, 2177), [(1, 580, 1182), (2, 820, 1420), (3, 300, 1630), (4, 830, 1955)]),
]


def load_font(size: int) -> ImageFont.FreeTypeFont:
    for path in FONT_PATHS:
        if Path(path).is_file():
            return ImageFont.truetype(path, size)
    return ImageFont.load_default()


def compose(raw_dir: Path) -> None:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    font = load_font(40)
    for name, raw_name, theme, crop, markers in SPECS:
        raw_path = raw_dir / raw_name
        if not raw_path.is_file():
            raise SystemExit(f"缺少原始截图 {raw_path}")
        image = Image.open(raw_path).convert("RGB").crop(crop)
        width, height = image.size
        scale = TARGET_WIDTH / width
        image = image.resize((TARGET_WIDTH, round(height * scale)), Image.LANCZOS)
        fill = LIGHT_BADGE if theme == "light" else DARK_BADGE
        for number, x, y in markers:
            cx = (x - crop[0]) * scale
            cy = (y - crop[1]) * scale
            radius = 30
            shadow = Image.new("RGBA", image.size, (0, 0, 0, 0))
            shadow_draw = ImageDraw.Draw(shadow)
            shadow_draw.ellipse([cx - radius - 2, cy - radius + 2, cx + radius + 2, cy + radius + 6],
                                fill=(0, 0, 0, 90))
            shadow = shadow.filter(ImageFilter.GaussianBlur(4))
            image = Image.alpha_composite(image.convert("RGBA"), shadow).convert("RGB")
            draw = ImageDraw.Draw(image)
            draw.ellipse([cx - radius - 4, cy - radius - 4, cx + radius + 4, cy + radius + 4],
                         fill=(255, 255, 255))
            draw.ellipse([cx - radius, cy - radius, cx + radius, cy + radius], fill=fill)
            label = str(number)
            box = draw.textbbox((0, 0), label, font=font)
            draw.text((cx - (box[2] - box[0]) / 2 - box[0], cy - (box[3] - box[1]) / 2 - box[1]),
                      label, font=font, fill=(255, 255, 255))
        out = OUT_DIR / f"{name}.webp"
        image.save(out, "WEBP", quality=84, method=6)
        print(f"生成 {out.relative_to(ROOT)} ({image.size[0]}×{image.size[1]}, {out.stat().st_size} bytes)")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--raw-dir", type=Path, default=RAW_DIR)
    args = parser.parse_args()
    compose(args.raw_dir)


if __name__ == "__main__":
    main()
