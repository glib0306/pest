"""Photo augmentation: several realistic variants of each training photo, so a model learns more from each one.

Variants imitate what changes between field photos and not what the photo shows: mirror, quarter turns,
a tighter crop, exposure, colour saturation and slight blur. Variant k of a photo is always the same (seeded by
file name), so features can be cached. Augmented variants are used for training only, never for validation.
"""
import hashlib
import random

from PIL import Image, ImageEnhance, ImageFilter


def variant(img, key, k):
    """Variant k (k >= 1) of an RGB image; key identifies the photo (relative path)."""
    seed = int(hashlib.sha1(("%s#%d" % (key, k)).encode("utf-8")).hexdigest()[:12], 16)
    rnd = random.Random(seed)
    if rnd.random() < 0.5:
        img = img.transpose(Image.FLIP_LEFT_RIGHT)
    turn = rnd.choice([None, Image.ROTATE_90, Image.ROTATE_180, Image.ROTATE_270])
    if turn is not None:
        img = img.transpose(turn)
    w, h = img.size
    s = rnd.uniform(0.78, 1.0)                      # keep 78-100 % of each side
    cw, ch = max(8, int(w * s)), max(8, int(h * s))
    x, y = rnd.randint(0, w - cw), rnd.randint(0, h - ch)
    img = img.crop((x, y, x + cw, y + ch))
    img = ImageEnhance.Brightness(img).enhance(rnd.uniform(0.8, 1.2))
    img = ImageEnhance.Contrast(img).enhance(rnd.uniform(0.85, 1.15))
    img = ImageEnhance.Color(img).enhance(rnd.uniform(0.85, 1.15))
    if rnd.random() < 0.25:
        img = img.filter(ImageFilter.GaussianBlur(rnd.uniform(0.3, 1.0)))
    return img
