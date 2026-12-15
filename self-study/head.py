#!/usr/bin/env python3
"""GPI self-study, head models (DEC-52, DEC-53): a classifier head on the phone's frozen feature extractor.

The phone already carries a pretrained MobileNetV3-Large without its classifier (assets/ai_base/gpi-features_*).
A head model is only a softmax regression on its 960 features, the same algorithm the phone uses for Teach GPI
(HeadTrainer.java), so a head trained here adds about 1-2 MB to the app instead of a second network.

  python head.py train  --data data/species/split/train --test data/species/split/test --credits data/species/raw/CREDITS.csv \\
                        --type PestClassifier --id gpi-species --name "GPI species recognition" --version 1.0.0
  python head.py bundle --model models/PestClassifier/gpi-species_v1.0.0

How it trains:
  1. Every photo is scaled to 224 x 224 as a whole and embedded with the exported model.tflite (as on the phone),
     plus its mirror image; embeddings are cached in <data>/../embeddings.npz.
  2. The bundled background vectors (photos without pests, diseases or weeds) are the class "other".
  3. A validation part of the training side (whole observers when --credits is given, otherwise by file name)
     chooses the number of steps and the L2 penalty and fits the temperature T. The test side is used once, at the end.
  4. head.json is written with 6 significant digits; every reported number is measured with that file.
"""
import argparse, csv, datetime, glob, hashlib, json, os, shutil, sqlite3, struct, sys, time

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
os.environ.setdefault("TF_CPP_MIN_LOG_LEVEL", "2")
import numpy as np  # noqa: E402
from PIL import ImageOps  # noqa: E402

import cnn  # noqa: E402
import study  # noqa: E402

FORMAT = "gpi-head"
HEAD_FILE = "head.json"
SEED_DB = os.path.normpath(os.path.join(HERE, "..", "apk", "app", "src", "main", "assets", "db", "gpi_seed.db"))
MODELS = os.path.join(HERE, "models")
log = study.log
REFERENCES = [
    "Howard A. et al. (2019) Searching for MobileNetV3. ICCV 2019. arXiv:1905.02244",
    "Guo C., Pleiss G., Sun Y., Weinberger K. Q. (2017) On calibration of modern neural networks. ICML 2017. arXiv:1706.04599",
    "iNaturalist research-grade observations, via GBIF (doi:10.15468/ab3s5x); photos CC0 or CC BY, credits in CREDITS.csv",
]


# ---------------------------------------------------------------- features
def extractor():
    d = sorted(glob.glob(os.path.join(cnn.FEATURES_DIR, "gpi-features_v*")))[-1]
    meta = json.load(open(os.path.join(d, "metadata.json"), encoding="utf-8"))
    return d, meta


def read_background(path):
    raw = open(path, "rb").read()
    assert raw[:4] == b"GPIF", "not a GPI feature file"
    n, dim = struct.unpack("<ii", raw[4:12])
    return np.frombuffer(raw[12:12 + 4 * n * dim], "<f4").reshape(n, dim).astype(np.float64)


class Embedder(object):
    def __init__(self, cache_path):
        self.dir, self.meta = extractor()
        it = cnn.tf().lite.Interpreter(model_path=os.path.join(self.dir, self.meta.get("file", "model.tflite")), num_threads=os.cpu_count() or 4)
        it.allocate_tensors()
        self.it, self.inp, self.out = it, it.get_input_details()[0], it.get_output_details()[0]
        self.size = int(self.meta.get("input", {}).get("size", 224))
        self.cache_path = cache_path
        self.cache = {}
        if os.path.isfile(cache_path):
            z = np.load(cache_path, allow_pickle=False)
            for k, e, m in zip(z["keys"], z["emb"], z["mir"]):
                parts = str(k).split("|")
                if len(parts) == 4:  # older key with the file time
                    parts = [parts[0], parts[1], parts[3]]
                self.cache["|".join(parts)] = (e, m)
        self.version = "%s v%s" % (self.meta.get("id"), self.meta.get("version"))

    def _run(self, im):
        self.it.set_tensor(self.inp["index"], cnn.arr(im)[None])
        self.it.invoke()
        return self.it.get_tensor(self.out["index"])[0].copy()

    def embed(self, path):
        st = os.stat(path)
        key = "%s|%d|%s" % (os.path.abspath(path), st.st_size, self.version)
        if key not in self.cache:
            im = cnn.load_rgb(path, self.size)
            self.cache[key] = (self._run(im), self._run(ImageOps.mirror(im)))
        return self.cache[key]

    def save(self):
        keys = sorted(self.cache)
        np.savez(self.cache_path, keys=np.array(keys), emb=np.stack([self.cache[k][0] for k in keys]),
                 mir=np.stack([self.cache[k][1] for k in keys]))


