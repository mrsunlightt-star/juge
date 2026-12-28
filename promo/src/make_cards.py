#!/usr/bin/env python3
"""Compose promotional style cards from the project's real style artwork."""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont, ImageFilter, ImageColor

ROOT = Path(__file__).resolve().parents[2]
STYLES = ROOT / "juge-website/assets/styles"
FONTS = ROOT / "app/src/main/assets/fonts"
OUT = ROOT / "promo/assets"
OUT.mkdir(parents=True, exist_ok=True)

W, H = 1200, 900
RAD = 54

F_WENKAI_M = FONTS / "LXGWWenKai-Medium.ttf"
F_WENKAI = FONTS / "LXGWWenKai-Regular.ttf"
F_SERIF_B = FONTS / "SourceHanSerifCN-Bold.otf"
F_SERIF = FONTS / "SourceHanSerifCN-Regular.otf"
F_SANS = FONTS / "SourceHanSansCN-Regular.otf"
F_MASHAN = FONTS / "MaShanZheng-Regular.ttf"
F_ZHIMANG = FONTS / "ZhiMangXing-Regular.ttf"


def font(path, size):
    return ImageFont.truetype(str(path), size)


def rounded_mask(size, radius):
    m = Image.new("L", size, 0)
    ImageDraw.Draw(m).rounded_rectangle((0, 0, size[0] - 1, size[1] - 1), radius=radius, fill=255)
    return m


