#!/usr/bin/env python3
"""GPI self-study: train, re-study (re-train), evaluate and export the GPI Lite AI models.

  python study.py synth     --out data/synthetic                      # starter leaf-symptom pictures
  python study.py train     --data data/synthetic --type LeafSymptom --id gpi-leaf-baseline
  python study.py restudy   --model models/LeafSymptom/gpi-leaf-baseline_v1.0.0 --data data/field --replay data/synthetic
  python study.py evaluate  --model models/LeafSymptom/gpi-leaf-baseline_v1.1.0 --data data/field
  python study.py predict   --model models/LeafSymptom/gpi-leaf-baseline_v1.1.0 photo.jpg
  python study.py locate    --model models/LeafSymptom/gpi-leaf-baseline_v1.1.0 photo.jpg   # where the symptoms are
  python study.py locate    --model models/LeafSymptom/gpi-leaf-baseline_v1.1.0 --bench 40  # localiser accuracy
  python study.py split     --data data/real/raw --out data/real --exclude ../GPI_test_photos   # real photos
  python study.py import-gpi --csv detections_*.csv --images GPI/Images --out data/field
  python study.py suggest   --model models/LeafSymptom/gpi-leaf-baseline_v1.1.0 --photos new_photos   # label these first
  python study.py bundle    --model models/LeafSymptom/gpi-leaf-baseline_v1.1.0   # preinstall in the APK

Models are written as <Type>/<ModelId>_v<version>/ with model.gpim + metadata.json; copy that folder to the
phone at Android/data/com.gpi.app/files/GPI/AI/Models/<Type>/ and tap "Scan & verify models".
"""
import argparse
import csv
import glob
import json
import os
import shutil
import sys
import time

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

from gpi_selfstudy import dataset, evaluate, features, locate, modelio, synth  # noqa: E402
from gpi_selfstudy import nn  # noqa: E402
from gpi_selfstudy.nn import Ensemble, Net  # noqa: E402

APP_ASSETS = os.path.normpath(os.path.join(HERE, "..", "apk", "app", "src", "main", "assets", "ai"))


def log(msg):
    if isinstance(msg, dict):
        msg = "  " + "  ".join("%s=%s" % kv for kv in msg.items())
    print(msg)
    sys.stdout.flush()


def class_weights(items, labels):
    c = dataset.counts(items)
    n = float(sum(c.values()))
    return [n / (len(labels) * c[l]) if c.get(l) else 1.0 for l in labels]


def load_data(paths, augment_n=0, workers=None):
    items = []
    for p in paths:
        items += dataset.load(p, log, augment_n, workers)
    if not items:
        raise SystemExit("No images found. Put them in <data>/<label>/*.jpg")
    return items


def label_entries(labels, info):
    out = []
    for l in labels:
        d = {"id": l, "title": info.get(l, {}).get("title", l.replace("_", " ").capitalize())}
        for k in ("title_zh", "keywords"):
            if info.get(l, {}).get(k):
                d[k] = info[l][k]
        out.append(d)
    return out


# File-name prefixes written by tools/fetch_real_photos.py, and sources whose photos must not reach a shipped model
SOURCE_PREFIX = {"pd_": "PlantDoc", "wc_": "Wikimedia Commons", "syn_": "synthetic"}
EVALUATION_ONLY = ("PlantDoc",)


def photo_sources(items):
    out = {}
    for it in items:
        if it.aug:
            continue
        name = os.path.basename(it.path)
        src = next((v for k, v in SOURCE_PREFIX.items() if name.startswith(k)), "other")
        out[src] = out.get(src, 0) + 1
    return out


def describe(items, sources, note):
    c = dataset.counts(items)
    return {"description": note or ", ".join(os.path.relpath(s, HERE) if os.path.isabs(s) else s for s in sources),
            "images": sum(c.values()), "augmented_variants_per_photo": max([it.aug for it in items] or [0]), "classes": c,
            "sources": photo_sources(items)}


