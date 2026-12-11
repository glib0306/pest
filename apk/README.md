# GPI Android app

Ready-built APK: `release/GPI-1.4.0-debug.apk` (Northeast Asia edition). This is a debug build with DEV_UNLOCK on, so every variety and module is unlocked and a banner is shown.

Structure: three parts (Pests, Diseases, Weeds) → host category (field crops, vegetables, fruits, trees, flowers, sericulture) → crop → variety. Each variety is unlocked by a QR licence. Workflow: Search → Detect (photo/AI + host + symptoms + sensors) → Predict (rules + screening counts + variety reaction) → Control (IPM plan adjusted to variety, risk and conditions).

Database v5 upgrades v1–v4 in place. The app is database-driven: all screens read from one SQLite database on the phone (`gpi.db`).

## Reference database

The reference data (crops, varieties, pests, diseases, weeds, names, hosts, symptoms, life stages, control methods, risk rules, library, sources, variety reactions) ships as an SQLite file: `app/src/main/assets/db/gpi_seed.db`.

| File | Role |
|---|---|
| `data/seed/*.json` | Curated source data (edit these) |
| `tools/build_seed_db.py` | Builds `gpi_seed.db` and `gpi_seed.version` from the JSON |
| `app/src/main/assets/db/seed_merge.sql` | Merge run by the app (`core/Seed.java`) |
| `tools/test_seed_db.py` | Desktop test: new install, repeated merge, update with user data |

When the bundled version (`gpi_seed.version`) differs from the one stored in the phone database, the app attaches `gpi_seed.db` and runs `seed_merge.sql` in one transaction. This happens on first start, after an app update and after restoring an older backup.

- Records are matched by natural key (crop code, pest code, variety catalog ID).
- Seeded records are `draft` and are refreshed. Reviewed records keep their text; only presence, quarantine status, Chinese names and new hosts are added.
- Seed records that were removed are deleted unless user records (screenings, counts, predictions…) refer to them. User data is never changed.

To change reference data:

    python tools/build_seed_db.py --version 4.3.0 --date YYYY-MM-DD
    python tools/test_seed_db.py
    python ../QR/tools/make_catalog.py      (licence generator catalogue, if varieties changed)

The `.db` file can also be opened read-only in any SQLite browser to inspect the data.

v1.4.0:
- Interface language: English or Simplified Chinese. Switch it in Settings → Region → Language, or with the EN/中文 button on Home.
  - Texts come from `app/src/main/assets/i18n/zh.tsv`, built by `tools/i18n_extract.py` and `tools/i18n_build.py` from the translation sources in `tools/i18n/`.
  - Pest, disease and weed reference texts stay in English; Chinese names are shown.
- Machine-bound QR licences (payload version 2):
  - The licence carries the phone's Machine ID, shown under QR License → Device. It is activated on import and rejected on any other phone.
  - Import it from a `.bmp` QR file (Open QR license file, or tap the `.bmp` in a file manager), the camera, the gallery or pasted text.
  - Licences are issued with the GPI License Generator in `../QR`.
- Reference data ships as an SQLite database (`assets/db/gpi_seed.db`, seed 4.2.0) instead of JSON, merged with SQL on first start. See [Reference database](#reference-database).
- The licence screens no longer show a jurisdiction: GPI covers Northeast Asia as one region.
v1.3.1 (Northeast Asia edition, seed 4.1.0): one region (China, Korea, Japan, Taiwan, Mongolia, DPR Korea, Russian Far East).
- Data: 400 organisms (161 pests, 140 diseases, 99 weeds) present in the region, with Chinese names; 31 absent organisms kept as tagged quarantine threats; 69 hosts and 463 varieties with fixed catalog IDs.
- Filter: present in Northeast Asia / quarantine threats; search in English or Chinese (中文).
- Expert verification: AI and field-evidence diagnoses are preliminary; uncertain results are referred to an expert queue with a verdict record and an offline PDF + photo case export.
- Field analysis: leaf damage %, sticky-trap insect counting and weed cover (on-device colour analysis with overlay and sensitivity).
- Treatment management (plan → applied → evaluated, efficacy, PHI); GeoJSON export of the farm map.
- New design system (gradient app bar, floating navigation, redesigned dashboard). The interface language is English.
- Content limits are listed in `docs/DATA_REVIEW_NOTES.md`.

## Build (offline)

    set JAVA_HOME=C:\Program Files\Android\Android Studio\jre
    gradlew.bat assembleDebug --offline

- Toolchain: Gradle 5.4.1, AGP 3.4.0, compile/target SDK 28, min SDK 23.
- Use JDK 11 (Android Studio's bundled JRE) or JDK 8u40+. JDK 8u20 fails with a bytecode "VerifyError" inside AGP.
- Output: `app/build/outputs/apk/debug/app-debug.apk`.
- Release build: `gradlew.bat assembleRelease --offline`. This needs a signing config, and it sets DEV_UNLOCK=false, so licensing is enforced.

## Dev licence keys
The public keys in `license/LicenseCodec.java` are development keys whose private halves are in `../QR/dev-keys/`. Replace both before any real distribution.
