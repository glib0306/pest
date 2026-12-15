# GPI-DOC-12 Gap analysis: AgriGuard AI specification v1.0 against GPI

| Item | Value |
|---|---|
| Compared document | "AgriGuard AI — Complete Technical Project Requirements and Development Specification", v1.0 (SRS, architecture and roadmap; supplied by the user on 2026-12-15) |
| Compared product | GPI — Global Pest Intelligence, Android app 1.4.0 (schema v14), QR licence generator, self-study training project |
| Date | 2026-12-15 |
| Decision | User decision, 2026-12-15 (DEC-59). GPI keeps its name, its Java code base and its single app, as it did for the BioGuard SRS (GPI-DOC-11). The specification is used as a source of requirements, and the gaps that fit GPI are closed step by step. Location stays local GIS on the farm photo with no GPS (DEC-58), so GPS and OpenStreetMap requirements are met another way. The name "AgriGuard AI", the package layout, Room and CameraX are **not adopted** |

Status words:
- **Met**: GPI does this now.
- **Partial**: GPI does part of it; the note says what is missing.
- **Gap**: not in GPI.
- **Differs**: GPI meets the intent another way, on purpose.
- **Out of scope**: outside GPI's agreed scope.

## 1 Summary

| Area | Status | Main gaps (closed on 2026-12-15 in brackets) |
|---|---|---|
| Offline operation (§14) | Met | None. There is no INTERNET permission, and since DEC-58 no location permission either |
| Recognition (§3, §4, §7) | Partial | No object detector for counting several pests in one photo (a sliding window marks symptom areas instead). No segmentation model. No growth-stage recognition from the photo. Most models are not validated on field photos. (Image-quality gate added; multi-image confirmation added) |
| Severity (§3.2) | Met | (Level 0 "No visible symptoms" added: levels 0–5; a recorded pest is at least level 1) |
| Weeds (§3.3) | Partial | 84 weed species in the species model, plus weed-cover percentage. No per-plant crop-versus-weed detection, no density per m² and no herbicide-resistance records |
| Risk prediction (§9) | Partial | No imported weather-file inputs and no historical climate. No "Very high" word (GPI uses Critical). (Missing inputs are named in every prediction; rainfall and leaf wetness are now used by three published warning rules) |
| IPM and treatment (§10) | Met | Registration is checked against a country field and products with PHI/REI. A pollinator-risk field per product is carried by the registration package and shown with the product; an empty field is shown as "not stated in the registration package" (DEC-66) |
| Field management (§11) | Differs | Photo-based GIS instead of GPS and OSM tiles (DEC-49, DEC-58) |
| Database (§12) | Differs | Same entities under GPI names. Plain SQLite, not Room |
| Worldwide packages (§8) | Out of scope / Gap | GPI covers one area (DEC history). Signed update packages exist, but there are no regional packages |
| Security (§15) | Partial | The admin PIN protects settings and, when switched on, locks the whole app after it has been left (DEC-67). No biometrics, and the lock does not encrypt the database |
| Performance (§16) | Partial | An in-app speed check times identification and search on the phone in hand and marks emulators (DEC-69). Measured on the emulator only; the three reference phones are still to be run (GPI-DOC-05 PT-01) |
| Validation (§17.4) | Differs | Expert review was removed (user decision, 2026-12-13). Unvalidated models are capped instead (DEC-40, DEC-56) |

## 2 Functional scope and navigation (§2)

| Spec item | Status | GPI today |
|---|---|---|
| Pest, disease and weed identification | Met (one scanner) | One "AI Pest Identification" screen covers pests, diseases and weeds. Results are grouped by type, and the Pests / Diseases / Weeds lists can be browsed separately |
| Crop identification | Met | CropClassifier v1.1.0: 21 crops plus other_plant and not_a_plant. It always fills in the crop, marked "please check" below Likely (DEC-54) |
| Severity, diagnosis engine, treatment, IPM, field management, risk, analytics, knowledge, backup | Met | See sections 3–10 |
| GPS mapping | Differs | Local GIS on the farm's bird's-eye photo with marks (DEC-58) |
| 14-item navigation | Differs | 8-tile home, bottom bar (Home, Pests, Crops, Sensors, More), following the user's own screen designs |

