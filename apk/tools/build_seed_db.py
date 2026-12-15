#!/usr/bin/env python3
"""Builds the GPI reference database (app/src/main/assets/db/gpi_seed.db) from the curated JSON in data/seed/.

The APK ships this one SQLite file instead of JSON. It also holds its version label (meta.seed_label) and the
merge script (meta.merge_sql, copied from tools/seed_merge.sql). After an install or update the app attaches the
file; when the label differs from app_settings.seed_version it runs the merge script, which adds and refreshes
reference data without touching user records.

The seed tables use natural keys (crop code, pest code, variety catalog ID) instead of row IDs, so the
merge can map them onto an existing database. Text is prepared here exactly as the app shows it.

Usage:  python tools/build_seed_db.py [--version 4.2.0] [--date 2026-12-11]
"""
import argparse
import json
import os
import sqlite3
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
APK = os.path.dirname(HERE)
SRC = os.path.join(APK, "data", "seed")
OUT_DIR = os.path.join(APK, "app", "src", "main", "assets", "db")
ASSETS = os.path.join(APK, "app", "src", "main", "assets")
IMAGES = os.path.join(APK, "data", "images", "images.json")   # written by tools/fetch_images.py

MERGE_SQL = os.path.join(HERE, "seed_merge.sql")
SEED_FORMAT = 4   # PRAGMA user_version of the seed file; bump when its table layout changes

SCHEMA = """
CREATE TABLE meta(key TEXT PRIMARY KEY, value TEXT);
CREATE TABLE crops(code TEXT PRIMARY KEY, catalog_no INTEGER, name TEXT NOT NULL, scientific_name TEXT, family TEXT,
  category TEXT NOT NULL, subcategory TEXT, origin TEXT, season TEXT, overview TEXT, emoji TEXT, name_zh TEXT);
CREATE TABLE varieties(catalog_id INTEGER PRIMARY KEY, crop_code TEXT NOT NULL REFERENCES crops(code), name TEXT NOT NULL,
  variety_type TEXT, origin TEXT, notes TEXT, source TEXT, licence_price REAL, licence_currency TEXT);
CREATE TABLE crop_stages(crop_code TEXT REFERENCES crops(code), category TEXT, stage_order INTEGER, name TEXT NOT NULL);
CREATE TABLE pests(code TEXT PRIMARY KEY, regions TEXT, eppo_code TEXT, action_threshold TEXT, countries TEXT, quarantine TEXT,
  scientific_name TEXT NOT NULL, authority TEXT, category TEXT NOT NULL, order_name TEXT, family TEXT, tags TEXT, overview TEXT,
  identification TEXT, lifecycle_summary TEXT, distribution TEXT, seasonal TEXT, environment TEXT, damage TEXT, monitoring TEXT,
  prevention TEXT, sources TEXT, verification_status TEXT, last_updated TEXT);
CREATE TABLE pest_taxonomy(pest_code TEXT NOT NULL REFERENCES pests(code), rank TEXT NOT NULL, name TEXT NOT NULL, rank_order INTEGER);
CREATE TABLE pest_names(pest_code TEXT NOT NULL REFERENCES pests(code), name TEXT NOT NULL, language TEXT, is_primary INTEGER);
CREATE TABLE pest_synonyms(pest_code TEXT NOT NULL REFERENCES pests(code), name TEXT NOT NULL, kind TEXT NOT NULL, note TEXT,
  source TEXT NOT NULL);
CREATE TABLE pest_hosts(pest_code TEXT NOT NULL REFERENCES pests(code), host_name TEXT NOT NULL, host_status TEXT);
CREATE TABLE pest_lifecycle(pest_code TEXT NOT NULL REFERENCES pests(code), stage_order INTEGER, stage TEXT NOT NULL, description TEXT);
CREATE TABLE pest_symptoms(pest_code TEXT NOT NULL REFERENCES pests(code), plant_part TEXT, symptom TEXT NOT NULL);
CREATE TABLE control_methods(pest_code TEXT NOT NULL REFERENCES pests(code), method_type TEXT NOT NULL, title TEXT, description TEXT NOT NULL,
  region TEXT, evidence_source TEXT, effectiveness TEXT, environmental_impact TEXT, human_safety TEXT, resistance_mgmt TEXT, restrictions TEXT);
CREATE TABLE prediction_models(pest_code TEXT NOT NULL REFERENCES pests(code), name TEXT, param TEXT NOT NULL, min_v REAL, max_v REAL,
  weight REAL, description TEXT, source TEXT);
CREATE TABLE pest_search(pest_code TEXT PRIMARY KEY REFERENCES pests(code), sci TEXT, names TEXT, category TEXT, taxonomy TEXT, hosts TEXT,
  symptoms TEXT, damage TEXT, distribution TEXT, seasonal TEXT);
CREATE TABLE knowledge_docs(title TEXT PRIMARY KEY, category TEXT, body TEXT, source TEXT);
CREATE TABLE data_sources(code TEXT PRIMARY KEY, name TEXT, url TEXT, license TEXT, notes TEXT);
CREATE TABLE variety_reactions(catalog_id INTEGER NOT NULL REFERENCES varieties(catalog_id), pest_code TEXT NOT NULL REFERENCES pests(code),
  reaction TEXT NOT NULL, note TEXT, source TEXT);
CREATE TABLE media(kind TEXT NOT NULL, key TEXT NOT NULL, file TEXT NOT NULL, title TEXT, author TEXT, license TEXT,
  license_url TEXT, source_url TEXT, PRIMARY KEY(kind, key));
CREATE INDEX idx_s_var_crop ON varieties(crop_code);
CREATE INDEX idx_s_tax ON pest_taxonomy(pest_code);
CREATE INDEX idx_s_names ON pest_names(pest_code);
CREATE INDEX idx_s_hosts ON pest_hosts(pest_code);
CREATE INDEX idx_s_life ON pest_lifecycle(pest_code);
CREATE INDEX idx_s_sym ON pest_symptoms(pest_code);
CREATE INDEX idx_s_ctrl ON control_methods(pest_code);
CREATE INDEX idx_s_pred ON prediction_models(pest_code);
"""

