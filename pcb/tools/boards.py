"""GPI sensor network hardware: single source of truth for both boards (gateway, node).

Each component: designator -> dict(value, desc, footprint, mpn, pins={pin_no: (pin_name, net)}).
Pin numbers follow the footprint pad numbers. Firmware pin use follows DEC-01 / DEC-02 and gpi_gateway.ino / gpi_node.ino.
Used by gen_altium.py (Altium project, schematics, netlists, BOM) and gen_proteus.py (simulation wiring).
"""

# Arduino Nano module pad numbering (2 x 15 header, pin 1 = D1/TX)
NANO_PADS = {
    1: "D1/TX", 2: "D0/RX", 3: "RESET", 4: "GND", 5: "D2", 6: "D3", 7: "D4", 8: "D5", 9: "D6", 10: "D7",
    11: "D8", 12: "D9", 13: "D10", 14: "D11", 15: "D12", 16: "D13", 17: "3V3", 18: "AREF", 19: "A0", 20: "A1",
    21: "A2", 22: "A3", 23: "A4", 24: "A5", 25: "A6", 26: "A7", 27: "5V", 28: "RESET2", 29: "GND2", 30: "VIN",
}


def nano(nets):
    """nets: pad name -> net; unused pads are left unconnected (NC)."""
    pins = {}
    for no, name in NANO_PADS.items():
        net = nets.get(name)
        if name in ("GND", "GND2"): net = "GND"
        if name == "5V": net = "+5V"
        pins[no] = (name, net)
    return dict(value="Arduino Nano V3", desc="Arduino Nano (ATmega328P, 5 V, 16 MHz) on 2x15 sockets",
                footprint="GPI_NANO_DIP30_600", mpn="A000005 or compatible", pins=pins)


def r(value, a, b, fp="GPI_R_AXIAL_0.4", desc="Resistor 1/4 W 1 %"):
    return dict(value=value, desc=desc, footprint=fp, mpn="", pins={1: ("1", a), 2: ("2", b)})


def c(value, a, b, fp="GPI_C_RAD_0.2", desc="Ceramic capacitor 50 V X7R"):
    return dict(value=value, desc=desc, footprint=fp, mpn="", pins={1: ("1", a), 2: ("2", b)})


def hdr(n, nets_names, desc, fp=None, value=None):
    fp = fp or f"GPI_HDR_1x{n}_2.54"
    return dict(value=value or f"{n}-pin", desc=desc, footprint=fp, mpn="",
                pins={i + 1: (nets_names[i][0], nets_names[i][1]) for i in range(n)})


def power_section(p):
    """Field power: 12 V on the bus cable or DC jack -> protection -> 7805 -> +5V (DEC-08)."""
    return {
        f"J{p}1": hdr(4, [("A", "RS485_A"), ("B", "RS485_B"), ("+12V", "VBUS"), ("GND", "GND")],
                      "Bus terminal: RS485 A/B + 12 V + GND (5.08 mm pluggable screw terminal)", fp="GPI_TB_1x4_5.08", value="BUS"),
        f"J{p}2": dict(value="DC 12V", desc="DC barrel jack 5.5/2.1 mm (bench / standalone power)", footprint="GPI_DCJACK_PJ002",
                       mpn="PJ-002A", pins={1: ("+", "VBUS"), 2: ("-", "GND"), 3: ("SW", "GND")}),
        f"F{p}1": dict(value="0.5A PTC", desc="Resettable fuse 500 mA hold (DEC-08)", footprint="GPI_PTC_RAD_5.0", mpn="RXEF050",
                       pins={1: ("1", "VBUS"), 2: ("2", "VFUSE")}),
        f"D{p}1": dict(value="SS34", desc="Schottky 3 A 40 V: reverse-polarity protection", footprint="GPI_DO-214AC_SMA", mpn="SS34",
                       pins={1: ("K", "VIN12"), 2: ("A", "VFUSE")}),
        f"D{p}2": dict(value="SMBJ15A", desc="TVS 15 V unidirectional on the 12 V input (DEC-08)", footprint="GPI_DO-214AA_SMB", mpn="SMBJ15A",
                       pins={1: ("K", "VIN12"), 2: ("A", "GND")}),
        f"U{p}3": dict(value="LM7805", desc="5 V 1.5 A linear regulator, TO-220 with small heatsink", footprint="GPI_TO-220-3_V", mpn="L7805CV",
                       pins={1: ("IN", "VIN12"), 2: ("GND", "GND"), 3: ("OUT", "+5V")}),
        f"C{p}1": c("100uF 25V", "VIN12", "GND", fp="GPI_CP_RAD_D6.3_P2.5", desc="Electrolytic capacitor, input"),
        f"C{p}2": c("330nF", "VIN12", "GND"),
        f"C{p}3": c("100nF", "+5V", "GND"),
        f"C{p}4": c("47uF 16V", "+5V", "GND", fp="GPI_CP_RAD_D5_P2.0", desc="Electrolytic capacitor, output"),
    }


