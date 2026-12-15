"""GPI Lite image features, version gpi-feat-v2 (64 numbers per image).

This is the Python twin of apk/.../ai/GpiLiteFeatures.java. The phone computes exactly these numbers
before it runs a model, so a model trained here behaves the same on the phone. See docs/FEATURES.md.
Change both files together and raise VERSION when the features change.
"""
import math

from PIL import Image, ImageOps

VERSION = "gpi-feat-v2"
GRID = 64
FINE = 128
BASE = 52
FINE_SIZE = 12
SIZE = BASE + FINE_SIZE

NAMES = (["hue_%03d_%03d" % (b * 30, b * 30 + 30) for b in range(12)]
         + ["achromatic_dark", "achromatic_grey", "achromatic_bright",
            "sat_mean", "sat_std", "val_mean", "val_std",
            "chroma_r_mean", "chroma_g_mean", "chroma_b_mean", "chroma_g_std",
            "exg_mean", "exg_std", "exg_high",
            ] + ["grad_dir_%03d" % (b * 30) for b in range(6)]
         + ["grad_mean", "edge_fraction", "dark_spots", "light_spots",
            "centre_minus_border_exg", "centre_minus_border_val"]
         + ["quad%d_%s" % (q, k) for q in range(4) for k in ("green", "yellow_brown")]
         + ["enclosed_r2_dark", "enclosed_r2_light", "enclosed_r5_dark", "enclosed_r5_light",
            "green_fraction", "green_val_mean"]
         + ["fine_enclosed_brown", "fine_enclosed_other", "fine_hole_background", "fine_hole_not_background",
            "fine_yellow_halo", "fine_yellow_in_leaf", "fine_white_in_leaf", "fine_dark_centres",
            "lesions_small", "lesions_large", "lesion_mean_area", "lesion_max_area"])
assert len(NAMES) == SIZE


def load_rgb(path):
    """Opens an image file upright (EXIF orientation applied), as RGB."""
    img = Image.open(path)
    img = ImageOps.exif_transpose(img)
    return img.convert("RGB")


def grid(img, size=GRID):
    """size x size RGB grid by box averaging (Pillow BOX; GpiLiteFeatures.boxResize follows the same rule)."""
    if img.mode != "RGB":
        img = img.convert("RGB")
    return list(img.resize((size, size), Image.BOX).getdata())


def from_path(path):
    return from_image(load_rgb(path))


def from_image(img):
    return compute(grid(img, GRID)) + compute_fine(grid(img, FINE))


def _std(s, s2, n):
    m = s / n
    var = s2 / n - m * m
    return math.sqrt(var) if var > 0 else 0.0


