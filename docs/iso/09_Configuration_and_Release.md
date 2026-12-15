# GPI-DOC-09 Configuration management and release procedure

| Field | Value |
|---|---|
| Document ID | GPI-DOC-09 |
| Version | 1.0 |
| Status | Released |
| Date | 2026-12-13 |
| Standards followed | ISO/IEC/IEEE 12207:2017 (configuration management, release), ISO/IEC/IEEE 828:2012 |

## 1 Configuration items

| Item | Identification | Location |
|---|---|---|
| Android app | `versionName` / `versionCode` in `apk/app/build.gradle` (1.4.0 / 6) | `apk/` |
| Database schema | Schema version in `core/Db.java` (6) | `apk/` |
| Reference data | `meta.seed_label` inside `gpi_seed.db` | `apk/app/src/main/assets/db/` |
| AI feature set | `GpiLiteFeatures.VERSION` = `gpi-feat-v2` (must equal `features.VERSION` in Python) | `apk/…/ai/`, `self-study/gpi_selfstudy/features.py` |
| AI models | `<ModelId>_v<version>` folder, SHA-256 checksum in `metadata.json` | `self-study/models/`, `apk/…/assets/ai/` |
| Gateway / node firmware | Firmware version in `config.h` (1.0.0) and node register 5 | `arduino/` |
| Licence format | `GPI1` prefix, payload version 2 | `license/LicenseCodec.java`, `QR/generator/lib/license.js` |
| Licence generator | `package.json` version | `QR/generator/` |
| Documents | GPI-DOC-nn version (GPI-DOC-00) | `docs/iso/` |

**Not configuration items:**
- build outputs other than the released APK;
- `self-study/data/` (synthetic, reproducible with `python study.py synth --per-class 600 --windows 600`);
- `QR/output/`;
- private keys. These are controlled by GPI-DOC-08 §3, not by git.

## 2 Tools (pinned)

| Tool | Version |
|---|---|
| Android Gradle Plugin | 3.4.0 |
| Gradle | 5.4.1 |
| JDK for the build | Android Studio bundled JRE |
| Node.js (generator) | 12 (installed), Electron 22 |
| Python (self-study) | 3.7 or newer; Pillow; numpy optional |

## 3 Version rules

- **App:** raise `versionCode` for every distributed build; `versionName` major.minor.patch.
- **Schema:** a new version adds one migration step and never drops user tables.
- **Features:** any change to the feature arithmetic raises the feature version on both sides. Models trained on the old version are then rejected by the app.
- **Models:**
  - minor version for re-study on more data;
  - major version for new classes or a new architecture;
  - re-study proposes the next minor version automatically.

## 4 Change control

1. Describe the change and the requirement or decision it affects (GPI-DOC-01/02). New behaviour needs a requirement; a changed design needs a DEC entry.
2. Implement it, keeping code comments (`SRS`, `DEC`, `OFF`, `HRS`) consistent.
3. Run the test suite (GPI-DOC-05 §4) and record the results in the test report.
4. Update the user-facing documents and translations (`apk/tools/i18n/zh_*.tsv`, then `i18n_extract.py` and `i18n_build.py`).
5. Commit everything together. The commit message states the change, and the review where there is a reviewer.

## 5 Release checklist

| # | Check | How |
|---|---|---|
| 1 | All automated tests pass | GPI-DOC-05 §4 commands |
| 2 | Lint: 0 errors | `gradlew assembleDebug lintDebug --offline` |
| 3 | Seed database rebuilt and tested | `python apk/tools/build_seed_db.py` then `test_seed_db.py` |
| 4 | Bundled AI model meets the release gate | GPI-DOC-06 §6 |
| 5 | Chinese translations complete for new UI text | `i18n_build.py` lists only code literals as missing |
| 6 | No secrets or personal data in the commit | Check `git status`; private keys and outputs stay ignored |
| 7 | **Production licence keys in place** (not for development builds) | GPI-DOC-08 §3 |
| 8 | Release build (`DEV_UNLOCK=false`, minified) signed with the release key | `assembleRelease` |
| 9 | Manual test procedures on at least one device | GPI-DOC-05 §5 |
| 10 | Documents updated and register versions raised | GPI-DOC-00 |
| 11 | Git tag `v<versionName>` on the release commit | `git tag` |

## 6 Baselines

| Baseline | Commit | Content |
|---|---|---|
| 1.4.0 + GPI Lite | `c24bcc7` | Built-in AI, self-study, SQLite-only seed |
| 1.4.0 + numpy training | `e56959b` | Optional numpy back end |
| 1.4.0 + localiser + ISO documents | this change | Sliding-window localiser, leaf-symptom model v1.1.0, `docs/iso/` |
