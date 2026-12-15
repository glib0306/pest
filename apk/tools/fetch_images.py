#!/usr/bin/env python3
"""Fetches freely licensed photos for crops and varieties from Wikipedia / Wikimedia Commons.

Output:
  app/src/main/assets/img/crop/<code>.jpg          one photo per crop (shown for varieties without their own)
  app/src/main/assets/img/variety/<catalog_id>.jpg  only for cultivars that have their own photo
  app/src/main/assets/img/pest/<code>.jpg          pests, diseases and weeds (lead image of the species article)
  data/images/images.json                           attribution manifest (author, licence, source page)

Rules:
  - Only Public domain, CC0, CC BY and CC BY-SA files hosted on Wikimedia Commons are accepted
    (non-free files that exist only on English Wikipedia are rejected).
  - Crop photo: lead image of the English Wikipedia article in CROP_TITLES, unless CROP_FILES names a
    specific Commons file (used where the lead image is a drawing, map or a poor choice).
  - Variety photo: only when an article about that exact cultivar exists (VARIETY_TITLES overrides, then
    "<name> (<crop>)", "<name>", "<name> (cultivar)"), is not a disambiguation page, and its introduction
    mentions the crop. VARIETY_FILES / VARIETY_REJECT hold the results of the visual review.
  - Organism photo: lead image of the English Wikipedia article named by the scientific name (PEST_TITLES
    overrides), only when the article title contains the genus and it is not a disambiguation page.
  - Images are centre-cropped to 4:3, 640x480 (organisms 400x300), JPEG quality 78 (organisms 74),
    progressive, metadata stripped.

Network use is polite (about one request per second, retries on 429/5xx) and every API answer and download
is cached, so a rerun only fetches what is new. The User-Agent is generic.

Usage:  python tools/fetch_images.py [--cache DIR] [--only crop|variety|pest]
"""
import argparse
import hashlib
import html
import io
import json
import os
import re
import sqlite3
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from datetime import date

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
APK = os.path.dirname(HERE)
SEED_DB = os.path.join(APK, "app", "src", "main", "assets", "db", "gpi_seed.db")
ASSETS = os.path.join(APK, "app", "src", "main", "assets")
MANIFEST = os.path.join(APK, "data", "images", "images.json")
UA = "GPI-image-fetch/1.0 (offline crop app build tool)"
WP_API = "https://en.wikipedia.org/w/api.php"
COMMONS_API = "https://commons.wikimedia.org/w/api.php"
SIZE = (640, 480)

# English Wikipedia article whose lead image represents the crop.
CROP_TITLES = {
    "rice": "Oryza sativa", "wheat": "Wheat", "maize": "Maize", "barley": "Barley", "soybean": "Soybean",
    "cotton": "Gossypium hirsutum", "sugarcane": "Sugarcane", "sorghum": "Sorghum bicolor", "tomato": "Tomato",
    "cucumber": "Cucumber", "cabbage": "Cabbage", "pepper": "Capsicum annuum", "eggplant": "Eggplant",
    "onion": "Onion", "carrot": "Carrot", "lettuce": "Lettuce", "apple": "Apple", "pear": "Pear",
    "citrus": "Orange (fruit)", "grape": "Vitis vinifera", "mango": "Mango", "banana": "Banana",
    "strawberry": "Garden strawberry", "peach": "Peach", "silkworm": "Bombyx mori", "mulberry": "Morus alba",
    "potato": "Potato", "cassava": "Cassava", "sweetpotato": "Sweet potato", "groundnut": "Peanut",
    "beans": "Phaseolus vulgaris", "coffee": "Coffea arabica", "tea": "Camellia sinensis", "rapeseed": "Rapeseed",
    "sunflower": "Helianthus annuus", "tobacco": "Nicotiana tabacum", "okra": "Okra", "garlic": "Garlic",
    "spinach": "Spinach", "cauliflower": "Cauliflower", "pea": "Pea", "watermelon": "Watermelon",
    "papaya": "Papaya", "pineapple": "Pineapple", "coconut": "Coconut", "guava": "Psidium guajava",
    "kiwifruit": "Kiwifruit", "cherry": "Cherry", "blueberry": "Vaccinium corymbosum", "eucalyptus": "Eucalyptus",
    "scotspine": "Pinus tabuliformis", "spruce": "Picea koraiensis", "oak": "Quercus mongolica",
    "ash": "Fraxinus mandshurica", "elm": "Ulmus pumila", "poplar": "Populus", "rubber": "Hevea brasiliensis",
    "rose": "Rose", "chrysanthemum": "Chrysanthemum", "carnation": "Dianthus caryophyllus",
    "gerbera": "Gerbera jamesonii", "tulip": "Tulip", "lily": "Lilium", "orchid": "Phalaenopsis",
    "marigold": "Tagetes erecta", "jasmine": "Jasminum sambac", "gladiolus": "Gladiolus",
    "tasarsilkworm": "Antheraea pernyi", "castor": "Castor bean",
}