def finish(net, labels, meta, val, out_root, log_history):
    """Rounds the weights as stored, evaluates, writes the model folder and the report."""
    net = nn.from_dict(net.to_dict())
    res = evaluate.evaluate(net, labels, val)
    meta["metrics"] = {"validation_images": res["images"], "accuracy": res["accuracy"], "macro_f1": res["macro_f1"],
                       "per_class": res["per_class"], "levels": res["levels"]}
    folder = os.path.join(out_root, meta["type"], "%s_v%s" % (meta["id"], meta["version"]))
    if os.path.isdir(folder):
        shutil.rmtree(folder)
    meta = modelio.save(folder, net, labels, meta)
    evaluate.write_report(folder, meta, res, labels)
    with open(os.path.join(folder, "training_log.json"), "w", encoding="utf-8") as f:
        json.dump(log_history, f, indent=1)
    log("Validation: %d images, accuracy %.1f%%, macro F1 %.3f" % (res["images"], res["accuracy"] * 100, res["macro_f1"]))
    log("Model written: %s" % folder)
    return folder, res


# ---------------------------------------------------------------- commands
def cmd_synth(a):
    log("Rendering %d synthetic images per class into %s" % (a.per_class, a.out))
    synth.generate(a.out, a.per_class, a.seed, log=log)
    if a.windows:
        log("Window crops for the localiser (%d per class)..." % a.windows)
        synth.generate_windows(a.out, a.windows, a.seed, log=log)


def backend_of(a):
    b = nn.resolve_backend(a.backend)
    if a.backend == "auto":
        log("Training back end: %s%s" % (b, "" if b == "numpy" else " (pip install numpy for faster training)"))
    return b


def cmd_train(a):
    t0 = time.time()
    items = load_data(a.data, a.augment, a.workers)
    info = modelio.label_info(a.labels)
    found = sorted(set(it.label for it in items))
    labels = [l for l in info if l in found] + [l for l in found if l not in info]
    train, val = dataset.split(items, a.val)
    if not val:
        raise SystemExit("Validation set is empty: add more images (at least 10 per class).")
    log("Classes: %s" % ", ".join("%s (%d)" % (l, dataset.counts(items).get(l, 0)) for l in labels))
    log("Train %d (incl. augmented) · validation %d photos · hidden %d · epochs <= %d" % (len(train), len(val), a.hidden, a.epochs))
    idx = dict((l, i) for i, l in enumerate(labels))
    kw = dict(epochs=a.epochs, lr=a.lr, l2=a.l2, class_weight=class_weights(train, labels), seed=a.seed,
              val=[(it.feat, idx[it.label]) for it in val], patience=a.patience, decay=not a.no_decay,
              backend=backend_of(a))
    X, Y = [it.feat for it in train], [idx[it.label] for it in train]
    nets = [Net(features.SIZE, a.hidden, len(labels), seed=a.seed + k) for k in range(max(1, a.ensemble))]
    for n in nets:
        n.fit_scaler(X)
    if len(nets) == 1:
        hist = nets[0].train(X, Y, log=log, **kw)
        net = nets[0]
    else:
        hist = nn.train_many(nets, X, Y, a.workers, log=log, **kw)
        net = Ensemble(nets)
    meta = {"id": a.id, "name": a.name or a.id, "version": a.version, "type": a.type,
            "labels": label_entries(labels, info),
            "dataset": describe(items, a.data, a.note),
            "training": {"method": "train", "hidden": a.hidden, "ensemble": max(1, a.ensemble), "augment": a.augment, "lr_schedule": "constant" if a.no_decay else "cosine", "backend": kw["backend"], "epochs_run": epochs_run(hist), "lr": a.lr, "l2": a.l2,
                         "seed": a.seed, "validation_fraction": a.val, "seconds": int(time.time() - t0)},
            "thresholds": {"likely": 0.80, "margin": 0.20, "possible": 0.50},
            "lineage": [],
            "references": ["GPI self-study project (self-study/README.md)"],
            "notice": "AI results are preliminary; confirm with field evidence."}
    finish(net, labels, meta, val, a.out, hist)


