# GPI-DOC-05 Test plan, test specification and test report

| Field | Value |
|---|---|
| Document ID | GPI-DOC-05 |
| Version | 1.1 (draft) |
| Status | Draft: §4.2 added, device procedures MT-11 to MT-19 not yet run |
| Date | 2026-12-14 |
| Standard followed | ISO/IEC/IEEE 29119-3:2021 (test documentation) |

## 1 Test plan

**Test items:**
- the Android app 1.4.0;
- GPI Lite engine and localiser (Java and Python);
- the reference-data build and merge;
- the licence generator;
- the self-study training project;
- the gateway/console protocol helpers.

**Approach:**
- Automated tests for everything that runs on a desktop: Python, Node, and the platform-free Java classes compiled with a desktop JDK.
- Manual procedures on a device for the user interface and Bluetooth.
- Lint for the Android code.

**Entry criteria:** the change is committed locally and the build succeeds.

**Exit criteria for a release:**
- all automated suites pass;
- lint has 0 errors;
- MT-01 to MT-19 pass on at least one device;
- the AI release gate is met (GPI-DOC-06 §6).

**Environment:** Windows PC, Python 3.7, Pillow, numpy (optional), Android Studio bundled JRE, Node.js 12. Test data is synthetic or uses development keys only.

## 2 Automated test suites

| ID | Suite | Command | Checks |
|---|---|---|---|
| TS-FIELD | Field validation (gate) | `cd self-study && python study.py validate --model <model> --data <real labelled photos> --train-data data/synthetic` | Accuracy, "Likely" precision, photos per class on real photos never used for training; writes pass or fail to `metadata.json` |
| TS-SEED | Reference data | `python apk/tools/test_seed_db.py` | New install; repeated merge; update with user data, deleted and reviewed records, user rows and the search index; reference photos of crops, varieties and organisms belong to existing records, are bundled and carry a licence and source; `assets/db` holds only `gpi_seed.db` |
| TS-LIC | Licence generator | `cd QR/generator && npm run selftest` | Sign/verify with key 1; key matches the app; payload v2 with machine ID; activation; input checks; key cache; BMP writer and file names; scanner-safe QR |
| TS-SS | Self-study | `cd self-study && python tests/test_selfstudy.py` | Train with metadata and checksum; accuracy on easy classes; re-study (new class, version bump, lineage); suggestion ranking; tampered model rejected; app export import; localiser windows, merging and window crops; numpy equals plain Python |
| TS-PAR | Phone/training parity | `cd self-study && python tests/test_parity.py --model models/LeafSymptom/<model>` | Java vs Python features (< 1e-9) and probabilities; the app's own `GpiLiteModel` with the model folder (< 1e-6, identical confidence levels); localiser windows and boxes identical |
| TS-UNIT | Android logic (JVM) | `cd apk && gradlew testDebugUnitTest --offline` | 106 JUnit tests: confidence words and the cap for unvalidated models, combining photos and species models, screening levels 0-5, environmental fit and variety factors, Mills table and 3-10 rule, CRC-16 check value, licence and activation parsing with real signatures and rejected changes, resistance classification, hidden decision numbers, speed-check median; signed update packages of all four types issued by the generator (resistance and registration scope per country, pollinator fields kept, refusals of unknown type, missing country, incomplete or invalid manifest, changed bytes); backup encryption round trip, wrong password, damaged and foreign files; salted PIN hashes; SHA-256 and size helpers; soil-moisture, light and sensor-status conversions; GPI Lite features equal to the Python twin on a formula image (< 1e-9), the plain-Java network on hand-worked values, localiser window grid equal to the Python twin and region suppression; on-phone head training, JSON round trip and temperature fit; the Chinese text file (three columns, no empty or duplicate key, format specifiers identical in English and Chinese); Chinese pieces of joined texts not applied inside English words, sentences or names, and labels with an emoji or a count translated; text contrast of every colour pair at least 4.5:1 in the light and dark theme and 7:1 in the high-contrast theme (WCAG 2.1). Screens, database and camera are not covered here (see TS-DEVICE, TS-SCREENS) |
| TS-DEVICE | Database on a device | `gradlew installDebug installDebugAndroidTest --offline`, then `adb shell am instrument -w -e class com.gpi.app.itest.<Class> com.gpi.app.test/com.gpi.app.itest.GpiTestRunner` for DbDeviceTest, PackageInstallDeviceTest, BackupDeviceTest, PlotsDeviceTest, `com.gpi.app.SharedTextDeviceTest` and `com.gpi.app.SuggestionsDeviceTest` | 22 JUnit tests in the app's process on the device's own SQLite, with their own database, settings and folders (`devtest_`), never the user's: new install with every reference table at the seed's own counts, integrity and foreign keys; other scientific names found by search; a merge keeps the user's names and resistance cases without duplicates; upgrade from schema 13; all four package types written to the database (what each replaces per country, what it keeps, replay by id and by sequence, library text and search index replaced); backup and restore, wrong password, a file that is not a database, a backup not readable without its password; text selected or shared in another app becomes a search (first line, at most 100 characters); name suggestions (prefix of scientific, common and other names; wildcards typed by the user are plain text); plots: "Farm / Field / Plot", the farm of a plot, a farm or field counting the records of what is under it, deleting a field deletes its plots and keeps the screenings. The runner (`GpiTestRunner`, DEC-72) stands in for the AndroidX runner, which is not in the offline cache; its watchdog ends a run that makes no progress for 30 s and prints every thread's stack |
| TS-SCALE | 100,000 entries (BioGuard NFR-006) | as TS-DEVICE with `-e class com.gpi.app.itest.ScaleDeviceTest` | Adds 100,000 made-up organisms to the test database and times the encyclopedia list with the screen's own query (`PestListActivity.listQuery`): one exact name, a real organism, a word in every entry, the whole list, and the name suggestions. Times are reported; correctness is asserted (at most 500 rows shown, the right total) |
| TS-SCREENS | Every screen, English and Chinese | as TS-DEVICE with `-e class 'com.gpi.app.itest.ScreenDeviceTest\$English'` and `...\$Chinese`; `-e theme contrast` (or `dark`) walks them in that theme; `-e shots 1` saves screenshots (avoid on LDPlayer, §4.3) | Opens 36 screens (with Help) (every screen except Splash, Lock, Learn, which needs a file, and Identify result, which needs a photo) on the test database with a farm, a field and a screening; each must open, stay open and show text. In Chinese, texts still in English are listed for review |
| TS-CON | Protocol helpers | `python proteus/tools/gpi_console.py --selftest` | CRC-16/CCITT-FALSE and CRC-16/MODBUS check values; line check |
| TS-LINT | Android lint and build | `gradlew assembleDebug lintDebug --offline` | Compiles; 0 lint errors. Warnings accepted on 2026-12-15 (11): two drawing allocations that run only when the map moves or a mark is added (2), long icon paths (6), newer library versions (2, the build is pinned to the offline cache), framework `ExifInterface` (1, the AndroidX one is not in the cache) |
| TS-CROP | Crop recognition (measurement) | `cd self-study && python cnn.py evaluate --model ../apk/app/src/main/assets/ai/CropClassifier/<model> --data data/crop/split/test` | Accuracy, macro F1 and "Likely" precision on the held-out test side of the crop photo split (never used for training or early stopping) |
| TS-HEAD | On-phone self-study trainer | `cd self-study && python tests/test_head_parity.py FEATURES.npz --mirror` | Compiles `HeadTrainer.java` with javac and trains it on saved MobileNetV3-Large feature vectors; a numpy copy of the same algorithm must give the same logits (difference below 1e-6), the same top answers and the same fitted temperature |
| TS-SPECIES | Species model (measurement) | `cd self-study && python head.py train ... --test data/species/split/test --negative-test data/crop/split_v12/test` | Accuracy, top 3 and "Likely"-strength precision on photos of observers not used for training; false alarms on crop photos without any of the organisms |
| TS-LOC | Localiser benchmark (measurement) | `cd self-study && python study.py locate --model <model> --bench 40` | Symptom found with the right label; false regions per scene; false alarms in healthy-only scenes |

