#!/usr/bin/env python3
"""Create deterministic Postilla Zapstore screenshots without redrawing app UI."""
import json
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "fastlane/metadata/android/en-US/images/phoneScreenshots"
OUT = ROOT / "fastlane/metadata/android/en-US/images/zapstore"
PREVIEW = ROOT / "build/zapstore-preview"
SCREENS = [
    ("01.jpg", "01-home-feed.jpg", "Home Feed", "Your Nostr stream, in one place.", "DISCOVER · FOLLOW · SHARE", []),
    ("06.jpg", "02-profile.jpg", "Your Profile", "Your identity. Your space.", "YOUR IDENTITY ON NOSTR",
     [(0.025, 0.455, 0.79, 0.495), (0.025, 0.625, 0.75, 0.665)]),
    ("02.jpg", "03-marketplace.jpg", "Marketplace", "Discover listings and meet sellers.", "A MARKETPLACE BUILT ON NOSTR", []),
    ("04.jpg", "04-notifications.jpg", "Notifications", "Stay close to what matters.", "REACTIONS · REPLIES · ACTIVITY", []),
    ("03.jpg", "05-chat.jpg", "Private Chat", "Private conversations, Nostr-native.", "NIP-17 · NIP-04", []),
    ("05.jpg", "06-wallet.jpg", "Lightning Wallet", "Lightning, close at hand.", "SEND · RECEIVE · STAY IN CONTROL",
     [(0.15, 0.285, 0.86, 0.325)]),
    ("07.jpg", "07-settings.jpg", "Settings", "Your app, your way.", "PERSONALISE YOUR EXPERIENCE", []),
    ("08.jpg", "08-translations.jpg", "Translations", "On-device translation, with DeepL optional.", "FIREFOX TRANSLATIONS · DEEPL", []),
]
W, H = 1080, 2400
BG, PANEL = (35, 32, 29), (22, 20, 18)
IVORY, MUTED, ORANGE, LINE = (246, 239, 225), (184, 174, 160), (224, 124, 48), (83, 73, 63)
FONT_REG = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
FONT_BOLD = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"

def font(size, bold=False):
    path = FONT_BOLD if bold else FONT_REG
    try:
        return ImageFont.truetype(path, size)
    except OSError:
        return ImageFont.load_default()

def rounded_mask(size, radius):
    mask = Image.new("L", size, 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, size[0]-1, size[1]-1), radius, fill=255)
    return mask

def redact(image, boxes):
    image = image.copy().convert("RGB")
    draw = ImageDraw.Draw(image)
    for l, t, r, b in boxes:
        box = (int(l*image.width), int(t*image.height), int(r*image.width), int(b*image.height))
        draw.rounded_rectangle(box, radius=14, fill=PANEL)
        draw.text((box[0]+14, box[1]+(box[3]-box[1])//2), "PRIVATE DETAIL",
                  font=font(max(12, int(image.width*.018)), True), fill=(174,126,83), anchor="lm")
    return image

def card(item, index):
    source, filename, title, subtitle, footer, boxes = item
    path = SRC / source
    if not path.is_file():
        raise FileNotFoundError(path)
    screen = Image.open(path).convert("RGB")
    if boxes:
        screen = redact(screen, boxes)
    sw = 820
    sh = round(screen.height * sw / screen.width)
    screen = screen.resize((sw, sh), Image.Resampling.LANCZOS)
    canvas = Image.new("RGB", (W,H), BG)
    d = ImageDraw.Draw(canvas)
    # Restrained orbital lines and warm corner details.
    d.arc((-240,-255,330,315), 5,115, fill=ORANGE, width=3)
    d.arc((-208,-225,300,290), 5,115, fill=IVORY, width=2)
    d.ellipse((936,88,966,118), fill=ORANGE)
    d.arc((890,32,1230,372), 90,205, fill=ORANGE, width=3)
    d.arc((890,2095,1200,2435), 250,350, fill=IVORY, width=2)
    d.arc((740,2110,1190,2560), 250,350, fill=ORANGE, width=4)
    d.text((82,72), "POSTILLA", font=font(30,True), fill=IVORY)
    d.ellipse((266,83,285,102), fill=ORANGE)
    d.text((305,78), "FOLLOW THE DOT", font=font(18,True), fill=MUTED)
    d.text((994,82), f"{index:02d} / 08", font=font(22,True), fill=ORANGE, anchor="ra")
    d.line((82,130,998,130), fill=LINE, width=2)
    d.text((82,164), title, font=font(64 if len(title)<18 else 56,True), fill=IVORY)
    d.text((84,252), subtitle, font=font(27), fill=MUTED)
    x, y = (W-sw)//2, 365
    d.rounded_rectangle((x-18,y-18,x+sw+18,y+sh+18), 42,
                        fill=(9,8,8), outline=(119,105,91), width=3)
    canvas.paste(screen, (x,y), rounded_mask((sw,sh),24))
    fy = min(H-58, y+sh+76)
    d.line((82,fy-29,998,fy-29), fill=LINE, width=2)
    d.text((82,fy), footer, font=font(18,True), fill=ORANGE)
    d.text((998,fy), "POSTILLA", font=font(18,True), fill=IVORY, anchor="ra")
    return filename, canvas

def main():
    OUT.mkdir(parents=True, exist_ok=True)
    PREVIEW.mkdir(parents=True, exist_ok=True)
    built, manifest = [], []
    for i, item in enumerate(SCREENS, 1):
        filename, img = card(item, i)
        img.save(OUT/filename, "JPEG", quality=94, subsampling=0, optimize=True)
        img.save(PREVIEW/filename, "JPEG", quality=92, optimize=True)
        built.append(img)
        manifest.append({"position":i, "title":item[2], "source":item[0],
                         "output":str((OUT/filename).relative_to(ROOT)),
                         "private_rows_masked":len(item[5])})
    thumb_w, gap, margin = 470, 28, 44
    thumb_h = round(H*thumb_w/W)
    sheet = Image.new("RGB",(margin*2+thumb_w*4+gap*3,margin*2+thumb_h*2+gap+70),BG)
    sd = ImageDraw.Draw(sheet)
    sd.text((margin,20),"POSTILLA · ZAPSTORE SCREENSHOT SEQUENCE",font=font(30,True),fill=IVORY)
    for i, img in enumerate(built):
        row,col = divmod(i,4)
        x,y = margin+col*(thumb_w+gap),margin+62+row*(thumb_h+gap)
        sheet.paste(img.resize((thumb_w,thumb_h),Image.Resampling.LANCZOS),(x,y))
    sheet.save(PREVIEW/"gallery-contact-sheet.jpg","JPEG",quality=90,optimize=True)
    (PREVIEW/"sequence.json").write_text(json.dumps(manifest,indent=2),encoding="utf-8")
    (PREVIEW/"sequence.txt").write_text("\n".join(f'{r["position"]:02d}. {r["title"]}' for r in manifest)+"\n",encoding="utf-8")
    print("Generated eight Postilla Zapstore gallery images.")

if __name__ == "__main__":
    main()
