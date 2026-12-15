# GPI-DOC-11 Gap analysis: BioGuard IIMS SRS v1.0 against GPI

| Item | Value |
|---|---|
| Compared document | "Software Requirements Specification — Integrated Dictionary of Pests and Diseases, BioGuard IIMS", v1.0 (proposed development specification) |
| Compared product | GPI — Global Pest Intelligence, Android app 1.4.0, QR licence generator (Electron), self-study training project |
| Date | 2026-12-14 |
| Decision | Keep the name GPI and the single Android app (user decision, 2026-12-14). Use this SRS as a source of requirements. Close the gaps that fit GPI step by step. Product names, the five-app split and the Kotlin/Compose rewrite are **not adopted** |

Status words: **Met**: GPI does this now. **Partial**: GPI does part of it; the note says what is missing. **Gap**: not in GPI. **Differs**: GPI meets the intent another way, kept on purpose. **Out of scope**: outside GPI's agreed scope (plants only, one app).

## 1 Summary

| Area | Main gaps (closed on 2026-12-14 in brackets) |
|---|---|
| Offline (OFF) | In-app help; speech recognition is offline only where the phone has the language pack (voice search added) |
| Dictionary (DIC) | Developer contact, several dictionary packages (notes, search history, text-to-speech with reading speed and reading position, text size and dark theme added; other scientific names added 2026-12-15) |
| Learner (EDU) | HTML documents, courses, exams, learning packages (PDF and video viewer with progress added) |
| Forecasting (FOR) | Day-by-day progression, production loss, scenario comparison (incidence and severity-index calculations added) |
| Recognition (VIS, AI) | In-app live preview (lighting correction added) |
| Editor (EDT) | No desktop dictionary editor; content is built from data files by scripts |
| Licences (LIC) | None (records export added; presets and history already existed) |
| Non-functional (NFR, SEC, USA) | Performance not measured on reference hardware; Android Keystore; encrypted protected content (text size and dark theme added) |
| Acceptance tests (TST) | Independent forecast validation (TST-015); tests for the features added on 2026-12-14 are listed in GPI-DOC-05 |

The plan in §11 lists the gaps in order of value. Items 1, 2, 3, 4, 6, 7 and 8 were closed on 2026-12-14. Item 5 (forecast progression with production loss) is the next highest-value gap. It needs published loss fractions before any loss figure is shown.

## 2 Offline operation (OFF)

| ID | Requirement | Status | GPI today |
|---|---|---|---|
| OFF-001 | Core functions without internet | Met | No network permission is used for core functions (GPI-DOC-01 OFF-001) |
| OFF-002 | Local databases | Met | SQLite `gpi.db` with seed merge |
| OFF-003 | Local AI inference | Met | TFLite and GPI Lite models run on the phone |
| OFF-004 | Offline AI training | Met | `self-study` trains, evaluates and bundles models without network; on the phone, Teach GPI trains a head on the user's own photos (DEC-52) |
| OFF-005 | Offline licences | Met | RSA-signed QR licences, verified offline |
| OFF-006 | Offline updates | Met | Signed update packages (`license/UpdatePackage.java`) |
| OFF-007 | Local help | Met | 2026-12-15: More → Help · user guide opens the full user guide (47 pages) in the app's own PDF viewer, without internet (`assets/help`, DEC-75). The guide is in English; the screens themselves are also in Chinese |
| OFF-008 | Offline speech recognition | Partial (2026-12-14) | Uses the phone's recogniser with offline preferred; offline only where its language pack is installed (not bundled) |
| OFF-009 | Local backup and restore | Met | Encrypted backup and restore (AES-GCM, `core/Crypto.java`) |
| OFF-010 | Local build dependencies | Met | Offline Gradle build; pinned desktop dependencies |
| OFF-011 | No mandatory telemetry or online authentication | Met | None exists |

## 3 Integrated Dictionary (DIC)