def cmd_restudy(a):
    t0 = time.time()
    net, labels, old = modelio.load(a.model)
    items = load_data(a.data + (a.replay or []), a.augment, a.workers)
    new_labels = sorted(set(it.label for it in items) - set(labels))
    info = modelio.label_info(a.labels)
    for d in old.get("labels", []):
        info.setdefault(d["id"], d)
    train, val = dataset.split(items, a.val)
    if not val:
        raise SystemExit("Validation set is empty: add more images.")
    before = evaluate.evaluate(net, labels, [it for it in val if it.label in labels])
    log("Before re-study (v%s): accuracy %.1f%% on %d validation images of known classes"
        % (old.get("version"), before["accuracy"] * 100, before["images"]))
    if new_labels:
        log("New classes: %s" % ", ".join(new_labels))
        net.add_outputs(len(new_labels))
        labels = labels + new_labels
    if not a.replay:
        log("Note: no --replay data given. The model learns only from the new images and may forget older ones.")
    idx = dict((l, i) for i, l in enumerate(labels))
    kw = dict(epochs=a.epochs, lr=a.lr, l2=a.l2, class_weight=class_weights(train, labels), seed=a.seed,
              val=[(it.feat, idx[it.label]) for it in val], patience=a.patience, decay=not a.no_decay,
              backend=backend_of(a))
    X, Y = [it.feat for it in train], [idx[it.label] for it in train]
    if isinstance(net, Ensemble):
        hist = nn.train_many(net.members, X, Y, a.workers, log=log, **kw)
    else:
        hist = net.train(X, Y, log=log, **kw)
    probe = nn.from_dict(net.to_dict())
    after = evaluate.evaluate(probe, labels, [it for it in val if it.label in old_labels(old)])
    log("After re-study on the same known-class images: accuracy %.1f%%" % (after["accuracy"] * 100))
    if after["accuracy"] + 1e-9 < before["accuracy"] - a.tolerance and not a.force:
        raise SystemExit("Re-study made the model worse on known classes (%.1f%% -> %.1f%%). Not saved. "
                         "Add more or better images, use --replay, or pass --force." % (before["accuracy"] * 100, after["accuracy"] * 100))
    meta = dict(old)
    for k in ("checksum", "metrics", "created"):
        meta.pop(k, None)
    meta.pop("bundled", None)
    meta["version"] = a.version or modelio.version_bump(old.get("version"))
    meta["labels"] = label_entries(labels, info)
    meta["dataset"] = describe(items, a.data + (a.replay or []), a.note)
    for src in EVALUATION_ONLY:  # a re-studied model keeps what its ancestors were trained on
        before_n = (old.get("dataset", {}).get("sources") or {}).get(src)
        if before_n:
            meta["dataset"]["sources"][src] = meta["dataset"]["sources"].get(src, 0) + before_n
    meta["training"] = {"method": "restudy", "from_version": old.get("version"), "augment": a.augment, "backend": kw["backend"], "epochs_run": epochs_run(hist), "lr": a.lr,
                        "l2": a.l2, "seed": a.seed, "new_classes": new_labels, "seconds": int(time.time() - t0),
                        "known_class_accuracy_before": before["accuracy"], "known_class_accuracy_after": after["accuracy"]}
    meta["lineage"] = list(old.get("lineage", [])) + [{"version": old.get("version"), "checksum": old.get("checksum"),
                                                        "accuracy": old.get("metrics", {}).get("accuracy")}]
    finish(net, labels, meta, val, a.out, hist)


def epochs_run(hist):
    """Epochs trained (the longest member for an ensemble)."""
    if hist and isinstance(hist[0], list):
        return max(len(h) for h in hist)
    return len(hist)


def old_labels(meta):
    return [d["id"] for d in meta.get("labels", [])]


def cmd_evaluate(a):
    net, labels, meta = modelio.load(a.model)
    items = load_data(a.data)
    res = evaluate.evaluate(net, labels, items)
    log("%s v%s on %d images: accuracy %.1f%%, macro F1 %.3f" % (meta.get("id"), meta.get("version"), res["images"], res["accuracy"] * 100, res["macro_f1"]))
    for p in res["per_class"]:
        log("  %-22s n=%-5d precision %.3f  recall %.3f" % (p["label"], p["support"], p["precision"], p["recall"]))
    for k, v in res["levels"].items():
        log("  level %-9s %5d images, %s correct" % (k, v["count"], "—" if v["accuracy"] is None else "%.1f%%" % (v["accuracy"] * 100)))
    if res["skipped_unknown_labels"]:
        log("  %d images have labels the model does not know (re-study to add them)" % res["skipped_unknown_labels"])
    if a.report:
        if not os.path.isdir(a.report):
            os.makedirs(a.report)
        evaluate.write_report(a.report, meta, res, labels, title="Evaluation")
        log("Report: %s" % os.path.join(a.report, "report.md"))


