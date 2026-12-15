"""Optional numpy back end for Net.train: the same training, done on whole mini-batches as matrices.

The arithmetic matches the plain-Python trainer in nn.py step for step (same shuffled batch order, Adam,
class weights, L2 on weights only, cosine decay, early stopping, best weights kept). Only the order of
floating-point additions differs, so results agree to rounding, not bit for bit. The trained weights are
written back into the Net as plain lists, so model.gpim and the phone engine are unchanged.

numpy is optional: study.py uses it when installed (--backend auto) and falls back to plain Python otherwise.
"""
import math
import random

import numpy as np


def train(net, X, y, epochs=150, lr=0.01, l2=1e-4, batch=32, class_weight=None, seed=1,
          val=None, patience=25, log=None, decay=True):
    rnd = random.Random(seed)
    mean = np.asarray(net.mean, dtype=np.float64)
    std = np.asarray(net.std, dtype=np.float64)
    std = np.where(std > 1e-9, std, 1.0)
    Xs = (np.asarray(X, dtype=np.float64) - mean) / std
    yv = np.asarray(y, dtype=np.int64)
    if val:
        Vx = (np.asarray([x for x, _ in val], dtype=np.float64) - mean) / std
        Vy = np.asarray([t for _, t in val], dtype=np.int64)
    W = [np.asarray(L["w"], dtype=np.float64) for L in net.layers]
    B = [np.asarray(L["b"], dtype=np.float64) for L in net.layers]
    mW = [np.zeros_like(w) for w in W]
    vW = [np.zeros_like(w) for w in W]
    mB = [np.zeros_like(b) for b in B]
    vB = [np.zeros_like(b) for b in B]
    n_out = W[-1].shape[0]
    cw = np.asarray(class_weight or [1.0] * n_out, dtype=np.float64)
    b1, b2, eps = 0.9, 0.999, 1e-8
    step = 0
    idx = list(range(len(Xs)))
    best = (-1.0, float("inf"))
    best_w = ([w.copy() for w in W], [b.copy() for b in B])
    stale = 0
    history = []
    base_lr = lr
    last = len(W) - 1

    def forward(x):
        acts = [x]
        for li in range(len(W)):
            z = x.dot(W[li].T) + B[li]
            x = z if li == last else np.maximum(z, 0.0)
            acts.append(x)
        return acts

    def softmax(z):
        e = np.exp(z - z.max(axis=1, keepdims=True))
        return e / e.sum(axis=1, keepdims=True)

    for ep in range(1, epochs + 1):
        if decay:
            lr = base_lr * (0.05 + 0.95 * 0.5 * (1 + math.cos(math.pi * (ep - 1) / max(1, epochs - 1))))
        rnd.shuffle(idx)
        order = np.asarray(idx, dtype=np.int64)
        loss_sum = 0.0
        for start in range(0, len(order), batch):
            chunk = order[start:start + batch]
            t = yv[chunk]
            acts = forward(Xs[chunk])
            p = softmax(acts[-1])
            rows = np.arange(len(chunk))
            wt = cw[t]
            loss_sum += float(np.sum(-np.log(np.maximum(p[rows, t], 1e-12)) * wt))
            delta = p
            delta[rows, t] -= 1.0
            delta *= wt[:, None]
            gW = [None] * len(W)
            gB = [None] * len(W)
            for li in range(last, -1, -1):
                a_in = acts[li]
                gW[li] = delta.T.dot(a_in)
                gB[li] = delta.sum(axis=0)
                if li > 0:
                    delta = delta.dot(W[li]) * (a_in > 0)
            step += 1
            n = float(len(chunk))
            c1 = 1 - b1 ** step
            c2 = 1 - b2 ** step
            for li in range(len(W)):
                g = gW[li] / n + l2 * W[li]
                mW[li] = b1 * mW[li] + (1 - b1) * g
                vW[li] = b2 * vW[li] + (1 - b2) * g * g
                W[li] -= lr * (mW[li] / c1) / (np.sqrt(vW[li] / c2) + eps)
                g = gB[li] / n
                mB[li] = b1 * mB[li] + (1 - b1) * g
                vB[li] = b2 * vB[li] + (1 - b2) * g * g
                B[li] -= lr * (mB[li] / c1) / (np.sqrt(vB[li] / c2) + eps)
        train_loss = loss_sum / max(1, len(idx))
        rec = {"epoch": ep, "lr": round(lr, 6), "train_loss": round(train_loss, 5)}
        if val:
            p = softmax(forward(Vx)[-1])
            rows = np.arange(len(Vy))
            vloss = float(np.mean(-np.log(np.maximum(p[rows, Vy], 1e-12))))
            acc = float(np.mean(np.argmax(p, axis=1) == Vy))
            rec.update({"val_acc": round(acc, 4), "val_loss": round(vloss, 5)})
            if (acc, -vloss) > (best[0], -best[1]):
                best = (acc, vloss)
                best_w = ([w.copy() for w in W], [b.copy() for b in B])
                stale = 0
            else:
                stale += 1
        history.append(rec)
        if log and (ep == 1 or ep % 10 == 0 or ep == epochs):
            log(rec)
        if val and stale >= patience:
            if log:
                log({"epoch": ep, "note": "early stop, best val_acc %.4f" % best[0]})
            break
    if val:
        W, B = best_w
    net.layers = [{"w": w.tolist(), "b": b.tolist()} for w, b in zip(W, B)]
    return history
