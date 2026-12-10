# Erzeugt hochauflösende weiße Icons (128px, 4x supersampled) als Texturen. Aufruf: python tools/icons.py
import math, os
from PIL import Image, ImageDraw
S = 512
OUT = os.path.join(os.path.dirname(__file__), '..', 'src/main/resources/assets/phone/textures/gui/icons')
def new(): return Image.new('L', (S, S), 0)
def rrect(d, b, r): d.rounded_rectangle(b, r, fill=255)
def thick_arc(d, c, r, a0, a1, w):
    pts = [(c[0] + r * math.cos(math.radians(a)), c[1] + r * math.sin(math.radians(a))) for a in [a0 + (a1 - a0) * i / 60 for i in range(61)]]
    d.line(pts, fill=255, width=w, joint='curve')
    for p in (pts[0], pts[-1]): d.ellipse((p[0] - w / 2, p[1] - w / 2, p[0] + w / 2, p[1] + w / 2), fill=255)
icons = {}
# Hörer: dicker Bogen mit Hör-/Sprechmuschel, 45° gedreht
im = new(); d = ImageDraw.Draw(im)
thick_arc(d, (410, 100), 330, 105, 165, 110)
for a in (105, 165):
    x, y = 410 + 330 * math.cos(math.radians(a)), 100 + 330 * math.sin(math.radians(a))
    d.ellipse((x - 75, y - 75, x + 75, y + 75), fill=255)
sm = im.resize((380, 380), Image.LANCZOS); im = new(); im.paste(sm, (66, 66)); icons['handset'] = im
im = new(); d = ImageDraw.Draw(im)
rrect(d, (40, 140, 330, 372), 60); d.polygon([(340, 256), (472, 170), (472, 342)], fill=255)
icons['camera'] = im
im = new(); d = ImageDraw.Draw(im)
d.ellipse((166, 60, 346, 240), fill=255); d.pieslice((80, 270, 432, 620), 180, 360, fill=255)
icons['person'] = im
im = new(); d = ImageDraw.Draw(im)
for i in range(8):
    a = math.radians(i * 45); c = (256 + 180 * math.cos(a), 256 + 180 * math.sin(a))
    d.ellipse((c[0] - 45, c[1] - 45, c[0] + 45, c[1] + 45), fill=255)
d.ellipse((96, 96, 416, 416), fill=255); d.ellipse((190, 190, 322, 322), fill=0)
icons['gear'] = im
im = new(); d = ImageDraw.Draw(im)
d.ellipse((40, 40, 472, 472), fill=255); d.ellipse((80, 80, 432, 432), fill=0)
d.line([(256, 256), (256, 130)], fill=255, width=34); d.line([(256, 256), (340, 300)], fill=255, width=34)
d.ellipse((239, 239, 273, 273), fill=255)
icons['clock'] = im
im = new(); d = ImageDraw.Draw(im)
rrect(d, (186, 30, 326, 290), 70); thick_arc(d, (256, 190), 130, 15, 165, 30)
d.line([(256, 330), (256, 430)], fill=255, width=30); d.line([(190, 440), (322, 440)], fill=255, width=34)
icons['mic'] = im
im = new(); d = ImageDraw.Draw(im)
d.polygon([(40, 190), (150, 190), (280, 80), (280, 432), (150, 322), (40, 322)], fill=255)
thick_arc(d, (260, 256), 90, -50, 50, 30); thick_arc(d, (260, 256), 160, -50, 50, 30)
icons['speaker'] = im
im = new(); d = ImageDraw.Draw(im)
thick_arc(d, (256, 256), 170, 200, 440, 40)
d.polygon([(256 + 170 * math.cos(math.radians(80)) - 80, 256 + 170 * math.sin(math.radians(80)) - 10), (256 + 170 * math.cos(math.radians(80)) + 40, 256 + 170 * math.sin(math.radians(80)) - 90), (256 + 170 * math.cos(math.radians(80)) + 40, 256 + 170 * math.sin(math.radians(80)) + 70)], fill=255)
icons['flip'] = im
im = new(); d = ImageDraw.Draw(im)
rrect(d, (226, 60, 286, 452), 30); rrect(d, (60, 226, 452, 286), 30)
icons['plus'] = im
im = new(); d = ImageDraw.Draw(im)
d.line([(330, 70), (150, 256), (330, 442)], fill=255, width=60, joint='curve')
for p in ((330, 70), (330, 442)): d.ellipse((p[0] - 30, p[1] - 30, p[0] + 30, p[1] + 30), fill=255)
d.ellipse((120, 226, 180, 286), fill=255)
icons['back'] = im

im = new(); d = ImageDraw.Draw(im)   # play (YouTube)
rrect(d, (30, 100, 482, 412), 110); d.polygon([(200, 170), (200, 342), (350, 256)], fill=0)
icons['play'] = im
im = new(); d = ImageDraw.Draw(im)   # Sprechblase (Twitch)
rrect(d, (60, 60, 452, 340), 40); d.polygon([(130, 330), (130, 440), (240, 330)], fill=255)
d.rectangle((190, 130, 222, 250), fill=0); d.rectangle((290, 130, 322, 250), fill=0)
icons['bubble'] = im
im = new(); d = ImageDraw.Draw(im)   # Note (TikTok)
d.ellipse((90, 300, 250, 460), fill=255); d.rectangle((210, 60, 260, 380), fill=255)
d.polygon([(260, 60), (400, 130), (400, 200), (260, 150)], fill=255)
icons['note'] = im
im = new(); d = ImageDraw.Draw(im)   # Tasche (App Store)
rrect(d, (80, 170, 432, 450), 50); thick_arc(d, (256, 170), 90, 180, 360, 36)
d.ellipse((200, 270, 312, 382), fill=0)
icons['bag'] = im
im = new(); d = ImageDraw.Draw(im)   # Globus (Browser)
d.ellipse((40, 40, 472, 472), outline=255, width=34); d.ellipse((150, 40, 362, 472), outline=255, width=26)
d.line([(256, 40), (256, 472)], fill=255, width=26); d.line([(40, 256), (472, 256)], fill=255, width=26)
d.line([(80, 140), (432, 140)], fill=255, width=20); d.line([(80, 372), (432, 372)], fill=255, width=20)
icons['globe'] = im
os.makedirs(OUT, exist_ok=True)
for n, im in icons.items():
    out = Image.new('RGBA', (128, 128), (255, 255, 255, 0))
    out.putalpha(im.resize((128, 128), Image.LANCZOS)); out.save(os.path.join(OUT, n + '.png'))
    open(os.path.join(OUT, n + '.png.mcmeta'), 'w').write('{"texture":{"blur":true}}')
# Kontaktbogen zur Kontrolle
sheet = Image.new('RGB', (128 * len(icons), 128), (60, 60, 60))
for i, n in enumerate(icons): 
    t = Image.open(os.path.join(OUT, n + '.png')); sheet.paste(t, (i * 128, 0), t)
sheet.save(os.path.join(os.path.dirname(__file__), 'sheet.png'))
