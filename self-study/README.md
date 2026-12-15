# GPI self-study: train and re-train the on-device AI models

This folder is a small Python project. It trains the AI models that GPI runs on the phone, and re-trains ("re-studies") them as new labelled photos come in.

The phone needs no separate AI runtime. GPI has a built-in engine, **GPI Lite**, written in plain Java:

1. It reduces a photo to a 64×64 grid.
2. It measures 64 colour, texture and lesion features, from a 64×64 and a 128×128 grid.
3. It runs a small neural network on those features.

This project computes exactly the same features: a parity test checks that Python and Java agree to about 10⁻¹², so a model trained here behaves the same on the phone. Everything runs offline and nothing is uploaded.

| Model type | What it answers | Labels | Used in the app |
|---|---|---|---|
| `LeafSymptom` | What does the leaf show? | `healthy`, `chlorosis`, `necrotic_spots`, `powdery_coating`, `chewing_holes`, `not_a_leaf` (extendable) | Adds a symptom to *Detect*: candidates whose description mentions it gain evidence |
| `PestClassifier` | Which organism is it? | GPI pest codes (or scientific names) | Adds an AI image score to *Detect*, fused with crop, part, description and sensors |

GPI ships with **`gpi-leaf-baseline` v1.0.0**, a LeafSymptom model that is installed and activated on first start.

> [!IMPORTANT]
> The baseline was trained on **synthetic** leaf pictures only (rendered by `study.py synth`). Its 97.9% validation accuracy is measured on synthetic images, not on field photos. Treat its results as preliminary. Re-study it with real, labelled photos before you rely on it (see *Real photos* below).

## Requirements

- Python 3.7 or newer
- Pillow (`pip install -r requirements.txt`)
- Optional: numpy (`pip install numpy`), for about 40x faster training. Without it, training runs in plain Python.
- Optional: TensorFlow 2.11 (`pip install tensorflow-cpu==2.11.0`) and numpy, only for `cnn.py` (CNN models). Keras downloads the ImageNet weights once.
- Optional: a JDK, only for `tests/test_parity.py`. Android Studio's bundled one is found automatically.

No GPU needed. On an 8-core laptop, measuring 3,600 new photos with 3 augmented variants each takes about 10 minutes; features are cached, so each photo is measured only once. Training the baseline (5 networks in parallel, 80 epochs) takes about 35 seconds with numpy and about 25 minutes without.

`--backend` chooses how training does its arithmetic: `auto` (default: numpy if installed), `numpy` or `python`. Both give the same model, to rounding; the model file and the phone engine are the same either way.

## Quick start

```bash
cd self-study
pip install -r requirements.txt

# 1. starter pictures: 3,600 synthetic leaves (6 classes) and 3,600 window crops for the localiser
python study.py synth --per-class 600 --windows 600

# 2. train the baseline
python study.py train --data data/synthetic --labels labels/leaf_symptom.json \
    --type LeafSymptom --id gpi-leaf-baseline --name "GPI leaf symptom baseline" \
    --version 1.1.0 --hidden 48 --lr 0.005 --l2 0.001 --augment 3 --epochs 80 --patience 80 --ensemble 5

# 3. look at models/LeafSymptom/gpi-leaf-baseline_v1.1.0/report.md, then check the localiser
python study.py locate --model models/LeafSymptom/gpi-leaf-baseline_v1.1.0 --bench 40
python study.py predict --model models/LeafSymptom/gpi-leaf-baseline_v1.0.0 my_leaf.jpg
```

## Your own photos

Put the photos in one folder per label. Folder names are the labels.

```
data/field/
  healthy/          IMG_0012.jpg ...
  chlorosis/        ...
  powdery_coating/  ...
```

Aim for at least 50 photos per class, taken in the conditions the phone will meet: different leaves, light, backgrounds and distances. The project splits the photos 80/20 into training and validation by file name, so the same photo always falls on the same side.

Train a new model:

