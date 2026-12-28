#!/usr/bin/env python3
"""奶油闹钟（cream_clock）素材生成器。

「奶油闹钟」是 4×2 经典风格（预设 `p_cream_clock`）：左侧一只双铃奶油色小闹钟，右侧留白排正文。
时间由桌面上的原生 `AnalogClock` 按系统时间走针（见 res/layout/widget_clock_layout.xml），
本脚本只负责把矢量原稿渲成入库位图：

  tools/design/clock_dial.svg         表盘插画（1024×1024）
  tools/design/clock_hand_hour.svg    时针（1024×1024，12 点方向）
  tools/design/clock_hand_minute.svg  分针（1024×1024，12 点方向）
  tools/design/clock_decor.svg        整卡装饰层（2048×1024 透明）：内虚线框、竖向虚线分隔与两端菱形
  app/src/main/res/drawable-nodpi/clock_dial.webp         表盘
  app/src/main/res/drawable-nodpi/clock_hand_hour.webp    时针
  app/src/main/res/drawable-nodpi/clock_hand_minute.webp  分针
  app/src/main/res/drawable-nodpi/clock_dial_blank.webp   全透明同尺寸表盘（给原生 AnalogClock 当占位）
  app/src/main/res/drawable-nodpi/clock_decor.webp        整卡装饰层

用法：
  python3 tools/gen_cream_clock_assets.py
  python3 tools/gen_cream_clock_assets.py --svg-only

依赖：macOS Google Chrome（无头栅格化）、Python 3 + numpy + Pillow（颜色外扩与 WebP 编码）。
随机种子固定；重复运行产物逐字节一致。
"""
import argparse
import base64
import math
import subprocess
import tempfile
from pathlib import Path

import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
DESIGN = ROOT / "tools" / "design"
RES = ROOT / "app" / "src" / "main" / "res" / "drawable-nodpi"
CHROME = "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"

# ---------- 表盘 / 指针（1024 画布，轴心 (512,512)） ----------
D = 1024
CX = CY = 512.0
FACE_R = 372.0
CASE_R = 400.0


def f(v):
    return f"{v:.1f}"


def polar(r, deg):
    a = math.radians(deg)
    return CX + r * math.sin(a), CY - r * math.cos(a)


def arc_path(r, deg0, deg1):
    x0, y0 = polar(r, deg0)
    x1, y1 = polar(r, deg1)
    large = 1 if abs(deg1 - deg0) > 180 else 0
    sweep = 1 if deg1 > deg0 else 0
    return f"M {x0:.1f},{y0:.1f} A {r},{r} 0 {large} {sweep} {x1:.1f},{y1:.1f}"


def bell_svg(bx, by, rot):
    p = [f'<g transform="rotate({rot} {bx} {by})">']
    p.append(f'<line x1="{bx}" y1="{by}" x2="{bx}" y2="{by + 64}" stroke="#DCA043" stroke-width="26" stroke-linecap="round"/>')
    p.append(f'<circle cx="{bx}" cy="{by - 108}" r="23" fill="url(#gGold)" stroke="#D99B3D" stroke-width="5"/>')
    p.append(f'<path d="M {bx - 100},{by} A 100,100 0 0 1 {bx + 100},{by} Z" fill="url(#gBell)" stroke="#E27362" stroke-width="4"/>')
    p.append(f'<rect x="{bx - 112}" y="{by - 14}" width="224" height="30" rx="15" fill="url(#gBell)" stroke="#E27362" stroke-width="4"/>')
    p.append(f'<path d="M {bx - 74},{by - 34} A 82,82 0 0 1 {bx - 32},{by - 92}" fill="none" stroke="#FFDDD3" stroke-width="10" stroke-linecap="round" opacity="0.85"/>')
    p.append(f'<circle cx="{bx + 54}" cy="{by - 52}" r="10" fill="#FFFFFF" opacity="0.35"/>')
    p.append("</g>")
    return "".join(p)


