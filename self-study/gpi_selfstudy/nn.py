"""A small neural network (features -> hidden ReLU layer -> softmax) in plain Python.

The same arithmetic runs on the phone (GpiLiteNet.java). No numpy needed: GPI Lite models are small
(64 inputs, one hidden layer of 16-48 units). If numpy is installed, training runs on whole mini-batches
with it instead (nn_np.py), which is many times faster; the trained model is the same format.
"""
import math
import random

BACKENDS = ("auto", "numpy", "python")


def resolve_backend(name="auto"):
    """'numpy' or 'python'. auto picks numpy when it can be imported."""
    if name not in BACKENDS:
        raise ValueError("backend must be one of %s" % ", ".join(BACKENDS))
    if name == "python":
        return "python"
    try:
        import numpy  # noqa: F401
        return "numpy"
    except ImportError:
        if name == "numpy":
            raise SystemExit("--backend numpy: numpy is not installed (pip install numpy), or use --backend auto.")
        return "python"


class Net(object):
    def __init__(self, n_in, n_hidden, n_out, seed=1):
        rnd = random.Random(seed)
        self.mean = [0.0] * n_in
        self.std = [1.0] * n_in
        self.layers = []
        sizes = [n_in] + ([n_hidden] if n_hidden > 0 else []) + [n_out]
        for a, b in zip(sizes[:-1], sizes[1:]):
            lim = math.sqrt(6.0 / (a + b))
            w = [[rnd.uniform(-lim, lim) for _ in range(a)] for _ in range(b)]
            self.layers.append({"w": w, "b": [0.0] * b})

    # ---- standardisation -------------------------------------------------
    def fit_scaler(self, X):
        n = float(len(X))
        d = len(X[0])
        self.mean = [sum(x[j] for x in X) / n for j in range(d)]
        self.std = []
        for j in range(d):
            var = sum((x[j] - self.mean[j]) ** 2 for x in X) / n
            self.std.append(math.sqrt(var) if var > 1e-12 else 1.0)

    def scale(self, x):
        return [(v - m) / (s if s > 1e-9 else 1.0) for v, m, s in zip(x, self.mean, self.std)]

    # ---- inference --------------------------------------------------------
    def _forward(self, xs):
        acts = [xs]
        x = xs
        last = len(self.layers) - 1
        for li, L in enumerate(self.layers):
            y = []
            for row, b in zip(L["w"], L["b"]):
                s = b
                for wv, xv in zip(row, x):
                    s += wv * xv
                y.append(s if li == last else (s if s > 0 else 0.0))
            acts.append(y)
            x = y
        return acts

    @staticmethod
    def softmax(z):
        m = max(z)
        e = [math.exp(v - m) for v in z]
        t = sum(e)
        return [v / t for v in e]

    def predict(self, x):
        return self.softmax(self._forward(self.scale(x))[-1])

    @property
    def n_out(self):
        return len(self.layers[-1]["b"])

    def add_outputs(self, k, seed=7):
        """Adds k output classes (re-study with new labels): new rows start small, old knowledge is kept."""
        rnd = random.Random(seed)
        L = self.layers[-1]
        n_in = len(L["w"][0])
        for _ in range(k):
            L["w"].append([rnd.uniform(-0.05, 0.05) for _ in range(n_in)])
            L["b"].append(min(L["b"]) - 1.0)

    # ---- training ----------------------------------------------------------
    def train(self, X, y, epochs=150, lr=0.01, l2=1e-4, batch=32, class_weight=None, seed=1,
              val=None, patience=25, log=None, decay=True, backend="python"):
        """Adam on softmax cross-entropy. X must be raw features (scaled here). Keeps the best weights on val.

        decay: cosine learning-rate schedule from lr down to 5 % of lr at the last epoch, so the weights settle
        instead of jumping between epochs (steadier and usually higher validation accuracy).
        backend: "python" (default, no dependencies), "numpy" (much faster) or "auto".
        """
        if resolve_backend(backend) == "numpy":
            from . import nn_np
            return nn_np.train(self, X, y, epochs=epochs, lr=lr, l2=l2, batch=batch, class_weight=class_weight,
                               seed=seed, val=val, patience=patience, log=log, decay=decay)
        rnd = random.Random(seed)
        Xs = [self.scale(x) for x in X]
        Vs = [(self.scale(x), t) for x, t in val] if val else None
        params = []
        for L in self.layers:
            params.append(L)
        m = [{"w": [[0.0] * len(r) for r in L["w"]], "b": [0.0] * len(L["b"])} for L in self.layers]
        v = [{"w": [[0.0] * len(r) for r in L["w"]], "b": [0.0] * len(L["b"])} for L in self.layers]
        b1, b2, eps = 0.9, 0.999, 1e-8
        step = 0
        idx = list(range(len(Xs)))
        best = (-1.0, float("inf"))
        best_w = self._copy()
        stale = 0
        cw = class_weight or [1.0] * self.n_out
        history = []
        base_lr = lr
        for ep in range(1, epochs + 1):
            if decay:
                lr = base_lr * (0.05 + 0.95 * 0.5 * (1 + math.cos(math.pi * (ep - 1) / max(1, epochs - 1))))
            rnd.shuffle(idx)
            loss_sum = 0.0
            for start in range(0, len(idx), batch):
                chunk = idx[start:start + batch]
                grads = [{"w": [[0.0] * len(r) for r in L["w"]], "b": [0.0] * len(L["b"])} for L in self.layers]
                for i in chunk:
                    acts = self._forward(Xs[i])
                    p = self.softmax(acts[-1])
                    t = y[i]
                    wt = cw[t]
                    loss_sum += -math.log(max(p[t], 1e-12)) * wt
                    delta = [(pk - (1.0 if k == t else 0.0)) * wt for k, pk in enumerate(p)]
                    for li in range(len(self.layers) - 1, -1, -1):
                        a_in = acts[li]
                        g = grads[li]
                        for o, d in enumerate(delta):
                            if d == 0.0:
                                continue
                            row = g["w"][o]
                            for j, av in enumerate(a_in):
                                row[j] += d * av
                            g["b"][o] += d
                        if li > 0:
                            W = self.layers[li]["w"]
                            prev = [0.0] * len(a_in)
                            for o, d in enumerate(delta):
                                if d == 0.0:
                                    continue
                                for j, wv in enumerate(W[o]):
                                    prev[j] += wv * d
                            delta = [pv if a_in[j] > 0 else 0.0 for j, pv in enumerate(prev)]
                step += 1
                n = float(len(chunk))
                c1 = 1 - b1 ** step
                c2 = 1 - b2 ** step
                for L, g, mm, vv in zip(self.layers, grads, m, v):
                    for o in range(len(L["w"])):
                        row, grow, mrow, vrow = L["w"][o], g["w"][o], mm["w"][o], vv["w"][o]
                        for j in range(len(row)):
                            gr = grow[j] / n + l2 * row[j]
                            mrow[j] = b1 * mrow[j] + (1 - b1) * gr
                            vrow[j] = b2 * vrow[j] + (1 - b2) * gr * gr
                            row[j] -= lr * (mrow[j] / c1) / (math.sqrt(vrow[j] / c2) + eps)
                        gr = g["b"][o] / n
                        mm["b"][o] = b1 * mm["b"][o] + (1 - b1) * gr
                        vv["b"][o] = b2 * vv["b"][o] + (1 - b2) * gr * gr
                        L["b"][o] -= lr * (mm["b"][o] / c1) / (math.sqrt(vv["b"][o] / c2) + eps)
            train_loss = loss_sum / max(1, len(idx))
            rec = {"epoch": ep, "lr": round(lr, 6), "train_loss": round(train_loss, 5)}
            if Vs:
                acc, vloss = self._score(Vs)
                rec.update({"val_acc": round(acc, 4), "val_loss": round(vloss, 5)})
                if (acc, -vloss) > (best[0], -best[1]):
                    best = (acc, vloss)
                    best_w = self._copy()
                    stale = 0
                else:
                    stale += 1
            history.append(rec)
            if log and (ep == 1 or ep % 10 == 0 or ep == epochs):
                log(rec)
            if Vs and stale >= patience:
                if log:
                    log({"epoch": ep, "note": "early stop, best val_acc %.4f" % best[0]})
                break
        if Vs:
            self.layers = best_w
        return history

    def _score(self, Vs):
        ok = 0
        loss = 0.0
        for xs, t in Vs:
            p = self.softmax(self._forward(xs)[-1])
            loss += -math.log(max(p[t], 1e-12))
            if max(range(len(p)), key=lambda k: p[k]) == t:
                ok += 1
        return ok / float(len(Vs)), loss / len(Vs)

    def _copy(self):
        return [{"w": [list(r) for r in L["w"]], "b": list(L["b"])} for L in self.layers]

    # ---- serialisation ------------------------------------------------------
    def to_dict(self, ndigits=7):
        r = (lambda a: list(a)) if ndigits is None else (lambda a: [round(v, ndigits) for v in a])
        return {"mean": r(self.mean), "std": r(self.std),
                "layers": [{"w": [r(row) for row in L["w"]], "b": r(L["b"]),
                            "act": "softmax" if i == len(self.layers) - 1 else "relu"}
                           for i, L in enumerate(self.layers)]}

    @classmethod
    def from_dict(cls, d):
        n = cls.__new__(cls)
        n.mean = list(d["mean"])
        n.std = list(d["std"])
        n.layers = [{"w": [list(r) for r in L["w"]], "b": list(L["b"])} for L in d["layers"]]
        return n


