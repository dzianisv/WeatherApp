from PIL import Image, ImageDraw, ImageFont
import random, os
random.seed(11)
OUT = os.path.expanduser("~/workspace/weatherapp/store")
W, H = 1080, 1920
GOLD = "#f5b942"; GDIM = "#c9a45c"; BLUE = "#5aa9e6"; BG = "#1b1b1f"
def F(sz, bold=False):
    p = "/usr/share/fonts/truetype/noto/NotoSans-Bold.ttf" if bold else "/usr/share/fonts/truetype/noto/NotoSans-Regular.ttf"
    return ImageFont.truetype(p, sz)
def slide(caption, sub):
    img = Image.new("RGB", (W, H), BG); d = ImageDraw.Draw(img)
    d.text((W/2, 90), caption, font=F(74, True), fill=GOLD, anchor="ma")
    d.text((W/2, 185), sub, font=F(40), fill="#aaaaaa", anchor="ma")
    return img, d
def panel(d, x, y, w, title, rows):
    d.text((x, y), title, font=F(52, True), fill=GOLD)
    k, v = rows[0]
    d.rounded_rectangle([x, y+80, x+w, y+160], 40, fill=GOLD)
    d.text((x+28, y+98), k, font=F(38, True), fill="#111")
    d.text((x+w-28, y+98), v, font=F(38, True), fill="#111", anchor="ra")
    yy = y + 195
    for k, v in rows[1:]:
        d.text((x, yy), k, font=F(36), fill=GDIM); d.text((x+w, yy), v, font=F(36), fill="#dddddd", anchor="ra")
        d.line([x, yy+52, x+w, yy+52], fill="#3a3527"); yy += 68
    return yy