```bash
python study.py train --data data/field --labels labels/leaf_symptom.json \
    --type LeafSymptom --id my-leaf-model --version 1.0.0
```

### Re-study: continue training an existing model

```bash
python study.py restudy --model models/LeafSymptom/gpi-leaf-baseline_v1.0.0 \
    --data data/field --replay data/synthetic
```

- **Starting point.** It starts from the existing weights, so the model keeps what it learned.
- **New classes.** A label folder the model does not know yet becomes a new class.
- **`--replay`.** This mixes the earlier training images back in, so old classes are not forgotten.
- **Safety check.** The re-studied model is compared with the previous one on the same validation photos. If accuracy on the known classes drops by more than `--tolerance` (default 1%), nothing is saved. Pass `--force` to save it anyway.
- **Version.** The new version is the next minor (1.0.0 → 1.1.0). The previous version and its checksum are recorded in `lineage`.

### Study efficiently

Labelled photos are the expensive part. Three features make each photo, and each hour of labelling, count more.

| What | How | Effect on the baseline |
|---|---|---|
| **Augmentation** | `--augment 3` on `train` or `restudy`. Each training photo is also seen mirrored, turned, cropped tighter, brighter or darker, more or less saturated, or slightly blurred. Validation always uses the real photos only. | 88.1 % → 90.9 % validation accuracy |
| **Fine lesion features** | Feature version 2 adds a 128×128 grid: small enclosed lesions, holes that show the background, yellow halos, yellow and white patches in the leaf, dark spot centres, and the number and size of separate lesions. | With clearer training pictures and more data: 90.9 % → 97.3 % |
| **Learning-rate decay** | Cosine schedule from `--lr` down to 5 %, so the weights settle (`--no-decay` turns it off). | Steadier validation; with the lesion-size features 97.7 % |
| **Ensemble** | `--ensemble 5` trains 5 networks with different seeds in parallel and averages their probabilities. The app runs all of them. | **97.9 %**; "Likely" answers are right 99.1 % of the time |
| **Parallel, cached features** | New photos are measured on all CPU cores (`--workers` to limit). The results are cached next to the photos, so re-study runs skip the slow step. | Measuring runs on all 8 cores |
| **Active learning** | `suggest` runs the model on unlabelled photos, ranks them by how unsure it is (smallest gap between the two best classes), and copies the most uncertain ones into folders named after its guess. You only check these and move the wrong ones. | You label the photos the model learns most from, instead of photos it already gets right |

A typical cycle with new field photos:

```bash
python study.py suggest --model models/LeafSymptom/gpi-leaf-baseline_v1.0.0 --photos new_photos --top 50
#   check data/to_label/<label>/, move wrong photos to the right folder
python study.py restudy --model models/LeafSymptom/gpi-leaf-baseline_v1.0.0     --data data/to_label --replay data/synthetic --augment 3
```

`suggestions.csv` in the output folder lists every photo with its prediction, confidence and uncertainty.

## Where on the photo: the sliding-window localiser

The app shows boxes around the parts of a photo where the leaf-symptom model sees a symptom, and `python study.py locate` does the same here. It works like this:

1. The photo is scaled to at most 640 px.
2. It is covered with overlapping square windows of half and a third of the short side.
3. Each window is classified with the same model.
4. Windows showing a symptom (not healthy, not "not a leaf") at 50 % or more are kept. The strongest are kept and overlapping weaker ones dropped, up to 6 boxes.

The exact rules are in [docs/FEATURES.md](docs/FEATURES.md) §7. `tests/test_parity.py` checks that the phone finds exactly the same boxes.

A model trained only on whole leaves mistakes parts of leaves and leaf edges for symptoms. To avoid this, train with window crops: `synth --windows 600` renders scenes of several leaves on one background and cuts windows from them, labelled by what each window shows. Measure the localiser with `locate --bench 40`:
- how often the symptom gets a box with the right label;
- how many boxes land where there is no symptom;
- how many healthy-only scenes get a box.

