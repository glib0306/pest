# GPI — Green Protection Intelligence: Android app

Ready-built APK: `release/GPI-1.4.0-debug.apk`. This is a debug build with DEV_UNLOCK on, so every variety and module is unlocked and a banner is shown.

Structure: three parts (Pests, Diseases, Weeds) → host category (field crops, vegetables, fruits, trees, flowers, sericulture) → crop → variety. Each variety is unlocked by a QR licence. Workflow: Search → Detect (photo/AI + host + symptoms + sensors) → Predict (rules + screening counts + variety reaction) → Control (IPM plan adjusted to variety, risk and conditions).

Database v5 upgrades v1–v4 in place. The app is database-driven: all screens read from one SQLite database on the phone (`gpi.db`).

## Reference database

The reference data (crops, varieties, pests, diseases, weeds, names, hosts, symptoms, life stages, control methods, risk rules, library, sources, variety reactions, photo credits) ships as an SQLite file: `app/src/main/assets/db/gpi_seed.db`.

| File | Role |
|---|---|
| `data/seed/*.json` | Curated source data (edit these) |
| `tools/build_seed_db.py` | Builds `gpi_seed.db` and `gpi_seed.version` from the JSON |
| `app/src/main/assets/db/seed_merge.sql` | Merge run by the app (`core/Seed.java`) |
| `tools/test_seed_db.py` | Desktop test: new install, repeated merge, update with user data |
| `tools/fetch_images.py` | Downloads the crop and variety photos and writes `data/images/images.json` (credits) |

When the bundled version (`gpi_seed.version`) differs from the one stored in the phone database, the app attaches `gpi_seed.db` and runs `seed_merge.sql` in one transaction. This happens on first start, after an app update and after restoring an older backup.

- Records are matched by natural key (crop code, pest code, variety catalog ID).
- Seeded records are `draft` and are refreshed. Reviewed records keep their text; only presence, quarantine status, Chinese names and new hosts are added.
- Seed records that were removed are deleted unless user records (screenings, counts, predictions…) refer to them. User data is never changed.

To change reference data:

    python tools/build_seed_db.py --version 4.3.0 --date YYYY-MM-DD
    python tools/test_seed_db.py
    python ../QR/tools/make_catalog.py      (licence generator catalogue, if varieties changed)

The `.db` file can also be opened read-only in any SQLite browser to inspect the data.

### Photos

Crop photos (`assets/img/crop/<code>.jpg`) and, where a freely licensed photo of that exact cultivar exists, variety photos (`assets/img/variety/<catalog_id>.jpg`) come from Wikimedia Commons. Only Public domain, CC0, CC BY and CC BY-SA files are used; each is 640×480 JPEG. The author, licence and source page of every photo are stored in the `media` table and shown by the ⓘ button on the photo. A variety without its own photo shows the crop photo labelled **Representative photo: <crop>**.

To refresh the photos (needs internet on the build PC only; the app never goes online):

    python tools/fetch_images.py
    python tools/build_seed_db.py --version <new> --date YYYY-MM-DD

## Code structure

| Package | Role |
|---|---|
| `com.gpi.app` | Screens (activities) |
| `com.gpi.app.data` | Repositories: `CropRepo`, `VarietyRepo`, `MediaRepo`, `TodayRepo`. New screen code reads data here instead of writing SQL |
| `com.gpi.app.media` | `ImageLoader` (background decoding, memory LRU cache, disk thumbnail cache) and `PhotoViews` (photo banner, thumbnails, credits) |
| `com.gpi.app.logic` | Risk engine, detection, `TodayPlanner`, PDF reports |
| `com.gpi.app.core` | Database, reference-data merge, UI kit, settings, translation |
| `com.gpi.app.bt`, `.license`, `.ai` | Sensor gateway link, QR licences, model registry and image analysis |

v1.4.0:
- Interface language: English or Simplified Chinese. Switch it in Settings → Region → Language, or with the EN/中文 button on Home.
  - Texts come from `app/src/main/assets/i18n/zh.tsv`, built by `tools/i18n_extract.py` and `tools/i18n_build.py` from the translation sources in `tools/i18n/`.
  - Pest, disease and weed reference texts stay in English; Chinese names are shown.
- Machine-bound QR licences (payload version 2):
  - The licence carries the phone's Machine ID, shown under QR License → Device. It is activated on import and rejected on any other phone.
  - Import it from a `.bmp` QR file (Open QR license file, or tap the `.bmp` in a file manager), the camera, the gallery or pasted text.
  - Licences are issued with the GPI License Generator in `../QR`.
- Reference data ships as an SQLite database (`assets/db/gpi_seed.db`) instead of JSON, merged with SQL on first start. See [Reference database](#reference-database).
- The licence screens no longer show a jurisdiction: GPI covers Northeast Asia as one region.
- Splash screen; the database opens on a background thread behind it.
- Home **Today** card: current risk from fresh sensor readings and recent counts for the crops in use, counters for follow-ups, treatments and alerts, and the three most urgent actions (**See all** for the rest).
- Real crop and variety photos with credits (seed 4.3.0, database schema v6).
- No location: the farm map, GeoJSON export, GPS capture and the location permissions are removed. Upgrading erases coordinates stored by earlier versions.
v1.3.1 (Northeast Asia edition, seed 4.1.0): one region (China, Korea, Japan, Taiwan, Mongolia, DPR Korea, Russian Far East).
- Data: 400 organisms (161 pests, 140 diseases, 99 weeds) present in the region, with Chinese names; 31 absent organisms kept as tagged quarantine threats; 69 hosts and 463 varieties with fixed catalog IDs.
- Filter: present in Northeast Asia / quarantine threats; search in English or Chinese (中文).
- Expert verification: AI and field-evidence diagnoses are preliminary; uncertain results are referred to an expert queue with a verdict record and an offline PDF + photo case export.
- Field analysis: leaf damage %, sticky-trap insect counting and weed cover (on-device colour analysis with overlay and sensitivity).
- Treatment management (plan → applied → evaluated, efficacy, PHI).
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