def embed_all(emb, items, what):
    e, m = [], []
    t0 = time.time()
    for i, p in enumerate(items, 1):
        a, b = emb.embed(p.path)
        e.append(a); m.append(b)
        if i % 500 == 0 or i == len(items):
            log("  %s: embedded %d / %d photos (%.0f s)" % (what, i, len(items), time.time() - t0))
            if i % 2000 == 0: emb.save()
    return np.array(e, np.float64), np.array(m, np.float64)


# ---------------------------------------------------------------- head (same algorithm as HeadTrainer.java)
def train_head(x, y, k, steps=300, lr=0.05, l2=1e-3):
    n, d = x.shape
    mu = x.mean(0); sd = np.sqrt(((x - mu) ** 2).mean(0)) + 1e-6
    z = (x - mu) / sd
    w = np.zeros((d, k)); b = np.zeros(k)
    mw = np.zeros_like(w); vw = np.zeros_like(w); mb = np.zeros(k); vb = np.zeros(k)
    onehot = np.eye(k)[y]
    for t in range(1, steps + 1):
        s = z @ w + b
        s -= s.max(1, keepdims=True); p = np.exp(s); p /= p.sum(1, keepdims=True)
        g = (p - onehot) / n
        gw = l2 * w + z.T @ g; gb = g.sum(0)
        c1 = 1 - 0.9 ** t; c2 = 1 - 0.999 ** t
        mw = 0.9 * mw + 0.1 * gw; vw = 0.999 * vw + 0.001 * gw * gw
        w -= lr * (mw / c1) / (np.sqrt(vw / c2) + 1e-8)
        mb = 0.9 * mb + 0.1 * gb; vb = 0.999 * vb + 0.001 * gb * gb
        b -= lr * (mb / c1) / (np.sqrt(vb / c2) + 1e-8)
    return dict(mu=mu, sd=sd, w=w, b=b, temperature=1.0)


def logits(h, x):
    return ((x - h["mu"]) / h["sd"]) @ h["w"] + h["b"]


def softmax(z, t=1.0):
    s = z / t; s = s - s.max(1, keepdims=True); p = np.exp(s)
    return p / p.sum(1, keepdims=True)


def fit_temperature(lg, y):
    best, best_nll = 1.0, None
    for t in np.arange(0.5, 5.0001, 0.05):
        nll = -np.log(np.maximum(softmax(lg, t)[np.arange(len(y)), y], 1e-12)).sum()
        if best_nll is None or nll < best_nll: best, best_nll = float(round(t, 2)), nll
    return best


def round6(v):
    return float("%.6g" % v)


def head_json(h):
    return {"format": FORMAT, "dim": int(len(h["mu"])), "classes": int(len(h["b"])), "temperature": h["temperature"],
            "mu": [round6(v) for v in h["mu"]], "sd": [round6(v) for v in h["sd"]], "b": [round6(v) for v in h["b"]],
            "w": [[round6(v) for v in row] for row in h["w"]]}


def head_from_json(o):
    return dict(mu=np.array(o["mu"]), sd=np.array(o["sd"]), b=np.array(o["b"]), w=np.array(o["w"]), temperature=o["temperature"])


