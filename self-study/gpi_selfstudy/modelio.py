"""Model folders in the format the GPI app installs: <Type>/<ModelId>/model.gpim + metadata.json."""
import datetime
import hashlib
import json
import os

from . import features
from . import nn

FORMAT = "gpi-lite"
MODEL_FILE = "model.gpim"
TYPES = ("PestClassifier", "LeafSymptom", "CropClassifier")


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def save(folder, net, labels, meta):
    """Writes model.gpim and metadata.json (with the SHA-256 the app checks). Returns the metadata."""
    if not os.path.isdir(folder):
        os.makedirs(folder)
    body = {"format": FORMAT, "features": features.VERSION, "labels": labels}
    body.update(net.to_dict())
    mpath = os.path.join(folder, MODEL_FILE)
    with open(mpath, "w", encoding="utf-8", newline="\n") as f:
        json.dump(body, f, separators=(",", ":"))
    meta = dict(meta)
    meta.update({
        "format": FORMAT,
        "runtime": "GPI Lite (built into the app, plain Java)",
        "file": MODEL_FILE,
        "features": features.VERSION,
        "input": "RGB photo, box-averaged to %dx%d and %dx%d, %d colour/texture/lesion features" % (features.GRID, features.GRID, features.FINE, features.FINE, features.SIZE),
        "architecture": "MLP %s%s" % (" -> ".join(str(n) for n in [features.SIZE] + [len(L["b"]) for L in net.layers]),
                                      " x %d (ensemble, mean of probabilities)" % len(net.members) if hasattr(net, "members") else ""),
        "checksum": "sha256:" + sha256(mpath),
    })
    meta.setdefault("created", datetime.datetime.now().strftime("%Y-%m-%d %H:%M"))
    with open(os.path.join(folder, "metadata.json"), "w", encoding="utf-8", newline="\n") as f:
        json.dump(meta, f, indent=2, ensure_ascii=False)
        f.write("\n")
    return meta


def field_validated(meta):
    """True only when metadata.json records a passed validation on real field photos (study.py validate)."""
    v = meta.get("validation") or {}
    return bool(v.get("field"))


def update_metadata(folder, changes):
    """Changes metadata.json only (the checksum covers model.gpim, so it stays valid)."""
    path = os.path.join(folder, "metadata.json")
    with open(path, "r", encoding="utf-8") as f:
        meta = json.load(f)
    meta.update(changes)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(meta, f, indent=2, ensure_ascii=False)
        f.write("\n")
    return meta


def load(folder):
    """(net, labels, metadata) of a model folder; checks the checksum like the app does."""
    with open(os.path.join(folder, "metadata.json"), "r", encoding="utf-8") as f:
        meta = json.load(f)
    mpath = os.path.join(folder, meta.get("file", MODEL_FILE))
    want = meta.get("checksum", "").lower().replace("sha256:", "")
    if want and want != sha256(mpath):
        raise SystemExit("Checksum mismatch in %s: the model file was changed after export." % folder)
    with open(mpath, "r", encoding="utf-8") as f:
        body = json.load(f)
    if body.get("format") != FORMAT:
        raise SystemExit("%s is not a GPI Lite model" % mpath)
    if body.get("features") != features.VERSION:
        raise SystemExit("Model uses features %s; this project computes %s" % (body.get("features"), features.VERSION))
    return nn.from_dict(body), body["labels"], meta


def label_info(path):
    """Optional labels file: [{"id", "title", "keywords"}] (see labels/leaf_symptom.json)."""
    if not path:
        return {}
    with open(path, "r", encoding="utf-8") as f:
        data = json.load(f)
    return dict((d["id"], d) for d in data)


def version_bump(v):
    parts = (v or "1.0.0").split(".")
    while len(parts) < 3:
        parts.append("0")
    try:
        parts[1] = str(int(parts[1]) + 1)
        parts[2] = "0"
    except ValueError:
        return v + ".1"
    return ".".join(parts)
