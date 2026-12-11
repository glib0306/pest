# GPI — Design Decisions Baseline

**Project:** Global Pest Intelligence (GPI)
**Applies to:** SRS & HRS v1.0
**Date:** 2026-12-10
**Status:** Proposed. These decisions fill gaps and settle ambiguities in SRS/HRS v1.0. Where a decision conflicts with the SRS/HRS, the decision applies until the spec is revised.

---

## 1. Hardware

### DEC-01 Gateway pin map (replaces HRS §19, Gateway)

| Pin | Function | Reason |
|---|---|---|
| D0 / D1 | MAX485 RO / DI (hardware UART) | The gateway is the RS485 master, so this link needs exact timing |
| D3 | Status LED | D13 is used by SPI |
| D4 | MAX485 DE/RE | Unchanged |
| D5 | DHT22 DATA | Unchanged |
| D8 | HC-05 TX → Nano RX (AltSoftSerial) | Replaces SoftwareSerial on D10/D11 |
| D9 | Nano TX → voltage divider → HC-05 RX (AltSoftSerial) | Brings 5 V down to 3.3 V |
| D10–D13 | microSD (SPI: CS, MOSI, MISO, SCK) | Stores readings while no phone is connected |
| A0 | Capacitive soil sensor | Unchanged |
| A1 | LDR (voltage divider) | Unchanged |
| A4 / A5 | I2C: DS3231 real-time clock, optional BH1750 lux sensor | Timestamps and optional real lux readings |
| JP1 | "PROG" jumper in the MAX485 RO → D0 line | Open it to upload firmware over USB |

AltSoftSerial uses Timer1, so PWM on D10 is not available. D10 is used only as a plain chip-select pin. The RAM budget (SD library + AltSoftSerial + message buffers within 2 KB) must be measured in Phase 11.

### DEC-02 Remote node pin map (extends HRS §19, Remote Node)

| Pin | Function |
|---|---|
| D0 / D1 | MAX485 RO / DI |
| D4 | MAX485 DE/RE |
| D5 | DHT22 DATA |
| D6, D7, D8 | 3-bit DIP switch: node address = DIP value + 1 (addresses 1–8) |
| D13 | Status LED |
| A0 | Capacitive soil sensor |
| A1 | LDR |
| JP1 | "PROG" jumper in the MAX485 RO → D0 line |

### DEC-03 Firmware builds
There are two builds only: **gateway** and **node**. Configuration A (standalone) is the gateway build with no nodes attached.

### DEC-04 Network size
Firmware and protocol support 8 nodes. Hardware is tested first with 1 gateway and 2 nodes, then with 8 nodes. Modbus allows up to 247 addresses later.

### DEC-05 RS485 protocol
- Modbus RTU, 9600 baud, 8N1, CRC-16.
- Gateway = master. Nodes = slaves at addresses 1–8.
- Function 0x04 (read input registers):

| Register | Content |
|---|---|
| 0 | Temperature × 10 (°C) |
| 1 | Relative humidity × 10 (%) |
| 2 | Soil sensor raw ADC |
| 3 | LDR raw ADC |
| 4 | Status bits (sensor faults) |
| 5 | Firmware version |
| 6 | Uptime (minutes) |

- Each request times out after 200 ms and is retried up to 3 times.
- A node is marked **OFFLINE** after 3 polling cycles in a row with no answer. A sensor fault sets a status bit and never stops the node from answering.

### DEC-06 Sensor values and calibration
- Firmware sends **raw** values. The app applies calibration (`sensor_calibrations`) and stores raw and calibrated values separately.
- DHT22: already in physical units. The app can apply an offset.
- Soil: two-point calibration (dry air / water), shown as "relative moisture %".
- LDR: shown only as a "relative light index". It is never labelled as lux.
- BH1750 (optional): real lux.

### DEC-07 Timing
- The gateway polls nodes every 60 s (configurable from 10 to 3600 s).
- Readings are logged to microSD every 5 min (configurable).
- The DHT22 is never read more than once every 2 s.

### DEC-08 Power
- Bench prototype: regulated 5 V, as in HRS §23.
- Field: 12 V DC sent down the bus cable (4 wires: A, B, +12 V, GND), with a 5 V regulator on each board.
- Protection on each board:
  - Schottky diode or P-MOSFET for reverse polarity.
  - 500 mA polyfuse.
  - SMBJ15A TVS diode on the power input.
  - SM712 on RS485 A/B.
- 120 Ω termination by jumper at both ends of the bus. Biasing resistors on the gateway only.

### DEC-09 Validated limits and environment
- Bus length up to 100 m at 9600 baud.
- Enclosure rated IP65 with cable glands. Operating range −10 to +50 °C.
- The DHT22 is mounted in a vented radiation shield, outside the sealed enclosure.
- Field power: mains 12 V adapter for now. 12 V solar with a battery is a future option.