def _photo_hashes(folders):
    import hashlib
    out = set()
    for root in folders:
        for dp, _, files in os.walk(root):
            for fn in files:
                if fn.lower().endswith((".jpg", ".jpeg", ".png", ".bmp", ".webp")):
                    with open(os.path.join(dp, fn), "rb") as f:
                        out.add(hashlib.sha1(f.read()).hexdigest())
    return out


def cmd_validate(a):
    """Field validation gate: only a model that passes on real, labelled photos never used for training may say "Likely" and
    show symptom areas in the app. The result is written to metadata.json "validation" (pass or fail)."""
    import datetime
    net, labels, meta = modelio.load(a.model)
    if a.train_data:
        overlap = _photo_hashes(a.data) & _photo_hashes(a.train_data)
        if overlap:
            raise SystemExit("%d validation photos are also in the training data: a fair test needs photos the model "
                             "has never seen. Remove them from one side." % len(overlap))
    items = load_data(a.data)
    res = evaluate.evaluate(net, labels, items)
    lk = res["levels"]["Likely"]
    checks = [
        ("at least %d real photos" % a.min_images, res["images"] >= a.min_images, "%d" % res["images"]),
        ("accuracy at least %.0f%%" % (a.min_accuracy * 100), res["accuracy"] >= a.min_accuracy, "%.1f%%" % (res["accuracy"] * 100)),
        ("'Likely' answers right at least %.0f%%" % (a.min_likely * 100), lk["count"] > 0 and (lk["accuracy"] or 0) >= a.min_likely,
         "—" if lk["accuracy"] is None else "%.1f%% of %d" % (lk["accuracy"] * 100, lk["count"])),
        ("every class has at least %d photos" % a.min_per_class, all(p["support"] >= a.min_per_class for p in res["per_class"]),
         ", ".join("%s %d" % (p["label"], p["support"]) for p in res["per_class"])),
    ]
    passed = all(ok for _, ok, _ in checks)
    log("Field validation of %s v%s on %s:" % (meta.get("id"), meta.get("version"), ", ".join(a.data)))
    for name, ok, val in checks:
        log("  %s  %-42s %s" % ("PASS" if ok else "FAIL", name, val))
    rec = {"field": passed, "date": datetime.date.today().isoformat(), "images": res["images"],
           "accuracy": res["accuracy"], "macro_f1": res["macro_f1"],
           "likely_correct": lk["accuracy"], "likely_count": lk["count"],
           "data": a.note or ", ".join(os.path.basename(os.path.normpath(d)) for d in a.data),
           "criteria": {"min_images": a.min_images, "min_accuracy": a.min_accuracy, "min_likely": a.min_likely,
                        "min_per_class": a.min_per_class}}
    history = list(meta.get("validation_history", []))
    history.append(rec)
    modelio.update_metadata(a.model, {"validation": rec, "validation_history": history})
    log("%s: written to %s" % ("VALIDATED: the app shows 'Likely' and symptom areas for this model" if passed
                                else "NOT validated: the app caps results at 'Possible' and hides symptom areas",
                                os.path.join(a.model, "metadata.json")))
    if a.report:
        if not os.path.isdir(a.report):
            os.makedirs(a.report)
        evaluate.write_report(a.report, meta, res, labels, title="Field validation")
    return 0 if passed else 1


def cmd_predict(a):
    net, labels, meta = modelio.load(a.model)
    titles = dict((d["id"], d.get("title", d["id"])) for d in meta.get("labels", []))
    for path in a.images:
        p = net.predict(features.from_path(path))
        ranked = sorted(zip(labels, p), key=lambda kv: -kv[1])
        idx_ranked = [(labels.index(l), c) for l, c in ranked]
        log("%s -> %s" % (path, evaluate.level(idx_ranked, labels, field_validated=modelio.field_validated(meta))))
        for l, c in ranked[:a.top]:
            log("  %5.1f%%  %s" % (c * 100, titles.get(l, l)))


