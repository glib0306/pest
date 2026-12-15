# GPI-DOC-07 Risk register

| Field | Value |
|---|---|
| Document ID | GPI-DOC-07 |
| Version | 1.0 |
| Status | Released |
| Date | 2026-12-13 |
| Standard followed | ISO 31000:2018 |
| Owner | Project lead |

## 1 Context and criteria

**Scope.** Risks to users (crop loss, wrong treatment), to data (loss, disclosure), to the licensing model, and to the project (delivery, quality). AI-specific risks are analysed in GPI-DOC-06 §7 and summarised here.

**Likelihood scale:**
1. rare
2. unlikely
3. possible
4. likely
5. almost certain

**Consequence scale:**
1. negligible
2. minor
3. moderate
4. major
5. severe

**Risk level** = likelihood × consequence:
- 1–4 Low: accept and monitor.
- 5–9 Medium: treat when practical.
- 10–16 High: treat before release.
- 20–25 Extreme: do not release.

**Review:** at every release, and when a nonconformity (GPI-DOC-10) is raised.

## 2 Register

| ID | Risk | L | C | Level | Treatment (controls) | Residual L×C | Status |
|---|---|---|---|---|---|---|---|
| R-01 | User applies a wrong or unregistered pesticide based on app advice | 2 | 5 | 10 High | Products only from national registration data (DEC-34); registration warning text; AI preliminary (DEC-20); measure before control (DEC-42) | 1×5 = 5 | Treated |
| R-02 | AI misidentification leads to wrong action (AIR-01, AIR-05). Measured: 41.5 % right on 41 real photos | 4 | 4 | 16 High | Field-validation gate (DEC-40): "Likely" impossible, half weight, no symptom areas, warning; confidence words; weighted evidence fusion; measurement before prediction (DEC-42); field-data re-study. Expert review removed (DEC-41) | 3×4 = 12 | Open until field validation (NC-06) |
| R-03 | Private licence key disclosed | 2 | 5 | 10 High | Key gitignored, never in APK; generator refuses mismatched keys; key 2 for rotation (DEC-31) | 2×5 = 10 | **Open: development keys in use (NC-01)** |
| R-04 | User data lost (phone lost or broken) | 3 | 4 | 12 High | Encrypted backup to file; CSV export; restore with safety copy | 2×4 = 8 | Treated (depends on user making backups) |
| R-05 | Backup file disclosed | 2 | 3 | 6 Medium | AES-256-GCM, PBKDF2; password at least 6 characters | 1×3 = 3 | Treated |
| R-06 | Licence extended by changing the device clock | 3 | 2 | 6 Medium | Clock-rollback guard (DEC-27) | 1×2 = 2 | Treated |
| R-07 | Reference-data update overwrites reviewed or user data | 2 | 4 | 8 Medium | Merge by natural key; reviewed records kept; user tables untouched; automated test | 1×4 = 4 | Treated (`test_seed_db.py`) |
| R-08 | Sensor gives wrong values (fault, uncalibrated) and risk is mis-estimated | 3 | 3 | 9 Medium | Status bits; calibration in app; stale-reading rule (> 6 h not current); "Insufficient data" level | 2×3 = 6 | Partly: firmware untested on boards (NC-05) |
| R-09 | Bluetooth data corrupted | 3 | 2 | 6 Medium | CRC-16 per line; Modbus CRC and retries | 1×2 = 2 | Treated |
| R-10 | Personal or location data collected without need | 1 | 4 | 4 Low | No GPS or location permission (DEC-58); optional marks on the farm photo only; stay on the device; no network | 1×4 = 4 | Treated |
| R-11 | Phone and training project drift apart, so the phone gives different results | 2 | 4 | 8 Medium | One spec (FEATURES.md); parity test on features, probabilities and localiser | 1×4 = 4 | Treated |
| R-12 | Regressions in the Android app go unnoticed | 3 | 3 | 9 Medium | Lint; 106 JVM unit tests (TS-UNIT); 22 device tests (TS-DEVICE); scale test (TS-SCALE); every screen opened in English and Chinese (TS-SCREENS); manual test procedures (GPI-DOC-05 §5) | 3×3 = 9 | Open: device tests run on the emulator only; buttons, camera and Bluetooth not driven by tests (NC-02) |
| R-13 | Draft (unreviewed) reference records trusted as fact | 3 | 3 | 9 Medium | "Draft record" badge; data review notes; specialists review before release | 2×3 = 6 | Treated |
| R-14 | Use of a licence-restricted component (for example AGPL object detector) | 2 | 3 | 6 Medium | Own localiser (DEC-36); dependencies reviewed at release (GPI-DOC-09) | 1×3 = 3 | Treated |
| R-15 | A wrong crop filled in from a photo (DEC-54) narrows the candidates to the wrong organisms | 4 | 3 | 12 High | Source shown ("AI nn % from photo"); "please check" below "Likely"; user's chosen crop always wins; one tap changes it | 3×3 = 9 | Accepted by the user (DEC-54); open: field photos to re-train the crop model |

## 3 Risk owners

The project lead owns R-01, R-02, R-03 and R-12. The developer owns R-07, R-09, R-11 and R-14. The plant protection specialist owns R-13. The hardware engineer owns R-08.
