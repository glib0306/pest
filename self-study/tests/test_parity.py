"""Checks that the phone (Java) and this project (Python) compute the same features and predictions.

Compiles apk/.../ai/GpiLiteFeatures.java + GpiLiteNet.java with a desktop JDK (javac on PATH, JAVA_HOME,
or Android Studio's bundled JRE) and runs both on the same decoded pixels, including odd image sizes.
    python tests/test_parity.py [--model models/LeafSymptom/<id>_v<version>]
"""
import argparse
import glob
import os
import random
import shutil
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
sys.path.insert(0, ROOT)
from gpi_selfstudy import features, modelio, synth  # noqa: E402
from gpi_selfstudy import nn  # noqa: E402
from gpi_selfstudy.nn import Net  # noqa: E402

JAVA_SRC = os.path.join(ROOT, "..", "apk", "app", "src", "main", "java", "com", "gpi", "app", "ai")


def find_jdk():
    cands = []
    if os.environ.get("JAVA_HOME"):
        cands.append(os.path.join(os.environ["JAVA_HOME"], "bin"))
    cands += [r"C:\Program Files\Android\Android Studio\jre\bin", r"C:\Program Files\Android\Android Studio\jbr\bin"]
    for c in cands:
        if os.path.exists(os.path.join(c, "javac.exe")) or os.path.exists(os.path.join(c, "javac")):
            return os.path.join(c, "javac"), os.path.join(c, "java")
    if shutil.which("javac"):
        return "javac", "java"
    return None, None


def find_json_jar():
    if os.environ.get("GPI_JSON_JAR"):
        return os.environ["GPI_JSON_JAR"]
    pat = os.path.join(os.path.expanduser("~"), ".gradle", "caches", "modules-2", "files-2.1", "org.json", "json", "*", "*", "json-*.jar")
    jars = [j for j in glob.glob(pat) if "sources" not in j]
    return sorted(jars)[-1] if jars else None


def app_model(javac, java, tmp, imgs, model_dir):
    """Loads the model folder with the app's own GpiLiteModel (Android classes stubbed) and compares with Python."""
    jar = find_json_jar()
    if not jar:
        print("app model: SKIP (no org.json jar; set GPI_JSON_JAR)")
        return True
    out = os.path.join(tmp, "cls2")
    os.makedirs(out)
    app = os.path.join(ROOT, "..", "apk", "app", "src", "main", "java", "com", "gpi", "app")
    stubs = os.path.join(HERE, "java", "stubs")
    srcs = [os.path.join(JAVA_SRC, n) for n in ("GpiLiteFeatures.java", "GpiLiteNet.java", "AiModel.java", "GpiLiteModel.java", "Confidence.java", "GpiLiteLocator.java")]
    srcs += [os.path.join(app, "core", "IO.java"), os.path.join(HERE, "java", "AppModelMain.java"), os.path.join(HERE, "java", "LocateMain.java")]
    for dp, _, files in os.walk(stubs):
        srcs += [os.path.join(dp, f) for f in files if f.endswith(".java")]
    subprocess.check_call([javac, "-nowarn", "-encoding", "UTF-8", "-cp", jar, "-d", out] + srcs)
    res = subprocess.check_output([java, "-cp", out + os.pathsep + jar, "AppModelMain", os.path.join(tmp, "cases.txt"), model_dir]).decode("utf-8")
    lines = res.strip().splitlines()
    net, labels, meta = modelio.load(model_dir)
    from gpi_selfstudy import evaluate
    worst = 0.0
    same = True
    for im, line in zip(imgs, lines[1:]):
        lvl, probs, title = [x.strip() for x in line.split("|")]
        jp = dict((kv.split("=")[0], float(kv.split("=")[1])) for kv in probs.split())
        pp = net.predict(features.from_image(im))
        ranked = sorted(enumerate(pp), key=lambda kv: -kv[1])
        worst = max(worst, max(abs(jp[labels[i]] - pp[i]) for i in range(len(labels))))
        same = same and lvl.split(",")[0] == evaluate.level(ranked, labels, field_validated=modelio.field_validated(meta)).split(",")[0]
    print("app model %s: %d images, max probability difference %.2e, confidence levels %s"
          % (lines[0], len(imgs), worst, "identical" if same else "DIFFER"))
    return worst < 1e-6 and same and localiser(java, out, jar, tmp, net, labels, model_dir)


