# GPI sensor network: Proteus simulation

This folder simulates **one gateway and two sensor nodes** on an RS485 bus in Proteus 8 (8.9 or later recommended). The simulation runs the **real firmware** from `arduino/`, compiled with `-DGPI_SIM`, which removes the SD card and polls every 10 s instead of 60 s.

> **Limitation:** Proteus is not installed on the machine that generated this package, and `.pdsprj` files are a closed binary format. This folder therefore contains the following, but **no ready-made `.pdsprj`**:
> - the firmware,
> - an exact parts list and wiring table (`GPI_Sim_Wiring.csv`),
> - the build steps and a test procedure.
>
> Drawing the schematic once takes about 30 minutes. Save it as `proteus/GPI_Sensor_Network.pdsprj`.

## Files

| File | Purpose |
|---|---|
| `firmware/gpi_gateway_sim.hex` / `.elf` | Gateway firmware built for simulation: SD disabled, 10 s poll. Use the `.elf` for source-level debugging. |
| `firmware/gpi_node.hex` / `.elf` | Node firmware. The same image is used on real hardware. |
| `GPI_Sim_Wiring.csv` | Every net in the simulation, listed part by part and pin by pin. |
| `../arduino/tools/gpi_console.py` | A PC console that speaks the phone app's protocol. Connect it through COMPIM and a virtual COM pair. |

Rebuild the firmware with `arduino-cli`; see `arduino/README.md`:

```
arduino-cli compile -b arduino:avr:nano --build-property "compiler.cpp.extra_flags=-DGPI_SIM" --output-dir proteus/firmware arduino/gpi_gateway
arduino-cli compile -b arduino:avr:nano --output-dir proteus/firmware arduino/gpi_node
```

## Parts (Proteus library names)

| Ref | Proteus part | Notes |
|---|---|---|
| U1 (gateway), U11, U21 (nodes) | `ATMEGA328P` | See **MCU properties** below. You can also use the `ARDUINO NANO` part if your library has one; the Arduino pin numbers stay the same. |
| U2, U12, U22 | `MAX487`, or `MAX485` if present | RS485 transceivers, wired as on the PCB: DE and RE tied together. |
| R1, R21 | `RES` 120R | Bus termination at both ends of the bus: the gateway and node 2. |
| R3, R4 | `RES` 680R | Fail-safe bias on the gateway only: A to +5 V and B to GND. |
| U3, U13, U23 | `DHT22` | Temperature and humidity. Change T/RH during the run with the part's buttons. |
| RV1, RV11, RV21 | `POT-HG` 10k | Soil moisture sensor: wiper to A0. Arduino raw ≈ 520 when dry and ≈ 260 when wet. |
| LDR1, LDR11, LDR21 | `TORCH_LDR`, or `POT-HG` | Light sensor: LDR from +5 V to A1, with a 10k resistor to GND. |
| U4 | `DS1307`, or `DS3232` if present | RTC at I2C address 0x68. The firmware uses RTClib `RTC_DS3231`, and the timekeeping registers are compatible. Add 4k7 pull-ups on SDA and SCL. Fit a 32.768 kHz crystal if the DS1307 model asks for one. |
| P1 | `COMPIM` | Stands in for the **HC-05**: the UART on D8 (RX) and D9 (TX). Set it to 9600 8N1 on one end of a com0com pair. |
| VT1 | `VIRTUAL TERMINAL` | In parallel with COMPIM RXD, so you can watch the gateway's JSON lines without a PC tool. |
| VT2 | `VIRTUAL TERMINAL` | Optional, on the RS485 RO line. Shows the raw Modbus traffic as hex; enable "Hex display mode". |
| SW11, SW21 | `DIPSW_3`, or `SW-SPST` ×3 | Node address. Node 1: all OFF (address = 0 + 1). Node 2: switch 1 ON (address = 1 + 1). |
| D1, D11, D21 | `LED-GREEN` + `RES` 1k | Status LEDs: gateway D3, nodes D13. |

Power: use the default `VCC`/`GND` terminals at 5 V. The 12 V input, protection parts and 7805 are left out because they have no effect on the logic simulation. AVCC is joined to VCC by the hidden power pins.

### MCU properties (each ATMEGA328P)

- **Program File:** `firmware\gpi_gateway_sim.elf` for U1; `firmware\gpi_node.elf` for U11 and U21.
- **Clock Frequency:** `16MHz`.
- **CKSEL fuses:** `(1111) Ext. Crystal 8.0-` (any external-crystal setting works). **CKDIV8:** Unprogrammed.
- Leave "Use the Proteus clock settings" set to Yes. No crystal parts are needed in the simulation.

## Arduino pin to ATmega328P mapping

| Arduino | AVR port | DIP-28 pin | Gateway use | Node use |
|---|---|---|---|---|
| D0 / RX | PD0 | 2 | RS485 RO | RS485 RO |
| D1 / TX | PD1 | 3 | RS485 DI | RS485 DI |
| D3 | PD3 | 5 | status LED | — |
| D4 | PD4 | 6 | RS485 DE + /RE | RS485 DE + /RE |
| D5 | PD5 | 11 | DHT22 data (10k pull-up) | DHT22 data (10k pull-up) |
| D6 / D7 / D8 | PD6 / PD7 / PB0 | 12 / 13 / 14 | D8 = HC-05 TXD → MCU (AltSoftSerial RX, ICP1) | DIP switch bits 0 / 1 / 2 to GND |
| D9 | PB1 | 15 | MCU → HC-05 RXD (AltSoftSerial TX, OC1A) | — |
| D13 | PB5 | 19 | (SD SCK, unused in SIM) | status LED |
| A0 | PC0 | 23 | soil (POT wiper) | soil (POT wiper) |
| A1 | PC1 | 24 | LDR divider | LDR divider |
| A4 / A5 | PC4 / PC5 | 27 / 28 | I2C SDA / SCL to the RTC | — |

