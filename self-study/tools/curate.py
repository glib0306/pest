#!/usr/bin/env python3
"""Apply a by-eye check of a contact sheet: keep or reject photos by their sheet number.

  python tools/contact_sheet.py --data data/real/raw_commons --labels chewing_holes --out sheets
  python tools/curate.py --data data/real/raw_commons --label chewing_holes --index sheets/chewing_holes_index.csv --keep 6,7,9-12
  python tools/curate.py ... --reject 1,3,8          # the opposite: reject these, keep the rest
  python tools/curate.py ... --move 30:chlorosis     # wrong label: move photo 30 to chlorosis/

Rejected photos go to <data>/_rejected/<label>/ (training and split ignore folders starting with "_"), so a
decision can be undone by moving the file back. Every decision is appended to <data>/REVIEW.csv.
"""
import argparse
import csv
import datetime
import os
import shutil


def numbers(spec):
    out = set()
    for part in (spec or "").split(","):
        part = part.strip()
        if not part:
            continue
        if "-" in part:
            a, b = part.split("-")
            out.update(range(int(a), int(b) + 1))
        else:
            out.add(int(part))
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--data", required=True)
    ap.add_argument("--label", required=True)
    ap.add_argument("--index", required=True, help="<label>_index.csv written by contact_sheet.py")
    g = ap.add_mutually_exclusive_group()
    g.add_argument("--keep", help="numbers to keep; all others are rejected")
    g.add_argument("--reject", help="numbers to reject; all others are kept")
    ap.add_argument("--move", nargs="*", default=[], help="number:label pairs to move to another label")
    ap.add_argument("--note", default="", help="reason, written to REVIEW.csv")
    a = ap.parse_args()
    with open(a.index, encoding="utf-8") as f:
        idx = dict((int(r["number"]), r["file"]) for r in csv.DictReader(f))
    moves = dict((int(m.split(":")[0]), m.split(":")[1]) for m in a.move)
    if a.keep is not None:
        rejected = set(idx) - numbers(a.keep) - set(moves)
    else:
        rejected = numbers(a.reject) - set(moves)
    log = []
    today = datetime.date.today().isoformat()
    for n in sorted(idx):
        rel = idx[n]
        src = os.path.join(a.data, rel)
        if not os.path.exists(src):
            continue
        if n in moves:
            dst_rel = moves[n] + "/" + os.path.basename(rel)
            decision = "moved to " + moves[n]
        elif n in rejected:
            dst_rel = "_rejected/" + rel
            decision = "rejected"
        else:
            continue
        dst = os.path.join(a.data, dst_rel)
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        shutil.move(src, dst)
        log.append([today, rel, decision, dst_rel, a.note])
    p = os.path.join(a.data, "REVIEW.csv")
    new = not os.path.exists(p)
    with open(p, "a", newline="", encoding="utf-8") as f:
        w = csv.writer(f)
        if new:
            w.writerow(["date", "file", "decision", "now_at", "note"])
        w.writerows(log)
    kept = len(idx) - len(log)
    print("%s: %d kept, %d rejected, %d moved (REVIEW.csv)" % (a.label, kept, sum(1 for r in log if r[2] == "rejected"),
                                                             sum(1 for r in log if r[2].startswith("moved"))))


if __name__ == "__main__":
    main()
