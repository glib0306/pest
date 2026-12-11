"""Builds QR/generator/catalog.json (crops + varieties with license catalog IDs) from the app's seed data.

The catalog IDs must match Seed.catalogId() in the app: the 5th element of a variety entry when present,
otherwise cropNo * 1000 + index + 1. Run after changing apk/app/src/main/assets/seed/crops.json, then rebuild
the generator (see QR/README.md).
"""
import json, os

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
SEED = os.path.join(ROOT, "apk", "app", "src", "main", "assets", "seed", "crops.json")
OUT = os.path.join(os.path.dirname(HERE), "generator", "catalog.json")


def main():
    crops = json.load(open(SEED, encoding="utf-8"))
    out, ids = [], set()
    for c in sorted(crops, key=lambda c: (c.get("cat", ""), c.get("name", ""))):
        vs = []
        for j, v in enumerate(c.get("varieties") or []):
            cid = int(v[4]) if len(v) > 4 and v[4] is not None else c["no"] * 1000 + j + 1
            if cid in ids:
                raise SystemExit("duplicate catalog id %s (%s)" % (cid, v[0]))
            ids.add(cid)
            vs.append({"id": cid, "name": v[0], "kind": v[1] if len(v) > 1 else ""})
        out.append({"code": c["code"], "cat": c.get("cat", ""), "name": c.get("name", ""), "varieties": vs})
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", encoding="utf-8", newline="\n") as f:
        json.dump({"source": "apk seed crops.json", "crops": out}, f, ensure_ascii=False, indent=1)
    print("catalog: %d crops, %d varieties -> %s" % (len(out), len(ids), OUT))


if __name__ == "__main__":
    main()