def compute(px):
    """px: 4096 (R, G, B) tuples, row by row. Returns the first 52 features (same order and arithmetic as Java)."""
    N = GRID * GRID
    if len(px) != N:
        raise ValueError("expected %d pixels" % N)
    gray = [0.0] * N
    exg = [0.0] * N
    hue = [0.0] * N
    val = [0.0] * N
    chroma = [False] * N
    hist = [0.0] * 12
    dark = grey = bright = 0.0
    sS = sS2 = sV = sV2 = sr = sg = sb = sg2 = sE = sE2 = eHi = 0.0
    for i in range(N):
        R, G, B = px[i][0], px[i][1], px[i][2]
        mx = max(R, G, B)
        mn = min(R, G, B)
        v = mx / 255.0
        s = 0.0 if mx == 0 else (mx - mn) / float(mx)
        h = 0.0
        if mx != mn:
            d = float(mx - mn)
            if mx == R:
                h = 60 * ((G - B) / d)
            elif mx == G:
                h = 60 * ((B - R) / d + 2)
            else:
                h = 60 * ((R - G) / d + 4)
            if h < 0:
                h += 360
            if h >= 360:
                h -= 360
        hue[i] = h
        val[i] = v
        ch = s >= 0.2 and v >= 0.15
        chroma[i] = ch
        if ch:
            hist[min(11, int(math.floor(h / 30)))] += 1
        elif v < 0.15:
            dark += 1
        elif v > 0.75:
            bright += 1
        else:
            grey += 1
        sS += s
        sS2 += s * s
        sV += v
        sV2 += v * v
        tot = R + G + B + 1.0
        r1 = R / tot
        g1 = G / tot
        b1 = B / tot
        sr += r1
        sg += g1
        sb += b1
        sg2 += g1 * g1
        e = 2 * g1 - r1 - b1
        exg[i] = e
        sE += e
        sE2 += e * e
        if e > 0.1:
            eHi += 1
        gray[i] = 0.299 * R + 0.587 * G + 0.114 * B

    f = [b / N for b in hist]
    f += [dark / N, grey / N, bright / N]
    f += [sS / N, _std(sS, sS2, N), sV / N, _std(sV, sV2, N)]
    f += [sr / N, sg / N, sb / N, _std(sg, sg2, N)]
    f += [sE / N, _std(sE, sE2, N), eHi / N]

    ob = [0.0] * 6
    tot = edges = darkSpot = lightSpot = 0.0
    M = (GRID - 2) * (GRID - 2)
    for y in range(1, GRID - 1):
        for x in range(1, GRID - 1):
            i = y * GRID + x
            gx = gray[i + 1] - gray[i - 1]
            gy = gray[i + GRID] - gray[i - GRID]
            mag = math.sqrt(gx * gx + gy * gy)
            ang = math.degrees(math.atan2(gy, gx))
            if ang < 0:
                ang += 180
            if ang >= 180:
                ang -= 180
            ob[min(5, int(math.floor(ang / 30)))] += mag
            tot += mag
            if mag > 40:
                edges += 1
            m = 0.0
            for dy in (-1, 0, 1):
                for dx in (-1, 0, 1):
                    m += gray[i + dy * GRID + dx]
            d = gray[i] - m / 9.0
            if d < -25:
                darkSpot += 1
            elif d > 25:
                lightSpot += 1
    f += [b / (tot + 1e-6) for b in ob]
    f += [tot / M / 255.0, edges / M, darkSpot / M, lightSpot / M]

    cE = cV = bE = bV = cn = bn = 0.0
    q = [0.0] * 8
    half = GRID // 2
    for y in range(GRID):
        for x in range(GRID):
            i = y * GRID + x
            if 16 <= x < 48 and 16 <= y < 48:
                cE += exg[i]
                cV += val[i]
                cn += 1
            else:
                bE += exg[i]
                bV += val[i]
                bn += 1
            if chroma[i]:
                qi = (2 if y >= half else 0) + (1 if x >= half else 0)
                h = hue[i]
                if 60 <= h < 180:
                    q[qi * 2] += 1
                elif h < 60 or h >= 330:
                    q[qi * 2 + 1] += 1
    f += [cE / cn - bE / bn, cV / cn - bV / bn]
    qn = float(half * half)
    f += [v / qn for v in q]

    # F10 lesions: non-green pixels with green tissue on at least 3 of 4 sides at distance 2 and 5
    green = [chroma[i] and 60 <= hue[i] < 180 for i in range(N)]
    greenN = 0.0
    greenV = 0.0
    for i in range(N):
        if green[i]:
            greenN += 1
            greenV += val[i]
    enc = [0.0] * 4
    for y in range(GRID):
        for x in range(GRID):
            i = y * GRID + x
            if green[i]:
                continue
            h = hue[i]
            darkish = val[i] < 0.45 or (chroma[i] and (h < 60 or h >= 330))
            for r, d in enumerate((2, 5)):
                n = 0
                if x - d >= 0 and green[i - d]:
                    n += 1
                if x + d < GRID and green[i + d]:
                    n += 1
                if y - d >= 0 and green[i - d * GRID]:
                    n += 1
                if y + d < GRID and green[i + d * GRID]:
                    n += 1
                if n >= 3:
                    enc[r * 2 + (0 if darkish else 1)] += 1
    f += [v / (greenN + 1) for v in enc]
    f += [greenN / N, greenV / greenN if greenN > 0 else 0.0]
    return f


def _sides(m, x, y, d, G):
    n = 0
    if x - d >= 0 and m[y * G + x - d]:
        n += 1
    if x + d < G and m[y * G + x + d]:
        n += 1
    if y - d >= 0 and m[(y - d) * G + x]:
        n += 1
    if y + d < G and m[(y + d) * G + x]:
        n += 1
    return n


