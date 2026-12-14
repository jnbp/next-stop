#!/usr/bin/env python3
"""
rv175: the framed store pictures of Next Stop, from the raw pictures of the store run
(tools/store-shots.command, docs/store-shots.md) and tools/store_frames.json.

    python3 tools/store_frames.py [--locales de-DE,en-US] [--only KEY,...]

Reads   fastlane/metadata/android/<locale>/images/phoneScreenshots-raw/<theme>-NN-key.png
Writes  fastlane/metadata/android/<locale>/images/phoneScreenshots/N_key.png   (the eight of Play)
        docs/screenshots/<locale>/NN_key.png                                    (all, 720 x 1280, for the website and README)
        fastlane/metadata/android/<locale>/images/wearScreenshots/N_key.png     (the watch, unframed: Play wants the bare 1:1 screen)
Needs Pillow. 1080 x 1920 (9:16, within Play's 2:1). The font is the app's (Google Sans Flex).
A picture whose raw screenshot is missing is left out and named.
"""
import argparse, json, os, shutil, sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FONTS = os.path.join(ROOT, "app", "src", "main", "res", "font")
W, H = 1080, 1920
BLUE = (33, 82, 216)
INK = (20, 26, 40)
LIGHT = (238, 241, 247)
NIGHT = (10, 16, 36)
BRAND_TOP = (46, 98, 236)
BRAND_BOTTOM = (20, 50, 170)
LIME = (200, 238, 96)
GREY = (84, 94, 112)


def font(weight, size):
    return ImageFont.truetype(os.path.join(FONTS, f"google_sans_flex_{weight}.ttf"), size)


def rounded(im, r):
    mask = Image.new("L", im.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, im.width - 1, im.height - 1], r, fill=255)
    out = Image.new("RGBA", im.size, (0, 0, 0, 0))
    out.paste(im, (0, 0), mask)
    return out


def device(shot, width, r=60, bezel=16):
    h = round(shot.height * width / shot.width)
    screen = rounded(shot.resize((width, h), Image.LANCZOS), r)
    dev = Image.new("RGBA", (width + 2 * bezel, h + 2 * bezel), (0, 0, 0, 0))
    ImageDraw.Draw(dev).rounded_rectangle([0, 0, dev.width - 1, dev.height - 1], r + bezel, fill=(10, 14, 26, 255))
    dev.paste(screen, (bezel, bezel), screen)
    return dev