## 3 Identification (§3.1–3.4)

| Spec item | Status | GPI today |
|---|---|---|
| Camera and gallery input | Met | System camera intent and gallery picker |
| Several pests in one photo; visible count | Partial | Trap-count mode counts insects on sticky traps (`ai/ImageAnalysis.java`). A general photo gives one ranked list, plus numbered symptom areas from the sliding window. There is no object detector |
| Scientific and common names; confidence | Met | Scientific name, English and Chinese names, AI percentage and evidence level |
| Unknown / uncertain result | Met | "Nothing identified", candidates capped at "Weak" without evidence, crop unsure → no organism named (DEC-56) |
| Direct identification versus symptoms that only suggest a pest | Met | Candidates show their evidence lines: image match, host, plant part, description, leaf symptom |
| Life cycle, damage symptoms, monitoring, controls | Met | Organism detail tabs; control methods ordered IPM → biological → cultural → physical → mechanical → chemical |
| Disease: leaf, fruit, stem and whole plant | Partial | The leaf-symptom model reads leaves. Plant part is chosen by the user and used as evidence. There is no separate fruit or stem model |
| Differential diagnosis, similar symptoms | Met | Ranked candidates with evidence. "Similar organisms" on the detail page |
| Visual estimate versus laboratory diagnosis | Met | Results say "not confirmed" and "not field-validated". No laboratory claim is made |
| Severity scale 0–5 and percentage of area | Partial | Damage percentage from the photo (leaf-damage mode) and on screening. Levels 0–5 (0 = no visible symptoms and no pest recorded), and a McKinney index from graded counts with grade 0 = healthy |
| Weed recognition; crop versus weed; seedlings; growth stage | Partial | The species model has 84 weeds; weed-cover percentage by excess green. No seedling stage or per-plant crop/weed split |
| Weed density and distribution mapping | Partial | Weed-cover percentage can be marked on the farm photo and shown on the map. There is no density per m² |
| Herbicide resistance | Partial | Resistance to a mode-of-action group (HRAC for weeds, FRAC for diseases, IRAC for the rest) is held per organism in `resistance_cases`, with the country, the year, the active ingredient and its source. GPI ships no case: rows come from a signed resistance package (accepted by the app since 2026-12-15, DEC-71; before that the type was refused) or from the user, and the group and source are both required. A plan using a group with a documented case for its target is warned, as is a group the user applied twice or more on that field in a year. The reference data still describes resistance only as text in the control methods (DEC-66) |
| Crop catalogue (§3.4) | Partial | 69 crops in the reference data; the photo model recognises 21 of them |

## 4 Image workflow and confidence (§4)

| Spec item | Status | GPI today |
|---|---|---|
| 14-step workflow | Met | Detect: photo → preprocessing → quality check → crop model → leaf-symptom and species models → fusion → evidence levels → knowledge → controls → saved to history (DEC-57) |
| Quality check before inference; ask for another photo | **Met (2026-12-15)** | Brightness, contrast, focus (variance of the Laplacian) and resolution. When two or more checks fail, GPI now asks for a new photo before analysing; "Analyze anyway" is still possible |
| Relevant-subject check | Partial | The crop model's not_a_plant class. There is no general check for whether the photo contains a pest |
| Calibrated confidence; OOD; crop compatibility; similar-class comparison | Partial | Temperature scaling in self-study; host compatibility in fusion; similar-class margin used for "Likely". No separate OOD detector |
| Multi-image confirmation | Met | Up to three photos of the same plant per analysis; each model runs on every photo and the answers are averaged; photos that disagree on the top answer keep it below Likely (DEC-64) |
| Per-model, per-species thresholds from validation | Partial | Each model has its own "Likely" threshold. Thresholds are not set per species |

## 5 Architecture and technology (§5, §6, §13)