## 3 Test specification: manual procedures (device)

| ID | Procedure | Expected result | Requirements |
|---|---|---|---|
| MT-01 | Fresh install, first start | Splash, then dashboard; LeafSymptom model listed as preinstalled and active; no network or location permission requested | SRS-4.10-02, OFF-001, OFF-004 |
| MT-02 | Identify: photo of a leaf with spots, Analyze | Steps shown; leaf symptom card with confidence word; "Where on the photo" with numbered boxes and a legend, or "No separate symptom area found"; ranked candidates | SRS-4.1-01/02, SRS-4.11-02, SRS-5-01 |
| MT-03 | Disable the model in AI models, identify again | No AI card; detection from host, symptoms and environment only | SRS-4.10-01, GPI-DOC-06 §8 |
| MT-04 | Screening wizard to Assess, then PDF report | Levels 1–5 computed; PDF opens | SRS-5-02, SRS-10-01 |
| MT-05 | Identify a photo, choose an organism, tap Measure, save a trap count, tap Predict risk; then export detections CSV | Count raises the population term; CSV row shows `confirmed` | SRS-5-04, SRS-5-05, SRS-14-02 |
| MT-06 | Backup with a password, restore | Safety copy created; data restored; a wrong password is refused | SRS-14-01 |
| MT-07 | Import a licence QR (development key); set the clock back 2 days | Varieties unlocked; clock error shown after the rollback | SRS-12-01/02 |
| MT-08 | Switch to 中文 and back | All screens translated except reference texts | SRS-L-01 |
| MT-09 | Connect to the gateway (or `gpi_console.py` over a Bluetooth serial port), sync time, scan nodes | Live readings; nodes listed | SRS-9-01, SRS-20-01 |
| MT-10 | Prediction for an organism with sensor data | Level, confidence and advice; "DRAFT model" warning where applicable | SRS-4.6-01/02 |
| MT-11 | Measure → Incidence & severity, scale 0–4: grade 0 = 10, 1 = 5, 2 = 3, 3 = 2, 4 = 0; Calculate, Save; then Predict risk for the field | Examined 20, affected 10, incidence 50.0 %, severity index 21.3 % (100 × 17 ÷ 80); no warning (20 ≥ 10). All counts 0 → refused with "nothing was examined". The forecast evidence lists the survey | BioGuard calculations, FOR-001 |
| MT-12 | Open an entry, tap 📝, write a note, save; edit it; clear it | Note card under the head; listed in More → Notes & history and opens the entry; an empty note deletes it | DIC-010, DIC-034, DIC-035 |
| MT-13 | Search "aphid", open a result; empty the search box; clear the history in Notes & history | "aphid" offered as a chip under the box and listed in the history; cleared on request, notes kept | DIC-009, DIC-030 |
| MT-14 | Settings → Text size → Extra large, then back to Normal; Settings → Theme → Dark theme, visit every screen and a dialog, then Light theme | The app reopens with larger text on every screen; then normal again. Dark theme: dark backgrounds, light text, readable chips, charts and dialogs on every screen | DIC-038, DIC-039, USA-002, USA-003 |
| MT-15 | With flight mode on: an entry → 🔊, stop after a few sentences, 🔊 again; Settings → Reading speed → Fast, 🔊 again; the search screen → 🎤 | Read aloud by the phone's voice, or a message to install the English voice; the second start resumes near where reading stopped ("Reading from where you stopped"); faster speech after the setting; voice search fills the box where an offline language pack exists, otherwise the recogniser's own message | DIC-036, DIC-037, DIC-040, DIC-031, OFF-008 |
| MT-16 | Identify a dark photo; tap ☀ Light; Analyze | Brighter, neutral photo with a notice; the dark-photo warning names ☀ Light | VIS-005 to VIS-009 |
| MT-17 | Library → Import PDF or video (one PDF, one MP4); read to page 3, leave, reopen; watch to the end | Both listed; the PDF reopens at page 3; progress shown; completed at the last page or the end of the video | EDU-002, EDU-003, EDU-007 |
| MT-18 | Identify a clear photo of a rice, tomato and banana plant without choosing a crop | Crop always set to the best crop answer: "AI nn % from photo · not field-validated" for a "Likely" answer, with "· please check" added below it; variety never taken from the photo | DEC-48, DEC-54 |
| MT-19 | More → Teach GPI: add 6 or more photos of each of two organisms (gallery and camera), tap Use my confirmed identifications, then Train my model; Identify a new photo of one of them; remove one organism | Progress shown while training; result with photos kept aside, sure answers and the note on own labels; "My organisms" active in AI models; the organism suggested at "Possible" at most; photos deleted from GPI/AI/SelfStudy on removal | SRS-B-10, DEC-52 |
| MT-20 | Farm Map: choose the sample farm picture, draw 3 fields, screen them at different levels, tap 3D | Photo shown in perspective; each field a block in its layer colour, higher for a higher level; labels do not overlap and stay on screen; drag, pinch, two-finger twist and tilt work; tapping a block shows its name and level on the map and Details › scrolls to its card; Top view and Whole farm animate; 2D used for drawing | DEC-55 |
| MT-21 | Detect a photo of healthy fruit (no symptom); then a diseased tomato leaf that the crop model misreads; confirm Tomato from the Crop line | Healthy photo: no organism named, all candidates "Weak", major pests of the crop listed before minor ones; misread crop: no organism named and a prompt to confirm the crop; after confirming: organism at most "Possible · not confirmed" while the leaf model is not field-validated | DEC-56 |
| MT-22 | Analyse a photo and go back without tapping anything; open History; touch and hold the entry; open a crop or organism picker and type a few letters | Entry present as "Top candidate · not confirmed"; deleted after confirmation; the list filters as you type, the photo's crop guesses first | DEC-57 |
| MT-23 | New screening of a drawn field: Location → Mark on the farm map, tap a spot, OK, save; open Farm Map in 2D and 3D; record a field measurement with Spot on the farm map; check the app's permissions in Android settings | Dialog opens on the farm photo zoomed to the field, OK only after a tap; screening detail says "marked on the farm map" and Show on the farm map opens it; mark shown as a dot in the risk colour in 2D and 3D, measurement in blue; no location permission listed | DEC-58 |
| MT-24 | Detect a dark, blurred, small photo; then a normal photo. In Predict choose a farm and a field with a crop, enter temperature only, run; in Screening enter −2.5 °C | Poor photo: "Photo quality: Poor" with the failed checks, New photo / Analyze anyway (both work); normal photo analysed without a prompt. Predict: crop filled from the field, results open at the top, Factors lists "Missing: …" by name with single bullets. Screening summary shows −2.5 °C | DEC-59 |
| MT-25 | Open Control Methods; search "aphid"; choose Cucumber; scroll to the end. Open an organism with several tags. Generate a screening report on a phone without a PDF viewer. Switch to Chinese and repeat the first step | Screen opens at once with "Loading…", then 1901 methods; aphid gives 61, with Cucumber 11; Show more appears after 20. All tags and full tab labels visible. Report named GPI_screening_<date>_<time>.pdf, Report saved dialog with Share; missing damage shown as "—". Chinese: count "N 种方法" and Chinese common names | DEC-60 |
| MT-26 | Farms & fields: open a field menu, choose Screen this field. Crops: open Barley, tap Varieties, then Pests. Home Pests tile. Field analysis: Incidence & severity, enter 12 in grade 2, Calculate. Treatments: new plan, choose Maize, press Back; then choose Fall armyworm, fill agent, dose and a pre-level 8, save, mark applied, evaluate with 2. Alerts: tap a prediction alert. Identification history: tap an entry. Sensors and QR license tab rows. Repeat Farms and the treatment form in Chinese | Screening opens with farm, field and crop filled. Variety rows show status chip, price line, no wrapped pill; tab tap scrolls the content into view; pests listed by common name. Pests tile: 9 category tiles, list visible below. Result card scrolls into view: incidence 100.0 %, severity index 50.0 %. Back asks Discard this plan?; plan shows "Fall armyworm (Spodoptera frugiperda)", Organism / strain only if filled, efficacy 75 %. Alert opens the organism page. History offers Analyse this photo again, which loads the photo. All tabs visible. Chinese: crop names in Chinese, "6 个田块", "已标绘", "新建防治方案" | DEC-61 |
| MT-27 | Library: search "aphid", open a document. Settings: set High temperature to 3 with Low at 5. Data & backup: create a backup (password twice), Share; restore it with a wrong, then the right password. Farm map in Chinese, 3D view and field list | Library: 1 document without [ ] markers, 24 encyclopedia matches listed by common name; source line plain. Settings refuses the value with the reason. Backup dialog with Share opens the share sheet; wrong password: "Wrong password or damaged backup file"; right password: GPI restarts on Home, integrity ok, records unchanged, data.restore in the audit log. Map: "病虫害压力 · 3D", crop names in Chinese, "已标绘" | DEC-62 |
| MT-28 | Screening on East band (Wheat): no observation, damage 0 %, Assess, Save. Second screening: one manual observation (bird cherry-oat aphid), damage 0 %; then count 5 per plant with threshold 3. On the Record step press system Back three times, then Back again. Screening history | First: "No visible symptoms (0)", risk Low, damage "0% (None)", detail and Advice agree. Second: "Very low (1)" without counts; "High (4)" with 5 vs 3. Names read "Bird cherry-oat aphid (Rhopalosiphum padi)". Back goes Record → Observe → Field with the observation and values kept, then asks "Discard this screening?". History rows show no empty "·" parts and "no pests" | DEC-63 |
| MT-29 | Identify: Gallery photo, then ＋ Add another photo twice (Gallery), remove photo 3 with ✕, add it again; Analyze with two different photos; Done. Then two copies of the same photo. Database pulled with run-as | Thumbnails numbered 1–3, ✕ on 2 and 3; at three photos "3 photos is the most GPI combines." and no add button. Result: "Combined from 2 photos of the same plant" with the second photo; leaf symptom "1 of 2 photos give this top answer, so it stays below Likely"; no agreement line when the answer is Unknown. Database upgraded from v11 to v12 in place; the saved identification has `extra_images` with the second photo | DEC-64 |
| MT-30 | Predict: target apple scab with leaf wetness 9 h and wet-period average 12 °C; grape downy mildew with nothing entered, then rain 12 mm, 15 °C, shoots 20 cm; potato late blight with no sensor data, then with 48 hourly readings inserted for the last two whole days (lowest 11 °C, 8 h at 92 % RH), then the same with one day lowered to 5 humid hours | Apple scab "Conditions met": 9.0 h against the 8.0 h the table asks for at 12.0 °C, with the OMAFRA/Stensvand source. Grape first "No data" naming rainfall, air temperature and shoot length, then "Conditions met" with all three values. Late blight first "No data" asking for sensor hours; with the readings "Conditions met" naming both dates and their figures; with 5 humid hours "Not met". Test readings removed afterwards | DEC-65 |
| MT-31 | Japanese foxtail (*Alopecurus japonicus*) → Control tab: resistance card, Save with empty fields, then group 1 with a source, then Delete. Database seeded with one package case (HRAC 1, China, 2015) and three applied treatments of group 1 on one field, then a treatment opened and the Control screen's Chemical filter | Card reads "Documented resistance (HRAC)" for a weed and states that no case is recorded without claiming there is no resistance. Save with empty fields keeps the dialog open with its text; the saved case shows "Source: HRAC survey 2024 · your own record" and Delete removes it. Database upgraded v12 → v13 in place. Treatment shows the documented case with its source and "this group applied 3 times …"; Chemical filter lists the case and the rotation note. Product restrictions no longer end with "(DEC-34)". Test rows removed afterwards | DEC-66 |
| MT-32 | Admin PIN set, Settings → App lock → "On, as soon as GPI is left"; app restarted; wrong PIN, then the right one; Pests and Back; Home and reopen; Back on the lock screen. Then "On, after 1 minute": Home for 5 s and for 65 s. Five wrong tries; the right PIN during the pause and after it. Then Settings → App lock → Off and a restart | Lock screen on start; wrong PIN gives "4 attempts left before a pause"; right PIN opens Home. Moving between screens does not lock; Home and reopen locks; Back leaves to the launcher. With 1 minute, 5 s away does not lock and 65 s does. Five wrong tries show "Try again in 26 seconds" and refuse the right PIN until the pause ends. Audit log holds lock.open, lock.fail and settings.lock. Off: no lock on restart. Test PIN removed afterwards | DEC-67 |
| MT-33 | App updated over schema v13 and reference data 4.5.0; encyclopedia search "Nomuraea"; *Metarhizium rileyi* → Overview; Add another scientific name: Save empty, then the existing name in other case, then a new name with a source; search for it; Delete | Database at v14 with reference data 4.6.0 and 17 seeded names. Search lists *Metarhizium rileyi*; the page shows "Nomuraea rileyi · Former name · Source: EPPO Global Database: NOMURI". Empty and duplicate entries keep the dialog open; the new name shows as "your own record", search finds it, and Delete removes it | DEC-68 |
| MT-34 | AI models → ⏱ Speed check on this phone → Run speed check; then cold start with `adb shell am start -W` three times after `am force-stop` | Result names the phone and marks an emulator; each step shows median and range; "One-photo identification, computing only" is the sum; the last result is shown again on return and is in the audit log. **Emulator only, 2026-12-15 (samsung SM-X710N as reported, detected as an emulator, Android 14, 5.8 GB, 4 cores): not a phone and not evidence for AgriGuard §16.** Prepare photo 32 ms, quality check 282 ms, shared photo features 297 ms, species model 3 ms on those features, leaf-symptom CNN 296 ms, crop model 186 ms, search 4 ms; identification computing 1.1 s. Cold start to the first screen 1.34–1.49 s | DEC-69 |
| PT-01 | Planned, not run: MT-34 on three real phones, one each of low-end (2–3 GB), mid-range (4–6 GB) and high-end (8 GB or more), each with the release build, three runs per phone, the copied results filed with this document | Target from GPI-DOC-04: identification computing under 3 s on the mid-range phone. To be recorded per phone with its model and Android version | GPI-DOC-12 §16, NC-04 |

