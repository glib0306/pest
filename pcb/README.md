# GPI sensor network: Altium Designer projects

There are two boards, both built around an **Arduino Nano** module that plugs into sockets:

| Board | Folder | Role | Size (proposed) |
|---|---|---|---|
| **Gateway** | `Gateway/` | Bus master. Connects to the phone over the **HC-05 Bluetooth** module. Has a DS3231 RTC, a microSD log, and its own DHT22, soil and LDR sensors. Bias and termination for the bus are on this board. | 100 × 80 mm |
| **Node** | `Node/` | Remote sensor station: DHT22, capacitive soil sensor and LDR. A DIP switch sets the address (1–8). Its two bus terminals let you daisy-chain nodes. | 80 × 60 mm |

The bus is RS485 / Modbus RTU at 9600 baud. It uses a 4-wire cable carrying A, B, +12 V and GND; a shielded twisted pair is recommended for A/B, with a total length of 300 m or less. Firmware and pin use follow `arduino/` and design decisions DEC-01 to DEC-12.

## Files

```
pcb/
  GPI_Sensor_Network.DsnWrk      workspace: open this in Altium (it loads both projects)
  Gateway/GPI_Gateway.PrjPcb     PCB project
  Gateway/GPI_Gateway.SchDoc     schematic (Altium ASCII format, generated)
  Gateway/GPI_Gateway.NET        Protel netlist of the same circuit (fallback / cross-check)
  Gateway/GPI_Gateway_BOM.csv    bill of materials
  Gateway/GPI_Gateway_Pins.md    every net with its pins, readable on any machine
  Node/...                       the same five files for the node
  tools/boards.py                SINGLE SOURCE of the circuits (parts, pins, nets)
  tools/gen_altium.py            regenerates everything above and runs a connectivity check
```

> **Limitation:** Altium Designer is not installed on the machine that generated these files.
> - The `.SchDoc` files follow Altium's documented *ASCII schematic* record format. **They have not been opened in Altium.**
> - The `.NET` netlists and the `*_Pins.md` tables come from the same data, and the generator's connectivity check passes on them.
> - If a `.SchDoc` does not open, build the PCB from the `.NET` file instead; see "Fallback" below.
> - **No `.PcbDoc` layout is included.** Place and route the board in Altium; the rules below cover it.

## Opening the projects

1. Open `GPI_Sensor_Network.DsnWrk` in Altium Designer 20 or later. You can also open a single `.PrjPcb`.
2. Open `GPI_<Board>.SchDoc`. Altium recognises the ASCII format from the header line.
   - Run *File » Save As* and choose the **binary** "Advanced Schematic binary (*.SchDoc)" format, so later edits are stored normally.
   - The schematic is drawn **net-label style**. Each component is a rectangle with numbered pins; every pin has a short wire stub and a net label.
   - This style is complete and correct for netlist generation. Re-draw it as a tidy block schematic if you want one for documentation.
3. Check it with *Project » Validate PCB Project* (in older versions, *Compile*). The only warnings you should see are for pins left deliberately unconnected (Nano pins A2/A3/A6/A7, D2/D6/D7 on the gateway, and others).
4. **Footprints:** each component's footprint is named `GPI_*`. Create a `GPI_Footprints.PcbLib`, or point each part at your company library, using the table below and *Tools » Footprint Manager*.
5. Add a new PCB (*File » New » PCB*), save it as `GPI_<Board>.PcbDoc` inside the project, then run *Design » Update PCB Document*.

### Fallback: netlist-driven PCB

If the SchDoc does not open, add `GPI_<Board>.NET` to the project. Then, in the PcbDoc, run *Design » Import Changes From GPI_<Board>.PrjPcb*. In older versions, use *Design » Netlist » Import*. Footprints still have to exist in a library. Check the result against `GPI_<Board>_Pins.md`.

### Regenerating after a change

Edit `tools/boards.py`, then run `python pcb/tools/gen_altium.py` (Python 3.7 or later, no extra packages). It rewrites every file in `Gateway/` and `Node/`. The script stops with an error if any net has fewer than two pins. Keep `boards.py` and the firmware pin constants (`PIN_*` in the `.ino` files) in step with each other.

## Footprint map

