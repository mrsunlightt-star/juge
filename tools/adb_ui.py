#!/usr/bin/env python3
"""按**语义文本**驱动真机 UI，而不是靠 `input tap/swipe` 猜坐标。

## 为什么需要它

2026-11-29 下架「纸条」时在真机上验证风格行，用 `adb shell input swipe 540 2000 540 900`
往下翻 —— 结果**两次就跳过了整条「经典风格」行**，直接滚到页脚。原因是「个性定制」页的
结构是：纵向 `LazyColumn` 里每一行风格是一个**横向 `ScrollRow`**。猜坐标的滑动手势
既不知道当前在哪一行，也不知道该往哪个轴滑：

- 纵向滑早了/滑多了 → 整行划出视口，目标项等于不存在；
- 想把横向行翻到第 8 个预设，`540` 这个 x 未必落在行内（行有左右内边距）。

于是这里改成：**dump 语义树 → 用文本查真实 bounds → 只在目标所在的那条线上滑**。
`uiautomator dump` 能看到 Compose 的 `text` / `content-desc` 与 `bounds`
（已在 PJF110 / Android 16 上验证），够用了。

## 三个「猜坐标必踩」的坑（都已在脚本里修掉）

1. **横滑必须锚定在卡片带，不能锚在行标题上。**
   行标题（如「经典风格」）在卡片**上方**，拿标题的 y 去 swipe，滑的是标题那一条空白，
   卡片纹丝不动。脚本会从标题下沿往下找第一个 `[Preset Style …]` 节点，用它的垂直中心。
2. **纵向滑动的起点 x 要落在能滚到的地方。**
   曾经以为要放左侧留白（x=40），结果那里根本没有可滚动容器，手势白费。
   实测放屏幕水平中心（x=540）最稳：横向 ScrollRow 不消费纵向拖拽，手势会冒泡给外层。
3. **纵向步长别太大，也别指望标题一直在视口里。**
   一次滑 700px 会把 42px 高的行标题直接送出视口，于是「找不到」其实是「滑过头」。
   脚本默认 `--distance 300`；万一标题已经滚出去，会退化成「视口里最靠上的卡片行」继续横滑。

## 用法

    ./tools/adb_ui.py dump                          # 打印当前界面上所有带文本的节点
    ./tools/adb_ui.py find 经典风格                 # 打印该节点坐标
    ./tools/adb_ui.py tap 个性定制                  # 点它（默认精确匹配，可用 --contains 模糊）
    ./tools/adb_ui.py scroll-to 拟真报纸风 --axis x --anchor 经典风格   # 横向翻到它
    ./tools/adb_ui.py scroll-to 经典风格 --axis y --direction up      # 纵向翻到它

`--direction down` 看后面的内容、`up` 看前面的内容——不要再用 `--from-y/--to-y` 的大小去猜方向。

- `--axis x`：横向翻（风格行）；`--axis y`：纵向翻（页面滚动）
- `--anchor`：先纵向滚到某个行标题，再在该行的垂直中心线上横向翻。
  这才是翻风格行的正确姿势——**没有它就会出现「翻着翻着整行没了」**。
- `--device`：多设备时指定序列号，默认取第一台 `device` 状态的。

退出码：找到并（对 scroll-to）滚到目标 = 0；超时未找到 = 1。
"""

from __future__ import annotations

import argparse
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

REMOTE_DUMP = "/sdcard/ui_dump.xml"


def adb(args: list[str], device: str | None = None) -> str:
    cmd = ["adb"] + ([f"-s{device}"] if device else []) + args
    return subprocess.run(cmd, capture_output=True, text=True, check=False).stdout


def screen_width(device: str) -> int:
    """当前屏幕宽度（px）。用于把纵向滑动的 x 放到水平中心。"""
    out = adb(["shell", "wm", "size"], device)
    m = re.search(r"(\d+)x(\d+)", out)
    return int(m.group(1)) if m else 1080


def pick_device(explicit: str | None) -> str:
    if explicit:
        return explicit
    out = adb(["devices"])
    for line in out.splitlines()[1:]:
        parts = line.split()
        if len(parts) >= 2 and parts[1] == "device":
            return parts[0]
    sys.exit("✗ 没有处于 device 状态的 adb 设备")