| Spec item | Status | GPI today |
|---|---|---|
| Offline, native, modular | Met | Java, Android SDK, packages `ai`, `logic`, `core`, `license`, `data`, `bt`, `widget` |
| CameraX, Room, WorkManager, MPAndroidChart | Differs | System camera, direct SQLite with migrations, no background jobs, custom chart views. The aim is a small dependency set |
| Android Location APIs | Differs | Not used (DEC-58) |
| One inference framework | Met | TensorFlow Lite only, plus the GPI Lite engine in plain Java |
| Folder layout `com.agriguard.ai/...` | Not adopted | GPI keeps `com.gpi.app` |

## 6 Model development (§7)

| Spec item | Status | GPI today |
|---|---|---|
| Specialised models | Partial | Crop classifier, leaf-symptom model, species model (163 organisms) and the user's own model from Teach GPI. No YOLO detector and no segmentation model |
| Dataset sources and licences | Met | iNaturalist (via GBIF), CC0 and CC BY only, never CC BY-NC (DEC-53). PlantDoc is used for evaluation only |
| Annotation fields; field versus laboratory photos | Partial | Labels, source and licence are recorded per photo. No boxes, masks or growth stage |
| Splits without near-duplicates; geographic holdout | Partial | Splits by observation. No geographic holdout |
| Targets: macro F1 ≥ 0.85, mAP50 ≥ 0.80 | Gap | Not reached on real photos. For example, the leaf model scored 41.5 % on 41 real photos. These are targets, not claims |
| Quantisation and benchmarks | Partial | Float16 TFLite. No INT8 comparison and no device benchmarks |
| Model package metadata and SHA-256 check | Met | Model registry with checksums, versions, label lists and licence (`ai/ModelRegistry.java`) |

## 7 Knowledge, prediction, IPM (§8–§10)

| Spec item | Status | GPI today |
|---|---|---|
| Regional packages | Out of scope / Gap | GPI covers one area. Signed update packages (`license/UpdatePackage.java`) could carry regional data later |
| Taxonomy: rank, names per language, source | Met | `pest_taxonomy`, `pest_names` (1,814 names), EPPO codes, sources, and `pest_synonyms` for other scientific names with their kind and source: 17 in reference data 4.6.0, taken only from names stated in GPI's own reference text, plus the user's own (DEC-68, also GPI-DOC-11 DIC-024) |
| Languages | Met | English and Simplified Chinese; scientific names in Latin |
| Risk inputs: temperature, humidity, soil, stage, history | Met | Plus sensor readings and screening counts |
| Rainfall, leaf wetness, imported forecasts, historical climate | Partial | The seeded per-organism rules still use temperature, humidity, soil moisture and light only. Rainfall and leaf wetness are entered on the prediction screen and used by three published warning rules: the Hutton criteria (potato late blight, from the sensor history), the 3-10 rule (grape downy mildew) and the revised Mills table (apple scab). Each names its source and does not change the score (DEC-65). No imported forecast or historical climate |
| Disclose missing inputs | **Met (2026-12-15)** | Every prediction lists its missing inputs by name, says that the seeded rules do not use rainfall or leaf wetness, and each published warning rule says which input it still needs |
| Outputs Low … Very high, Insufficient data | Met (other words) | Low, Moderate, High, Critical, Insufficient data |
| Unvalidated forecast not shown as confirmed | Met | "DRAFT model: monitoring guidance only" |
| IPM order, biological control | Met | Control methods by category, with biological agents |
| Jurisdiction-specific products; PHI; REI | Met | `pesticide_products` with country, registration number, PHI, REI and validity date |
| Pollinator and beneficial risk per product | Partial | Per product from the registration package (`pollinator_risk`, `pollinator_source`), shown with the product and its source; GPI never estimates it. No separate rating for other beneficials (DEC-66) |

## 8 Field management and data (§11, §12)

