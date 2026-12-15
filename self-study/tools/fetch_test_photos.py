#!/usr/bin/env python3
"""Downloads freely licensed real photos from Wikimedia Commons for testing the app and the models.

  python tools/fetch_test_photos.py --out "%USERPROFILE%/Downloads/GPI_test_photos" [--per-query 3]

Photos are sorted into folders named after the LeafSymptom labels (plus trap/ and weeds/ for the field tools).
The folder is only what the search suggests: look at each photo before using it as a label for training.
Only public domain, CC0, CC BY and CC BY-SA JPEG files are kept. Each photo is scaled to at most 1600 px
(the size the app saves) and listed in CREDITS.csv with author, licence and source page, as the licences require.
Polite network use: one request at a time, a pause between requests, a generic User-Agent.
"""
import argparse
import csv
import html
import io
import json
import os
import re
import sys
import time
import urllib.parse
import urllib.request

from PIL import Image

API = "https://commons.wikimedia.org/w/api.php"
UA = "GPI-test-photo-fetch/1.0 (offline plant protection app test tool)"
FREE = re.compile(r"^(public domain|pd|cc0|cc[ -]by(-sa)?[ -]?\d)", re.I)

QUERIES = {
    "necrotic_spots": ["Septoria leaf spot tomato", "Cercospora leaf spot", "Alternaria solani early blight leaf",
                       "black spot Diplocarpon rosae leaf", "bacterial leaf spot", "anthracnose leaf spots"],
    "powdery_coating": ["powdery mildew leaf", "Podosphaera xanthii cucurbit leaf", "Erysiphe leaf powdery",
                        "powdery mildew zucchini", "powdery mildew oak leaf"],
    "chlorosis": ["iron chlorosis leaves", "leaf chlorosis", "nitrogen deficiency leaves yellow",
                  "magnesium deficiency leaf", "interveinal chlorosis"],
    "chewing_holes": ["leaf damaged by caterpillar holes", "flea beetle damage leaves", "leaf beetle feeding damage",
                      "slug damage leaf", "Japanese beetle damage leaf", "cabbage white caterpillar damage"],
    "healthy": ["healthy green leaf", "tomato plant leaves", "cucumber leaf", "soybean leaves field", "grape leaf green"],
    "not_a_leaf": ["garden soil close up", "farm tool", "gravel texture", "wooden table texture"],
    "trap": ["yellow sticky trap insects", "sticky trap whitefly"],
    "weeds": ["weeds in crop field", "weed seedlings soil"],
}


def get(params, tries=4):
    url = API + "?" + urllib.parse.urlencode(dict(params, format="json", formatversion=2))
    for k in range(tries):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": UA})
            with urllib.request.urlopen(req, timeout=60) as r:
                return json.loads(r.read().decode("utf-8"))
        except Exception:
            time.sleep(2 + 3 * k)
    return {}


def fetch(url, tries=4):
    for k in range(tries):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": UA})
            with urllib.request.urlopen(req, timeout=120) as r:
                return r.read()
        except Exception:
            time.sleep(2 + 3 * k)
    return None


def text(meta, key):
    v = meta.get(key, {}).get("value", "")
    return html.unescape(re.sub(r"<[^>]+>", "", str(v))).strip()


def search(q, n):
    d = get({"action": "query", "generator": "search", "gsrsearch": q + " filetype:bitmap", "gsrnamespace": 6,
             "gsrlimit": 20, "prop": "imageinfo", "iiprop": "url|mime|size|extmetadata", "iiurlwidth": 1600})
    pages = sorted(d.get("query", {}).get("pages", []), key=lambda p: p.get("index", 99))
    out = []
    for p in pages:
        ii = (p.get("imageinfo") or [{}])[0]
        meta = ii.get("extmetadata", {})
        lic = text(meta, "LicenseShortName")
        if ii.get("mime") != "image/jpeg" or min(ii.get("width", 0), ii.get("height", 0)) < 500 or not FREE.match(lic):
            continue
        out.append({"title": p["title"], "url": ii.get("thumburl") or ii["url"], "page": ii.get("descriptionurl", ""),
                    "license": lic, "author": text(meta, "Artist")[:120] or "unknown"})
        if len(out) >= n:
            break
    return out


def safe(name):
    name = re.sub(r"^File:", "", name)
    name = re.sub(r"\.[A-Za-z]+$", "", name)
    return re.sub(r"[^A-Za-z0-9_-]+", "_", name).strip("_")[:60]


def main():
    try:
        sys.stdout.reconfigure(errors="replace")
    except AttributeError:
        pass
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", required=True)
    ap.add_argument("--per-query", type=int, default=3)
    a = ap.parse_args()
    seen = set()
    rows = []
    for label, qs in QUERIES.items():
        folder = os.path.join(a.out, label)
        os.makedirs(folder, exist_ok=True)
        for q in qs:
            for it in search(q, a.per_query):
                if it["title"] in seen:
                    continue
                seen.add(it["title"])
                time.sleep(1.0)
                data = fetch(it["url"])
                if not data:
                    continue
                try:
                    im = Image.open(io.BytesIO(data)).convert("RGB")
                except Exception:
                    continue
                im.thumbnail((1600, 1600), Image.LANCZOS)
                fn = "%s.jpg" % safe(it["title"])
                im.save(os.path.join(folder, fn), quality=90)
                rows.append([label + "/" + fn, it["title"][5:], it["author"], it["license"], it["page"], q])
                print("%-16s %s  (%s)" % (label, fn, it["license"]), flush=True)
            time.sleep(1.0)
    with open(os.path.join(a.out, "CREDITS.csv"), "w", newline="", encoding="utf-8-sig") as f:
        w = csv.writer(f)
        w.writerow(["file", "commons_title", "author", "license", "source_page", "search"])
        w.writerows(rows)
    print("%d photos -> %s" % (len(rows), a.out))


if __name__ == "__main__":
    main()