def graph(d, x, y, w, filled=True):
    labels = ["TODAY","SAT","SUN","MON","TUE","WED","THU"]
    for i, l in enumerate(labels): d.text((x + i*(w//6), y), l, font=F(28), fill=GDIM, anchor="ma")
    pts = [(0,90),(120,40),(240,110),(360,105),(480,80),(600,95),(720,15),(840,35)]
    base = y + 190
    # Catmull-Rom sampling -> smooth curve, no sharp corners
    sm = []
    P = [pts[0]] + pts + [pts[-1]]
    for i in range(len(P) - 3):
        p0, p1, p2, p3 = P[i], P[i+1], P[i+2], P[i+3]
        for t_i in range(21):
            t = t_i / 20.0
            sm.append((x + 0.5*((2*p1[0]) + (-p0[0]+p2[0])*t + (2*p0[0]-5*p1[0]+4*p2[0]-p3[0])*t*t + (-p0[0]+3*p1[0]-3*p2[0]+p3[0])*t*t*t),
                       base - 0.5*((2*p1[1]) + (-p0[1]+p2[1])*t + (2*p0[1]-5*p1[1]+4*p2[1]-p3[1])*t*t + (-p0[1]+3*p1[1]-3*p2[1]+p3[1])*t*t*t)))
    if filled: d.polygon(sm + [(x+w, base), (x, base)], fill=BLUE)
    else: d.line(sm, fill=GOLD, width=5)
    d.line([x, base+55, x+w, base+55], fill="#4a3f22", width=10)
    d.ellipse([x+4, base+38, x+48, base+82], fill=GOLD)
    d.text((x+w/2, base+95), "DAY   (x) WEEK", font=F(34, True), fill=GOLD, anchor="ma")
def disc(d, x, y, w, mode="snow", level=3, cap="#ffffff"):
    cx, cy = x + w/2, y + 330
    n = {1: 12, 2: 30, 3: 60}[level]
    for _ in range(n):
        px = x + 30 + random.random()*(w-60); py = y + 10 + random.random()*230; s = {1: 9, 2: 14, 3: 20}[level]
        if mode == "snow": d.ellipse([px, py, px+s, py+s], fill="#bfe3ff")
        else: d.rounded_rectangle([px, py, px+s*0.45, py+s*2.1], 5, fill="#6fc1ff")
    d.ellipse([cx-w*0.38, cy-26, cx+w*0.38, cy+26], fill=cap)
    d.polygon([(cx-w*0.38, cy+8), (cx+w*0.38, cy+8), (cx+150, cy+95), (cx, cy+62), (cx-110, cy+105)], fill="#0c0c0e")

# 1 — Hero / Overview (live values: Polaris/Truckee, 25 Dec evening)
img, d = slide("Weather, beautifully alive", "Live weather that moves with the sky")
for cx, cy, r in [(330,560,110),(540,510,140),(760,545,115),(620,610,150)]:
    d.ellipse([cx-r, cy-r//2, cx+r, cy+r//2+40], fill="#0a0a0a")
d.ellipse([430, 380, 700, 650], fill="#e8e8e8")
for cx, cy, r in [(330,560,110),(540,510,140),(760,545,115),(620,610,150)]:
    d.ellipse([cx-r, cy-r//2, cx+r, cy+r//2+40], fill="#0a0a0a")
d.text((W/2, 640), "24", font=F(430, True), fill=GOLD, anchor="ma")
d.text((W/2, 1130), "Mostly Cloudy", font=F(64, True), fill=GOLD, anchor="ma")
days = [("TODAY","*","34","22"),("SAT","*","35","22"),("SUN","cld","38","17"),("MON","*","38","23"),("TUE","*","31","25"),("WED","rain","35","28"),("THU","*","32","25"),("FRI","*","28","21")]
for i, (dl, ic, hi, lo) in enumerate(days):
    cx = 80 + i*132
    d.text((cx, 1260), dl, font=F(27, True), fill=GDIM, anchor="ma")
    d.text((cx, 1310), ic, font=F(30, True), fill=GOLD, anchor="ma")
    d.text((cx, 1365), hi, font=F(42, True), fill=GOLD, anchor="ma")
    d.text((cx, 1415), lo, font=F(42, True), fill="#8a7433", anchor="ma")
d.text((W/2, 1560), "Polaris (Truckee), CA — GPS", font=F(36), fill="#aaaaaa", anchor="ma")
d.text((W/2, 1620), "Live data · OpenWeatherMap", font=F(30), fill="#777777", anchor="ma")
img.save(f"{OUT}/shot-1-overview.png")

# 2 — Precipitation snow
img, d = slide("See the storm coming", "Rain and snow fall at the real rate")
disc(d, 110, 300, 860, "snow", 3)
yy = panel(d, 110, 820, 860, "Precipitation", [("RATE","30.42 IN/DAY"),("CHANCE","76%"),("TYPE","SNOW")])
graph(d, 110, yy+40, 860, filled=True)
img.save(f"{OUT}/shot-2-precipitation.png")

# 3 — Temperature
img, d = slide("Every degree, in detail", "Feels-like, humidity, dew point")
d.text((W/2, 300), "24", font=F(360, True), fill=GOLD, anchor="ma")
yy = panel(d, 110, 760, 860, "Temperature", [("TEMPERATURE","24°F"),("HIGH","34°F"),("LOW","22°F"),("FEELS LIKE","20°F"),("HUMIDITY","79%"),("DEW POINT","18°F")])
graph(d, 110, yy+40, 860, filled=False)
img.save(f"{OUT}/shot-3-temperature.png")

# 4 — Air
img, d = slide("Feel the wind", "The vane spins at the real wind speed")
d.ellipse([240, 420, 840, 580], outline="#000000", width=8)
d.polygon([(280,500),(470,450),(470,550)], fill=GOLD)
d.rectangle([470,485,700,515], fill=GOLD)
d.polygon([(700,430),(770,470),(770,570),(700,570)], fill=GOLD)
d.ellipse([490,330,550,390], fill="#0a0a0a"); d.ellipse([650,350,720,410], fill="#0a0a0a")
yy = panel(d, 110, 760, 860, "Air", [("WIND SPEED","3 MPH"),("WIND GUST","8 MPH"),("WIND DIRECTION","S"),("VISIBILITY","6.2 MI"),("PRESSURE","1021 HPA"),("AQI","GOOD"),("POLLEN","--")])
graph(d, 110, yy+40, 860, filled=False)
img.save(f"{OUT}/shot-4-air.png")

# 5 — Search
img, d = slide("Any place on Earth", "Search a city, or let GPS find you")
d.rounded_rectangle([110, 320, 970, 420], 50, fill="#ffffff")
d.text((140, 348), "San|", font=F(44), fill="#111111")
rows = [("Use my location","Polaris (Truckee), CA","24°"),("San Francisco, CA","United States","54°"),("San Jose, CA","United States","57°"),("San Diego, CA","United States","63°"),("Santa Rosa, CA","United States","55°")]
yy = 500
for a, b, t in rows:
    d.text((110, yy), a, font=F(44, True), fill="#ffffff")
    d.text((110, yy+58), b, font=F(34), fill="#999999")
    d.text((970, yy+14), t, font=F(48, True), fill=GOLD, anchor="ra")
    d.line([110, yy+125, 970, yy+125], fill="#3a3a40", width=2); yy += 185
img.save(f"{OUT}/shot-5-search.png")

# Feature graphic 1024x500
img = Image.new("RGB", (1024, 500), BG); d = ImageDraw.Draw(img)
disc(d, 560, 60, 380, "snow", 2)
d.text((60, 120), "WeatherApp", font=F(92, True), fill=GOLD)
d.text((60, 240), "Weather, beautifully alive.", font=F(44), fill="#dddddd")
d.text((60, 310), "Animated rain, snow and wind — live, anywhere.", font=F(36), fill="#aaaaaa")
img.save(f"{OUT}/feature-graphic.png")
print("done", sorted(os.listdir(OUT)))
