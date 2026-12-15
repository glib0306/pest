"""Sliding-window localiser: where on a photo the model sees a symptom. Twin of GpiLiteLocator.java.

The photo is scaled so its long side is at most WORK pixels, then covered by square windows of half and a
third of the short side, overlapping by half. Each window is classified with the usual GPI Lite features.
Windows whose top label is a symptom (not a background label) with probability >= min_score become candidate
regions; the strongest are kept and overlapping weaker ones dropped. Window positions use integer arithmetic
so the phone finds exactly the same windows (docs/FEATURES.md, section 7).
"""
from PIL import Image, ImageDraw

from . import features

WORK = 640
DIVISORS = (2, 3)
MIN_SIDE = 48
MAX_REGIONS = 6
IOU = 0.3
INSIDE = 0.6
BACKGROUND = ("healthy", "other", "not_a_pest", "not_a_leaf")


def work_size(w, h):
    m = max(w, h)
    if m <= WORK:
        return w, h
    return max(1, (w * WORK + m // 2) // m), max(1, (h * WORK + m // 2) // m)


def positions(length, side):
    if length <= side:
        return [0]
    n = ((length - side) * 2 + side - 1) // side + 1
    return [(2 * i * (length - side) + (n - 1)) // (2 * (n - 1)) for i in range(n)]


def background(label):
    return label.lower() in BACKGROUND


def _area(r):
    return float(r["w"] * r["h"])


def _overlap(a, b):
    ix = min(a["x"] + a["w"], b["x"] + b["w"]) - max(a["x"], b["x"])
    iy = min(a["y"] + a["h"], b["y"] + b["h"]) - max(a["y"], b["y"])
    return 0.0 if ix <= 0 or iy <= 0 else float(ix * iy)


def locate_work(im, net, labels, min_score=0.50):
    """im: RGB image already at the working size. Returns {"width", "height", "windows", "regions"}."""
    w, h = im.size
    short = min(w, h)
    cand = []
    windows = 0
    for div in DIVISORS:
        side = max(min(MIN_SIDE, short), short // div)
        for y in positions(h, side):
            for x in positions(w, side):
                p = net.predict(features.from_image(im.crop((x, y, x + side, y + side))))
                windows += 1
                top = max(range(len(p)), key=lambda k: (p[k], -k))
                if p[top] >= min_score and not background(labels[top]):
                    cand.append({"label": labels[top], "score": p[top], "x": x, "y": y, "w": side, "h": side})
    cand.sort(key=lambda r: -r["score"])   # stable: equal scores keep scan order, as in Java
    kept = []
    for c in cand:
        drop = False
        for k in kept:
            inter = _overlap(c, k)
            if inter / (_area(c) + _area(k) - inter) > IOU or inter / min(_area(c), _area(k)) > INSIDE:
                drop = True
                break
        if not drop:
            kept.append(c)
        if len(kept) == MAX_REGIONS:
            break
    return {"width": w, "height": h, "windows": windows, "regions": kept}


def locate(im, net, labels, min_score=0.50):
    """Any photo: scaled to the working size first (Pillow BOX; the phone uses Android's bilinear scaling)."""
    im = im.convert("RGB")
    ws = work_size(*im.size)
    if ws != im.size:
        im = im.resize(ws, Image.BOX)
    return locate_work(im, net, labels, min_score)


COLOURS = [(230, 57, 70), (244, 162, 97), (42, 157, 143), (69, 123, 157), (131, 56, 236), (255, 190, 11)]


def draw(im, result, titles=None):
    """A copy of the photo with the regions drawn on it (scaled from working-image coordinates)."""
    out = im.convert("RGB").copy()
    sx = out.size[0] / float(result["width"])
    sy = out.size[1] / float(result["height"])
    d = ImageDraw.Draw(out)
    lw = max(2, out.size[0] // 200)
    order = []
    for r in result["regions"]:
        if r["label"] not in order:
            order.append(r["label"])
    for r in result["regions"]:
        c = COLOURS[order.index(r["label"]) % len(COLOURS)]
        box = [r["x"] * sx, r["y"] * sy, (r["x"] + r["w"]) * sx, (r["y"] + r["h"]) * sy]
        d.rectangle(box, outline=c, width=lw)
        text = "%s %.0f%%" % ((titles or {}).get(r["label"], r["label"]), r["score"] * 100)
        tw, th = d.textsize(text)
        d.rectangle([box[0], box[1], box[0] + tw + 6, box[1] + th + 4], fill=c)
        d.text((box[0] + 3, box[1] + 2), text, fill=(255, 255, 255))
    return out


def _bench_one(args):
    model_dir, k, sick, min_score = args
    import random
    from . import modelio, synth
    net, labels, _ = modelio.load(model_dir)
    im, label, symp, _cover = synth.scene(random.Random("bench/%d/%d" % (k, sick)), sick=sick)
    res = locate(im, net, labels, min_score)
    sx = im.size[0] / float(res["width"])
    sy = im.size[1] / float(res["height"])
    found = False
    wrong_place = wrong_label = 0
    for r in res["regions"]:
        box = (int(r["x"] * sx), int(r["y"] * sy), int((r["x"] + r["w"]) * sx), int((r["y"] + r["h"]) * sy))
        on = symp.crop(box).getbbox() is not None
        if not on:
            wrong_place += 1
        elif r["label"] == label:
            found = True
        else:
            wrong_label += 1
    return {"sick": sick, "label": label, "found": found, "wrong_place": wrong_place,
            "wrong_label": wrong_label, "regions": len(res["regions"])}


def bench(model_dir, n=40, workers=None, log=None, min_score=0.50):
    """Synthetic scenes with known symptom positions: n with one symptomatic leaf and n/2 with healthy leaves only.
    found: the symptom got a region with the right label. wrong place: a region with no symptom under it."""
    import multiprocessing
    import os
    jobs = [(model_dir, k, True, min_score) for k in range(n)] + [(model_dir, k, False, min_score) for k in range(max(1, n // 2))]
    pool = multiprocessing.Pool(max(1, min(workers or os.cpu_count() or 1, len(jobs))))
    try:
        out = pool.map(_bench_one, jobs)
    finally:
        pool.close()
        pool.join()
    sick = [o for o in out if o["sick"]]
    healthy = [o for o in out if not o["sick"]]
    by = {}
    for o in sick:
        by.setdefault(o["label"], []).append(o["found"])
    rep = {
        "scenes_with_symptom": len(sick),
        "found": sum(o["found"] for o in sick) / float(len(sick)),
        "found_by_label": dict((l, round(sum(v) / float(len(v)), 3)) for l, v in sorted(by.items())),
        "wrong_place_regions_per_scene": sum(o["wrong_place"] for o in sick) / float(len(sick)),
        "wrong_label_regions_per_scene": sum(o["wrong_label"] for o in sick) / float(len(sick)),
        "healthy_scenes": len(healthy),
        "healthy_scenes_with_a_region": sum(1 for o in healthy if o["regions"]) / float(len(healthy)),
    }
    if log:
        log("Localiser on %d synthetic scenes with one symptomatic leaf:" % len(sick))
        log("  symptom found with the right label: %.0f%%  (%s)" % (rep["found"] * 100,
            ", ".join("%s %.0f%%" % (l, v * 100) for l, v in rep["found_by_label"].items())))
        log("  regions where there is no symptom: %.2f per scene; wrong label on the symptom: %.2f per scene"
            % (rep["wrong_place_regions_per_scene"], rep["wrong_label_regions_per_scene"]))
        log("Healthy-only scenes (%d): %.0f%% got at least one region (false alarm)"
            % (len(healthy), rep["healthy_scenes_with_a_region"] * 100))
    return rep