Boxes point the user at an area to check. They are not a measurement of how much of the leaf is affected.

## Field validation: when the app trusts a model

A model is trusted in full only after it passes on **real photos it has never seen**:

```bash
python study.py validate --model models/LeafSymptom/<id>_v<version>     --data data/field_test --train-data data/synthetic data/field
```

**Default gate:**
- at least 100 photos;
- at least 10 per class;
- accuracy of at least 85 %;
- at least 90 % of "Likely" answers right.

The result, pass or fail, is written to `metadata.json` as `"validation"`. The checksum stays valid. `--train-data` refuses photos that are also in the training folders.

**Until a model passes, the app treats it as unvalidated:**
- it never says "Likely";
- it counts for half in the ranking;
- it shows a warning;
- it draws no symptom boxes.

**Measured on 2026-12-13.** On 41 real Wikimedia Commons photos:
- the synthetic-only baseline v1.0.0 was right 41.5 % of the time;
- v1.1.0, trained with window crops, was right 34.2 % of the time.

Both fail, so real, labelled photos are needed before the AI can be trusted. `tools/fetch_test_photos.py` downloads such a test set, with credits; check every photo by eye.

## Real photos: download, check, split, train, validate

A model trained on synthetic leaves does not transfer to field photos (see above). This pipeline trains and tests on real photos instead.

**1. Download freely licensed real photos.** Sources and the label of each source class are listed in `labels/real_sources.json`:
- **PlantDoc:** real-world photos of 13 crops, sorted by disease. Only classes whose typical symptom is one of the six labels are used.
- **Wikimedia Commons:** search results for each label, limited to public domain, CC0, CC BY and CC BY-SA.

```bash
python tools/fetch_real_photos.py --out data/real/raw --sources plantdoc
python tools/fetch_real_photos.py --out data/real/raw_commons --sources commons --exclude ../GPI_test_photos
```

Every photo is listed in `CREDITS.csv` with its source, author, licence and link. `--exclude` skips the photos of an independent test set, so that set stays unseen. Re-running continues where an interrupted download stopped.

> [!WARNING]
> **PlantDoc is for evaluation only.** Many of its photos are watermarked stock images (Alamy, Shutterstock, Getty) that the authors collected from the web. The dataset's CC BY 4.0 label cannot grant the photographers' rights. `study.py` records each training photo's source in `metadata.json`, and `bundle` refuses a model that was trained on PlantDoc photos, including models re-studied from one.

**2. Check the labels by eye.** Labels come from the source class or the search words, not from a look at each photo. Commons searches in particular return many unrelated pictures: about three-quarters of the "chewing damage" results showed no damage.

```bash
python tools/contact_sheet.py --data data/real/raw_commons --labels chewing_holes --out sheets
python tools/curate.py --data data/real/raw_commons --label chewing_holes --index sheets/chewing_holes_index.csv --keep 13,18,19-21
```

Rejected photos move to `_rejected/`, which training ignores. `--move 30:chlorosis` moves a photo to the right label. Every decision is logged in `REVIEW.csv`.

**3. Split once, with a fixed seed.**

```bash
python study.py split --data data/real/raw_commons --out data/real/clean --exclude ../GPI_test_photos
```

- Near-duplicates (re-saved or rescaled copies, by a 64-bit difference hash) stay together on one side.
- Photos found under two labels are dropped.
- Photos matching the independent set are dropped.
- `split.json` records all of this.

**4. Train, then validate on the test side** (never used for training):

```bash
python study.py train --data data/real/clean/train data/synthetic --type LeafSymptom --id gpi-leaf-real \
    --labels labels/leaf_symptom.json --hidden 32 --ensemble 3 --augment 3 --epochs 200
python study.py validate --model models/LeafSymptom/gpi-leaf-real_v1.0.0 --data data/real/clean/test \
    --train-data data/real/clean/train data/synthetic --report reports/real
```