# Visual review: specific Commons files replacing an unsuitable lead image ("File:..." titles).
CROP_FILES = {
    "maize": "File:Maiskolben-20170916-RM-170343.jpg",
    "pepper": "File:Chili pepper plant with fruits at Rajbiraj, Saptari, Nepal (2).jpg",
    "peach": "File:Autumn Red peaches.jpg",
    "garlic": "File:Garlic bulbs and cloves.jpg",
    "papaya": "File:Papaya (Carica papaya) tree with green and ripening yellow fruits, India.jpg",
    "cabbage": "File:Cabbage heads - geograph.org.uk - 6071041.jpg",
    "coconut": "File:Coconut Palm plant and fruits from Hawaii.jpg",
    "rapeseed": "File:Field of flowering rapeseed - geograph.org.uk - 7153807.jpg",
    "sugarcane": "File:Sugarcane Field Srirangapatna Karnataka Jul22 R16 06192.jpg",
    "rubber": "File:Tapping a rubber tree in Thailand.JPG",
    "kiwifruit": "File:Kiwi (Actinidia chinensis) 1 Luc Viatour.jpg",
    "apple": "File:Apple tree with red-green fruit above the valley near Merano - 2026-09-24 - DSC00214.jpg",
    "sunflower": "File:Sunflower field - panoramio (11).jpg",
    "gerbera": "File:Gerbera Flowers.jpg",
    "cassava": "File:Harvested Cassava tubers.jpg",
    "rose": "File:Red rose Easton Lodge Gardens walled garden Little Easton Essex England 02.jpg",
    "groundnut": "File:Peanut 9417.jpg",
    "silkworm": "File:Guselena y Gussi -Los gusanos de seda (Bombyx mori) de Javier y Oscar (8880058710).jpg",
}

# Visual review: article titles to try first for a variety (catalog_id -> title).
VARIETY_TITLES = {
    18103: "Nijisseiki pear", 18105: "Ya pear", 18107: "Korla pear", 19005: "Satsuma mandarin", 19102: "Dekopon",
    20002: "Sultana (grape)", 22001: "Grand Nain", 22103: "Pisang Awak", 35102: "Bourbon coffee",
    35104: "Coffea canephora", 44003: "Romanesco broccoli", 45004: "Snap pea", 46104: "Densuke watermelon",
    55103: "Royal Ann cherry", 60004: "Pinus sylvestris var. mongolica", 73102: "Lilium davidii",
    73103: "Lilium brownii", 79105: "Antheraea yamamai",
}
# Visual review: specific Commons files for a variety, and varieties whose automatic match is rejected.
VARIETY_FILES = {}
VARIETY_REJECT = {12102}  # Cheongyang pepper matched "Cheongyang County" (place, not cultivar)

# Words that must appear in a cultivar article's introduction (besides the crop name).
CROP_WORDS = {
    "groundnut": ["peanut", "arachis"], "beans": ["bean", "phaseolus"], "citrus": ["citrus", "mandarin", "orange", "tangor"],
    "scotspine": ["pine", "pinus"], "sweetpotato": ["sweet potato", "ipomoea"], "tasarsilkworm": ["moth", "silk", "antheraea"],
    "silkworm": ["silkworm", "bombyx"], "orchid": ["orchid", "phalaenopsis"], "rubber": ["rubber", "hevea"],
    "maize": ["maize", "corn", "zea"], "kiwifruit": ["kiwi", "actinidia"], "pepper": ["pepper", "capsicum", "chili"],
}

