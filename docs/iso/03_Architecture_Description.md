# GPI-DOC-03 Architecture description

| Field | Value |
|---|---|
| Document ID | GPI-DOC-03 |
| Version | 1.0 |
| Status | Released |
| Date | 2026-12-13 |
| Standard followed | ISO/IEC/IEEE 42010:2022 |

## 1 Identification and overview

**System of interest:** GPI, an offline plant protection system. It consists of an Android app, an optional sensor network, a desktop licence generator and a Python AI training project. Its requirements are in GPI-DOC-01 and its decisions in GPI-DOC-02.

## 2 Stakeholders and concerns

| Stakeholder | Concerns | Addressed by view |
|---|---|---|
| Farmer, scout | Works without network; fast; understandable advice; data is mine | Context, Deployment |
| Plant protection specialist | Correct reference data; AI is not over-trusted; labels checked before training | AI, Data |
| Licence administrator | Licences cannot be forged; key rotation | Security |
| Developer, data scientist | Phone and training give identical results; models can be retrained and shipped | AI, Development |
| Hardware engineer | Simple wiring; robust protocol | Deployment, Interface |
| Project lead | Privacy, legal responsibility for pesticide advice | Security, Data |

## 3 Viewpoints used

| Viewpoint | Model kinds | Concerns framed |
|---|---|---|
| Context | Context diagram | Scope, external actors, offline boundary |
| Logical | Package diagram, responsibilities | Modularity, maintainability |
| Data | Table groups, data flows | Ownership, privacy, migration |
| AI | Pipeline diagram, parity rules | Correctness, transparency, retraining |
| Deployment and interface | Node diagram, protocols | Hardware, communication |
| Security | Trust boundaries, key handling | Licensing, confidentiality |

## 4 Context view

```mermaid
flowchart LR
  U[Farmer / scout] -->|uses| APP[GPI Android app]
  APP <-->|Bluetooth SPP, JSON lines + CRC| GW[Sensor gateway<br/>Arduino Nano]
  GW <-->|RS485 Modbus RTU| N[Sensor nodes 1-8]
  ADM[Licence administrator] -->|QR / .bmp| APP
  ADM --- GEN[QR licence generator<br/>Electron, offline]
  DS[Data scientist] --- SS[self-study<br/>Python]
  SS -->|model folder by USB/SD<br/>or bundled in APK| APP
  APP -->|CSV, PDF, backup, detections export| FILES[(Local files)]
  FILES -->|import-gpi| SS
```

There is no network connection anywhere in the system (OFF-001 to OFF-010). Files move between components only when a user copies them.

## 5 Logical view (Android app)

| Package | Responsibility | Main classes |
|---|---|---|
| `com.gpi.app` | 34 screens (Activities) | `MainActivity`, `IdentifyActivity`, `ScreeningActivity`, … |
| `ai` | Image processing, GPI Lite engine, localiser, model registry, confidence | `GpiLiteFeatures`, `GpiLiteNet`, `GpiLiteModel`, `GpiLiteLocator`, `ModelRegistry`, `Confidence`, `ImageTools`, `ImageAnalysis` |
| `logic` | Detection fusion, risk, assessment, planning, reports | `DetectEngine`, `RiskEngine`, `Assessment`, `TodayPlanner`, `ReportBuilder` |
| `core` | Database, seed merge, crypto, settings, paths, i18n, UI kit | `Db`, `Seed`, `Crypto`, `Crc16`, `Prefs`, `Paths`, `I18n`, `Ui`, `BaseActivity` |
| `bt` | Gateway link and calibration | `GatewayLink`, `Calib` |
| `license` | Licence codec, checks, QR reading | `LicenseCodec`, `LicenseManager`, `QrUtil` |
| `widget` | Custom views | `CropImageView`, `GaugeView`, `LineChartView` |

**Design rules:**
- `ai/GpiLiteFeatures`, `GpiLiteNet` and `GpiLiteLocator` use no Android classes, so they can be tested on a desktop JVM.
- Screens call `logic` and `ai`; `logic` does not depend on screens.

## 6 Data view

