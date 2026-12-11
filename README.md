# GPI — Green Protection Intelligence

| | |
|---|---|
| **G — Green** | Sustainable agriculture and environmental protection |
| **P — Protection** | Pest, disease and weed management |
| **I — Intelligence** | AI identification, risk prediction and intelligent IPM planning |

**An offline, AI-assisted platform for integrated pest, disease and weed management.**

GPI is an offline crop-protection system made of:

- an Android app that identifies **pests, diseases and weeds**, predicts risk and plans control;
- a low-cost **Arduino sensor network** that feeds field conditions to the app over Bluetooth;
- the circuit boards and simulation for that hardware.

Everything works **without internet**: the database, identification, risk prediction and the sensor link all run on the phone. GPI does not use GPS and stores no location coordinates.

**Workflow:** Search → Detect → Predict → Control.

```
 camera / AI ─┐
 symptoms ────┼─► DETECT ─► PREDICT (rules, trap counts, variety reaction, weather) ─► CONTROL (IPM plan, treatments)
 sensors ─────┘                     ▲
                                    │ Bluetooth (HC-05)
              Arduino gateway ══ RS485 ══ sensor nodes (temperature, humidity, soil, light)
```

> **AI results are preliminary.** Every diagnosis from the camera, AI or field evidence is shown as an assessment. Uncertain cases go to an **expert-verification queue**. Treatment advice must follow the pesticide registrations and labels approved where it is used.

## Repository layout

| Folder | Contents | Start here |
|---|---|---|
| [`apk/`](apk/) | Android app (Java, min SDK 23). A ready-built APK is in `apk/release/`. | [apk/README.md](apk/README.md) |
| [`arduino/`](arduino/) | Arduino IDE sketches for the Nano **gateway** (HC-05 Bluetooth, RS485 Modbus master, RTC, microSD) and the **sensor node**. | Open `arduino/gpi_gateway/gpi_gateway.ino` or `arduino/gpi_node/gpi_node.ino` |
| [`pcb/`](pcb/) | Altium Designer workspace with the gateway and node projects and schematics. | Open `pcb/GPI_Sensor_Network.DsnWrk` |
| [`proteus/`](proteus/) | Proteus drawing kit for a simulation of 1 gateway + 2 nodes: step-by-step guide, parts, wiring table, simulation firmware, PC test console and test procedure. | [proteus/README.md](proteus/README.md) |
| [`QR/`](QR/) | **GPI License Generator**, a Windows desktop app built with Electron. It issues signed QR licences as `.bmp` files, each bound to one phone's Machine ID. The folder also holds the public halves of the development keys. | [QR/README.md](QR/README.md) |

## App features

- **Today:** the Home screen shows the current risk for the crops in use and the three most urgent things to do (overdue scouting, treatments due or to evaluate, harvest restrictions, alerts, expert reviews).
- **Organisms:** 400 that are present in the region (161 pests, 140 diseases, 99 weeds), with English and Chinese names, plus 31 tagged quarantine threats.
- **Hosts:** 69 hosts and 463 East Asian varieties in six groups: field crops, vegetables, fruits, trees, flowers and sericulture. Crops and varieties are shown with real, freely licensed photos and their credits; a variety without its own photo shows its crop's photo, labelled as representative.
- **Recognition:** photo + AI with symptom keys, host, and sensor context. Uncertain results are referred to an expert, who records a verdict and can export the case as a PDF with photos.
- **Field analysis:** leaf damage %, sticky-trap insect counting and weed cover, all done on the device.
- **Forecast and alerts:** disease and pest risk from weather and sensor data, screening counts and variety resistance.
- **Control:** an IPM plan of biological, cultural and chemical measures. Treatments go through the stages plan → apply → evaluate, with pre-harvest interval and efficacy.
- **Reports:** PDF and CSV exports of screenings, field measurements and treatments.
- **Sensors:** a Bluetooth gateway with up to 8 RS485 nodes, offline after pairing.
- **Interface language:** English or Simplified Chinese (简体中文). Switch it in Settings or with the button on the Home screen. Reference texts on pests, diseases and weeds stay in English, with Chinese names shown.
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

- **App:** builds with no lint errors, and the database upgrade path from earlier versions has been tested. The organism and variety data are curated but need review by local experts; see `apk/docs/DATA_REVIEW_NOTES.md`. The image analysis uses colour heuristics, and the AI models must be trained and validated for each crop.
- **Firmware:** compiles (the gateway uses 91 % of flash and 82 % of RAM), but has **not yet been tested on real boards**.
- **PCB:** the generated Altium files have **not yet been opened in Altium**. No board layout (`.PcbDoc`) exists yet. Review is required before ordering boards.
- **Proteus:** a drawing kit, not a ready `.pdsprj` (that closed format can only be created in Proteus). Drawing it once takes about 30 minutes.
- **Licences:** the keys are for development only. The private keys are not in this repository. Generate new production keys before distributing the app.
