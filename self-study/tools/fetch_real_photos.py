#!/usr/bin/env python3
"""Downloads freely licensed REAL leaf photos for training and testing the LeafSymptom model.

  python tools/fetch_real_photos.py --out data/real/raw                       # PlantDoc + Wikimedia Commons
  python tools/fetch_real_photos.py --out data/real/raw --sources plantdoc
  python tools/fetch_real_photos.py --out data/real/raw --exclude ../GPI_test_photos   # keep a test set independent

Sources and the label of each source class are in labels/real_sources.json:
  - PlantDoc (CC BY 4.0): real-world photos of 13 crops, by disease. Only classes whose typical symptom is one of
    the six labels are used; the others are listed there with the reason.
  - Wikimedia Commons: search results for the labels PlantDoc lacks (chewing holes, not a leaf) and more chlorosis
    and powdery mildew. Only public domain, CC0, CC BY and CC BY-SA JPEG files.
Labels come from the source class or search, not from a look at each photo. Review the folders before training
(tools/contact_sheet.py) and move or delete wrong photos.

Each photo is scaled to at most 1600 px, saved as <out>/<label>/<name>.jpg and listed in <out>/CREDITS.csv with
source, author, licence and link, as the licences require. Files already there are skipped, so the tool can be
re-run after an interruption. Polite network use: one request at a time, a pause between requests, a generic
User-Agent.
"""
import argparse
import csv
import hashlib
import io
import json
import os
import re
import sys
import time
import urllib.parse
import urllib.request
from concurrent.futures import ThreadPoolExecutor

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import fetch_test_photos as commons  # noqa: E402  (Wikimedia Commons search with the licence filter)

UA = "GPI-selfstudy-fetch/1.0 (offline plant protection research tool)"
SOURCES = os.path.normpath(os.path.join(HERE, "..", "labels", "real_sources.json"))
HEAD = ["file", "label", "source", "source_class", "title", "author", "license", "link"]
MAX_SIDE = 960   # a standard Wikimedia thumbnail size: served from cache, far faster than odd sizes


def http(url, tries=3, timeout=30):
    for k in range(tries):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": UA})
            with urllib.request.urlopen(req, timeout=timeout) as r:
                return r.read()
        except Exception as e:
            code = getattr(e, "code", None)
            if code in (403, 404):
                return None
            # 429: the server asks us to slow down; honour Retry-After (capped) instead of giving up quickly
            after = e.headers.get("Retry-After") if code == 429 and getattr(e, "headers", None) else None
            time.sleep(min(20, int(after)) if after and after.isdigit() else 3 * 2 ** k)
    return None


def save_jpeg(data, path):
    try:
        im = Image.open(io.BytesIO(data))
        im.load()
        im = im.convert("RGB")
    except Exception:
        return False
    if min(im.size) < 128:
        return False
    im.thumbnail((MAX_SIDE, MAX_SIDE), Image.LANCZOS)
    im.save(path, quality=90)
    return True


def safe(s):
    return re.sub(r"[^A-Za-z0-9]+", "_", s).strip("_")


class Credits(object):
    def __init__(self, out):
        self.path = os.path.join(out, "CREDITS.csv")
        self.rows = {}
        if os.path.exists(self.path):
            with open(self.path, encoding="utf-8-sig") as f:
                for r in csv.DictReader(f):
                    self.rows[r["file"]] = r

    def add(self, **r):
        self.rows[r["file"]] = r

    def has_link(self):
        return set(r["link"] for r in self.rows.values())

    def write(self):
        with open(self.path, "w", newline="", encoding="utf-8-sig") as f:
            w = csv.DictWriter(f, HEAD)
            w.writeheader()
            for k in sorted(self.rows):
                w.writerow(self.rows[k])


def plantdoc(cfg, out, cred, limit):
    tree = json.loads(http("https://api.github.com/repos/%s/git/trees/%s?recursive=1" % (cfg["repo"], cfg["branch"])) or b"{}")
    if not tree.get("tree"):
        raise SystemExit("PlantDoc file list could not be read from GitHub.")
    done = cred.has_link()
    per = {}
    n_new = 0
    for t in tree["tree"]:
        parts = t["path"].split("/")
        if t["type"] != "blob" or len(parts) != 3 or parts[0] not in ("train", "test"):
            continue
        cls = parts[1]
        label = cfg["classes"].get(cls)
        if not label:
            continue
        per[cls] = per.get(cls, 0) + 1
        if limit and per[cls] > limit:
            continue
        link = "https://github.com/%s/blob/%s/%s" % (cfg["repo"], cfg["branch"], urllib.parse.quote(t["path"]))
        if link in done:
            continue
        raw = "https://raw.githubusercontent.com/%s/%s/%s" % (cfg["repo"], cfg["branch"], urllib.parse.quote(t["path"]))
        data = http(raw)
        time.sleep(0.2)
        if not data:
            print("  failed %s" % t["path"], flush=True)
            continue
        name = "pd_%s_%s.jpg" % (safe(cls)[:30], hashlib.sha1(t["path"].encode("utf-8")).hexdigest()[:10])
        os.makedirs(os.path.join(out, label), exist_ok=True)
        if not save_jpeg(data, os.path.join(out, label, name)):
            print("  unreadable %s" % t["path"], flush=True)
            continue
        cred.add(file=label + "/" + name, label=label, source="PlantDoc", source_class=cls, title=parts[2],
                 author=cfg["credit"], license=cfg["license"], link=link)
        n_new += 1
        if n_new % 100 == 0:
            print("  PlantDoc: %d new photos" % n_new, flush=True)
            cred.write()
    cred.write()
    print("PlantDoc: %d new photos" % n_new, flush=True)


