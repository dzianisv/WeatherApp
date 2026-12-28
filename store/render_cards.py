#!/usr/bin/env python3
"""Compose Play/App Store cards from REAL emulator captures (captures/cap-*.png).

Per app-builder §11 + growth-design: PH gallery order (hero -> core action ->
proof -> differentiation -> CTA), one headline of <=6 words per card burned
into the top band, brand background from the app itself (Bg #1B1B1F), capture
large and centered, no accent-word decoration, no footer except none at all.
"""
import os
from PIL import Image, ImageDraw, ImageFont, ImageOps

ROOT = os.path.expanduser("~/workspace/weatherapp")
CAP = os.path.join(ROOT, "captures")
OUT = os.path.join(ROOT, "store")
BG = (27, 27, 31)          # app Bg 0xFF1B1B1F
BORDER = (58, 58, 64)
WHITE = (255, 255, 255)

CARDS = [  # (capture, headline, play_name, apple_name)
    ("cap-overview.png",      "Weather in motion",            "card-1-hero.png",           "apple-1-hero.png"),
    ("cap-precipitation.png", "Snowfall, hour by hour",       "card-2-precipitation.png",  "apple-2-precipitation.png"),
    ("cap-temperature.png",   "Your week at a glance",        "card-3-temperature.png",    "apple-3-temperature.png"),
    ("cap-ski.png",           "Fresh snow, every Tahoe resort", "card-4-ski.png",          "apple-4-ski.png"),
    ("cap-search.png",        "Any city, live weather",       "card-5-search.png",         "apple-5-search.png"),
]

def font(size):
    for p in ("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",):
        if os.path.exists(p):
            return ImageFont.truetype(p, size)
    return ImageFont.load_default()

def compose(cap_path, headline, w, h):
    img = Image.new("RGB", (w, h), BG)
    d = ImageDraw.Draw(img)
    margin = int(w * 0.067)
    size = int(w * 0.082)
    f = font(size)
    while d.textlength(headline, font=f) > w - 2 * margin and size > 30:
        size -= 4
        f = font(size)
    d.text((margin, int(h * 0.055)), headline, font=f, fill=WHITE)
    cap = Image.open(cap_path).convert("RGB")
    if "search" in os.path.basename(cap_path):
        cap = cap.crop((0, 0, cap.width, 1250))  # search screen is mostly empty below the result
    box_w = w - 2 * margin
    box_h = h - int(h * 0.185)
    cap_fitted = ImageOps.contain(cap, (box_w, box_h))
    x = (w - cap_fitted.width) // 2
    y = h - cap_fitted.height - int(h * 0.028)
    mask = Image.new("L", cap_fitted.size, 0)
    md = ImageDraw.Draw(mask)
    md.rounded_rectangle([0, 0, cap_fitted.width, cap_fitted.height], radius=int(w * 0.033), fill=255)
    img.paste(cap_fitted, (x, y), mask)
    d.rounded_rectangle([x, y, x + cap_fitted.width, y + cap_fitted.height],
                        radius=int(w * 0.033), outline=BORDER, width=2)
    return img

def main():
    for cap_name, headline, play_name, apple_name in CARDS:
        src = os.path.join(CAP, cap_name)
        compose(src, headline, 1080, 1920).save(os.path.join(OUT, play_name))
        compose(src, headline, 1320, 2868).save(os.path.join(OUT, apple_name))
        print("built", play_name, apple_name)
    # Feature graphic 1024x500: tagline left, disc crop from the real precipitation capture right.
    cap = Image.open(os.path.join(CAP, "cap-precipitation.png")).convert("RGB")
    fg = Image.new("RGB", (1024, 500), BG)
    d = ImageDraw.Draw(fg)
    d.text((56, 150), "Watch snow", font=font(72), fill=WHITE)
    d.text((56, 240), "actually fall", font=font(72), fill=WHITE)
    d.text((56, 360), "WeatherApp", font=font(44), fill=(245, 185, 66))
    # the precipitation disc (falling snow + drift) spans roughly x 180..900, y 440..1160
    crop = cap.crop((180, 440, 900, 1160))
    crop = ImageOps.fit(crop, (430, 430))
    mask = Image.new("L", crop.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, 430, 430], radius=36, fill=255)
    fg.paste(crop, (1024 - 430 - 40, 35), mask)
    fg.save(os.path.join(OUT, "feature-graphic.png"))
    print("built feature-graphic.png")

if __name__ == "__main__":
    main()