def compute_fine(px):
    """px: 128x128 (R, G, B) tuples. The 12 fine features F11, F12 (same order and arithmetic as Java computeFine)."""
    G = FINE
    N = G * G
    green = [False] * N
    brown = [False] * N
    yellow = [False] * N
    white = [False] * N
    gray = [0.0] * N
    mR = mG = mB = nb = 0.0
    greenN = yellowN = 0.0
    for i in range(N):
        R, Gr, B = px[i][0], px[i][1], px[i][2]
        mx = max(R, Gr, B)
        mn = min(R, Gr, B)
        v = mx / 255.0
        s = 0.0 if mx == 0 else (mx - mn) / float(mx)
        h = 0.0
        if mx != mn:
            d = float(mx - mn)
            if mx == R:
                h = 60 * ((Gr - B) / d)
            elif mx == Gr:
                h = 60 * ((B - R) / d + 2)
            else:
                h = 60 * ((R - Gr) / d + 4)
            if h < 0:
                h += 360
            if h >= 360:
                h -= 360
        ch = s >= 0.2 and v >= 0.15
        g_ = ch and 60 <= h < 180
        green[i] = g_
        brown[i] = (not g_) and (v < 0.45 or (ch and (h < 40 or h >= 330)))
        yellow[i] = ch and 40 <= h < 60 and v >= 0.4
        white[i] = s < 0.2 and v > 0.7
        if g_:
            greenN += 1
        if yellow[i]:
            yellowN += 1
        gray[i] = 0.299 * R + 0.587 * Gr + 0.114 * B
        x = i % G
        y = i // G
        if x < 4 or x >= G - 4 or y < 4 or y >= G - 4:
            mR += R
            mG += Gr
            mB += B
            nb += 1
    mR /= nb
    mG /= nb
    mB /= nb
    enc3Brown = enc3Other = enc8Bg = enc8NotBg = halo = yIn = wIn = centres = 0.0
    for y in range(G):
        for x in range(G):
            i = y * G + x
            if not green[i]:
                if _sides(green, x, y, 3, G) >= 3:
                    if brown[i]:
                        enc3Brown += 1
                    else:
                        enc3Other += 1
                if _sides(green, x, y, 8, G) >= 3:
                    p = px[i]
                    dist = abs(p[0] - mR) + abs(p[1] - mG) + abs(p[2] - mB)
                    if dist < 60:
                        enc8Bg += 1
                    else:
                        enc8NotBg += 1
            if yellow[i]:
                near = False
                for d in (1, 2):
                    if (x - d >= 0 and brown[i - d]) or (x + d < G and brown[i + d]) or                             (y - d >= 0 and brown[i - d * G]) or (y + d < G and brown[i + d * G]):
                        near = True
                        break
                if near:
                    halo += 1
                if _sides(green, x, y, 4, G) >= 2:
                    yIn += 1
            if white[i] and _sides(green, x, y, 4, G) >= 2:
                wIn += 1
            if brown[i] and 0 < x < G - 1 and 0 < y < G - 1:
                gi = gray[i]
                tot = 0.0
                is_min = True
                for dy in (-1, 0, 1):
                    for dx in (-1, 0, 1):
                        if dx == 0 and dy == 0:
                            continue
                        o = gray[i + dy * G + dx]
                        tot += o
                        if o <= gi:
                            is_min = False
                if is_min and gi < tot / 8.0 - 10:
                    centres += 1
    # F12 lesion blobs: 4-connected groups of non-green pixels enclosed by green (sides at distance 3 or 8)
    lesion = [False] * N
    for y in range(G):
        for x in range(G):
            i = y * G + x
            lesion[i] = (not green[i]) and (_sides(green, x, y, 3, G) >= 3 or _sides(green, x, y, 8, G) >= 3)
    seen = [False] * N
    small = large = areaSum = blobs = maxArea = 0.0
    for i in range(N):
        if not lesion[i] or seen[i]:
            continue
        stack = [i]
        seen[i] = True
        area = 0
        while stack:
            p = stack.pop()
            area += 1
            x = p % G
            y = p // G
            for q, ok in ((p - 1, x > 0), (p + 1, x < G - 1), (p - G, y > 0), (p + G, y < G - 1)):
                if ok and lesion[q] and not seen[q]:
                    seen[q] = True
                    stack.append(q)
        if area < 2:
            continue
        blobs += 1
        areaSum += area
        if area > maxArea:
            maxArea = area
        if area <= 40:
            small += 1
        else:
            large += 1
    gn = greenN + 1
    return [enc3Brown / gn, enc3Other / gn, enc8Bg / gn, enc8NotBg / gn, halo / gn,
            yIn / (greenN + yellowN + 1), wIn / gn, centres / gn,
            small * 1000 / gn, large * 1000 / gn, areaSum / blobs / 100.0 if blobs > 0 else 0.0, maxArea / gn]