def rs485_section(p, master):
    """MAX485 transceiver; PROG jumper in RO -> D0 (open to upload over USB); termination jumper; SM712 TVS."""
    d = {
        f"U{p}2": dict(value="MAX485", desc="RS485 transceiver 5 V, half duplex (MAX485ESA / SP485EEN)", footprint="GPI_SOIC-8",
                       mpn="MAX485ESA+", pins={1: ("RO", "RS485_RO"), 2: ("~RE", "RS485_DE"), 3: ("DE", "RS485_DE"), 4: ("DI", "UART_TX"),
                                               5: ("GND", "GND"), 6: ("A", "RS485_A"), 7: ("B", "RS485_B"), 8: ("VCC", "+5V")}),
        f"C{p}5": c("100nF", "+5V", "GND"),
        f"JP{p}1": hdr(2, [("1", "RS485_RO"), ("2", "UART_RX")], "PROG jumper: closed = RS485 to D0; open to upload firmware over USB", value="PROG"),
        f"JP{p}2": hdr(2, [("1", "RS485_A"), ("2", "TERM")], "Bus termination 120 ohm: close at both ends of the bus only", value="TERM"),
        f"R{p}1": r("120R", "TERM", "RS485_B", desc="Termination resistor 1/4 W"),
        f"D{p}3": dict(value="SM712", desc="TVS array for RS485 A/B (-7/+12 V), SOT-23 (DEC-08)", footprint="GPI_SOT-23", mpn="SM712-02HTG",
                       pins={1: ("IO1", "RS485_A"), 2: ("IO2", "RS485_B"), 3: ("GND", "GND")}),
        f"R{p}2": r("10k", "RS485_RO", "+5V", desc="Pull-up on RO (idle high while receiver is disabled)"),
    }
    if master:   # fail-safe biasing on the gateway only (DEC-08)
        d[f"R{p}3"] = r("680R", "RS485_A", "+5V", desc="Bus bias: A to +5 V (gateway only)")
        d[f"R{p}4"] = r("680R", "RS485_B", "GND", desc="Bus bias: B to GND (gateway only)")
    return d


def sensor_section(p):
    """DHT22 (external, in radiation shield), capacitive soil sensor, LDR (DEC-06)."""
    return {
        f"J{p}3": hdr(3, [("VCC", "+5V"), ("DATA", "DHT_DATA"), ("GND", "GND")], "DHT22 / AM2302 cable connector (sensor in vented shield)", value="DHT22"),
        f"R{p}5": r("10k", "DHT_DATA", "+5V", desc="DHT22 data pull-up"),
        f"C{p}6": c("100nF", "+5V", "GND"),
        f"J{p}4": hdr(3, [("VCC", "+5V"), ("AOUT", "SOIL"), ("GND", "GND")], "Capacitive soil moisture sensor v1.2 connector", value="SOIL"),
        f"C{p}7": c("100nF", "SOIL", "GND", desc="ADC filter"),
        f"J{p}5": hdr(2, [("1", "+5V"), ("2", "LDR")], "LDR (GL5528) connector", value="LDR"),
        f"R{p}6": r("10k", "LDR", "GND", desc="LDR divider lower resistor"),
        f"C{p}8": c("100nF", "LDR", "GND", desc="ADC filter"),
    }


