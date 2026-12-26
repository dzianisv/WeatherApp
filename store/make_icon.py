from PIL import Image, ImageDraw
import os
RES = os.path.expanduser("~/workspace/weatherapp/android/app/src/main/res")
STORE = os.path.expanduser("~/workspace/weatherapp/store")

def art(size, fg_only=False):
    """Brand mark: white moon + black cloud, snow falling onto a gold disc."""
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    s = size / 512.0
    if not fg_only:
        # dark background with a subtle vertical gradient
        for y in range(size):
            t = y / size
            c = (int(27 - 10 * t), int(27 - 10 * t), int(31 - 12 * t), 255)
            d.line([(0, y), (size, y)], fill=c)
    def E(box, fill): d.ellipse([box[0]*s, box[1]*s, box[2]*s, box[3]*s], fill=fill)
    # moon
    E([196, 88, 316, 208], (232, 232, 232, 255))
    # cloud puffs (near-black like the app)
    for box in [(108, 196, 268, 292), (196, 168, 356, 300), (292, 196, 424, 292), (226, 232, 380, 318)]:
        E(box, (10, 10, 10, 255))
    # falling snow
    for (x, y, r) in [(150, 330, 9), (215, 356, 11), (285, 332, 9), (345, 360, 11), (185, 388, 8), (315, 392, 8)]:
        E([x-r, y-r, x+r, y+r], (191, 227, 255, 255))
    # gold disc
    E([86, 404, 426, 452], (245, 185, 66, 255))
    d.polygon([(86*s, 428*s), (426*s, 428*s), (330*s, 486*s), (256*s, 466*s), (176*s, 488*s)], fill=(12, 12, 14, 255))
    return img

# Play store icon 512
art(512).convert("RGB").save(f"{STORE}/icon-512.png")

# Legacy launcher icons + adaptive foregrounds per density
dens = {"mdpi": (48, 108), "hdpi": (72, 162), "xhdpi": (96, 216), "xxhdpi": (144, 324), "xxxhdpi": (192, 432)}
for name, (legacy, fg) in dens.items():
    ddir = f"{RES}/mipmap-{name}"
    os.makedirs(ddir, exist_ok=True)
    art(legacy).save(f"{ddir}/ic_launcher.png")
    # adaptive foreground: artwork inside the safe zone (~62% center) on transparency
    canvas = Image.new("RGBA", (fg, fg), (0, 0, 0, 0))
    inner = art(int(fg * 0.66))
    canvas.paste(inner, ((fg - inner.width)//2, (fg - inner.height)//2), inner)
    canvas.save(f"{ddir}/ic_launcher_foreground.png")

os.makedirs(f"{RES}/mipmap-anydpi-v26", exist_ok=True)
open(f"{RES}/mipmap-anydpi-v26/ic_launcher.xml", "w").write("""<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/ic_launcher_background" />
    <foreground android:drawable="@mipmap/ic_launcher_foreground" />
</adaptive-icon>
""")
os.makedirs(f"{RES}/values", exist_ok=True)
open(f"{RES}/values/ic_launcher_background.xml", "w").write("""<?xml version="1.0" encoding="utf-8"?>
<resources>
    <color name="ic_launcher_background">#151517</color>
</resources>
""")
print("icon assets written")
