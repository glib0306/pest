# GPI field sensors: Arduino firmware

This folder holds the firmware for the sensor network used by the GPI app (Sensors / Device Integration module):

```
 phone (GPI app) ))) Bluetooth SPP ))) GATEWAY (Nano + HC-05) ══ RS485 / Modbus RTU ══ NODE 1 ══ NODE 2 … NODE 8
                                       DHT22 · soil · LDR · RTC · microSD               DHT22 · soil · LDR
```

| Sketch | Board | What it does |
|---|---|---|
| `gpi_gateway/` | Arduino Nano (ATmega328P, 16 MHz) | Reads its own sensors and polls up to 8 nodes over Modbus. Sends JSON lines to the phone through the HC-05, accepts commands, and logs to microSD every 5 min. Keeps time with the DS3231. |
| `gpi_node/` | Arduino Nano | Modbus RTU slave. Its address (1–8) is set by the DIP switch. Serves 7 input registers. |
| `firmware/` | — | Prebuilt `.hex` files for both sketches, version 1.0.0. |
| `tools/gpi_console.py` | PC | Terminal that speaks the app's protocol over a COM port: an HC-05, a USB-serial adapter, or a Proteus COMPIM. |

The circuit boards are in `pcb/` and the simulation is in `proteus/`.

## Wiring

**Gateway (DEC-01):**

| Nano | Connects to |
|---|---|
| D0 / D1 | MAX485 RO (through the PROG jumper) / DI |
| D3 | status LED (1k) |
| D4 | MAX485 DE + /RE |
| D5 | DHT22 data (10k pull-up) |
| D8 | HC-05 **TXD** |
| D9 | 1k → HC-05 **RXD** → 2k2 → GND (5 V to 3.3 V divider) |
| D10 / D11 / D12 / D13 | microSD CS / MOSI / MISO / SCK |
| A0 | capacitive soil sensor AOUT |
| A1 | LDR divider (LDR to 5 V, 10k to GND) |
| A4 / A5 | I2C SDA / SCL: DS3231 (and optional BH1750) |

**Node (DEC-02):**

| Nano | Connects to |
|---|---|
| D0 / D1 / D4 | MAX485 RO / DI / DE + /RE |
| D5 | DHT22 |
| D6 / D7 / D8 | DIP switch bits 0 / 1 / 2 to GND (ON = 1). Address = value + 1. |
| D13 | LED |
| A0 / A1 | soil / LDR |

**Bus wiring:**
- Connect A to A and B to B at every board; also run +12 V and GND along the cable.
- Close the 120 Ω termination jumper **only on the gateway and the last node**.
- The gateway alone carries the bias resistors.

## Uploading

The hardware serial port (D0/D1) is shared with the RS485 transceiver. **Open the PROG jumper (JP1) before uploading** over USB, and close it again afterwards.

**Arduino IDE 2.x:**
1. Install these libraries with the Library Manager:
   - **AltSoftSerial** (Paul Stoffregen)
   - **DHT sensor library** + **Adafruit Unified Sensor** (Adafruit)
   - **RTClib** (Adafruit)
   - **SD** (Arduino)
   - **BH1750** (Christopher Laws), only if `GPI_USE_BH1750` is 1
2. Set Board to "Arduino Nano" and Processor to "ATmega328P". For older clones, choose "ATmega328P (Old Bootloader)".

**arduino-cli:**

```
arduino-cli core install arduino:avr
arduino-cli lib install AltSoftSerial "DHT sensor library" "Adafruit Unified Sensor" RTClib SD BH1750
arduino-cli compile -b arduino:avr:nano --output-dir firmware gpi_gateway
arduino-cli compile -b arduino:avr:nano --output-dir firmware gpi_node
arduino-cli upload  -b arduino:avr:nano -p COM5 gpi_gateway        # or :cpu=atmega328old
```

**Simulation build** (no SD card, 10 s poll), used by `proteus/`:

```
arduino-cli compile -b arduino:avr:nano --build-property "compiler.cpp.extra_flags=-DGPI_SIM" --output-dir ../proteus/firmware gpi_gateway
```

**Compile results with arduino-cli 1.6.0 and arduino:avr:**

| Build | Flash | RAM |
|---|---|---|
| Gateway | 28 446 B (92 %) | 1 702 B (83 %) |
| Gateway SIM | 54 % | 50 % |
| Node | 17 % | 12 % |

The gateway leaves about 345 B of RAM for the stack, mostly because the SD library needs a 512 B buffer. It reports its live free RAM in the `fr` field of `info`; this should stay above 250. To make room for a new feature, set `GPI_USE_SD 0` or shorten the message buffers in `config.h`.

## HC-05 setup (once per gateway, DEC-12)

1. Hold the HC-05 button (KEY/EN pin high) while powering it up. The LED blinks slowly, every 2 s, which means AT mode at **38400 baud**.
2. Connect it to a USB-serial adapter (3.3 V logic on RXD) and send these commands, ending each line with CR LF:
   ```
   AT                      -> OK
   AT+NAME=GPI-GW-1A2B     (use the GW serial reported by "info", e.g. GW-1A2B)
   AT+PSWD="4826"          (change the default 1234; older firmware: AT+PSWD=4826)
   AT+UART=9600,0,0
   AT+ROLE=0               (slave)
   ```
