# GPI-DOC-06 AI system documentation

| Field | Value |
|---|---|
| Document ID | GPI-DOC-06 |
| Version | 1.0 |
| Status | Released |
| Date | 2026-12-13 |
| Standards followed | ISO/IEC 42001:2023 (AI management system), ISO/IEC 23894:2023 (AI risk management), ISO/IEC 5338:2023 (AI system life cycle), ISO/IEC 5259-2:2024 (data quality measures) |

## 1 AI policy (ISO/IEC 42001, 5.2)

1. **Assistance only.** GPI's AI assists people; it does not decide. Every AI result is shown as preliminary, with a confidence word (Likely / Possible / Unknown, DEC-20). It is confirmed by field evidence: the user measures damage or trap counts before predicting and treating (DEC-42). There is no expert check in the app (DEC-41).
2. **On-device.** AI runs only on the user's device and the developer's PC. No data is sent anywhere (OFF-003).
3. **No unvalidated claims.** Without a validated model, the app does not claim species recognition (SRS-4.11-01). A model that has not passed field validation on real photos never says "Likely", counts for half, and shows no symptom areas (DEC-40, SRS-4.11-03). Up to three photos of the same plant can be combined (mean confidence per label); when the photos disagree on the top answer, it stays below "Likely" (DEC-64). Whether combining photos raises accuracy has not been measured yet, so no such claim is made.
4. **Traceable models.** Every model carries its training data description, parameters, metrics, lineage and a checksum. Models whose checksum fails are not used.
5. **Human correction.** The organism the user chooses on the result screen is exported and, after a label check on the PC, fed back into training through the re-study process (§6).

## 2 AI system inventory

| System | Type | Status | Purpose | Location |
|---|---|---|---|---|
| GPI leaf symptom CNN (gpi-leaf-cnn) | LeafSymptom classifier (MobileNetV3-Large + head, TensorFlow Lite), 6 classes: healthy, chlorosis, necrotic spots, powdery coating, chewing holes, not a leaf | Preinstalled; not field-validated | Describe the visible symptom; adds evidence (weight 0.10) to detection | `assets/ai/LeafSymptom/` |
| GPI leaf symptom baseline | GPI Lite classifier, same 6 classes | Replaced in the APK by the CNN; kept in `self-study/models` | Base for re-study; the localiser needs a GPI Lite model | `self-study/models/LeafSymptom/` |
| Sliding-window localiser | Uses the LeafSymptom model on windows | Built in; shown only for field-validated models | Show where on the photo the symptom is | `ai/GpiLiteLocator.java` |
| GPI crop recognition CNN (gpi-crop-cnn) | CropClassifier (MobileNetV3-Large + head, fine-tuned, TensorFlow Lite), 23 classes: 21 crops, other plant, not a plant | Preinstalled (v1.1.0); not field-validated | Suggest the crop when the user chose none; used only at the "Likely" level (DEC-50) | `assets/ai/CropClassifier/` |
| GPI species recognition (gpi-species) | PestClassifier: head on the frozen feature extractor, 163 organisms (DEC-53) | Preinstalled (v1.0.0); not field-validated | Species evidence (weight 0.45, halved while unvalidated) | `assets/ai/PestClassifier/` |
| Feature extractor (gpi-features) | ImageNet MobileNetV3-Large without its classifier, frozen; 960 features per photo (TensorFlow Lite float16, 6.0 MB) and 180 background vectors | Preinstalled; pretrained, not trained by GPI | Base for on-phone self-study | `assets/ai_base/gpi-features_v1.0.0/` |
| My organisms (gpi-my-organisms) | MyOrganisms (own type, run next to PestClassifier): softmax-regression head trained on the phone on the user's own labelled photos (DEC-52) | Made by the user; capped at "Possible" | Species evidence for the organisms the user taught | `GPI/AI/Models/PestClassifier/`, `ai/SelfStudy.java` |
| CNN classifiers (TensorFlow Lite) | MobileNetV3 + GPI head, either type | Engine built in; the preinstalled leaf model uses it | As the GPI Lite model of the same type | `ai/TfliteModel.java`, `self-study/cnn.py` |
| Detection fusion | Rule-based weighted evidence | Built in | Rank candidate organisms | `logic/DetectEngine.java` |
| Risk prediction | Rule-based | Built in | Pest risk level | `logic/RiskEngine.java` |
| Image measurements | Classical image processing (colour segmentation, connected components) | Built in | Leaf damage %, trap counts, weed cover | `ai/ImageAnalysis.java` |