| Name in schematic | Description | Altium / IPC equivalent |
|---|---|---|
| `GPI_NANO_DIP30_600` | 2 × 15 female headers, 2.54 mm pitch, rows 15.24 mm (600 mil) apart | DIP-30 600 mil, with 1.0 mm drills |
| `GPI_HDR_1xN_2.54` | 1 × N header, 2.54 mm | `HDR1XN` (Miscellaneous Connectors) |
| `GPI_TB_1x4_5.08` | 4-pole pluggable screw terminal, 5.08 mm | Phoenix MSTBA 2,5/4-G-5,08, or a generic 5.08 mm 4P terminal |
| `GPI_DCJACK_PJ002` | DC jack 5.5 / 2.1 mm | CUI PJ-002A |
| `GPI_SOIC-8` | MAX485 | `SOIC127P600X175-8N` |
| `GPI_SOT-23` | SM712 | `SOT95P240X110-3N` |
| `GPI_DO-214AC_SMA` / `_AA_SMB` | SS34 / SMBJ15A | `DIOM5226X230N` / `DIOM5436X265N` |
| `GPI_TO-220-3_V` | 7805, vertical, with heatsink | `TO220-3V` |
| `GPI_R_AXIAL_0.4` | 1/4 W resistor | `AXIAL-0.4` |
| `GPI_C_RAD_0.2` | ceramic capacitor, 5.08 mm lead pitch | `RAD-0.2` |
| `GPI_CP_RAD_D6.3_P2.5` / `_D5_P2.0` | electrolytic capacitor | `CAPPR2.5-6.3x11` / `CAPPR2-5x11` |
| `GPI_PTC_RAD_5.0` | PTC fuse | radial 5.0 mm (RXEF050) |
| `GPI_LED_D3.0` | 3 mm LED | `LED-0` |
| `GPI_DIP_SW_3` | 3-position DIP switch | `DIP-6` 300 mil |

Through-hole parts are used wherever possible, so the boards can be hand-assembled in the field. The three protection parts are SMD only.

## Circuit summary

**Power (both boards, DEC-08):**
- Inputs: the `BUS` terminal (+12 V) or the DC jack.
- Protection chain: 500 mA PTC → SS34 reverse-polarity Schottky → SMBJ15A TVS → 7805 → +5 V.
- The +5 V rail feeds the Nano's 5V pin, so the Nano's own regulator is bypassed. Do **not** plug in USB and 12 V at the same time unless the Nano has its VUSB Schottky diode.

**RS485:**
- MAX485 with DE and /RE tied together on D4. RO goes to D0 through the **PROG jumper JP1**; open JP1 to upload firmware over USB. DI connects to D1.
- SM712 TVS on A/B.
- 120 Ω termination through **JP2**. Close it only on the two boards at the ends of the cable.
- 680 Ω fail-safe bias (A↑, B↓) on the **gateway only**.

**Sensors:**
- DHT22 on D5 with a 10k pull-up.
- Capacitive soil sensor v1.2 on A0, with a 100 nF filter.
- GL5528 LDR on A1: LDR to +5 V and 10k to GND, with a 100 nF filter.

**Gateway extras:**
- **HC-05** on D8 (its TXD → Nano) and D9 (Nano → 1k/2k2 divider → HC-05 RXD at about 3.4 V).
- DS3231 RTC module and optional BH1750 on I2C (A4/A5), with 4k7 pull-ups. Mark the pull-ups DNP if the modules already carry them.
- microSD module on SPI: D10 CS, D11 MOSI, D12 MISO, D13 SCK. Use a module **with** a level shifter.
- Status LED on D3.

**Node extras:**
- 3-position DIP switch on D6/D7/D8 to GND. The address is the switch value + 1; ON = 1.
- Status LED on D13.
- A second bus terminal (`J6`, BUS OUT) for the daisy chain.

## PCB rules (proposed)

| Item | Value |
|---|---|
| Layers | 2-layer FR-4, 1.6 mm, 1 oz copper. Ground pour on the bottom layer, stitched to the top-layer pours. |
| Track / gap | 0.3 / 0.25 mm for signals; **1.0 mm** for VBUS/VIN12/+5V; 0.6 mm for GND traces that are not part of the pour. |
| Vias | 0.6 mm drill, 1.0 mm pad |
| RS485 | Route A and B as a pair, kept short, from the terminal → SM712 → MAX485. Put the TVS **at the connector** and give it a short, wide path to GND. |
| Power entry | Place PTC → D1 → D2 → 7805 in a line beside J1/J2. Put C1/C2 at the 7805 input and C3/C4 at its output. Leave about 2 × 3 cm of copper under the 7805 for heat. |
| Bluetooth | Keep copper, including the ground pour, out from under the HC-05 antenna end, and put it at the board edge. |
| Mounting | Four M3 holes, 3.5 mm from each corner. The case should be IP65 with cable glands. Fit the DHT22 in a separate radiation shield. |
| Silkscreen | Pin names on every connector; JP1 "PROG: open to upload"; JP2 "TERM: ends only"; DIP "ADDR = value + 1". |

## Before ordering boards

- [ ] Open both SchDocs in Altium (or use the netlist fallback). Run *Validate*, then compare against `*_Pins.md`.
- [ ] Check that each module's header pinout matches the parts you will actually buy. HC-05 (ZS-040), DS3231 (ZS-042), microSD and BH1750 boards differ between sellers.
- [ ] Build one gateway and two nodes on a breadboard with the firmware from `arduino/firmware/`, and run the test procedure in `proteus/README.md` on real hardware.
- [ ] Do a design review of the protection parts, the creepage on the 12 V input, and the thermal margin of the 7805. At 12 V in and about 120 mA, the 7805 dissipates about 0.85 W.