**Measured on 2026-12-13** (details in `docs/iso/06_AI_System.md` §4.2):
- **Data:** 2,007 PlantDoc photos in four classes, split 75/25.
- **Test set:** 430 test photos after a by-eye label check.

| Model | PlantDoc test (430) | Independent Commons set (27 photos in the same 4 classes) |
|---|---|---|
| v1.0.0, synthetic only (bundled) | 37.4 % | 40.7 % |
| real photos, 5 × 64 hidden | **74.2 %** ("Likely" right 87 %) | **33.3 %** |
| `cnn.py`, MobileNetV3-Large + head | **86.3 %** ("Likely" right 96 %) | **59.3 %** |
| `cnn.py`, + fine-tuning 8 epochs | **88.6 %** ("Likely" right 94 %) | **66.7 %** |

**Reading:**
- **Real training photos double accuracy on photos like them.** The synthetic-only model gets 37.4 % on the PlantDoc test; the model trained on real photos gets 74.2 %.
- **The features set a ceiling.** Changing the network or the training gives no more than 73–74 %. The limit is the 64 hand-crafted colour and texture features.
- **The gain does not carry over to another source.** On photos from a different source the real-photo model is no better, so it has learned the look of one dataset.
- **Learned image features help.** The CNN models (next section) reach 86–89 % and transfer better, but they are still below 98 %.
- **No model trained here passes the field-validation gate.** None is bundled, and `bundle` refuses the PlantDoc-trained ones in any case.

Remaining work:
- **Commons photos for all labels (done 2026-12-14).** 446 photos were checked by eye. `gpi-leaf-cnn` v1.0.0, trained on the 319 train-side photos with `cnn.py --augment 8`, is now preinstalled in place of the GPI Lite baseline. It scores 81.7 % on the 109 test-side photos and 63.4 % on the independent set (`docs/iso/06_AI_System.md` §4.2). It is not field-validated.
- **More photos of the weak classes.** Powdery coating, chewing holes and chlorosis have only 18–25 training photos each. Labelled field photos from the app's export would help most.

## CNN models: MobileNetV3 with TensorFlow Lite (`cnn.py`)

`cnn.py` trains a convolutional classifier the app runs with its TensorFlow Lite engine (DEC-45). It starts from MobileNetV3 pre-trained on ImageNet; only the GPI head, and optionally the last layers, are trained here. It uses the same `<label>/` folders, labels file, `split`, field-validation gate and PlantDoc rule as `study.py`.

```bash
python cnn.py train    --data data/real/clean/train --type LeafSymptom --id gpi-leaf-cnn --labels labels/leaf_symptom.json                        --fine-tune-epochs 8 --test data/real/clean/test
python cnn.py validate --model models/LeafSymptom/gpi-leaf-cnn_v1.0.0 --data data/real/clean/test --train-data data/real/clean/train
python cnn.py bundle   --model models/LeafSymptom/gpi-leaf-cnn_v1.0.0
```

How it works:
- **Input:** the whole photo is scaled to 224 × 224 (no crop), as the phone does. The model takes pixel values 0–255; its first layers do the ImageNet scaling.
- **Stage 1:** the backbone is frozen. Its embedding of each photo, a mirrored copy and `--augment` random variants (rotation, crop, light, colour) trains a dropout + dense head.
- **Stage 2** (`--fine-tune-epochs`): the last `--fine-tune-layers` layers (40 by default; batch-norm layers stay frozen) are trained with a small learning rate on augmented photos.
- **Held-out photos:** 15 % of the training photos, chosen by picture content so copies stay together, or `--calib`. They are used for early stopping and for the temperature.
- **Temperature scaling:** T minimises the log-loss on the held-out photos. The app turns the model's logits into probabilities as softmax(logits ÷ T), so "Likely" means what it says.
- **Export:** `model.tflite`, float16 by default (5.7 MB for Large; `--quantize dynamic` gives about 3.3 MB, but runs slowly in desktop TensorFlow). `metadata.json` gives `"format": "tflite"`, the input size, scale and offset, `"output": "logits"`, the calibration, labels, thresholds, sources and checksum.
- **Every number is measured on `model.tflite`:** the held-out metrics, `evaluate` and `validate` all run the exported file, the file the phone runs.
- **Time:** on an 8-core CPU, about 6 minutes without fine-tuning and 11 minutes with 8 epochs, for 1,245 photos.

