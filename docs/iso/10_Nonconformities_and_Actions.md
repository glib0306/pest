# GPI-DOC-10 Nonconformities and corrective actions

| Field | Value |
|---|---|
| Document ID | GPI-DOC-10 |
| Version | 1.0 |
| Status | Released |
| Date | 2026-12-13 |
| Standard followed | ISO 9001:2015, clause 10.2 (nonconformity and corrective action) and 10.3 (continual improvement) |

## 1 Procedure

1. **Record.** A nonconformity is any gap between what a requirement, decision or standard asks and what the product does or proves. It gets an ID `NC-nn`, a description, evidence and a date.
2. **React.** Contain the effect: a warning, a workaround, or holding the release.
3. **Cause.** Find the cause and decide on a corrective action, with an owner.
4. **Close.** Close the nonconformity only with evidence that the action worked (a test, an inspection or a measurement). Closed items stay in the table.

## 2 Register

| ID | Raised | Nonconformity | Evidence | Containment | Corrective action | Owner | Status |
|---|---|---|---|---|---|---|---|
| NC-01 | 2026-12-13 | The app and generator use **development** licence keys (DEC-31) | `LicenseCodec.java` comment "Development keys: replace before production" | Release checklist item 7 blocks production releases | Generate production keys offline and follow GPI-DOC-08 §3 | Licence administrator | Open |
| NC-02 | 2026-12-13 | No Android unit or instrumented tests; 46 lint warnings (0 errors). Update 2026-12-15: 49 JVM unit tests added (GPI-DOC-05 TS-UNIT, all pass), covering the classes named below except `DetectEngine.rank` and `RiskEngine.evaluate`, which read the database; still no instrumented tests; lint 57 warnings (0 errors). Update 2026-12-15 (second set): 96 JVM unit tests, all pass; they also cover update packages, backup encryption and PINs, sensor conversions, GPI Lite features, network, localiser and head trainer, and the Chinese text file, and found a fault (resistance packages refused), fixed, and an entry with an empty key in the Chinese text file (removed; the app had ignored it). Update 2026-12-15 (device tests): 22 instrumented tests on the database, update packages, backups, plots, shared text and search suggestions, a 100,000-entry scale test and a screen test in English, Chinese and high contrast (GPI-DOC-05 TS-DEVICE, TS-SCALE, TS-SCREENS, DEC-72), all pass on the emulator; 106 JVM tests; lint 11 warnings, each accepted with its reason. Not yet run on a phone (NC-04), and no test drives the screens' buttons, camera or Bluetooth, so NC-02 stays open | `apk/app/src/test` and `src/androidTest` missing; lint report | Platform-free logic is tested indirectly through the parity and seed tests | Add JVM unit tests for `DetectEngine`, `RiskEngine`, `Assessment`, `Confidence`, `LicenseCodec`, `Crc16`; triage lint warnings | Developer | Open |
| NC-03 | 2026-12-13 | No recorded on-device functional test of all screens. Update 2026-12-15: every screen (35) opened automatically in English and Chinese on the emulator (GPI-DOC-05 TS-SCREENS), with the Chinese texts reviewed; this checks that screens open, not what their buttons do. Long runs on the emulator hung several times; the main thread's stack shows the emulator's graphics driver (`HardwareRenderer.nDestroy`), not GPI code (GPI-DOC-05 §4.3). Screens with plots and Help pass in English and Chinese; landscape not checked: the emulator keeps its display in portrait whatever is asked (GPI-DOC-05 §4.3) | No test record | Manual test procedures defined (GPI-DOC-05 §5) | Run MT-01 to MT-10 on a device before each release and record the results; run TS-SCREENS on the phones of PT-01 | Developer | Open |
| NC-04 | 2026-12-13 | Performance target (identification < 3 s) not measured on a phone | Emulator figures only (GPI-DOC-05 MT-34) | In-app speed check added 2026-12-15 (DEC-69) | Run PT-01: the speed check on a low-end, a mid-range and a high-end phone, and file the results | Developer | Open |
| NC-05 | 2026-12-13 | Firmware never run on real boards; Altium has schematics only (no PCB layout); Proteus project not yet drawn (kit only) | `pcb/`, `proteus/README.md` | Sensors are optional; the app works without them | Build a gateway and two nodes; run the `proteus/README.md` test procedure on hardware; lay out the PCB | Hardware engineer | Open |
| NC-06 | 2026-12-13 | AI models trained and validated on synthetic images only. Measured on 41 real photos: 41.5 % (v1.0.0), 34.2 % (v1.1.0) | GPI-DOC-06 §4.1; `metadata.json` "validation" | Field-validation gate (DEC-40, NC-11) | Collect field photos (`import-gpi`), check labels, re-study, publish field metrics. Progress 2026-12-13: real-photo pipeline built (`fetch_real_photos.py`, `contact_sheet.py`, `curate.py`, `study.py split`); on 430 checked PlantDoc test photos accuracy rose from 37.4 % to 74.2 %, a ceiling set by the hand-crafted features, and the gain did not transfer to an independent source (33.3 % on 27 photos; GPI-DOC-06 §4.2) | Plant protection specialist, developer | Open |
| NC-07 | 2026-12-13 | Models screen told users that a model needs `model.tflite` (no longer true) | `ModelsActivity.java` | — | Text changed to `model.gpim`, Chinese updated | Developer | **Closed 2026-12-13** (inspection) |
| NC-08 | 2026-12-13 | Localiser v1.0.0 raised false regions on 75 % of healthy-only synthetic scenes, and confident wrong boxes on real photos | GPI-DOC-04 §3 | Symptom areas hidden for unvalidated models (DEC-40) | Window-crop training (v1.1.0: 40 % on synthetic scenes); show areas again only for a field-validated model | Developer | Contained; open until a field-validated model exists |
| NC-09 | 2026-12-13 | Signed licence packages (`.gpipkg`) are announced in Data management as "scheduled for Phase 22" but not implemented | `DataActivity.java` | — | Card removed: licences come by QR, AI models by Scan & verify, reference data with app updates; DEC-32 stays a future design. The Audit history card is kept (A.8.15) and folded behind a button | Developer | **Closed 2026-12-13** (inspection) |
| NC-10 | 2026-12-13 | Code cites SRS sections and decisions, but no SRS or decision log existed in the repository | Code comments | — | GPI-DOC-01 and GPI-DOC-02 written with the cited numbering | Developer | **Closed 2026-12-13** (inspection) |
| NC-11 | 2026-12-13 | The app showed "Likely" for a model whose "Likely" answers were right only 40 % of the time on real photos | `study.py validate` | — | Field-validation gate: unvalidated models capped at "Possible", half weight, warning, no symptom areas (DEC-40, SRS-4.11-03) | Developer | **Closed 2026-12-13** (TS-SS, TS-PAR) |
| NC-12 | 2026-12-13 | Expert review removed (DEC-41): no second person checks an identification, and training labels come from users' choices | DEC-41; `IdentifyResultActivity.java` | Field-validation gate (DEC-40); measurement step (DEC-42); label check before `import-gpi` training | Validate each model on an independently labelled real-photo set before lifting the gate | Project lead | Open (accepted risk, R-02) |

## 3 Improvement opportunities (not nonconformities)

- Raise the PBKDF2 iteration count for backups with a new backup format version (GPI-DOC-08).
- Add a static analysis tool to the build.
- Usability test with farmers in both languages.