def foot_svg(fx, fy, rot):
    return (f'<g transform="rotate({rot} {fx} {fy})">'
            f'<rect x="{fx - 86}" y="{fy - 47}" width="172" height="94" rx="47" fill="url(#gFoot)" stroke="#DC9F3F" stroke-width="5"/>'
            f'<path d="M {fx - 50},{fy - 22} A 56,56 0 0 1 {fx - 8},{fy - 34}" fill="none" stroke="#FFF3C8" stroke-width="8" stroke-linecap="round" opacity="0.85"/>'
            f'</g>')


DIAL_DEFS = '''
<defs>
  <radialGradient id="gCase" cx="36%" cy="28%" r="82%">
    <stop offset="0" stop-color="#FFF3C0"/>
    <stop offset="0.36" stop-color="#FFDD7B"/>
    <stop offset="0.76" stop-color="#F7BD4B"/>
    <stop offset="1" stop-color="#E9A43A"/>
  </radialGradient>
  <radialGradient id="gFace" cx="40%" cy="34%" r="78%">
    <stop offset="0" stop-color="#FFFFFF"/>
    <stop offset="0.55" stop-color="#FFFDF8"/>
    <stop offset="1" stop-color="#F9EDD8"/>
  </radialGradient>
  <radialGradient id="gBell" cx="34%" cy="24%" r="86%">
    <stop offset="0" stop-color="#FFC4B3"/>
    <stop offset="0.42" stop-color="#FF907C"/>
    <stop offset="1" stop-color="#E96B5B"/>
  </radialGradient>
  <radialGradient id="gGold" cx="34%" cy="28%" r="82%">
    <stop offset="0" stop-color="#FFF2B8"/>
    <stop offset="0.5" stop-color="#FAD062"/>
    <stop offset="1" stop-color="#DFA13A"/>
  </radialGradient>
  <linearGradient id="gFoot" x1="0" y1="0" x2="0" y2="1">
    <stop offset="0" stop-color="#FAD36D"/>
    <stop offset="1" stop-color="#E2A53D"/>
  </linearGradient>
  <filter id="fDrop" x="-12%" y="-12%" width="124%" height="130%">
    <feDropShadow dx="0" dy="16" stdDeviation="15" flood-color="#8A5E36" flood-opacity="0.26"/>
  </filter>
  <filter id="fBlur8" x="-20%" y="-20%" width="140%" height="140%">
    <feGaussianBlur stdDeviation="9"/>
  </filter>
  <clipPath id="cFace"><circle cx="512" cy="512" r="372"/></clipPath>
</defs>
'''


