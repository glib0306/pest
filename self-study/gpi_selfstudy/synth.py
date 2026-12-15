"""Synthetic leaf photos for the starter LeafSymptom model (Pillow only).

These pictures teach the model what each symptom looks like in colour and texture: a green leaf on a
background, with yellowing, brown spots, white powder or chewed holes painted on. They are a bootstrap,
not field data: replace or extend them with real labelled photos (import-gpi, or your own folders) and
re-study the model. Every image is reproducible from the seed.
"""
import colorsys
import math
import os
import random

from PIL import Image, ImageChops, ImageDraw, ImageEnhance, ImageFilter, ImageStat

CLASSES = ["healthy", "chlorosis", "necrotic_spots", "powdery_coating", "chewing_holes", "not_a_leaf"]
S = 224


def _hsv(h, s, v):
    r, g, b = colorsys.hsv_to_rgb((h % 360) / 360.0, max(0, min(1, s)), max(0, min(1, v)))
    return int(r * 255), int(g * 255), int(b * 255)


def _noise(rnd, size, sigma, blur):
    """Grey noise around 128 drawn from rnd (reproducible), spread about sigma, optionally blurred."""
    raw = rnd.getrandbits(8 * size * size).to_bytes(size * size, "little")
    k = sigma / 74.0   # uniform 0..255 has a spread of about 74
    n = Image.frombytes("L", (size, size), raw).point(lambda p: max(0, min(255, int(128 + (p - 128) * k))))
    return n.filter(ImageFilter.GaussianBlur(blur)) if blur else n


def _background(rnd):
    kind = rnd.choice(["soil", "soil", "paper", "sky", "table", "hand", "dark", "mulch"])
    base = {
        "soil": _hsv(rnd.uniform(20, 38), rnd.uniform(0.35, 0.6), rnd.uniform(0.25, 0.5)),
        "paper": _hsv(rnd.uniform(30, 60), rnd.uniform(0.0, 0.08), rnd.uniform(0.8, 0.97)),
        "sky": _hsv(rnd.uniform(195, 220), rnd.uniform(0.1, 0.45), rnd.uniform(0.7, 0.95)),
        "table": _hsv(rnd.uniform(22, 35), rnd.uniform(0.4, 0.65), rnd.uniform(0.45, 0.75)),
        "hand": _hsv(rnd.uniform(15, 30), rnd.uniform(0.25, 0.45), rnd.uniform(0.6, 0.9)),
        "dark": _hsv(rnd.uniform(0, 360), rnd.uniform(0.0, 0.3), rnd.uniform(0.05, 0.2)),
        "mulch": _hsv(rnd.uniform(25, 45), rnd.uniform(0.3, 0.5), rnd.uniform(0.3, 0.55)),
    }[kind]
    img = Image.new("RGB", (S, S), base)
    tex = _noise(rnd, S, rnd.uniform(20, 60), rnd.choice([0, 0.6, 1.5, 3]))
    img = Image.blend(img, Image.merge("RGB", [tex] * 3), rnd.uniform(0.08, 0.3))
    if kind in ("soil", "mulch") and rnd.random() < 0.7:
        d = ImageDraw.Draw(img)
        for _ in range(rnd.randint(5, 40)):
            x, y, r = rnd.uniform(0, S), rnd.uniform(0, S), rnd.uniform(1, 7)
            d.ellipse([x - r, y - r * rnd.uniform(0.5, 1), x + r, y + r], fill=_hsv(rnd.uniform(15, 45), rnd.uniform(0.1, 0.5), rnd.uniform(0.2, 0.7)))
    return img