class Ensemble(object):
    """Several networks trained with different seeds; the prediction is the mean of their probabilities.
    Averaging removes most of the random mistakes a single network makes (model.gpim "members")."""

    def __init__(self, members):
        self.members = list(members)

    def predict(self, x):
        ps = [m.predict(x) for m in self.members]
        k = float(len(ps))
        return [sum(col) / k for col in zip(*ps)]

    @property
    def n_out(self):
        return self.members[0].n_out

    @property
    def layers(self):
        return self.members[0].layers

    def add_outputs(self, k, seed=7):
        for i, m in enumerate(self.members):
            m.add_outputs(k, seed + i)

    def to_dict(self, ndigits=7):
        return {"members": [m.to_dict(ndigits) for m in self.members]}

    @classmethod
    def from_dict(cls, d):
        return cls([Net.from_dict(m) for m in d["members"]])


def from_dict(d):
    """A Net or an Ensemble, from model.gpim contents."""
    return Ensemble.from_dict(d) if "members" in d else Net.from_dict(d)


def _train_member(args):
    """Worker process: trains one network and sends it back (top-level so multiprocessing can call it)."""
    net_dict, X, y, kw, member = args
    net = Net.from_dict(net_dict)

    def progress(rec):
        if "epoch" in rec and "note" not in rec:
            print("  [network %d] epoch %d  val_acc %s" % (member, rec["epoch"], rec.get("val_acc", "-")), flush=True)

    hist = net.train(X, y, log=progress if kw.pop("show", False) else None, **kw)
    return net.to_dict(None), hist


