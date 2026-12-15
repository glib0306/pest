"""Splits downloaded organism photos into train and test folders so that no observer is on both sides.

Photos of one observer are often of the same plant, place or day; if they were on both sides the test would
measure memory, not recognition. Per organism, observers are shuffled (seed) and whole observers go to the test
side until it holds at least --test-frac of the photos.

  python tools/split_by_observer.py --raw data/species/raw --out data/species/split [--test-frac 0.2] [--seed 1]
"""
import argparse, csv, json, os, random, shutil, sys
from collections import defaultdict


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--raw", required=True)
    ap.add_argument("--out", required=True)
    ap.add_argument("--test-frac", type=float, default=0.2)
    ap.add_argument("--seed", type=int, default=1)
    ap.add_argument("--min", type=int, default=20, help="organisms with fewer usable photos are left out")
    ap.add_argument("--exclude", help="JSON file {exclude: {code: reason}} of organisms left out after review")
    a = ap.parse_args()
    rows = list(csv.DictReader(open(os.path.join(a.raw, "CREDITS.csv"), encoding="utf-8")))
    by_code = defaultdict(list)
    for r in rows:
        if os.path.isfile(os.path.join(a.raw, r["file"])):
            by_code[r["code"]].append(r)
    if os.path.isdir(a.out):
        shutil.rmtree(a.out)
    summary, left_out = {}, []
    excluded = json.load(open(a.exclude, encoding="utf-8")).get("exclude", {}) if a.exclude else {}
    for code in sorted(by_code):
        if code in excluded:
            continue
        photos = by_code[code]
        if len(photos) < a.min:
            left_out.append((code, len(photos))); continue
        groups = defaultdict(list)
        for r in photos:
            groups[r["observer"] or r["gbif_id"]].append(r)
        obs = sorted(groups)
        random.Random("%s/%d" % (code, a.seed)).shuffle(obs)
        test, need = set(), a.test_frac * len(photos)
        n = 0
        for o in obs:
            if n >= need: break
            test.add(o); n += len(groups[o])
        if len(test) == len(obs):  # one observer only: keep it for training
            test = set()
        for o in obs:
            side = "test" if o in test else "train"
            d = os.path.join(a.out, side, code); os.makedirs(d, exist_ok=True)
            for r in groups[o]:
                shutil.copyfile(os.path.join(a.raw, r["file"]), os.path.join(d, os.path.basename(r["file"])))
        summary[code] = {"train": sum(len(groups[o]) for o in obs if o not in test), "test": n if test else 0,
                         "observers": len(obs), "test_observers": len(test)}
    info = {"raw": a.raw, "test_frac": a.test_frac, "seed": a.seed, "rule": "whole observers per side", "classes": summary,
            "left_out": dict(left_out), "excluded": excluded}
    with open(os.path.join(a.out, "split.json"), "w", encoding="utf-8") as f:
        json.dump(info, f, indent=1)
    tr = sum(v["train"] for v in summary.values()); te = sum(v["test"] for v in summary.values())
    print("%d organisms: %d train, %d test photos; left out (fewer than %d photos): %s" % (len(summary), tr, te, a.min, left_out or "none"))


if __name__ == "__main__":
    sys.exit(main())