def commons_search(q, offset):
    params = {"action": "query", "generator": "search", "gsrsearch": q + " filetype:bitmap", "gsrnamespace": 6,
              "gsrlimit": 50, "gsroffset": offset, "prop": "imageinfo", "iiprop": "url|mime|size|extmetadata",
              "iiurlwidth": MAX_SIDE}
    # "search is too busy" is an answer, not an empty result: wait and ask again instead of counting 0 photos
    for k in range(6):
        d = commons.get(params)
        err = (d.get("error") or {}).get("code", "")
        if "too-busy" not in err and "ratelimited" not in err:
            break
        print("  search busy, waiting %d s" % (20 * (k + 1)), flush=True)
        time.sleep(20 * (k + 1))
    if d.get("error"):
        print("  search failed: %s" % d["error"].get("code"), flush=True)
    pages = sorted(d.get("query", {}).get("pages", []), key=lambda p: p.get("index", 99))
    out = []
    for p in pages:
        ii = (p.get("imageinfo") or [{}])[0]
        meta = ii.get("extmetadata", {})
        lic = commons.text(meta, "LicenseShortName")
        if ii.get("mime") != "image/jpeg" or min(ii.get("width", 0), ii.get("height", 0)) < 400 or not commons.FREE.match(lic):
            continue
        out.append({"title": p["title"], "url": ii.get("thumburl") or ii["url"], "page": ii.get("descriptionurl", ""),
                    "license": lic, "author": commons.text(meta, "Artist")[:120] or "unknown"})
    return out, "continue" in d


def wikimedia(cfg, out, cred, per_query, skip_titles, only=None, max_results=150, workers=4):
    done = cred.has_link()
    seen = set(skip_titles) | set(r["title"] for r in cred.rows.values())
    for label, qs in cfg["queries"].items():
        if only and label not in only:
            continue
        os.makedirs(os.path.join(out, label), exist_ok=True)
        for q in qs:
            got, offset = 0, 0
            while got < per_query and offset < max_results:
                hits, more = commons_search(q, offset)
                time.sleep(1.0)
                offset += 50
                todo = []
                for it in hits:
                    title = it["title"][5:] if it["title"].startswith("File:") else it["title"]
                    if title in seen or it["page"] in done:
                        continue
                    seen.add(title)
                    todo.append((it, title))
                # a few downloads at a time help on a slow link; use --workers 1 when the server answers 429 (too many requests)
                with ThreadPoolExecutor(workers) as pool:
                    fetched = list(pool.map(lambda t: http(t[0]["url"]), todo[:max(0, per_query - got) + 8]))
                for (it, title), data in zip(todo, fetched):
                    if not data:
                        continue
                    name = "wc_%s.jpg" % commons.safe(it["title"])
                    if not save_jpeg(data, os.path.join(out, label, name)):
                        continue
                    cred.add(file=label + "/" + name, label=label, source="Wikimedia Commons", source_class=q,
                             title=title, author=it["author"], license=it["license"], link=it["page"])
                    got += 1
                    if got >= per_query:
                        break
                if not more:
                    break
            print("Commons %-16s %-32s %d" % (label, q, got), flush=True)
            cred.write()


def main():
    try:
        sys.stdout.reconfigure(errors="replace")
    except AttributeError:
        pass
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--out", required=True)
    ap.add_argument("--sources", nargs="+", default=["plantdoc", "commons"], choices=["plantdoc", "commons"])
    ap.add_argument("--per-query", type=int, default=25, help="Commons photos per search")
    ap.add_argument("--limit", type=int, default=0, help="PlantDoc photos per class (0: all)")
    ap.add_argument("--labels", nargs="*", help="Commons: only these labels")
    ap.add_argument("--max-results", type=int, default=150, help="Commons: search results looked at per search")
    ap.add_argument("--workers", type=int, default=4, help="Commons: parallel downloads (1 when rate-limited)")
    ap.add_argument("--config", default=SOURCES, help="sources file (default labels/real_sources.json; labels/crop_sources.json for crops)")
    ap.add_argument("--exclude", nargs="*", default=[],
                    help="folders with a CREDITS.csv (e.g. ../GPI_test_photos): their Commons files are not downloaded")
    a = ap.parse_args()
    with open(a.config, encoding="utf-8") as f:
        cfg = json.load(f)
    os.makedirs(a.out, exist_ok=True)
    cred = Credits(a.out)
    skip = set()
    for folder in a.exclude:
        p = os.path.join(folder, "CREDITS.csv")
        if os.path.exists(p):
            with open(p, encoding="utf-8-sig") as f:
                for r in csv.DictReader(f):
                    skip.add(r.get("commons_title") or r.get("title") or "")
    if "plantdoc" in a.sources:
        plantdoc(cfg["plantdoc"], a.out, cred, a.limit)
    if "commons" in a.sources:
        wikimedia(cfg["commons"], a.out, cred, a.per_query, skip, a.labels, a.max_results, a.workers)
    counts = {}
    for r in cred.rows.values():
        counts[r["label"]] = counts.get(r["label"], 0) + 1
    print("Total: " + ", ".join("%s %d" % kv for kv in sorted(counts.items())))


if __name__ == "__main__":
    main()
