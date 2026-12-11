# GPI Android app

Ready-built APK: `release/GPI-1.4.0-debug.apk` (Northeast Asia edition). This is a debug build with DEV_UNLOCK on, so every variety and module is unlocked and a banner is shown.

Structure: three parts (Pests, Diseases, Weeds) → host category (field crops, vegetables, fruits, trees, flowers, sericulture) → crop → variety. Each variety is unlocked by a QR licence. Workflow: Search → Detect (photo/AI + host + symptoms + sensors) → Predict (rules + screening counts + variety reaction) → Control (IPM plan adjusted to variety, risk and conditions).

Database v5 upgrades v1–v4 in place. Seeding is idempotent: it adds new records and keeps user data. Seed records that were removed (hosts, varieties and organisms not relevant to Northeast Asia) are deleted on upgrade unless user records refer to them.

v1.4.0:
- Interface language: English or Simplified Chinese. Switch it in Settings → Region → Language, or with the EN/中文 button on Home.
  - Texts come from `app/src/main/assets/i18n/zh.tsv`, built by `tools/i18n_extract.py` and `tools/i18n_build.py` from the translation sources in `tools/i18n/`.
  - Pest, disease and weed reference texts stay in English; Chinese names are shown.
- Machine-bound QR licences (payload version 2):
  - The licence carries the phone's Machine ID, shown under QR License → Device. It is activated on import and rejected on any other phone.
  - Import it from a `.bmp` QR file (Open QR license file, or tap the `.bmp` in a file manager), the camera, the gallery or pasted text.
  - Licences are issued with the GPI License Generator in `../QR`.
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
