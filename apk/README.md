# GPI — Global Pest Intelligence: Android app

Ready-built APK: `release/GPI-1.4.0-debug.apk`. This is a debug build with DEV_UNLOCK on, so every variety and module is unlocked and a banner is shown.

Structure: three parts (Pests, Diseases, Weeds) → host category (field crops, vegetables, fruits, trees, flowers, sericulture) → crop → variety. Each variety is unlocked by a QR licence. Workflow: Search → Detect (photo/AI + host + symptoms + sensors) → Predict (rules + screening counts + variety reaction) → Control (IPM plan adjusted to variety, risk and conditions).

Database v5 upgrades v1–v4 in place. The app is database-driven: all screens read from one SQLite database on the phone (`gpi.db`).

## Reference database

The reference data (crops, varieties, pests, diseases, weeds, names, hosts, symptoms, life stages, control methods, risk rules, library, sources, variety reactions, photo credits) ships as an SQLite file: `app/src/main/assets/db/gpi_seed.db`.

| File | Role |
|---|---|
| `data/seed/*.json` | Curated source data (edit these) |
| `data/seed/prices.json` | Licence price of each variety: default, then per category, crop or variety (catalog ID); shown in the app and summed by the licence generator |
| `tools/build_seed_db.py` | Builds `app/src/main/assets/db/gpi_seed.db` from the JSON: the only file the app ships for reference data |
| `tools/seed_merge.sql` | Merge script (SQLite SQL), stored inside `gpi_seed.db` as `meta.merge_sql` and run by `core/Seed.java` |
| `tools/test_seed_db.py` | Desktop test: new install, repeated merge, update with user data |
| `tools/fetch_images.py` | Downloads the crop and variety photos and writes `data/images/images.json` (credits) |

GPI uses SQLite only, with no database server (no MySQL). After an install, an app update or a restored backup, the app attaches `gpi_seed.db`. If its version label (`meta.seed_label`) differs from the one stored in the phone database, the app runs the merge script stored in the same file in one transaction. On other starts the bundled file is not opened.

- Records are matched by natural key (crop code, pest code, variety catalog ID).
- Seeded records are `draft` and are refreshed. Reviewed records keep their text; only presence, quarantine status, Chinese names and new hosts are added.
- Seed records that were removed are deleted unless user records (screenings, counts, predictions…) refer to them. User data is never changed.

To change reference data:

    python tools/build_seed_db.py --version 4.6.0 --date YYYY-MM-DD
    python tools/test_seed_db.py
    python ../QR/tools/make_catalog.py      (licence generator catalogue, if varieties or prices changed)

The `.db` file can also be opened read-only in any SQLite browser to inspect the data.

## Unit tests

JVM unit tests in `app/src/test` cover the logic that needs no phone: confidence words, combining photos and models, the screening scale, the environmental risk score, the published warning rules, CRC-16, licence and activation parsing with real signatures, signed update packages of all four types, backup encryption and PIN hashes, sensor conversions, GPI Lite features (checked against values from the Python twin), network, localiser and head trainer, the Chinese text file (no empty or duplicate keys, matching format specifiers), and smaller helpers. Run them offline:

    gradlew testDebugUnitTest --offline

The report is written to `app/build/reports/tests/testDebugUnitTest/index.html`. Android classes are stubs in these tests (`unitTests.returnDefaultValues`), so screens, the database and the camera are not covered: those are tested on a device (GPI-DOC-05 §5). `src/test/java/android/util/Base64.java` stands in for Android's Base64 in the tests only. The licence fixtures in `LicenseCodecTest` and the package fixtures in `UpdatePackageTest` are signed with development key 1 and must be issued again when production keys replace it (the commands are in the tests).

## Device tests

Tests in `app/src/androidTest` run on a phone or emulator, inside the app's process, with their own database, settings and folders (named `devtest`): the data on the phone is not touched. They check the database (new install, reference-data merge, upgrade), signed update packages written to the database, backup and restore, and open every screen in English and in Chinese. The AndroidX test runner is not in the offline cache, so a small JUnit runner of our own starts them (DEC-72):

    gradlew installDebug installDebugAndroidTest --offline
    adb shell am instrument -w -e class com.gpi.app.itest.DbDeviceTest com.gpi.app.test/com.gpi.app.itest.GpiTestRunner

