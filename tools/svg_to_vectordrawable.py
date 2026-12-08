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
    # #RGB / #ARGB → 补全成 6/8 位：Android 虽接受短写，但统一成长写后
    # 与项目里其它 drawable 的写法一致，也便于脚本里做颜色比对。
    hm = re.fullmatch(r"#([0-9a-fA-F]{3,4})", value)
    if hm:
        digits = hm.group(1)
        return "#" + "".join(ch * 2 for ch in digits)
    return value


def resolve_current_color(svg: str, fallback: str = "#000000") -> str:
    """把 `currentColor` 换成具体色值。

    SVG 里 `currentColor` 继承 CSS 的 color 属性，是合法写法；但 Android 的
    VectorDrawable 只接受 `#RRGGBB` / `#AARRGGBB` / 资源引用，写 `currentColor`
    会在资源链接阶段直接失败（`'currentColor' is incompatible with attribute
    strokeColor`）。图标库大量使用它，转换前必须先落成具体色。

    只改颜色属性的取值，不动 path 数据里可能出现同样字样的坐标。
    """
    if "currentColor" not in svg:
        return svg
    for attr in ("fill", "stroke", "stop-color", "flood-color", "color"):
        svg = re.sub(
            rf'(\b{attr}=")\s*currentColor\s*(")',
            lambda m: m.group(1) + fallback + m.group(2),
            svg,
        )
    return svg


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
    """按文档顺序取出所有可绘制元素，带上的属性足够还原观感。

    IconPark 等图标库不只用 `<path>`：方形底板是 `<rect>`、圆点/圆环是
    `<circle>`、分隔线是 `<line>`。只认 `<path>` 会让这些形状**静默消失**
    （例如 Add 图标只剩十字、没有外面那个方框），所以这里先把基础形状
    等价转换成 path 命令再统一处理。
    """
    out: list[dict] = []
    for m in re.finditer(r"<(path|rect|circle|ellipse|line|polyline|polygon)\b([^>]*?)/?>", svg, re.S):
        tag = m.group(1)
        attrs = m.group(2)
        dm = re.search(r'd="([^"]*)"', attrs)
        if tag == "path":
            if not dm:
                continue
            d = re.sub(r"\s+", " ", dm.group(1)).strip()
        else:
            d = shape_to_path(tag, attrs)
            if not d:
                continue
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


def _num(attrs: str, name: str, default: float = 0.0) -> float:
    m = re.search(rf'\b{name}="([^"]*)"', attrs)
    if not m:
        return default
    try:
        return float(m.group(1).rstrip("px"))
    except ValueError:
        return default


def shape_to_path(tag: str, attrs: str) -> str | None:
    """把基础形状等价改写成 path 命令（VectorDrawable 只认 pathData）。

    只覆盖图标里最常见、且不需要弧线精度的形状；rx/ry 的圆角矩形用四个
    二次贝塞尔近似，图标尺寸下与真圆角的偏差肉眼不可见。
    """
    if tag == "rect":
        x, y = _num(attrs, "x"), _num(attrs, "y")
        w, h = _num(attrs, "width"), _num(attrs, "height")
        if w <= 0 or h <= 0:
            return None
        rx = _num(attrs, "rx", _num(attrs, "ry"))
        ry = _num(attrs, "ry", rx)
        if rx <= 0 or ry <= 0:
            return f"M{x:g} {y:g}H{x + w:g}V{y + h:g}H{x:g}Z"
        rx = min(rx, w / 2)
        ry = min(ry, h / 2)
        # 用 k≈0.5523 的三次贝塞尔近似四分之一圆
        kx, ky = rx * 0.5523, ry * 0.5523
        return (
            f"M{x + rx:g} {y:g}H{x + w - rx:g}"
            f"C{x + w - rx + kx:g} {y:g} {x + w:g} {y + ry - ky:g} {x + w:g} {y + ry:g}"
            f"V{y + h - ry:g}"
            f"C{x + w:g} {y + h - ry + ky:g} {x + w - rx + kx:g} {y + h:g} {x + w - rx:g} {y + h:g}"
            f"H{x + rx:g}"
            f"C{x + rx - kx:g} {y + h:g} {x:g} {y + h - ry + ky:g} {x:g} {y + h - ry:g}"
            f"V{y + ry:g}"
            f"C{x:g} {y + ry - ky:g} {x + rx - kx:g} {y:g} {x + rx:g} {y:g}Z"
        )
    if tag in ("circle", "ellipse"):
        cx, cy = _num(attrs, "cx"), _num(attrs, "cy")
        if tag == "circle":
            rx = ry = _num(attrs, "r")
        else:
            rx, ry = _num(attrs, "rx"), _num(attrs, "ry")
        if rx <= 0 or ry <= 0:
            return None
        kx, ky = rx * 0.5523, ry * 0.5523
        return (
            f"M{cx - rx:g} {cy:g}"
            f"C{cx - rx:g} {cy - ky:g} {cx - kx:g} {cy - ry:g} {cx:g} {cy - ry:g}"
            f"C{cx + kx:g} {cy - ry:g} {cx + rx:g} {cy - ky:g} {cx + rx:g} {cy:g}"
            f"C{cx + rx:g} {cy + ky:g} {cx + kx:g} {cy + ry:g} {cx:g} {cy + ry:g}"
            f"C{cx - kx:g} {cy + ry:g} {cx - rx:g} {cy + ky:g} {cx - rx:g} {cy:g}Z"
        )
    if tag == "line":
        return (
            f"M{_num(attrs, 'x1'):g} {_num(attrs, 'y1'):g}"
            f"L{_num(attrs, 'x2'):g} {_num(attrs, 'y2'):g}"
        )
    if tag in ("polyline", "polygon"):
        m = re.search(r'points="([^"]*)"', attrs)
        if not m:
            return None
        nums = [float(v) for v in re.findall(r"-?[\d.]+", m.group(1))]
        if len(nums) < 4:
            return None
        pts = [f"{nums[i]:g} {nums[i + 1]:g}" for i in range(0, len(nums) - 1, 2)]
        head = "M" + "L".join(pts)
        return head + ("Z" if tag == "polygon" else "")
    return None