def dot_pattern(size, base, dot, step=30, radius=2):
    im = Image.new("RGBA", size, base)
    d = ImageDraw.Draw(im)
    for y in range(step // 2, size[1], step):
        for x in range((step // 2) if ((y // step) % 2 == 0) else step, size[0], step * 2 if False else step):
            # sparse staggered dots
            if ((x // step) + (y // step)) % 2 == 0:
                d.ellipse((x - radius, y - radius, x + radius, y + radius), fill=dot)
    return im


def centered_text(draw, cx, cy, lines, fnt, fill, spacing=1.22, stroke_width=0, stroke_fill=None, align="center"):
    # lines: list[str]; vertically center the block around (cx, cy)
    heights = []
    for line in lines:
        box = draw.textbbox((0, 0), line, font=fnt, stroke_width=stroke_width)
        heights.append(box[3] - box[1])
    line_h = fnt.size * spacing
    total = line_h * len(lines)
    top = cy - total / 2
    for i, line in enumerate(lines):
        box = draw.textbbox((0, 0), line, font=fnt, stroke_width=stroke_width)
        w = box[2] - box[0]
        if align == "center":
            x = cx - w / 2 - box[0]
        elif align == "left":
            x = cx - box[0]
        else:
            x = cx - w - box[0]
        y = top + i * line_h + (line_h - (box[3] - box[1])) / 2 - box[1]
        draw.text((x, y), line, font=fnt, fill=fill, stroke_width=stroke_width, stroke_fill=stroke_fill)


def paste_rgba(canvas, path, box=None, radius=0):
    im = Image.open(path).convert("RGBA")
    if box is not None:
        im = im.resize(box, Image.Resampling.LANCZOS)
    if radius:
        m = rounded_mask(im.size, radius)
        alpha = im.getchannel("A")
        # multiply masks
        from PIL import ImageChops
        im.putalpha(ImageChops.multiply(alpha, m))
    canvas.alpha_composite(im, ((W - im.width) // 2, 0) if False else (0, 0))
    return im


def base_card(bg, subtle=False):
    rgb = ImageColor.getrgb(bg)
    card = Image.new("RGBA", (W, H), rgb + (255,))
    if subtle:
        # faint warm paper dots
        pat = dot_pattern((W, H), (0, 0, 0, 0), (120, 95, 65, 13), step=34, radius=2)
        card.alpha_composite(pat)
    return card


def finish(card, name, out_dir=OUT):
    # outer border + clip to rounded card
    mask = rounded_mask((W, H), RAD)
    out = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    out.paste(card, (0, 0), mask)
    d = ImageDraw.Draw(out)
    d.rounded_rectangle((2, 2, W - 3, H - 3), radius=RAD, outline=(74, 59, 46, 26), width=3)
    out.save(out_dir / f"{name}.png")
    print("wrote", out_dir / f"{name}.png")


def image_layer(card, filename, width=None, x=None, y=None, radius=0):
    im = Image.open(STYLES / filename).convert("RGBA")
    if width is not None:
        h = round(im.height * width / im.width)
        im = im.resize((width, h), Image.Resampling.LANCZOS)
    if radius:
        from PIL import ImageChops
        m = rounded_mask(im.size, radius)
        im.putalpha(ImageChops.multiply(im.getchannel("A"), m))
    x = (W - im.width) // 2 if x is None else x
    y = 0 if y is None else y
    card.alpha_composite(im, (x, y))
    return im


def cat():
    c = base_card("#FCEFF2", subtle=True)
    image_layer(c, "big_eye_cat.webp", width=1200, y=135)
    d = ImageDraw.Draw(c)
    centered_text(d, 410, 390, ["今天也要", "开开心心"], font(F_WENKAI_M, 72), "#6A403A", spacing=1.28)
    centered_text(d, 405, 530, ["—— 给今天的自己"], font(F_WENKAI, 30), "#9A6A62")
    finish(c, "style_cat")


def rural_dog():
    c = base_card("#FFF6D8", subtle=True)
    image_layer(c, "chinese_rural_dog.webp", width=1200, y=140)
    d = ImageDraw.Draw(c)
    centered_text(d, 590, 392, ["今天也要", "摇摇尾巴"], font(F_WENKAI_M, 74), "#70512F", spacing=1.25)
    centered_text(d, 585, 532, ["—— 给认真生活的你"], font(F_WENKAI, 30), "#A17F52")
    finish(c, "style_dog")


def panda():
    c = base_card("#EEF6E7", subtle=True)
    image_layer(c, "panda_baby.webp", width=1200, y=150)
    d = ImageDraw.Draw(c)
    centered_text(d, 545, 400, ["慢慢来，", "也很好"], font(F_WENKAI_M, 76), "#385447", spacing=1.26)
    centered_text(d, 545, 540, ["—— 不必赶路"], font(F_WENKAI, 30), "#6B8577")
    finish(c, "style_panda")


def speed():
    c = base_card("#171B22")
    image_layer(c, "speed.webp", width=1200, y=190)
    d = ImageDraw.Draw(c)
    centered_text(d, 590, 475, ["一路向前", "别停"], font(F_WENKAI_M, 78), "#20242C", spacing=1.24)
    finish(c, "style_speed")


def blackboard():
    c = base_card("#F1E8D6", subtle=True)
    im = Image.open(STYLES / "classroom_blackboard.webp").convert("RGBA")
    width = 1140
    h = round(im.height * width / im.width)
    im = im.resize((width, h), Image.Resampling.LANCZOS)
    # soft shadow
    c.alpha_composite(im, (30, 170))
    d = ImageDraw.Draw(c)
    centered_text(d, 600, 424, ["好好学习", "天天向上"], font(F_WENKAI_M, 76), "#F3F0E6", spacing=1.3)
    centered_text(d, 600, 604, ["—— 致每一个向上的日子"], font(F_WENKAI, 30), "#DED9CC")
    finish(c, "style_blackboard")


def _precomposed(filename, bg, name, caption=None):
    c = base_card(bg, subtle=True)
    image_layer(c, filename, width=1200, y=75)
    if caption:
        d = ImageDraw.Draw(c)
        centered_text(d, 600, 842, [caption], font(F_WENKAI_M, 34), "#6E5C49")
    finish(c, name)


def feather():
    c = base_card("#FFFDF6", subtle=True)
    image_layer(c, "feather_letter.webp", width=1200, y=66)
    d = ImageDraw.Draw(c)
    # calligraphic letter
    centered_text(d, 465, 415, ["见字如晤", "展信舒颜"], font(F_MASHAN, 98), "#3B3329", spacing=1.22)
    centered_text(d, 462, 588, ["—— 写给久未谋面的你"], font(F_WENKAI, 30), "#8A7B68")
    finish(c, "style_feather")


def spring_dog():
    c = base_card("#FFFBF4", subtle=True)
    image_layer(c, "spring_dog.webp", width=1200, y=140)
    d = ImageDraw.Draw(c)
    centered_text(d, 565, 390, ["慢慢来，", "会好的"], font(F_WENKAI_M, 76), "#58624A", spacing=1.26)
    centered_text(d, 565, 535, ["—— 春天会来"], font(F_WENKAI, 30), "#8C957C")
    finish(c, "style_springdog")


def main():
    cat(); rural_dog(); panda(); speed(); blackboard(); feather(); spring_dog()
    _precomposed("deepsea_card.webp", "#E9E5F4", "style_deepsea", "深海鲸歌")
    _precomposed("winter_card.webp", "#F3EAE1", "style_winter", "雪落宫墙")
    _precomposed("lotus_card.webp", "#ECF3E7", "style_lotus", "夏日荷花")


if __name__ == "__main__":
    main()
