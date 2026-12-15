"""PC check of the on-phone self-study trainer (apk .../ai/HeadTrainer.java).

Trains the Java head and a numpy copy of the same algorithm (standardise, full-batch
Adam, softmax, L2) on saved MobileNetV3-Large feature vectors, then compares logits,
accuracy and the fitted temperature.

  python tests/test_head_parity.py FEATURES.npz [--mirror]

FEATURES.npz holds train_x, train_y, test_x, test_y (and train_xf, mirrored, for --mirror).
"""
import argparse, os, subprocess, struct, sys, tempfile
import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
APK = os.path.abspath(os.path.join(HERE, "..", "..", "apk"))
SRC = os.path.join(APK, "app", "src", "main", "java", "com", "gpi", "app", "ai", "HeadTrainer.java")
ANDROID_JAR = os.environ.get("ANDROID_JAR", os.path.expandvars(r"%LOCALAPPDATA%\Android\Sdk\platforms\android-28\android.jar"))
JDK = os.environ.get("JAVA_HOME", r"C:\Program Files\Android\Android Studio\jre")

def numpy_head(x, y, k, steps=300, lr=0.05, l2=1e-3):
    x = x.astype(np.float64); n, d = x.shape
    mu = x.mean(0); sd = np.sqrt(((x - mu) ** 2).mean(0)) + 1e-6
    z = (x - mu) / sd
    w = np.zeros((d, k)); b = np.zeros(k)
    mw = np.zeros_like(w); vw = np.zeros_like(w); mb = np.zeros(k); vb = np.zeros(k)
    onehot = np.eye(k)[y]
    for t in range(1, steps + 1):
        s = z @ w + b
        s -= s.max(1, keepdims=True); p = np.exp(s); p /= p.sum(1, keepdims=True)
        g = (p - onehot) / n
        gw = l2 * w + z.T @ g; gb = g.sum(0)
        c1 = 1 - 0.9 ** t; c2 = 1 - 0.999 ** t
        mw = 0.9 * mw + 0.1 * gw; vw = 0.999 * vw + 0.001 * gw * gw
        w -= lr * (mw / c1) / (np.sqrt(vw / c2) + 1e-8)
        mb = 0.9 * mb + 0.1 * gb; vb = 0.999 * vb + 0.001 * gb * gb
        b -= lr * (mb / c1) / (np.sqrt(vb / c2) + 1e-8)
    return lambda q: ((q.astype(np.float64) - mu) / sd) @ w + b

def nll(lg, y, t):
    s = lg / t; s = s - s.max(1, keepdims=True)
    return -(s[np.arange(len(y)), y] - np.log(np.exp(s).sum(1))).sum()

def main():
    ap = argparse.ArgumentParser(); ap.add_argument("npz"); ap.add_argument("--mirror", action="store_true")
    a = ap.parse_args()
    f = np.load(a.npz)
    names = sorted(set(f["train_y"].tolist()) | set(f["test_y"].tolist()))
    idx = {v: i for i, v in enumerate(names)}
    x, y = f["train_x"], np.array([idx[v] for v in f["train_y"].tolist()], np.int32)
    if a.mirror: x, y = np.concatenate([x, f["train_xf"]]), np.concatenate([y, y])
    tx, ty = f["test_x"], np.array([idx[v] for v in f["test_y"].tolist()], np.int32)
    k = len(names)
    work = tempfile.mkdtemp(prefix="headparity_")
    subprocess.check_call([os.path.join(JDK, "bin", "javac"), "-nowarn", "-encoding", "utf8", "-cp", ANDROID_JAR, "-d", work,
                           SRC, os.path.join(HERE, "head_parity", "HeadParity.java")])
    inp, out = os.path.join(work, "in.bin"), os.path.join(work, "out.bin")
    with open(inp, "wb") as fh:
        fh.write(struct.pack("<4i", len(x), len(tx), x.shape[1], k))
        fh.write(x.astype("<f4").tobytes()); fh.write(y.astype("<i4").tobytes())
        fh.write(tx.astype("<f4").tobytes()); fh.write(ty.astype("<i4").tobytes())
    subprocess.check_call([os.path.join(JDK, "bin", "java"), "-cp", work + os.pathsep + ANDROID_JAR, "HeadParity", inp, out])
    raw = np.fromfile(out, "<f8"); jt = raw[0]; jl = raw[1:].reshape(len(tx), k)
    nl = numpy_head(x, y, k)(tx)
    grid = np.arange(0.5, 5.0001, 0.05)
    nt = grid[int(np.argmin([nll(nl, ty, t) for t in grid]))]
    diff = np.abs(jl - nl).max()
    ja, na = (jl.argmax(1) == ty).mean(), (nl.argmax(1) == ty).mean()
    agree = (jl.argmax(1) == nl.argmax(1)).mean()
    print(f"{os.path.basename(a.npz)}{' +mirror' if a.mirror else ''}: train {len(x)}, test {len(tx)}, classes {k}")
    print(f"  accuracy  java {ja:.4f}  numpy {na:.4f}  same top answer {agree:.4f}")
    print(f"  max |logit difference| {diff:.2e}   temperature java {jt:.2f} numpy {nt:.2f}")
    ok = diff < 1e-6 and agree == 1.0 and abs(jt - nt) < 1e-9
    print("  PASS" if ok else "  FAIL"); sys.exit(0 if ok else 1)

if __name__ == "__main__":
    main()