# ---------------------------------------------------------------- measuring
def measure(p, y, classes, other):
    top = p.argmax(1)
    srt = np.sort(p, 1)
    conf, second = srt[:, -1], srt[:, -2]
    likely = (conf >= 0.80) & (conf - second >= 0.20) & (top != other)
    possible = ~likely & (conf >= 0.50) & (top != other)
    top3 = np.argsort(-p, 1)[:, :3]
    res = {"photos": int(len(y)), "accuracy": float((top == y).mean()),
           "top3": float(np.mean([y[i] in top3[i] for i in range(len(y))])),
           "likely": int(likely.sum()), "likely_right": int((likely & (top == y)).sum()),
           "possible": int(possible.sum()), "possible_right": int((possible & (top == y)).sum()),
           "answered_other": int((top == other).sum())}
    f1 = []
    per = {}
    for c in range(len(classes)):
        tp = int(((top == c) & (y == c)).sum()); fp = int(((top == c) & (y != c)).sum()); fn = int(((top != c) & (y == c)).sum())
        if (y == c).sum() == 0: continue
        pr = tp / (tp + fp) if tp + fp else 0.0; rc = tp / (tp + fn) if tp + fn else 0.0
        f1.append(2 * pr * rc / (pr + rc) if pr + rc else 0.0)
        per[classes[c]] = {"n": int((y == c).sum()), "recall": round(rc, 3), "precision": round(pr, 3)}
    res["macro_f1"] = float(np.mean(f1)) if f1 else 0.0
    res["per_class"] = per
    return res


def show(res, title):
    lk = res["likely"]
    log("%s: %d photos, accuracy %.1f%%, top-3 %.1f%%, macro F1 %.3f; 'Likely' %d (%.1f%% of photos), %.1f%% right; "
        "'Possible' %d, %.1f%% right; answered 'other' %d"
        % (title, res["photos"], 100 * res["accuracy"], 100 * res["top3"], res["macro_f1"], lk, 100.0 * lk / max(1, res["photos"]),
           100.0 * res["likely_right"] / max(1, lk), res["possible"], 100.0 * res["possible_right"] / max(1, res["possible"]), res["answered_other"]))


# ---------------------------------------------------------------- labels
def titles(codes):
    out = {}
    if not os.path.isfile(SEED_DB): return out
    db = sqlite3.connect(SEED_DB)
    for code in codes:
        r = db.execute("SELECT p.scientific_name, (SELECT name FROM pest_names WHERE pest_code=p.code AND language='zh' ORDER BY is_primary DESC LIMIT 1), "
                       "(SELECT name FROM pest_names WHERE pest_code=p.code AND language='en' ORDER BY is_primary DESC LIMIT 1), p.category FROM pests p WHERE p.code=?", (code,)).fetchone()
        if r: out[code] = {"title": r[0], "title_zh": r[1], "common": r[2], "category": r[3]}
    return out


def observers(credits):
    obs = {}
    if credits and os.path.isfile(credits):
        for r in csv.DictReader(open(credits, encoding="utf-8")):
            obs[os.path.basename(r["file"])] = (r.get("observer") or r.get("gbif_id") or "")
    return obs


def is_val(path, obs, frac, salt="gpi-head"):
    key = obs.get(os.path.basename(path)) or os.path.basename(path)
    return int(hashlib.sha1((salt + key).encode("utf-8")).hexdigest()[:8], 16) / float(0xFFFFFFFF) < frac