def cmd_locate(a):
    if a.bench:
        rep = locate.bench(a.model, a.bench, a.workers, log=log, min_score=a.min_score)
        if a.report:
            if not os.path.isdir(a.report):
                os.makedirs(a.report)
            with open(os.path.join(a.report, "localiser.json"), "w") as f:
                json.dump(rep, f, indent=2)
        return
    if not a.images:
        raise SystemExit("Give photos to locate, or --bench N.")
    from PIL import Image
    net, labels, meta = modelio.load(a.model)
    titles = dict((d["id"], d.get("title", d["id"])) for d in meta.get("labels", []))
    if not os.path.isdir(a.out):
        os.makedirs(a.out)
    for path in a.images:
        im = Image.open(path).convert("RGB")
        res = locate.locate(im, net, labels, a.min_score)
        log("%s: %d windows, %d region(s)" % (path, res["windows"], len(res["regions"])))
        for r in res["regions"]:
            log("  %5.1f%%  %-20s x=%d y=%d size=%d (of %dx%d)" % (r["score"] * 100, titles.get(r["label"], r["label"]),
                                                                  r["x"], r["y"], r["w"], res["width"], res["height"]))
        dst = os.path.join(a.out, os.path.splitext(os.path.basename(path))[0] + "_located.jpg")
        locate.draw(im, res, titles).save(dst, quality=90)
        log("  drawn: %s" % dst)


def cmd_suggest(a):
    """Active learning: rank unlabelled photos by how unsure the model is, so the useful ones are labelled first."""
    net, labels, meta = modelio.load(a.model)
    files = dataset.scan_unlabelled(a.photos)
    if not files:
        raise SystemExit("No photos in %s" % a.photos)
    log("Measuring %d photos..." % len(files))
    rows = []
    for rel, out, err in dataset._run([(f, f, [0]) for f in files], a.workers, log):
        if err:
            log("  skipped %s: %s" % (rel, err))
            continue
        p = net.predict(out[0][1])
        ranked = sorted(enumerate(p), key=lambda kv: -kv[1])
        margin = ranked[0][1] - (ranked[1][1] if len(ranked) > 1 else 0.0)
        rows.append({"file": rel, "predicted": labels[ranked[0][0]], "confidence": round(ranked[0][1], 4),
                     "second": labels[ranked[1][0]] if len(ranked) > 1 else "", "margin": round(margin, 4),
                     "level": evaluate.level(ranked, labels)})
    rows.sort(key=lambda r: r["margin"])          # smallest margin = most informative to label
    if not os.path.isdir(a.out):
        os.makedirs(a.out)
    with open(os.path.join(a.out, "suggestions.csv"), "w", newline="", encoding="utf-8") as f:
        w = csv.DictWriter(f, fieldnames=["rank", "file", "predicted", "confidence", "second", "margin", "level"])
        w.writeheader()
        for i, r in enumerate(rows, 1):
            r2 = dict(r)
            r2["rank"] = i
            w.writerow(r2)
    picked = rows[:a.top]
    for i, r in enumerate(picked, 1):
        dst = os.path.join(a.out, r["predicted"])
        if not os.path.isdir(dst):
            os.makedirs(dst)
        shutil.copy2(r["file"], os.path.join(dst, "%03d_%s" % (i, os.path.basename(r["file"]))))
    unsure = sum(1 for r in rows if r["level"] != "Likely")
    log("%d photos ranked; %d are not 'Likely'. The %d most uncertain were copied to %s/<predicted label>/."
        % (len(rows), unsure, len(picked), a.out))
    log("Expert: move each photo into the folder of its true label (create folders for new labels), then:")
    log("  python study.py restudy --model %s --data %s --replay <earlier data>" % (a.model, a.out))


def cmd_import_gpi(a):
    files = []
    for pattern in a.csv:
        files += glob.glob(pattern) or [pattern]
    copied = skipped = missing = 0
    for path in files:
        with open(path, "r", encoding="utf-8-sig", newline="") as f:
            for row in csv.DictReader(f):
                status = (row.get("review_status") or "").strip()
                label = None
                if status in ("confirmed", "corrected"):
                    label = row.get("verified_code") or (row.get("pest_code") if status == "confirmed" else None)
                elif a.include_unreviewed and row.get("pest_code"):
                    label = row.get("pest_code")
                if not label:
                    skipped += 1
                    continue
                name = os.path.basename((row.get("image_path") or "").replace("\\", "/"))
                src = os.path.join(a.images, name)
                if not name or not os.path.exists(src):
                    missing += 1
                    continue
                dst = os.path.join(a.out, label.strip())
                if not os.path.isdir(dst):
                    os.makedirs(dst)
                shutil.copy2(src, os.path.join(dst, name))
                copied += 1
    log("Imported %d photos into %s (%d without a usable label, %d photo files not found)." % (copied, a.out, skipped, missing))
    log("Labels are pest codes: re-study a PestClassifier with this folder. Photos for a LeafSymptom model are sorted by symptom by hand.")


