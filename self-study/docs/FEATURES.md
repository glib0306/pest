# GPI Lite features, version `gpi-feat-v2`

There are two implementations of these features. They must match:

- **Java**: `apk/app/src/main/java/com/gpi/app/ai/GpiLiteFeatures.java`, which runs on the phone.
- **Python**: `self-study/gpi_selfstudy/features.py`, used for training.

`tests/test_parity.py` checks that they agree. If you change the features, change both files, raise the version string, and retrain every model. The app refuses to load a model whose `features` value differs from its own.

## 1. Photo → 64×64 grid

1. The photo is decoded upright (EXIF orientation applied), as RGB.
2. On the phone, a photo whose long side is over 2048 px is first scaled to 2048. GPI saves photos at no more than 1600 px.
3. **Box resize** to 64×64, without keeping the aspect ratio:
   - It runs as a horizontal pass, then a vertical pass.
   - An input pixel belongs to an output cell when its centre lies inside the cell. This is Pillow's `BOX` filter.
   - Each pass averages with weights `round(2^22 / n)`, adds `2^21` and shifts right by 22 bits. This is Pillow's 8-bit fixed-point arithmetic, so the grid is identical, not just close.

## 2. Per-pixel values (4,096 pixels)

| Name | Definition |
|---|---|
| `v` | max(R,G,B) / 255 |
| `s` | (max − min) / max, or 0 when max = 0 |
| `h` | hue in degrees [0, 360), standard HSV formula; 0 for grey |
| chromatic | `s ≥ 0.2` and `v ≥ 0.15` |
| green | chromatic and 60 ≤ `h` < 180 |
| r′, g′, b′ | R / (R+G+B+1), and likewise for G and B |
| ExG | 2g′ − r′ − b′ |
| gray | 0.299 R + 0.587 G + 0.114 B |

## 3. Features (64, in this order)

Features 0–51 come from the 64×64 grid; features 52–63 come from a second, 128×128 box-averaged grid made the same way (section 5).

| # | Group | Features |
|---|---|---|
| 0–11 | F1 hue histogram | Chromatic pixels in twelve 30° bins ÷ 4096 |
| 12–14 | F2 achromatic | Non-chromatic pixels: dark (`v` < 0.15), grey, bright (`v` > 0.75) ÷ 4096 |
| 15–18 | F3 | Mean and standard deviation of `s`; mean and standard deviation of `v` |
| 19–22 | F4 | Mean r′, mean g′, mean b′, standard deviation of g′ |
| 23–25 | F5 | Mean ExG, standard deviation of ExG, fraction with ExG > 0.1 |
| 26–31 | F6 gradient | On interior pixels, central differences on `gray`. Orientation in [0,180) in six 30° bins, weighted by magnitude ÷ total magnitude |
| 32–33 | F6 | Mean magnitude ÷ 255; fraction of pixels with magnitude > 40 |
| 34–35 | F7 spots | `gray` minus its 3×3 mean: below −25 (dark spot), above +25 (light spot) ÷ 62² |
| 36–37 | F8 layout | Centre square [16,48)² minus border: ExG mean, `v` mean |
| 38–45 | F9 quadrants | For each quadrant (top-left, top-right, bottom-left, bottom-right): green fraction (`h` 60–180) and yellow-brown fraction (`h` < 60 or ≥ 330), chromatic pixels ÷ 1024 |
| 46–49 | F10 lesions | Non-green pixels with green on at least 3 of the 4 sides at distance 2, then at distance 5. Each is split into dark/brown (`v` < 0.45, or chromatic with `h` < 60 or ≥ 330) and light. Each count ÷ (green pixels + 1) |
| 50–51 | F10 | Green fraction; mean `v` of green pixels |

The standard deviations are population standard deviations: √(E[x²] − E[x]²), and 0 when that is negative.

## 4. Model file `model.gpim`

```json
{"format": "gpi-lite", "features": "gpi-feat-v2", "labels": ["healthy", "..."],
 "mean": [64 numbers], "std": [64 numbers],
 "layers": [{"w": [[...64...] x H], "b": [H], "act": "relu"},
            {"w": [[...H...] x C], "b": [C], "act": "softmax"}]}
```

The network computes, in order:

1. `x = (f − mean) / std`, using a divisor of 1 wherever `std` is 0.
2. Each layer: `y = W·x + b`.
3. ReLU on the hidden layers.
4. Softmax at the end.

The checksum in `metadata.json` is `sha256:` followed by the SHA-256 of the file's bytes.

## 5. Fine features F11 and F12 (52–63, 128×128 grid)

Per pixel, using the same `h`, `s` and `v` as above:

| Name | Definition |
|---|---|
| green | chromatic and 60 ≤ `h` < 180 |
| brown | not green, and (`v` < 0.45, or chromatic with `h` < 40 or ≥ 330) |
| yellow | chromatic, 40 ≤ `h` < 60 and `v` ≥ 0.4 |
| white | `s` < 0.2 and `v` > 0.7 |
| background colour | Mean RGB of the outer 4-pixel frame. A pixel is background-like when \|ΔR\| + \|ΔG\| + \|ΔB\| < 60 |
| sides(d) | How many of the 4 pixels at distance d (left, right, up, down) are green |

| # | Feature | Counts, divided by (green pixels + 1) unless stated |
|---|---|---|
| 52 | Small enclosed brown | Non-green, brown, sides(3) ≥ 3 |
| 53 | Small enclosed other | Non-green, not brown, sides(3) ≥ 3 |
| 54 | Hole showing background | Non-green, sides(8) ≥ 3, background-like |
| 55 | Lesion unlike background | Non-green, sides(8) ≥ 3, not background-like |
| 56 | Yellow halo | Yellow, with a brown pixel at distance 1 or 2 left, right, up or down |
| 57 | Yellow inside leaf | Yellow, sides(4) ≥ 2. Divided by (green + yellow + 1) |
| 58 | White inside leaf | White, sides(4) ≥ 2 |
| 59 | Dark spot centres | Brown, not on the edge, darker than all 8 neighbours and more than 10 below their mean `gray` |

F12, lesion blobs: a lesion pixel is non-green with sides(3) ≥ 3 or sides(8) ≥ 3. Lesion pixels are grouped into 4-connected blobs, and blobs of 1 pixel are ignored.

| # | Feature | Value |
|---|---|---|
| 60 | Small lesions | Blobs of 2–40 pixels × 1000 ÷ (green + 1) |
| 61 | Large lesions | Blobs over 40 pixels × 1000 ÷ (green + 1) |
| 62 | Mean lesion size | Mean blob area ÷ 100 (0 without blobs) |
| 63 | Largest lesion | Largest blob area ÷ (green + 1) |

## 6. Training back ends

Training is not part of the phone's arithmetic: `--backend numpy` and `--backend python` give the same `model.gpim`, to rounding.

## 7. Sliding-window localiser

Where on a photo a model sees its classes. Implemented in `GpiLiteLocator.java` (app) and `gpi_selfstudy/locate.py` (here). Both find the same windows and regions; `tests/test_parity.py --model …` checks this. All window arithmetic is integer, with `/` meaning integer division.

1. **Working image.** If the long side `m` of a w×h photo is over 640, scale it to `(w·640 + m/2)/m` × `(h·640 + m/2)/m`. The app uses Android's bilinear scaling and the Python twin uses Pillow BOX, so the parity test starts from the same working-size pixels.
2. **Window sizes.** Let `s` be the short side. The window sides are `max(min(48, s), s/2)` and `max(min(48, s), s/3)`, in that order.
3. **Positions** along a side of length `L` for window side `d`:
   - If `L ≤ d`, the only position is 0.
   - Otherwise there are `n = ((L − d)·2 + d − 1)/d + 1` positions, `pᵢ = (2·i·(L − d) + n − 1) / (2·(n − 1))` for `i = 0…n−1`.
   - This puts the windows about half a window apart, with the first and last flush with the edges.
   - Windows are scanned by size, then row (`y`), then column (`x`).
4. **Classification.** Each window is cropped and measured with the full feature set (sections 1–5). The model's probabilities are the ensemble mean, as for whole photos.
5. **Candidates.** A window is a candidate if both hold:
   - its top label (the first one on a tie) has a probability of at least the model's `possible` threshold (default 0.50);
   - that label is not a background label: `healthy`, `other`, `not_a_pest` or `not_a_leaf`.
6. **Merging.** Sort the candidates by probability, highest first; the sort is stable, so ties keep scan order. Then go through them in that order:
   - Drop a candidate if its IoU with a region already kept is over 0.3.
   - Also drop it if its intersection with a kept region is over 0.6 of the smaller box.
   - Otherwise keep it. Stop after 6 regions.
7. **Output.** Regions are given in working-image pixels `(label, probability, x, y, side, side)`. The app stores them as fractions of the working image and draws them on the saved photo.

**Training for windows.** Models must also be trained on window-like crops. Otherwise part of a leaf, or a leaf edge against the background, looks like a symptom.
- `study.py synth --windows N` renders scenes of several leaves on one background, with the symptom area known.
- It then crops windows from a third to a half of the short side and labels each one by what it shows:
  - the symptom, if it covers at least 10% (chlorosis), 8% (powdery coating), 1.2% (necrotic spots) or 2% (chewing holes) of the window;
  - otherwise `healthy` if leaf covers at least 25% of the window, or `not_a_leaf` if leaf covers at most 8%;
  - unclear crops are skipped.

`study.py locate --bench N` measures the localiser on new synthetic scenes where the symptom positions are known.