Copy the model folder to the phone like any other model. The app checks the checksum, the input shape `[1, 224, 224, 3]` and the number of outputs before it activates the model.

## Learn from what the phone has seen

1. In the app, open **Data → Export**. It writes `detections_<time>.csv` to `GPI/Exports`, listing every detection photo with the organism the user chose for it.
2. Copy that CSV and the phone's `GPI/Images` folder to the computer. Over USB, they are under `Android/data/com.gpi.app/files/GPI/`.
3. Build a labelled folder from them:

   ```bash
   python study.py import-gpi --csv detections_*.csv --images path/to/GPI/Images --out data/field
   ```

   - A photo is used when the user chose an organism for it on the result screen (exported as `confirmed`). Photos left unidentified are skipped.
   - Check the copied folders before training: a wrong choice on the phone becomes a wrong label.
   - Labels are pest codes, so the folder trains a `PestClassifier`.
   - Photos for a LeafSymptom model are sorted into symptom folders by hand.
4. Re-study or train, then install the new model on the phones (next section).

### Species model from iNaturalist photos (DEC-53)

```bash
python tools/fetch_species_photos.py --availability data/species/availability.json --out data/species/raw   # CC0 and CC BY only, via GBIF
python tools/split_by_observer.py --raw data/species/raw --out data/species/split --exclude labels/species_exclude.json
python head.py train --data data/species/split/train --test data/species/split/test --credits data/species/raw/CREDITS.csv \
    --negatives data/crop/split_v12/train --negative-test data/crop/split_v12/test --negatives-skip other_plant \
    --type PestClassifier --id gpi-species --name "GPI species recognition" --version 1.0.0
python head.py bundle --model models/PestClassifier/gpi-species_v1.0.0
```

- Photos: iNaturalist research-grade observations found through GBIF; CC BY-NC is never used, because GPI is sold. One photo per observation, at most 3 per observer, 240 px.
- The split keeps every observer on one side, so the test measures photos of people the model has not seen.
- Look at contact sheets before training (`tools/contact_sheet.py`): research grade confirms the name, not that the photo shows what a farmer sees. Excluded organisms and the reason go into `labels/species_exclude.json`.
- Always give `--negatives` (photos without these organisms, here the crop photos): without them the model named an organism on 48 % of healthy crop photos; with them, 4.3 %.

### Or let the phone learn: Teach GPI

The app can also train on the phone itself (More → Teach GPI, DEC-52). It uses a frozen, pretrained feature extractor that this project makes:

```bash
python cnn.py features --background data/background   # writes ../apk/app/src/main/assets/ai_base/gpi-features_v1.0.0
```

- `model.tflite`: ImageNet MobileNetV3-Large without its classifier, 960 features per 224 × 224 photo (float16).
- `background.bin`: the features of the photos in `--background` (here 80 healthy leaves and 100 not-a-leaf photos, all from the leaf training side), used as the class "other". Format: `GPIF`, count, dimension (int32), then float32 values, little-endian.
- On the phone, `HeadTrainer.java` trains a softmax-regression head on these features. `tests/test_head_parity.py` checks that it equals a numpy copy of the same algorithm.
- The photos the user teaches are kept in `GPI/AI/SelfStudy/<organism code>/`, one folder per code, so `train` or `cnn.py train` can use them here as well.

## Install a model on a phone

Each model is written as a folder:

```
models/<Type>/<ModelId>_v<version>/
  model.gpim        weights (JSON)
  metadata.json     id, name, version, labels (titles, Chinese titles, keywords), dataset, metrics, checksum
  report.md         validation accuracy, per-class precision/recall, confidence levels, worst mistakes
  confusion.csv
  training_log.json
```