The other classes are `PackageInstallDeviceTest`, `BackupDeviceTest`, `com.gpi.app.SharedTextDeviceTest`, `com.gpi.app.SuggestionsDeviceTest`, `ScreenDeviceTest$English` and `ScreenDeviceTest$Chinese` (write `\$` in the adb shell; `-e theme contrast` or `-e theme dark` walks the screens in that theme). `ScaleDeviceTest` adds 100,000 made-up entries and times the encyclopedia search (a few minutes). `WatchdogCheck` stalls on purpose to check the watchdog. Run one class at a time: on the LDPlayer emulator, opening and closing many screens quickly can hang the app's main thread inside the emulator's graphics driver (`HardwareRenderer.nDestroy`, GPI-DOC-05 §4.3); the process then stays a zombie and Android needs a restart. The screen walk pauses 1 s after each screen to make this less likely. A run that makes no progress for 30 seconds is ended and prints every thread's stack. Turn the app lock off before the screen tests.

The user guide is bundled for More → Help · user guide: after `userguide.pdf` changes, copy it to `app/src/main/assets/help/GPI User Guide.pdf` before building.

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
| `com.gpi.app.bt`, `.license`, `.ai` | Sensor gateway link, QR licences, model registry, AI engines behind `AiModel`: GPI Lite (`GpiLiteFeatures`, `GpiLiteNet`, `GpiLiteModel`) and TensorFlow Lite (`TfliteModel`); signed update packages (`UpdatePackage`); image analysis |

v1.4.0:
- Interface language: English or Simplified Chinese. Switch it in Settings → Region → Language, or with the EN/中文 button on Home.
  - Texts come from `app/src/main/assets/i18n/zh.tsv`, built by `tools/i18n_extract.py` and `tools/i18n_build.py` from the translation sources in `tools/i18n/`.
  - Pest, disease and weed reference texts stay in English; Chinese names are shown.
- Machine-bound QR licences (payload version 2):
  - The licence carries the phone's Machine ID, shown under QR License → Device. It is activated on import and rejected on any other phone.
  - Import it from a `.bmp` QR file (Open QR license file, or tap the `.bmp` in a file manager), the camera, the gallery or pasted text.
  - Licences are issued with the GPI License Generator in `../QR`.