FREE = re.compile(r"^(public domain|pd|cc0|cc[ -]by(-sa)?([ -]\d(\.\d)?)?)", re.I)


class Net:
    def __init__(self, cache):
        self.cache = cache
        os.makedirs(cache, exist_ok=True)
        self.last = 0.0

    def _get(self, url, binary):
        key = hashlib.sha1(url.encode("utf-8")).hexdigest()
        path = os.path.join(self.cache, key + (".bin" if binary else ".json"))
        if os.path.exists(path):
            with open(path, "rb") as f:
                data = f.read()
            return data if binary else json.loads(data.decode("utf-8"))
        tries = 8
        for attempt in range(tries):
            wait = 1.0 - (time.time() - self.last)
            if wait > 0:
                time.sleep(wait)
            self.last = time.time()
            try:
                req = urllib.request.Request(url, headers={"User-Agent": UA})
                with urllib.request.urlopen(req, timeout=60) as r:
                    data = r.read()
                break
            except urllib.error.HTTPError as e:
                if e.code in (429, 500, 502, 503, 504) and attempt < tries - 1:
                    # Honour Retry-After when the server sends one; otherwise back off exponentially.
                    after = e.headers.get("Retry-After") if e.headers else None
                    delay = min(120, int(after)) if after and after.isdigit() else min(120, 2 ** attempt * 3)
                    print("  HTTP %d, retry in %d s: %s" % (e.code, delay, url[:90]), flush=True)
                    time.sleep(delay)
                    continue
                raise
            except urllib.error.URLError as e:
                print("  network error (%s), retrying: %s" % (e.reason, url[:90]), flush=True)
                if attempt < tries - 1:
                    time.sleep(min(120, 2 ** attempt * 3))
                    continue
                raise
        with open(path, "wb") as f:
            f.write(data)
        return data if binary else json.loads(data.decode("utf-8"))

    def api(self, base, **params):
        params.update(format="json", formatversion="2")
        return self._get(base + "?" + urllib.parse.urlencode(sorted(params.items())), False)

    def download(self, url):
        return self._get(url, True)


def article(net, title):
    """Returns {title, image (file name), extract, description, disambiguation} or None."""
    r = net.api(WP_API, action="query", titles=title, redirects=1, prop="pageimages|pageprops|extracts|description",
                piprop="name", exintro=1, explaintext=1, exsentences=4)
    pages = r.get("query", {}).get("pages", [])
    if not pages or pages[0].get("missing") or pages[0].get("invalid"):
        return None
    p = pages[0]
    return {"title": p.get("title"), "image": p.get("pageimage"), "extract": p.get("extract", ""),
            "description": p.get("description", ""), "disambiguation": "disambiguation" in p.get("pageprops", {})}


def commons_file(net, file_name, width=1280):
    """Licence and URLs of a Commons file; None when the file is not on Commons or not free.
    width: thumbnail width asked for (500, 960 and 1280 are standard sizes the servers keep cached)."""
    title = file_name if file_name.startswith("File:") else "File:" + file_name
    r = net.api(COMMONS_API, action="query", titles=title, prop="imageinfo", iiprop="url|extmetadata|size|mime",
                iiurlwidth=str(width))
    pages = r.get("query", {}).get("pages", [])
    if not pages or pages[0].get("missing") or not pages[0].get("imageinfo"):
        return None
    ii = pages[0]["imageinfo"][0]
    meta = ii.get("extmetadata", {})
    val = lambda k: html.unescape(re.sub(r"<[^>]+>", "", (meta.get(k) or {}).get("value", ""))).strip()
    lic = val("LicenseShortName") or val("License")
    if not FREE.match(lic) or val("NonFree").lower() == "true" or "nd" in lic.lower().split("-"):
        return None
    if ii.get("mime") not in ("image/jpeg", "image/png", "image/webp", "image/tiff"):
        return None
    author = re.sub(r"\s+", " ", val("Artist") or val("Credit") or "Unknown")[:120]
    return {"title": pages[0]["title"], "author": author, "license": lic, "license_url": val("LicenseUrl"),
            "source_url": ii.get("descriptionurl"), "thumb": ii.get("thumburl") or ii.get("url"),
            "width": ii.get("width"), "height": ii.get("height")}