| ID | Requirement | Status | GPI today |
|---|---|---|---|
| DIC-001 | Left navigation drawer | Differs | Bottom navigation (Home, Pests, Crops, Sensors, More), as in the user's screen designs |
| DIC-002 | Machine number | Met | Licence screen shows the machine ID |
| DIC-003 | Project information and version | Met | About screen |
| DIC-004 | Installed dictionaries and entry counts | Met | GPI has one reference data set plus installed update packages, not separate dictionaries. Data & backup lists each part with its number of entries (organisms, crops, varieties, other scientific names, library documents, registered products, resistance cases) and, for each kind of package installed, the newest one with its number of items (2026-12-15) |
| DIC-005 | Update dates | Met | Reference data version with its date; for each kind of installed package its creation date and the day it was installed (Data & backup, 2026-12-15) |
| DIC-006 | Developer contact | Gap | About shows version, sources and scientific responsibility, but no contact details |
| DIC-007 | Licence status | Met | Licence screen and home |
| DIC-008 | Offline help | Met | See OFF-007 |
| DIC-009 | Search history | Met (2026-12-14) | `search_history`; recent searches as chips under the search box |
| DIC-010 | Notes and saved entries | Met (2026-12-14) | Favourites and notes (`user_notes`, keyed by the entry code) |
| DIC-011 | Settings | Met | Settings screen |
| DIC-012 | Right dictionary-management drawer | Gap | One reference database, no dictionary list |
| DIC-013 | Import independent dictionary packages | Partial | Signed update packages replace or extend the one database; no separate dictionaries |
| DIC-014 | Enable or disable dictionaries | Gap | — |
| DIC-015 | Dictionary priority | Gap | — |
| DIC-016 | Dictionary name, icon, version, category | Gap | — |
| DIC-017 | Validate imported data | Met | Signature, type and sequence check on update packages (no replay); seed merge tests (TS-SEED) |
| DIC-018 | Keep notes during updates | Met for favourites | User data is kept on merge (TS-SEED); notes do not exist yet |
| DIC-019 | Restrict protected content | Met | Detail texts locked without a licence for a host variety |
| DIC-020 | Several dictionaries at once | Gap | — |
| DIC-021 | Search names | Met | FTS4 index |
| DIC-022 | Search symptoms | Met | Symptoms are indexed |
| DIC-023 | Search scientific names | Met | |
| DIC-024 | Common names and synonyms | Met | English and Chinese common names are searched. Other scientific names (former names, synonyms, anamorph and teleomorph names, names used in the literature) are held in `pest_synonyms` with their kind and source, shown on the organism page and found by search; the user can add their own with a source (DEC-68) |
| DIC-025 | Search across dictionaries | Partial | Across pests, diseases and weeds in one database |
| DIC-026 | Filter by category | Met | Category grid and tabs |
| DIC-027 | Partial words | Met | Prefix search (`word*`) |
| DIC-028 | Suggestions | Met | Results update while typing, and from two letters on, names that start with the text (scientific, English and Chinese common names, other scientific names; shortest first) are offered under the search box; recent searches when the box is empty (2026-12-15, `SuggestionsDeviceTest`) |
| DIC-029 | Sort by priority and relevance | Partial | Relevance and name order; no dictionary priority |
| DIC-030 | Record search history | Met (2026-12-14) | A search is recorded when an entry is opened from its results; last 50 kept; can be cleared |
| DIC-031 | Offline voice search | Partial (2026-12-14) | 🎤 on the search screen (English or Chinese); same condition as OFF-008 |
| DIC-032 | Search selected or shared text | Partial | 2026-12-15: text selected in another app ("Search in GPI" in its text menu) or shared to GPI as plain text opens the encyclopedia search with its first line, at most 100 characters (`SplashActivity`, DEC-74). Builds and lint pass; the device test (`SharedTextDeviceTest`) is written but not yet run, because the emulator was blocked (GPI-DOC-05 §4.3) |
| DIC-033 | Bookmarks | Met | Favourites (star) |
| DIC-034 | Notes: create, edit, delete | Met (2026-12-14) | 📝 on the entry page; an empty note deletes it |
| DIC-035 | Open entries from notes | Met (2026-12-14) | More → Notes & history |
| DIC-036 | Offline text-to-speech | Met (2026-12-14) | 🔊 on the entry page uses the phone's text-to-speech engine; offline when the English voice is installed |
| DIC-037 | Reading speed | Met | Settings → Reading speed: slow, normal, fast, very fast (0.75–1.5 × the voice's speed) for Read aloud |
| DIC-038 | Font size and family | Partial | Text size (Small to Extra large, on top of the phone's font size); no font-family choice |
| DIC-039 | Light and dark themes | Met (2026-12-14) | Settings → Theme; GPI's own setting, independent of the phone's dark mode |
| DIC-040 | Keep reading position and preferences | Met | Preferences are kept. Read aloud resumes at the part where it was stopped, per entry; a changed text or one read to the end starts from the beginning. PDFs in Learning reopen at the last page |
| Entry schema | Names to revision metadata | Partial | Names, taxonomy, identification, life cycle, hosts and variety reactions, symptoms, distribution, environment, damage, monitoring, control (cultural, mechanical, biological, chemical), photos and sources. Missing: differential diagnosis as its own field, author/reviewer/revision per entry |

## 4 Pest and Disease Learner (EDU, field observations, FOR)

| ID | Requirement | Status | GPI today |
|---|---|---|---|
| EDU-001 | Educational materials | Partial | Knowledge Center: indexed local documents and the encyclopedia |
| EDU-002 | Local videos | Met (2026-12-14) | MP4, 3GP, WebM, MKV in GPI/Learning, played with Android's player; resumes where left |
| EDU-003 | PDF, HTML and text documents | Partial | Text documents in the Knowledge Center; PDF viewer (Android PdfRenderer, 2026-12-14); no HTML viewer |
| EDU-004 | Images and diagrams | Met | Reference photos in entries |
| EDU-005 | Content by category | Met | |
| EDU-006 | Search learning content | Met | `knowledge_fts` |
| EDU-007 | Learning progress | Met (2026-12-14) | Furthest page or position per file; completed at the last page or 95% of a video; audit entries |
| EDU-008 | Examinations (extension) | Gap | — |
| EDU-009 | Local scores (extension) | Gap | — |
| EDU-010 | Import learning packages | Partial | Single PDF or video files by import or USB copy; no package format |
| Field observations | Location, host, stage, date, counts, sampling unit, affected/examined, severity, weather, treatments, photos, notes, expected production | Partial | Screening and Measure record host, variety, stage, date, counts, damage %, severity level 1–5, weather from sensors or by hand, treatments, photos and notes. Missing: sampling unit, examined vs affected counts per specimen, severity grades per specimen, expected production |
| FOR-001 | Current damage observations | Met | Measurements feed the forecast |
| FOR-002 | Environmental conditions | Met | Sensors or manual input |
| FOR-003 | Species-specific validated models | Partial | Rule-based models per organism, marked DRAFT until validated |
| FOR-004/005/006 | Daily, weekly, monthly progression | Partial | One risk level for a chosen period with a trend; no day-by-day curve |
| FOR-007 | Production losses | Gap | — |
| FOR-008 | Risk levels | Met | Low to Critical |
| FOR-009 | Forecast charts | Met | Trend and history charts |
| FOR-010 | Compare management scenarios | Gap | — |
| FOR-011 | Control recommendations | Met | Control screen, filtered by local registration where recorded |
| FOR-012 | Model version and inputs | Met | `prediction_records.inputs_json` |
| FOR-013 | Uncertainty | Met | Confidence level shown |
| FOR-014 | Insufficient or out-of-domain data | Met | "Insufficient data" result instead of a guess |
| FOR-015 | Local reports | Met | PDF reports |
| Calculations | Incidence %, severity index %, loss = potential × validated fraction | Partial | Incidence and McKinney severity index from graded counts (Measure → Incidence & severity, 2026-12-14), with checks for nothing examined, negative counts and fewer than 10 specimens; the index feeds the forecast. No loss estimate |
| Safety | Expert review of recommendations | Differs | The in-app expert-review workflow was removed by user decision (DEC on 2026-12-13). Content review belongs to the data source; recommendations follow local registrations |

## 5 Photo Recognizer (VIS, AI)

| ID | Requirement | Status | GPI today |
|---|---|---|---|
| VIS-001 | Live camera preview | Partial | System camera app is used; no in-app preview |
| VIS-002 | Capture | Met | |
| VIS-003 | Import photos | Met | Gallery |
| VIS-004 | Autofocus | Met | By the system camera |
| VIS-005 | Sun-icon lighting adjustment | Met (2026-12-14) | ☀ Light in the photo editor (`ImageTools.autoLight`) |
| VIS-006 | Exposure and gamma correction | Met (2026-12-14) | Gamma moves the median brightness towards mid-grey (0.5–2), then a 2–98% contrast stretch |
| VIS-007 | White balance | Met (2026-12-14) | Grey-world, each channel gain limited to 0.7–1.4 |
| VIS-008 | Calibration success notice | Met (2026-12-14) | Notice after correction |
| VIS-009 | Warning without calibration | Partial | Dark and over-exposed photos are flagged and the warning points to ☀ Light; correction is optional because the models were trained on uncorrected photos |
| VIS-010 | Capture without calibration allowed | Met | Correction is never required |
| VIS-011 | Blur and exposure detection | Met | Image quality score with warnings (sharpness, brightness, contrast, size) |
| VIS-012 | Product information and help | Partial | Explanations on the Identify screen |
| AI-001 | Offline classification | Met | |
| AI-002 | Insect pests | Partial | Organism ranking from evidence; the species classifier is not yet trained on real photos |
| AI-003 | Plant diseases | Met | Leaf symptom CNN; disease ranking |
| AI-004 | Several candidates | Met | Ranked list |
| AI-005 | Confidence scores | Met | Percent and a confidence word |
| AI-006 | Reject uncertain or unsupported images | Met | `not_a_leaf` class, "Unclear", quality warnings, symptom-only cap (DEC-48) |
| AI-007 | Match to dictionary entries | Met | |
| AI-008 | Symptoms and authorised control | Met | Control steps locked without a licence |
| AI-009 | Recognition history | Met | Detection history |
| AI-010 | Import models offline | Met | Model files by USB or SD card |
| AI-011 | Quantised models | Met | float16 TFLite |
| AI-012 | Object detection (extension) | Partial | Symptom areas by sliding windows, shown only for validated models |
| AI-013 | Segmentation (extension) | Gap | — |
| AI-014 | Severity only with a validated model | Met | Severity is measured by hand; no AI severity |
| AI-015 | Model version recorded | Met | |
| Crop recognition | (not in this SRS) | GPI extra | CropClassifier (DEC-48) |

## 6 Dictionary Editor (EDT)

GPI has no desktop dictionary editor. Reference data is kept as data files (`apk/data`) and built by scripts (`build_seed_db.py`, `fetch_images.py`). Signed update packages carry changes to phones.

| ID | Status | Note |
|---|---|---|
| EDT-001 to EDT-014 | Gap | No editor user interface |
| EDT-015 CSV and JSON import | Partial | Build scripts read JSON and CSV |
| EDT-016 Export packages | Partial | Update packages are built by script |
| EDT-017 Encrypt protected content | Gap | Protected texts are locked in the app, not encrypted in the package |
| EDT-018 Sign packages | Met | |
| EDT-019 Revision history | Partial | Git history of the data files |
| EDT-020 Backup | Gap | (Git only) |
| EDT-021 AI datasets (extension) | Differs | Done in `self-study` (contact sheets, curation, credits) |
| EDT-022 Forecast models (extension) | Gap | — |
| EDT-023 Author and reviewer approval | Gap | — |

## 7 Licence Manager (LIC)

| ID | Status | GPI today |
|---|---|---|
| LIC-001 Machine numbers | Met | |
| LIC-002 Register devices | Met | Activation request and device limit |
| LIC-003 Dictionary-specific licences | Differs | Licences are per crop variety and module, as the product is sold that way |
| LIC-004/005 Six-month and one-year | Met | Term presets: 30 days, 6 months, 1, 2 and 3 years, or a custom date (corrected 2026-12-14: the presets already existed) |
| LIC-006 Activation serial | Met | |
| LIC-007 QR codes | Met | |
| LIC-008 Manual activation | Met | Text code |
| LIC-009 QR activation | Met | |
| LIC-010 Offline verification | Met | |
| LIC-011 Expiry detection | Met | Including clock-rollback detection |
| LIC-012 Unlicensed: search results only | Met | Names stay visible; details locked |
| LIC-013 Licensed: full entries | Met | |
| LIC-014 Issuance history | Met | Issued tab with search, from `issued_licenses.csv` (corrected 2026-12-14) |
| LIC-015 Renewal | Met | A new licence replaces the old one |
| LIC-016 Protect signing keys | Met | Private keys stay on the generator workstation |
| LIC-017 Export records and backups | Met (2026-12-14, generator source; needs repackaging) | Export records… copies the issue logs and issued licence and package files to a dated folder; key files are never copied |
| Mechanism | Differs | RSA (SHA256withRSA) instead of Ed25519; same offline security model |

## 8 Database and packages

| Topic | Status | Note |
|---|---|---|
| Nine separate databases | Differs | One `gpi.db` with the same entities; simpler migrations and backups for a single app |
| Core entities | Met | Pests, hosts, symptoms, varieties, reactions, control, media, sources, observations, forecasts, recognition history, licences, audit log |
| Translations, bookmarks, notes, search history | Covered | Chinese translation, favourites, the user's own notes (`user_notes`) and search history (`search_history`), shown under Notes & history (row corrected 2026-12-15: notes and search history already existed) |
| FTS5 | Partial | FTS4 (available on all supported Android versions) |
| Package formats `.bgdict` etc. | Differs | Signed update packages and model folders |
| Unsafe archive paths rejected | Not applicable | Update packages are single signed text files (`GPIPKG1:` + Base64), not archives |

## 9 Interfaces and technology

| Topic | Status | Note |
|---|---|---|
| Camera, storage, USB | Met | |
| Microphone | Covered | Voice search uses the phone's own speech recognizer (`RecognizerIntent`, offline preferred); GPI itself asks for no microphone permission (row corrected 2026-12-15) |
| Bluetooth, Arduino, RS485 sensors | Met | Gateway and nodes |
| GNSS | Met (optional) | |
| GIS | Met | Farm map on a bird's-eye photo with field polygons and thematic layers; GeoJSON export (DEC-49) |
| Kotlin/Compose, Room, CameraX | Differs | Java and Android views; no rewrite |
| PyTorch, ONNX | Differs | TensorFlow/Keras with TFLite |

## 10 Non-functional, security, usability

| ID | Status | Note |
|---|---|---|
| NFR-001 to NFR-005 | Partial | Not yet measured on agreed reference hardware |
| NFR-006 100,000 entries | Met (emulator) | `ScaleDeviceTest`, 2026-12-15, 100,000 made-up entries next to the 400 real ones: one exact name 32–41 ms, a word in every entry 0.38–0.48 s, the whole list 0.28–0.35 s, name suggestions 68 ms. The test found that broad searches took 4.7–6.3 s on the screen's main thread: the list now shows the first 500 and counts the rest (DEC-75). Not yet measured on phones (NFR-001 to NFR-005) |
| NFR-007 Integrity | Met | Foreign keys, transactions |
| NFR-008/009 Offline | Met | |
| NFR-010 Recover from failed updates | Met | Update packages and seed merges are applied in one transaction |
| SEC-001 Encrypt protected content | Gap | |
| SEC-002/003 Sign and verify | Met | |
| SEC-004 Private keys | Met | |
| SEC-005 Android Keystore | Gap | |
| SEC-006 Restrict DB changes | Met | |
| SEC-007 Validate imports | Met | |
| SEC-008 Parameterised SQL | Met | |
| SEC-009 Audit log | Met | |
| SEC-010 Permissions | Met | Camera on use; microphone not needed yet |
| SEC-011 No external transmission | Met | |
| SEC-012 Encrypted backups | Met | |
| USA-001 Consistent modern interface | Met | Redesign of 2026-12-14 |
| USA-002 Dark theme | Met (2026-12-14) | Settings → Theme |
| USA-003 Text size | Met (2026-12-14) | Settings → Text size |
| USA-004 Multilingual | Met | English and Simplified Chinese |
| USA-005 Contrast | Covered | Measured 2026-12-15 (`ContrastTest`, WCAG 2.1 contrast ratio): every text colour on its background in the light and the dark theme reaches at least 4.5:1. Four colours were changed to get there: light-theme orange, pest and weed text, and the dark-theme green; white text now sits on its own fill colour (DEC-74) |
| USA-006 Outdoor use | Met | Large targets; Settings → Theme → High contrast · for bright daylight: black text on white, every text colour at least 7:1 (WCAG 2.1 SC 1.4.6, `ContrastTest`); all screens opened in it on the emulator (2026-12-15) |
| USA-007 Clear warnings | Met | |
| USA-008 Offline help | Met | See OFF-007 |
| USA-009 Few steps | Met | |
| USA-010 Portrait and landscape | Partial | 2026-12-15: the portrait lock was removed; every screen turns with the phone and handles the turn itself (`configChanges`), so nothing typed is lost. Not checked in landscape: the LDPlayer emulator keeps its display in portrait whatever is asked (system rotation, `wm user-rotation`, a 1920 × 1080 resolution, or the screen itself asking for landscape); an earlier note here that 16 of 36 screens were checked in landscape was wrong, as those runs were in portrait (GPI-DOC-05 §4.3). Needs a phone or another emulator |

## 11 Plan: gaps to close in GPI

In order of value to users and effort.

| # | Gap | Requirements | Effort |
|---|---|---|---|
| 1 ✔ | Incidence and severity-index calculations in Measure and Screening (examined/affected specimens, severity grades 0–n, zero-denominator checks) | Field observations, calculations, FOR-001 | Small |
| 2 ✔ | Notes on entries, a notes list, search history with suggestions | DIC-009/010/030/034/035, TST-017 | Small |
| 3 ✔ | Reading comfort: text size, offline text-to-speech, dark theme, reading speed, reading position | DIC-036–040, USA-002/003 | Medium |
| 4 ✔ | Lighting calibration on the Identify editor: sun-icon auto adjust, exposure, gamma, white balance; notice and warning | VIS-005–009, TST-013 | Medium |
| 5 | Forecast progression: day-by-day 7- and 30-day curves from the rule model, expected production and production loss with a stated loss fraction and its source; scenario comparison (no control vs control) | FOR-004–007/010 | Medium; loss fractions need sources, otherwise "unsupported" |
| 6 ✔ | Offline voice search where an offline recogniser is installed | DIC-031, OFF-008 | Small |
| 7 ✔ | Learning: PDF and video viewer for local files, progress | EDU-002/003/007/010 | Medium |
| 8 ✔ | Licence generator: export of records (presets and history already existed) | LIC-004/005/014/017 | Small (desktop) |
| 9 | Several dictionary packages with enable, disable and priority | DIC-012–016/020 | Large |
| 10 | Desktop dictionary editor | EDT | Large; separate project |

Not adopted: the BioGuard names, five separate apps, the Kotlin/Compose rewrite, livestock and poultry content (GPI is plant protection only; animal models would need separate validation).