Only the first eight are machine-learned. Rule-based components are reviewed like other code.

## 3 Intended use and limits

- **Intended use:** a first look at a leaf photo in the field, to prioritise what to check and whom to ask.
- **Not intended:**
  - a final diagnosis;
  - a reason to apply a pesticide on its own;
  - quantitative measurement of disease severity (the localiser boxes are a guide, not a measurement);
  - species identification by the LeafSymptom model.
- **Known limits:**
  - The current models were trained on **synthetic images only**; field accuracy is unknown.
  - Holes over dark soil can look like spots.
  - Unusual backgrounds can cause false regions.

## 4 Model card: GPI leaf symptom baseline

| Item | v1.0.0 | v1.1.0 |
|---|---|---|
| Architecture | 5-network ensemble, each 64 → 48 ReLU → 6 softmax | Same |
| Features | `gpi-feat-v2`, 64 numbers (FEATURES.md §1–5) | Same |
| Training data | 600 synthetic whole-leaf images per class, 3 augmented variants each | Same, plus 600 synthetic localiser window crops per class (FEATURES.md §7) |
| Training | Adam, cosine learning-rate decay, lr 0.005, L2 0.001, 80 epochs, 20 % validation (augmented variants kept out of validation) | Same; numpy back end |
| Validation accuracy | 97.9 % (707 images); "Likely" correct 99.1 % | See §4.1 |
| Localiser benchmark | See GPI-DOC-04 §3 | See §4.1 |
| Thresholds | likely 0.80, margin 0.20, possible 0.50 | Same |

### 4.1 Results (2026-12-13)

| Test | v1.0.0 | v1.1.0 |
|---|---|---|
| Validation during training | 97.9 % (707) | 96.7 % (1,393, includes window crops) |
| Held-out synthetic whole leaves (600) | 98.2 % | 97.5 % |
| Held-out synthetic window crops (600) | 83.2 % | 95.7 % |
| Localiser benchmark (40 + 20 scenes): false boxes per scene / healthy scenes with a box | 1.18 / 75 % | 0.55 / 40 % |
| **Real photos (41, Wikimedia Commons, sorted by eye)** | **41.5 %** ("Likely" right 40 %) | **34.2 %** ("Likely" right 40 %) |
| Field-validation gate | Not passed | Not passed |

**Conclusion.** Window training fixes the localiser on synthetic scenes. Neither model works on real photos: training on synthetic images alone does not transfer to field photos. Both models are therefore treated as unvalidated in the app (DEC-40). v1.0.0 stays bundled. v1.1.0 is kept in `self-study/models/` as the starting point for re-study with real photos, because it has already learned window crops.

### 4.2 Real-photo training experiments (2026-12-13)

These experiments used the real-photo pipeline in `self-study/` (README, *Real photos*):
- **Data:** 2,007 PlantDoc photos in 4 of the 6 classes, mapped from disease classes by `labels/real_sources.json`.
- **Split:** `study.py split` with seed 1 and 25 % test. Near-duplicates were kept on one side, and 40 photos found under two labels were dropped.
- **Test set:** 430 test photos, after a by-eye label check removed fruit-only pictures, slides and drawings (`REVIEW.csv`).
- **Classes:** healthy 161, necrotic spots 219, chlorosis 17, powdery coating 33. There were no chewing-damage or non-leaf photos.

| Model | Trained on | Accuracy | "Likely" right |
|---|---|---|---|
| v1.0.0 (bundled) | synthetic only | 37.4 % | 43.8 % of 283 |
| A | real photos, 3 augmented variants, 3 × 32 hidden | 72.8 % | 84.4 % of 269 |
| B | re-study of v1.0.0 with real photos + synthetic replay | 73.0 % | 86.4 % of 199 |
| C | real photos, 5 × 64 hidden, stronger regularisation | 74.2 % | 87.1 % of 248 |
| D | `cnn.py`: MobileNetV3-Large (ImageNet) frozen + GPI head; float16 `model.tflite` | 86.3 % | 95.6 % of 338 |
| E | as D, then the last 40 backbone layers fine-tuned for 8 epochs | **88.6 %** | 94.3 % of 370 |