def train_many(nets, X, y, workers=None, log=None, **kw):
    """Trains several networks at once, one process each. kw as for Net.train; seed is offset per member."""
    import multiprocessing
    import os
    kw["backend"] = resolve_backend(kw.get("backend", "auto"))
    jobs = []
    for i, n in enumerate(nets):
        k = dict(kw)
        k["seed"] = kw.get("seed", 1) + i
        k.pop("log", None)
        k["show"] = log is not None
        jobs.append((n.to_dict(None), X, y, k, i + 1))
    workers = max(1, min(workers or os.cpu_count() or 1, len(jobs)))
    if log:
        log("Training %d networks in %d processes (%s)..." % (len(jobs), workers, kw["backend"]))
    if workers == 1:
        out = [_train_member(j) for j in jobs]
    else:
        pool = multiprocessing.Pool(workers)
        try:
            out = pool.map(_train_member, jobs)
        finally:
            pool.close()
            pool.join()
    hists = []
    for i, (d, h) in enumerate(out):
        nets[i].__dict__.update(Net.from_dict(d).__dict__)
        hists.append(h)
        if log and h:
            last = h[-1]
            best = max((r.get("val_acc", 0) for r in h), default=0)
            log("  network %d: %d epochs, best val_acc %.4f" % (i + 1, last["epoch"], best))
    return hists