# ---------------------------------------------------------------- commands
def cmd_train(a):
    tr_items = cnn.photos(a.data)
    te_items = cnn.photos(a.test) if a.test else []
    classes = sorted({p.label for p in tr_items}) + ([] if a.no_background else ["other"])
    other = -1 if a.no_background else len(classes) - 1
    idx = {c: i for i, c in enumerate(classes)}
    te_items = [p for p in te_items if p.label in idx]
    emb = Embedder(os.path.join(os.path.dirname(os.path.abspath(a.data[0])), "embeddings.npz"))
    log("Feature extractor %s; %d classes; %d training and %d test photos" % (emb.version, len(classes), len(tr_items), len(te_items)))
    xe, xm = embed_all(emb, tr_items, "train")
    te, _ = embed_all(emb, te_items, "test") if te_items else (np.zeros((0, xe.shape[1])), None)
    emb.save()
    y = np.array([idx[p.label] for p in tr_items])
    # negatives: photos without any of these organisms (crops, scenes); all of them train the class "other"
    neg_items = [p for p in (cnn.photos(a.negatives) if a.negatives else []) if p.label not in set(a.negatives_skip)]
    if neg_items:
        ne, nm = embed_all(emb, neg_items, "negatives")
        emb.save()
        log("Negatives: %d photos (%s) as 'other'" % (len(neg_items), ", ".join(sorted({p.label for p in neg_items}))))
    else:
        ne = nm = np.zeros((0, xe.shape[1]))
    neg_val = np.array([is_val(p.path, {}, a.val_frac) for p in neg_items], bool)
    yt = np.array([idx[p.label] for p in te_items])
    bg = read_background(os.path.join(emb.dir, emb.meta.get("background", {}).get("file", "background.bin")))
    if a.no_background:
        bg = bg[:0]
    bg_val = np.arange(len(bg)) % 5 == 0

    obs = observers(a.credits)
    val = np.array([is_val(p.path, obs, a.val_frac) for p in tr_items])
    log("Validation: %d photos (%s), %d background vectors" % (val.sum(), "whole observers" if obs else "by file name", bg_val.sum()))

    def fit(mask_tr, bgm, steps, l2, negm=None):
        negm = ~neg_val if negm is None else negm
        x = np.concatenate([xe[mask_tr], xm[mask_tr], bg[bgm], ne[negm], nm[negm]])
        yy = np.concatenate([y[mask_tr], y[mask_tr], np.full(int(bgm.sum()) + 2 * int(negm.sum()), other)])
        return train_head(x, yy, len(classes), steps=steps, lr=a.lr, l2=l2)

    xv = np.concatenate([xe[val], bg[bg_val], ne[neg_val]]); yv = np.concatenate([y[val], np.full(int(bg_val.sum()) + int(neg_val.sum()), other)])
    best, grid = None, []
    for steps in a.steps:
        for l2 in a.l2:
            t0 = time.time()
            h = fit(~val, ~bg_val, steps, l2)
            lg = logits(h, xv)
            acc = float((lg.argmax(1) == yv).mean())
            nll = float(-np.log(np.maximum(softmax(lg, fit_temperature(lg, yv))[np.arange(len(yv)), yv], 1e-12)).mean())
            grid.append({"steps": steps, "l2": l2, "val_accuracy": round(acc, 4), "val_nll": round(nll, 4)})
            log("  steps %d, L2 %g: validation accuracy %.1f%%, NLL %.3f (%.0f s)" % (steps, l2, 100 * acc, nll, time.time() - t0))
            if best is None or (acc, -nll) > (best[0], -best[1]): best = (acc, nll, steps, l2, h)
    _, _, steps, l2, h = best
    temp = fit_temperature(logits(h, xv), yv)
    log("Chosen: steps %d, L2 %g; temperature %.2f (fitted on validation)" % (steps, l2, temp))
    # final head on all training photos (validation included) with the chosen settings; T from the validation fit
    h = fit(np.ones(len(y), bool), np.ones(len(bg), bool), steps, l2, np.ones(len(neg_items), bool))
    h["temperature"] = temp
    hj = head_json(h)
    h = head_from_json(hj)   # measure what is written

    out = os.path.join(MODELS, a.type, "%s_v%s" % (a.id, a.version))
    if os.path.isdir(out): shutil.rmtree(out)
    os.makedirs(out)
    with open(os.path.join(out, HEAD_FILE), "w", encoding="utf-8", newline="\n") as f:
        json.dump(hj, f, separators=(",", ":"))
    res = None
    if len(te):
        res = measure(softmax(logits(h, te), temp), yt, classes, other)
        show(res, "Test %s" % ", ".join(a.test))
    fa = None
    if a.negative_test:
        nt = [p for p in cnn.photos(a.negative_test) if p.label not in set(a.negatives_skip)]
        x, _ = embed_all(emb, nt, "negative test")
        emb.save()
        pr = softmax(logits(h, x), temp)
        top = pr.argmax(1); conf = pr.max(1); srt = np.sort(pr, 1)
        org = top != other if other >= 0 else np.ones(len(top), bool)
        lk = org & (conf >= 0.80) & (conf - srt[:, -2] >= 0.20)
        ps = org & (conf >= 0.50)
        fa = {"photos": int(len(nt)), "folders": a.negative_test, "top_is_organism": round(float(org.mean()), 4),
              "organism_at_possible_or_above": round(float(ps.mean()), 4), "organism_at_likely_strength": int(lk.sum())}
        log("False alarms on %d photos without these organisms: top answer an organism %.1f%%, at 'Possible' or above %.1f%%, "
            "'Likely' strength %d" % (len(nt), 100 * org.mean(), 100 * ps.mean(), lk.sum()))
    tt = titles([c for c in classes if c != "other"])
    labels = []
    for c in classes:
        if c == "other":
            labels.append({"id": "other", "title": "Other (none of these organisms)", "title_zh": "其他（不属于这些生物）"})
        else:
            t = tt.get(c, {})
            o = {"id": c, "title": t.get("title") or c}
            if t.get("title_zh"): o["title_zh"] = t["title_zh"]
            labels.append(o)
    counts = {c: int((y == i).sum()) for i, c in enumerate(classes) if c != "other"}
    meta = {"id": a.id, "name": a.name, "version": a.version, "type": a.type, "format": FORMAT, "file": HEAD_FILE,
            "features": emb.version, "labels": labels,
            "thresholds": {"likely": 0.80, "margin": 0.20, "possible": 0.50},
            "dataset": {"description": a.note, "classes": counts, "training_photos": int(len(y)), "test_photos": int(len(yt)),
                        "background_vectors": int(len(bg)), "sources": {"inaturalist_gbif": int(len(y))}, "credits": "CREDITS.csv"},
            "calibration": {"method": "temperature scaling on validation photos (whole observers)", "temperature": temp},
            "training": {"method": "softmax regression on frozen features (same algorithm as HeadTrainer.java)", "steps": steps, "lr": a.lr,
                         "l2": l2, "mirror": True, "grid": grid},
            "metrics": dict(({"test": {k: v for k, v in res.items() if k != "per_class"}} if res else {}), **({"false_alarms": fa} if fa else {})),
            "validation": {"field": False, "note": "Measured on photos of other observers from the same source (iNaturalist), not on field photos "
                           "with reference identifications: capped at Possible (DEC-40)."},
            "references": REFERENCES, "notice": "AI results are preliminary; confirm with field evidence.",
            "created": datetime.datetime.now().strftime("%Y-%m-%d %H:%M"),
            "checksum": "sha256:" + hashlib.sha256(open(os.path.join(out, HEAD_FILE), "rb").read()).hexdigest()}
    cnn.write_meta(out, meta)
    if a.credits and os.path.isfile(a.credits):
        keep = {os.path.basename(p.path) for p in tr_items}
        with open(a.credits, encoding="utf-8") as fi, open(os.path.join(out, "CREDITS.csv"), "w", encoding="utf-8", newline="") as fo:
            r = csv.DictReader(fi)
            w = csv.writer(fo); w.writerow(["photo", "organism", "author", "licence", "observation"])
            for row in r:
                if os.path.basename(row["file"]) in keep:
                    w.writerow([row["gbif_id"], row["code"], row["rights_holder"] or row["observer"], row["licence"], row["observation"]])
    if res:
        with open(os.path.join(out, "report.md"), "w", encoding="utf-8", newline="\n") as f:
            f.write("# %s v%s\n\n" % (a.name, a.version))
            f.write("Test side: %d photos of %d organisms, observers not seen in training.\n\n" % (res["photos"], len(res["per_class"])))
            f.write("| Measure | Value |\n|---|---|\n")
            f.write("| Accuracy | %.1f %% |\n| Top 3 | %.1f %% |\n| Macro F1 | %.3f |\n" % (100 * res["accuracy"], 100 * res["top3"], res["macro_f1"]))
            f.write("| 'Likely' answers | %d (%.1f %% of photos), %.1f %% right |\n" % (res["likely"], 100.0 * res["likely"] / res["photos"], 100.0 * res["likely_right"] / max(1, res["likely"])))
            f.write("| 'Possible' answers | %d, %.1f %% right |\n| Answered 'other' | %d |\n" % (res["possible"], 100.0 * res["possible_right"] / max(1, res["possible"]), res["answered_other"]))
            if fa:
                f.write("| False alarms: %d photos without these organisms | organism on top %.1f %%, at 'Possible' or above %.1f %% |\n"
                        % (fa["photos"], 100 * fa["top_is_organism"], 100 * fa["organism_at_possible_or_above"]))
            f.write("\n")
            f.write("| Organism | Name | Test photos | Recall | Precision |\n|---|---|---|---|---|\n")
            for c, v in sorted(res["per_class"].items(), key=lambda kv: kv[1]["recall"]):
                t = tt.get(c, {})
                f.write("| %s | %s | %d | %.2f | %.2f |\n" % (c, t.get("title", c), v["n"], v["recall"], v["precision"]))
    log("Model written: %s (head.json %.1f MB)" % (out, os.path.getsize(os.path.join(out, HEAD_FILE)) / 1e6))
    return 0