def place(canvas, img, x, y, angle=0, shadow=0.45):
    if angle:
        img = img.rotate(angle, resample=Image.BICUBIC, expand=True)
    alpha = img.split()[3]
    small = alpha.resize((max(1, img.width // 4), max(1, img.height // 4)))
    soft = small.point(lambda v: int(v * shadow)).filter(ImageFilter.GaussianBlur(10)).resize(img.size)
    canvas.paste(Image.new("RGB", img.size, (0, 0, 0)), (x + 10, y + 40), soft)
    canvas.paste(img, (x, y), img)


def glow(canvas, cx, cy, r, colour, strength=200):
    mask = Image.new("L", (W // 4, H // 4), 0)
    ImageDraw.Draw(mask).ellipse([(cx - r) // 4, (cy - r) // 4, (cx + r) // 4, (cy + r) // 4], fill=strength)
    mask = mask.filter(ImageFilter.GaussianBlur(r / 8)).resize((W, H))
    canvas.paste(Image.new("RGB", (W, H), colour), (0, 0), mask)


def fit(text, weight, size, width):
    """The largest size up to [size] at which every line of [text] fits [width]."""
    while size > 40:
        f = font(weight, size)
        if all(f.getlength(line) <= width for line in text.split("\n")):
            return f
        size -= 4
    return font(weight, size)


def wrap(text, f, width):
    """[text] broken into lines that fit [width] in font [f]."""
    out, cur = [], ""
    for word in text.split():
        test = (cur + " " + word).strip()
        if f.getlength(test) <= width or not cur:
            cur = test
        else:
            out.append(cur)
            cur = word
    if cur:
        out.append(cur)
    return "\n".join(out)


def brand_blue():
    """The blue of the app icon and the feature graphic, a little lighter at the top left."""
    g = Image.new("RGB", (W // 8, H // 8))
    px = g.load()
    for y in range(H // 8):
        for x in range(W // 8):
            t = min(1.0, x / (W // 8) * 0.3 + y / (H // 8) * 0.7)
            px[x, y] = tuple(round(BRAND_TOP[i] + (BRAND_BOTTOM[i] - BRAND_TOP[i]) * t) for i in range(3))
    return g.resize((W, H), Image.BILINEAR)


def route(canvas, stop, stops, dark):
    """The story line at the top: a transit line with one stop per picture of Play, this one marked."""
    if not stop:
        return
    d = ImageDraw.Draw(canvas)
    x0, x1, y = 74, W - 74, 66
    line = (255, 255, 255) if dark else BLUE
    faint = (120, 150, 235) if dark else (190, 202, 230)
    xs = [x0 + (x1 - x0) * i / (stops - 1) for i in range(stops)]
    d.line([(x0, y), (xs[stop - 1], y)], fill=LIME if dark else BLUE, width=8)
    d.line([(xs[stop - 1], y), (x1, y)], fill=faint, width=8)
    for i, x in enumerate(xs, start=1):
        if i == stop:
            d.ellipse([x - 20, y - 20, x + 20, y + 20], fill="white", outline=LIME if dark else BLUE, width=9)
        else:
            r = 9
            d.ellipse([x - r, y - r, x + r, y + r], fill=(LIME if dark else BLUE) if i < stop else faint)


def style_f(shot, headline, line, stop=0, stops=8):
    c = Image.new("RGB", (W, H), LIGHT)
    route(c, stop, stops, dark=False)
    d = ImageDraw.Draw(c)
    f = fit(headline, 800, 150, W - 140)
    lines = headline.split("\n")
    y = 150
    step = round(f.size * 1.08)
    for i, text in enumerate(lines):
        d.text((70, y), text, font=f, fill=BLUE if i == len(lines) - 1 else INK)
        y += step
    y += 24
    sub = font(400, 40)
    text = wrap(line, sub, W - 160)
    d.multiline_text((74, y), text, font=sub, fill=GREY, spacing=12)
    y += (text.count("\n") + 1) * 52
    place(c, device(shot, 760), 250, max(y + 70, 700), angle=-8)
    return c


def style_h(shot, headline, line, behind, close_up, stop=0, stops=8):
    c = brand_blue()
    glow(c, 540, 1200, 560, (110, 160, 255), 150)
    if behind:
        layer = Image.new("RGBA", (W, H), (0, 0, 0, 0))
        big = fit(behind, 800, 620, W + 200)
        ImageDraw.Draw(layer).text((W + 40, 560), behind, font=big, fill=(255, 255, 255, 22), anchor="ra")
        c.paste(layer, (0, 0), layer)
    route(c, stop, stops, dark=True)
    d = ImageDraw.Draw(c)
    f = fit(headline, 800, 120, W - 120)
    d.multiline_text((W / 2, 160), headline, font=f, fill="white", anchor="ma", align="center", spacing=round(f.size * 0.1))
    top = 160 + round(f.size * 2.2) + 40
    sub = font(400, 40)
    text = wrap(line, sub, W - 180)
    d.multiline_text((W / 2, top), text, font=sub, fill=(214, 226, 255), anchor="ma", align="center", spacing=12)
    place(c, device(shot, 660), 190, top + 60 + (text.count("\n") + 1) * 52)
    if close_up:
        x0, y0, x1, y1 = close_up
        crop = shot.crop((round(x0 * shot.width), round(y0 * shot.height), round(x1 * shot.width), round(y1 * shot.height)))
        scale = (W - 120) / crop.width
        crop = rounded(crop.resize((round(crop.width * scale), round(crop.height * scale)), Image.LANCZOS), 36)
        place(c, crop, 60, H - crop.height - 140, angle=-2)
    return c


def style_w(shot, watch, headline, line, stop=0, stops=8):
    """The watch in front of the phone, on the brand blue."""
    c = brand_blue()
    glow(c, 640, 1250, 480, (110, 160, 255), 150)
    route(c, stop, stops, dark=True)
    d = ImageDraw.Draw(c)
    f = fit(headline, 800, 120, W - 120)
    d.multiline_text((W / 2, 160), headline, font=f, fill="white", anchor="ma", align="center", spacing=round(f.size * 0.1))
    top = 160 + round(f.size * 2.2) + 40
    sub = font(400, 40)
    text = wrap(line, sub, W - 180)
    d.multiline_text((W / 2, top), text, font=sub, fill=(214, 226, 255), anchor="ma", align="center", spacing=12)
    place(c, device(shot, 560), 60, top + 220, angle=-6)
    size = 600
    face = watch.convert("RGB").resize((size, size), Image.LANCZOS)
    mask = Image.new("L", (size, size), 0)
    ImageDraw.Draw(mask).ellipse([0, 0, size - 1, size - 1], fill=255)
    bezel = 34
    body = Image.new("RGBA", (size + 2 * bezel, size + 2 * bezel), (0, 0, 0, 0))
    bd = ImageDraw.Draw(body)
    bd.ellipse([0, 0, body.width - 1, body.height - 1], fill=(28, 32, 44, 255))
    bd.ellipse([8, 8, body.width - 9, body.height - 9], fill=(10, 12, 18, 255))
    body.paste(face, (bezel, bezel), mask)
    place(c, body, W - body.width - 30, top + 560)
    return c


def small(im):
    """The copy for the website and the README: 720 x 1280, 256 colours, well under 500 KB."""
    return im.convert("RGB").resize((720, 1280), Image.LANCZOS).quantize(
        256, method=Image.Quantize.MEDIANCUT, dither=Image.Dither.FLOYDSTEINBERG)


def raw_path(locale, theme, key):
    return os.path.join(ROOT, "fastlane", "metadata", "android", locale, "images", "phoneScreenshots-raw", f"{theme}-{key}.png")


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    p.add_argument("--locales", default="de-DE,en-US")
    p.add_argument("--only", default="")
    args = p.parse_args(argv)
    conf = json.load(open(os.path.join(ROOT, "tools", "store_frames.json"), encoding="utf-8"))
    only = {k for k in args.only.split(",") if k}
    missing = []
    for locale in args.locales.split(","):
        images = os.path.join(ROOT, "fastlane", "metadata", "android", locale, "images")
        play_dir = os.path.join(images, "phoneScreenshots")
        all_dir = os.path.join(ROOT, "docs", "screenshots", locale)
        if not only:
            for folder in (play_dir, all_dir):
                shutil.rmtree(folder, ignore_errors=True)
        os.makedirs(play_dir, exist_ok=True)
        os.makedirs(all_dir, exist_ok=True)
        play_n = 0
        for n, pic in enumerate(conf["pictures"], start=1):
            key = pic["key"]
            if only and key not in only:
                continue
            path = raw_path(locale, pic["theme"], key)
            if not os.path.isfile(path):
                # The other look rather than no picture (a pass that did not finish).
                other = raw_path(locale, "light" if pic["theme"] == "dark" else "dark", key)
                if os.path.isfile(other):
                    path = other
            if not os.path.isfile(path):
                missing.append(f"{locale} {pic['theme']}-{key}")
                continue
            shot = Image.open(path).convert("RGB")
            headline, line = pic[locale]
            stop = play_n + 1 if pic.get("play") else 0
            if pic["style"] == "F":
                out = style_f(shot, headline, line, stop)
            elif pic["style"] == "W":
                wpath = os.path.join(images, "wearScreenshots-raw", pic["watch"])
                if not os.path.isfile(wpath):
                    missing.append(f"{locale} {pic['watch']}")
                    continue
                out = style_w(shot, Image.open(wpath), headline, line, stop)
            else:
                out = style_h(shot, headline, line, pic.get("behind"), pic.get("closeUp"), stop)
            name = "watch" if pic["style"] == "W" else key.split("-", 1)[1].replace("-", "_")
            small(out).save(os.path.join(all_dir, f"{n:02d}_{name}.png"), optimize=True)
            if pic.get("play"):
                play_n += 1
                out.save(os.path.join(play_dir, f"{play_n}_{name}.png"))
        wear_raw = os.path.join(images, "wearScreenshots-raw")
        if os.path.isdir(wear_raw) and not only:
            wear_dir = os.path.join(images, "wearScreenshots")
            shutil.rmtree(wear_dir, ignore_errors=True)
            os.makedirs(wear_dir)
            for i, name in enumerate(sorted(f for f in os.listdir(wear_raw) if f.endswith(".png"))[:8], start=1):
                shutil.copy(os.path.join(wear_raw, name), os.path.join(wear_dir, f"{i}_{name.split('-', 2)[-1]}"))
        print(locale, "done")
    if missing:
        print("missing raw pictures (left out):", ", ".join(missing))
    return 0


if __name__ == "__main__":
    sys.exit(main())
