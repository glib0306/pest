# GPI — Global Pest Intelligence

**An offline, AI-assisted platform for integrated pest, disease and weed management.**

GPI is an offline crop-protection system made of:

- an Android app that identifies **pests, diseases and weeds**, predicts risk and plans control;
- a low-cost **Arduino sensor network** that feeds field conditions to the app over Bluetooth;
- the circuit boards and simulation for that hardware.

Everything works **without internet**: the database, identification, risk prediction, the farm map and the sensor link all run on the phone. The farm map is drawn on a bird's-eye photo of each farm, so it needs no GPS, map tiles or network. GPI asks for no location permission: screenings and measurements are marked by tapping the spot on the farm photo.

**Workflow:** Search → Detect → Measure → Predict → Control.

```
 camera / AI ─┐
 symptoms ────┼─► DETECT ─► PREDICT (rules, trap counts, variety reaction, weather) ─► CONTROL (IPM plan, treatments)
 sensors ─────┘                     ▲
                                    │ Bluetooth (HC-05)
              Arduino gateway ══ RS485 ══ sensor nodes (temperature, humidity, soil, light)
```

> **Check before you act.** Every diagnosis from the camera, AI or field evidence is a ranked assessment; compare the identification keys before choosing. AI models not yet validated on real field photos never say "Likely". Treatment advice must follow the pesticide registrations and labels approved where it is used.

## Repository layout

| Folder | Contents | Start here |
|---|---|---|
| [`apk/`](apk/) | Android app (Java, min SDK 23). A ready-built APK is in `apk/release/`. | [apk/README.md](apk/README.md) |
| [`arduino/`](arduino/) | Arduino IDE sketches for the Nano **gateway** (HC-05 Bluetooth, RS485 Modbus master, RTC, microSD) and the **sensor node**. | Open `arduino/gpi_gateway/gpi_gateway.ino` or `arduino/gpi_node/gpi_node.ino` |
| [`pcb/`](pcb/) | Altium Designer workspace with the gateway and node projects and schematics. | Open `pcb/GPI_Sensor_Network.DsnWrk` |
| [`proteus/`](proteus/) | Proteus drawing kit for a simulation of 1 gateway + 2 nodes: step-by-step guide, parts, wiring table, simulation firmware, PC test console and test procedure. | [proteus/README.md](proteus/README.md) |
| [`self-study/`](self-study/) | Python project that trains and re-trains ("re-studies") the on-device AI models from labelled photos, including detections exported from the app, and exports them in the app's format. | [self-study/README.md](self-study/README.md) |
| [`docs/iso/`](docs/iso/) | ISO-structured project documents: requirements (ISO/IEC/IEEE 29148), design decisions and architecture (42010), quality (ISO/IEC 25010), tests (29119-3), AI management (ISO/IEC 42001), risks (ISO 31000), security (ISO/IEC 27001 Annex A), configuration and release, nonconformities. Aligned with the standards, not certified. | [docs/iso/README.md](docs/iso/README.md) |
| [`QR/`](QR/) | **GPI License Generator**, a Windows desktop app built with Electron. It issues signed QR licences as `.bmp` files, each bound to one phone's Machine ID. The folder also holds the public halves of the development keys. | [QR/README.md](QR/README.md) |

## App features

