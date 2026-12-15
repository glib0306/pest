"""Draws the GPI License Generator icon (QR/generator/assets/icon.png + icon.ico). Needs Pillow."""
import os
from PIL import Image, ImageDraw

OUT = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "generator", "assets")
S = 256


def main():
    os.makedirs(OUT, exist_ok=True)
    im = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.rounded_rectangle([8, 8, S - 8, S - 8], radius=56, fill=(11, 61, 46, 255))
    d.rounded_rectangle([40, 40, S - 40, S - 40], radius=22, fill=(255, 255, 255, 255))
    # three finder patterns + a few modules: a stylised QR
    m = 12
    for fx, fy in ((56, 56), (S - 56 - 7 * m, 56), (56, S - 56 - 7 * m)):
        d.rectangle([fx, fy, fx + 7 * m - 1, fy + 7 * m - 1], fill=(11, 61, 46))
        d.rectangle([fx + m, fy + m, fx + 6 * m - 1, fy + 6 * m - 1], fill=(255, 255, 255))
        d.rectangle([fx + 2 * m, fy + 2 * m, fx + 5 * m - 1, fy + 5 * m - 1], fill=(19, 121, 91))
    # leaf in the data area
    cx, cy = S - 92, S - 92
    d.ellipse([cx - 34, cy - 20, cx + 34, cy + 20], fill=(183, 227, 107))
    d.line([cx - 30, cy + 16, cx + 30, cy - 16], fill=(11, 61, 46), width=5)
    im.save(os.path.join(OUT, "icon.png"))
    im.save(os.path.join(OUT, "icon.ico"), sizes=[(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)])
    print("icon ->", OUT)


if __name__ == "__main__":
    main()