**Cross-source check.** The 27 photos of the independent Wikimedia Commons set that fall in the same four classes were never used for training and come from a different source:
- v1.0.0: 40.7 %;
- model C: 33.3 % ("Likely" right 43.8 % of 16);
- model D: 59.3 % ("Likely" right 76.5 % of 17);
- model E: 66.7 % ("Likely" right 76.5 % of 17). Chlorosis stays the weak class (1 of 5 right).

D and E were measured on the exported `.tflite` file, the file the phone runs. Their temperatures came out near 1 (1.02 and 1.14), because the head was already close to calibrated. With 228 held-out photos, the calibration error moves by a few points either way. Training took 6 minutes (D) and 11 minutes (E) on an 8-core CPU.

**Conclusions:**
- **The gain does not transfer.** It holds on photos from the same source and disappears on another source.
- **Real photos help.** They double accuracy on real photos: from 37 % to 74 %.
- **The features set the limit.** All three GPI Lite set-ups level off at 73–74 %. The limit is the 64 hand-crafted colour and texture features (gpi-feat-v2), not the network or the training time.
- **Learned features raise it.** Pre-trained CNN features (D, E) reach 86–89 % on the same test and do better across sources (59–67 % against 33 %), with the TensorFlow Lite engine (DEC-45).
- **98 % has not been reached.** Every result is still below the 98 % target. The cross-source result (67 % of 27 photos) is too small to read much into and far from the target. The next gain needs more real, correctly labelled photos from several sources, above all chlorosis and powdery coating.
**Model shipped from clean photos (2026-12-14).** Wikimedia Commons photos were downloaded for all six labels and checked by eye:
- **Kept:** 446 of 922 downloaded (`REVIEW.csv` lists every rejection);
- **Split:** 319 train and 109 test (`study.py split`, seed 1). 13 photos matching PlantDoc or the independent set were dropped.
- **Model:** `cnn.py` trained MobileNetV3-Large with 8 augmented variants per photo and no fine-tuning (`gpi-leaf-cnn` v1.0.0, preinstalled).

| Test set | gpi-leaf-cnn v1.0.0 | gpi-leaf-baseline v1.0.0 |
|---|---|---|
| Commons test (109, 6 classes) | **81.7 %** ("Likely" right 84.4 % of 32) | 45.9 % ("Likely" right 34.0 % of 47) |
| Independent set (41, 6 classes) | **63.4 %** | 41.5 % |
| All PlantDoc (2,007, 4 classes, another source) | 51.8 % | — |

The other set-ups tried scored lower on the Commons test: fine-tuning gave 78.9 %, and adding 40 synthetic leaves per class gave 78.0 % (68.3 % on the independent set). The weak classes are powdery coating, chewing holes and chlorosis, with 18–25 training photos each.

- **PlantDoc is for evaluation only.** Many of its photos are watermarked stock images whose licences the dataset cannot grant. These models are therefore not bundled: `study.py bundle` refuses models trained on PlantDoc photos. A model for the app is trained only on photos with a verified per-photo licence: Wikimedia Commons, and the user's own exports.

## 4A Model card: GPI crop recognition (gpi-crop-cnn v1.1.0)