def dial_svg():
    p = []
    # 铃铛（在表壳后）
    p.append(bell_svg(350, 162, -24))
    p.append(bell_svg(674, 162, 24))
    # 小锤子
    p.append('<line x1="512" y1="86" x2="512" y2="152" stroke="#DCA043" stroke-width="22" stroke-linecap="round"/>')
    p.append('<circle cx="512" cy="78" r="27" fill="url(#gGold)" stroke="#D99B3D" stroke-width="5"/>')
    p.append('<path d="M 498,68 A 18,18 0 0 1 508,58" fill="none" stroke="#FFF6D2" stroke-width="6" stroke-linecap="round" opacity="0.9"/>')
    # 小脚（在表壳后）
    p.append(foot_svg(352, 932, -15))
    p.append(foot_svg(672, 932, 15))
    # 表壳
    p.append(f'<circle cx="512" cy="512" r="{CASE_R}" fill="url(#gCase)" stroke="#E5A33C" stroke-width="8"/>')
    p.append(f'<path d="{arc_path(372, 198, 252)}" fill="none" stroke="#FFF8DE" stroke-width="16" stroke-linecap="round" opacity="0.92"/>')
    p.append(f'<circle cx="{polar(372, 186)[0]:.1f}" cy="{polar(372, 186)[1]:.1f}" r="9" fill="#FFF8DE" opacity="0.9"/>')
    p.append(f'<path d="{arc_path(378, 118, 146)}" fill="none" stroke="#D08F2C" stroke-width="10" stroke-linecap="round" opacity="0.35"/>')
    # 表面
    p.append(f'<circle cx="512" cy="512" r="{FACE_R}" fill="url(#gFace)"/>')
    p.append('<g clip-path="url(#cFace)">'
             '<circle cx="512" cy="512" r="364" fill="none" stroke="#B58552" stroke-width="30" opacity="0.28" filter="url(#fBlur8)"/>'
             '</g>')
    p.append(f'<circle cx="512" cy="512" r="{FACE_R}" fill="none" stroke="#F3C76F" stroke-width="10"/>')
    # 12 枚刻度
    for i in range(12):
        deg = i * 30.0
        w = 18 if i % 3 == 0 else 11
        x1, y1 = polar(328, deg)
        x2, y2 = polar(355, deg)
        p.append(f'<line x1="{x1:.1f}" y1="{y1:.1f}" x2="{x2:.1f}" y2="{y2:.1f}" '
                 f'stroke="#6A5140" stroke-width="{w}" stroke-linecap="round"/>')
    # 半点小圆点
    for i in range(12):
        x, y = polar(340, i * 30.0 + 15.0)
        p.append(f'<circle cx="{x:.1f}" cy="{y:.1f}" r="4.2" fill="#C9A47E" opacity="0.9"/>')
    # 数字 12 / 3 / 6 / 9
    for txt, deg in (("12", 0), ("3", 90), ("6", 180), ("9", 270)):
        x, y = polar(258, deg)
        p.append(f'<text x="{x:.1f}" y="{y:.1f}" text-anchor="middle" dominant-baseline="central" '
                 f'font-family="\'Arial Rounded MT Bold\', \'Arial Rounded Bold\', sans-serif" '
                 f'font-size="64" font-weight="bold" fill="#5B4335">{txt}</text>')
    # 轴心
    p.append('<circle cx="512" cy="512" r="30" fill="url(#gGold)" stroke="#D69B3C" stroke-width="5"/>')
    p.append('<ellipse cx="504" cy="503" rx="8" ry="5.5" fill="#FFF5CC" opacity="0.9"/>')
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{D}" height="{D}" viewBox="0 0 {D} {D}">'
            + DIAL_DEFS + '<g filter="url(#fDrop)">' + "".join(p) + "</g></svg>")


HAND_DEFS = '''
<defs>
  <linearGradient id="gHand" x1="0" y1="0" x2="0" y2="1">
    <stop offset="0" stop-color="#66503F"/>
    <stop offset="0.55" stop-color="#4A362B"/>
    <stop offset="1" stop-color="#36261E"/>
  </linearGradient>
  <radialGradient id="gGold" cx="34%" cy="28%" r="82%">
    <stop offset="0" stop-color="#FFF2B8"/>
    <stop offset="0.5" stop-color="#FAD062"/>
    <stop offset="1" stop-color="#DFA13A"/>
  </radialGradient>
</defs>
'''


def hand_svg(kind):
    if kind == "hour":
        body = ('<rect x="486" y="316" width="52" height="256" rx="26" fill="url(#gHand)"/>'
                '<circle cx="512" cy="512" r="62" fill="url(#gHand)"/>'
                '<rect x="499" y="352" width="10" height="118" rx="5" fill="#FFFFFF" opacity="0.15"/>')
    else:
        body = ('<rect x="494" y="210" width="36" height="366" rx="18" fill="url(#gHand)"/>'
                '<circle cx="512" cy="512" r="48" fill="url(#gHand)"/>'
                '<rect x="505" y="244" width="8" height="150" rx="4" fill="#FFFFFF" opacity="0.17"/>'
                '<circle cx="512" cy="512" r="20" fill="url(#gGold)" stroke="#D69B3C" stroke-width="3"/>'
                '<ellipse cx="506" cy="505" rx="6.5" ry="4.5" fill="#FFF5CC" opacity="0.9"/>')
    return f'<svg xmlns="http://www.w3.org/2000/svg" width="{D}" height="{D}" viewBox="0 0 {D} {D}">{HAND_DEFS}{body}</svg>'


# ---------- 整卡装饰层（2048×1024，透明底） ----------
CW, CH = 2048, 1024