def _leaf_mask(rnd):
    """Leaf outline as a polygon: pointed ellipse (lanceolate to ovate), random size and angle."""
    cx, cy = S / 2 + rnd.uniform(-25, 25), S / 2 + rnd.uniform(-25, 25)
    length = rnd.uniform(0.75, 1.5) * S / 2
    width = length * rnd.uniform(0.28, 0.65)
    ang = rnd.uniform(0, math.pi)
    tip = rnd.uniform(1.0, 1.8)
    pts = []
    for k in range(80):
        t = 2 * math.pi * k / 80
        x = length * math.cos(t)
        y = width * math.sin(t) * (abs(math.sin(t)) ** 0.1) * (1 - 0.25 * math.cos(t)) ** tip
        if rnd.random() < 0.15:
            y *= rnd.uniform(0.96, 1.04)   # slightly uneven margin
        pts.append((cx + x * math.cos(ang) - y * math.sin(ang), cy + x * math.sin(ang) + y * math.cos(ang)))
    mask = Image.new("L", (S, S), 0)
    ImageDraw.Draw(mask).polygon(pts, fill=255)
    base = (cx - length * math.cos(ang), cy - length * math.sin(ang))
    tipp = (cx + length * math.cos(ang), cy + length * math.sin(ang))
    return mask.filter(ImageFilter.GaussianBlur(0.8)), (base, tipp, ang, length, width, (cx, cy))


def _leaf(rnd, geo):
    base, tipp, ang, length, width, c = geo
    h, s, v = rnd.uniform(88, 135), rnd.uniform(0.45, 0.85), rnd.uniform(0.3, 0.7)
    leaf = Image.new("RGB", (S, S), _hsv(h, s, v))
    # lighting gradient and fine texture
    grad = Image.linear_gradient("L").resize((S, S)).rotate(rnd.uniform(0, 360))
    leaf = Image.composite(ImageEnhance.Brightness(leaf).enhance(rnd.uniform(1.1, 1.35)), leaf, grad)
    tex = _noise(rnd, S, rnd.uniform(10, 35), rnd.choice([0.5, 1, 2]))
    leaf = Image.blend(leaf, Image.merge("RGB", [tex] * 3), rnd.uniform(0.05, 0.15))
    d = ImageDraw.Draw(leaf)
    vein = _hsv(h - rnd.uniform(0, 15), s * rnd.uniform(0.4, 0.8), min(1, v * rnd.uniform(1.1, 1.45)))
    d.line([base, tipp], fill=vein, width=rnd.randint(1, 3))
    n = rnd.randint(3, 8)
    for k in range(1, n + 1):
        f = k / (n + 1.0)
        px, py = base[0] + (tipp[0] - base[0]) * f, base[1] + (tipp[1] - base[1]) * f
        for sgn in (-1, 1):
            a = ang + sgn * rnd.uniform(0.6, 1.0)
            L = width * rnd.uniform(0.6, 0.95)
            d.line([(px, py), (px + L * math.cos(a), py + L * math.sin(a))], fill=vein, width=1)
    return leaf, (h, s, v)


def _blobs(rnd, density, blur, thr):
    n = _noise(rnd, S, 80, blur)
    n = ImageEnhance.Contrast(n).enhance(3.0)
    return n.point(lambda p: 255 if p > thr - density * 60 else 0).filter(ImageFilter.GaussianBlur(1.2))


def _share(alpha, mask):
    """Fraction of the leaf covered by a symptom layer (0..1)."""
    leaf = ImageStat.Stat(mask).mean[0]
    return ImageStat.Stat(ImageChops.multiply(alpha, mask)).mean[0] / leaf if leaf > 0 else 0.0


def _chlorosis(rnd, leaf, mask, hsv):
    """Yellowing that clearly covers at least a fifth of the leaf (uniform, from the margin, or mottled)."""
    yellow = Image.new("RGB", (S, S), _hsv(rnd.uniform(44, 58), rnd.uniform(0.55, 0.85), rnd.uniform(0.65, 0.92)))
    style = rnd.choice(["uniform", "margin", "mottle", "mottle"])
    for _try in range(8):
        if style == "uniform":
            a = Image.new("L", (S, S), int(rnd.uniform(0.65, 0.9) * 255))
        elif style == "margin":
            inner = mask.filter(ImageFilter.GaussianBlur(rnd.uniform(12, 22)))
            a = ImageChops.subtract(mask, inner).point(lambda p: min(255, p * 5))
        else:
            a = _blobs(rnd, rnd.uniform(0.4, 0.8), rnd.uniform(4, 9), 150).point(lambda p: int(p * rnd.uniform(0.75, 0.95)))
        if _share(a, mask) >= 0.2:
            break
        style = "mottle" if style == "margin" else "uniform"
    a = ImageChops.multiply(a, mask)
    return Image.composite(yellow, leaf, a), a