- **Phone database** `gpi.db`, schema v6 (`core/Db.java`). It has three table groups:
  - **Reference data**, delivered in `assets/db/gpi_seed.db` and merged by `Seed` when the seed label changes: crops, varieties, organisms, names, hosts, symptoms, life cycle, control methods, prediction rules, sources, knowledge documents, and FTS4 search tables.
  - **User data**, never touched by the merge: fields, screenings, counts, measurements, treatments, predictions, sensor readings and calibrations, AI inference history, alerts, the audit log.
  - **System data**: AI model registry, licences, settings, the sync queue.
- **Migration:** one step per schema version, never dropping user tables (SRS-24-01).
- **Leaving the device:** data leaves only through files the user exports (encrypted backup, CSV, PDF, exchange file).

## 7 AI view

```mermaid
flowchart LR
  P[Photo] --> S[Scale ≤ 2048 px] --> F[Features gpi-feat-v2<br/>64 numbers: 64×64 + 128×128 box grids]
  F --> M[GPI Lite model<br/>MLP / ensemble mean]
  M --> C[Confidence: Likely / Possible / Unknown]
  P --> W[Working image ≤ 640 px] --> SW[Windows 1/2 and 1/3 of short side, 50% overlap]
  SW --> F2[Features per window] --> M2[Same model] --> NMS[Merge: IoU > 0.3 or 60% inside → drop; ≤ 6 regions]
  C --> DE[DetectEngine evidence fusion]
  NMS --> UI[Boxes on the photo]
  DE --> R[Ranked candidates → user choice]
  R --> M[Measure damage / trap count]
  M --> P[Predict risk → Control]
```

**Parity.** The phone (Java) and the training project (Python) implement the same specification, `self-study/docs/FEATURES.md`. Features match to below 1e-9, probabilities to below 1e-6, and localiser windows and boxes exactly. `self-study/tests/test_parity.py` checks this on every change.

**Life cycle.** The AI life cycle (train → evaluate → bundle or copy → verify checksum → activate → use and measure → import → re-study) is described in GPI-DOC-06.

## 8 Deployment and interface view

| Node | Software | Interfaces |
|---|---|---|
| Android phone (API 23+) | GPI app 1.4.0 | Bluetooth SPP (optional), file system, system camera app |
| Gateway (Arduino Nano, HC-05, DHT22, soil, LDR, DS3231, microSD) | `gpi_gateway` 1.0.0 | Bluetooth 9600 baud JSON lines with CRC-16/CCITT-FALSE; RS485 Modbus RTU master |
| Node (Arduino Nano, DHT22, soil, LDR, DIP address) | `gpi_node` | RS485 Modbus RTU slave, function 0x04, registers 0–6 |
| Administrator PC | QR generator (Electron 22) | Writes `.bmp` + `.txt` licences |
| Data scientist PC | `self-study` (Python 3.7+, Pillow, optional numpy) | Reads exported photos and CSV; writes model folders |

**Bluetooth messages:**
- Gateway → phone: `rd`, `hb`, `ns`, `info`, `ack`, `err`.
- Phone → gateway: `info`, `set_time`, `set_interval`, `scan_nodes`, `get_hist`.

## 9 Security view

- **Trust boundary 1, licence issuing.** The private RSA key exists only on the administrator's PC. It is gitignored and never in the APK. The app holds public keys 1 and 2 (DEC-26, DEC-31).
- **Trust boundary 2, data leaving the phone.** Backups are encrypted (AES-256-GCM, DEC-16). CSV and PDF exports are plain by design; the user is responsible for them.
- **Trust boundary 3, models entering the phone.** The SHA-256 checksum and a load test are required before activation. A tampered model is rejected (SRS-4.10-01).
- **Permissions:** Bluetooth only. There is no network, camera or location permission.

The controls are listed in GPI-DOC-08 and the risks in GPI-DOC-07.

## 10 Correspondences and rationale

- Every view element traces to requirements (GPI-DOC-01, *Trace* column) and decisions (GPI-DOC-02).
- **Known gaps** are tracked in GPI-DOC-10:
  - firmware not yet tested on real boards;
  - PCB layout not yet made;
  - Proteus project to be drawn from the kit.