# Generic development stages by crop category, plus crop-specific ones (sericulture).
STAGES_BY_CATEGORY = [
    ("crop", ["Seedling / emergence", "Vegetative (tillering / leaf growth)", "Stem elongation", "Flowering / heading", "Grain or boll filling", "Maturity / harvest"]),
    ("vegetable", ["Nursery / seedling", "Transplanting / establishment", "Vegetative growth", "Flowering", "Fruiting / head or bulb formation", "Harvest"]),
    ("fruit", ["Dormancy", "Bud break", "Flowering", "Fruit set", "Fruit development", "Harvest", "Post-harvest"]),
    ("tree", ["Seed / nursery", "Planting / establishment", "Sapling", "Pole stage", "Mature stand", "Harvest / rotation"]),
    ("flower", ["Propagation (seed, cutting, bulb)", "Vegetative growth", "Bud formation", "Flowering", "Harvest (cut flowers)", "Post-harvest"]),
]
STAGES_BY_CROP = [
    ("silkworm", "sericulture", ["Egg (incubation)", "1st instar", "2nd instar", "3rd instar", "4th instar", "5th instar", "Spinning", "Pupa", "Moth"]),
    ("mulberry", "sericulture", ["Pruning", "Sprouting", "Shoot growth", "Leaf harvest"]),
]

CONTROL_TYPES = [("Biological", "bio"), ("Cultural", "cult"), ("Physical", "phys"), ("Mechanical", "mech"), ("Chemical", "chem"), ("IPM", "ipm")]
RANKS = ["Kingdom", "Phylum", "Class", "Order", "Family", "Genus"]


SYNONYM_KINDS = ("former", "synonym", "anamorph", "teleomorph", "literature")
ACCEPTED_LICENCES = {"Public domain", "CC0", "CC0 1.0", "CC BY", "CC BY-SA"}