1. Copy the folder to the phone at `Android/data/com.gpi.app/files/GPI/AI/Models/<Type>/`.
2. In GPI, open **AI Model Management → Scan & verify models**. The app checks:
   - the SHA-256 checksum;
   - that the model loads in the GPI Lite engine.
3. Tap **Activate**. Only one model of each type is active at a time.

To make a model the one **preinstalled** in the APK, run the command below and rebuild the app. It writes the model to `apk/app/src/main/assets/ai/` and replaces the older bundled version of the same model id.

```bash
python study.py bundle --model models/LeafSymptom/<id>_v<version>
```

Phones that already have an older bundled version switch to the new one on the next start, unless the user disabled that model.

## Commands

| Command | Purpose |
|---|---|
| `synth` | Render synthetic leaf-symptom pictures (`--per-class`, `--seed`, `--windows` for localiser window crops) |
| `train` | New model from labelled folders (`--type`, `--id`, `--version`, `--hidden`, `--epochs`, `--lr`, `--l2`, `--augment`, `--workers`, `--backend`) |
| `restudy` | Continue training a model with new photos (`--replay`, `--tolerance`, `--force`, `--augment`, `--workers`, `--backend`) |
| `evaluate` | Accuracy, per-class precision/recall and confidence levels on any labelled folder (`--report`) |
| `predict` | Top results and confidence level for photos |
| `locate` | Where on photos the model sees symptoms: draws numbered boxes into `data/located/` (`--bench N` measures the localiser on synthetic scenes) |
| `suggest` | Rank unlabelled photos by uncertainty and copy the most useful ones for labelling (`--top`) |
| `import-gpi` | Labelled folder from the app's detections export |
| `bundle` | Preinstall a model in the next APK build |

`cnn.py` has `train`, `evaluate`, `validate`, `predict` and `bundle` for CNN models (see above), and `features` for the on-phone feature extractor.

## Tests

```bash
python tests/test_selfstudy.py   # train (augmented), re-study, evaluate, predict, suggest, tamper check, import
python tests/test_parity.py --model models/LeafSymptom/gpi-leaf-baseline_v1.0.0   # Java = Python
python tests/test_cnn.py [--tflite]   # temperature scaling, held-out split; with --tflite: model.tflite = Keras + softmax(logits / T)
python tests/test_head_parity.py FEATURES.npz --mirror   # on-phone trainer (Java) = numpy, on saved feature vectors
```

## How it works

- **Features** ([docs/FEATURES.md](docs/FEATURES.md)), 64 numbers:
  - hue histogram, achromatic fractions, saturation and brightness;
  - chromatic coordinates and excess-green index;
  - gradient orientation, edge density, local dark and light spots;
  - centre against border, and four quadrants;
  - lesions: non-green pixels enclosed by green tissue, at two distances.
  - fine (128×128): small enclosed lesions, holes that show the background, yellow halos around brown spots, yellow and white patches inside the leaf, dark spot centres, and the number and size of separate lesions.
- **Network**, in `gpi_selfstudy/nn.py`:
  - standardised features feed one hidden ReLU layer (24–32 units) and a softmax output;
  - trained with Adam, class-balanced weights and L2;
  - early stopping keeps the weights with the best validation accuracy.
- **Confidence levels** follow the app's rule (`Confidence.java`):
  - **Likely**: top ≥ 80% and at least 20 points ahead of the second;
  - **Possible**: top ≥ 50%;
  - otherwise **Unknown**.

  Per-model thresholds can be set in `metadata.json` (`thresholds`).

### Limits

These are small models on hand-measured features, not deep networks.

- They separate clear colour and texture patterns well: yellowing, spots, white coating, holes, no leaf.
- They cannot tell apart species that look alike.
- Accuracy depends on how close the training photos are to field conditions.

GPI therefore always fuses AI evidence with the crop, the affected part, the description and the sensor conditions, and caps unvalidated models at "Possible".
