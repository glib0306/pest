"""Downloads organism photos for a species classifier (PestClassifier) from iNaturalist research-grade
observations, found through GBIF (the iNaturalist API itself is not used).

Only photos under licences that allow commercial use are taken: CC0 and CC BY (GBIF carries no CC BY-SA
records; CC BY-NC is never used, because GPI is sold). Every photo is listed in CREDITS.csv with its author,
licence and observation link, which CC BY requires.

  python tools/fetch_species_photos.py --availability data/species/availability.json --out data/species/raw
         [--min 40] [--max 80] [--per-observer 3] [--codes APHIGO,NILALU]

- One photo per observation (the first), at most --per-observer photos from one observer, so that one
  person's garden does not dominate a class; observers are kept for a split by observer (study split).
- Photos are the 'small' size by default (at most 240 px on the long side): the network sees every photo at
  224 x 224 anyway, and small photos are about a fifth of the data of 'medium' (500 px, --size medium).
- A photo is kept only if it decodes as an image; files no longer in CREDITS.csv are removed at the end.
- Research grade means the community agreed on the identification; it is not an expert check.
"""
import argparse, csv, json, os, sys, time, urllib.parse, urllib.request, concurrent.futures as cf

UA = {"User-Agent": "GPI-dataset-builder/1.0"}
INAT = "50c9509d-22c7-4a22-a47d-8c48425ef4a7"  # GBIF dataset: iNaturalist research-grade observations
LICENCES = ("CC0_1_0", "CC_BY_4_0")
FIELDS = ["file", "code", "scientific_name", "gbif_id", "observation", "observer", "rights_holder", "licence", "licence_url", "photo_url", "country", "date"]


def get_json(url):
    err = None
    for i in range(4):
        try:
            return json.load(urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=60))
        except Exception as e:  # network hiccups: retry with back-off
            err = e; time.sleep(2 * (i + 1))
    raise err


def get_bytes(url):
    err = None
    for i in range(3):
        try:
            return urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=60).read()
        except Exception as e:
            err = e; time.sleep(2 * (i + 1))
    raise err


def licence_name(url):
    u = (url or "").lower()
    if "publicdomain/zero" in u: return "CC0 1.0"
    if "/by/4.0" in u: return "CC BY 4.0"
    if "/by/3.0" in u: return "CC BY 3.0"
    if "/by/2.0" in u: return "CC BY 2.0"
    return None  # anything else (NC, ND, SA or unknown) is not used


def candidates(key, want, size="small"):
    """Occurrence photos for a GBIF taxon key, CC0 first, then CC BY; one per observation."""
    out = []
    for lic in LICENCES:
        offset = 0
        while len(out) < want * 3 and offset < 3000:
            q = dict(taxonKey=key, datasetKey=INAT, mediaType="StillImage", license=lic, limit=300, offset=offset)
            page = get_json("https://api.gbif.org/v1/occurrence/search?" + urllib.parse.urlencode(q))
            for r in page["results"]:
                media = [m for m in r.get("media", []) if m.get("type") == "StillImage" and m.get("identifier")]
                if not media: continue
                m = media[0]
                ln = licence_name(m.get("license"))
                if not ln: continue
                url = m["identifier"]
                if "inaturalist-open-data" in url or "static.inaturalist.org" in url:
                    url = url.replace("/original.", "/%s." % size)
                out.append(dict(gbif_id=str(r["key"]), observation=r.get("references") or "", observer=r.get("recordedBy") or m.get("rightsHolder") or "",
                                rights_holder=m.get("rightsHolder") or m.get("creator") or r.get("recordedBy") or "", licence=ln,
                                licence_url=m.get("license"), photo_url=url, country=r.get("countryCode") or "", date=(r.get("eventDate") or "")[:10]))
            if page.get("endOfRecords"): break
            offset += 300
    return out


def pick(cands, want, per_observer):
    seen, by_obs, out = set(), {}, []
    for c in cands:
        if c["gbif_id"] in seen: continue
        if by_obs.get(c["observer"], 0) >= per_observer: continue
        seen.add(c["gbif_id"]); by_obs[c["observer"]] = by_obs.get(c["observer"], 0) + 1
        out.append(c)
        if len(out) >= want: break
    return out


def valid_jpeg(path):
    try:
        from PIL import Image
        with Image.open(path) as im:
            im.load()
        return True
    except Exception:
        return False


def fetch_one(row, out_dir, want, per_observer, size, pool):
    code, sci = row["code"], row["sci"]
    d = os.path.join(out_dir, code); os.makedirs(d, exist_ok=True)
    chosen = pick(candidates(row["key"], want, size), want, per_observer)

    def one(c):
        f = os.path.join(d, c["gbif_id"] + ".jpg")
        if os.path.isfile(f) and valid_jpeg(f):
            return c
        try:
            data = get_bytes(c["photo_url"])
        except Exception:
            return None
        if len(data) < 1000 or data[:2] != b"\xff\xd8": return None  # not a JPEG
        with open(f + ".part", "wb") as fh: fh.write(data)
        os.replace(f + ".part", f)
        return c if valid_jpeg(f) else None
    got = [c for c in pool.map(one, chosen) if c]
    return code, [dict(c, file=code + "/" + c["gbif_id"] + ".jpg", code=code, scientific_name=sci) for c in got]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--availability", required=True)
    ap.add_argument("--out", required=True)
    ap.add_argument("--min", type=int, default=40)
    ap.add_argument("--max", type=int, default=80)
    ap.add_argument("--per-observer", type=int, default=3)
    ap.add_argument("--codes", default="")
    ap.add_argument("--workers", type=int, default=4, help="organisms at a time")
    ap.add_argument("--downloads", type=int, default=16, help="photo downloads at a time")
    ap.add_argument("--size", choices=["small", "medium"], default="small")
    a = ap.parse_args()
    rows = [r for r in json.load(open(a.availability, encoding="utf8")) if r.get("key") and r["n"] >= a.min]
    if a.codes: rows = [r for r in rows if r["code"] in set(a.codes.split(","))]
    os.makedirs(a.out, exist_ok=True)
    allc = []
    pool = cf.ThreadPoolExecutor(a.downloads)
    with cf.ThreadPoolExecutor(a.workers) as ex:
        futs = [ex.submit(fetch_one, r, a.out, a.max, a.per_observer, a.size, pool) for r in rows]
        for i, f in enumerate(cf.as_completed(futs), 1):
            try:
                code, cr = f.result()
            except Exception as e:
                print("  failed:", e, flush=True); continue
            allc.extend(cr)
            print("%3d/%d %s: %d photos" % (i, len(rows), code, len(cr)), flush=True)
    pool.shutdown()
    allc.sort(key=lambda c: c["file"])
    if not a.codes:  # remove photos that are no longer chosen (and partial files)
        keep = {os.path.normcase(os.path.join(a.out, c["file"])) for c in allc}
        for root, _, files in os.walk(a.out):
            for f in files:
                p = os.path.join(root, f)
                if (f.endswith(".jpg") or f.endswith(".part")) and os.path.normcase(p) not in keep:
                    os.remove(p)
    with open(os.path.join(a.out, "CREDITS.csv"), "w", newline="", encoding="utf-8") as fh:
        w = csv.DictWriter(fh, FIELDS, extrasaction="ignore"); w.writeheader(); w.writerows(allc)
    print("%d photos of %d organisms -> %s" % (len(allc), len({c['code'] for c in allc}), a.out))


if __name__ == "__main__":
    sys.exit(main())