def jsplit(s, sep):
    """Java String.split for a literal separator: trailing empty strings are removed."""
    if s == "":
        return [""]
    parts = s.split(sep)
    while parts and parts[-1] == "":
        parts.pop()
    return parts


def opt(o, key, default=""):
    v = o.get(key, default)
    return default if v is None else str(v)


def load(name):
    with open(os.path.join(SRC, name + ".json"), encoding="utf-8") as f:
        return json.load(f)


def catalog_id(crop_no, index, x):
    """Explicit catalog ID (5th element) since seed 4.0.0; older seeds used the position. IDs never change once issued."""
    return int(x[4]) if len(x) > 4 and x[4] is not None else crop_no * 1000 + index + 1


def control_row(code, kind, text, src):
    impact, safety, resistance, restrictions = "Low.", "Low risk.", None, None
    if kind == "Chemical":
        impact = "Depends on product. Check the national label."
        safety = "Follow the registered label: PPE, re-entry interval and pre-harvest interval."
        resistance = "Rotate IRAC/FRAC mode-of-action groups; do not repeat a group on consecutive generations."
        restrictions = "Use only products registered in your country for this crop and pest."
    elif kind == "Biological":
        impact = "Low. Conserves natural enemies."
    return (code, kind, kind + " control", text, "General. Check applicability for your region.", src,
            "Varies with conditions; record your field results in GPI.", impact, safety, resistance, restrictions)


def price_list():
    """prices.json: the most specific entry wins (variety > crop > category > default)."""
    p = load("prices")
    cur = str(p.get("currency") or "").strip()
    if not cur:
        sys.exit("prices.json: currency is missing")
    def price(cid, code, cat):
        for table, key in (("variety", str(cid)), ("crop", code), ("category", cat)):
            v = (p.get(table) or {}).get(key)
            if v is not None:
                break
        else:
            v = p.get("default")
        if v is None or float(v) < 0:
            sys.exit("prices.json: no valid price for variety %s (%s)" % (cid, code))
        return round(float(v), 2)
    return price, cur