### DEC-10 Phase order
Proteus simulation (Phase 15) moves ahead of PCB design (Phase 14).

---

## 2. Bluetooth protocol (gateway ↔ phone)

### DEC-11 Message format
- One JSON object per line, ending with `\n`. Each line is at most 128 bytes and carries a sequence number `q` and a CRC-16 field `c`.
- **Gateway → phone:**

| `t` | Meaning |
|---|---|
| `rd` | Sensor reading (gateway or node) |
| `hb` | Heartbeat, every 10 s |
| `ns` | Node status change (online/offline) |
| `err` | Error report |

- **Phone → gateway:** `info`, `set_time`, `set_interval`, `scan_nodes`, `get_hist{from}`.
- Every command is answered. The app retries a command up to 3 times.
- Example reading: `{"t":"rd","q":17,"n":2,"ts":1765360000,"T":253,"H":612,"S":512,"L":780,"st":0,"c":"A1F3"}`

### DEC-12 Gateway identity and time
- Each gateway has a serial number stored in EEPROM and the Bluetooth name `GPI-GW-xxxx`.
- The default HC-05 PIN (1234) is changed when the device is set up.
- On every connection the phone sets the DS3231 clock, then downloads missed readings with `get_hist`.

---

## 3. Android application

### DEC-13 Toolchain and target devices
- JDK 8, Android Studio 3.4.2, Gradle 5.4.1, AGP 3.4.0, as in the SRS.
- compileSdk 28, targetSdk 28, minSdk 23.
- The APK is installed directly from USB or SD card. Google Play is not supported with this toolchain.
- Baseline phone: Android 8+, 3 GB RAM, 64-bit ARM, 2 GB free storage, a rear camera with autofocus.

### DEC-14 Libraries

| Need | Choice |
|---|---|
| Camera | Camera2 API |
| Database | SQLiteOpenHelper. FTS4 for full-text search (FTS5 is not available on every device) |
| AI runtime | TensorFlow Lite 2.x. The exact version is fixed after a compatibility test, including on a 16 KB page-size device |
| QR scan / generate | ZXing core + zxing-android-embedded 3.6.0 |
| Offline maps | osmdroid with MBTiles files |
| Charts | MPAndroidChart 3.1.0 |
| PDF reports | android.graphics.pdf.PdfDocument |

### DEC-15 Local users and roles
- Roles: **Admin**, **Agronomist**, **Field User**, **Viewer**.
- Each user signs in with a PIN, stored hashed with PBKDF2.
- Role changes are recorded in the audit history.

### DEC-16 Data protection
- The database relies on Android's app sandbox and is not encrypted.
- Backups are encrypted with AES-256 and a user password.
- License data is protected by its digital signatures.

### DEC-17 `sync_queue`
Redefined as an **offline data-exchange queue**. Records are exported into signed files and moved by USB or SD card between devices (for example, field user → supervisor). It never talks to a server.

### DEC-18 Storage and localisation
- Photos are saved as JPEG, at most 1600 px on the long side.
- Times are stored in UTC and values in metric units. Conversion happens only on screen.
- All text lives in string resources. English is the first language; other languages are added as translation packs.

### DEC-19 Performance targets (baseline phone)

| Operation | Target |
|---|---|
| Classification | ≤ 1.5 s |
| Object detection | ≤ 3 s |
| Search across 10,000 records | ≤ 500 ms |
| Cold start | ≤ 3 s |

---

## 4. Artificial intelligence

### DEC-20 Confidence rules

| Condition | Shown as |
|---|---|
| Top result ≥ 0.80 and at least 0.20 ahead of the second | **Likely** |
| Top result 0.50–0.80 | **Possible, please verify** |
| Top result < 0.50, or "other" class wins | **Unknown**, and the user is sent to manual identification |

- Each model includes an "other / not a pest" class.
- The thresholds are stored in each model's metadata and tuned on its validation data.

### DEC-21 Reading of SRS §4.4
The leaf model sorts images into four groups: **pest damage**, **disease-like**, **nutrient-like**, or **uncertain**. When the evidence is weak it says so. It never states a diagnosis it can't support.

### DEC-22 Simplifications for version 1
- **Model 04 (similar species):** the classifier's top results plus a curated list of easily-confused pairs from the database. No separate neural network.
- **Model 05 (risk prediction):** rules from published research, per pest (degree-day accumulation, humidity windows, action thresholds). Machine learning is added later, once validated local data exists. "Confidence" is reported as a data-quality score.
- **Model 06 (knowledge assistant):** FTS4 search over indexed local documents. No language model in version 1.