def decor_svg():
    # 装饰层只保留内虚线框与竖向虚线分隔（含两端金色菱形）。
    # 太阳 / 云 / 花枝 / 星星已按产品要求去除，避免在正文区造成多余装饰与障碍块。
    parts = []
    # 内虚线框（离卡边 30px，圆角比卡面小 30px）
    parts.append(f'<rect x="30" y="30" width="{CW - 60}" height="{CH - 60}" rx="42" fill="none" stroke="#E8C791" '
                 f'stroke-width="5" stroke-dasharray="18 16" opacity="0.95"/>')
    # 分隔线 + 两端金色菱形
    parts.append('<line x1="844" y1="176" x2="844" y2="848" stroke="#E3BF88" stroke-width="5" '
                 'stroke-linecap="round" stroke-dasharray="14 16"/>')
    parts.append('<rect x="835" y="132" width="18" height="18" rx="4" fill="#F2C66A" transform="rotate(45 844 141)"/>')
    parts.append('<rect x="835" y="876" width="18" height="18" rx="4" fill="#F2C66A" transform="rotate(45 844 885)"/>')
    return f'<svg xmlns="http://www.w3.org/2000/svg" width="{CW}" height="{CH}" viewBox="0 0 {CW} {CH}">{"".join(parts)}</svg>'


# ---------- 栅格化 / 颜色外扩 / WebP ----------
def render(svg_path: Path, png_path: Path, w: int, h: int) -> None:
    cmd = [
        CHROME, "--headless=new", "--disable-gpu", "--hide-scrollbars",
        "--force-device-scale-factor=1", f"--window-size={w},{h}",
        "--default-background-color=00000000",
        f"--screenshot={png_path}", svg_path.resolve().as_uri(),
    ]
    subprocess.run(cmd, check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def bleed(im: Image.Image) -> Image.Image:
    arr = np.array(im.convert("RGBA"))
    rgb = arr[:, :, :3].copy()
    alpha = arr[:, :, 3]
    filled = alpha > 0
    for _ in range(96):
        if filled.all():
            break
        changed = False
        for dy, dx in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            cand = np.roll(filled, (dy, dx), axis=(0, 1))
            src = np.roll(rgb, (dy, dx), axis=(0, 1))
            m = (~filled) & cand
            if m.any():
                rgb[m] = src[m]
                filled = filled | m
                changed = True
        if not changed:
            break
    return Image.fromarray(np.dstack([rgb, alpha]).astype(np.uint8))


def save_webp(png: Path, out: Path) -> None:
    im = Image.open(png).convert("RGBA")
    bleed(im).save(out, "WEBP", quality=93, alpha_quality=100, method=6)
    print(f"[webp] {out.relative_to(ROOT)}  ({out.stat().st_size} bytes)")


def main() -> None:
    parser = argparse.ArgumentParser(description="生成奶油闹钟的位图素材")
    parser.add_argument("--svg-only", action="store_true", help="只输出矢量源稿，不栅格化/编码 WebP")
    args = parser.parse_args()

    DESIGN.mkdir(parents=True, exist_ok=True)
    RES.mkdir(parents=True, exist_ok=True)
    svgs = {
        "clock_dial": (dial_svg(), D, D, "clock_dial.svg"),
        "clock_hand_hour": (hand_svg("hour"), D, D, "clock_hand_hour.svg"),
        "clock_hand_minute": (hand_svg("minute"), D, D, "clock_hand_minute.svg"),
        "clock_decor": (decor_svg(), CW, CH, "clock_decor.svg"),
    }
    for name, (svg, w, h, fname) in svgs.items():
        (DESIGN / fname).write_text(svg, encoding="utf-8")
        print(f"[svg ] tools/design/{fname}")
    if args.svg_only:
        return

    with tempfile.TemporaryDirectory(prefix="cream-clock-") as tmp:
        for name, (_, w, h, _) in svgs.items():
            raw = Path(tmp) / f"{name}.png"
            render(DESIGN / f"{svgs[name][3]}", raw, w, h)
            save_webp(raw, RES / f"{name}.webp")
        # 原生 AnalogClock 的占位表盘：与指针同尺寸的全透明画布
        blank = Image.new("RGBA", (D, D), (0, 0, 0, 0))
        blank_path = RES / "clock_dial_blank.webp"
        blank.save(blank_path, "WEBP", lossless=True, method=6)
        print(f"[webp] {blank_path.relative_to(ROOT)}  ({blank_path.stat().st_size} bytes)")


if __name__ == "__main__":
    main()
