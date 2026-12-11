#!/usr/bin/env python3
"""Draws Watch-Watcher's Google Play listing pictures.

Takes the plain app screens and icon that the `play store screens` and `play store icon` tests draw
(see PUBLISHING.md) and writes, into docs/play-store/:
  icon-512.png            the 512 x 512 app icon
  feature-graphic.png     the 1024 x 500 banner
  phone-1.png ... 6.png   1080 x 1920 phone screenshots with a caption

Needs Pillow. Uses Roboto from Robolectric's font pack in the Gradle cache, the same font the
screens are drawn in.

  python3 tools/play_store_graphics.py [--screens app/build/outputs/store] [--out docs/play-store]
"""
import argparse
import glob
import io
import os
import zipfile

from PIL import Image, ImageDraw, ImageFilter, ImageFont

DEEP = (11, 59, 51)        # launcher background
TEAL = (15, 107, 92)       # dial
GOLD = (242, 213, 155)     # bezel
WHITE = (255, 255, 255)

SCREENS = [
    ("raw-1-collection", "Your whole collection, at a glance"),
    ("raw-2-wanted", "A Wanted list that watches prices for you"),
    ("raw-3-search", "Search 2,000+ watches by name or reference"),
    ("raw-4-watch", "Specs, photos and where to buy"),
    ("raw-5-prices", "Price alerts from reputable shops"),
    ("raw-6-news", "Watch news from top publications"),
]


def roboto():
    jars = glob.glob(os.path.expanduser("~/.gradle/caches/modules-2/files-2.1/org.robolectric/nativeruntime-dist-compat/*/*/*.jar"))
    if not jars:
        raise SystemExit("Robolectric's font pack isn't in the Gradle cache yet: run the store tests first.")
    with zipfile.ZipFile(sorted(jars)[-1]) as z:
        return {w: z.read(f"fonts/Roboto-{w}.ttf") for w in ("Bold", "Medium", "Regular")}


def font(fonts, weight, size):
    return ImageFont.truetype(io.BytesIO(fonts[weight]), size)


def gradient(size, top, bottom, horizontal=False):
    w, h = size
    steps = w if horizontal else h
    line = Image.new("RGB", (steps, 1))
    for i in range(steps):
        t = i / max(1, steps - 1)
        line.putpixel((i, 0), tuple(round(a + (b - a) * t) for a, b in zip(top, bottom)))
    if horizontal:
        return line.resize((w, h))
    return line.resize((h, 1)).rotate(-90, expand=True).resize((w, h))


def wrap(draw, text, fnt, width):
    lines, line = [], ""
    for word in text.split():
        trial = f"{line} {word}".strip()
        if draw.textlength(trial, font=fnt) <= width:
            line = trial
        else:
            lines.append(line)
            line = word
    return lines + [line]


def balanced(draw, text, fnt, width):
    """Wraps into as few lines as fit, with the lines as even as possible (no word left alone)."""
    words = text.split()
    count = len(wrap(draw, text, fnt, width))
    if count != 2:
        return wrap(draw, text, fnt, width)
    best = min(
        range(1, len(words)),
        key=lambda i: max(draw.textlength(" ".join(words[:i]), font=fnt), draw.textlength(" ".join(words[i:]), font=fnt)),
    )
    return [" ".join(words[:best]), " ".join(words[best:])]


def rounded(img, radius):
    mask = Image.new("L", img.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, img.width - 1, img.height - 1), radius, fill=255)
    out = img.convert("RGBA")
    out.putalpha(mask)
    return out


def phone_shot(fonts, screen, caption):
    W, H = 1080, 1920
    canvas = gradient((W, H), DEEP, TEAL).convert("RGBA")
    draw = ImageDraw.Draw(canvas)
    title = font(fonts, "Bold", 66)
    y = 120
    for line in balanced(draw, caption, title, W - 160):
        draw.text((W / 2, y), line, font=title, fill=GOLD, anchor="mt")
        y += 84
    # The phone: the screen in a dark frame, with a soft shadow, filling the rest of the picture.
    top, bottom = 350, H - 70
    screen_h = bottom - top - 2 * 18
    screen_w = round(screen.width * screen_h / screen.height)
    frame = Image.new("RGBA", (screen_w + 36, screen_h + 36), (0, 0, 0, 0))
    ImageDraw.Draw(frame).rounded_rectangle((0, 0, frame.width - 1, frame.height - 1), 64, fill=(18, 22, 21, 255))
    frame.alpha_composite(rounded(screen.resize((screen_w, screen_h), Image.LANCZOS), 48), (18, 18))
    x = (W - frame.width) // 2
    shadow = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    ImageDraw.Draw(shadow).rounded_rectangle((x + 6, top + 24, x + frame.width + 6, top + frame.height + 24), 64, fill=(0, 0, 0, 120))
    canvas.alpha_composite(shadow.filter(ImageFilter.GaussianBlur(28)))
    canvas.alpha_composite(frame, (x, top))
    return canvas.convert("RGB")


def feature_graphic(fonts, watch):
    W, H = 1024, 500
    canvas = gradient((W, H), DEEP, TEAL, horizontal=True).convert("RGBA")
    glow = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    ImageDraw.Draw(glow).ellipse((40, 30, 460, 470), fill=(242, 213, 155, 46))
    canvas.alpha_composite(glow.filter(ImageFilter.GaussianBlur(40)))
    mark = watch.resize((360, 360), Image.LANCZOS)
    canvas.alpha_composite(mark, (70, 70))
    draw = ImageDraw.Draw(canvas)
    draw.text((474, 150), "Watch-Watcher", font=font(fonts, "Bold", 66), fill=WHITE)
    y = 250
    for line in balanced(draw, "Your collection, wanted watches, prices and news in one place", font(fonts, "Medium", 32), 470):
        draw.text((476, y), line, font=font(fonts, "Medium", 32), fill=GOLD)
        y += 46
    return canvas.convert("RGB")


def main():
    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    ap = argparse.ArgumentParser()
    ap.add_argument("--screens", default=os.path.join(root, "app/build/outputs/store"))
    ap.add_argument("--out", default=os.path.join(root, "docs/play-store"))
    args = ap.parse_args()
    os.makedirs(args.out, exist_ok=True)
    fonts = roboto()
    for i, (name, caption) in enumerate(SCREENS, start=1):
        shot = phone_shot(fonts, Image.open(os.path.join(args.screens, name + ".png")).convert("RGB"), caption)
        assert shot.size == (1080, 1920)
        shot.save(os.path.join(args.out, f"phone-{i}.png"), optimize=True)
    Image.open(os.path.join(args.screens, "icon-512.png")).convert("RGB").save(os.path.join(args.out, "icon-512.png"), optimize=True)
    banner = feature_graphic(fonts, Image.open(os.path.join(args.screens, "watch-1024.png")).convert("RGBA"))
    assert banner.size == (1024, 500)
    banner.save(os.path.join(args.out, "feature-graphic.png"), optimize=True)
    print("Wrote", ", ".join(sorted(os.listdir(args.out))))


if __name__ == "__main__":
    main()
