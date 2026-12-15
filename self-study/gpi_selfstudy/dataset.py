"""Labelled image folders: <data>/<label>/*.jpg. Features are cached next to the images.

Feature extraction is the slow step, so new photos are processed on all CPU cores and the result is cached:
a photo is only measured once, and re-study runs read the cache.
"""
import hashlib
import json
import os

from . import augment, features

EXTS = (".jpg", ".jpeg", ".png", ".bmp", ".webp")
CACHE = ".gpi-features-%s-%d.json" % (features.VERSION, features.SIZE)


class Item(object):
    __slots__ = ("path", "label", "feat", "aug")

    def __init__(self, path, label, feat, aug=0):
        self.path, self.label, self.feat, self.aug = path, label, feat, aug


def labels_in(root):
    return sorted(d for d in os.listdir(root)
                  if os.path.isdir(os.path.join(root, d)) and not d.startswith((".", "_")))


def _job(args):
    """Worker: features of one photo and its augmented variants. Top-level so it can run in another process."""
    path, rel, variants = args
    try:
        img = features.load_rgb(path)
        out = []
        for k in variants:
            out.append((k, features.from_image(img if k == 0 else augment.variant(img, rel, k))))
        return rel, out, None
    except Exception as e:  # unreadable image
        return rel, None, str(e)


def _run(jobs, workers, log):
    if not jobs:
        return []
    if workers is None:
        workers = os.cpu_count() or 1
    workers = max(1, min(workers, len(jobs)))
    done = []
    if workers == 1:
        it = map(_job, jobs)
        pool = None
    else:
        import multiprocessing
        pool = multiprocessing.Pool(workers)
        it = pool.imap_unordered(_job, jobs, chunksize=4)
    try:
        for n, r in enumerate(it, 1):
            done.append(r)
            if log and n % 200 == 0:
                log("  features: %d / %d photos" % (n, len(jobs)))
    finally:
        if pool is not None:
            pool.close()
            pool.join()
    return done


def load(root, log=None, augment_n=0, workers=None):
    """All images under root, with features (cached by file size and time).

    augment_n > 0 adds that many augmented variants per photo (Item.aug = 1..n); use them for training only.
    workers: processes for new features (default: all CPU cores).
    """
    root = os.path.abspath(root)
    if not os.path.isdir(root):
        raise SystemExit("Data folder not found: %s" % root)
    cache_path = os.path.join(root, CACHE)
    cache = {}
    if os.path.exists(cache_path):
        try:
            with open(cache_path, "r", encoding="utf-8") as f:
                cache = json.load(f)
        except ValueError:
            cache = {}
    photos, jobs = [], []
    for label in labels_in(root):
        folder = os.path.join(root, label)
        for dirpath, _, files in os.walk(folder):
            for name in sorted(files):
                if not name.lower().endswith(EXTS):
                    continue
                p = os.path.join(dirpath, name)
                rel = os.path.relpath(p, root).replace("\\", "/")
                st = os.stat(p)
                stamp = "%d:%d" % (st.st_size, int(st.st_mtime))
                c = cache.get(rel)
                if not c or c.get("stamp") != stamp:
                    c = {"stamp": stamp}
                    cache[rel] = c
                missing = [k for k in range(augment_n + 1) if ("f" if k == 0 else "a%d" % k) not in c]
                if missing:
                    jobs.append((p, rel, missing))
                photos.append((rel, label))
    bad = set()
    for rel, out, err in _run(jobs, workers, log):
        if err:
            bad.add(rel)
            if log:
                log("  skipped %s: %s" % (rel, err))
            continue
        for k, f in out:
            cache[rel]["f" if k == 0 else "a%d" % k] = f
    items = []
    for rel, label in photos:
        if rel in bad:
            continue
        c = cache[rel]
        items.append(Item(rel, label, c["f"], 0))
        for k in range(1, augment_n + 1):
            items.append(Item(rel, label, c["a%d" % k], k))
    if jobs:
        with open(cache_path, "w", encoding="utf-8") as f:
            json.dump(cache, f)
    if log:
        n = sum(1 for it in items if it.aug == 0)
        log("%s: %d photos in %d classes%s (%d measured now%s)" % (
            root, n, len(set(i.label for i in items)),
            " + %d augmented variants" % (len(items) - n) if augment_n else "",
            len(jobs), ", %d unreadable" % len(bad) if bad else ""))
    return items


def split(items, val_fraction=0.2, salt="gpi"):
    """Fixed train/validation split by file name hash: the same photo (and all its variants) always lands on the
    same side. Augmented variants are dropped from validation, which measures real photos only."""
    train, val = [], []
    for it in items:
        h = int(hashlib.sha1((salt + it.label + "/" + os.path.basename(it.path)).encode("utf-8")).hexdigest()[:8], 16)
        if (h % 1000) < val_fraction * 1000:
            if it.aug == 0:
                val.append(it)
        else:
            train.append(it)
    return train, val


def counts(items):
    out = {}
    for it in items:
        if it.aug == 0:
            out[it.label] = out.get(it.label, 0) + 1
    return out


def scan_unlabelled(root):
    """Image files under root (any depth), for suggest."""
    out = []
    for dirpath, _, files in os.walk(root):
        for name in sorted(files):
            if name.lower().endswith(EXTS):
                out.append(os.path.join(dirpath, name))
    return out