def _dhash(path):
    """64-bit difference hash: near-identical photos (re-saved, rescaled, lightly cropped) differ in a few bits."""
    from PIL import Image
    with Image.open(path) as im:
        g = im.convert("L").resize((9, 8), Image.BILINEAR)
        px = list(g.getdata())
    h = 0
    for r in range(8):
        for c in range(8):
            h = (h << 1) | (1 if px[r * 9 + c] > px[r * 9 + c + 1] else 0)
    return h


def cmd_split(a):
    """Fixed train/test split of a folder of real photos. Near-duplicates stay together on one side, photos that
    appear under two labels are dropped, and photos that match an independent test set (--exclude) are dropped,
    so the test photos are really unseen."""
    import hashlib
    import random
    photos = []  # (label, path)
    for root in a.data:
        for label in dataset.labels_in(root):
            for p in dataset.scan_unlabelled(os.path.join(root, label)):
                photos.append((label, p))
    if not photos:
        raise SystemExit("No photos in <data>/<label>/")
    rel = lambda p: os.path.relpath(p, os.path.commonpath([os.path.abspath(d) for d in a.data]))
    log("Hashing %d photos ..." % len(photos))
    sha, dh = [], []
    for _, p in photos:
        with open(p, "rb") as f:
            sha.append(hashlib.sha1(f.read()).hexdigest())
        dh.append(_dhash(p))
    ext = []
    for folder in a.exclude or []:
        for p in dataset.scan_unlabelled(folder):
            ext.append(_dhash(p))
    near = lambda x, y: bin(x ^ y).count("1") <= a.near
    parent = list(range(len(photos)))

    def find(i):
        while parent[i] != i:
            parent[i] = parent[parent[i]]
            i = parent[i]
        return i
    for i in range(len(photos)):
        for j in range(i + 1, len(photos)):
            if sha[i] == sha[j] or near(dh[i], dh[j]):
                parent[find(i)] = find(j)
    groups = {}
    for i in range(len(photos)):
        groups.setdefault(find(i), []).append(i)
    dropped = {"two_labels": [], "in_excluded_set": []}
    by_label = {}
    for g in groups.values():
        labels = set(photos[i][0] for i in g)
        if len(labels) > 1:
            dropped["two_labels"] += [rel(photos[i][1]) for i in g]
            continue
        if any(near(dh[i], e) for i in g for e in ext):
            dropped["in_excluded_set"] += [rel(photos[i][1]) for i in g]
            continue
        by_label.setdefault(labels.pop(), []).append(sorted(g, key=lambda i: photos[i][1]))
    for side in ("train", "test"):
        d = os.path.join(a.out, side)
        if os.path.isdir(d):
            shutil.rmtree(d)
    rng = random.Random(a.seed)
    counts = {}
    for label in sorted(by_label):
        gs = sorted(by_label[label], key=lambda g: photos[g[0]][1])
        rng.shuffle(gs)
        total = sum(len(g) for g in gs)
        n_test = 0
        for g in gs:
            side = "test" if n_test < a.test * total else "train"
            if side == "test":
                n_test += len(g)
            dst = os.path.join(a.out, side, label)
            if not os.path.isdir(dst):
                os.makedirs(dst)
            for i in g:
                shutil.copy2(photos[i][1], os.path.join(dst, os.path.basename(photos[i][1])))
        counts[label] = {"train": total - n_test, "test": n_test, "near_duplicate_groups": sum(1 for g in gs if len(g) > 1)}
        log("  %-16s train %4d  test %4d" % (label, total - n_test, n_test))
    log("Dropped %d photos found under two labels and %d that match the excluded set."
        % (len(dropped["two_labels"]), len(dropped["in_excluded_set"])))
    with open(os.path.join(a.out, "split.json"), "w", encoding="utf-8") as f:
        json.dump({"data": [os.path.abspath(d) for d in a.data], "test_fraction": a.test, "seed": a.seed, "near_bits": a.near,
                   "excluded_sets": a.exclude or [], "counts": counts, "dropped": dropped}, f, indent=1)
    log("Written: %s and %s (see split.json)" % (os.path.join(a.out, "train"), os.path.join(a.out, "test")))