def gateway():
    b = {}
    b["U1"] = nano({"D1/TX": "UART_TX", "D0/RX": "UART_RX", "D3": "LED", "D4": "RS485_DE", "D5": "DHT_DATA",
                    "D8": "BT_TXD", "D9": "BT_RX_5V", "D10": "SD_CS", "D11": "SD_MOSI", "D12": "SD_MISO", "D13": "SD_SCK",
                    "A0": "SOIL", "A1": "LDR", "A4": "I2C_SDA", "A5": "I2C_SCL"})
    b.update(power_section(""))
    b.update(rs485_section("", master=True))
    b.update(sensor_section(""))
    b.update({
        "J6": hdr(6, [("STATE", None), ("RXD", "BT_RXD"), ("TXD", "BT_TXD"), ("GND", "GND"), ("VCC", "+5V"), ("EN", None)],
                  "HC-05 Bluetooth module socket (ZS-040 board, 3.3 V logic, 5 V supply)", value="HC-05"),
        "R7": r("1k", "BT_RX_5V", "BT_RXD", desc="HC-05 RXD level shift: series (DEC-01)"),
        "R8": r("2k2", "BT_RXD", "GND", desc="HC-05 RXD level shift: to GND (5 V -> 3.4 V)"),
        "J7": hdr(4, [("GND", "GND"), ("VCC", "+5V"), ("SDA", "I2C_SDA"), ("SCL", "I2C_SCL")], "DS3231 RTC module (ZS-042) I2C connector", value="RTC"),
        "J8": hdr(5, [("VCC", "+5V"), ("GND", "GND"), ("SCL", "I2C_SCL"), ("SDA", "I2C_SDA"), ("ADDR", "GND")], "BH1750 light sensor (optional, real lux)", value="BH1750"),
        "R9": r("4k7", "I2C_SDA", "+5V", desc="I2C pull-up (DNP if the modules have pull-ups)"),
        "R10": r("4k7", "I2C_SCL", "+5V", desc="I2C pull-up (DNP if the modules have pull-ups)"),
        "J9": hdr(6, [("GND", "GND"), ("VCC", "+5V"), ("MISO", "SD_MISO"), ("MOSI", "SD_MOSI"), ("SCK", "SD_SCK"), ("CS", "SD_CS")],
                  "microSD module (with 3.3 V regulator and level shifter)", value="MICROSD"),
        "D4": dict(value="LED green", desc="Status LED 3 mm", footprint="GPI_LED_D3.0", mpn="", pins={1: ("K", "GND"), 2: ("A", "LED_A")}),
        "R11": r("1k", "LED", "LED_A", desc="LED series resistor"),
    })
    return b


def node():
    b = {}
    b["U1"] = nano({"D1/TX": "UART_TX", "D0/RX": "UART_RX", "D4": "RS485_DE", "D5": "DHT_DATA",
                    "D6": "ADDR0", "D7": "ADDR1", "D8": "ADDR2", "D13": "LED", "A0": "SOIL", "A1": "LDR"})
    b.update(power_section(""))
    b.update(rs485_section("", master=False))
    b.update(sensor_section(""))
    b.update({
        "J6": hdr(4, [("A", "RS485_A"), ("B", "RS485_B"), ("+12V", "VBUS"), ("GND", "GND")],
                  "Bus terminal OUT (daisy chain to the next node)", fp="GPI_TB_1x4_5.08", value="BUS OUT"),
        "SW1": dict(value="DIP-3", desc="3-position DIP switch: node address = value + 1 (DEC-02)", footprint="GPI_DIP_SW_3", mpn="",
                    pins={1: ("1", "ADDR0"), 2: ("2", "ADDR1"), 3: ("3", "ADDR2"), 4: ("4", "GND"), 5: ("5", "GND"), 6: ("6", "GND")}),
        "D4": dict(value="LED green", desc="Status LED 3 mm", footprint="GPI_LED_D3.0", mpn="", pins={1: ("K", "GND"), 2: ("A", "LED_A")}),
        "R11": r("1k", "LED", "LED_A", desc="LED series resistor"),
    })
    return b


BOARDS = {
    "Gateway": dict(build=gateway, size_mm=(100, 80), title="GPI Field Gateway (Nano + HC-05 + RS485 master)"),
    "Node": dict(build=node, size_mm=(80, 60), title="GPI Remote Sensor Node (Nano + RS485 slave)"),
}


def nets_of(board):
    nets = {}
    for ref, comp in board.items():
        for no, (name, net) in comp["pins"].items():
            if net: nets.setdefault(net, []).append((ref, no, name))
    return nets


def check(board):
    """Every net must connect at least two pins."""
    return [f"net {n} has only {p}" for n, p in nets_of(board).items() if len(p) < 2]