def _spots(rnd, leaf, mask, hsv):
    out = leaf.copy()
    halo = Image.new("L", (S, S), 0)
    core = Image.new("L", (S, S), 0)
    dh, dc = ImageDraw.Draw(halo), ImageDraw.Draw(core)
    n = rnd.randint(8, 45)            # spots actually placed on the leaf: always clearly visible
    rmax = rnd.uniform(4, 13)
    placed = 0
    for _try in range(600):
        if placed >= n:
            break
        x, y = rnd.uniform(0, S), rnd.uniform(0, S)
        if mask.getpixel((int(x) % S, int(y) % S)) < 200:
            continue
        placed += 1
        r = rnd.uniform(2.5, rmax)
        e = rnd.uniform(0.7, 1.0)
        dh.ellipse([x - r * 1.7, y - r * 1.7 * e, x + r * 1.7, y + r * 1.7 * e], fill=255)
        dc.ellipse([x - r, y - r * e, x + r, y + r * e], fill=255)
    if rnd.random() < 0.7:
        yellow = Image.new("RGB", (S, S), _hsv(rnd.uniform(40, 58), 0.7, 0.8))
        out = Image.composite(yellow, out, halo.filter(ImageFilter.GaussianBlur(2)).point(lambda p: int(p * 0.7)))
    brown = Image.new("RGB", (S, S), _hsv(rnd.uniform(12, 35), rnd.uniform(0.45, 0.8), rnd.uniform(0.12, 0.42)))
    tex = _noise(rnd, S, 40, 0.5)
    brown = Image.blend(brown, Image.merge("RGB", [tex] * 3), 0.12)
    out = Image.composite(brown, out, core.filter(ImageFilter.GaussianBlur(rnd.uniform(0.4, 1.2))))
    return Image.composite(out, leaf, mask), ImageChops.multiply(core, mask)


def _powdery(rnd, leaf, mask, hsv):
    white = Image.new("RGB", (S, S), _hsv(rnd.uniform(60, 120), rnd.uniform(0.0, 0.08), rnd.uniform(0.85, 0.98)))
    for _try in range(8):                 # white coating on at least 15 % of the leaf
        a = _blobs(rnd, rnd.uniform(0.4, 0.9), rnd.uniform(2, 6), 140)
        fine = _noise(rnd, S, 90, 0.6).point(lambda p: 255 if p > 150 else 0)
        a = ImageChops.multiply(a, ImageChops.lighter(fine, Image.new("L", (S, S), int(rnd.uniform(0.45, 0.75) * 255))))
        a = a.point(lambda p: int(p * rnd.uniform(0.7, 0.95)))
        if _share(a, mask) >= 0.15:
            break
    a = ImageChops.multiply(a, mask)
    return Image.composite(white, leaf, a), a