3. Power-cycle it. Pair the phone with `GPI-GW-xxxx` and connect from the app via **Sensors → Connect gateway**.

## Settings (`gpi_gateway/config.h`)

| Define | Default | Meaning |
|---|---|---|
| `GPI_POLL_DEFAULT_S` | 60 | Poll interval in seconds. The phone can change it with `set_interval` (10–3600); the value is kept in EEPROM. |
| `GPI_HB_MS` | 10000 | Heartbeat period |
| `GPI_LOG_MS` | 300000 | SD logging period (5 min) |
| `GPI_MAX_NODES` | 8 | Node addresses 1–8 |
| `GPI_MODBUS_TIMEOUT_MS` | 200 | Per try; 3 tries per poll. A node goes OFFLINE after 3 missed cycles. |
| `GPI_USE_SD` / `GPI_USE_BH1750` | 1 / 0 | Optional hardware |
| `GPI_USE_WDT` | 1 | Watchdog: 8 s on the gateway, 2 s on the node (`-DGPI_USE_WDT=0` to turn off). On clones with the old bootloader a watchdog reset can leave the board stuck until power is cycled. That is no worse than the hang it replaces, but use the new bootloader where you can. |
| `GPI_SIM` | (unset) | Proteus build |

**Robustness built into the firmware:**
- **Bus timing.** The gateway waits for 3.5 characters of bus silence (4 ms) before each Modbus request, so a node's answer and the next request never merge into one frame.
- **Request checks.** Nodes accept only well-formed 8-byte requests. They also reject register ranges that would wrap past register 6.
- **Commands during polling.** The phone's commands are handled while the bus is being polled. `scan_nodes` and `get_hist` are acknowledged at once and then run after the current poll.
- **Card and clock recovery.**
  - A failed or removed SD card is retried at every log interval.
  - An RTC that returns an implausible time is treated as unset.
  - The I2C bus has a 25 ms timeout, so a stuck bus cannot hang the gateway.
- **Timers.** All timers are safe when `millis()` rolls over (after 49 days).
- **CRCs.** Both use avr-libc's `<util/crc16.h>` routines, which give the same values as the bitwise code and need no lookup table.

## Protocols

**Bus (DEC-05):** Modbus RTU, 9600 8N1, function **0x04** (read input registers), registers 0–6:

| Reg | Content |
|---|---|
| 0 | T × 10 (°C) |
| 1 | RH × 10 (%) |
| 2 | soil raw ADC |
| 3 | LDR raw ADC |
| 4 | status bits |
| 5 | firmware version |
| 6 | uptime in minutes |

Example request to node 1: `01 04 00 00 00 07 B1 C8`.

**Phone link (DEC-11):** one JSON object per line, 128 bytes at most. Each line carries a sequence number `q` and, last, `"c":"XXXX"`. That is a CRC-16/CCITT-FALSE over every byte before `,"c":"`.

**Gateway → phone:**

| Message | Meaning |
|---|---|
| `{"t":"rd","q":17,"n":2,"ts":1765360000,"T":253,"H":612,"S":512,"L":780,"st":0,"c":"…"}` | Reading. `n` 0 = the gateway itself. `T`/`H` are left out when the DHT fails. `"h":1` = replayed from SD. |
| `{"t":"ns","n":2,"on":0}` | Node online / offline |
| `{"t":"hb","ts":…,"up":…,"on":2,"st":0}` | Heartbeat |
| `{"t":"info","gw":"GW-1A2B","fw":"1.0.0","iv":60,"nodes":2,"rtc":1,"sd":1,"fr":360}` | Gateway information |
| `{"t":"ack","r":<q>,"ok":1}` | Command acknowledged. With `ok:0`, `e` gives the reason: 3 = bad value, 4 = unknown command. |
| `{"t":"err","e":1\|2,"m":"no crc"\|"bad crc"}` | Bad line received |

**Phone → gateway:**
- `info`
- `set_time{ts}`
- `set_interval{s}`
- `scan_nodes`
- `get_hist{from}`: replays SD lines from Unix time `from`, at most 500 lines from the last 30 days.

**Status bits (`st`):**

| Bit | Name | Meaning |
|---|---|---|
| 1 | DHT | DHT22 read failed |
| 2 | SOIL | soil sensor open or shorted |
| 4 | LDR | LDR open or shorted |
| 8 | BUS | a known node is offline |
| 16 | SD | SD card fault |
| 32 | RTC | RTC not set or lost power |

**Conversions in the app:**
- Soil % = (520 − raw) / (520 − 260) × 100. Calibrate the dry (520) and wet (260) values for each sensor.
- Light index = raw × 100 / 1023.

## Testing without the phone

```
pip install pyserial
python tools/gpi_console.py --selftest        # CRC reference values (no hardware needed)
python tools/gpi_console.py COM7              # HC-05 outgoing COM port, then type: info | time | iv 30 | scan | hist 0
```

## Known limitations

- **Not bench-tested.** The firmware compiles and the protocol code passes its self-test, but it has not run on real boards. Use `proteus/` and a breadboard build first.
- **Soil readings are relative.** Capacitive soil readings depend on the soil type; calibrate them per field.
- **The LDR is not a lux meter.** Fit a BH1750 if you need absolute light values.
- **Security:** the HC-05 uses legacy PIN pairing, so its link is only lightly protected. Do not send anything sensitive over it. Change the PIN on every gateway.