- Reference data ships as an SQLite database (`assets/db/gpi_seed.db`) instead of JSON, merged with SQL on first start. See [Reference database](#reference-database).
- Expert review removed: no expert queue, referral card or Today action. The `expert_reviews` table stays so older databases still upgrade.
- Workflow: Detect → **📏 Measure damage / trap count** (same photo, crop, organism; field selectable) → Predict → Control. Photo measurements of the last 30 days now count in the risk forecast.
- The licence screens no longer show a jurisdiction; the licence's region field is left empty.
- Every catalog variety shows its licence price (crop page, variety list, variety picker). Prices come from `data/seed/prices.json` (seed 4.4.0, database v7).
- Splash screen; the database opens on a background thread behind it.
- Second AI engine, **TensorFlow Lite 2.11** (DEC-45). It runs CNN models (MobileNetV3 + GPI head) made by `self-study/cnn.py`, with temperature-scaled probabilities. A model folder with `"format": "tflite"` and `model.tflite` is scanned, verified and activated like a GPI Lite model. The TFLite library makes the APK about 7 MB larger.
- Treatment efficacy with check-plot corrections: Henderson–Tilton when the untreated check plot has levels before and after, Abbott when it has only the level after; otherwise uncorrected. The method is shown with the result (database v8).
- **Signed update packages** (`.gpipkg`, DEC-44) under Data management: licence revocations, a country's registered products, library documents. Signature, expiry and sequence number are checked before anything changes. Made with the generator in `../QR`.
- **Not yet tested on a phone:** the TFLite engine, the efficacy dialog with check plots, and installing a package.
- Home **Today** card: current risk from fresh sensor readings and recent counts for the crops in use, counters for follow-ups, treatments and alerts, and the three most urgent actions (**See all** for the rest).
- Real crop and variety photos with credits (seed 4.3.0, database schema v6).
- Home follows the supplied designs: 12 module tiles (AI identification, search, pests, screening, control, prediction, sensors, QR licence, crops, reports, pest map, Today), then the active AI model, current conditions, the Today card and recent identifications. Bottom bar: Home, Pests, Crops, Sensors, More.
- Prediction results: gauge, top three risks, and tabs for all risks, the factors used, and the history of earlier saved forecasts (past runs only, no projected curve). Identification results: summary, then tabs for candidates, AI evidence and context. Sensors: 24-hour chart under the live values.
- GPS and offline maps (DEC-47): capture a position for farms, fields and screenings (satellite GPS, no internet); measurements and treatments use a recent fix. **Pest map** plots everything located, over an optional base map: put an image and a JSON file with its bounds in `GPI/Maps` (see the help on the map screen). GeoJSON export is back. Tested on the emulator with a mock GPS fix and a test map.
- On-device AI without a separate runtime:
  - The built-in **GPI Lite** engine (plain Java) computes 64 colour/texture/lesion features and runs a small neural network.
  - A preinstalled leaf-symptom model (`assets/ai/LeafSymptom/gpi-leaf-cnn_v1.0.0`, TensorFlow Lite) is installed and activated on first start. On phones where the earlier GPI Lite baseline is active it takes over (`"replaces"` in `metadata.json`). Its predicted symptom adds evidence in Detect. It reaches 81.7 % on held-back real photos but is not field-validated, so its results are capped at "Possible". The GPI Lite baseline is kept in `../self-study/models`.
  - A preinstalled species model (`assets/ai/PestClassifier/gpi-species_v1.0.0`, DEC-53): a head on the feature extractor for 163 organisms, trained on iNaturalist research-grade photos (CC0, CC BY; `CREDITS.csv`). 48.5 % right first answer and 65.7 % in the top three on 2,412 photos of observers not seen in training; answers of "Likely" strength (20 % of photos) 93.8 % right; on 211 crop photos without any of these organisms, an organism at "Possible" or above 4.3 % of the time and never at "Likely" strength. Capped at "Possible".
  - Species classifiers and re-trained models come from the Python project in [`../self-study`](../self-study/README.md). Data → Export now also writes `detections_*.csv` for it.
- **Teach GPI** (More → Teach GPI, DEC-52): on-phone self-study from the user's own photos.
  - `assets/ai_base/gpi-features_v1.0.0`: pretrained ImageNet MobileNetV3-Large without its classifier (TensorFlow Lite float16, 6.0 MB, 960 features) and 180 background vectors; made with `self-study/cnn.py features`.
  - Photos are copied to `GPI/AI/SelfStudy/<organism code>/` and listed in `self_study_samples` (database v10) with their cached features, so the PC project can use them too.
  - `ai/HeadTrainer.java` trains a softmax-regression head (full-batch Adam, 300 steps, mirror images, background as "other"); `ai/SelfStudy.java` keeps about one photo in five aside for organisms with 10 or more photos, fits the temperature, and installs the head as `gpi-my-organisms` of its own type MyOrganisms (format `gpi-head`, `ai/HeadModel.java`). Identify runs it next to the species model and gives each organism the higher probability (`ModelRegistry.mergeSpecies`). Answers are capped at "Possible".
  - The trainer equals a numpy reference to 1e-13 on real features (`self-study/tests/test_head_parity.py`). The screen itself is not yet tested on a phone (MT-19).
v1.3.1 (seed 4.1.0): one region (China, Korea, Japan, Taiwan, Mongolia, DPR Korea, Russian Far East).
- Data: 400 organisms (161 pests, 140 diseases, 99 weeds) present in the region, with Chinese names; 31 absent organisms kept as tagged quarantine threats; 69 hosts and 463 varieties with fixed catalog IDs.
- Filter: recorded present / quarantine threats; search in English or Chinese (中文).
- Expert verification (removed in 1.4.0): uncertain results were referred to an expert queue.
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