def _holes(rnd, leaf, mask, hsv):
    m = mask.copy()
    d = ImageDraw.Draw(m)
    rim = Image.new("L", (S, S), 0)
    dr = ImageDraw.Draw(rim)
    n = rnd.randint(3, 14)            # holes centred on the leaf, big enough to see
    for _ in range(n):
        for _try in range(50):
            x, y = rnd.uniform(0, S), rnd.uniform(0, S)
            if mask.getpixel((int(x), int(y))) > 200:
                break
        r = rnd.uniform(6, 22)
        pts = [(x + r * rnd.uniform(0.5, 1.2) * math.cos(t), y + r * rnd.uniform(0.5, 1.2) * math.sin(t))
               for t in [2 * math.pi * k / 9 for k in range(9)]]
        dr.polygon(pts, fill=255)
        d.polygon(pts, fill=0)
    rim = ImageChops.subtract(rim.filter(ImageFilter.MaxFilter(5)), rim)
    brown = Image.new("RGB", (S, S), _hsv(rnd.uniform(20, 40), 0.6, 0.35))
    leaf = Image.composite(brown, leaf, rim.point(lambda p: int(p * rnd.uniform(0.4, 0.8))))
    return leaf, m, ImageChops.subtract(mask, m)


def _not_leaf(rnd, bg):
    d = ImageDraw.Draw(bg)
    kind = rnd.choice(["plain", "stones", "trap", "shapes", "plain"])
    if kind == "stones":
        for _ in range(rnd.randint(3, 15)):
            x, y, r = rnd.uniform(0, S), rnd.uniform(0, S), rnd.uniform(6, 30)
            d.ellipse([x - r, y - r * 0.7, x + r, y + r * 0.7], fill=_hsv(rnd.uniform(0, 60), rnd.uniform(0, 0.25), rnd.uniform(0.3, 0.8)))
    elif kind == "trap":
        bg = Image.new("RGB", (S, S), _hsv(rnd.uniform(52, 62), rnd.uniform(0.75, 1), rnd.uniform(0.75, 0.95)))
        d = ImageDraw.Draw(bg)
        for _ in range(rnd.randint(0, 40)):
            x, y, r = rnd.uniform(0, S), rnd.uniform(0, S), rnd.uniform(1, 4)
            d.ellipse([x - r, y - r, x + r, y + r], fill=_hsv(0, 0, rnd.uniform(0.05, 0.3)))
    elif kind == "shapes":
        for _ in range(rnd.randint(2, 8)):
            x, y, r = rnd.uniform(0, S), rnd.uniform(0, S), rnd.uniform(10, 50)
            col = _hsv(rnd.choice([rnd.uniform(0, 50), rnd.uniform(180, 340)]), rnd.uniform(0.2, 0.9), rnd.uniform(0.3, 0.9))
            d.rectangle([x - r, y - r, x + r * rnd.uniform(0.5, 1.5), y + r], fill=col)
    return bg


def _leaf_layer(label, rnd):
    """One leaf on an S x S layer: (leaf image, mask, symptom alpha or None)."""
    mask, geo = _leaf_mask(rnd)
    leaf, hsv = _leaf(rnd, geo)
    alpha = None
    if label == "chlorosis":
        leaf, alpha = _chlorosis(rnd, leaf, mask, hsv)
    elif label == "necrotic_spots":
        leaf, alpha = _spots(rnd, leaf, mask, hsv)
    elif label == "powdery_coating":
        leaf, alpha = _powdery(rnd, leaf, mask, hsv)
    elif label == "chewing_holes":
        leaf, mask, alpha = _holes(rnd, leaf, mask, hsv)
    elif label == "healthy" and rnd.random() < 0.3:
        # natural variation that is not disease: a few small light flecks or a slightly paler leaf
        leaf = ImageEnhance.Color(leaf).enhance(rnd.uniform(0.92, 1.1))
    return leaf, mask, alpha


def _camera(img, rnd):
    """Exposure, colour cast, blur and mirror, as a phone camera adds them."""
    img = ImageEnhance.Brightness(img).enhance(rnd.uniform(0.75, 1.25))
    img = ImageEnhance.Contrast(img).enhance(rnd.uniform(0.8, 1.2))
    img = ImageEnhance.Color(img).enhance(rnd.uniform(0.85, 1.15))
    if rnd.random() < 0.4:
        cast = Image.new("RGB", img.size, _hsv(rnd.choice([30, 210]), 0.5, 0.8))
        img = Image.blend(img, cast, rnd.uniform(0.02, 0.08))
    if rnd.random() < 0.3:
        img = img.filter(ImageFilter.GaussianBlur(rnd.uniform(0.3, 1.2)))
    flip = rnd.random() < 0.5
    return img.transpose(Image.FLIP_LEFT_RIGHT) if flip else img, flip


