#!/usr/bin/env python3
"""GPI self-study, CNN models (DEC-45): a pre-trained MobileNetV3 (ImageNet weights) with a GPI head, exported to
TensorFlow Lite with temperature scaling. The app runs it with its TFLite engine (TfliteModel.java).

  python cnn.py train    --data data/real/train --type LeafSymptom --id gpi-leaf-cnn --labels labels/leaf_symptom.json
  python cnn.py evaluate --model models/LeafSymptom/gpi-leaf-cnn_v1.0.0 --data data/real/test
  python cnn.py validate --model models/LeafSymptom/gpi-leaf-cnn_v1.0.0 --data data/field_test --train-data data/real/train
  python cnn.py bundle   --model models/LeafSymptom/gpi-leaf-cnn_v1.0.0      # preinstall in the APK

Needs TensorFlow 2.11 (pip install tensorflow-cpu==2.11.0) and Pillow; ImageNet weights are downloaded by Keras once.
Every number written to metadata.json is measured on the exported model.tflite file, the file the phone runs.

How it trains:
  1. The photo is scaled to size x size as a whole (no crop), the way the app does it.
  2. Stage 1: MobileNetV3 is frozen; its embedding (960 numbers for Large, 576 for Small) of each photo (plus a mirrored copy and random
     variants) train a small head (dropout + one dense layer).
  3. Stage 2 (optional, --fine-tune-epochs): the last blocks of MobileNetV3 are unfrozen and trained with a small
     learning rate on augmented photos.
  4. A held-out part of the training photos (never trained on) fits the temperature T: probabilities are
     softmax(logits / T), so that the app's confidence levels mean what they say (Guo et al., 2017).
"""
import argparse
import datetime
import glob
import hashlib
import json
import math
import os
import random
import shutil
import sys
import time

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
os.environ.setdefault("TF_CPP_MIN_LOG_LEVEL", "2")

import numpy as np  # noqa: E402
from PIL import Image, ImageEnhance, ImageOps  # noqa: E402

import study  # noqa: E402
from gpi_selfstudy import dataset, evaluate, modelio  # noqa: E402

FORMAT = "tflite"
MODEL_FILE = "model.tflite"
EXTS = (".jpg", ".jpeg", ".png", ".bmp", ".webp")
ARCHS = {"large": "MobileNetV3Large", "small": "MobileNetV3Small"}
REFERENCES = [
    "Howard A. et al. (2019) Searching for MobileNetV3. ICCV 2019. arXiv:1905.02244",
    "Guo C., Pleiss G., Sun Y., Weinberger K. Q. (2017) On calibration of modern neural networks. ICML 2017. arXiv:1706.04599",
    "GPI self-study project (self-study/README.md, cnn.py)",
]
log = study.log


# ---------------------------------------------------------------- photos
class Photo(object):
    __slots__ = ("path", "label")

    def __init__(self, path, label):
        self.path, self.label = path, label


def photos(folders):
    out = []
    for root in folders:
        for lab in dataset.labels_in(root):
            d = os.path.join(root, lab)
            for name in sorted(os.listdir(d)):
                if name.lower().endswith(EXTS):
                    out.append(Photo(os.path.join(d, name), lab))
    if not out:
        raise SystemExit("No photos found. Put them in <data>/<label>/*.jpg")
    return out


def holdout(items, fraction, salt="gpi-cnn"):
    """Fixed split by picture content (difference hash): the same photo, and re-saved or rescaled copies of it,
    always land on the same side, so the held-out photos are ones the model has not seen."""
    tr, va = [], []
    for it in items:
        key = "%s%016x" % (salt, study._dhash(it.path))
        h = int(hashlib.sha1(key.encode("utf-8")).hexdigest()[:8], 16) / float(0xFFFFFFFF)
        (va if h < fraction else tr).append(it)
    return tr, va