def localiser(java, classes, jar, tmp, net, labels, model_dir):
    """The app's GpiLiteLocator and locate.py on the same working-size pixels: same windows, regions and scores."""
    from gpi_selfstudy import locate
    from PIL import Image
    scenes = []
    for k in range(3):
        im = synth.scene(random.Random("parity-scene/%d" % k), sick=k < 2)[0]
        scenes.append(im.resize(locate.work_size(*im.size), Image.BOX))
    scenes.append(synth.render("necrotic_spots", random.Random("parity-leaf")))   # one leaf, smaller than WORK
    path = os.path.join(tmp, "loc.txt")
    with open(path, "w") as f:
        f.write("%d\n" % len(scenes))
        for im in scenes:
            f.write("%d %d\n" % im.size)
            f.write(" ".join(str((r << 16) | (g << 8) | b) for r, g, b in im.getdata()) + "\n")
    res = subprocess.check_output([java, "-cp", classes + os.pathsep + jar, "LocateMain", path, model_dir]).decode("utf-8")
    java_out = res.strip().splitlines()
    py_out = []
    for k, im in enumerate(scenes):
        r = locate.locate_work(im, net, labels)
        py_out.append("image %d windows %d" % (k, r["windows"]))
        for g in r["regions"]:
            py_out.append("%s %.9f %d %d %d %d" % (g["label"], g["score"], g["x"], g["y"], g["w"], g["h"]))
    same = len(java_out) == len(py_out)
    worst = 0.0
    for jl, pl in zip(java_out, py_out):
        jt, pt = jl.split(), pl.split()
        if jt[0] == "image":
            same = same and jt == pt
        else:
            same = same and jt[0] == pt[0] and jt[2:] == pt[2:]
            worst = max(worst, abs(float(jt[1]) - float(pt[1])))
    regions = sum(1 for l in py_out if not l.startswith("image"))
    print("localiser: %d images, %d regions, windows and boxes %s, max score difference %.2e"
          % (len(scenes), regions, "identical" if same else "DIFFER", worst))
    if not same:
        print("  java:   " + " / ".join(java_out))
        print("  python: " + " / ".join(py_out))
    return same and worst < 1e-6


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--model")
    a = ap.parse_args()
    javac, java = find_jdk()
    if not javac:
        print("SKIP: no JDK found (set JAVA_HOME)")
        return 0
    if a.model:
        net, labels, _ = modelio.load(a.model)
    else:
        net = Net(features.SIZE, 8, 3, seed=3)
        net.mean = [0.1] * features.SIZE
        net.std = [0.5] * features.SIZE
    rnd = random.Random(5)
    imgs = []
    for k, label in enumerate(synth.CLASSES):
        imgs.append(synth.render(label, random.Random("parity/%d" % k)))
    imgs.append(imgs[0].resize((301, 157)))      # uneven box sizes
    imgs.append(imgs[1].resize((50, 40)))        # smaller than the grid (upsampling)
    imgs.append(imgs[2].resize((1000, 750)))     # phone-sized
    tmp = tempfile.mkdtemp(prefix="gpi_parity_")
    try:
        with open(os.path.join(tmp, "cases.txt"), "w") as f:
            f.write("%d\n" % len(imgs))
            for im in imgs:
                f.write("%d %d\n" % im.size)
                f.write(" ".join(str((r << 16) | (g << 8) | b) for r, g, b in im.getdata()))
                f.write("\n")
        rn = nn.from_dict(net.to_dict())
        rn = rn.members[0] if hasattr(rn, "members") else rn   # engine check: one network
        with open(os.path.join(tmp, "net.txt"), "w") as f:
            f.write("%d\n%s\n%s\n%d\n" % (len(rn.mean), " ".join(repr(v) for v in rn.mean), " ".join(repr(v) for v in rn.std), len(rn.layers)))
            for L in rn.layers:
                f.write("%d %d\n" % (len(L["w"]), len(L["w"][0])))
                for row in L["w"]:
                    f.write(" ".join(repr(v) for v in row) + "\n")
                f.write(" ".join(repr(v) for v in L["b"]) + "\n")
        out = os.path.join(tmp, "cls")
        os.makedirs(out)
        srcs = [os.path.join(JAVA_SRC, "GpiLiteFeatures.java"), os.path.join(JAVA_SRC, "GpiLiteNet.java"), os.path.join(HERE, "java", "ParityMain.java")]
        subprocess.check_call([javac, "-nowarn", "-d", out] + srcs)
        res = subprocess.check_output([java, "-cp", out, "ParityMain", os.path.join(tmp, "cases.txt"), os.path.join(tmp, "net.txt")]).decode()
        worst_f = worst_p = 0.0
        grid_diff = 0
        for im, line in zip(imgs, res.strip().splitlines()):
            jf, jp = line.split("|")
            jf = [float(v) for v in jf.split()]
            jp = [float(v) for v in jp.split()]
            pf = features.from_image(im)
            pp = rn.predict(pf)
            d = [abs(x - y) for x, y in zip(jf, pf)]
            if max(d) > 1e-9:
                k = d.index(max(d))
                print("  %dx%d: largest difference %.2e in %s" % (im.size[0], im.size[1], max(d), features.NAMES[k]))
            worst_f = max(worst_f, max(d))
            worst_p = max(worst_p, max(abs(x - y) for x, y in zip(jp, pp)))
        print("engine: images %d, max feature difference %.2e, max probability difference %.2e" % (len(imgs), worst_f, worst_p))
        ok = worst_f < 1e-9 and worst_p < 1e-9
        if a.model:
            ok = app_model(javac, java, tmp, imgs, a.model) and ok
        print("PASS" if ok else "FAIL")
        return 0 if ok else 1
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