PEST_SIZE = (400, 300)
PEST_TITLES = {}   # pest code -> article title, where the scientific name does not lead to the species article
# Visual review: lead images that do not help a user recognise the organism in the field
# (electron micrographs, cultures in dishes, a genome diagram, an unreadable close-up).
PEST_REJECT = {"AGRBTU", "ASPEFL", "BTSOTT", "FUSACU", "MSV000", "PPV000", "PSDMAK", "THRIPL", "VENTIN"}


def save_jpeg(data, out_path, size=SIZE, quality=78):
    im = Image.open(io.BytesIO(data))
    im = im.convert("RGB")
    w, h = im.size
    target = size[0] / size[1]
    if w / h > target:
        nw = int(h * target)
        im = im.crop(((w - nw) // 2, 0, (w - nw) // 2 + nw, h))
    else:
        nh = int(w / target)
        top = max(0, int((h - nh) * 0.45))           # slightly above centre: plants and fruit sit high in most photos
        im = im.crop((0, top, w, top + nh))
    im = im.resize(size, Image.LANCZOS)
    os.makedirs(os.path.dirname(out_path), exist_ok=True)
    im.save(out_path, "JPEG", quality=quality, optimize=True, progressive=True)


def crop_words(code, name, sci):
    words = [name.lower().split(" (")[0], (sci or "").split(" ")[0].lower()]
    return [w for w in words + CROP_WORDS.get(code, []) if w and len(w) > 2]


def variety_article(net, cid, crop, crop_name, sci, vname):
    words = crop_words(crop, crop_name, sci)
    base = vname.split(" (")[0].strip()
    candidates = []
    if cid in VARIETY_TITLES:
        candidates.append(VARIETY_TITLES[cid])
    candidates += ["%s (%s)" % (base, crop_name.lower().split(" (")[0]), base, "%s (cultivar)" % base]
    if vname != base:
        candidates.append(vname)
    aliases = [base] + [x.strip() for x in re.findall(r"\(([^)]*)\)", vname)[0:1] for x in x.split("/")]
    for n, t in enumerate(candidates):
        a = article(net, t)
        if not a or a["disambiguation"] or not a["image"]:
            continue
        text = (a["description"] + " " + a["extract"]).lower()
        # the article must be about this cultivar or species: its title contains the variety name (or an alias
        # given in brackets; reviewed overrides are exempt) and its introduction names the crop
        manual = cid in VARIETY_TITLES and n == 0
        if not manual and not any(al.lower().split(" ")[0] in a["title"].lower() for al in aliases if al):
            continue
        if not any(w in text for w in words):
            continue
        return a
    return None


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--cache", default=os.path.join(os.environ.get("TEMP", "/tmp"), "gpi_image_cache"))
    ap.add_argument("--only", choices=["crop", "variety", "pest"])
    a = ap.parse_args()
    net = Net(a.cache)
    db = sqlite3.connect("file:%s?mode=ro" % SEED_DB.replace("\\", "/"), uri=True)
    crops = db.execute("SELECT code, name, scientific_name FROM crops ORDER BY catalog_no").fetchall()
    varieties = db.execute("SELECT catalog_id, crop_code, name FROM varieties ORDER BY rowid").fetchall()
    crop_info = {c: (n, s) for c, n, s in crops}

    old = {}
    if os.path.exists(MANIFEST):
        with open(MANIFEST, encoding="utf-8") as f:
            for e in json.load(f)["images"]:
                old[(e["kind"], str(e["key"]))] = e
    entries, missing = {}, []

    def store(kind, key, file_title, info, article_title=None):
        rel = "img/%s/%s.jpg" % (kind, key)
        if kind == "pest":
            save_jpeg(net.download(info["thumb"]), os.path.join(ASSETS, rel.replace("/", os.sep)), PEST_SIZE, 74)
        else:
            save_jpeg(net.download(info["thumb"]), os.path.join(ASSETS, rel.replace("/", os.sep)))
        entries[(kind, str(key))] = {
            "kind": kind, "key": key, "file": rel, "title": info["title"], "author": info["author"],
            "license": info["license"], "license_url": info["license_url"], "source_url": info["source_url"],
            "article": article_title}

    if a.only in (None, "crop"):
        for code, name, sci in crops:
            info = None
            art = None
            if code in CROP_FILES:
                info = commons_file(net, CROP_FILES[code])
            else:
                art = article(net, CROP_TITLES.get(code, name))
                if art and art["image"]:
                    info = commons_file(net, art["image"])
            if not info:
                missing.append(("crop", code, name))
                continue
            store("crop", code, info["title"], info, art and art["title"])
            print("crop    %-14s %s  [%s]" % (code, info["title"], info["license"]))
    else:
        entries.update({k: v for k, v in old.items() if k[0] == "crop"})

    if a.only in (None, "variety"):
        for cid, crop, vname in varieties:
            if cid in VARIETY_REJECT:
                continue
            name, sci = crop_info[crop]
            info, art = None, None
            if cid in VARIETY_FILES:
                info = commons_file(net, VARIETY_FILES[cid])
            else:
                art = variety_article(net, cid, crop, name, sci, vname)
                if art:
                    info = commons_file(net, art["image"])
            if info:
                store("variety", cid, info["title"], info, art and art["title"])
                print("variety %-6s %-28s %s -> %s  [%s]" % (cid, vname, art and art["title"], info["title"], info["license"]))
    else:
        entries.update({k: v for k, v in old.items() if k[0] == "variety"})

    if a.only in (None, "pest"):
        pests = db.execute("SELECT code, scientific_name FROM pests ORDER BY code").fetchall()
        for code, sci in pests:
            name = (sci or "").replace("'", "").replace('"', "").strip()
            if code in PEST_REJECT:
                missing.append(("pest", code, name + " (rejected in review)"))
                continue
            genus = name.replace("Candidatus ", "").split(" ")[0].lower()
            try:
                art = article(net, PEST_TITLES.get(code, name))
            except Exception:
                art = None
            if not art or art["disambiguation"] or not art["image"] or genus not in art["title"].lower():
                missing.append(("pest", code, name))
                continue
            info = commons_file(net, art["image"], 500)   # a cached 500 px thumbnail; the stored photo is 400x300
            if not info:
                missing.append(("pest", code, name))
                continue
            store("pest", code, info["title"], info, art["title"])
            print("pest    %-14s %s  [%s]" % (code, info["title"], info["license"]), flush=True)
    else:
        entries.update({k: v for k, v in old.items() if k[0] == "pest"})

    # remove variety files that are no longer accepted
    vdir = os.path.join(ASSETS, "img", "variety")
    if os.path.isdir(vdir):
        keep = {e["file"].split("/")[-1] for k, e in entries.items() if k[0] == "variety"}
        for fn in os.listdir(vdir):
            if fn not in keep:
                os.remove(os.path.join(vdir, fn))
    # remove organism files that are no longer accepted
    pdir = os.path.join(ASSETS, "img", "pest")
    if os.path.isdir(pdir):
        keep = {e["file"].split("/")[-1] for k, e in entries.items() if k[0] == "pest"}
        for fn in os.listdir(pdir):
            if fn not in keep:
                os.remove(os.path.join(pdir, fn))

    images = sorted(entries.values(), key=lambda e: (e["kind"], str(e["key"]).zfill(8)))
    os.makedirs(os.path.dirname(MANIFEST), exist_ok=True)
    with open(MANIFEST, "w", encoding="utf-8", newline="\n") as f:
        json.dump({"generated": date.today().isoformat(), "source": "Wikimedia Commons via tools/fetch_images.py",
                   "images": images}, f, ensure_ascii=False, indent=1)
    total = sum(os.path.getsize(os.path.join(ASSETS, e["file"])) for e in images)
    print("\n%d crop photos, %d variety photos, %d organism photos, %.1f MB" % (
        sum(1 for e in images if e["kind"] == "crop"), sum(1 for e in images if e["kind"] == "variety"),
        sum(1 for e in images if e["kind"] == "pest"), total / 1e6))
    for m in missing:
        print("missing:", *m)


if __name__ == "__main__":
    main()