The PROG jumper on the real board (RO → D0) becomes a plain wire in the simulation.

## Bus topology

```
 GATEWAY U1 ──U2 MAX487──┬── A ───────────────┬───────────────┬── R21 120R (node-2 end)
  (master, bias R3/R4,   │                    │               │
   term R1)              └── B ───────────────┼───────────────┼──
                                         U12 MAX487      U22 MAX487
                                         NODE 1 (U11)    NODE 2 (U21)
                                         addr 1          addr 2
```

If your Proteus build has no RS485 transceiver model, use the **logic-bus fallback**:

- Wire gateway TX directly to both nodes' RX.
- Drive the gateway's RX line from each node's TX through a `1N4148` (cathode at node TX), with a 4k7 pull-up to VCC.

The nodes keep TX high (idle) unless they are answering, so the shared line works as a wired-AND. The DE lines can be left unconnected.

## Virtual COM setup (talk to it like the phone does)

1. Install **com0com** and create a pair, for example `COM10 <-> COM11`.
2. Set **COMPIM P1** to Physical port `COM10`, 9600 baud, 8 data bits, no parity, 1 stop bit (8N1). Set the virtual baud to 9600.
   - Wiring: COMPIM `TXD` → U1 D8 (PB0). U1 D9 (PB1) → COMPIM `RXD`.
3. Start the simulation, then on the PC run:
   `python arduino/tools/gpi_console.py COM11`
   - The console needs `pip install pyserial`.
   - Each line received is prefixed `OK` if its CRC-16 is valid, or `CRC` if it is not.

## Test procedure and expected results

The times below are simulated seconds. With the gateway in SIM mode, it polls every 10 s and sends a heartbeat every 10 s.

| # | Action | Expected on VT1 / console |
|---|---|---|
| 1 | Run with both nodes set to addresses 1 and 2. | **At boot:** node LEDs blink 1× and 2× (each node shows its address). **After about 2 s:** an `info` line from the gateway, then the boot scan: `{"t":"rd",...,"n":0,...}` (the gateway's own reading), then for each node `{"t":"ns","n":1,"on":1,...}` followed by `{"t":"rd","n":1,"T":..,"H":..,"S":..,"L":..,"st":0,...}`. **Then:** a heartbeat `{"t":"hb",...}` every 10 s. **Gateway LED:** a short blink every 2 s when healthy; a fast blink when `st` ≠ 0 (for example, the RTC is not set yet). |
| 2 | Set the U13 DHT22 to 25.3 °C, 61.2 %RH. | The next `rd` for `n:1` shows `"T":253,"H":612`. |
| 3 | Turn RV11 (soil) and the LDR torch. | `S` and `L` follow, as raw ADC values (0–1023). |
| 4 | Console command `info`. | `{"t":"info","gw":"GW-xxxx","fw":"1.0.0","iv":10,"nodes":2,"rtc":1,"sd":0,"fr":...}`. `fr` is the gateway's free RAM in bytes and should stay above 250. |
| 5 | `time` | `{"t":"ack","r":<q>,"ok":1}`. After this, `ts` in readings and heartbeats shows real Unix time. |
| 6 | `iv 30` | ack `ok:1`. Readings now arrive every 30 s, and the setting survives a restart (EEPROM). Set it back with `iv 10`. |
| 7 | Disconnect node 2's A/B line, or pause U21, for 3 cycles. | `{"t":"ns","n":2,"on":0}` after 3 missed cycles (DEC-05). Reconnect and wait for the next cycle: `ns ... "on":1` returns. |
| 8 | Remove the U3 DHT22 data wire. | The gateway `rd` for `n:0` has no `T`/`H` fields and `st` includes bit 1 (ST_DHT). |
| 9 | Type `{"t":"info","q":1}` followed by Enter in VT1. This line has no CRC. | `{"t":"err","e":1,"m":"no crc"}`. A wrong CRC gives `e:2 "bad crc"`. In both cases the command is not executed. |
| 10 | `hist 0` | ack `ok:1` and no data lines, because SD is disabled in the SIM build. On real hardware, logged lines are replayed with `"h":1`. |

On VT2 (raw bus, hex view), a poll looks like `01 04 00 00 00 07 B1 C8` from the gateway, followed by a 19-byte answer that starts `01 04 0E`.

## Notes and known simulation caveats

- **AltSoftSerial** uses Timer1 input capture (D8) and compare (D9). If VT1 shows corrupted characters, check the MCU clock is 16 MHz and CKDIV8 is unprogrammed.
- **DHT22** model timing differs between Proteus versions. If the gateway always reports `ST_DHT`, update the DHT22 model or set the DHT part's "Time Scale" to 1.
- The simulation verifies **logic and protocol only**. It does not show cable length, EMC, surge protection, power draw or Bluetooth range; those need bench tests on the PCB described in `pcb/`.
