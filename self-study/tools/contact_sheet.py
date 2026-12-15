#!/usr/bin/env python3
"""Contact sheets for checking labelled photo folders by eye before training.

  python tools/contact_sheet.py --data data/real/raw --out data/real/sheets            # every label
  python tools/contact_sheet.py --data data/real/raw --labels chewing_holes --out sheets

Each sheet shows up to --per-sheet numbered thumbnails of one label; <out>/<label>_index.csv maps the numbers to
files. Move a wrong photo to the right <label>/ folder, or delete it, then run `study.py split` again.
"""
import argparse
import csv
import os

from PIL import Image, ImageDraw

EXTS = (".jpg", ".jpeg", ".png", ".bmp", ".webp")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--data", required=True)
    ap.add_argument("--out", required=True)
    ap.add_argument("--labels", nargs="*")
    ap.add_argument("--per-sheet", type=int, default=48)
    ap.add_argument("--cols", type=int, default=8)
    ap.add_argument("--thumb", type=int, default=160)
    ap.add_argument("--skip", help="text file of photos already checked (one path per line, ending in <label>/<file>): left out")
    a = ap.parse_args()
    skip = set()
    if a.skip:
        with open(a.skip, encoding="utf-8") as f:
            skip = {"/".join(l.strip().replace("\\", "/").split("/")[-2:]) for l in f if l.strip()}
    os.makedirs(a.out, exist_ok=True)
    labels = a.labels or sorted(d for d in os.listdir(a.data) if os.path.isdir(os.path.join(a.data, d)) and not d.startswith((".", "_")))
    t, cols = a.thumb, a.cols
    for label in labels:
        files = sorted(f for f in os.listdir(os.path.join(a.data, label)) if f.lower().endswith(EXTS) and label + "/" + f not in skip)
        with open(os.path.join(a.out, "%s_index.csv" % label), "w", newline="", encoding="utf-8") as f:
            w = csv.writer(f)
            w.writerow(["number", "file"])
            for i, fn in enumerate(files, 1):
                w.writerow([i, label + "/" + fn])
        for s in range(0, len(files), a.per_sheet):
            chunk = files[s:s + a.per_sheet]
            rows = (len(chunk) + cols - 1) // cols
            sheet = Image.new("RGB", (cols * t, rows * (t + 14)), "white")
            d = ImageDraw.Draw(sheet)
            for k, fn in enumerate(chunk):
                try:
                    with Image.open(os.path.join(a.data, label, fn)) as im:
                        im = im.convert("RGB")
                        im.thumbnail((t - 4, t - 4))
                except Exception:
                    continue
                x, y = (k % cols) * t, (k // cols) * (t + 14)
                sheet.paste(im, (x + (t - im.width) // 2, y + 14 + (t - im.height) // 2))
                d.text((x + 3, y + 1), str(s + k + 1), fill="black")
            p = os.path.join(a.out, "%s_%02d.jpg" % (label, s // a.per_sheet + 1))
            sheet.save(p, quality=85)
        print("%-16s %4d photos, %d sheets" % (label, len(files), (len(files) + a.per_sheet - 1) // a.per_sheet))


if __name__ == "__main__":
    main()