| Spec item | Status | GPI today |
|---|---|---|
| Farms, fields, crops, dates, boundaries | Met | Farms, fields and greenhouses; polygons in photo coordinates |
| Plots inside fields | Met | 2026-12-15: farm → field → plot (DEC-76). Farms & fields: Add plot on a field; plots listed under their field with crop, area and last screening; screening, field analysis and forecast can be made on a plot (the field picker lists "Field › Plot"); a plot's records count for its field and its farm (risk scope, sensor scope, farm-map colours and marks); the location reads "Farm / Field / Plot". The farm map draws fields; a plot has no outline of its own. `PlotsDeviceTest` (3 tests) passes on the emulator, and the screens with a plot open in English and Chinese (TS-SCREENS) |
| Observation location | Differs | Mark on the farm photo (map_x, map_y), not latitude/longitude (DEC-58) |
| Offline maps | Differs | The farm's own bird's-eye photo in 2D and 3D; GeoJSON export in photo coordinates for QGIS |
| Tables (§12.2) | Differs (names) | Same content under other names: screening_records, ai_inferences, treatments, sensor_readings, knowledge_docs, risk forecasts, the model registry and update packages. There is no users table, because GPI is single-user |
| Migrations, foreign keys, transactions, indexes, FTS | Met | Schema v13, tested by `tools/test_seed_db.py` |
| Encrypted backup; integrity check | Met | AES-GCM backup; database check in Data |

## 9 Offline, security, performance, tests (§14–§17)

| Spec item | Status | GPI today |
|---|---|---|
| All core functions offline; no prohibited dependencies | Met | Verified: the manifest has Bluetooth permissions only |
| Updates by USB or file; signature, integrity, version | Met | Signed update packages |
| Atomic update keeping the previous version | Met | The signature is verified first, then the package is applied in one database transaction, so a failure leaves the previous data unchanged |
| Local authentication, biometrics | Partial | A PIN protects settings, and an optional app lock asks for the same PIN when GPI comes back after a chosen time away (at once, 30 s, 1 min or 5 min). Five wrong tries pause entry for 30 s. No biometrics (DEC-67) |
| Audit log; user-controlled export and deletion | Met | Audit table; exports; history entries can be deleted |
| Performance targets on reference devices | Partial | Speed check in the app (DEC-69); emulator: identification computing 1.1 s, not a phone. Reference phones not yet measured (PT-01) |
| Airplane-mode test | Met | There is no network permission, so there is nothing to contact |
| Agricultural validation by experts | Differs | Expert review was removed (user decision). Caps are used instead, and no accuracy is claimed that was not measured on real photos |

## 10 Plan: gaps to close, in order of value

1. ~~Image-quality gate before analysis~~ (closed 2026-12-15).
2. ~~Missing inputs named in every prediction~~ (closed 2026-12-15).
3. ~~Severity level 0 ("No visible symptoms") on screening and field analysis~~ (closed 2026-12-15, DEC-63). Field analysis already had grade 0; the map uses the risk word, which stays Low.
4. ~~Multi-image confirmation: combine two or three photos of the same plant into one result~~ (closed 2026-12-15, DEC-64).
5. ~~Rainfall and leaf-wetness inputs, but only with published rules that use them~~ (closed 2026-12-15, DEC-65). Three rules implemented; more can be added as their sources are found.
6. ~~Herbicide-resistance records (HRAC groups) and pollinator risk per product, from documented sources only~~ (closed 2026-12-15, DEC-66). Both are carried by the data, never estimated by GPI.
7. ~~App lock with the existing PIN~~ (closed 2026-12-15, DEC-67). The lock covers the screens only; it is not encryption.
8. ~~Synonym field for organisms (shared with GPI-DOC-11 DIC-024)~~ (closed 2026-12-15, DEC-68). The seeded list is short on purpose: a name is added only where a source states it.
9. Performance measurement on three real phones. The tool is done (DEC-69, 2026-12-15); the measurement is open until it is run on three real phones (PT-01).
10. Object detector for counting and several pests in one photo. This needs licensed, box-annotated data and a licence-compatible detector (AGPL-licensed YOLO implementations do not fit a sold app). Deferred with its conditions recorded (DEC-70, 2026-12-15): no detector is added until the data, the licence and a field validation are all in place.
