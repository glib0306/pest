"""Builds QR/generator/catalog.json (crops + varieties with license catalog IDs and licence prices) from the app's reference database.

The source is apk/app/src/main/assets/db/gpi_seed.db, the same SQLite file the app ships, so the catalog IDs
the generator offers are exactly the ones the app knows. Run after rebuilding that file
(python apk/tools/build_seed_db.py), then rebuild the generator (see QR/README.md).
"""
import json
import os
import sqlite3

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
SEED = os.path.join(ROOT, "apk", "app", "src", "main", "assets", "db", "gpi_seed.db")
OUT = os.path.join(os.path.dirname(HERE), "generator", "catalog.json")


def main():
    db = sqlite3.connect("file:%s?mode=ro" % SEED.replace("\\", "/"), uri=True)
    version = db.execute("SELECT value FROM meta WHERE key='seed_label'").fetchone()[0]
    out, total, currencies = [], 0, set()
    for code, cat, name in db.execute("SELECT code, category, name FROM crops ORDER BY category, name").fetchall():
        vs = [{"id": cid, "name": vname, "kind": kind or "", "price": price}
              for cid, vname, kind, price, cur in db.execute("SELECT catalog_id, name, variety_type, licence_price, licence_currency "
                                                             "FROM varieties WHERE crop_code=? ORDER BY rowid", (code,))]
        currencies.update(cur for _, _, _, _, cur in db.execute("SELECT 0, 0, 0, 0, licence_currency FROM varieties WHERE crop_code=?", (code,)))
        total += len(vs)
        out.append({"code": code, "cat": cat, "name": name, "varieties": vs})
    db.close()
    if len(currencies) != 1 or None in currencies:
        raise SystemExit("every variety needs a licence price in one currency (found %r); see apk/data/seed/prices.json" % sorted(map(str, currencies)))
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", encoding="utf-8", newline="\n") as f:
        json.dump({"source": "apk assets/db/gpi_seed.db " + version, "currency": currencies.pop(), "crops": out}, f, ensure_ascii=False, indent=1)
    print("catalog: %d crops, %d varieties -> %s" % (len(out), total, OUT))


if __name__ == "__main__":
    main()