def render(label, rnd):
    bg = _background(rnd)
    if label == "not_a_leaf":
        img = _not_leaf(rnd, bg)
    else:
        leaf, mask, _ = _leaf_layer(label, rnd)
        if rnd.random() < 0.35:
            # shadow under the leaf
            sh = mask.filter(ImageFilter.GaussianBlur(6)).transform((S, S), Image.AFFINE, (1, 0, -rnd.uniform(2, 8), 0, 1, -rnd.uniform(2, 8)))
            bg = Image.composite(ImageEnhance.Brightness(bg).enhance(0.6), bg, sh)
        img = Image.composite(leaf, bg, mask)
    return _camera(img, rnd)[0]


def generate(out, per_class=250, seed=1, classes=None, log=None):
    classes = classes or CLASSES
    for ci, label in enumerate(classes):
        folder = os.path.join(out, label)
        if not os.path.isdir(folder):
            os.makedirs(folder)
        for k in range(per_class):
            rnd = random.Random("%d/%s/%d" % (seed, label, k))
            path = os.path.join(folder, "syn_%s_%04d.jpg" % (label, k))
            if os.path.exists(path):
                continue
            render(label, rnd).save(path, quality=rnd.randint(70, 94))
        if log:
            log("  %s: %d images" % (label, per_class))


SYMPTOMS = ["chlorosis", "necrotic_spots", "powdery_coating", "chewing_holes"]
# least share of a window the symptom must cover for the window to count as showing it
WINDOW_MIN = {"chlorosis": 0.10, "powdery_coating": 0.08, "necrotic_spots": 0.012, "chewing_holes": 0.02}


