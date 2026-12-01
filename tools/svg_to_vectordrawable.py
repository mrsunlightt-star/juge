#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""svg_to_vectordrawable.py — 把设计稿 SVG 里的矢量路径转成 Android VectorDrawable。

## 为什么需要它

设计稿里那些「图标 + 数字」「标题字」是**矢量字形轮廓**（设计师导出的 path），
不是字体也不是位图。在 App 里重绘一遍数字/汉字既不忠实也难维护，直接栅格化又会在
4×4 组件（渲染 1125~1824px）下糊掉。VectorDrawable 能原样保留路径，任意缩放都清晰。

## 用法

    python3 tools/svg_to_vectordrawable.py <input.svg> <output.xml> \
        --size W H --translate DX DY [--only fill=#383838,stroke=#383838] [-v]

- `--size`      ：VectorDrawable 的 viewport（一般取设计稿画布，如 258×258；
                 组件几何按比例取值时直接用画布尺寸最省事）
- `--translate` ：把设计稿坐标系平移到组件坐标系（设计稿画布常带 4/2 的边距，
                 组件里原点在卡片左上角，所以通常是 `-4 -2`）
- `--only`      ：只导出指定描边/填充色的路径，`fill=` 与 `stroke=` 可并列，
                 逗号分隔表示「任一命中即导出」。省略则导出全部路径。

路径自带的 `transform="translate(x,y)"` 会被转成嵌套的 `<group android:translateX/Y>`：
VectorDrawable 的 path 不支持逐条 transform，必须用 group。

## 注意

`<clipPath>`、`<filter>`（投影）不会带过来——投影由渲染层按 dp 画（见
`ShapeTraits.cardShadow`），裁剪由 Canvas.clipPath 负责。这两样留在 XML 里只会多出
一层不可控的栅格化。
"""

from __future__ import annotations

import argparse
import re
import sys
import xml.etree.ElementTree as ET

# SVG path 命令，VectorDrawable 的 PathParser 全都支持
SUPPORTED = set("MmLlHhVvCcSsQqTtAaZz")


def parse_paint(value: str | None) -> str | None:
    """把 `rgba(56, 56, 56, 1)` / `#383838` 归一成 `#AARRGGBB` 或 `#RRGGBB`。"""
    if not value:
        return None
    value = value.strip()
    m = re.fullmatch(r"rgba?\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)\s*(?:,\s*([\d.]+)\s*)?\)", value)
    if m:
        r, g, b = (int(m.group(i)) for i in (1, 2, 3))
        a = float(m.group(4)) if m.group(4) is not None else 1.0
        aa = int(round(a * 255))
        return f"#{aa:02X}{r:02X}{g:02X}{b:02X}"
    if value.lower() == "none":
        return None
    return value


def same_color(a: str, b: str) -> bool:
    """两个颜色是否「同一个颜色」。

    设计稿里同一个 #383838 会写成两种形式：填充是 `#383838`（6 位），描边是
    `rgba(56, 56, 56, 1)`（解析成 8 位 `#FF383838`）。直接字符串比对会让
    `--only stroke=#383838` 一条都匹配不到——**图标会整块消失**，而数字还在，
    看上去像「图标没导出」，实际是过滤条件没命中。这里按 ARGB 比，α 缺省视为 FF。
    """
    def argb(v: str) -> tuple[int, int, int, int]:
        v = v.lstrip("#")
        if len(v) == 8:
            return int(v[0:2], 16), int(v[2:4], 16), int(v[4:6], 16), int(v[6:8], 16)
        if len(v) == 6:
            return 255, int(v[0:2], 16), int(v[2:4], 16), int(v[4:6], 16)
        return (0, 0, 0, 0)

    return argb(a) == argb(b)


def parse_translate(transform: str | None) -> tuple[float, float]:
    if not transform:
        return (0.0, 0.0)
    m = re.search(r"translate\(\s*(-?[\d.]+)[\s,]+(-?[\d.]+)\s*\)", transform)
    if not m:
        return (0.0, 0.0)
    return (float(m.group(1)), float(m.group(2)))


def fmt(v: float) -> str:
    """去掉多余的 .0，避免 XML 里出现 `-4.0` 这种末尾噪声。"""
    return f"{v:g}"


def path_data_ok(d: str) -> tuple[bool, str]:
    """粗查 path 命令集：出现 VectorDrawable 不认的命令就报错，而不是默默画歪。"""
    letters = set(re.findall(r"[A-Za-z]", d))
    bad = letters - SUPPORTED
    if bad:
        return False, f"含不支持的路径命令：{sorted(bad)}"
    return True, ""


def collect(svg: str, only: list[tuple[str, str]], min_d: int = 0) -> list[dict]:
    """按文档顺序取出所有 <path>，带上的属性足够还原观感。"""
    out: list[dict] = []
    for m in re.finditer(r"<path\b([^>]*)>", svg, re.S):
        attrs = m.group(1)
        dm = re.search(r'd="([^"]*)"', attrs)
        if not dm:
            continue
        d = re.sub(r"\s+", " ", dm.group(1)).strip()
        fill = parse_paint(re.search(r'fill="([^"]*)"', attrs).group(1)
                           if re.search(r'fill="([^"]*)"', attrs) else None)
        stroke = parse_paint(re.search(r'stroke="([^"]*)"', attrs).group(1)
                             if re.search(r'stroke="([^"]*)"', attrs) else None)
        sw = re.search(r'stroke-width="([^"]*)"', attrs)
        tf = re.search(r'transform="([^"]*)"', attrs)
        if min_d and len(d) < min_d:
            continue
        if only:
            hit = any(
                (kind == "fill" and fill is not None and same_color(fill, color))
                or (kind == "stroke" and stroke is not None and same_color(stroke, color))
                for kind, color in only
            )
            if not hit:
                continue
        out.append({
            "d": d,
            "fill": fill,
            "stroke": stroke,
            "stroke_width": float(sw.group(1)) if sw else 1.0,
            "translate": parse_translate(tf.group(1) if tf else None),
            "line_cap": (re.search(r'stroke-linecap="([^"]*)"', attrs) or [None, "butt"])[1],
            "line_join": (re.search(r'stroke-linejoin="([^"]*)"', attrs) or [None, "miter"])[1],
        })
    return out


CAP = {"butt": "butt", "round": "round", "square": "square"}
JOIN = {"miter": "miter", "round": "round", "bevel": "bevel"}


def emit(parts: list[dict], width: float, height: float, dx: float, dy: float, indent: str = "    ") -> str:
    lines: list[str] = []
    for p in parts:
        tx, ty = p["translate"]
        # 设计稿坐标 → 组件坐标：全部平移量都并进 group，pathData 原样保留
        gx, gy = tx + dx, ty + dy
        need_group = abs(gx) > 1e-6 or abs(gy) > 1e-6
        pad = indent
        if need_group:
            lines.append(
                f'{pad}<group android:translateX="{fmt(gx)}" android:translateY="{fmt(gy)}">'
            )
            pad = indent + "    "
        attrs = [f'android:pathData="{p["d"]}"']
        if p["fill"]:
            attrs.append(f'android:fillColor="{p["fill"]}"')
        else:
            attrs.append('android:fillColor="@android:color/transparent"')
        if p["stroke"]:
            attrs.append(f'android:strokeColor="{p["stroke"]}"')
            attrs.append(f'android:strokeWidth="{fmt(p["stroke_width"])}"')
            attrs.append(f'android:strokeLineCap="{CAP.get(p["line_cap"], "butt")}"')
            attrs.append(f'android:strokeLineJoin="{JOIN.get(p["line_join"], "miter")}"')
        lines.append(f'{pad}<path')
        for attr in attrs:
            lines.append(f"{pad}    {attr}")
        lines.append(f"{pad}/>")
        if need_group:
            lines.append(f"{indent}</group>")
    return "\n".join(lines)


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("input")
    ap.add_argument("output")
    ap.add_argument("--size", nargs=2, type=float, required=True, metavar=("W", "H"))
    ap.add_argument("--translate", nargs=2, type=float, default=(0.0, 0.0), metavar=("DX", "DY"))
    ap.add_argument("--only", default="", help="如 fill=#383838,stroke=#383838")
    ap.add_argument(
        "--min-d", type=int, default=0, metavar="N",
        help="只保留 pathData 长度 ≥ N 的路径。设计稿里「同色底板矩形」与「字形轮廓」"
             "常常同色（如白底与白色标题字），用长度把它们分开，比手抠坐标稳。",
    )
    ap.add_argument("--name", default="", help="VectorDrawable 名（默认取输出文件名）")
    ap.add_argument("-v", "--verbose", action="store_true")
    args = ap.parse_args()

    only: list[tuple[str, str]] = []
    for token in filter(None, (t.strip() for t in args.only.split(","))):
        kind, _, color = token.partition("=")
        normalized = parse_paint(color)
        if normalized is None:
            print(f"✗ 无法解析颜色：{token}", file=sys.stderr)
            return 1
        only.append((kind.strip(), normalized))

    svg = open(args.input, encoding="utf-8").read()
    parts = collect(svg, only, args.min_d)
    if not parts:
        print("✗ 没有匹配到任何 path，检查 --only 条件", file=sys.stderr)
        return 1

    for p in parts:
        ok, why = path_data_ok(p["d"])
        if not ok:
            print(f"✗ {why}\n  {p['d'][:80]}…", file=sys.stderr)
            return 1

    w, h = args.size
    dx, dy = args.translate
    name = args.name or args.output.rsplit("/", 1)[-1].rsplit(".", 1)[0]
    body = emit(parts, w, h, dx, dy)
    xml = (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        "<!-- 由 tools/svg_to_vectordrawable.py 从设计稿 SVG 导出，请勿手改：\n"
        f"     源文件 {args.input.rsplit('/', 1)[-1]}，viewport {fmt(w)}×{fmt(h)}，"
        f"整体平移 ({fmt(dx)}, {fmt(dy)})。\n"
        "     设计稿的投影与裁剪不带过来：投影由 ShapeTraits.cardShadow 按 dp 绘制。 -->\n"
        f'<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        f'    android:width="{fmt(w)}dp"\n'
        f'    android:height="{fmt(h)}dp"\n'
        f'    android:viewportWidth="{fmt(w)}"\n'
        f'    android:viewportHeight="{fmt(h)}">\n'
        f"{body}\n"
        "</vector>\n"
    )
    open(args.output, "w", encoding="utf-8").write(xml)
    if args.verbose:
        print(f"导出 {len(parts)} 条路径 → {args.output}（{len(xml)} 字节）")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