CAP = {"butt": "butt", "round": "round", "square": "square"}
JOIN = {"miter": "miter", "round": "round", "bevel": "bevel"}


def emit(
    parts: list[dict],
    width: float,
    height: float,
    dx: float,
    dy: float,
    indent: str = "    ",
    scale: tuple[float, float] = (1.0, 1.0),
) -> str:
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
    body = "\n".join(lines)
    sx, sy = scale
    if abs(sx - 1.0) > 1e-6 or abs(sy - 1.0) > 1e-6:
        # 图标库的画布常是 48×48，而 App 里按 24dp 用；直接改 --size 会把图形裁掉一半。
        # 这里在外层整体缩放，路径与描边宽度一起等比缩小，图形才完整。
        inner = "\n".join("    " + line for line in body.splitlines())
        return (
            f'{indent}<group android:scaleX="{fmt(sx)}" android:scaleY="{fmt(sy)}"\n'
            f'{indent}    android:pivotX="0" android:pivotY="0">\n'
            f"{inner}\n"
            f"{indent}</group>"
        )
    return body


def svg_viewbox(svg: str) -> tuple[float, float] | None:
    """读 SVG 的 viewBox 宽高；没有 viewBox 时退回 width/height。"""
    m = re.search(r'viewBox="([^"]*)"', svg)
    if m:
        nums = [float(v) for v in re.findall(r"-?[\d.]+", m.group(1))]
        if len(nums) == 4 and nums[2] > 0 and nums[3] > 0:
            return nums[2], nums[3]
    m = re.search(r'width="([\d.]+)[^"]*"[^>]*height="([\d.]+)', svg)
    if m:
        return float(m.group(1)), float(m.group(2))
    return None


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
    ap.add_argument(
        "--color", default="#000000", metavar="#RRGGBB",
        help="替换 SVG 里 currentColor 的具体色值（图标库默认输出 currentColor，"
             "而 VectorDrawable 不接受这个关键字）。",
    )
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

    svg = resolve_current_color(open(args.input, encoding="utf-8").read(), args.color)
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

    # 视口自适应：SVG 画布（IconPark 是 48）与目标尺寸（App 里常按 24dp）不一致时，
    # 直接按目标尺寸建 viewport 会把图形裁掉一半。这里按画布→目标的比值整体缩放。
    vb = svg_viewbox(svg)
    scale = (1.0, 1.0)
    if vb:
        sx, sy = w / vb[0], h / vb[1]
        # 两边比例一致才缩放；比例不同说明调用方有意要拉伸，交给它自己给 --size
        if abs(sx - sy) < 1e-6 and abs(sx - 1.0) > 1e-6:
            scale = (sx, sy)
    body = emit(parts, w, h, dx, dy, scale=scale)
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
