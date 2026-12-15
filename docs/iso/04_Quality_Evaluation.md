# GPI-DOC-04 Product quality evaluation

| Field | Value |
|---|---|
| Document ID | GPI-DOC-04 |
| Version | 1.0 |
| Status | Released |
| Date | 2026-12-13 |
| Standard followed | ISO/IEC 25010:2023 product quality model (nine characteristics) |

## 1 Scope and method

For each quality characteristic this document gives the following:
- the relevant sub-characteristics;
- how GPI addresses them;
- a measure with a target;
- the evidence available on 2026-12-13;
- the status:
  - **Met**: evidence shows the target is reached;
  - **Partly**: the target is reached for some parts, or the evidence is incomplete;
  - **Open**: not yet evaluated.

The evidence is the automated tests and build checks in GPI-DOC-05 and inspection of the code.

## 2 Evaluation

| # | Characteristic (sub-characteristics) | How GPI addresses it | Measure and target | Evidence | Status |
|---|---|---|---|---|---|
| 1 | **Functional suitability** (completeness, correctness, appropriateness) | Requirements GPI-DOC-01. Phone/training parity. Seed merge rules | Parity: features < 1e-9, probabilities < 1e-6, localiser boxes identical. Seed merge keeps all user rows | `test_parity.py` PASS; `test_seed_db.py` ALL PASSED | Partly. No on-device functional test of every screen is recorded; see GPI-DOC-10 NC-03 |
| 2 | **Performance efficiency** (time behaviour, resource use, capacity) | Photos ≤ 1600 px (DEC-18). AI features on box grids; localiser on ≤ 640 px with about 45–50 windows. Model about 170 KB | Identification incl. localiser < 3 s on a mid-range phone (target) | In-app speed check (DEC-69). Emulator only so far (MT-34): 1.1 s computing; not a phone. Real phones: PT-01, not yet run | Open (GPI-DOC-10 NC-04) |
| 3 | **Compatibility** (co-existence, interoperability) | Standard protocols: Bluetooth SPP, Modbus RTU, CSV, PDF, JSON exchange. No other app is required (system camera only) | Exports open in common spreadsheet and PDF readers | Inspection | Met (by design) |
| 4 | **Interaction capability** (recognisability, learnability, operability, user error protection, engagement, inclusivity, self-descriptiveness) | EN/中文 interface. Step-by-step analysis display. Confidence words instead of bare numbers. Draft and quarantine badges. User guide | Chinese strings: every UI string translated except code literals | `i18n_build.py`: 23 untranslated keys, all SQL fragments or internal error texts | Partly. No usability test with farmers recorded |
| 5 | **Reliability** (faultlessness, availability, fault tolerance, recoverability) | Offline, so no server outage. CRC on Bluetooth lines; Modbus retries; watchdogs. Encrypted backup and restore with a safety copy. Integrity check | No data loss in migration; corrupted lines rejected | `test_seed_db.py`; `gpi_console.py --selftest` (CRC) | Partly. Firmware is untested on real boards (NC-05) |
| 6 | **Security** (confidentiality, integrity, non-repudiation, accountability, authenticity, resistance) | RSA-2048 licences; clock-rollback guard; AES-256-GCM backups; PBKDF2 PINs; SHA-256 model checksums; audit log; minimal permissions | Forged or modified licence or model rejected | `selftest.js` (licence); `test_selfstudy.py` (tampered model rejected) | Partly. Development keys must be replaced before production (NC-01) |
| 7 | **Maintainability** (modularity, reusability, analysability, modifiability, testability) | Packages per concern; platform-free AI core; one specification for Java and Python; decision IDs in comments | Every `DEC`/`SRS` ID in code resolves to GPI-DOC-01/02 | This document set; lint 0 errors | Partly. 106 JVM unit tests (TS-UNIT), 22 device tests (TS-DEVICE), a 100,000-entry scale test (TS-SCALE) and every screen opened in two languages and high contrast (TS-SCREENS), on the emulator only; 11 lint warnings, each accepted with its reason (NC-02) |
| 8 | **Flexibility** (adaptability, scalability, installability, replaceability) | Models can be replaced without an app update (copy folder); seed updates merge in place; minSdk 23 | Install on Android 6–9 test devices | Debug APK builds | Partly. Device matrix not tested |
| 9 | **Safety** (operational constraint, risk identification, fail safe, hazard warning, safe integration) | AI shown as preliminary (DEC-20); unvalidated models capped at "Possible" with a warning and no symptom areas (DEC-40); measurement step after detection (DEC-42); only registered products (DEC-34); risk "Insufficient data" instead of guessing; localiser boxes described as a guide | No pesticide advice outside registration data; no "certain" AI wording | Inspection of `Confidence.java`, `ControlActivity.java`, result texts | Met (by design); see the risk register GPI-DOC-07 |

## 3 AI quality (complement to ISO/IEC 25059)

| Measure | Value | Data | Limitation |
|---|---|---|---|
| LeafSymptom v1.0.0 accuracy | 97.9 % (692/707) | Synthetic validation set | Synthetic images; field accuracy unknown |
| "Likely" answers correct | 99.1 % | Same | Same |
| LeafSymptom v1.0.0 / v1.1.0, held-out synthetic whole leaves | 98.2 % / 97.5 % (600 images) | New seed, never trained on | Synthetic |
| LeafSymptom v1.0.0 / v1.1.0, held-out synthetic window crops | 83.2 % / 95.7 % (600 images) | Same | Synthetic |
| Localiser v1.0.0 (whole-leaf training) | Symptom found with the right label in 98 % of scenes; 1.18 boxes per scene with no symptom; 75 % of healthy-only scenes got a box | 40 + 20 synthetic scenes (`study.py locate --bench 40`) | Synthetic |
| Localiser v1.1.0 (window training) | Found 100 %; 0.55 boxes per scene with no symptom; 40 % of healthy-only scenes got a box. At a minimum score of 0.80: found 100 %, 0.12 false boxes per scene, 25 % of healthy-only scenes | Same scenes | Synthetic |
| **Real photos**, v1.0.0 / v1.1.0 | **41.5 % / 34.2 %**; "Likely" answers right only 40 % | 41 Wikimedia Commons photos sorted by eye (labels not independently checked) | Small set, labels not independently checked, but enough to show synthetic training does not transfer |

**Result.** The models fail the field-validation gate (DEC-40), so the app now caps their level at "Possible", halves their weight and hides symptom areas. Field validation with independently labelled photos is the main open item (GPI-DOC-10 NC-06).