### DEC-23 Models and licensing
- Classification: MobileNetV3 or EfficientNet-Lite0, 224×224, INT8.
- Detection: SSD-MobileNet or EfficientDet-Lite0, 320×320, INT8.
- All of these are Apache-2.0 licensed.
- **Do not use Ultralytics YOLO:** its AGPL license would force the app to be open-sourced.
- Training images must have licenses that allow commercial use. Each image's source and license is recorded in `ai_datasets`.

### DEC-24 Species claims
The first release names only a validated starting set: about 50 pests across the listed crops. "Worldwide recognition" stays in the vision statement only.

---

## 5. Licensing

### DEC-25 QR format
```
GPI1:<Base64( payload || signature )>
```
- **Payload:** compact binary. It holds the format version, key ID, license ID, type, owner, category, crop, variety IDs (4 bytes each), module bitmask, jurisdiction, issue date, expiry date and device limit.
- **Signature:** RSA-2048, SHA256withRSA, over the payload.
- QR error-correction level M, byte mode.
- Up to 100 varieties per QR. Larger licenses are delivered as a signed `.gpilic` file by USB or SD card.

### DEC-26 Device activation
1. The user scans the license QR. The app verifies the signature, then the expiry date and the revocation list.
2. The app shows an **activation-request QR** containing the license ID and SHA-256(ANDROID_ID + app ID).
3. The Studio checks the device limit, records the device in `license_devices`, and returns a signed **activation QR**.
4. The app verifies the activation QR offline and stores it.

### DEC-27 Clock tampering
The app stores the latest time it has ever seen, from the phone clock, the gateway clock and package creation dates. If the current time is more than 24 h earlier than that, licensed modules become read-only until the time is corrected.

### DEC-28 Revocation
The Studio issues a signed revocation list. It is included in every offline update package and can also be imported on its own.

### DEC-29 Expiry
Licensed modules are locked. The user's own data can always be viewed and exported.

### DEC-30 Free vs. licensed modules (a business default you can change)
- **Free:** pest encyclopedia, pest search, AI identification, data export, settings, about.
- **Licensed:** variety-specific data, screening, prediction, sensor monitoring, reports, maps.

### DEC-31 Key management
- The private key is kept in a password-protected PKCS#12 keystore on an offline Studio PC.
- Backups of the key go on two encrypted USB drives, stored apart.
- Each license carries a key ID. The APK holds the current and the next public key, so keys can be rotated.
- Package-signing keys are separate from license-signing keys.
- The APK is obfuscated with R8 and checks its own signing certificate when it starts.

---

## 6. Data and content

### DEC-32 Update packages (`.gpipkg`)
- A ZIP containing `manifest.json` (id, type, version, creation date, minimum app version, SHA-256 per file) and `signature.sig` (RSA signature over the manifest).
- Package types: knowledge, AI model, map, variety, license, scientific reference, revocation list.
- **Install order:** verify the signature, verify the checksums, check compatibility, back up the database, then migrate inside one transaction. If any step fails, everything is rolled back.

### DEC-33 Content sources
- **GBIF, iNaturalist (CC-licensed only), OpenStreetMap:** stored with attribution. The OSM attribution is shown on the map.
- **CABI, EPPO:** stored as citations only, unless their content is licensed for this use.
- Every record carries its source (`data_sources`) and its geographic scope.

### DEC-34 Pesticide products
- Shown only from an imported national registration package for the user's country.
- Without one, the app shows only the type of active ingredient and "consult local registration".
- The app never shows doses that are not in the imported registration data.

### DEC-35 Sericulture
- Silkworm (*Bombyx mori*) races, hybrids and egg batches are **hosts**, not pests.
- Pests of silkworms include the uzi fly (*Exorista bombycis*), dermestid beetles, ants and rodents.
- The encyclopedia gains a **"silkworm disease"** category: pebrine, grasserie, flacherie, muscardine.
- Mulberry pests sit under the mulberry crop.

---

## 7. Summary of changes to SRS / HRS v1.0

| Area | Change |
|---|---|
| HRS §19 | Gateway HC-05 moved from D10/D11 to D8/D9 (AltSoftSerial). Added microSD, DS3231 clock, status LED, DIP address switch, PROG jumper |
| HRS §20 | RS485 protocol defined as Modbus RTU |
| HRS §23 | 12 V supply on the bus for field deployment, regulated to 5 V on each board |
| SRS §4.4 | Requirement reworded to "report uncertainty" |
| SRS §4.5–4.7 | Version 1 uses rules and search instead of extra neural networks |
| SRS §24 | `sync_queue` redefined as an offline exchange queue |
| SRS §26 | Phases 14 and 15 swapped |