def _scene(rnd, labels, cols, rows):
    """Several leaves on one background (a plant or a handful of leaves), one per grid cell, shifted so they
    overlap. Returns (image, leaf cover L-mask, symptom L-mask), all cols*S x rows*S; later leaves hide earlier ones."""
    W, H = cols * S, rows * S
    img = _background(rnd).resize((W, H), Image.BICUBIC)
    cover = Image.new("L", (W, H), 0)
    symp = Image.new("L", (W, H), 0)
    for k, lab in enumerate(labels):
        if lab is None:
            continue
        for _try in range(30):            # whole leaves only: no straight cut where the layer ends
            leaf, mask, alpha = _leaf_layer(lab, rnd)
            bb = mask.getbbox()
            if bb and bb[0] > 1 and bb[1] > 1 and bb[2] < S - 1 and bb[3] < S - 1:
                break
        sz = int(S * rnd.uniform(0.7, 1.05))
        leaf, mask = leaf.resize((sz, sz), Image.BICUBIC), mask.resize((sz, sz), Image.BILINEAR)
        alpha = alpha.resize((sz, sz), Image.BILINEAR) if alpha is not None else None
        ox = int((k % cols) * S + rnd.uniform(-S / 4, S / 4))
        oy = int((k // cols) * S + rnd.uniform(-S / 4, S / 4))
        M = Image.new("L", (W, H), 0)
        M.paste(mask, (ox, oy))
        big = Image.new("RGB", (W, H))
        big.paste(leaf, (ox, oy))
        if rnd.random() < 0.35:
            sh = M.filter(ImageFilter.GaussianBlur(6)).transform((W, H), Image.AFFINE, (1, 0, -rnd.uniform(2, 8), 0, 1, -rnd.uniform(2, 8)))
            img = Image.composite(ImageEnhance.Brightness(img).enhance(0.6), img, sh)
        img = Image.composite(big, img, M)
        cover = ImageChops.lighter(cover, M)
        symp = ImageChops.multiply(symp, ImageChops.invert(M))
        if alpha is not None:
            A = Image.new("L", (W, H), 0)
            A.paste(alpha, (ox, oy))
            symp = ImageChops.lighter(symp, A)
    img, flip = _camera(img, rnd)
    if flip:
        cover, symp = cover.transpose(Image.FLIP_LEFT_RIGHT), symp.transpose(Image.FLIP_LEFT_RIGHT)
    return img, cover, symp.point(lambda p: 255 if p > 100 else 0)


def window_label(sick, cover, symp, box):
    """What a localiser window shows: the symptom, healthy leaf, not a leaf, or None (too little to say)."""
    area = float((box[2] - box[0]) * (box[3] - box[1]))
    sf = ImageStat.Stat(symp.crop(box)).sum[0] / 255.0 / area
    if sick and sf >= WINDOW_MIN[sick]:
        return sick
    if sf > 0.002:
        return None
    cf = ImageStat.Stat(cover.crop(box)).mean[0] / 255.0
    return "healthy" if cf >= 0.25 else "not_a_leaf" if cf <= 0.08 else None


def window_sample(target, rnd, tries=60):
    """A crop like the localiser's windows (a third to a half of the photo's short side) whose content is target."""
    for _ in range(tries):
        cols, rows = rnd.choice([(2, 2), (3, 2), (2, 3)])
        n = cols * rows
        sick = target if target in SYMPTOMS else (rnd.choice(SYMPTOMS) if rnd.random() < 0.4 else None)
        k_sick = rnd.randrange(n)
        labels = [sick if (sick and k == k_sick) else ("healthy" if rnd.random() < 0.85 else None) for k in range(n)]
        img, cover, symp = _scene(rnd, labels, cols, rows)
        W, H = img.size
        short = min(W, H)
        side = int(rnd.uniform(short / 3.3, short / 1.9))
        for _pos in range(12):
            bb = symp.getbbox() if target in SYMPTOMS else None
            if bb:
                cx = rnd.uniform(bb[0], bb[2]) + rnd.uniform(-side / 4, side / 4)
                cy = rnd.uniform(bb[1], bb[3]) + rnd.uniform(-side / 4, side / 4)
                x, y = int(cx - side / 2), int(cy - side / 2)
            else:
                x, y = rnd.randint(0, W - side), rnd.randint(0, H - side)
            x, y = max(0, min(W - side, x)), max(0, min(H - side, y))
            box = (x, y, x + side, y + side)
            if window_label(sick, cover, symp, box) == target:
                return img.crop(box)
    return None


def scene(rnd, cols=3, rows=2, sick=True):
    """A test photo for the localiser: leaves on one background, one of them (if sick) with a symptom.
    Returns (image, symptom label or None, symptom L-mask, leaf cover L-mask)."""
    n = cols * rows
    label = rnd.choice(SYMPTOMS) if sick else None
    k_sick = rnd.randrange(n)
    labels = [label if (label and k == k_sick) else ("healthy" if rnd.random() < 0.85 else None) for k in range(n)]
    img, cover, symp = _scene(rnd, labels, cols, rows)
    return img, label, symp, cover


def generate_windows(out, per_class, seed=1, classes=None, log=None):
    """Window-like training crops (win_*.jpg) next to the whole-leaf images, so models also work on parts of a photo."""
    for label in classes or CLASSES:
        folder = os.path.join(out, label)
        if not os.path.isdir(folder):
            os.makedirs(folder)
        made = 0
        for k in range(per_class):
            path = os.path.join(folder, "win_%s_%04d.jpg" % (label, k))
            if os.path.exists(path):
                made += 1
                continue
            rnd = random.Random("%d/win/%s/%d" % (seed, label, k))
            im = window_sample(label, rnd)
            if im is not None:
                im.save(path, quality=rnd.randint(70, 94))
                made += 1
        if log:
            log("  %s: %d window crops" % (label, made))
