"""Draws docs/intro.png, the shareable introduction to Bus Arrivals.

Run from the repo root: python3 docs/intro-src/make_intro.py [output.png]  (default: docs/intro.png)
Needs Pillow and qrcode (pip install pillow qrcode) and the Noto Sans CJK fonts (fonts-noto-cjk).
The three screenshots beside this script are 1080x2400 emulator captures of the release build at Star Ferry, TST
(Hong Kong time, light theme, clean status bar). Retake them when the screens change.
"""
import os
import sys
import qrcode
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
FONTS = ROOT + "/app/src/main/res/font/"
CJK_B = "/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc"
CJK_R = "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc"
WEB = "https://bus.robcloud.org"
W, H, S2 = 1920, 1200, 2

grad = Image.new("RGB", (2, 2)); grad.putdata([(246, 247, 250), (232, 238, 252), (240, 242, 248), (219, 229, 252)])
img = grad.resize((W * S2, H * S2), Image.BILINEAR)
d = ImageDraw.Draw(img)
def lato(w, size): return ImageFont.truetype(FONTS + f"lato_{w}.ttf", size * S2)
def cjk(bold, size): return ImageFont.truetype(CJK_B if bold else CJK_R, size * S2, index=4)
TEXT, SUB, ACCENT = (17, 20, 28), (95, 102, 118), (46, 98, 226)

def icon(size):
    k = size / 108 * 4
    im = Image.new("RGBA", (int(108 * k), int(108 * k)), (0, 0, 0, 0))
    g = ImageDraw.Draw(im)
    g.rounded_rectangle([0, 0, 108 * k - 1, 108 * k - 1], radius=26 * k, fill="#000000")
    def r(x0, y0, x1, y1, rad, fill): g.rounded_rectangle([x0 * k, y0 * k, x1 * k, y1 * k], radius=rad * k, fill=fill)
    blue = "#5584F0"
    r(24, 30, 84, 76, 6, blue); r(30, 70, 40, 85, 3, blue); r(68, 70, 78, 85, 3, blue)
    g.rectangle([31 * k, 40 * k, 77 * k, 56 * k], fill="#000000")
    for cx in (36, 72): g.ellipse([(cx - 3) * k, 61 * k, (cx + 3) * k, 67 * k], fill="#FFFFFF")
    return im.resize((size * S2, size * S2), Image.LANCZOS)

X0 = 96
ic = icon(132); img.paste(ic, (X0 * S2, 86 * S2), ic)
d.text((X0 * S2, 250 * S2), "Bus Arrivals", font=lato("bold", 84), fill=TEXT)
d.text((X0 * S2, 355 * S2), "巴士到站", font=cjk(True, 60), fill=TEXT)
d.text((X0 * S2, 455 * S2), "When's the next bus?", font=lato("light", 44), fill=ACCENT)
d.text((X0 * S2, 512 * S2), "下一班車幾時到？", font=cjk(False, 34), fill=ACCENT)

points = [
    ("Every bus stop in Hong Kong on a map", "地圖上的全港巴士站"),
    ("Live arrival times, soonest first", "實時到站時間，最快的排先"),
    ("KMB, Long Win and Citybus", "九巴、龍運及城巴"),
    ("Favourites, alerts and a home-screen widget", "收藏、到站提醒及桌面小工具"),
    ("On Android, or in any phone's browser", "Android 應用程式，或任何手機的瀏覽器"),
]
y = 588
for en, zh in points:
    d.ellipse([X0 * S2, (y + 14) * S2, (X0 + 12) * S2, (y + 26) * S2], fill=ACCENT)
    d.text(((X0 + 30) * S2, y * S2), en, font=lato("bold", 28), fill=TEXT)
    d.text(((X0 + 30) * S2, (y + 38) * S2), zh, font=cjk(False, 23), fill=SUB)
    y += 78