def load_rgb(path, size):
    """The whole photo scaled to size x size, as TfliteModel.java does (Bitmap.createScaledBitmap, bilinear)."""
    with Image.open(path) as im:
        im = ImageOps.exif_transpose(im).convert("RGB")
        if im.width > 4 * size or im.height > 4 * size:      # the app decodes large photos subsampled first
            im = im.reduce(max(1, min(im.width, im.height) // (2 * size)))
        return im.resize((size, size), Image.BILINEAR)


def augment(im, rng):
    """A random variant: mirror, small rotation, crop of 80-100 %, light and colour changes."""
    w, h = im.size
    if rng.random() < 0.5:
        im = ImageOps.mirror(im)
    if rng.random() < 0.3:
        im = ImageOps.flip(im)
    im = im.rotate(rng.uniform(-20, 20), resample=Image.BILINEAR, fillcolor=(128, 128, 128))
    s = rng.uniform(0.8, 1.0)
    cw, ch = int(w * s), int(h * s)
    x, y = rng.randint(0, w - cw), rng.randint(0, h - ch)
    im = im.crop((x, y, x + cw, y + ch)).resize((w, h), Image.BILINEAR)
    im = ImageEnhance.Brightness(im).enhance(rng.uniform(0.75, 1.25))
    im = ImageEnhance.Contrast(im).enhance(rng.uniform(0.8, 1.2))
    im = ImageEnhance.Color(im).enhance(rng.uniform(0.85, 1.15))
    return im


def arr(im):
    return np.asarray(im, dtype="float32")


# ---------------------------------------------------------------- model
def tf():
    import tensorflow
    tensorflow.get_logger().setLevel("ERROR")
    return tensorflow


def backbone(arch, size):
    t = tf()
    cls = getattr(t.keras.applications, ARCHS[arch])
    # include_preprocessing: the model takes pixel values 0..255, so the app passes them unchanged (scale 1, offset 0)
    return cls(input_shape=(size, size, 3), include_top=False, pooling="avg", weights="imagenet",
               include_preprocessing=True)


def head(n_in, n_out, dropout, l2):
    t = tf()
    x = t.keras.Input((n_in,))
    y = t.keras.layers.Dropout(dropout)(x)
    y = t.keras.layers.Dense(n_out, kernel_regularizer=t.keras.regularizers.l2(l2), name="gpi_logits")(y)
    return t.keras.Model(x, y, name="gpi_head")


def full_model(base, hd, size):
    t = tf()
    x = t.keras.Input((size, size, 3), name="image")
    return t.keras.Model(x, hd(base(x, training=False), training=False), name="gpi_cnn")


def embed(base, images, batch=32):
    out = []
    for i in range(0, len(images), batch):
        out.append(base.predict(np.stack(images[i:i + batch]), verbose=0))
    return np.concatenate(out) if out else np.zeros((0, base.output_shape[-1]), "float32")


# ---------------------------------------------------------------- calibration
def softmax(z):
    z = z - z.max(axis=1, keepdims=True)
    e = np.exp(z)
    return e / e.sum(axis=1, keepdims=True)


def nll(logits, y, t):
    p = softmax(logits / t)
    return float(-np.mean(np.log(np.maximum(p[np.arange(len(y)), y], 1e-12))))


def ece(prob, y, bins=10):
    """Expected calibration error: how far the top probability is from the share of right answers."""
    conf, pred = prob.max(axis=1), prob.argmax(axis=1)
    e = 0.0
    for b in range(bins):
        m = (conf > b / float(bins)) & (conf <= (b + 1) / float(bins))
        if m.any():
            e += m.mean() * abs(float((pred[m] == y[m]).mean()) - float(conf[m].mean()))
    return e


def fit_temperature(logits, y):
    """T minimising the negative log-likelihood on held-out photos (golden-section search on log T)."""
    lo, hi = math.log(0.25), math.log(10.0)
    g = (math.sqrt(5) - 1) / 2
    for _ in range(60):
        a, b = hi - g * (hi - lo), lo + g * (hi - lo)
        if nll(logits, y, math.exp(a)) < nll(logits, y, math.exp(b)):
            hi = b
        else:
            lo = a
    return round(math.exp((lo + hi) / 2), 4)


# ---------------------------------------------------------------- TFLite
def export(model, path, quantize):
    t = tf()
    c = t.lite.TFLiteConverter.from_keras_model(model)
    if quantize == "dynamic":
        c.optimizations = [t.lite.Optimize.DEFAULT]
    elif quantize == "float16":
        c.optimizations = [t.lite.Optimize.DEFAULT]
        c.target_spec.supported_types = [t.float16]
    data = c.convert()
    with open(path, "wb") as f:
        f.write(data)
    return len(data)


class Runner(object):
    """Runs model.tflite exactly as the app does: same input size, pixel scale and offset, temperature."""

    def __init__(self, folder):
        with open(os.path.join(folder, "metadata.json"), "r", encoding="utf-8") as f:
            self.meta = json.load(f)
        if self.meta.get("format") != FORMAT:
            raise SystemExit("%s is not a TFLite model (use study.py for GPI Lite models)" % folder)
        path = os.path.join(folder, self.meta.get("file", MODEL_FILE))
        want = self.meta.get("checksum", "").lower().replace("sha256:", "")
        if want and want != modelio.sha256(path):
            raise SystemExit("Checksum mismatch in %s: the model file was changed after export." % folder)
        self.labels = [d["id"] if isinstance(d, dict) else d for d in self.meta["labels"]]
        inp = self.meta.get("input") or {}
        self.size, self.scale, self.offset = int(inp.get("size", 224)), float(inp.get("scale", 1)), float(inp.get("offset", 0))
        self.t = float((self.meta.get("calibration") or {}).get("temperature", 1.0))
        self.logits = self.meta.get("output", "logits") != "probabilities"
        self.it = tf().lite.Interpreter(model_path=path, num_threads=os.cpu_count() or 4)
        self.it.allocate_tensors()
        self.inp, self.out = self.it.get_input_details()[0], self.it.get_output_details()[0]

    def raw(self, path):
        x = arr(load_rgb(path, self.size)) * self.scale + self.offset
        self.it.set_tensor(self.inp["index"], x[None].astype("float32"))
        self.it.invoke()
        return self.it.get_tensor(self.out["index"])[0].astype("float64")

    def probs(self, path):
        z = self.raw(path)
        return softmax((z / self.t)[None])[0] if self.logits else z


class _Scored(object):
    """Adapter so gpi_selfstudy.evaluate.evaluate() scores TFLite probabilities like GPI Lite ones."""
    def __init__(self, path, label, p):
        self.path, self.label, self.feat = path, label, p


class _Net(object):
    def predict(self, p):
        return list(p)


def score(runner, items, thresholds=None):
    th = thresholds or runner.meta.get("thresholds") or {}
    keep = evaluate.level.__defaults__
    evaluate.level.__defaults__ = (keep[0], th.get("likely", 0.8), th.get("margin", 0.2), th.get("possible", 0.5), True)
    try:
        scored = [_Scored(it.path, it.label, runner.probs(it.path)) for it in items if it.label in runner.labels]
        return evaluate.evaluate(_Net(), runner.labels, scored)
    finally:
        evaluate.level.__defaults__ = keep


def metrics_of(res):
    return {"validation_images": res["images"], "accuracy": res["accuracy"], "macro_f1": res["macro_f1"],
            "per_class": res["per_class"], "levels": res["levels"]}


def show(res, title):
    lk = res["levels"]["Likely"]
    log("%s: %d photos, accuracy %.1f%%, macro F1 %.3f, 'Likely' %s" % (
        title, res["images"], res["accuracy"] * 100, res["macro_f1"],
        "none" if not lk["count"] else "%.1f%% right of %d" % (lk["accuracy"] * 100, lk["count"])))
    log("  " + ", ".join("%s %.2f/%d" % (p["label"], p["recall"], p["support"]) for p in res["per_class"]))


# ---------------------------------------------------------------- commands
def cmd_train(a):
    t = tf()
    t.keras.utils.set_random_seed(a.seed)
    rng = random.Random(a.seed)
    info = modelio.label_info(a.labels)
    items = photos(a.data)
    found = sorted(set(it.label for it in items))
    labels = [l for l in info if l in found] + [l for l in found if l not in info]
    index = dict((l, i) for i, l in enumerate(labels))
    if a.calib:
        tr, va = items, photos(a.calib)
    else:
        tr, va = holdout(items, a.val_fraction)
    va = [it for it in va if it.label in index]
    if not va:
        raise SystemExit("No held-out photos for temperature scaling: use --val-fraction or --calib")
    log("Labels: %s" % ", ".join("%s %d" % (l, sum(1 for it in tr if it.label == l)) for l in labels))
    log("Training photos %d, held-out photos %d (early stopping and temperature)" % (len(tr), len(va)))
    t0 = time.time()

    base = backbone(a.arch, a.size)
    base.trainable = False
    log("Backbone %s (ImageNet), %d x %d, embedding %d" % (ARCHS[a.arch], a.size, a.size, base.output_shape[-1]))

    # Stage 1: frozen backbone, embeddings of each photo, its mirror image and --augment random variants
    imgs, ys = [], []
    for k, it in enumerate(tr):
        im = load_rgb(it.path, a.size)
        variants = [im, ImageOps.mirror(im)] + [augment(im, rng) for _ in range(a.augment)]
        imgs += [arr(v) for v in variants]
        ys += [index[it.label]] * len(variants)
        if len(imgs) >= 512 or k == len(tr) - 1:
            imgs_e = embed(base, imgs)
            embed.cache = np.concatenate([embed.cache, imgs_e]) if hasattr(embed, "cache") else imgs_e
            imgs = []
            log("  embedded %d / %d photos" % (k + 1, len(tr)))
    X, Y = embed.cache, np.array(ys, dtype="int64")
    del embed.cache
    Xv = embed(base, [arr(load_rgb(it.path, a.size)) for it in va])
    Yv = np.array([index[it.label] for it in va], dtype="int64")
    counts = np.bincount(Y, minlength=len(labels)).astype("float64")
    cw = dict((i, float(len(Y) / (len(labels) * c)) if c else 1.0) for i, c in enumerate(counts))

    hd = head(X.shape[1], len(labels), a.dropout, a.l2)
    hd.compile(optimizer=t.keras.optimizers.Adam(a.lr),
               loss=t.keras.losses.SparseCategoricalCrossentropy(from_logits=True), metrics=["accuracy"])
    stop = t.keras.callbacks.EarlyStopping(monitor="val_loss", patience=12, restore_best_weights=True)
    h1 = hd.fit(X, Y, validation_data=(Xv, Yv), epochs=a.epochs, batch_size=64, class_weight=cw, verbose=0,
                callbacks=[stop])
    log("Stage 1 (head): %d epochs, held-out accuracy %.1f%%" % (len(h1.history["loss"]),
                                                                  max(h1.history["val_accuracy"]) * 100))
    model = full_model(base, hd, a.size)
    history = {"stage1": dict((k, [round(float(v), 4) for v in vs]) for k, vs in h1.history.items())}

    # Stage 2: fine-tune the last blocks of the backbone on augmented photos
    if a.fine_tune_epochs > 0:
        base.trainable = True
        cut = len(base.layers) - a.fine_tune_layers
        for i, layer in enumerate(base.layers):
            layer.trainable = i >= cut and not isinstance(layer, t.keras.layers.BatchNormalization)
        model.compile(optimizer=t.keras.optimizers.Adam(a.fine_tune_lr),
                      loss=t.keras.losses.SparseCategoricalCrossentropy(from_logits=True), metrics=["accuracy"])
        cache = [(load_rgb(it.path, a.size), index[it.label]) for it in tr]
        vx = np.stack([arr(load_rgb(it.path, a.size)) for it in va])

        def batches():
            while True:
                order = list(range(len(cache)))
                rng.shuffle(order)
                for i in range(0, len(order) - 15, 16):
                    sel = order[i:i + 16]
                    yield (np.stack([arr(augment(cache[j][0], rng)) for j in sel]),
                           np.array([cache[j][1] for j in sel], dtype="int64"),
                           np.array([cw[cache[j][1]] for j in sel], dtype="float32"))
        stop2 = t.keras.callbacks.EarlyStopping(monitor="val_loss", patience=3, restore_best_weights=True)
        h2 = model.fit(batches(), steps_per_epoch=max(1, len(cache) // 16), epochs=a.fine_tune_epochs,
                       validation_data=(vx, Yv), verbose=0, callbacks=[stop2])
        log("Stage 2 (fine-tune last %d layers): %d epochs, held-out accuracy %.1f%%" % (
            a.fine_tune_layers, len(h2.history["loss"]), max(h2.history["val_accuracy"]) * 100))
        history["stage2"] = dict((k, [round(float(v), 4) for v in vs]) for k, vs in h2.history.items())
        base.trainable = False

    # Write the folder, then calibrate and measure on the exported file the phone will run
    meta = {
        "id": a.id, "name": a.name or a.id.replace("-", " "), "version": a.version, "type": a.type,
        "labels": study.label_entries(labels, info),
        "dataset": {"description": a.note or ", ".join(os.path.relpath(s, HERE) if os.path.isabs(s) else s for s in a.data),
                    "images": len(tr), "held_out_images": len(va),
                    "classes": dict((l, int(sum(1 for it in tr if it.label == l))) for l in labels),
                    "sources": study.photo_sources([dataset.Item(it.path, it.label, None) for it in tr])},
        "training": {"method": "cnn", "backbone": ARCHS[a.arch], "weights": "ImageNet (Keras applications)",
                     "stage1_epochs": len(h1.history["loss"]), "augment": a.augment, "dropout": a.dropout, "l2": a.l2,
                     "lr": a.lr, "fine_tune_epochs": len(history.get("stage2", {}).get("loss", [])),
                     "fine_tune_layers": a.fine_tune_layers if a.fine_tune_epochs > 0 else 0, "seed": a.seed},
        "thresholds": {"likely": a.likely, "margin": a.margin, "possible": a.possible},
        "lineage": [], "references": REFERENCES,
        "notice": "AI results are preliminary; confirm with field evidence.",
        "format": FORMAT, "runtime": "TensorFlow Lite %s (TfliteModel.java)" % t.__version__, "file": MODEL_FILE,
        "input": {"size": a.size, "scale": 1.0, "offset": 0.0, "resize": "whole photo, bilinear, no crop",
                  "channels": "RGB 0..255"},
        "output": "logits",
        "architecture": "%s (ImageNet) -> global average pool -> dropout %.2f -> dense %d" % (ARCHS[a.arch], a.dropout, len(labels)),
        "quantization": a.quantize,
        "created": datetime.datetime.now().strftime("%Y-%m-%d %H:%M"),
    }
    folder = os.path.join(a.out, a.type, "%s_v%s" % (a.id, a.version))
    if os.path.isdir(folder):
        shutil.rmtree(folder)
    os.makedirs(folder)
    size = export(model, os.path.join(folder, MODEL_FILE), a.quantize)
    meta["checksum"] = "sha256:" + modelio.sha256(os.path.join(folder, MODEL_FILE))
    meta["calibration"] = {"temperature": 1.0}
    write_meta(folder, meta)

    run = Runner(folder)
    zv = np.stack([run.raw(it.path) for it in va])
    T = fit_temperature(zv, Yv)
    before, after = softmax(zv), softmax(zv / T)
    meta["calibration"] = {"method": "temperature scaling", "temperature": T, "photos": len(va),
                           "nll_before": round(nll(zv, Yv, 1.0), 4), "nll_after": round(nll(zv, Yv, T), 4),
                           "ece_before": round(ece(before, Yv), 4), "ece_after": round(ece(after, Yv), 4)}
    write_meta(folder, meta)
    log("Temperature T = %.3f: NLL %.3f -> %.3f, ECE %.3f -> %.3f (held-out photos)" % (
        T, meta["calibration"]["nll_before"], meta["calibration"]["nll_after"],
        meta["calibration"]["ece_before"], meta["calibration"]["ece_after"]))

    run = Runner(folder)
    res = score(run, va)
    meta["metrics"] = metrics_of(res)
    meta["metrics"]["note"] = "held-out training-source photos (used for early stopping and temperature); not a field test"
    meta["training"]["seconds"] = int(time.time() - t0)
    write_meta(folder, meta)
    evaluate.write_report(folder, meta, res, labels, title="Held-out")
    with open(os.path.join(folder, "training_log.json"), "w", encoding="utf-8") as f:
        json.dump(history, f, indent=1)
    show(res, "Held-out (model.tflite)")
    for d in a.test or []:
        show(score(run, [it for it in photos([d]) if it.label in index]), "Test %s" % d)
    log("Model written: %s (model.tflite %.1f MB, %d s)" % (folder, size / 1048576.0, meta["training"]["seconds"]))
    return 0


def write_meta(folder, meta):
    with open(os.path.join(folder, "metadata.json"), "w", encoding="utf-8", newline="\n") as f:
        json.dump(meta, f, indent=2, ensure_ascii=False)
        f.write("\n")


def cmd_evaluate(a):
    run = Runner(a.model)
    res = score(run, photos(a.data))
    show(res, "Evaluation of %s v%s" % (run.meta.get("id"), run.meta.get("version")))
    if a.report:
        if not os.path.isdir(a.report):
            os.makedirs(a.report)
        evaluate.write_report(a.report, run.meta, res, run.labels, title="Evaluation")
    return 0


def cmd_validate(a):
    """The same field-validation gate as study.py validate, measured on model.tflite."""
    run = Runner(a.model)
    if a.train_data:
        overlap = study._photo_hashes(a.data) & study._photo_hashes(a.train_data)
        if overlap:
            raise SystemExit("%d validation photos are also in the training data: a fair test needs photos the model "
                             "has never seen. Remove them from one side." % len(overlap))
    res = score(run, photos(a.data))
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
    log("Field validation of %s v%s on %s:" % (run.meta.get("id"), run.meta.get("version"), ", ".join(a.data)))
    for name, ok, val in checks:
        log("  %s  %-42s %s" % ("PASS" if ok else "FAIL", name, val))
    rec = {"field": passed, "date": datetime.date.today().isoformat(), "images": res["images"],
           "accuracy": res["accuracy"], "macro_f1": res["macro_f1"],
           "likely_correct": lk["accuracy"], "likely_count": lk["count"],
           "data": a.note or ", ".join(os.path.basename(os.path.normpath(d)) for d in a.data),
           "criteria": {"min_images": a.min_images, "min_accuracy": a.min_accuracy, "min_likely": a.min_likely,
                        "min_per_class": a.min_per_class}}
    history = list(run.meta.get("validation_history", []))
    history.append(rec)
    modelio.update_metadata(a.model, {"validation": rec, "validation_history": history})
    log("%s" % ("VALIDATED: the app shows 'Likely' for this model" if passed
                else "NOT validated: the app caps results at 'Possible'"))
    if a.report:
        if not os.path.isdir(a.report):
            os.makedirs(a.report)
        evaluate.write_report(a.report, run.meta, res, run.labels, title="Field validation")
    return 0 if passed else 1


def cmd_predict(a):
    run = Runner(a.model)
    for path in a.images:
        p = run.probs(path)
        top = sorted(enumerate(p), key=lambda kv: -kv[1])[:a.top]
        log("%s: %s" % (path, ", ".join("%s %.0f%%" % (run.labels[i], v * 100) for i, v in top)))
    return 0


# ---------------------------------------------------------------- on-phone self-study (DEC-52)
FEATURES_DIR = os.path.normpath(os.path.join(study.APP_ASSETS, "..", "ai_base"))


def write_features_bin(path, emb):
    """Background features for the phone: b"GPIF", int32 count, int32 dim, then count x dim float32 (little endian)."""
    import struct
    emb = np.asarray(emb, dtype="<f4")
    with open(path, "wb") as f:
        f.write(b"GPIF" + struct.pack("<ii", emb.shape[0], emb.shape[1]))
        f.write(emb.tobytes())


def cmd_features(a):
    """Exports the frozen MobileNetV3 backbone as the phone's feature extractor (model.tflite, output = embedding)
    and the embeddings of background photos (no pest, disease or weed) that become the "other" class of every
    model the phone trains from the user's own photos (SelfStudy.java)."""
    t = tf()
    base = backbone(a.arch, a.size)
    x = t.keras.Input((a.size, a.size, 3), name="image")
    model = t.keras.Model(x, base(x, training=False), name="gpi_features")
    dst = os.path.join(FEATURES_DIR, "%s_v%s" % (a.id, a.version))
    if os.path.isdir(dst):
        shutil.rmtree(dst)
    os.makedirs(dst)
    n = export(model, os.path.join(dst, MODEL_FILE), a.quantize)
    log("Feature extractor: %s (%.1f MB)" % (dst, n / 1e6))
    it = t.lite.Interpreter(model_path=os.path.join(dst, MODEL_FILE))
    it.allocate_tensors()
    inp, out = it.get_input_details()[0], it.get_output_details()[0]
    bg = photos(a.background)
    emb = []
    for p in bg:
        it.set_tensor(inp["index"], arr(load_rgb(p.path, a.size))[None])   # as the phone sees the photo
        it.invoke()
        emb.append(it.get_tensor(out["index"])[0].copy())
    emb = np.stack(emb)
    write_features_bin(os.path.join(dst, "background.bin"), emb)
    counts = {}
    for p in bg:
        counts[p.label] = counts.get(p.label, 0) + 1
    meta = {"id": a.id, "name": "GPI feature extractor", "version": a.version, "format": "tflite", "file": MODEL_FILE,
            "output": "embedding", "dim": int(emb.shape[1]), "backbone": base.name, "weights": "ImageNet (Keras applications)",
            "input": {"size": a.size, "scale": 1.0, "offset": 0.0, "resize": "whole photo, bilinear, no crop", "channels": "RGB 0..255"},
            "quantization": a.quantize, "background": {"file": "background.bin", "photos": len(bg), "classes": counts,
            "note": "photos without a pest, disease or weed; the 'other' class of models trained on the phone"},
            "checksum": "sha256:" + hashlib.sha256(open(os.path.join(dst, MODEL_FILE), "rb").read()).hexdigest(),
            "background_checksum": "sha256:" + hashlib.sha256(open(os.path.join(dst, "background.bin"), "rb").read()).hexdigest(),
            "created": datetime.datetime.now().strftime("%Y-%m-%d %H:%M")}
    with open(os.path.join(dst, "metadata.json"), "w", encoding="utf-8", newline="\n") as f:
        json.dump(meta, f, ensure_ascii=False, indent=1)
    log("Background: %d photos %s, %d x %d features" % (len(bg), counts, emb.shape[0], emb.shape[1]))
    return 0


def cmd_bundle(a):
    run = Runner(a.model)          # checks the checksum
    meta = dict(run.meta)
    used = [s for s in study.EVALUATION_ONLY if (meta.get("dataset", {}).get("sources") or {}).get(s)]
    if used:
        raise SystemExit("Not bundled: this model was trained on %s photos, which are for evaluation only "
                         "(see labels/real_sources.json). Train without them for the app." % ", ".join(used))
    meta["bundled"] = True
    if a.replaces:
        # the app activates this model in place of these on phones where one of them is active (ModelRegistry)
        meta["replaces"] = sorted(set(meta.get("replaces", []) + a.replaces))
    dst = os.path.join(study.APP_ASSETS, meta["type"], "%s_v%s" % (meta["id"], meta["version"]))
    for mid in [meta["id"]] + (a.replaces or []):
        for old in glob.glob(os.path.join(study.APP_ASSETS, meta["type"], mid + "_v*")):
            shutil.rmtree(old)
            if mid != meta["id"]:
                log("Removed from the APK: %s (still in self-study/models)" % old)
    os.makedirs(dst)
    shutil.copyfile(os.path.join(a.model, meta.get("file", MODEL_FILE)), os.path.join(dst, meta.get("file", MODEL_FILE)))
    write_meta(dst, meta)
    log("Preinstalled model for the next APK build: %s" % dst)
    return 0


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd")
    sub.required = True

    t = sub.add_parser("train", help="train a MobileNetV3 model and export model.tflite")
    t.add_argument("--data", nargs="+", required=True, help="training photos in <label>/ folders")
    t.add_argument("--calib", nargs="+", help="held-out photos for early stopping and temperature (default: part of --data)")
    t.add_argument("--val-fraction", type=float, default=0.15)
    t.add_argument("--test", nargs="+", help="also report accuracy on these folders (not written to metadata)")
    t.add_argument("--type", required=True, choices=modelio.TYPES)
    t.add_argument("--id", required=True)
    t.add_argument("--name")
    t.add_argument("--version", default="1.0.0")
    t.add_argument("--labels", help="labels file with titles and keywords (labels/leaf_symptom.json)")
    t.add_argument("--note", help="dataset description for metadata.json")
    t.add_argument("--arch", choices=sorted(ARCHS), default="large")
    t.add_argument("--size", type=int, default=224)
    t.add_argument("--augment", type=int, default=2, help="random variants per photo for the head (plus a mirror image)")
    t.add_argument("--epochs", type=int, default=150)
    t.add_argument("--lr", type=float, default=0.001)
    t.add_argument("--dropout", type=float, default=0.3)
    t.add_argument("--l2", type=float, default=0.0005)
    t.add_argument("--fine-tune-epochs", type=int, default=0)
    t.add_argument("--fine-tune-layers", type=int, default=40)
    t.add_argument("--fine-tune-lr", type=float, default=0.00002)
    t.add_argument("--quantize", choices=("float16", "dynamic", "none"), default="float16",
                   help="float16: half-size weights, full float speed (default); dynamic: smallest file, int8 weights")
    t.add_argument("--likely", type=float, default=0.80)
    t.add_argument("--margin", type=float, default=0.20)
    t.add_argument("--possible", type=float, default=0.50)
    t.add_argument("--seed", type=int, default=1)
    t.add_argument("--out", default=os.path.join(HERE, "models"))
    t.set_defaults(fn=cmd_train)

    e = sub.add_parser("evaluate", help="measure model.tflite on labelled folders")
    e.add_argument("--model", required=True)
    e.add_argument("--data", nargs="+", required=True)
    e.add_argument("--report")
    e.set_defaults(fn=cmd_evaluate)

    v = sub.add_parser("validate", help="field-validation gate on real labelled photos (unlocks 'Likely')")
    v.add_argument("--model", required=True)
    v.add_argument("--data", nargs="+", required=True)
    v.add_argument("--train-data", nargs="+")
    v.add_argument("--min-images", type=int, default=100)
    v.add_argument("--min-accuracy", type=float, default=0.85)
    v.add_argument("--min-likely", type=float, default=0.90)
    v.add_argument("--min-per-class", type=int, default=10)
    v.add_argument("--note")
    v.add_argument("--report")
    v.set_defaults(fn=cmd_validate)

    p = sub.add_parser("predict", help="run model.tflite on photos")
    p.add_argument("--model", required=True)
    p.add_argument("--top", type=int, default=3)
    p.add_argument("images", nargs="+")
    p.set_defaults(fn=cmd_predict)

    b = sub.add_parser("bundle", help="preinstall in the APK (refuses evaluation-only training sources)")
    b.add_argument("--model", required=True)
    b.add_argument("--replaces", nargs="+", help="IDs of bundled models of the same type this one replaces")
    b.set_defaults(fn=cmd_bundle)

    f = sub.add_parser("features", help="export the feature extractor and background features for on-phone self-study")
    f.add_argument("--background", nargs="+", required=True, help="folders of <label>/ photos without pests, diseases or weeds")
    f.add_argument("--id", default="gpi-features")
    f.add_argument("--version", default="1.0.0")
    f.add_argument("--arch", choices=sorted(ARCHS), default="large")
    f.add_argument("--size", type=int, default=224)
    f.add_argument("--quantize", choices=["float16", "dynamic", "none"], default="float16")
    f.set_defaults(fn=cmd_features)

    a = ap.parse_args(argv)
    return a.fn(a)


if __name__ == "__main__":
    sys.exit(main())
