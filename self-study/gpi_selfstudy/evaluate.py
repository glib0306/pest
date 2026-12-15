"""Accuracy, per-class precision/recall, confusion matrix and the app's confidence levels on a validation set."""
import csv
import os


NOT_A_TARGET = ("other", "not_a_pest", "not_a_leaf")


def level(p_sorted, labels=None, likely=0.80, margin=0.20, possible=0.50, field_validated=True):
    """Same rule as Confidence.java (DEC-20). p_sorted: [(class index, probability)] best first.
    field_validated=False: a model not validated on real field photos never says "Likely" (Confidence.cap)."""
    if labels is not None and labels[p_sorted[0][0]].lower() in NOT_A_TARGET:
        return "Unknown"
    top = p_sorted[0][1]
    second = p_sorted[1][1] if len(p_sorted) > 1 else 0.0
    if top >= likely and top - second >= margin:
        return "Likely" if field_validated else "Possible"
    if top >= possible:
        return "Possible"
    return "Unknown"


def evaluate(net, labels, items):
    index = dict((l, i) for i, l in enumerate(labels))
    known = [it for it in items if it.label in index]
    n = len(labels)
    cm = [[0] * n for _ in range(n)]
    lv = {"Likely": [0, 0], "Possible": [0, 0], "Unknown": [0, 0]}
    wrong = []
    for it in known:
        p = net.predict(it.feat)
        ranked = sorted(enumerate(p), key=lambda kv: -kv[1])
        pred = ranked[0][0]
        t = index[it.label]
        cm[t][pred] += 1
        L = level(ranked, labels)
        lv[L][0] += 1
        if pred == t:
            lv[L][1] += 1
        else:
            wrong.append((it.path, it.label, labels[pred], ranked[0][1]))
    total = sum(sum(r) for r in cm)
    correct = sum(cm[i][i] for i in range(n))
    per = []
    f1s = []
    for i, lab in enumerate(labels):
        tp = cm[i][i]
        fp = sum(cm[r][i] for r in range(n)) - tp
        fn = sum(cm[i]) - tp
        prec = tp / float(tp + fp) if tp + fp else 0.0
        rec = tp / float(tp + fn) if tp + fn else 0.0
        f1 = 2 * prec * rec / (prec + rec) if prec + rec else 0.0
        if tp + fn:
            f1s.append(f1)
        per.append({"label": lab, "support": tp + fn, "precision": round(prec, 4), "recall": round(rec, 4), "f1": round(f1, 4)})
    return {
        "images": total,
        "accuracy": round(correct / float(total), 4) if total else 0.0,
        "macro_f1": round(sum(f1s) / len(f1s), 4) if f1s else 0.0,
        "per_class": per,
        "confusion": cm,
        "levels": dict((k, {"count": v[0], "accuracy": round(v[1] / float(v[0]), 4) if v[0] else None}) for k, v in lv.items()),
        "wrong": sorted(wrong, key=lambda w: -w[3])[:25],
        "skipped_unknown_labels": len(items) - len(known),
    }


def write_report(folder, meta, res, labels, title="Validation"):
    with open(os.path.join(folder, "confusion.csv"), "w", newline="", encoding="utf-8") as f:
        w = csv.writer(f)
        w.writerow(["true \\ predicted"] + labels)
        for lab, row in zip(labels, res["confusion"]):
            w.writerow([lab] + row)
    lines = ["# %s %s" % (meta.get("name", meta.get("id")), meta.get("version", "")), "",
             "- Type: %s" % meta.get("type"),
             "- Features: %s · %s" % (meta.get("features"), meta.get("architecture")),
             "- Dataset: %s" % meta.get("dataset", {}).get("description", ""),
             "- %s images: %d · accuracy **%.1f%%** · macro F1 %.3f" % (title, res["images"], res["accuracy"] * 100, res["macro_f1"]),
             "", "| Class | Images | Precision | Recall | F1 |", "|---|---:|---:|---:|---:|"]
    for p in res["per_class"]:
        lines.append("| %s | %d | %.3f | %.3f | %.3f |" % (p["label"], p["support"], p["precision"], p["recall"], p["f1"]))
    lines += ["", "Confidence levels as the app shows them:", "", "| Level | Images | Correct |", "|---|---:|---:|"]
    for k in ("Likely", "Possible", "Unknown"):
        v = res["levels"][k]
        lines.append("| %s | %d | %s |" % (k, v["count"], "—" if v["accuracy"] is None else "%.1f%%" % (v["accuracy"] * 100)))
    if res["wrong"]:
        lines += ["", "Most confident mistakes:", ""]
        for path, t, p, c in res["wrong"][:10]:
            lines.append("- `%s`: %s predicted as %s (%.0f%%)" % (path, t, p, c * 100))
    lines += ["", "Results are preliminary. Validate on real, labelled field photos before relying on them."]
    with open(os.path.join(folder, "report.md"), "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(lines) + "\n")