| Item | Value |
|---|---|
| Task | Name the crop in a photo: rice, wheat, maize, soybean, cotton, potato, barley, sugarcane, tea, rapeseed, tomato, cucumber, cabbage, pepper, eggplant, apple, citrus, grape, strawberry, mulberry, banana; or "other plant" or "not a plant" |
| Data | 849 training and 221 test photos from Wikimedia Commons (free licences, per-photo credits in `CREDITS.csv`), each checked by eye (`REVIEW.csv`); "not a plant" photos reused from the leaf data set. The v1.0.1 split (`study.py split`, seed 1) was kept and extended: new photos 20 % test per label with seed 1, near-duplicates checked across sides (`data/crop/split_v11/extend.json`) |
| Training | ImageNet MobileNetV3-Large; head for 16 epochs, then the last 40 layers fine-tuned (stopped early after 4 epochs); temperature T = 1.97 fitted on 118 held-out training photos |
| Results (test side, 221 photos) | Accuracy 63.8 %, macro F1 0.576. "Likely" answers 96.5 % right (56 of 58). Weakest: mulberry 0 of 4, tomato 25 %, maize, pepper and apple 40 %, barley and soybean 43 %. On the 187 test photos of v1.0.1: 67.9 % (v1.0.1: 67.4 %), "Likely" 96.4 % right (54 of 56). Trained once with the v1.0.1 settings, not selected on the test side |
| Field validation | **Not passed**: accuracy below 85 % and several classes with fewer than 10 test photos. Photos are Commons pictures of whole plants and fields, not phone photos of affected leaves |
| Use in the app | Exception to the DEC-40 "Possible" cap, limited to context: the crop is shown as "AI nn % from photo · not field-validated" and the user can change it. Since DEC-54 a photo always fills in the best crop answer. "Likely" answers were right 96.5 % of the time (56 of 58); weaker answers about half the time (85 of 163), so they are marked "please check". It never names an organism or a variety |
| Thin crops | Maize, sugarcane, mulberry, pepper, apple and grape were added in v1.1 with 15–25 training and 4–6 test photos each; their test figures are very uncertain |

## 4B Model card: My organisms (on-phone self-study)

| Item | Value |
|---|---|
| Task | Name the organisms the user taught, or "other (not taught)" |
| Data | The user's own photos on the phone (`GPI/AI/SelfStudy/<organism code>/`, table `self_study_samples`), labelled by the user; at least 5 photos per organism. Each photo also gives a mirror image. 180 bundled background vectors (80 healthy leaves, 100 not-a-leaf photos from the leaf training side) form the class "other" |
| Features | Frozen ImageNet MobileNetV3-Large (gpi-features v1.0.0), whole photo at 224 × 224; features are cached per photo and recomputed only when the extractor version changes |
| Training | Softmax regression on standardised features: full-batch Adam, 300 steps, learning rate 0.05, L2 1e-3 (`HeadTrainer.java`); equal to a numpy reference to 1e-13 (TS-HEAD) |
| Measurement | For organisms with 10 or more photos about one in five (fixed by the file name) is kept aside, and every fifth background vector likewise. The temperature is fitted on them (grid 0.5–5); the screen shows accuracy, sure answers (≥ 80 %) and per-organism counts |
| Use in the app | Installed as model `gpi-my-organisms` v1.N of type MyOrganisms with a SHA-256 checksum and activated. It runs next to the species model: each organism gets the higher of the two probabilities, "other" the lower (`ModelRegistry.mergeSpecies`). Metadata says the labels are the user's own and `validation` is false, so results stay at "Possible" (DEC-40). The head requires the feature extractor version it was trained with |
| Expected quality | On the leaf-symptom photos the same method gave 81.7 % (6 classes, Commons test side) and 70.7 % on the independent set, against 63.4 % for the shipped leaf CNN. A user's own figures depend entirely on their photos and labels |
| Limits | Own labels can be wrong; few photos give unstable results; a model knows only what it was taught, plus "other" |

## 4C Model card: GPI species recognition (gpi-species v1.0.0)