def cmd_bundle(a):
    meta = json.load(open(os.path.join(a.model, "metadata.json"), encoding="utf-8"))
    hf = os.path.join(a.model, meta.get("file", HEAD_FILE))
    if "sha256:" + hashlib.sha256(open(hf, "rb").read()).hexdigest() != meta.get("checksum"):
        raise SystemExit("Checksum mismatch: %s" % hf)
    if meta.get("features") != "%s v%s" % (extractor()[1].get("id"), extractor()[1].get("version")):
        raise SystemExit("The head was trained with %s, the app carries another feature extractor" % meta.get("features"))
    meta["bundled"] = True
    dst = os.path.join(study.APP_ASSETS, meta["type"], "%s_v%s" % (meta["id"], meta["version"]))
    for old in glob.glob(os.path.join(study.APP_ASSETS, meta["type"], meta["id"] + "_v*")):
        shutil.rmtree(old)
    os.makedirs(dst)
    for f in (meta.get("file", HEAD_FILE), "CREDITS.csv"):
        if os.path.isfile(os.path.join(a.model, f)): shutil.copyfile(os.path.join(a.model, f), os.path.join(dst, f))
    cnn.write_meta(dst, meta)
    log("Preinstalled model for the next APK build: %s" % dst)
    return 0


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    sub = ap.add_subparsers(dest="cmd")
    sub.required = True
    t = sub.add_parser("train", help="train a head on the phone's feature extractor")
    t.add_argument("--data", nargs="+", required=True)
    t.add_argument("--test", nargs="+")
    t.add_argument("--credits", help="CREDITS.csv with an observer column: validation by whole observers")
    t.add_argument("--type", default="PestClassifier")
    t.add_argument("--id", required=True)
    t.add_argument("--name", required=True)
    t.add_argument("--version", default="1.0.0")
    t.add_argument("--note", default="")
    t.add_argument("--val-frac", type=float, default=0.15)
    t.add_argument("--negatives", nargs="+", help="folders of <label>/ photos without these organisms: trained as 'other'")
    t.add_argument("--negatives-skip", nargs="*", default=[], help="labels in --negatives to leave out (e.g. other_plant, which may show weeds)")
    t.add_argument("--negative-test", nargs="+", help="folders of photos without these organisms: false alarms are measured on them")
    t.add_argument("--no-background", action="store_true", help="no 'other' class (for data sets that already contain background classes)")
    t.add_argument("--lr", type=float, default=0.05)
    t.add_argument("--steps", type=int, nargs="+", default=[300, 600])
    t.add_argument("--l2", type=float, nargs="+", default=[1e-3, 1e-2])
    t.set_defaults(fn=cmd_train)
    b = sub.add_parser("bundle", help="preinstall a head model in the APK")
    b.add_argument("--model", required=True)
    b.set_defaults(fn=cmd_bundle)
    a = ap.parse_args(argv)
    return a.fn(a)


if __name__ == "__main__":
    sys.exit(main())
