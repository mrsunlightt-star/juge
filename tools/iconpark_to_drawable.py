#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""iconpark_to_drawable.py — 从 @icon-park/svg 取图标并落成 Android VectorDrawable。

## 为什么需要这一步

`@icon-park/svg` 是 **Web/React 用的 SVG 字符串生成器**：每个图标导出的是一个函数，
调用后返回一段 `<svg>…</svg>` 字符串（可变颜色来自 CSS 的 `currentColor`）。
Android 的 VectorDrawable 不认识 SVG 文本，也不接受 `currentColor`，
所以「下载」在本项目里 = 取到 SVG 文本 + 立刻转成 `res/drawable/*.xml`。

## 它做了什么

1. 首次运行时把 `@icon-park/svg` 装到 `tools/.iconpark/`（不进仓库）；
2. 用 Node 调图标函数，按指定主题/描边/颜色生成 SVG；
3. 交给 `tools/svg_to_vectordrawable.py` 转成 VectorDrawable，
   自动处理 `currentColor`、画布缩放（IconPark 是 48，App 常用 24）与 `<rect>` 等基础形状；
4. 打印生成的 XML 与 Compose 用法。

## 用法

    # 单个图标（outline 主题，主色靛蓝，24dp）
    python3 tools/iconpark_to_drawable.py Refresh --color "#2B5B84"

    # 一次多个 + 指定输出目录与描边
    python3 tools/iconpark_to_drawable.py Plus ArrowRight Check \
        --color "#2B5B84" --size 24 --stroke 4 --to app/src/main/res/drawable

    # 双色（two-tone）
    python3 tools/iconpark_to_drawable.py Search --theme two-tone \
        --fill "#2B5B84" --fill2 "#EAF2FA"

图标名就是 npm 包里 `lib/icons/` 的文件名（大驼峰，如 `ArrowRight`、`CheckSmall`）。
列出全部可用名字：`python3 tools/iconpark_to_drawable.py --list`

## 注意

- 生成的是**单色图标资源**；Compile 成 ImageVector 的地方可直接用
  `painterResource(R.drawable.ic_xxx)` + `Icon(tint = 主题色)` 覆盖颜色，
  所以一般让 `--color` 留黑即可，交给 tint 动态着色（日/夜自动跟随）。