# footer: QR to the web app (works on any phone; it also links to the Android download)
qr = qrcode.QRCode(border=1, box_size=10, error_correction=qrcode.constants.ERROR_CORRECT_M)
qr.add_data(WEB); qr.make(fit=True)
q = qr.make_image(fill_color="#11141C", back_color="white").convert("RGB").resize((150 * S2, 150 * S2), Image.NEAREST)
fy = 1020
card = Image.new("RGBA", (166 * S2, 166 * S2), (0, 0, 0, 0))
ImageDraw.Draw(card).rounded_rectangle([0, 0, 166 * S2 - 1, 166 * S2 - 1], radius=18 * S2, fill="white")
img.paste(card, (X0 * S2, (fy - 18) * S2), card)
img.paste(q, ((X0 + 8) * S2, (fy - 10) * S2))
tx = X0 + 196
d.text((tx * S2, (fy - 6) * S2), "Free · no ads, no tracking", font=lato("bold", 26), fill=TEXT)
d.text((tx * S2, (fy + 30) * S2), "免費 · 沒有廣告、沒有追蹤", font=cjk(False, 22), fill=SUB)
d.text((tx * S2, (fy + 72) * S2), "bus.robcloud.org", font=lato("bold", 30), fill=ACCENT)
d.text((tx * S2, (fy + 114) * S2), "Android: github.com/hkrob/busArrivals", font=lato("regular", 21), fill=SUB)


from PIL import ImageFilter
D = HERE + "/"
def phone(path, w):
    shot = Image.open(D + path).convert("RGB")
    h = round(w * shot.height / shot.width)
    shot = shot.resize((w * S2, h * S2), Image.LANCZOS)
    bez = 14
    pw, ph = w + 2 * bez, h + 2 * bez
    frame = Image.new("RGBA", (pw * S2, ph * S2), (0, 0, 0, 0))
    fd = ImageDraw.Draw(frame)
    fd.rounded_rectangle([0, 0, pw * S2 - 1, ph * S2 - 1], radius=48 * S2, fill="#14161C")
    mask = Image.new("L", shot.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, shot.width - 1, shot.height - 1], radius=38 * S2, fill=255)
    frame.paste(shot, (bez * S2, bez * S2), mask)
    cx = pw * S2 // 2
    fd.ellipse([cx - 9 * S2, (bez + 14) * S2, cx + 9 * S2, (bez + 32) * S2], fill="#14161C")
    return frame

def place(fr, x, y):
    global img
    # The margin must be wider than the blur reaches (about 3 x its radius), or the shadow ends in a hard edge.
    m = 100
    sh = Image.new("RGBA", (fr.width + 2 * m * S2, fr.height + 2 * m * S2), (0, 0, 0, 0))
    a = fr.split()[3].point(lambda v: 70 if v else 0)
    sh.paste((20, 30, 70, 255), (m * S2, (m + 20) * S2), a)
    sh = sh.filter(ImageFilter.GaussianBlur(28 * S2))
    img.paste(sh, ((x - m) * S2, (y - m) * S2), sh)
    img.paste(fr, (x * S2, y * S2), fr)

PW, gap = 312, 26
total = 3 * (PW + 28) + 2 * gap
start = W - 70 - total
xs = [start + i * (PW + 28 + gap) for i in range(3)]
ys = [215, 145, 215]
labels = [("Stops around you", "附近的巴士站"), ("Live arrivals", "實時到站"), ("Where your bus is", "你的巴士在哪裡")]
for p, x, yy, (le, lz) in zip(["home.png", "stop.png", "bus.png"], xs, ys, labels):
    fr = phone(p, PW)
    place(fr, x, yy)
    d = ImageDraw.Draw(img)
    cx = x + (PW + 28) // 2
    by = yy + fr.height // S2 + 26
    for txt, f, col, dy in ((le, lato("bold", 26), TEXT, 0), (lz, cjk(False, 21), SUB, 36)):
        tw = d.textlength(txt, font=f)
        d.text((cx * S2 - tw / 2, (by + dy) * S2), txt, font=f, fill=col)
out = img.resize((W, H), Image.LANCZOS)
# An optional path writes a trial render somewhere else instead of replacing the committed image.
out.save(sys.argv[1] if len(sys.argv) > 1 else ROOT + "/docs/intro.png", optimize=True)
print("phones x", xs)