def build(out_path, version, date):
    if os.path.exists(out_path):
        os.remove(out_path)
    db = sqlite3.connect(out_path)
    db.executescript(SCHEMA)
    db.execute("PRAGMA user_version=%d" % SEED_FORMAT)
    ins = lambda table, row: db.execute("INSERT INTO %s VALUES(%s)" % (table, ",".join("?" * len(row))), row)

    # ---- crops and varieties
    crops = load("crops")
    price, currency = price_list()
    variety_by_name = {}
    for o in crops:
        code, no = o["code"], int(o["no"])
        ins("crops", (code, no, o["name"], opt(o, "sci"), opt(o, "family"), o["cat"], opt(o, "sub"), opt(o, "origin"),
                      opt(o, "season"), opt(o, "overview"), opt(o, "emoji", "\U0001F331"), opt(o, "zh")))
        for j, x in enumerate(o.get("varieties") or []):
            cid = catalog_id(no, j, x)
            g = lambda i: str(x[i]) if len(x) > i and x[i] is not None else ""
            ins("varieties", (cid, code, str(x[0]), str(x[1]), g(2), g(3), "GPI seed catalog " + date,
                               price(cid, code, o["cat"]), currency))
            variety_by_name.setdefault((code, str(x[0])), cid)   # first match, as the app looked it up

    for cat, names in STAGES_BY_CATEGORY:
        for i, n in enumerate(names):
            ins("crop_stages", (None, cat, i + 1, n))
    crop_codes = {o["code"] for o in crops}
    for code, cat, names in STAGES_BY_CROP:
        if code in crop_codes:
            for i, n in enumerate(names):
                ins("crop_stages", (code, cat, i + 1, n))

    # ---- pests, diseases and weeds
    pests = load("pests")
    # other scientific names (DEC-68): only names stated in the organism's own reference text, each with its source
    synonyms = {}
    for x in load("synonyms")["rows"]:
        if x[2] not in SYNONYM_KINDS or not x[1].strip() or not x[4].strip():
            sys.exit("synonym row needs a name, a kind (%s) and a source: %r" % ("|".join(SYNONYM_KINDS), x))
        synonyms.setdefault(x[0], []).append(x)
    unknown = set(synonyms) - {o["code"] for o in pests}
    if unknown:
        sys.exit("synonyms for unknown organisms: %s" % ", ".join(sorted(unknown)))
    for o in pests:
        code = o["code"]
        ins("pests", (code, opt(o, "regions"), opt(o, "eppo"), opt(o, "threshold"), opt(o, "countries"), opt(o, "quarantine"),
                      o["sci"], opt(o, "auth"), o["cat"], opt(o, "order"), opt(o, "family"), opt(o, "tags"), opt(o, "overview"),
                      opt(o, "id"), opt(o, "life"), opt(o, "dist"), opt(o, "season"), opt(o, "env"), opt(o, "damage"),
                      opt(o, "monitor"), opt(o, "prevent"), opt(o, "src"), "draft", date))
        tax = jsplit(opt(o, "tax"), "|")
        for r, t in enumerate(tax[:len(RANKS)]):
            if t.strip():
                ins("pest_taxonomy", (code, RANKS[r], t.strip(), r))
        for n, name in enumerate(jsplit(opt(o, "names"), "|")):
            if name.strip():
                ins("pest_names", (code, name.strip(), "en", 1 if n == 0 else 0))
        for n, name in enumerate(jsplit(opt(o, "zh"), "|")):
            if name.strip():
                ins("pest_names", (code, name.strip(), "zh", 1 if n == 0 else 0))
        for x in synonyms.get(code, []):
            ins("pest_synonyms", (code, x[1].strip(), x[2], x[3].strip(), x[4].strip()))
        host_text = []
        for h in jsplit(opt(o, "hosts"), "|"):
            if not h.strip():
                continue
            p = jsplit(h, ":")
            name = p[0].strip()
            ins("pest_hosts", (code, name, "major" if len(p) > 1 and p[1] == "M" else "minor"))
            host_text.append(name + " ")
        for s, part in enumerate(jsplit(opt(o, "stages"), "|")):
            if part.strip():
                p = part.split("=", 1)
                ins("pest_lifecycle", (code, s, p[0].strip(), p[1].strip() if len(p) > 1 else ""))
        sym_text = []
        for s in jsplit(opt(o, "symptoms"), "|"):
            if not s.strip():
                continue
            p = s.split("=", 1)
            ins("pest_symptoms", (code, p[0].strip(), p[1].strip() if len(p) > 1 else p[0].strip()))
            sym_text.append(s + " ")
        src = opt(o, "src")
        for kind, key in CONTROL_TYPES:
            text = opt(o, key)
            if text.strip():
                ins("control_methods", control_row(code, kind, text, src))
        for x in o.get("risk") or []:
            weight = float(x[3]) if len(x) > 3 and x[3] is not None else 1.0
            ins("prediction_models", (code, "Draft environmental rule", str(x[0]), float(x[1]), float(x[2]), weight,
                                      opt(o, "rnote"), "Qualitative summary of general literature. DRAFT, not validated."))
        ins("pest_search", (code, o["sci"],
                            opt(o, "names").replace("|", " ") + " " + opt(o, "zh").replace("|", " ") + " " + opt(o, "tags")
                            + "".join(" " + x[1] for x in synonyms.get(code, [])),
                            o["cat"], "".join(t + " " for t in tax), "".join(host_text), "".join(sym_text),
                            opt(o, "damage") + " " + opt(o, "id"), opt(o, "dist"), opt(o, "season") + " " + opt(o, "env")))

    # ---- library, sources, variety reactions
    for o in load("knowledge"):
        db.execute("INSERT OR IGNORE INTO knowledge_docs VALUES(?,?,?,?)", (o["title"], opt(o, "cat"), o["body"], opt(o, "src")))
    for o in load("sources"):
        db.execute("INSERT OR IGNORE INTO data_sources VALUES(?,?,?,?,?)",
                   (o["code"], o["name"], opt(o, "url"), opt(o, "license"), opt(o, "notes")))
    pest_codes = {o["code"] for o in pests}
    skipped = 0
    for x in load("reactions"):
        cid = variety_by_name.get((x[0], x[1]))
        if cid is None or x[2] not in pest_codes:
            skipped += 1
            continue
        g = lambda i: str(x[i]) if len(x) > i and x[i] is not None else ""
        ins("variety_reactions", (cid, x[2], str(x[3]), g(4), g(5)))

    # ---- reference photos (only files that are bundled, and only for crops, varieties and organisms in this seed)
    crop_codes = {r[0] for r in db.execute("SELECT code FROM crops")}
    pest_codes = {r[0] for r in db.execute("SELECT code FROM pests")}
    var_ids = {str(r[0]) for r in db.execute("SELECT catalog_id FROM varieties")}
    if os.path.exists(IMAGES):
        with open(IMAGES, encoding="utf-8") as f:
            for e in json.load(f)["images"]:
                key = str(e["key"])
                known = {"crop": crop_codes, "variety": var_ids, "pest": pest_codes}.get(e["kind"], set())
                known = key in known
                if not known or not os.path.isfile(os.path.join(ASSETS, e["file"].replace("/", os.sep))):
                    continue
                if e["license"] not in ACCEPTED_LICENCES and not e["license"].startswith(("CC BY ", "CC BY-SA ")):
                    sys.exit("photo %s has a licence GPI cannot ship: %s" % (e["file"], e["license"]))
                ins("media", (e["kind"], key, e["file"], e.get("title", ""), e.get("author", ""), e["license"],
                              e.get("license_url", ""), e.get("source_url", "")))

    label = "%s (%s)" % (version, date)
    counts = {t: db.execute("SELECT COUNT(*) FROM " + t).fetchone()[0]
              for t in ("crops", "varieties", "crop_stages", "pests", "pest_names", "pest_synonyms", "pest_hosts", "prediction_models",
                        "control_methods", "knowledge_docs", "data_sources", "variety_reactions", "media")}
    meta = {"seed_version": version, "seed_date": date, "seed_label": label, "seed_format": str(SEED_FORMAT),
            "reactions_skipped": str(skipped)}
    meta.update({"count_" + k: str(v) for k, v in counts.items()})
    with open(MERGE_SQL, "r", encoding="utf-8") as f:
        meta["merge_sql"] = f.read().replace("\r\n", "\n")
    db.executemany("INSERT INTO meta VALUES(?,?)", sorted(meta.items()))

    bad = db.execute("PRAGMA foreign_key_check").fetchall()
    if bad:
        sys.exit("foreign key errors in seed: %r" % bad[:5])
    db.commit()
    db.execute("VACUUM")
    db.close()
    return label, counts, skipped


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--version", default="4.6.0", help="reference data version")
    ap.add_argument("--date", default="2026-12-15", help="date stamped on seeded records (YYYY-MM-DD)")
    ap.add_argument("--out", default=os.path.join(OUT_DIR, "gpi_seed.db"))
    a = ap.parse_args()
    os.makedirs(os.path.dirname(a.out), exist_ok=True)
    label, counts, skipped = build(a.out, a.version, a.date)
    old_version = os.path.join(os.path.dirname(a.out), "gpi_seed.version")   # no longer used: the label is inside the db
    if os.path.exists(old_version):
        os.remove(old_version)
    print("built %s  (%s, %.0f KB)" % (a.out, label, os.path.getsize(a.out) / 1024))
    for k, v in counts.items():
        print("  %-18s %6d" % (k, v))
    if skipped:
        print("  reactions skipped (unknown variety or organism): %d" % skipped)


if __name__ == "__main__":
    main()