- **Today:** the Home screen shows the current risk for the crops in use and the three most urgent things to do (overdue scouting, treatments due or to evaluate, harvest restrictions, alerts).
- **Organisms:** 400 (161 pests, 140 diseases, 99 weeds) with English and Chinese names: 369 recorded in the region and 31 quarantine threats. 231 of them have a freely licensed reference photo with its credits (Wikimedia Commons, checked by eye). Your own **notes** on any entry, **search history**, **name suggestions** while typing, **voice search** and **read aloud** (using the phone's speech engines). Text selected or shared in another app can be searched with **Search in GPI**. Searches stay quick with 100,000 entries (tested on the emulator).
- **Hosts:** 69 hosts and 463 East Asian varieties in six groups: field crops, vegetables, fruits, trees, flowers and sericulture. Crops and varieties are shown with real, freely licensed photos and their credits; a variety without its own photo shows its crop's photo, labelled as representative.
- **Recognition:** photo + AI with symptom keys, host, and sensor context. The app first works out the **crop** (your choice, the photo's best crop answer marked "please check" unless it is Likely, your only licensed crop, or the last one used) and the **variety** (never from a photo), and shows where each came from. A leaf symptom alone, or the crop alone, never names an organism, and presence seen only by unvalidated models stays at "Possible". Every analysed photo is kept in the identification history; long lists have a search box. The chosen result leads straight to **measuring** the damage or trap count, then to **Predict** and **Control** for the same crop, organism and field. An optional ☀ lighting correction helps with dark or tinted photos.
- **On-device AI:** a **species recogniser** for 163 pests, diseases and weeds (trained on freely licensed iNaturalist photos, 48.5 % right on photos of unseen observers, so only a suggestion) and two MobileNetV3 models run with TensorFlow Lite: a **crop recogniser** (21 crops, other plant, not a plant) and a **leaf-symptom model** (healthy, yellowing, spots, powdery coating, holes, not a leaf). The built-in **GPI Lite** engine runs models in plain Java. Species classifiers and improved models are trained with [`self-study/`](self-study/) and copied to the phone.
- **Teach GPI (self-study on the phone):** add your own photos of the pests, diseases and weeds you meet (gallery, camera, or identifications where you chose the organism) and train your own model on the phone, without internet. A pretrained ImageNet MobileNetV3-Large is bundled as a frozen feature extractor; the phone trains only a small classifier on top, shows how it does on photos kept aside, and installs it as "My organisms". Its answers stay at "Possible", because they are measured against your own labels.
- **Field analysis:** leaf damage %, sticky-trap insect counting, weed cover, and **incidence and McKinney severity index** from graded plant counts; all feed the forecast.
- **Farms, fields and plots:** a farm has fields and greenhouses, and a field can have **plots**; a record can be made on a whole field or on one plot, and a plot's records count for its field and farm.
- **Farm map (GIS):** fields drawn as polygons on a bird's-eye photo of the farm, coloured by pest pressure, risk forecast, crop or treatments; a 3D view stands each field on the photo as a block whose height shows the layer (rotate, tilt, zoom); a sample farm picture to try it; GeoJSON export for QGIS.
- **Forecast and alerts:** disease and pest risk from weather and sensor data, screening counts and variety resistance.
- **Signed update packages:** licence revocations, national product registrations (with pollinator risk), library updates and documented resistance cases (HRAC, FRAC, IRAC), made with the QR generator and checked against the app's keys.
- **Control:** an IPM plan of biological, cultural and chemical measures. Treatments go through the stages plan → apply → evaluate, with pre-harvest interval and efficacy.
- **Reports:** PDF and CSV exports of screenings, field measurements and treatments.
- **Sensors:** a Bluetooth gateway with up to 8 RS485 nodes, offline after pairing.
- **Learning:** the Library opens training PDFs and videos offline and remembers how far you got.
- **Interface:** English or Simplified Chinese (简体中文), four text sizes, light, dark or **high-contrast** theme (text contrast at least 4.5:1, and 7:1 in high contrast), screens that turn with the phone, and the **user guide inside the app** (More → Help · user guide). Reference texts on pests, diseases and weeds stay in English, with Chinese names shown.
- **Licensing:** each variety is unlocked by a signed QR licence made for one phone's Machine ID. Import the `.bmp` licence file, or scan the code with the camera.

## Quick start

**App:** install `apk/release/GPI-1.4.0-debug.apk`. This debug build unlocks every variety.

To build it yourself:

```
cd apk
set JAVA_HOME=C:\Program Files\Android\Android Studio\jre
gradlew.bat assembleDebug --offline
```

**Hardware:**
1. Open `arduino/gpi_gateway/gpi_gateway.ino` in the Arduino IDE (board: Arduino Nano) and upload it to the gateway; upload `arduino/gpi_node/gpi_node.ino` to each node. Open the PROG jumper while uploading. Libraries: AltSoftSerial, RTClib, DHT sensor library and BH1750 (SD, SPI, Wire and EEPROM come with the IDE).
2. Set each node's address with its DIP switch.
3. Pair the phone with `GPI-GW-xxxx`.
4. In the app, open **Sensors → Connect gateway**.

**Without hardware:** follow [proteus/README.md](proteus/README.md) to draw and run the simulation, or run `python proteus/tools/gpi_console.py --selftest` to check the protocol code.

## Status and limitations

- **App:** builds with no lint errors (11 warnings, each accepted with its reason), and the database upgrade path from earlier versions has been tested. Automated tests: 106 JVM unit tests, 22 device tests (database, update packages, backup, plots, shared text, suggestions), a 100,000-entry scale test, and a walk that opens all 36 screens in English, Chinese and high contrast. The device tests ran on one emulator only; landscape could not be checked, because that emulator keeps its display in portrait (`apk/README.md`, GPI-DOC-05). The organism and variety data are curated but need review by local experts; see `apk/docs/DATA_REVIEW_NOTES.md`. The image measurements use colour heuristics. Both AI models were trained on freely licensed Wikimedia Commons photos, with labels checked by eye, and neither has passed field validation:
  - **Leaf symptoms:** trained on 319 photos; 81.7 % on 109 held-back Commons photos and 63.4 % on an independent 41-photo set. The app shows at most "Possible".
  - **Crop recognition (v1.1.0, 21 crops):** 63.8 % on 221 held-back photos overall, but 96.5 % right when it says "Likely" (56 of 58). A photo always fills in its best crop answer (DEC-54); below "Likely" it is marked "please check", because only about half of those answers (85 of 163) were right. The user confirms or changes it in one tap. On the 187 photos used for v1.0.1 (15 crops) it scores 67.9 % against 67.4 %. Mulberry (0 of 4), tomato, maize, pepper and apple are the weakest; the six crops added in v1.1 have only 4–6 test photos each.

  Both should be re-studied with labelled field photos, and species classifiers trained for each crop. Text-to-speech and voice search work offline only where the phone has the voice or language pack installed. The features added since 2026-12-14 have been tried on the emulator only, not yet on a phone (GPI-DOC-10 NC-04).
- **Firmware:** compiles (the gateway uses 91 % of flash and 82 % of RAM), but has **not yet been tested on real boards**.
- **PCB:** the generated Altium files have **not yet been opened in Altium**. No board layout (`.PcbDoc`) exists yet. Review is required before ordering boards.
- **Proteus:** a drawing kit, not a ready `.pdsprj` (that closed format can only be created in Proteus). Drawing it once takes about 30 minutes.
- **Licences:** the keys are for development only. The private keys are not in this repository. Generate new production keys before distributing the app.
