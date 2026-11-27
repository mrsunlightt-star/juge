# -*- coding: utf-8 -*-
"""把真机界面截图嵌进用户手册 Markdown。

用法：
    python3 prep_manual_images.py            # 规范化全部截图到 manual-images/
    python3 prep_manual_images.py --check    # 只检查尺寸与体积

为什么必须做这件事
------------------
2026-11-25 的软著补正通知书判定「文档鉴别材料存在雷同」。
根因很具体：原手册 19 页**一张图都没有**（`fitz` 逐页计数为 0），
全是「第一步点这里、第二步点那里」的通用说明文字——
这类文字换个软件名几乎能原封不动复用，撞库概率极高。

而带**本软件真实界面截图**的手册，辨识度是完全不同的量级：
审查比对看的是「你能不能证明这是这个具体软件」，
一张真实的个性定制页胜过十页通用操作描述。

因此本次重做的手册以截图为主体，文字围绕截图展开。
"""

import io
import os
import sys

from PIL import Image

SRC_DIRS = [
    'manual-src-shots',
    '../tmp/manual-shots',
]
OUT_DIR = 'manual-images'

# 目标宽度（pt 级排版的 2 倍，保证 300dpi 附近仍清晰）
TARGET_W = 900
MAX_BYTES = 5 * 1024 * 1024  # 中国版权保护中心单张材料上传上限 5MB


def find(name):
    for d in SRC_DIRS:
        p = os.path.join(d, name)
        if os.path.exists(p):
            return p
    return None


def normalize(src, dst, target_w=TARGET_W):
    im = Image.open(src)
    if im.mode in ('RGBA', 'LA', 'P'):
        im = im.convert('RGB')
    elif im.mode != 'RGB':
        im = im.convert('RGB')
    w, h = im.size
    if w > target_w:
        nh = int(round(h * target_w / float(w)))
        im = im.resize((target_w, nh), Image.LANCZOS)
    im.save(dst, 'JPEG', quality=88, optimize=True)
    return os.path.getsize(dst), im.size


def main():
    check_only = '--check' in sys.argv
    os.makedirs(OUT_DIR, exist_ok=True)

    # 手册中引用的截图清单：源文件名 -> 输出文件
    PLAN = [
        ('01-主界面.png', 'fig-01-main.jpg'),
        ('02-个性定制.png', 'fig-02-custom.jpg'),
        ('03-PRO弹窗.png', 'fig-03-pro.jpg'),
        ('04-录入新句.png', 'fig-04-add.jpg'),
        ('fig-05-text.png', 'fig-05-text.jpg'),
        ('fig-06-shape.png', 'fig-06-shape.jpg'),
    ]

    ok = True
    for src_name, out_name in PLAN:
        src = find(src_name)
        if src is None:
            print('缺失：%s（手册引用但未找到）' % src_name)
            ok = False
            continue
        if check_only:
            im = Image.open(src)
            print('%-28s %s %s' % (src_name, im.size, im.mode))
            continue
        out = os.path.join(OUT_DIR, out_name)
        size, dim = normalize(src, out)
        flag = '' if size <= MAX_BYTES else '  ← 超过 5MB'
        print('%-28s -> %-22s %s %d bytes%s' % (src_name, out_name, dim, size, flag))
        if size > MAX_BYTES:
            ok = False

    return 0 if ok else 1


if __name__ == '__main__':
    sys.exit(main())