## 4 Test report (2026-12-13)

| Suite | Result | Notes |
|---|---|---|
| TS-UNIT | Pass | 2026-12-15, second set: 96 tests, 0 failures. The new tests found two real faults. (a) The app refused every resistance package ("Unknown package type") and the generator could not make one and dropped the pollinator columns of registration packages, so the resistance and pollinator data of DEC-66 could only be entered by hand; the app now accepts the type, scoped per country when the package names one, and the generator makes it (TS-LIC). Reverting the app fix makes 3 of the 8 package tests fail. (b) `zh_map.tsv` held four multi-line texts typed with real line breaks; one piece became an entry with an empty English key in `zh.tsv`. The app's loader skips such lines, so nothing wrong was shown (an earlier note here said otherwise; corrected after reading the loader). The broken lines were removed (correct versions already existed) and `i18n_build.py` now stops on a line without an English key. Earlier, 2026-12-15: 49 tests, 0 failures. First run: 1 failure that found a real fault: a score gap exactly on the "Likely" margin (0.80 against 0.60) fell short in float arithmetic (0.19999999), so the phone said "Possible" where self-study's evaluate.py says "Likely". `Confidence.java` now allows a tolerance of 1e-6 |
| TS-SEED | Pass | ALL PASSED, 75 checks on 2026-12-15 (seed 4.6.0: 17 other scientific names with sources, found by search, the user's own kept by a merge; earlier run with seed 4.5.0: 400 organisms indexed once, 304 photos; schema v10 with the self-study table: one row per photo and organism, kept by a seed merge) |
| TS-LIC | Pass | self-test OK; 2026-12-15 also resistance packages (round trip, missing source, group or pest, unknown system, year out of range) and pollinator fields kept in registration packages |
| TS-SS | Pass | ALL PASSED, including localiser, validation gate and numpy checks |
| TS-PAR | Pass | Bundled v1.0.0 and v1.1.0: features max difference 1.8e-11; app model 2.8e-8 with identical confidence levels; localiser windows and boxes identical (score difference 0) |
| TS-CON | Pass | self-test OK |
| TS-LINT | Pass | 0 errors, 46 warnings |
| TS-LOC | Measured | See §4.1 |
| TS-FIELD | **Fail (expected)** | `study.py validate` on 41 real photos: v1.0.0 41.5 %, v1.1.0 34.2 %; see §4.1 |
| MT-01 to MT-10 | Not run in this cycle | No device session recorded (GPI-DOC-10 NC-03) |

### 4.1 Results

| Measurement | v1.0.0 (bundled) | v1.1.0 |
|---|---|---|
| Localiser: symptom found with the right label | 98 % | 100 % |
| Localiser: boxes with no symptom, per scene | 1.18 | 0.55 (0.12 at a minimum score of 0.80) |
| Localiser: healthy-only scenes with a box | 75 % | 40 % (25 % at 0.80) |
| Real photos (41): accuracy | 41.5 % | 34.2 % |
| Real photos: "Likely" answers right | 40 % of 25 | 40 % of 20 |
| Field-validation gate (DEC-40) | Not passed | Not passed |

On real photos the localiser drew up to 6 confident wrong boxes, for example "spots" at 99.9 % on a healthy tomato plant. This is why symptom areas are hidden for unvalidated models.

### 4.2 Test report (2026-12-14)

| Suite | Result | Notes |
|---|---|---|
| TS-SEED | Pass | ALL PASSED. First run failed: the test reads the schema from `Db.java` and could not resolve table definitions kept in another class; the definitions were moved into `Db.java` |
| TS-LIC | Pass | self-test OK (generator with the new Export records… button) |
| TS-SS | Pass | ALL PASSED |
| TS-CON | Pass | self-test OK |
| TS-LINT | Pass | 0 errors, 58 warnings |
| TS-CROP | Measured | gpi-crop-cnn v1.1.0 (bundled), 221 test photos (21 crops, other plants, not a plant): accuracy 63.8 %, macro F1 0.576; "Likely" answers 96.5 % right (56 of 58). On the 187 test photos of v1.0.1: 67.9 %, macro F1 0.678, "Likely" 96.4 % right (54 of 56). Weakest: mulberry 0 of 4, tomato 0.25, maize, pepper and apple 0.40. v1.1.0 was trained once with the v1.0.1 settings and not selected on the test side. Earlier: gpi-crop-cnn v1.0.1, 187 test photos (15 crops, other plants, not a plant): accuracy 67.4 %, macro F1 0.641; "Likely" answers 95.5 % right (63 of 66). v1.0.0 (no fine-tuning): 64.7 %, "Likely" 95.2 % of 62. v1.0.1 was chosen on this same test side, so its figures are slightly optimistic. Weakest: tomato 0.12, barley 0.43, soybean 0.43, tea 0.44. Photos are Wikimedia Commons, not field photos: **not field-validated** |
| TS-HEAD | Pass | Java and numpy agree on real MobileNetV3-Large features. Leaf (638 training vectors with mirror images, 109 test, 6 classes): accuracy 81.7 % both, largest logit difference 3.6e-14, temperature 1.85 both. Crop (1 698 training vectors, 221 test, 23 classes): accuracy 61.5 % both, difference 6.2e-14, temperature 1.45 both. Training time on a PC: 15 s and 41 s; a phone is slower, and typical self-study sets are much smaller |
| TS-CROP v1.2.0 | Measured, not released | gpi-crop-cnn v1.2.0 on `data/crop/split_v12/test` (232 photos): 59.9 %, macro F1 0.544, "Likely" 94.7 % right of 57; v1.1.0 on the same photos 62.5 %, macro F1 0.577, "Likely" 96.6 % of 59. Mulberry 0 of 8 for both (DEC-52) |
| TS-SPECIES | Measured | gpi-species v1.0.0 (bundled), 163 organisms: 48.5 % right first answer and 65.7 % in the top three on 2,412 photos of observers not seen in training; answers of "Likely" strength (20 % of photos) 93.8 % right; on 211 crop photos without any of these organisms, an organism at "Possible" or above 4.3 % of the time and never at "Likely" strength. Weakest: Amaranthus tuberculatus, Plasmopara viticola and Polypogon fugax 0 of 7–10. The bundled head.json gives the same probabilities in Java as in Python (largest difference 5 × 10⁻¹⁵). Not field-validated |
| TS-PAR, TS-LOC, TS-FIELD | Not rerun | No change to the leaf-symptom model or the localiser since §4 |
| MT-01 to MT-19 | Not run in this cycle | No device connected (GPI-DOC-10 NC-03) |

### 4.3 Test report (2026-12-15, device tests)

Emulator: LDPlayer reporting samsung SM-X710N, Android 14 (API 34). Not a phone (GPI-DOC-10 NC-04).

| Suite | Result | Notes |
|---|---|---|
| TS-UNIT | Pass | 105 tests, 0 failures (with ContrastTest) |
| TS-DEVICE | Pass | 12 tests, 0 failures. First run: 2 failures, both in the test (it expected "newer or equal" for a package id already installed; the app rightly answers "already installed" first); a fixture with a new id and an old sequence was added for the sequence check |
| TS-SCREENS English | Pass | 35 screens opened, about 60 s |
| TS-SCREENS Chinese | Pass | 35 screens opened; screenshots checked by eye: no clipped or overlapping text. The review found faults, all fixed: (1) pieces of joined texts were also replaced inside reference data and words, e.g. "日本ese", "密钥 pests include…" ("Key"), "Test 个田块" for a field the user named "Test field"; now a piece of one or two words is not replaced inside an English word, sentence or name, so reference data is shown whole in English (DEC-73); (2) 13 translated pieces that span lines never applied, because multi-line texts were split first; (3) labels shown with an emoji or a count ("🌽 Field crops (88)"), lowercased labels, module names in the development banner, the Variety title and the organism kind were left in English; (4) missing texts: pest/disease/weed details, period choices, "ID keys", "EPPO code", "PDF report", "All entries", sensor alert texts (now translated before the numbers go in); (5) the 76 organism tags used by 4 or more organisms, variety types and library categories were translated. Still in English by design: scientific names, descriptions, sources, document titles, variety origins and names the user typed |
| TS-LINT | Pass | 0 errors, 15 warnings after the drawing objects of the map, crop, gauge and chart views were made once instead of on every frame (28 before that, 57 at the start: 16 number formats that followed the phone's language, now fixed to `Locale.US`/`Locale.ROOT`; touch handling without `performClick` for accessibility; text built inside `setText`; unused colours; layout text, padding and a double background; 4 warnings suppressed with the reason in the code) |
| Device tests after the emulator restart (13:06) | Pass | SharedText 4, Suggestions 3, Db 4, PackageInstall 4, Backup 4 (19 tests); TS-SCREENS English 35 and Chinese 35 screens after the colour and lint changes; English 36 screens in the high-contrast theme (screenshots checked by eye); TS-SCALE (below). `WatchdogCheck` (a test that stalls on purpose) ended after 30 s with every thread's stack, as intended |
| Second emulator restart (13:42) | Pass, then incident | PlotsDeviceTest 3, SharedText 4, Suggestions 3, Db 4, PackageInstall 4, Backup 4: 22 tests, 0 failures. TS-SCREENS English (with a plot and the Help screen) stalled: the watchdog ended it after 30 s and printed the stacks, but the log was overwritten by the next run before the main thread's stack was read; Android then stopped answering again (13:55). The helper now keeps one log per run. Not run because of this: both screen walks with plots and Help, and landscape |
| Third emulator restart (14:00) | Pass, then cause found | TS-SCREENS English 36 and Chinese 36 screens with a plot and the Help screen: pass (the plot reads "Test farm / Test field / Test plot"). A walk meant for landscape (display turned with `settings put system user_rotation 1`, put back afterwards) opened 16 of 36 screens, then stalled; it later turned out the display had stayed in portrait (see below). This time the watchdog's log kept the main thread's stack: `HardwareRenderer.nDestroy` (native), called from `ViewRootImpl.destroyHardwareResources` while a closed screen's window was torn down, with no GPI code on the stack. The hangs are therefore in the emulator's graphics driver (its `fastpipe` GPU connection), set off by opening and closing many screens quickly; the stopped process then stays a zombie and installs and the system wait on it. The walk now pauses 1 s after each screen; not yet run with the pause. Landscape: the 16 screens that opened (Home to Farms & fields) did so without an error; the other 20 and the look of the screens in landscape are not checked |
| Fourth restart, ADB re-enabled (15:26) | Pass; landscape not testable | LDPlayer's ADB debugging had been switched off; with the user's consent it was switched on (`basicSettings.adbDebug` 1) and the instance restarted. Device tests 22 of 22 pass; TS-SCREENS English 36 and Chinese 36 pass with the 1 s pause. Search in GPI checked end to end: text shared to GPI opened the encyclopedia with the text and its suggestions. Landscape: the display stayed in portrait under the system rotation setting, `wm user-rotation lock 1`, a 1920 × 1080 resolution (`ldconsole modify`, restored afterwards) and each screen asking for landscape (`-e landscape 1`, 0 screens turned); the earlier "16 of 36 in landscape" runs were therefore in portrait. The `-e landscape 1` walk stalled after 11 screens in the emulator's GPU driver (`HardwareRenderer.nSyncAndDrawFrame`, no GPI code). Screenshots are now drawn from the screen's own views in software instead of the system screenshot service. USA-010 needs a phone or another emulator |
| TS-SCALE | Pass (emulator) | 100,000 entries added in 1.5–1.7 s. Before the fix: one exact name 33 ms, a word in every entry 6.3 s, the whole list 4.7 s: the list loaded every row on the screen's main thread, which would freeze the phone for seconds while typing. After it (the first 500 shown, the rest counted, DEC-75): 32–41 ms, 0.38–0.48 s, 0.28–0.35 s; name suggestions 68 ms |
| Emulator hangs | Open incident | Three long runs stopped with the app's main thread blocked (after the screens Map, Pest details and Licence, not the same each time); the emulator's system watchdog then restarted Android twice (system_server blocked 105 s at 11:45, `/data/anr`). Thread stacks could not be read on this emulator (no root; the bugreport's dump failed). The log shows the emulator's graphics connection (`fastpipe`) opened just before; the cause is not known. Single test classes ran without a hang. The runner's watchdog now ends such a run after 30 s with the stacks. After the third hang the hung app process was stopped (12:33); it stayed a zombie and Android stayed blocked (`am` not answering) until at least 13:00, without a watchdog restart. The emulator must be restarted by its owner (it also runs another project's app, which GPI tests do not stop). The emulator was restarted at 13:06 and the tests above were run. At 13:2x a walk with screenshots failed inside Android (`UiAutomation.takeScreenshot`: no screen buffer) and Android stopped answering again; the next install never finished. Screenshots may set off these hangs on this emulator; they are now optional and a failed one no longer stops the walk. Not run because of this: the screens in landscape (USA-010) |

Because the overall crop accuracy is low, the app takes the crop from a photo only at the model's "Likely" level (confidence ≥ 0.80 and 0.20 ahead of the second answer). Weaker answers are shown as a hint that asks the user to choose the crop (DEC-48, `CropContext`).

## 5 Incidents

Failures found during testing are recorded as nonconformities in GPI-DOC-10. The emulator hangs of 2026-12-15 (§4.3) are recorded under NC-03.

## 6 Traceability: requirement → test

| Requirement | Tests |
|---|---|
| SRS-3.3-01 | TS-SEED (search index), MT-08 |
| SRS-4.1-01 | MT-02 |
| SRS-4.1-02 / 4.1-03 | TS-PAR (localiser), TS-SS (localiser), TS-LOC, MT-02 |
| SRS-4.8-01 / 4.8-02 | TS-PAR |
| SRS-4.10-01 | TS-SS (tamper check), MT-03 |
| SRS-4.10-02 | MT-01 |
| SRS-4.11-01 / 4.11-02 | TS-PAR (confidence levels), MT-02 |
| SRS-4.11-03, SS-05 | TS-SS (validation gate), TS-PAR (capped levels), TS-FIELD, MT-02 |
| SRS-5-01 to 5-03 | MT-02, MT-04, MT-05 |
| SRS-9-01, SRS-20-01 | TS-CON, MT-09 |
| SRS-10-01 | MT-04 |
| SRS-12-01 to 12-04 | TS-LIC, MT-07 |
| SRS-14-01 to 14-03 | MT-05, MT-06 |
| SRS-24-01 / 24-02, OFF-006 | TS-SEED |
| OFF-001, OFF-004, OFF-008 | Inspection of `AndroidManifest.xml` and `Db.java`; MT-01 |
| SS-01 to SS-04 | TS-SS |
| DEC-48 crop recognition | TS-CROP, MT-18 |
| SRS-B-10, DEC-52 on-phone self-study | TS-HEAD, TS-SEED (self-study table), MT-19 |
| DEC-53 species model | TS-SPECIES |
| BioGuard gap items 1–8 (GPI-DOC-11 §11) | MT-11 to MT-17, TS-LIC |
| HRS 16–20 | Inspection of firmware; TS-CON; hardware test in `proteus/README.md` (NC-05) |
| All other SRS items | Inspection (I) as given in GPI-DOC-01 |
