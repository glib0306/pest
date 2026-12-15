"""Checks of cnn.py that need no TensorFlow: temperature scaling, calibration error and the held-out split.
With TensorFlow installed (--tflite) it also exports a tiny Keras model and checks that model.tflite gives the
same probabilities as the formula in TfliteModel.java.

    python tests/test_cnn.py [--tflite]
"""
import os
import shutil
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
sys.path.insert(0, ROOT)
try:
    import numpy as np
except ImportError:
    print("SKIPPED: numpy is not installed (pip install numpy)")
    sys.exit(0)
import cnn  # noqa: E402
from gpi_selfstudy import synth  # noqa: E402

fails = []


def check(cond, msg):
    print(("  ok    " if cond else "  FAIL  ") + msg)
    if not cond:
        fails.append(msg)


def calibrated(n=4000, seed=0):
    """Logits z and labels drawn from softmax(z): perfectly calibrated at T = 1."""
    rng = np.random.RandomState(seed)
    z = rng.normal(0, 1.5, (n, 4))
    p = cnn.softmax(z)
    y = np.array([rng.choice(4, p=r) for r in p])
    return z, y


def main():
    z0, y = calibrated()
    z = z0 * 2.5                       # too sure of itself: the true temperature is 2.5
    t = cnn.fit_temperature(z, y)
    check(2.1 < t < 2.9, "temperature found for an overconfident model: T = %.2f (true 2.5)" % t)
    check(cnn.nll(z, y, t) < cnn.nll(z, y, 1.0), "scaling lowers the negative log-likelihood")
    check(cnn.ece(cnn.softmax(z / t), y) < cnn.ece(cnn.softmax(z), y), "scaling lowers the calibration error")
    check(np.array_equal(cnn.softmax(z).argmax(1), cnn.softmax(z / t).argmax(1)), "scaling never changes the top answer")
    ts = cnn.fit_temperature(z0 * 0.5, y)   # not sure enough: the true temperature is 0.5
    check(0.4 < ts < 0.6, "temperature found for an underconfident model: T = %.2f (true 0.5)" % ts)

    tmp = tempfile.mkdtemp(prefix="gpi_cnn_")
    try:
        synth.generate(os.path.join(tmp, "a"), per_class=6, seed=3)
        items = cnn.photos([os.path.join(tmp, "a")])
        tr, va = cnn.holdout(items, 0.3)
        check(len(tr) + len(va) == len(items) and va and tr, "held-out split: %d + %d photos" % (len(tr), len(va)))
        tr2, va2 = cnn.holdout(items, 0.3)
        check([i.path for i in va] == [i.path for i in va2], "held-out split is the same every time")
        # a re-saved copy of a held-out photo lands on the same side
        from PIL import Image
        src = va[0].path
        cp = os.path.join(os.path.dirname(src), "copy_" + os.path.basename(src).rsplit(".", 1)[0] + ".png")
        Image.open(src).save(cp)
        tr3, va3 = cnn.holdout(cnn.photos([os.path.join(tmp, "a")]), 0.3)
        check(cp in [i.path for i in va3], "a re-saved copy of a held-out photo is held out too")
        im = cnn.load_rgb(src, 96)
        check(im.size == (96, 96) and im.mode == "RGB", "photo scaled whole to 96 x 96 RGB")

        if "--tflite" in sys.argv:
            tflite_roundtrip(tmp, src)
    finally:
        shutil.rmtree(tmp, ignore_errors=True)
    print("ALL PASSED" if not fails else "%d FAILED" % len(fails))
    return 1 if fails else 0


def tflite_roundtrip(tmp, photo):
    """Exports a tiny model and checks Runner (the app's formula) against Keras + softmax(logits / T)."""
    import json
    t = cnn.tf()
    x = t.keras.Input((32, 32, 3))
    y = t.keras.layers.Dense(3)(t.keras.layers.GlobalAveragePooling2D()(t.keras.layers.Rescaling(1 / 255.0)(x)))
    m = t.keras.Model(x, y)
    folder = os.path.join(tmp, "m")
    os.makedirs(folder)
    cnn.export(m, os.path.join(folder, cnn.MODEL_FILE), "none")
    meta = {"format": "tflite", "file": cnn.MODEL_FILE, "labels": ["a", "b", "c"], "input": {"size": 32, "scale": 1.0, "offset": 0.0},
            "output": "logits", "calibration": {"temperature": 1.7},
            "checksum": "sha256:" + cnn.modelio.sha256(os.path.join(folder, cnn.MODEL_FILE))}
    with open(os.path.join(folder, "metadata.json"), "w") as f:
        json.dump(meta, f)
    run = cnn.Runner(folder)
    want = cnn.softmax(m.predict(cnn.arr(cnn.load_rgb(photo, 32))[None], verbose=0) / 1.7)[0]
    got = run.probs(photo)
    check(np.allclose(want, got, atol=1e-4), "model.tflite with T = 1.7 matches Keras: %s" % np.round(got, 4))
    with open(os.path.join(folder, cnn.MODEL_FILE), "ab") as f:
        f.write(b"x")
    try:
        cnn.Runner(folder)
        check(False, "changed model file refused")
    except SystemExit:
        check(True, "changed model file refused (checksum)")


if __name__ == "__main__":
    sys.exit(main())
