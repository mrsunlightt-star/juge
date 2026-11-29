#!/usr/bin/env python3
"""核对 docs/component-styles-overview.md 与代码的一致性。

## 为什么需要它

这份文档的 §4 / §5 / §6 / §7 是「清单类章节」，历史上反复漂移：

- `.scratch/style-doc-drift/issues/01` 记过一次大漂移（文档停在重构之前，
  点名 8 个不存在的 presetId、缺 6 个形状）。
- 2026-11-29 下架「纸条」时又漂了一次：文档 §5 写「31 个取值」、表里 33 行，
  代码其实 34 个 —— **当天新增的 `NEWSPAPER` 根本没进 §5**。
- 同一天还栽在**数错条数**上：用 `grep 'presetId = "p_'` 数出 39 条、
  用 `WidgetShape.entries` 数形状，然后把文档改成 38 / 33，其实代码就是 39 / 34。
  原因见下面 `count_presets()` 的注释。

所以这里用**解析而不是 grep**，并且把「文档里自己声称的数字」与「表里的实际行数」
与「代码里的真实定义」三者对齐。三者不一致就报错。

## 用法

    python3 tools/check_style_docs.py          # 核对，不一致则退出码 1
    python3 tools/check_style_docs.py -v       # 同时打印解析出的清单

在 CI 或改完风格后手动跑一次。退出码 0 表示文档与代码一致。
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DOC = ROOT / "docs" / "component-styles-overview.md"
STYLE_KT = ROOT / "app/src/main/java/com/juge/app/data/WidgetStyle.kt"
CATALOG_KT = ROOT / "app/src/main/java/com/juge/app/data/WidgetStyleCatalog.kt"
TRAITS_KT = ROOT / "app/src/main/java/com/juge/app/render/ShapeTraits.kt"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def count_presets(catalog: str) -> list[str]:
    """`PRESETS` 里真正定义的 presetId，**按声明顺序**。

    为什么不能 `grep -c 'presetId = "p_'`：`WidgetStyleCatalog.kt` 里除了
    `PRESETS`，还有 `illustrationStyle()` 这类模板函数，以及文档示例；
    而 `WidgetStyle.kt` 的 `PRESET_LEGACY_LOOKS` / `REMOVED_PRESET_FALLBACKS`
    里还留着**已下架**的 presetId 字面量。直接全文件 grep 会把它们算进来。
    正确做法是只解析 `val PRESETS: List<WidgetStyle> = listOf(...)` 这一段。
    """
    start = catalog.index("val PRESETS: List<WidgetStyle> = listOf(")
    end = catalog.index("\n    )", start)
    block = catalog[start:end]
    return re.findall(r'presetId = "(p_[a-z_0-9]+)"', block)


def count_shapes(style_kt: str) -> list[str]:
    """`WidgetShape` 枚举的全部取值，按声明顺序。"""
    start = style_kt.index("enum class WidgetShape")
    end = style_kt.index("\n}", start)
    block = style_kt[start:end]
    return re.findall(r"^\s{4}([A-Z][A-Z_0-9]*)\([^)]*\).*,?$", block, re.M)


def count_families(traits: str) -> int:
    """`ShapeFamily` 家族的个数（按 `family()` 里实际出现的分支算）。"""
    return len(set(re.findall(r"ShapeFamily\.([A-Z_0-9]+)", traits)))


def section(doc: str, title_prefix: str) -> str:
    """取以 `title_prefix` 开头的那一节，到**下一个同级或更高级**标题为止。

    只找 `\\n## ` 是不够的：`### 7.1` 的下一个 `## ` 在整份 §7 之后，
    会把 7.2 / 7.3 / 7.4 一起吞进来，于是 §7.4 的 `CENTER_CROP` 这类
    缩放模式枚举被当成「不存在的形状」误报。
    """
    start = doc.index(title_prefix)
    level = len(title_prefix) - len(title_prefix.lstrip("#"))
    # 同级（###）或更高级（##、#）的标题都算边界
    boundary = re.compile(rf"\n#{{1,{level}}} ", re.M)
    m = boundary.search(doc, start + len(title_prefix))
    return doc[start:] if m is None else doc[start : m.start()]


def declared_constants(*sources: str) -> set[str]:
    """代码里 `private val XXX_SHAPES = setOf(...)` 这类名单常量的名字。

    文档在反引号里既写形状名也写名单常量名（`SHAPES_WITHOUT_BACKGROUND_COLOR` 等），
    靠后缀猜（`_SHAPES` / `_COLOR` …）永远会漏。这里直接从不源文件里把
    `val` / `const val` 声明的全大写标识符抓出来当白名单。
    """
    names: set[str] = set()
    for src in sources:
        names.update(re.findall(r"\b(?:const\s+)?val\s+([A-Z][A-Z_0-9]{3,})\b", src))
    return names


def main() -> int:
    verbose = "-v" in sys.argv or "--verbose" in sys.argv

    doc = read(DOC)
    catalog = read(CATALOG_KT)
    style_kt = read(STYLE_KT)
    traits = read(TRAITS_KT)
    constants = declared_constants(traits, style_kt, catalog)

    presets = count_presets(catalog)
    shapes = count_shapes(style_kt)
    families = count_families(traits)

    problems: list[str] = []

    # ── §4：全部风格清单 ────────────────────────────────────────────────
    sec4 = section(doc, "## 4. ")
    doc_preset_ids = re.findall(r"\|\s*`(p_[a-z_0-9]+)`", sec4)
    doc_col4_nums = [int(n) for n in re.findall(r"^\|\s*(\d+)\s*\|", sec4, re.M)]

    # 声称的数字：「## 4. 全部 N 个风格清单」
    claimed = re.search(r"## 4\. 全部 (\d+) 个风格清单", sec4)
    if claimed and int(claimed.group(1)) != len(presets):
        problems.append(
            f"§4 标题声称 {claimed.group(1)} 个风格，代码 PRESETS 实际 {len(presets)} 条"
        )
    if len(doc_preset_ids) != len(presets):
        problems.append(
            f"§4 表格列了 {len(doc_preset_ids)} 条 presetId，代码 PRESETS 实际 {len(presets)} 条"
        )
    missing = [p for p in presets if p not in doc_preset_ids]
    extra = [p for p in doc_preset_ids if p not in presets]
    if missing:
        problems.append(f"§4 缺这些 presetId：{missing}")
    if extra:
        problems.append(f"§4 点名了代码里不存在的 presetId：{extra}")
    if doc_preset_ids and doc_preset_ids != presets:
        # 顺序等价于下标，按下标取用的地方会跟着错位
        first_diff = next(
            (i for i, (a, b) in enumerate(zip(doc_preset_ids, presets)) if a != b), None
        )
        problems.append(f"§4 的顺序与 PRESETS 不一致（第一个分歧在第 {first_diff} 行）")
    if doc_col4_nums and doc_col4_nums != list(range(len(doc_col4_nums))):
        problems.append(f"§4 的 # 列不是从 0 开始的连续序号：{doc_col4_nums}")

    # 文件头那句「PRESETS N 条、WidgetShape M 个取值」
    head = re.search(r"`PRESETS` (\d+) 条、`WidgetShape` (\d+) 个取值", doc)
    if head:
        if int(head.group(1)) != len(presets):
            problems.append(
                f"文件头声称 PRESETS {head.group(1)} 条，实际 {len(presets)} 条"
            )
        if int(head.group(2)) != len(shapes):
            problems.append(
                f"文件头声称 WidgetShape {head.group(2)} 个取值，实际 {len(shapes)} 个"
            )
    else:
        problems.append("文件头找不到「PRESETS N 条、WidgetShape M 个取值」这句核对声明")

    # §1 的「现有 N 个组件风格」
    s1 = re.search(r"现有 (\d+) 个组件风格", doc)
    if s1 and int(s1.group(1)) != len(presets):
        problems.append(f"§1 声称现有 {s1.group(1)} 个组件风格，实际 {len(presets)} 条")

    # ── §5：形状清单 ────────────────────────────────────────────────────
    sec5 = section(doc, "## 5. ")
    doc_shapes = re.findall(r"^\|\s*`([A-Z][A-Z_0-9]*)`", sec5, re.M)
    claimed5 = re.search(r"(\d+) 个取值", sec5)
    if claimed5 and int(claimed5.group(1)) != len(shapes):
        problems.append(
            f"§5 声称 {claimed5.group(1)} 个取值，代码 WidgetShape 实际 {len(shapes)} 个"
        )
    missing5 = [s for s in shapes if s not in doc_shapes]
    extra5 = [s for s in doc_shapes if s not in shapes]
    if missing5:
        problems.append(f"§5 缺这些形状：{missing5}")
    if extra5:
        problems.append(f"§5 点名了代码里不存在的形状：{extra5}")

    # ── §7 的三张名单必须覆盖 §7.3 的形状 ───────────────────────────────
    # ShapeCornerAdjustTest 已经用 Kotlin 钉住「§7.3 ⊂ 步进器禁用名单」，
    # 这里只核对文档自己的三张名单没有点到不存在的形状。
    for sec_title in ("### 7.1 ", "### 7.2 ", "### 7.3 "):
        try:
            sec = section(doc, sec_title)
        except ValueError:
            problems.append(f"文档缺少小节 {sec_title.strip()}")
            continue
        named = re.findall(r"`([A-Z][A-Z_0-9]+)`", sec)
        unknown = sorted({n for n in named if n not in shapes and n not in constants})
        if unknown:
            problems.append(f"{sec_title.strip()} 点名了不存在的形状：{unknown}")

    # 家族数
    m = re.search(r"`ShapeFamily` (\d+) 个家族", doc)
    if m and int(m.group(1)) != families:
        problems.append(f"文件头声称 ShapeFamily {m.group(1)} 个家族，实际 {families} 个")

    if verbose:
        print(f"PRESETS      {len(presets)} 条")
        print(f"WidgetShape  {len(shapes)} 个：{', '.join(shapes)}")
        print(f"ShapeFamily  {families} 个")
        print(f"§4 表格      {len(doc_preset_ids)} 行")
        print(f"§5 表格      {len(doc_shapes)} 行")

    if problems:
        print("✗ 文档与代码不一致：", file=sys.stderr)
        for p in problems:
            print(f"  - {p}", file=sys.stderr)
        print(
            "\n修法：按代码反查文档重生成清单，不要手抄；改完更新文件头的核对日期。",
            file=sys.stderr,
        )
        return 1

    print(
        f"✓ 文档与代码一致：PRESETS {len(presets)} 条 / "
        f"WidgetShape {len(shapes)} 个 / ShapeFamily {families} 个"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