- IconPark 是 Apache-2.0。若要做版权声明，在「字体许可」页补一条来源说明。
"""

from __future__ import annotations

import argparse
import json
import os
import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
TOOL_DIR = ROOT / "tools" / ".iconpark"
NODE_MODULES = TOOL_DIR / "node_modules" / "@icon-park" / "svg"
CONVERTER = ROOT / "tools" / "svg_to_vectordrawable.py"

PACKAGE = "@icon-park/svg"
PACKAGE_VERSION = "1.4.2"


def run(cmd: list[str], cwd: Path | None = None, check: bool = True) -> subprocess.CompletedProcess:
    # 统一用 check=False：失败时由调用方打印 stderr。若让 subprocess 抛
    # CalledProcessError，真实报错（Node 的异常栈 / aapt 的诊断）会被异常信息淹没。
    return subprocess.run(cmd, cwd=str(cwd) if cwd else None, check=False,
                          text=True, capture_output=True)


def ensure_package(force: bool = False) -> None:
    """把 npm 包装到 tools/.iconpark（已有就跳过）。"""
    if NODE_MODULES.exists() and not force:
        return
    if shutil.which("npm") is None:
        sys.exit("✗ 找不到 npm。安装 Node.js 后再运行：https://nodejs.org/")
    TOOL_DIR.mkdir(parents=True, exist_ok=True)
    pkg = TOOL_DIR / "package.json"
    if not pkg.exists():
        pkg.write_text(json.dumps({
            "name": "juge-iconpark-tool",
            "private": True,
            "description": "把 @icon-park/svg 转成 Android VectorDrawable 的本地工具依赖",
        }, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"→ 安装 {PACKAGE}@{PACKAGE_VERSION} 到 tools/.iconpark …")
    r = run(["npm", "install", "--silent", f"{PACKAGE}@{PACKAGE_VERSION}"], cwd=TOOL_DIR)
    if r.returncode != 0:
        sys.exit(f"✗ npm 安装失败：\n{r.stderr}")


def list_icons() -> int:
    ensure_package()
    icons_dir = NODE_MODULES / "lib" / "icons"
    names = sorted(p.stem for p in icons_dir.glob("*.js"))
    print(f"{len(names)} 个图标：")
    width = max(len(n) for n in names) + 2
    for i in range(0, len(names), 4):
        print("".join(n.ljust(width) for n in names[i:i + 4]).rstrip())
    return 0


def write_node_script() -> Path:
    """把生成脚本落成文件。

    不用 `node -e`：在 `-e` 模式下 process.argv 的偏移与脚本文件不同，
    参数会错位（表现为 JSON.parse 一律失败）。落文件后 argv[2..] 才有确定含义。
    """
    script = TOOL_DIR / "generate.cjs"
    script.write_text(NODE_SCRIPT, encoding="utf-8")
    return script


NODE_SCRIPT = r"""
const path = require('path');
const base = process.argv[2];
const spec = JSON.parse(process.argv[3]);
const { setConfig } = require(path.join(base, 'lib/runtime/index.js'));
const cfg = spec.config;
setConfig({
  size: String(cfg.size),
  strokeWidth: cfg.stroke,
  strokeLinecap: 'round',
  strokeLinejoin: 'round',
  theme: cfg.theme,
  colors: {
    outline: { fill: cfg.color, background: 'transparent' },
    filled: { fill: cfg.color, background: '#FFFFFF' },
    twoTone: { fill: cfg.color, twoTone: cfg.color2 },
    multiColor: {
      outStrokeColor: cfg.color, outFillColor: cfg.color2,
      innerStrokeColor: '#FFFFFF', innerFillColor: cfg.color2,
    },
  },
  prefix: 'i',
});
const out = {};
for (const name of spec.names) {
  const mod = require(path.join(base, 'lib/icons', name + '.js'));
  const icon = mod.default || mod;
  const props = { theme: cfg.theme };
  if (cfg.theme === 'two-tone') props.fill = [cfg.color, cfg.color2];
  if (cfg.theme === 'multi-color') props.fill = [cfg.color, cfg.color2, '#FFFFFF', cfg.color2];
  out[name] = icon(props);
}
process.stdout.write(JSON.stringify(out));
"""


def generate(names: list[str], args: argparse.Namespace) -> int:
    ensure_package(args.reinstall)
    icons_dir = NODE_MODULES / "lib" / "icons"
    missing = [n for n in names if not (icons_dir / f"{n}.js").exists()]
    if missing:
        sys.exit(
            "✗ 找不到图标：" + "、".join(missing) +
            "\n  用 --list 查看全部可用名称（大小写敏感，脚本内是 BigCamelCase）。"
        )

    spec = {
        "names": names,
        "config": {
            "size": args.size, "stroke": args.stroke, "theme": args.theme,
            "color": args.color, "color2": args.fill2,
        },
    }
    script = write_node_script()
    r = run(["node", str(script), str(NODE_MODULES), json.dumps(spec)])
    if r.returncode != 0:
        sys.exit(f"✗ 生成 SVG 失败：\n{r.stderr}")
    svgs: dict[str, str] = json.loads(r.stdout)

    out_dir = Path(args.to) if args.to else ROOT / "app/src/main/res/drawable"
    out_dir.mkdir(parents=True, exist_ok=True)
    work = TOOL_DIR / "svg"
    work.mkdir(parents=True, exist_ok=True)

    for name in names:
        file_name = "ic_" + "".join(
            ("_" + c.lower()) if c.isupper() else c for c in name
        ).lstrip("_")
        svg_path = work / f"{file_name}.svg"
        svg_path.write_text(svgs[name], encoding="utf-8")
        xml_path = out_dir / f"{file_name}.xml"
        cmd = [
            sys.executable, str(CONVERTER), str(svg_path), str(xml_path),
            "--size", str(args.size), str(args.size),
            "--color", args.color,
            "--name", file_name,
        ]
        if args.verbose:
            cmd.append("-v")
        r = run(cmd)
        if r.returncode != 0:
            sys.exit(f"✗ 转换 {name} 失败：\n{r.stdout}\n{r.stderr}")
        try:
            shown = xml_path.resolve().relative_to(ROOT)
        except ValueError:
            shown = xml_path  # 输出到项目外（对照/临时目录）时就打绝对路径
        print(f"✓ {name:22s} → {shown}")

    print()
    print("Compose 用法（颜色交给 tint，自动跟随日/夜主题）：")
    for name in names:
        file_name = "ic_" + "".join(
            ("_" + c.lower()) if c.isupper() else c for c in name
        ).lstrip("_")
        print(f'  Icon(painterResource(R.drawable.{file_name}), contentDescription = null, tint = accentBlue)')
    return 0


def main() -> int:
    ap = argparse.ArgumentParser(
        description="从 @icon-park/svg 生成 Android VectorDrawable",
        formatter_class=argparse.RawDescriptionHelpFormatter,
    )
    ap.add_argument("names", nargs="*", help="图标名（BigCamelCase，如 Refresh / ArrowRight）")
    ap.add_argument("--list", action="store_true", help="列出全部可用图标名")
    ap.add_argument("--to", default="", help="输出目录（默认 app/src/main/res/drawable）")
    ap.add_argument("--size", type=float, default=24, help="输出尺寸 dp（默认 24）")
    ap.add_argument("--stroke", type=float, default=4, help="IconPark 描边宽度，48 画布下的值（默认 4）")
    ap.add_argument("--theme", default="outline",
                    choices=["outline", "filled", "two-tone", "multi-color"], help="图标主题")
    ap.add_argument("--color", default="#000000", help="主色（默认黑，用于 tint）")
    ap.add_argument("--fill2", default="#EAF2FA", help="two-tone / multi-color 的第二色")
    ap.add_argument("--reinstall", action="store_true", help="强制重装 npm 包")
    ap.add_argument("-v", "--verbose", action="store_true")
    args = ap.parse_args()

    if args.list:
        return list_icons()
    if not args.names:
        ap.error("至少要给一个图标名，或用 --list 查看")
    return generate(args.names, args)


if __name__ == "__main__":
    raise SystemExit(main())
