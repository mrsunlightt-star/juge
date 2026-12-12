# -*- coding: utf-8 -*-
"""生成《文档鉴别材料（用户手册）》PDF。

规则（依据中国版权保护中心《计算机软件著作权登记指南》）：
  - 一般交存：任一种文档前、后各连续 30 页；整份文档不足 60 页的，提交整份文档；
  - 文档每页不少于 30 行；
  - 页眉标注软件名称与版本号，右上角标注页码，从目录开始由第 1 页起编。

用法：python3 gen_manual_pdf.py
"""

import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import reg_info  # noqa: E402
from reportlab.pdfgen import canvas as rl_canvas  # noqa: E402

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
MANUAL_MD = os.path.join(SCRIPT_DIR, "用户手册.md")
OUT_PDF = os.path.join(SCRIPT_DIR, "文档鉴别材料（用户手册）.pdf")

BODY_SIZE = 10.5
LINES_PER_PAGE = reg_info.DOC_LINES_PER_PAGE   # 40
LEADING = reg_info.DOC_LEADING                 # 16pt

CJK = "Songti"
CJK_B = "Songti-Bold"
LATIN = "Times-Roman"
LATIN_B = "Times-Bold"
MAX_W = reg_info.TEXT_W - 2.0


class Row:
    """一「行」版面上的内容：正文行、标题行、空行或图片块。

    图片块用 [img_lines] 声明它占几行版面高度。这样分页仍以「行」为单位，
    「每页不少于 30 行」这条硬规定才能与插图并存——见 [slots]。
    """

    __slots__ = ("text", "font", "latin", "size", "indent", "blank", "key", "toc_page",
                 "image", "img_lines", "caption", "img_w", "side_texts", "img_h",
                 "side_text_w", "para")

    def __init__(self, text="", font=CJK, latin=LATIN, size=BODY_SIZE, indent=0.0,
                 blank=False, key=None, toc_page=None,
                 image=None, img_lines=1, caption="", img_w=None, side_texts=None,
                 img_h=None, side_text_w=240.0, para=None):
        self.text = text
        self.font = font
        self.latin = latin
        self.size = size
        self.indent = indent
        self.blank = blank
        self.key = key
        self.toc_page = toc_page
        self.image = image
        self.img_lines = img_lines
        self.caption = caption
        self.img_w = img_w
        # side_texts：与图片并排的右侧正文行。
        # 同一段版面高度同时算作图片和正文行——「每页不少于 30 行」因此不被图吃掉。
        self.side_texts = list(side_texts or [])
        self.img_h = img_h if img_h is not None else img_lines * LEADING
        self.side_text_w = side_text_w
        self.para = para

    def slots(self):
        """占用的版面行数：图片高度与并排正文取较大者。"""
        if not self.image:
            return 1
        return max(self.img_lines, len(self.side_texts))

    def text_lines(self):
        """本行贡献的正文行数（并排时按右侧正文条数计）。"""
        if self.image:
            return len(self.side_texts)
        return 0 if (self.blank or not self.text) else 1


def parse_markdown(path):
    """把手册 Markdown 解析成块列表 [(kind, text, level)]。"""
    blocks = []
    with open(path, "r", encoding="utf-8") as f:
        lines = f.read().split("\n")
    for raw in lines:
        line = raw.rstrip().replace("`", "")
        if not line.strip():
            continue
        if line.startswith("# "):
            blocks.append(("h1", line[2:].strip()))
        elif line.startswith("## "):
            blocks.append(("h2", line[3:].strip()))
        elif line.startswith("### "):
            blocks.append(("h3", line[4:].strip()))
        elif line.startswith("- "):
            blocks.append(("bullet", line[2:].strip()))
        else:
            m = re.match(r'^!\[([^\]]*)\]\(([^)]+)\)$', line.strip())
            if m:
                blocks.append(("img", (m.group(1).strip(), m.group(2).strip())))
            else:
                blocks.append(("p", line.strip()))
    return blocks


# 图片版面宽度上限（pt）：略窄于正文，左右各留一点视觉呼吸
IMG_W = reg_info.TEXT_W - 40.0

# 图片占用的版面行数上限。
# 手机整屏截图宽高比约 1:2.24，若按正文宽（443pt）铺满，高度会到 990pt——
# 远超页面可用高度（40 行 × 16pt = 640pt），图片会被页面裁掉，且该页一行正文都放不下。
# 因此限高：图片至多占 26 行（416pt），剩余 14 行留给图注与正文。
MAX_IMG_LINES = 24


SIDE_GAP = 14.0          # 图文之间的间距
SIDE_TEXT_RATIO = 0.52   # 右侧正文栏占正文宽度的比例


