"""Google Play graphics: 512x512 app icon and 1024x500 feature graphic.

Reuses the pixel-art disc from make_icon.py. Run: python3 tools/make_play_graphics.py
Writes into docs/play/.
"""
import math
import os
import runpy

from PIL import Image, ImageDraw, ImageFilter, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "docs", "play")
os.makedirs(OUT, exist_ok=True)

art = runpy.run_path(os.path.join(HERE, "make_icon.py"))
grid, PAL, N = art["grid"], art["PAL"], art["N"]

FONT = "/usr/share/fonts/truetype/google-fonts/Poppins-Bold.ttf"
FONT_LIGHT = "/usr/share/fonts/truetype/google-fonts/Poppins-Regular.ttf"


def rgb(hex_):
    return tuple(int(hex_[i:i + 2], 16) for i in (1, 3, 5))


def pixel_art(scale):
    img = Image.new("RGBA", (N * scale, N * scale), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    for y in range(N):
        for x in range(N):
            c = grid[y][x]
            if c:
                d.rectangle([x * scale, y * scale, (x + 1) * scale - 1, (y + 1) * scale - 1], fill=rgb(PAL[c]) + (255,))
    return img


def backdrop(w, h):
    """Dark red vertical gradient with a soft glow and two wave bands, like the app's home screen."""
    img = Image.new("RGB", (w, h))
    top, mid, bottom = (18, 6, 10), (42, 10, 16), (110, 16, 24)
    px = img.load()
    for y in range(h):
        t = y / (h - 1)
        a, b, f = (top, mid, t / 0.55) if t < 0.55 else (mid, bottom, (t - 0.55) / 0.45)
        col = tuple(int(a[i] + (b[i] - a[i]) * f) for i in range(3))
        for x in range(w):
            px[x, y] = col
    glow = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    for amp, base, alpha, col in [(0.08, 0.66, 70, (255, 255, 255)), (0.06, 0.72, 110, (255, 59, 59))]:
        pts = [(x, h * base + h * amp * math.sin(x / w * 2 * math.pi * 1.3 + base * 9)) for x in range(0, w + 8, 8)]
        gd.polygon(pts + [(w, h), (0, h)], fill=col + (alpha // 4,))
        gd.line(pts, fill=col + (alpha,), width=3)
    glow = glow.filter(ImageFilter.GaussianBlur(2))
    img.paste(glow, (0, 0), glow)
    return img


# ---- 512 x 512 app icon (full square; Play rounds the corners itself)
icon = Image.new("RGB", (512, 512), rgb("#1A0A0E"))
halo = Image.new("RGBA", (512, 512), (0, 0, 0, 0))
ImageDraw.Draw(halo).ellipse([86, 96, 426, 436], fill=(200, 30, 30, 90))
halo = halo.filter(ImageFilter.GaussianBlur(40))
icon.paste(halo, (0, 0), halo)
disc = pixel_art(13)  # 416 px
icon.paste(disc, ((512 - disc.width) // 2, (512 - disc.height) // 2 + 4), disc)
icon.save(os.path.join(OUT, "icon-512.png"))

# ---- 1024 x 500 feature graphic (no alpha allowed)
fg = backdrop(1024, 500)
art_img = pixel_art(11)  # 352 px
glow = Image.new("RGBA", fg.size, (0, 0, 0, 0))
ImageDraw.Draw(glow).ellipse([50, 50, 420, 450], fill=(255, 90, 20, 70))
glow = glow.filter(ImageFilter.GaussianBlur(50))
fg.paste(glow, (0, 0), glow)
fg.paste(art_img, (60, 74), art_img)
d = ImageDraw.Draw(fg)
title = ImageFont.truetype(FONT, 76)
sub = ImageFont.truetype(FONT_LIGHT, 28)
x0 = 448
d.text((x0 + 3, 143), "BurningDisk", font=title, fill=(0, 0, 0))
d.text((x0, 140), "BurningDisk", font=title, fill=(255, 245, 245))
d.text((x0 + 4, 252), "Retro emulator", font=sub, fill=(255, 201, 60))
d.text((x0 + 4, 292), "Custom layouts · Skins · Save tools", font=sub, fill=(240, 220, 222))
d.text((x0 + 4, 332), "Built-in patcher", font=sub, fill=(240, 220, 222))
fg.save(os.path.join(OUT, "feature-graphic-1024x500.png"))
print("wrote", OUT)
