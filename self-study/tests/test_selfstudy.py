"""End-to-end check of the self-study commands on a small synthetic set (about 30 seconds).

    python tests/test_selfstudy.py
"""
import csv
import json
import os
import shutil
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
sys.path.insert(0, ROOT)
import study  # noqa: E402
from gpi_selfstudy import features, modelio, synth  # noqa: E402

fails = []


def check(cond, msg):
    print(("  ok    " if cond else "  FAIL  ") + msg)
    if not cond:
        fails.append(msg)


def main():
    tmp = tempfile.mkdtemp(prefix="gpi_selfstudy_")
    try:
        base = os.path.join(tmp, "base")
        new = os.path.join(tmp, "new")
        out = os.path.join(tmp, "models")
        synth.generate(base, 40, seed=11, classes=["healthy", "powdery_coating", "not_a_leaf"])
        synth.generate(new, 40, seed=12, classes=["healthy", "powdery_coating", "not_a_leaf", "chlorosis"])

        print("train")
        study.main(["train", "--data", base, "--labels", os.path.join(ROOT, "labels", "leaf_symptom.json"),
                    "--type", "LeafSymptom", "--id", "t-leaf", "--version", "1.0.0", "--epochs", "40", "--out", out,
                    "--augment", "1", "--ensemble", "2"])
        m1 = os.path.join(out, "LeafSymptom", "t-leaf_v1.0.0")
        meta = json.load(open(os.path.join(m1, "metadata.json"), encoding="utf-8"))
        check(meta["checksum"] == "sha256:" + modelio.sha256(os.path.join(m1, "model.gpim")), "metadata checksum matches model.gpim")
        check(meta["training"]["augment"] == 1 and meta["dataset"]["images"] == 120, "augmentation recorded; dataset counts real photos only")
        check(meta["metrics"]["validation_images"] < 40, "validation uses real photos only (no augmented variants)")
        check("ensemble" in meta["architecture"] and len(json.load(open(os.path.join(m1, "model.gpim")))["members"]) == 2,
              "ensemble of 2 networks stored as members")
        check(meta["features"] == features.VERSION and meta["format"] == "gpi-lite", "format and feature version recorded")
        check(meta["metrics"]["accuracy"] >= 0.8, "accuracy on 3 easy classes >= 80%% (got %.2f)" % meta["metrics"]["accuracy"])
        check(any(l.get("keywords") for l in meta["labels"]), "symptom keywords carried into metadata")
        body = json.load(open(os.path.join(m1, "model.gpim"), encoding="utf-8"))
        mem = body["members"][0]
        check(len(mem["mean"]) == features.SIZE and len(mem["layers"][-1]["b"]) == 3, "model shape %d -> 3" % features.SIZE)

        print("restudy with a new class")
        study.main(["restudy", "--model", m1, "--data", new, "--replay", base, "--epochs", "30", "--out", out, "--force"])
        m2 = os.path.join(out, "LeafSymptom", "t-leaf_v1.1.0")
        meta2 = json.load(open(os.path.join(m2, "metadata.json"), encoding="utf-8"))
        check(meta2["version"] == "1.1.0", "version bumped to 1.1.0")
        check([l["id"] for l in meta2["labels"]][-1] == "chlorosis", "new class appended after the old ones")
        b2 = json.load(open(os.path.join(m2, "model.gpim"), encoding="utf-8"))
        check(all(len(m["layers"][-1]["b"]) == 4 for m in b2["members"]), "every ensemble member re-studied with the new class")
        check(meta2["lineage"][-1]["version"] == "1.0.0", "lineage records the previous version")
        check(meta2["training"]["method"] == "restudy", "training method recorded")

        print("evaluate / predict")
        study.main(["evaluate", "--model", m2, "--data", new, "--report", os.path.join(tmp, "rep")])
        check(os.path.exists(os.path.join(tmp, "rep", "report.md")), "evaluation report written")
        img = os.path.join(new, "chlorosis", sorted(os.listdir(os.path.join(new, "chlorosis")))[0])
        study.main(["predict", "--model", m2, img])

        print("suggest (active learning)")
        sug = os.path.join(tmp, "to_label")
        study.main(["suggest", "--model", m2, "--photos", new, "--out", sug, "--top", "5"])
        rows = list(csv.DictReader(open(os.path.join(sug, "suggestions.csv"), encoding="utf-8")))
        check(len(rows) == 160, "every photo ranked")
        check(all(float(rows[i]["margin"]) <= float(rows[i + 1]["margin"]) for i in range(len(rows) - 1)), "most uncertain first")
        copied = sum(len(fs) for _, _, fs in os.walk(sug)) - 1
        check(copied == 5, "top 5 copied into predicted-label folders")

        print("tamper check")
        with open(os.path.join(m2, "model.gpim"), "a") as f:
            f.write(" ")
        try:
            modelio.load(m2)
            check(False, "modified model is rejected")
        except SystemExit:
            check(True, "modified model is rejected")

        print("import-gpi")
        imgs = os.path.join(tmp, "phone_images")
        os.makedirs(imgs)
        shutil.copy(img, os.path.join(imgs, "id_1.jpg"))
        shutil.copy(img, os.path.join(imgs, "id_2.jpg"))
        shutil.copy(img, os.path.join(imgs, "id_3.jpg"))
        csvp = os.path.join(tmp, "detections_1.csv")
        with open(csvp, "w", newline="", encoding="utf-8") as f:
            w = csv.writer(f)
            w.writerow(["id", "image_path", "pest_code", "review_status", "verified_code"])
            w.writerow([1, "/storage/x/GPI/Images/id_1.jpg", "P001", "confirmed", "P001"])
            w.writerow([2, "/storage/x/GPI/Images/id_2.jpg", "P001", "corrected", "P002"])
            w.writerow([3, "/storage/x/GPI/Images/id_3.jpg", "P003", "", ""])
        field = os.path.join(tmp, "field")
        study.main(["import-gpi", "--csv", csvp, "--images", imgs, "--out", field])
        check(os.path.exists(os.path.join(field, "P001", "id_1.jpg")), "confirmed photo filed under its code")
        check(os.path.exists(os.path.join(field, "P002", "id_2.jpg")), "corrected photo filed under the expert's code")
        check(not os.path.exists(os.path.join(field, "P003")), "unreviewed photo skipped by default")
    finally:
        shutil.rmtree(tmp, ignore_errors=True)

    # field-validation gate: unvalidated models never say "Likely" (same rule as Confidence.cap in the app)
    from gpi_selfstudy import evaluate as _ev, modelio as _mio
    ranked = [(1, 0.95), (0, 0.05)]
    check(_ev.level(ranked, ["healthy", "spot"]) == "Likely" and
          _ev.level(ranked, ["healthy", "spot"], field_validated=False) == "Possible",
          "unvalidated model capped at 'Possible'")
    tmpv = tempfile.mkdtemp(prefix="gpi_valid_")
    try:
        with open(os.path.join(tmpv, "metadata.json"), "w") as f:
            json.dump({"id": "x", "checksum": "sha256:abc"}, f)
        check(not _mio.field_validated(json.load(open(os.path.join(tmpv, "metadata.json")))), "missing validation counts as not validated")
        m = _mio.update_metadata(tmpv, {"validation": {"field": True, "images": 120}})
        check(_mio.field_validated(m) and m["checksum"] == "sha256:abc", "validation record written, checksum untouched")
    finally:
        shutil.rmtree(tmpv, ignore_errors=True)

    # sliding-window localiser
    from gpi_selfstudy import locate as _loc
    import random as _rl
    ok = all(p[0] == 0 and p[-1] == L - d and all(0 < b - a <= d // 2 + 1 for a, b in zip(p, p[1:]))
             for L in (100, 427, 640, 641) for d in (48, 142, 213, 320) if L > d for p in [_loc.positions(L, d)])
    check(ok and _loc.positions(50, 64) == [0], "window positions cover the photo, half a window apart, flush with both edges")
    check(_loc.work_size(4000, 3000) == (640, 480) and _loc.work_size(300, 200) == (300, 200), "working size: long side 640 at most")

    class _Fake(object):   # 'spot' where the window's mean red is high, else healthy
        def predict(self, f):
            return [0.1, 0.9] if f[0] > 0.5 else [0.9, 0.1]
    from PIL import Image as _Im
    im = _Im.new("RGB", (300, 200), (40, 140, 40))
    im.paste((200, 60, 40), (210, 120, 300, 200))
    _feat = _loc.features.from_image
    _loc.features.from_image = lambda c: [sum(p[0] for p in c.getdata()) / (255.0 * c.size[0] * c.size[1]) * 3]
    try:
        r = _loc.locate_work(im, _Fake(), ["healthy", "spot"])
    finally:
        _loc.features.from_image = _feat
    regs = r["regions"]
    check(regs and all(g["label"] == "spot" for g in regs) and len(regs) <= _loc.MAX_REGIONS
          and all(g["x"] + g["w"] > 210 and g["y"] + g["h"] > 120 for g in regs),
          "localiser boxes only the symptom corner, never a background label (%d region(s))" % len(regs))
    w = synth.window_sample("necrotic_spots", _rl.Random("t/w"))
    check(w is not None and 100 <= w.size[0] <= 240 and w.size[0] == w.size[1], "synthetic window crop: square, a third to a half of a scene")

    # numpy back end: same training as plain Python, to rounding
    from gpi_selfstudy import nn as _nn
    if _nn.resolve_backend("auto") == "numpy":
        import random as _r
        g = _r.Random(4)
        X = [[g.gauss(c % 3, 1) + 0.1 * j for j in range(16)] for c in range(120)]
        Y = [c % 4 for c in range(120)]
        V = [([g.gauss(c % 3, 1) + 0.1 * j for j in range(16)], c % 4) for c in range(40)]
        nets = {}
        for be in ("python", "numpy"):
            n = _nn.Net(16, 8, 4, seed=2)
            n.fit_scaler(X)
            h = n.train(X, Y, epochs=5, val=V, class_weight=[1.0, 1.3, 0.8, 1.0], backend=be)
            nets[be] = (n, h)
        diff = max(abs(a - b) for La, Lb in zip(nets["python"][0].layers, nets["numpy"][0].layers)
                   for ra, rb in zip(La["w"] + [La["b"]], Lb["w"] + [Lb["b"]]) for a, b in zip(ra, rb))
        check(diff < 1e-9, "numpy back end matches plain Python (max weight difference %.1e)" % diff)
        check(nets["python"][1] == nets["numpy"][1], "numpy back end gives the same training history")
        check(isinstance(nets["numpy"][0].layers[0]["w"][0][0], float), "numpy-trained weights are plain floats")
    else:
        print("  skip  numpy back end (numpy not installed)")
    # split: near-duplicates stay on one side, a photo under two labels is dropped, an excluded set is respected
    from PIL import Image as _Im, ImageDraw as _Dr
    tsp = tempfile.mkdtemp(prefix="gpi_split_")
    try:
        raw, ind = os.path.join(tsp, "raw"), os.path.join(tsp, "independent", "healthy")
        for d in ("healthy", "chlorosis", ind):
            os.makedirs(os.path.join(raw, d) if d != ind else d)

        def pic(path, k, scale=1.0):
            im = _Im.new("RGB", (200, 200), (20 + (k * 37) % 200, 120, (k * 91) % 255))
            dr = _Dr.Draw(im)
            for j in range(6):
                dr.rectangle([(k * 13 + j * 29) % 160, (k * 7 + j * 41) % 160, (k * 13 + j * 29) % 160 + 30, (k * 7 + j * 41) % 160 + 20],
                             fill=((k * 50 + j * 60) % 255, (j * 80) % 255, (k * 20) % 255))
            if scale != 1.0:
                im = im.resize((int(200 * scale), int(200 * scale)))
            im.save(path, quality=90)
        for k in range(20):
            pic(os.path.join(raw, "healthy", "h%02d.jpg" % k), k)
            pic(os.path.join(raw, "chlorosis", "c%02d.jpg" % k), 100 + k)
        pic(os.path.join(raw, "healthy", "h00_copy.jpg"), 0, 0.8)       # near-duplicate of h00
        pic(os.path.join(raw, "chlorosis", "both.jpg"), 5, 0.9)         # same photo as h05 under another label
        pic(os.path.join(ind, "x.jpg"), 7, 1.2)                         # h07 is in the independent test set
        study.main(["split", "--data", raw, "--out", tsp, "--test", "0.3", "--exclude", os.path.dirname(ind)])
        sides = dict((s, set(os.listdir(os.path.join(tsp, s, "healthy")))) for s in ("train", "test"))
        check(("h00.jpg" in sides["test"]) == ("h00_copy.jpg" in sides["test"]), "split keeps near-duplicates on one side")
        allf = sides["train"] | sides["test"] | set(os.listdir(os.path.join(tsp, "train", "chlorosis"))) | set(os.listdir(os.path.join(tsp, "test", "chlorosis")))
        check("h05.jpg" not in allf and "both.jpg" not in allf, "split drops a photo found under two labels")
        check("h07.jpg" not in allf, "split drops photos that match the independent test set")
        check(5 <= len(sides["test"]) <= 7, "split puts about the test fraction in test (%d of 18)" % len(sides["test"]))
    finally:
        shutil.rmtree(tsp, ignore_errors=True)

    print("ALL PASSED" if not fails else "%d FAILED" % len(fails))
    return 1 if fails else 0


if __name__ == "__main__":
    sys.exit(main())