def cmd_bundle(a):
    net, labels, meta = modelio.load(a.model)
    used = [s for s in EVALUATION_ONLY if (meta.get("dataset", {}).get("sources") or {}).get(s)]
    if used:
        raise SystemExit("Not bundled: this model was trained on %s photos, which are for evaluation only "
                         "(see labels/real_sources.json). Train without them for the app." % ", ".join(used))
    meta = dict(meta)
    meta["bundled"] = True
    meta.pop("checksum", None)
    dst = os.path.join(APP_ASSETS, meta["type"], "%s_v%s" % (meta["id"], meta["version"]))
    for old in glob.glob(os.path.join(APP_ASSETS, meta["type"], meta["id"] + "_v*")):
        shutil.rmtree(old)
    modelio.save(dst, net, labels, meta)
    log("Preinstalled model for the next APK build: %s" % dst)


def main(argv=None):
    try:  # Windows consoles: never fail on a character the code page lacks
        sys.stdout.reconfigure(errors="replace")
    except AttributeError:
        pass
    ap = argparse.ArgumentParser(description="GPI self-study: train and re-train the on-device GPI Lite models.")
    sub = ap.add_subparsers(dest="cmd")

    s = sub.add_parser("synth", help="render synthetic leaf-symptom images")
    s.add_argument("--out", default=os.path.join(HERE, "data", "synthetic"))
    s.add_argument("--per-class", type=int, default=250)
    s.add_argument("--seed", type=int, default=1)
    s.add_argument("--windows", type=int, default=0, help="also N window-like crops per class (parts of photos with several leaves), for the localiser")
    s.set_defaults(fn=cmd_synth)

    def common_train(p, epochs, lr):
        p.add_argument("--data", nargs="+", required=True, help="folders of <label>/*.jpg")
        p.add_argument("--labels", help="labels file with titles and keywords (labels/leaf_symptom.json)")
        p.add_argument("--out", default=os.path.join(HERE, "models"))
        p.add_argument("--epochs", type=int, default=epochs)
        p.add_argument("--lr", type=float, default=lr)
        p.add_argument("--l2", type=float, default=1e-4)
        p.add_argument("--val", type=float, default=0.2, help="validation fraction")
        p.add_argument("--patience", type=int, default=25)
        p.add_argument("--no-decay", action="store_true", help="constant learning rate (default: cosine decay)")
        p.add_argument("--seed", type=int, default=1)
        p.add_argument("--note", help="dataset description for metadata.json")
        p.add_argument("--augment", type=int, default=0, help="augmented variants per training photo (e.g. 3)")
        p.add_argument("--workers", type=int, help="processes for feature extraction (default: all cores)")
        p.add_argument("--backend", choices=nn.BACKENDS, default="auto",
                       help="training arithmetic: numpy (fast, needs numpy), python (no dependencies), auto (numpy if installed)")

    t = sub.add_parser("train", help="train a new model from labelled folders")
    common_train(t, 150, 0.01)
    t.add_argument("--type", required=True, choices=modelio.TYPES)
    t.add_argument("--id", required=True)
    t.add_argument("--name")
    t.add_argument("--version", default="1.0.0")
    t.add_argument("--hidden", type=int, default=24)
    t.add_argument("--ensemble", type=int, default=1, help="train this many networks and average them (e.g. 3)")
    t.set_defaults(fn=cmd_train)

    r = sub.add_parser("restudy", help="continue training an existing model with new images")
    common_train(r, 60, 0.003)
    r.add_argument("--model", required=True)
    r.add_argument("--replay", nargs="+", help="earlier training folders mixed in so old classes are not forgotten")
    r.add_argument("--version", help="new version (default: next minor)")
    r.add_argument("--tolerance", type=float, default=0.01, help="allowed accuracy drop on known classes")
    r.add_argument("--force", action="store_true")
    r.set_defaults(fn=cmd_restudy)

    e = sub.add_parser("evaluate", help="measure a model on labelled folders")
    e.add_argument("--model", required=True)
    e.add_argument("--data", nargs="+", required=True)
    e.add_argument("--report", help="folder for report.md and confusion.csv")
    e.set_defaults(fn=cmd_evaluate)

    p = sub.add_parser("predict", help="run a model on photos")
    p.add_argument("--model", required=True)
    p.add_argument("--top", type=int, default=3)
    p.add_argument("images", nargs="+")
    p.set_defaults(fn=cmd_predict)

    v = sub.add_parser("validate", help="field-validation gate on real labelled photos (unlocks 'Likely' and symptom areas)")
    v.add_argument("--model", required=True)
    v.add_argument("--data", nargs="+", required=True, help="real photos in <label>/ folders, never used for training")
    v.add_argument("--train-data", nargs="+", help="training folders: refuse if any photo is in both")
    v.add_argument("--min-images", type=int, default=100)
    v.add_argument("--min-accuracy", type=float, default=0.85)
    v.add_argument("--min-likely", type=float, default=0.90, help="least share of 'Likely' answers that are right")
    v.add_argument("--min-per-class", type=int, default=10)
    v.add_argument("--note", help="where the photos come from, for metadata.json")
    v.add_argument("--report", help="folder for report.md and confusion.csv")
    v.add_argument("--workers", type=int)
    v.set_defaults(fn=cmd_validate)

    lo = sub.add_parser("locate", help="show where on photos the model sees symptoms (sliding windows)")
    lo.add_argument("--model", required=True)
    lo.add_argument("--out", default=os.path.join(HERE, "data", "located"), help="folder for the drawn photos")
    lo.add_argument("--bench", type=int, help="instead: measure the localiser on N synthetic scenes")
    lo.add_argument("--report", help="with --bench: folder for localiser.json")
    lo.add_argument("--workers", type=int)
    lo.add_argument("--min-score", type=float, default=0.50, help="least probability for a box (the app uses the model's 'possible' threshold)")
    lo.add_argument("images", nargs="*")
    lo.set_defaults(fn=cmd_locate)

    g = sub.add_parser("suggest", help="pick the photos to label next (most uncertain first)")
    g.add_argument("--model", required=True)
    g.add_argument("--photos", required=True, help="folder of unlabelled photos")
    g.add_argument("--out", default=os.path.join(HERE, "data", "to_label"))
    g.add_argument("--top", type=int, default=50)
    g.add_argument("--workers", type=int)
    g.set_defaults(fn=cmd_suggest)

    i = sub.add_parser("import-gpi", help="build a labelled folder from the app's detections export")
    i.add_argument("--csv", nargs="+", required=True, help="detections_*.csv from Data > Export")
    i.add_argument("--images", required=True, help="copy of the phone's GPI/Images folder")
    i.add_argument("--out", default=os.path.join(HERE, "data", "field"))
    i.add_argument("--include-unreviewed", action="store_true", help="also use detections the user did not choose an organism for (the top AI candidate)")
    i.set_defaults(fn=cmd_import_gpi)

    sp = sub.add_parser("split", help="fixed train/test split of real photos (near-duplicates kept together)")
    sp.add_argument("--data", nargs="+", required=True, help="real photos in <label>/ folders (e.g. data/real/raw)")
    sp.add_argument("--out", required=True, help="writes <out>/train and <out>/test (both are replaced)")
    sp.add_argument("--test", type=float, default=0.25, help="test fraction per label")
    sp.add_argument("--seed", type=int, default=1)
    sp.add_argument("--near", type=int, default=6, help="difference-hash bits within which photos count as the same")
    sp.add_argument("--exclude", nargs="*", help="independent test folders: matching photos are dropped")
    sp.set_defaults(fn=cmd_split)

    b = sub.add_parser("bundle", help="make a model the preinstalled one in the app (apk/app/src/main/assets/ai)")
    b.add_argument("--model", required=True)
    b.set_defaults(fn=cmd_bundle)

    a = ap.parse_args(argv)
    if not getattr(a, "fn", None):
        ap.print_help()
        return 1
    return a.fn(a) or 0


if __name__ == "__main__":
    sys.exit(main())
