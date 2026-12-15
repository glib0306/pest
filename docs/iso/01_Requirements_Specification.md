# GPI-DOC-01 Software and system requirements specification

| Field | Value |
|---|---|
| Document ID | GPI-DOC-01 |
| Version | 1.1 (draft) |
| Status | Draft: SRS-B requirements added 2026-12-14, device tests pending |
| Date | 2026-12-14 |
| Standard followed | ISO/IEC/IEEE 29148:2018 (system and software requirements specification) |
| Baseline | App 1.4.0 (versionCode 6), gateway firmware 1.0.0, GPI Lite `gpi-feat-v2` |

## 1 Introduction

### 1.1 Purpose
This specification states what the GPI system shall do and how each requirement is verified. It is the reference for design (GPI-DOC-02, GPI-DOC-03), testing (GPI-DOC-05) and change control (GPI-DOC-09).

### 1.2 Scope
GPI — Global Pest Intelligence — supports pest, disease and weed management on farms in one target area (no per-country variants, DEC-39). It is made up of the following items.

| Item | Location |
|---|---|
| Android app | `apk/` (package `com.gpi.app`) |
| Sensor gateway and nodes (firmware) | `arduino/gpi_gateway`, `arduino/gpi_node` |
| Sensor schematics | `pcb/` (Altium), simulation kit in `proteus/` |
| Licence generator (desktop, Electron) | `QR/generator/` |
| AI self-study and training project (Python) | `self-study/` |
| Reference-data build tools | `apk/tools/` |

The system works fully offline. AI results are preliminary and are confirmed by field evidence: the user measures damage or trap counts after detection (Detect → Measure → Predict → Control, DEC-42).

### 1.3 Section numbering
The section numbers in clause 3 (for example *SRS 3.4*, *SRS 4.9*, *SRS 14*) are the numbers cited in the source code comments. Keep them stable. Offline requirements use `OFF-nnn` and hardware requirements use `HRS nn`. Design decisions are `DEC-nn` (GPI-DOC-02).

### 1.4 Definitions
| Term | Meaning |
|---|---|
| Organism | A pest, disease or weed record in the reference database |
| Detection / identification | Ranking of candidate organisms for an observation (photo and/or description) |
| GPI Lite | The built-in on-device AI engine: 64 image features and a small neural network (`model.gpim`) |
| Localiser | Sliding-window search that shows where on a photo a model sees a symptom |
| Gateway / node | Arduino Nano sensor units: the gateway links to the phone by Bluetooth, nodes link to the gateway by RS485 |
| Licence | A signed QR code that unlocks varieties and modules |
| shall / should / may | Mandatory requirement / recommendation / permitted option (ISO/IEC Directives Part 2 usage) |

### 1.5 Verification methods
**T** test (automated, see GPI-DOC-05) · **D** demonstration on a device · **I** inspection of code or configuration · **A** analysis.

## 2 Overall description

### 2.1 Stakeholders and needs
| Stakeholder | Need |
|---|---|
| Farmer / grower | Identify a problem in the field, know the risk and what to do, without network access |
| Field scout / extension worker | Record screenings, counts and damage; produce reports |
| Plant protection specialist | Correct reference data; check photo labels before AI training |
| Licence administrator | Grant access to varieties and modules per customer and device |
| Developer / data scientist | Retrain AI models with new labelled photos and ship them in the app |

### 2.2 Operating environment
- Android 6.0 (API 23) or newer. The target and compile SDK is 28.
- No network connection is required or used.
- Optional hardware: a Bluetooth HC-05 gateway and up to 8 RS485 sensor nodes.

### 2.3 Constraints
- No INTERNET permission.
- Location is optional: a mark on the farm's bird's-eye photo, no GPS and no location permission (DEC-58).
- No cloud services.
- AI output shall never be presented as a final diagnosis.
- Pesticide products shall come only from national registration data (DEC-34).

### 2.4 Assumptions
- Reference data is reviewed by specialists before release. Draft records are marked.
- The user enters regional action thresholds where none are recorded.

## 3 Functional requirements: application

Each requirement is one testable "shall" statement. *Trace* names the main implementation file. Paths are relative to `apk/app/src/main/java/com/gpi/app/` unless stated.