| Item | Value |
|---|---|
| Task | Name one of 163 organisms (84 weeds, 60 insects and mites, 15 diseases, 2 snails, a bird and a rat), or "other" |
| Data | 9,217 training and 2,412 test photos of iNaturalist research-grade observations, found through GBIF (CC0 and CC BY only; author, licence and observation link of each photo in `CREDITS.csv`, also bundled). One photo per observation, at most 3 per observer; the test side holds whole observers not on the training side (`tools/split_by_observer.py`, seed 1). Class "other": 180 background vectors and the 817 training photos of the crop model (21 crops and not a plant, without "other plant") |
| Review | Contact sheets of the disease classes and of random insect and weed classes were checked by eye; Botryosphaeria dothidea was excluded (`labels/species_exclude.json`). Research grade means community agreement, not a reference identification |
| Training | Softmax regression on the frozen gpi-features v1.0.0 (same algorithm as HeadTrainer.java), mirror images, 300 steps, learning rate 0.05, L2 1e-3 (chosen on validation photos of other observers; more steps or a stronger penalty did not help, validation about 50–52 %); temperature 1.25 |
| Results | 48.5 % right first answer and 65.7 % in the top three on 2,412 photos of observers not seen in training; answers of "Likely" strength (20 % of photos) 93.8 % right; on 211 crop photos without any of these organisms, an organism at "Possible" or above 4.3 % of the time and never at "Likely" strength. Weakest: Amaranthus tuberculatus, Plasmopara viticola, Polypogon fugax |
| Field validation | **Not passed**: no field photos with reference identifications. Results capped at "Possible", half weight (DEC-40) |
| Limits | iNaturalist photos mostly show the organism itself, often close up; phone photos of crop damage look different. Viruses, bacteria, nematodes and storage pests are not covered (almost no photos). A linear head on general image features reaches about 50 %; a fine-tuned network would likely do better at about 6 MB more |

## 5 Data management (ISO/IEC 5259-2)

| Quality aspect | Practice | Measure |
|---|---|---|
| Provenance | Each model's `metadata.json` names the folders, counts per class and a note; synthetic data is reproducible from a seed | Recorded in every model |
| Label accuracy | Synthetic generator classes are defined with minimum symptom amounts (for example chlorosis ≥ 20 % of the leaf, powdery ≥ 15 %); window labels need a minimum symptom share and unclear crops are skipped. Field labels come only from detections where the user chose the organism (`import-gpi` skips the others unless `--include-unreviewed`) | Label rules in `synth.py`; review status in the export |
| Balance | Class weights from original (non-augmented) counts | `class_weights` |
| Independence of validation | Augmented variants are never in validation; localiser benchmark scenes use separate seeds | `dataset.split`; `locate.bench` |
| Representativeness | **Gap:** no field photos yet | GPI-DOC-10 NC-06 |
| Retention | Training images stay on the developer PC (`self-study/data/`, not in git) | `.gitignore` |

## 6 Life cycle (ISO/IEC 5338)

```mermaid
flowchart LR
  A[Collect: synth / import-gpi from user-chosen detections, labels checked] --> B[Train or re-study<br/>replay + tolerance check]
  B --> C[Evaluate: report.md, confusion matrix, localiser bench, parity test]
  C -->|accepted| D[Bundle in APK or copy model folder]
  D --> E[Phone: checksum + load check, activate]
  E --> F[Use: preliminary results, measure, predict]
  F --> G[Monitor: inference history, corrections]
  G --> A
  C -->|rejected| B
```

**Acceptance criteria for releasing a model** (all must hold):
1. Validation accuracy is not lower than the previous released version by more than 1 percentage point. Re-study refuses to save otherwise unless forced (SS-02).
2. `test_parity.py --model <folder>` passes.
3. For LeafSymptom models, the localiser benchmark shows no more false regions per scene than the released version.
4. The model card (this section) and the release record (§9) are updated.

## 7 AI risk assessment (ISO/IEC 23894)

| ID | Risk | Cause | Effect | Likelihood | Severity | Treatment | Residual |
|---|---|---|---|---|---|---|---|
| AIR-01 | Wrong symptom shown as Likely | Domain shift from synthetic to field photos (measured: 41.5 % on real photos) | User checks the wrong organism; possible wrong treatment | High | Medium | Field-validation gate: "Likely" impossible, weight halved, warning shown until validated (DEC-40); measurement before prediction (DEC-42); field data re-study | Medium–High until field validation (no expert check, DEC-41) |
| AIR-02 | False localiser regions | Model trained on whole leaves; domain shift on real photos | User inspects healthy areas | High | Low | Symptom areas hidden for unvalidated models (DEC-40); training with window crops; "guide, not a measurement" text; benchmark gate | Low |
| AIR-03 | Missed symptom | Small or faint lesions | Problem not noticed | Medium | Medium | Scouting workflow does not depend on AI; trap and damage tools | Medium |
| AIR-04 | Tampered or wrong model installed | File copied from an unknown source | Wrong results | Low | High | SHA-256 checksum, feature-version check, load test; one active model per type | Low |
| AIR-05 | Over-reliance on AI | Confidence numbers misread | Treatment without verification | Medium | High | Confidence words, no "diagnosis" wording, products only from registration data (DEC-34) | Medium |
| AIR-06 | Forgetting old classes when re-training | Re-study on new data only | Lower accuracy on old symptoms | Medium | Medium | `--replay`, tolerance check, lineage | Low |
| AIR-07 | Biased training data | Only some crops, backgrounds or regions | Worse results for others | High | Medium | Collect field photos across crops and backgrounds; per-class report | Medium |