def image_rows(caption, path, max_lines=MAX_IMG_LINES):
    """把截图排成「左图右文」并排块。

    为什么并排而不是「先图后文」：
    手机整屏截图宽高比约 1:2.24，要看清界面，图至少要占 26 行（416pt）。
    若让图独占这些行，该页正文只剩 12 行，直接违反
    「文档每页不少于 30 行」——补正材料绝不能踩这条硬规定。

    并排后，图片占左栏、正文占右栏，
    **同一段版面高度既是图也是正文行**：一页仍能排满 40 行正文，
    而图上界面清晰可辨。既不牺牲可读性，也不牺牲合规性。
    """
    from PIL import Image as _Image
    full = path if os.path.isabs(path) else os.path.join(SCRIPT_DIR, path)
    if not os.path.exists(full):
        raise FileNotFoundError("手册引用的截图不存在：" + full)
    with _Image.open(full) as im:
        w, h = im.size

    text_w = (MAX_W - SIDE_GAP) * SIDE_TEXT_RATIO
    img_w = (MAX_W - SIDE_GAP) - text_w
    disp_h = img_w * h / float(w)
    n = max(1, int(disp_h // LEADING) + (1 if disp_h % LEADING else 0))
    if n > max_lines:
        n = max_lines
        disp_h = n * LEADING
        img_w = disp_h * w / float(h)

    cap_lines = []
    if caption:
        cap_lines = reg_info.wrap_line(caption, CJK, LATIN,
                                       reg_info.WidthCache(BODY_SIZE), text_w,
                                       avoid_orphan_punct=True)

    # 右栏正文：图注放在最前，其余行留给调用方按正文填充（见 blocks_to_rows）
    return Row(
        image=full,
        img_lines=n,
        img_w=img_w,
        img_h=disp_h,
        side_texts=cap_lines,
        side_text_w=text_w,
    )


def blocks_to_rows(blocks, wc_body):
    """块 → 版面行。标题前后留空行，列表项带悬挂缩进。"""
    rows = []
    para_id = 0
    for kind, text in blocks:
        if kind == "h1":
            continue  # 文档标题单独渲染
        if kind == "img":
            caption, path = text
            pending_img = image_rows(caption, path)
            rows.append(pending_img)
            continue
        if kind == "h2":
            rows.append(Row(blank=True))
            rows.append(Row(text, font=CJK_B, latin=LATIN_B, size=12.0, key=text))
            rows.append(Row(blank=True))
        elif kind == "h3":
            rows.append(Row(blank=True))
            rows.append(Row(text, font=CJK_B, latin=LATIN_B, size=10.5, indent=0.0, key=text))
        elif kind == "bullet":
            wrapped = reg_info.wrap_line(text, CJK, LATIN, wc_body, MAX_W - 21.0,
                                         avoid_orphan_punct=True)
            pid = para_id
            para_id += 1
            for i, seg in enumerate(wrapped):
                rows.append(Row(("· " + seg) if i == 0 else seg,
                                indent=21.0 if i == 0 else 21.0, para=pid))
        else:
            wrapped = reg_info.wrap_line(text, CJK, LATIN, wc_body, MAX_W,
                                         avoid_orphan_punct=True)
            pid = para_id
            para_id += 1
            for seg in wrapped:
                rows.append(Row(seg, para=pid))
    # 把图片块后面的正文行填进右栏空位。
    # 目的：让并排块里「图旁边有字」，而不是左边一张图、右边几行图注后留白。
    for i, r in enumerate(rows):
        if r is None or not r.image:
            continue
        need = r.img_lines - len(r.side_texts)
        if need <= 0:
            continue
        # 从后面「普通正文行」里搬 need 行过来。
        # 注意按**折行后的行数**累计：一个段落可能折成多行，
        # 若整段塞进来会超过 need，把图片块撑高到整页，反而排不进当前页。
        taken_lines = 0
        j = i + 1
        while j < len(rows) and taken_lines < need:
            nxt = rows[j]
            if nxt is None:
                j += 1
                continue
            if (not nxt.image) and (not nxt.blank) and nxt.text and nxt.key is None:
                # 同一段落的折行共享 para；整段能放下才搬，避免把一句话
                # 拆成「右栏半句 + 图下半句」。
                pid = nxt.para
                group = []
                k = j
                while k < len(rows):
                    cand = rows[k]
                    if (cand is not None and not cand.image and not cand.blank
                            and cand.text and cand.key is None and cand.para == pid):
                        group.append(k)
                        k += 1
                    else:
                        break
                segs_all = []
                for k in group:
                    segs_all.extend(
                        reg_info.wrap_line(rows[k].text, CJK, LATIN,
                                           reg_info.WidthCache(BODY_SIZE),
                                           r.side_text_w,
                                           avoid_orphan_punct=True))
                if taken_lines + len(segs_all) > need:
                    break
                r.side_texts.extend(segs_all)
                taken_lines += len(segs_all)
                for k in group:
                    rows[k] = None
                j = k
            elif nxt.blank and taken_lines == 0:
                # 允许跳过紧跟的空行，避免右侧出现空档
                rows[j] = None
                j += 1
            else:
                break

    # 去掉连续空行与开头的空行
    cleaned = []
    for r in rows:
        if r is None:
            continue
        if r.blank and (not cleaned or cleaned[-1].blank):
            continue
        cleaned.append(r)
    while cleaned and cleaned[-1].blank:
        cleaned.pop()
    return cleaned


def toc_rows(entries, wc_toc):
    """目录行：[级别, 标题, 页码]。"""
    rows = [Row(blank=True), Row("目录", font=CJK_B, latin=LATIN_B, size=12.0), Row(blank=True)]
    for level, title, page in entries:
        indent = 0.0 if level == 2 else 21.0
        left = title
        page_s = str(page) if page else ""
        rows.append(Row(left, indent=indent, toc_page=page_s))
    return rows


def draw_toc_row(c, y, row, fonts, wc):
    """目录行：左侧标题 + 点线 + 右侧页码。"""
    x = reg_info.MARGIN_L + row.indent
    end = reg_info.draw_mixed(c, x, y, row.text, CJK, LATIN, wc)
    if row.toc_page:
        from reportlab.pdfbase import pdfmetrics
        pw = pdfmetrics.stringWidth(row.toc_page, CJK, BODY_SIZE)
        right = reg_info.PAGE_W - reg_info.MARGIN_R
        dot_w = pdfmetrics.stringWidth("·", CJK, BODY_SIZE)
        gap = right - pw - end - dot_w
        if gap > 0:
            n = int(gap // dot_w)
            c.setFont(CJK, BODY_SIZE)
            c.drawString(end + dot_w, y, "·" * n)
        c.setFont(CJK, BODY_SIZE)
        c.drawString(right - pw, y, row.toc_page)


def paginate_linear(rows, per_page):
    """按行分页；标题行不落在页末（与后续内容保持同页）。

    图片块按其 [Row.slots] 占多行高度，因此这里按「累计占用行数」分页，
    而不是按元素个数。
    """
    pages = []
    cur = []
    used = 0
    for i, row in enumerate(rows):
        slots = row.slots()
        if used + slots > per_page and cur:
            # 若本页最后一行是标题，则把它挪到下一页
            if cur[-1].key is not None and i > 0:
                moved = cur.pop()
                pages.append(cur)
                cur = [moved, row]
                used = moved.slots() + slots
            else:
                pages.append(cur)
                cur = [row]
                used = slots
            continue
        cur.append(row)
        used += slots
        if used >= per_page and i + 1 < len(rows):
            if row.key is not None:
                moved = cur.pop()
                pages.append(cur)
                cur = [moved]
                used = moved.slots()
            else:
                pages.append(cur)
                cur = []
                used = 0
    if cur:
        pages.append(cur)
    return pages


def paginate(rows, per_page, min_text_lines=30):
    """在每页不少于 ``min_text_lines`` 行正文的前提下尽量少分页。

    删除或缩短短落时，简单按固定行数分页会把余量全部挤到末页，导致末页不足 30 行。
    这里用后缀动态规划重新分配页边界；无可行解时退回原来的线性分页。
    """
    total = len(rows)
    text_prefix = [0] * (total + 1)
    slot_prefix = [0] * (total + 1)
    for i, row in enumerate(rows):
        text_prefix[i + 1] = text_prefix[i] + row.text_lines()
        slot_prefix[i + 1] = slot_prefix[i] + row.slots()

    best_pages = [None] * (total + 1)
    best_end = [-1] * (total + 1)
    best_pages[total] = 0
    for start in range(total - 1, -1, -1):
        for end in range(total, start, -1):
            if slot_prefix[end] - slot_prefix[start] > per_page:
                continue
            text_lines = text_prefix[end] - text_prefix[start]
            # 「每页不少于 30 行」按**正文行**计（图片与图注不计入，
            # 因为图注是说明文字，图片本身不是行）。末页放宽：
            # 材料最后不足 30 行属正常，硬凑反而会出现大段空白。
            if text_lines < min_text_lines:
                continue
            if end < total and rows[end - 1].key is not None:
                continue
            if best_pages[end] is None:
                continue
            candidate = 1 + best_pages[end]
            if (best_pages[start] is None
                    or candidate < best_pages[start]
                    or (candidate == best_pages[start] and end > best_end[start])):
                best_pages[start] = candidate
                best_end[start] = end

    if best_pages[0] is None:
        return paginate_linear(rows, per_page)

    pages = []
    start = 0
    while start < total:
        end = best_end[start]
        pages.append(rows[start:end])
        start = end
    return pages


def render(pages, title_text, fonts, wc):
    c = rl_canvas.Canvas(OUT_PDF, pagesize=(reg_info.PAGE_W, reg_info.PAGE_H))
    c.setTitle(f"{reg_info.软件全称} {reg_info.版本号} 用户手册")
    c.setAuthor(reg_info.著作权人)
    total = len(pages)
    for idx, rows in enumerate(pages, start=1):
        reg_info.draw_header(c, idx, total, fonts)
        y = reg_info.DOC_TOP_BASELINE
        for row in rows:
            if row.image:
                # 左图右文：图放左栏，正文逐行写在右栏同一高度区间内
                from reportlab.lib.utils import ImageReader
                img_h = row.img_h
                img_w = row.img_w if row.img_w else IMG_W
                n_lines = max(row.img_lines, len(row.side_texts))
                top = y + BODY_SIZE * 0.72
                c.drawImage(
                    ImageReader(row.image),
                    reg_info.MARGIN_L,
                    top - img_h,
                    width=img_w,
                    height=img_h,
                    preserveAspectRatio=False,
                    mask='auto',
                )
                # 右栏正文：与图片顶端对齐，逐行排
                tx = reg_info.MARGIN_L + img_w + SIDE_GAP
                ty = y
                for seg in row.side_texts:
                    reg_info.draw_mixed(c, tx, ty, seg, CJK, LATIN,
                                        reg_info.WidthCache(BODY_SIZE))
                    ty -= LEADING
                y -= n_lines * LEADING
            elif not row.blank and row.text:
                if row.toc_page is not None:
                    draw_toc_row(c, y, row, fonts, wc)
                else:
                    reg_info.draw_mixed(c, reg_info.MARGIN_L + row.indent, y,
                                        row.text, row.font, row.latin,
                                        reg_info.WidthCache(row.size))
                y -= LEADING
            else:
                y -= LEADING
        c.showPage()
    c.save()
    return total


def main():
    fonts = reg_info.register_fonts()
    wc_body = reg_info.WidthCache(BODY_SIZE)

    blocks = parse_markdown(MANUAL_MD)
    title_text = next((t for k, t in blocks if k == "h1"), "用户手册")
    body_rows = blocks_to_rows(blocks, wc_body)

    headings = [(2 if b[0] == "h2" else 3, b[1]) for b in blocks if b[0] in ("h2", "h3")]

    # 两遍排版：反复用上一轮算出的页码重建目录，直到页码稳定
    entries = [(lv, t, None) for lv, t in headings]
    pages = None
    for _ in range(8):
        toc = toc_rows(entries, None)
        # 第 1 页顶部：文档标题 + 空行，再接目录
        first_page_rows = [Row(title_text, font=CJK_B, latin=LATIN_B, size=15.0), Row(blank=True)]
        all_rows = first_page_rows + toc + body_rows
        pages = paginate(all_rows, LINES_PER_PAGE)

        page_of_key = {}
        for pi, rows in enumerate(pages, start=1):
            for row in rows:
                if row.key and row.key not in page_of_key:
                    page_of_key[row.key] = pi

        new_entries = [(lv, t, page_of_key.get(t)) for lv, t in headings]
        if new_entries == entries:
            break
        entries = new_entries
    else:
        print("警告：目录页码未收敛，请检查内容长度")

    total = render(pages, title_text, fonts, wc_body)

    # 统计：校验每页不少于 30 行
    stats = []
    for i, rows in enumerate(pages, start=1):
        text_lines = sum(r.text_lines() for r in rows)
        stats.append((i, len(rows), text_lines))
    min_lines = min(s[2] for s in stats)
    short = [s for s in stats if s[2] < 30]

    print(f"文档标题：{title_text}")
    print(f"目录条目：{len(entries)} 条（含二级、三级标题）")
    print(f"总页数：{total} 页（最多 {LINES_PER_PAGE} 行/页）")
    print(f"每页正文行数：最少 {min_lines} 行"
          + (f"，不足 30 行的页：{[s[0] for s in short]}" if short else "，全部满足「每页不少于 30 行」"))
    print(f"提交方式：{'整份提交' if total <= 60 else '前 30 页 + 后 30 页'}")
    print(f"输出：{OUT_PDF}")


if __name__ == "__main__":
    main()