def dump(device: str) -> ET.Element:
    """把当前界面 dump 成 XML 树。"""
    adb(["shell", "uiautomator", "dump", REMOTE_DUMP], device)
    raw = adb(["shell", "cat", REMOTE_DUMP], device)
    start = raw.find("<?xml")
    if start < 0:
        sys.exit("✗ uiautomator dump 没有返回 XML（界面可能在动画中，重试一次）")
    return ET.fromstring(raw[start:])


def bounds_of(node: ET.Element) -> tuple[int, int, int, int] | None:
    m = re.match(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", node.get("bounds", ""))
    if not m:
        return None
    x1, y1, x2, y2 = (int(g) for g in m.groups())
    return x1, y1, x2, y2


def labels(node: ET.Element) -> list[str]:
    out = []
    for key in ("text", "content-desc"):
        value = (node.get(key) or "").strip()
        if value:
            out.extend(part.strip() for part in value.split(","))
            out.append(value)
    return out


def find_node(
    root: ET.Element, needle: str, contains: bool = False
) -> tuple[ET.Element, tuple[int, int, int, int]] | None:
    for node in root.iter("node"):
        for label in labels(node):
            hit = needle in label if contains else label == needle
            if hit:
                b = bounds_of(node)
                if b:
                    return node, b
    return None


def first_card_row(root: ET.Element) -> int | None:
    """视口里最靠上那一行预设卡片的垂直中心 y。

    用途：`经典风格` 这类行标题很容易被滚出视口（标题只占 42px，卡片带却有 245px），
    但卡片本身还在。此时按标题找不到锚点，就用首行卡片的中心——横向滑动照样落在行内。
    """
    boxes = []
    for node in root.iter("node"):
        desc = (node.get("content-desc") or "").strip()
        if not desc.startswith("Preset Style"):
            continue
        b = bounds_of(node)
        if b:
            boxes.append(b)
    if not boxes:
        return None
    top = min(b[1] for b in boxes)
    same_row = [b for b in boxes if b[1] < top + 40]
    return (top + max(b[3] for b in same_row)) // 2


def swipe_span(args: argparse.Namespace) -> tuple[int, int]:
    """把 --direction / --distance / --from-y 换算成 (起 y, 止 y)。

    `down` = 看后面的内容 → 手指上移（终点 y 更小）；
    `up`   = 看前面的内容 → 手指下移（终点 y 更大）。
    """
    if args.direction == "down":
        return args.from_y, args.from_y - args.distance
    return args.from_y, args.from_y + args.distance


def describe(root: ET.Element) -> list[str]:
    rows = []
    for node in root.iter("node"):
        text = (node.get("text") or "").strip()
        desc = (node.get("content-desc") or "").strip()
        if not (text or desc):
            continue
        b = bounds_of(node)
        if not b:
            continue
        rows.append(f"{b[0]:>4},{b[1]:>4}  {b[2]-b[0]:>4}x{b[3]-b[1]:<4}  {text or '[' + desc + ']'}")
    return rows


def center(b: tuple[int, int, int, int]) -> tuple[int, int]:
    return (b[0] + b[2]) // 2, (b[1] + b[3]) // 2


def cmd_dump(args: argparse.Namespace) -> int:
    device = pick_device(args.device)
    root = dump(device)
    for row in describe(root):
        print(row)
    return 0


def cmd_find(args: argparse.Namespace) -> int:
    device = pick_device(args.device)
    hit = find_node(dump(device), args.text, args.contains)
    if not hit:
        print(f"✗ 没找到「{args.text}」", file=sys.stderr)
        return 1
    _, b = hit
    cx, cy = center(b)
    print(f"bounds={b}  center=({cx},{cy})")
    return 0


def cmd_tap(args: argparse.Namespace) -> int:
    device = pick_device(args.device)
    hit = find_node(dump(device), args.text, args.contains)
    if not hit:
        print(f"✗ 没找到「{args.text}」", file=sys.stderr)
        return 1
    cx, cy = center(hit[1])
    adb(["shell", "input", "tap", str(cx), str(cy)], device)
    print(f"✓ 点击「{args.text}」@ ({cx},{cy})")
    return 0


def cmd_scroll_to(args: argparse.Namespace) -> int:
    """反复滑动直到目标出现在语义树里。

    关键点（踩过的坑）：横向翻必须锚定在**某一行的垂直中心线**上。
    如果只按屏幕固定 y 去 swipe，纵向位置一偏就滑到了别的行，
    表现是「翻着翻着整行没了」。
    """
    device = pick_device(args.device)
    if not args.gutter_x:
        args.gutter_x = screen_width(device) // 2

    # 横滑端点：forward = 看后面的项（手指左移），backward = 看前面的项（手指右移）
    if args.x_direction == "forward":
        x_from, x_to = args.from_x, args.to_x
    else:
        x_from, x_to = args.to_x, args.from_x

    # 先把页面切到目标所在的那一页。风格行只存在于「个性定制」页，
    # 在「跃然纸上」页怎么滑都找不到——而横向/纵向滑动本身可能把页面带偏。
    if args.ensure:
        root = dump(device)
        if not find_node(root, args.text, args.contains) and not find_node(
            root, args.ensure, args.contains
        ):
            if find_node(root, "跃然纸上"):
                cmd = find_node(root, "跃然纸上")
                cx, cy = center(cmd[1])
                adb(["shell", "input", "tap", str(cx), str(cy)], device)
                print(f"… 切回页签「跃然纸上」")
                time.sleep(args.delay)
        # 再点一下目标页签，确保在正确的那一页
        root = dump(device)
        tab = find_node(root, args.ensure, args.contains)
        if tab:
            cx, cy = center(tab[1])
            adb(["shell", "input", "tap", str(cx), str(cy)], device)
            print(f"… 切到页签「{args.ensure}」")
            time.sleep(args.delay)

    for attempt in range(args.max_attempts):
        root = dump(device)

        hit = find_node(root, args.text, args.contains)
        if hit:
            _, b = hit
            print(f"✓ 找到「{args.text}」bounds={b}（第 {attempt} 次尝试）")
            if args.tap:
                cx, cy = center(b)
                adb(["shell", "input", "tap", str(cx), str(cy)], device)
                print(f"✓ 已点击 @ ({cx},{cy})")
            return 0

        # 每轮都重新取锚点：行可能已经被上一轮滚走
        y_center = None
        if args.axis == "x":
            if not args.anchor:
                sys.exit("✗ --axis x 必须配合 --anchor（行标题），否则不知道在哪一行里横滑")
            anchor = find_node(root, args.anchor, args.contains)
            if not anchor:
                # 标题不在视口（被滚上去了，但卡片行还在）：退化成「视口里最靠上的卡片行」
                first_row = first_card_row(root)
                if first_row is not None:
                    y_center = first_row
                    adb(
                        [
                            "shell", "input", "swipe",
                            str(x_from), str(y_center),
                            str(x_to), str(y_center),
                            str(args.duration),
                        ],
                        device,
                    )
                    print(f"… 第 {attempt + 1} 次横滑（无锚点，用视口首行 y={y_center}）")
                    time.sleep(args.delay)
                    continue
                # 锚点行本身不在视口：先纵向找回来
                swipes = swipe_span(args)
                adb(
                    [
                        "shell", "input", "swipe",
                        str(args.gutter_x), str(swipes[0]),
                        str(args.gutter_x), str(swipes[1]),
                        "300",
                    ],
                    device,
                )
                time.sleep(args.delay)
                continue
            # 关键：行标题（如「经典风格」）在卡片带**上方**，横滑必须落在卡片带上。
            # 拿标题 y 去滑会滑到标题那一行，卡片纹丝不动——这就是最初「翻不动」的原因。
            # 所以从标题下沿往下找第一个 [Preset Style …] 节点，用它的垂直中心。
            anchor_bottom = anchor[1][3]
            # 只取**紧邻标题的那一行**卡片。整页有好几个风格行，每行都有自己的
            # [Preset Style …] 节点；若把所有匹配节点的 top 取 min、bottom 取 max，
            # 得到的中心会落到下面几行去（实测滑到了「可爱活泼风格」行，y=1910）。
            candidates = []
            for node in root.iter("node"):
                desc = (node.get("content-desc") or "").strip()
                if not desc.startswith("Preset Style"):
                    continue
                b = bounds_of(node)
                if not b or b[1] < anchor_bottom - 8:
                    continue
                candidates.append(b)
            if candidates:
                first_top = min(b[1] for b in candidates)
                first_bottom = min(b[3] for b in candidates if b[1] == first_top)
                # 与第一行纵向重叠的才算同一行
                same_row = [b for b in candidates if b[1] < first_bottom]
                y_center = (first_top + max(b[3] for b in same_row)) // 2
            else:
                # 没有卡片语义节点时退回标题中心 + 半行高
                y_center = anchor_bottom + args.anchor_offset
            adb(
                [
                    "shell", "input", "swipe",
                    str(x_from), str(y_center),
                    str(x_to), str(y_center),
                    str(args.duration),
                ],
                device,
            )
        else:
            # 纵向滑动的 x 必须落在**页面左侧留白**里，不能落在横向 ScrollRow 上：
            # 风格行是横向可滚动的，手势起点落在行内会被它吃掉，页面纹丝不动。
            # 实测 PJF110：「个性定制」页的行内边距约 92px，x=40 稳在留白里。
            #
            # 方向语义（别再靠 from/to 的大小去猜，很容易搞反）：
            #   down = 看**后面**的内容 → 手指上移（内容上滚）
            #   up   = 看**前面**的内容 → 手指下移（内容下滚）
            swipes = swipe_span(args)
            adb(
                [
                    "shell", "input", "swipe",
                    str(args.gutter_x), str(swipes[0]),
                    str(args.gutter_x), str(swipes[1]),
                    str(args.duration),
                ],
                device,
            )
        print(f"… 第 {attempt + 1} 次滑动（axis={args.axis}"
              + (f", y={y_center}" if y_center is not None else "") + "）")
        time.sleep(args.delay)

    print(f"✗ {args.max_attempts} 次滑动后仍未找到「{args.text}」", file=sys.stderr)
    return 1


def main() -> int:
    parser = argparse.ArgumentParser(description="按语义文本驱动真机 UI")
    parser.add_argument("--device", help="adb 序列号，默认取第一台")
    sub = parser.add_subparsers(dest="cmd", required=True)

    p = sub.add_parser("dump", help="列出当前界面带文本的节点")
    p.set_defaults(func=cmd_dump)

    p = sub.add_parser("find", help="打印目标节点坐标")
    p.add_argument("text")
    p.add_argument("--contains", action="store_true", help="模糊匹配（子串）")
    p.set_defaults(func=cmd_find)

    p = sub.add_parser("tap", help="点击目标节点")
    p.add_argument("text")
    p.add_argument("--contains", action="store_true")
    p.set_defaults(func=cmd_tap)

    p = sub.add_parser("scroll-to", help="滑动直到目标出现")
    p.add_argument("text")
    p.add_argument("--axis", choices=["x", "y"], default="x")
    p.add_argument("--anchor", help="横向滑动时的行标题（锚定垂直中心线）")
    p.add_argument("--contains", action="store_true")
    p.add_argument("--tap", action="store_true", help="找到后顺便点它")
    p.add_argument("--max-attempts", type=int, default=10)
    p.add_argument("--delay", type=float, default=0.8)
    p.add_argument("--duration", type=int, default=250)
    p.add_argument("--from-x", type=int, default=900)
    p.add_argument("--to-x", type=int, default=200)
    p.add_argument(
        "--distance",
        type=int,
        default=300,
        help="纵向每次滑动的像素距离。别设太大：一屏只有 ~2400px，"
        "一次滑 700px 会把整行标题滑出视口，于是「找不到」其实是「滑过头」（默认 300）",
    )
    p.add_argument("--from-y", type=int, default=1800, help="纵向滑动的起点 y（默认 1800）")
    p.add_argument("--to-y", type=int, default=None, help="已废弃；请用 --distance")
    p.add_argument(
        "--anchor-offset",
        type=int,
        default=160,
        help="找不到 Preset Style 语义节点时，横滑落点取「标题下沿 + 该偏移」（默认 160）",
    )
    p.add_argument(
        "--ensure",
        help="先点这个页签，确保目标所在的那一页是当前页（如「个性定制」）。"
        "滑动可能把页面带偏，风格行只在「个性定制」页存在",
    )
    p.add_argument(
        "--x-direction",
        choices=["forward", "backward"],
        default="forward",
        help="横向滑动方向：forward=看后面的项（手指左移），backward=看前面的项（手指右移）。"
        "已经滑到行尾却还在找前面的项时用 backward（默认 forward）",
    )
    p.add_argument(
        "--direction",
        choices=["down", "up"],
        default="down",
        help="纵向滑动方向：down=看后面的内容，up=看前面的内容（默认 down）",
    )
    p.add_argument(
        "--gutter-x",
        type=int,
        default=0,
        help="纵向滑动的手势 x；0 = 屏幕水平中心（默认）。落在横向风格行上也没关系——"
        "横向 ScrollRow 不消费纵向拖拽，手势会冒泡给外层 LazyColumn",
    )
    p.set_defaults(func=cmd_scroll_to)

    args = parser.parse_args()
    return args.func(args)


if __name__ == "__main__":
    sys.exit(main())