## 8 Human oversight

- **No expert check.** Expert review was removed (DEC-41). The user chooses the organism and confirms it with measurements; labels are checked on the PC before training.
- **Users.** Users see the top three AI results with probabilities and the model version.
- **Turning AI off.** Any model can be disabled in AI models; detection then works from host, symptoms and environment only.

## 9 Release record

| Date | Model | Decision | Evidence |
|---|---|---|---|
| 2026-12 | gpi-leaf-baseline v1.0.0 | Released (preinstalled) | `self-study/models/LeafSymptom/gpi-leaf-baseline_v1.0.0/report.md` |
| 2026-12-13 | gpi-leaf-baseline v1.0.0 | Field validation failed (41.5 % on 41 real photos); stays bundled as an unvalidated model, capped at "Possible" | `metadata.json` "validation" |
| 2026-12-13 | gpi-leaf-baseline v1.1.0 | Not released: no better on real photos (34.2 %); kept as the base for re-study | `self-study/models/LeafSymptom/gpi-leaf-baseline_v1.1.0/` |
| 2026-12-14 | gpi-crop-cnn v1.0.1 | Released (preinstalled): 67.4 % on 187 test photos, "Likely" right 95.5 %; not field-validated; used only at "Likely" (DEC-50) | `self-study/models/CropClassifier/gpi-crop-cnn_v1.0.1/`, `self-study/data/crop/train_v1_ft.log` |
| 2026-12-14 | gpi-crop-cnn v1.1.0 | Released (preinstalled), replacing v1.0.1: 21 crops; 63.8 % on 221 test photos, "Likely" right 96.5 % (56 of 58); 67.9 % on the v1.0.1 test photos; not field-validated; used only at "Likely" | `self-study/models/CropClassifier/gpi-crop-cnn_v1.1.0/` (`test_report.md`, `test_report_v101set.md`), `self-study/data/crop/train_v11.log` |
| 2026-12-14 | gpi-crop-cnn v1.2.0 | Not released: on the same 232 test photos 59.9 % against 62.5 % for v1.1.0, "Likely" right 94.7 % against 96.6 %; mulberry still 0 of 8 | `self-study/models/CropClassifier/gpi-crop-cnn_v1.2.0/DECISION.md` |
| 2026-12-14 | gpi-leaf-cnn v1.0.0 | Released (preinstalled), replacing the baseline: better on every real-photo test (Commons test 81.7 % against 45.9 %; independent set 63.4 % against 41.5 %). Field validation failed (accuracy below 85 %, "Likely" right 84.4 %, 3 classes with fewer than 10 test photos), so results are capped at "Possible" | `self-study/models/LeafSymptom/gpi-leaf-cnn_v1.0.0/report.md`, `validation/` |
| 2026-12-14 | gpi-features v1.0.0 | Released (preinstalled): pretrained ImageNet MobileNetV3-Large as a frozen feature extractor for on-phone self-study (DEC-52) | `assets/ai_base/gpi-features_v1.0.0/metadata.json`, TS-HEAD |
| 2026-12-14 | gpi-species v1.0.0 | Released (preinstalled): 48.5 % right first answer and 65.7 % in the top three on 2,412 photos of observers not seen in training; answers of "Likely" strength (20 % of photos) 93.8 % right; on 211 crop photos without any of these organisms, an organism at "Possible" or above 4.3 % of the time and never at "Likely" strength; not field-validated, capped at "Possible" (DEC-53). An earlier run without crop photos as "other" was not released: it named an organism on 48 % of crop photos | `self-study/models/PestClassifier/gpi-species_v1.0.0/report.md`, `self-study/data/species/train_v1.log` |