### SRS 3.1 Modules
| ID | Requirement | Verif. | Trace |
|---|---|---|---|
| SRS-3.1-01 | The app shall give access to all modules from one menu, grouped as Recognition, Knowledge, Monitoring & forecast, Control and System. | D | `MoreActivity.java` |
| SRS-3.1-02 | Field monitoring shall manage farms, fields/greenhouses and monitoring records. A screening or measurement may be marked on the farm's bird's-eye photo (#13, 11; DEC-58). | D, I | `FarmsActivity.java` |
| SRS-3.1-03 | The pest map shall plot located farms, fields, screenings, measurements and treatments, filtered by organism and period, over an optional offline base map (image + JSON bounds in `GPI/Maps`) at true ground scale, and export GeoJSON (11). | D, I | `MapActivity.java`, `widget/FieldMapView.java` |

### SRS 3.2 Dashboard
| ID | Requirement | Verif. | Trace |
|---|---|---|---|
| SRS-3.2-01 | The dashboard shall offer Take photo, Search, the top 3 suggested actions for today and the language switch. | D | `MainActivity.java` |
| SRS-3.2-02 | Today actions shall be ranked by urgency from risk alerts, overdue or unevaluated treatments, offline sensors and scouting. Sensor readings older than 6 h shall not be treated as current. | D, I | `logic/TodayPlanner.java` |

### SRS 3.3 Search
| ID | Requirement | Verif. | Trace |
|---|---|---|---|
| SRS-3.3-01 | The user shall be able to search and filter all organisms by name (English or Chinese), host, status, presence in the region and quarantine status. | D, T | `PestListActivity.java`, `apk/tools/test_seed_db.py` (search index) |

### SRS 3.4 Photo capture and image processing
| ID | Requirement | Verif. | Trace |
|---|---|---|---|
| SRS-3.4-01 | Photos shall be taken through the system camera app or imported from local storage. The app shall not request the CAMERA permission. | I | `core/Photo.java`, `AndroidManifest.xml` |
| SRS-3.4-02 | The app shall support rotate and crop before analysis. | D | `widget/CropImageView.java` |
| SRS-3.4-03 | Saved photos shall be at most 1600 px on the long side (DEC-18). | I | `ai/ImageTools.java` |
| SRS-3.4-04 | Each photo shall get a quality score (0–100) with warnings, shown with the result. | D | `ai/ImageTools.java` (`assess`) |

### SRS 4 AI, analytics and knowledge
| ID | Requirement | Verif. | Trace |
|---|---|---|---|
| SRS-4.1-01 | Identification shall run the active LeafSymptom and PestClassifier models on the device. It shall show each step of the analysis. | D | `IdentifyActivity.java` |
| SRS-4.1-02 | When the active LeafSymptom model is field-validated (SRS-4.11-03), the app shall show where on the photo the symptom is seen. It shall use the sliding-window localiser specified in `self-study/docs/FEATURES.md` §7: at most 6 regions, with background labels excluded. For other models it shall show that areas are shown only for validated models. | T, D | `ai/GpiLiteLocator.java`, `IdentifyActivity.java`, `self-study/tests/test_parity.py` |
| SRS-4.1-03 | The localiser shall find the same windows and regions as the training project's implementation on the same pixels. | T | `test_parity.py` (localiser) |
| SRS-4.6-01 | Risk prediction shall combine environment fit (from the organism's prediction rules) and population (last count ÷ action threshold) as score = 0.6·env + 0.4·pop. It shall adjust for trend and variety reaction, and report a level (Low, Moderate, High, Critical or Insufficient data) with a confidence. | I, D | `logic/RiskEngine.java` |
| SRS-4.6-02 | A prediction model marked as draft shall show a "DRAFT model" warning. | D | `PredictionActivity.java` |
| SRS-4.6-03 | Prediction shall be scoped to the chosen farm and field: sensor readings, counts and measurements from other farms shall not be used. With no field chosen, the whole farm counts. | I, D | `PredictionActivity.java`, `logic/RiskEngine.java` |
| SRS-4.7-01 | The knowledge centre shall search indexed documents and the encyclopedia with local full-text search (FTS4). It shall not use a language model (DEC-22). | I | `KnowledgeActivity.java` |
| SRS-4.8-01 | Inference shall run behind one classifier interface implemented by the built-in GPI Lite engine. No separate runtime shall be required. | I, T | `ai/ModelRegistry.java`, `ai/GpiLiteModel.java` |
| SRS-4.8-02 | The phone engine shall compute the same features and probabilities as the training project, with differences below 1e-6. | T | `test_parity.py` |
| SRS-4.9-01 | Models shall be stored as `<Type>/<ModelId>/` folders holding `metadata.json` and the model file: `model.gpim` (GPI Lite) or `model.tflite` (TensorFlow Lite, DEC-45). They live in the app's storage area, reachable over USB (DEC-32). | I | `core/Paths.java`, `ai/ModelRegistry.java` |
| SRS-4.10-01 | The app shall scan and verify models: SHA-256 checksum, feature version (GPI Lite), input shape and output count (TensorFlow Lite), label count, and that the model loads. It shall activate one model per type, allow a model to be disabled and keep inference history. | T, D | `ModelRegistry.java`, `test_selfstudy.py` (tamper check) |
| SRS-4.10-02 | A preinstalled model shall be installed and activated on first start, unless the user has disabled it. A newer bundled version shall replace an older one. A bundled model that names an older model in `"replaces"` shall take over from it when that model is active. | D | `ModelRegistry.installBundled` |
| SRS-4.11-01 | Without a validated model the app shall not claim species recognition. It shall direct the user to manual identification. | D | `ModelsActivity.java` |
| SRS-4.11-02 | AI results shall be labelled with the confidence levels Likely (≥ 0.80 with a margin of ≥ 0.20), Possible (≥ 0.50) or Unknown. They shall be presented as preliminary (DEC-20). | T, I | `ai/Confidence.java`, `self-study/gpi_selfstudy/evaluate.py` |
| SRS-4.11-03 | A model shall count as field-validated only if its `metadata.json` records a passed validation on real photos that were never used for training. The defaults are: at least 100 photos, at least 10 per class, accuracy ≥ 85 %, and ≥ 90 % of "Likely" answers right. For models that are not field-validated:<br/>• the level shall be capped at "Possible, please verify";<br/>• their weight in detection shall be halved;<br/>• no symptom areas shall be drawn;<br/>• a warning shall be shown (DEC-40). | T, D | `ai/Confidence.java` (`cap`), `AiModel.fieldValidated`, `logic/DetectEngine.java`, `study.py validate`, `cnn.py validate` |
| SRS-4.11-04 | A TensorFlow Lite model shall turn logits into probabilities with the temperature in its `metadata.json` (softmax of logits ÷ T). T shall be fitted on held-out photos that were not used for training. Its accuracy and validation shall be measured on the exported `.tflite` file (DEC-45). | T, I | `ai/TfliteModel.java`, `self-study/cnn.py` |

### SRS 5 Detection and screening
| ID | Requirement | Verif. | Trace |
|---|---|---|---|
| SRS-5-01 | Detection shall fuse AI 0.45, host 0.25 (minor host × 0.6), symptoms 0.15, environment 0.15 and AI leaf symptom 0.10 (used only at confidence ≥ 0.5). Weights shall be re-normalised over the evidence available. | I | `logic/DetectEngine.java` |
| SRS-5-02 | Screening shall follow Field → Observe → Record → Assess. It shall compute damage and count levels 1–5 and allow a follow-up date. | D, I | `ScreeningActivity.java`, `logic/Assessment.java` |
| SRS-5-03 | *Superseded by DEC-41 (2026-12-13).* Expert review of identifications was removed; `ExpertReviewActivity.java` was deleted. | — | — |
| SRS-5-04 | After the user chooses an organism on the result screen, the app shall offer Measure damage / trap count, then Predict risk and Control. A saved measurement shall offer Predict risk and Control. | D | `IdentifyResultActivity.java`, `FieldAnalysisActivity.java` |
| SRS-5-05 | Field measurements (trap count, damage %, weed cover %) shall be saved with organism and field, and shall raise the population term of risk prediction for 30 days in the same field or farm. | I, D | `logic/RiskEngine.java` |

### SRS 6–8 Knowledge, crops and control
| ID | Requirement | Verif. | Trace |
|---|---|---|---|
| SRS-6-01 | Encyclopedia records shall show taxonomy, names, hosts, symptoms, life cycle, quarantine status and a "Draft record" badge when not reviewed. | D | `PestDetailActivity.java` |
| SRS-7-01 | Crops and varieties shall be browsable. Variety details shall open only for licensed varieties. | D | `CropListActivity.java`, `VarietyActivity.java` |
| SRS-8-01 | Control advice shall list methods per organism. Pesticide products shall come only from imported national registration packages (DEC-34). | I | `ControlActivity.java` |
| SRS-8-02 | Treatments shall move through planned → applied → evaluated. Efficacy shall be computed from pre- and post-treatment infestation levels. When untreated check-plot levels are entered, it shall use Henderson–Tilton (check before and after) or Abbott (check after only), and show which method was used. | D | `TreatmentsActivity.java` (`efficacy`) |

### SRS 9 and 20 Sensors and Bluetooth
| ID | Requirement | Verif. | Trace |
|---|---|---|---|
| SRS-9-01 | The app shall connect to a paired gateway over Bluetooth Classic SPP. It shall read live readings, synchronise the time, set the poll interval (10–3600 s), scan nodes and download stored history. | D | `bt/GatewayLink.java`, `SensorActivity.java` |
| SRS-20-01 | Each Bluetooth line shall be one JSON object with a CRC-16/CCITT-FALSE field. Lines with a wrong CRC shall be rejected (DEC-11). | T, I | `core/Crc16.java`, `proteus/tools/gpi_console.py --selftest` |
| SRS-9-02 | Calibration shall be done in the app from raw values (DEC-06): two-point soil dry/wet, and temperature and humidity offsets. Light shall be shown as a relative index, never as lux. | I | `bt/Calib.java` |

### SRS 10 Reports
| ID | Requirement | Verif. | Trace |
|---|---|---|---|
| SRS-10-01 | The app shall write A4 PDF reports on the device for screening, trend, environment, prediction, control effectiveness, variety and season. | D | `logic/ReportBuilder.java`, `ReportsActivity.java` |

### SRS 12 Licensing
| ID | Requirement | Verif. | Trace |
|---|---|---|---|
| SRS-12-01 | Licences shall be verified offline: RSA-2048 SHA256withRSA over the payload, against built-in public keys 1 and 2 (DEC-25, DEC-26, DEC-31). | T, I | `license/LicenseCodec.java`, `QR/generator/test/selftest.js` |
| SRS-12-02 | Checks shall run in order: signature, revocation, device, clock rollback (> 24 h, DEC-27), not yet valid, expired, not activated. | I | `license/LicenseManager.java` |
| SRS-12-03 | Modules shall be gated per licence bit (DEC-30). The user's own data shall always stay viewable and exportable. | D, I | `core/BaseActivity.java` |
| SRS-12-04 | The licence generator shall refuse a private key that does not match the app's public key. | T | `selftest.js` |
| SRS-12-05 | Every variety shall carry a licence price (database v7). The app shall show it on variety screens, and the generator shall show the total for the selected scope and log it. | D, T | `VarietyRepo.java`, `QR/generator/lib/price.js` |

### SRS 14 and 24 Data management
| ID | Requirement | Verif. | Trace |
|---|---|---|---|
| SRS-24-01 | All data shall be kept in a local SQLite database. Schema upgrades shall run step by step and never drop user tables. | T, I | `core/Db.java`, `test_seed_db.py` |
| SRS-24-02 | Reference-data updates shall merge by natural key. They shall refresh draft records, keep reviewed records and never change user data. | T | `core/Seed.java`, `apk/tools/seed_merge.sql`, `test_seed_db.py` |
| SRS-14-01 | Backups shall be encrypted with a password: PBKDF2-HMAC-SHA1 with 20,000 iterations and AES-256-GCM (DEC-16). Restore shall keep a safety copy first. | I, D | `core/Crypto.java`, `DataActivity.java` |
| SRS-14-02 | The app shall export CSV (screening, counts, predictions, sensor readings, detections) and an offline exchange file (DEC-17). | D | `DataActivity.java` |
| SRS-14-03 | The app shall check database integrity (integrity and foreign-key checks) on request. | D | `DataActivity.java` |
| SRS-14-05 | The app shall install signed update packages for revocation lists, registration data and knowledge documents (DEC-44). It shall refuse a package with a bad signature, a package past its expiry date, and a replayed or older package (sequence number per scope). It shall audit both installs and refusals. | T, D | `license/UpdatePackage.java`, `QR/generator/test/selftest.js` |

### Language
| ID | Requirement | Verif. | Trace |
|---|---|---|---|
| SRS-L-01 | The interface shall be available in English and Chinese, switchable in the app. Pest reference texts may stay in English with Chinese names shown. | D, I | `core/I18n.java`, `assets/i18n/zh.tsv` |

### SRS-B Requirements taken from the BioGuard SRS (GPI-DOC-11, DEC-51)
| ID | Requirement | Verif. | Trace |
|---|---|---|---|
| SRS-B-01 | From counts of specimens per severity grade (0 = healthy to the scale maximum), the app shall compute incidence = 100 × affected ÷ examined and the McKinney severity index = 100 × Σ(count × grade) ÷ (examined × maximum grade). It shall refuse negative counts, a maximum of 0 and an empty sample, and warn below 10 specimens. The latest index shall feed the risk forecast. | D | `FieldAnalysisActivity.java` (`Survey`), `logic/RiskEngine.java`, MT-11 |
| SRS-B-02 | The user shall be able to write, edit and delete one note per entry, list all notes and open an entry from its note. Notes shall be keyed by the entry code and kept by reference-data updates. | D, T | `core/UserData.java`, `NotesActivity.java`, `test_seed_db.py`, MT-12 |
| SRS-B-03 | Searches that led to an entry shall be recorded (at most 50), offered under an empty search box and clearable. | D | `PestListActivity.java`, MT-13 |
| SRS-B-04 | The app shall offer four text sizes, applied on top of the phone's font size on every screen, and a light and a dark theme. | D | `core/I18n.java`, MT-14 |
| SRS-B-05 | An entry shall be readable aloud with the phone's text-to-speech engine, at a reading speed chosen in Settings (four steps), resuming at the part where reading was last stopped. Voice search shall use the phone's recogniser with offline preferred. Missing engines or voices shall be reported, never worked around online by GPI. | D | `core/Speech.java`, `PestListActivity.java`, MT-15 |
| SRS-B-06 | The photo editor shall offer an optional lighting correction (grey-world white balance with gains 0.7–1.4, gamma 0.5–2 towards mid-grey, contrast stretch) and point to it when a photo is dark or over-exposed. | D | `ai/ImageTools.java`, MT-16 |
| SRS-B-07 | PDF documents and videos in GPI/Learning shall open offline. The furthest page or position shall be kept, and an item shall count as completed at its last page or at 95 % of a video. | D | `LearnActivity.java`, `KnowledgeActivity.java`, MT-17 |
| SRS-B-08 | The licence generator shall export its issue logs and issued files to a dated folder, never copying a key file. | D, I | `QR/generator/main.js` |
| SRS-B-09 | When the user has chosen no crop, an analysed photo (camera or gallery) shall fill in the crop model's best crop answer, shown with its source, marked "please check" below the "Likely" level, and changeable by the user. A variety shall never be taken from a photo (DEC-48, DEC-50, DEC-54). | T, D | `logic/CropContext.java`, TS-CROP, MT-18 |
| SRS-B-10 | The user shall be able to teach GPI their own organisms on the phone: add photos per organism (gallery, camera, or identifications with a chosen organism), train a classifier head on the bundled frozen feature extractor without network, see the result on photos kept aside, and remove an organism's photos. The trained model shall be installed as its own model type (MyOrganisms), verified by checksum, run next to any species model with the higher score per organism, and its answers capped at "Possible" (DEC-40, DEC-52). | T, D | `ai/SelfStudy.java`, `ai/HeadTrainer.java`, `SelfStudyActivity.java`, TS-HEAD, MT-19 |

## 4 Offline and privacy requirements (OFF)

| ID | Requirement | Verif. | Trace |
|---|---|---|---|
| OFF-001 | The app shall not declare the INTERNET permission. | I | `AndroidManifest.xml` |
| OFF-002 | Every function shall work without a network connection. | D | whole app |
| OFF-003 | AI inference and training data shall stay on the device or PC; nothing shall be uploaded. | I | `ai/`, `self-study/` |
| OFF-004 | Location shall be optional: a mark in photo coordinates on the farm photo; no GPS and no location permission; stored on the device and shared only in exports the user makes. | I | `MapActivity.java`, `AndroidManifest.xml` |
| OFF-005 | Licences shall be issued and checked offline (QR codes or files). | I, T | `license/`, `QR/` |
| OFF-006 | Reference data shall ship inside the APK as a SQLite database (`assets/db/gpi_seed.db` only). | T | `test_seed_db.py` |
| OFF-007 | Backup and restore shall work with local files only. | D | `DataActivity.java` |
| OFF-008 | Android cloud backup shall be off (`allowBackup=false`); cleartext traffic shall be disallowed. | I | `AndroidManifest.xml` |
| OFF-009 | Models shall be installed by copying folders (USB or SD card) or preinstalled in the APK. | D | `ModelRegistry.java` |
| OFF-010 | Data shall move between devices only by user-initiated files (CSV, exchange file, backup). | D | `DataActivity.java` |

## 5 Hardware requirements (HRS)

| ID | Requirement | Verif. | Trace |
|---|---|---|---|
| HRS 16 | The gateway shall be an Arduino Nano with an HC-05 module (AltSoftSerial, pins 8/9, 9600 baud), a DHT22, a soil-moisture sensor (A0), an LDR (A1), a DS3231 clock and a microSD card. | I | `arduino/gpi_gateway/config.h` |
| HRS 17 | Up to 8 nodes (addresses 1–8 set by DIP switch) shall answer Modbus RTU function 0x04, input registers 0–6, at 9600 8N1 over RS485 (DEC-04, DEC-05). | I, T | `arduino/gpi_node/gpi_node.ino`, `gpi_console.py --selftest` |
| HRS 18 | The gateway shall poll every 60 s by default (10–3600 s), send a heartbeat every 10 s and log to microSD every 5 min (DEC-07). | I | `config.h` |
| HRS 19 | A sensor fault shall only set a status bit. Nodes shall always answer. Watchdogs: 8 s on the gateway, 2 s on a node. | I | firmware |
| HRS 20 | The gateway shall keep 30 days of history and return up to 500 readings per request. | I | firmware |

## 6 AI training requirements (self-study)

| ID | Requirement | Verif. | Trace |
|---|---|---|---|
| SS-01 | The training project shall train, re-train (with replay and a tolerance check), evaluate and bundle models in the app's format. | T | `self-study/study.py`, `test_selfstudy.py` |
| SS-02 | A re-trained model shall not be saved if accuracy on known classes falls by more than the tolerance (default 1 percentage point), unless forced. | T | `cmd_restudy` |
| SS-03 | Every model shall carry its metadata: dataset, training parameters, metrics, lineage and checksum. | T | `modelio.py` |
| SS-05 | `study.py validate` shall evaluate a model on real labelled photos, refuse photos that are also in the given training folders, and record pass or fail in `metadata.json` without changing the model checksum. | T | `cmd_validate`, `test_selfstudy.py` |
| SS-04 | Training may use numpy (`--backend numpy`) and shall give the same model, to rounding, as plain Python. | T | `nn_np.py`, `test_selfstudy.py` |

## 7 Quality requirements

The quality characteristics, measures and targets are in GPI-DOC-04. The safety-relevant requirements are SRS-4.11-01/02, SRS-8-01 and SRS-4.11-03: AI results are preliminary, only registered products are listed, and unvalidated models are capped at "Possible". There is no expert check of identifications (DEC-41).

## 8 Traceability

Requirement → test traceability is in GPI-DOC-05 §6. Requirement → design traceability is the *Trace* column above, together with GPI-DOC-02.
