# GPI Gateway: pins and nets (generated)

| Net | Pins |
|---|---|
| +5V | C3.1 (1), C4.1 (1), C5.1 (1), C6.1 (1), J3.1 (VCC), J4.1 (VCC), J5.1 (1), J6.5 (VCC), J7.2 (VCC), J8.1 (VCC), J9.2 (VCC), R10.2 (2), R2.2 (2), R3.2 (2), R5.2 (2), R9.2 (2), U1.27 (5V), U2.8 (VCC), U3.3 (OUT) |
| BT_RXD | J6.2 (RXD), R7.2 (2), R8.1 (1) |
| BT_RX_5V | R7.1 (1), U1.12 (D9) |
| BT_TXD | J6.3 (TXD), U1.11 (D8) |
| DHT_DATA | J3.2 (DATA), R5.1 (1), U1.8 (D5) |
| GND | C1.2 (2), C2.2 (2), C3.2 (2), C4.2 (2), C5.2 (2), C6.2 (2), C7.2 (2), C8.2 (2), D2.2 (A), D3.3 (GND), D4.1 (K), J1.4 (GND), J2.2 (-), J2.3 (SW), J3.3 (GND), J4.3 (GND), J6.4 (GND), J7.1 (GND), J8.2 (GND), J8.5 (ADDR), J9.1 (GND), R4.2 (2), R6.2 (2), R8.2 (2), U1.4 (GND), U1.29 (GND2), U2.5 (GND), U3.2 (GND) |
| I2C_SCL | J7.4 (SCL), J8.3 (SCL), R10.1 (1), U1.24 (A5) |
| I2C_SDA | J7.3 (SDA), J8.4 (SDA), R9.1 (1), U1.23 (A4) |
| LDR | C8.1 (1), J5.2 (2), R6.1 (1), U1.20 (A1) |
| LED | R11.1 (1), U1.6 (D3) |
| LED_A | D4.2 (A), R11.2 (2) |
| RS485_A | D3.1 (IO1), J1.1 (A), JP2.1 (1), R3.1 (1), U2.6 (A) |
| RS485_B | D3.2 (IO2), J1.2 (B), R1.2 (2), R4.1 (1), U2.7 (B) |
| RS485_DE | U1.7 (D4), U2.2 (~RE), U2.3 (DE) |
| RS485_RO | JP1.1 (1), R2.1 (1), U2.1 (RO) |
| SD_CS | J9.6 (CS), U1.13 (D10) |
| SD_MISO | J9.3 (MISO), U1.15 (D12) |
| SD_MOSI | J9.4 (MOSI), U1.14 (D11) |
| SD_SCK | J9.5 (SCK), U1.16 (D13) |
| SOIL | C7.1 (1), J4.2 (AOUT), U1.19 (A0) |
| TERM | JP2.2 (2), R1.1 (1) |
| UART_RX | JP1.2 (2), U1.2 (D0/RX) |
| UART_TX | U1.1 (D1/TX), U2.4 (DI) |
| VBUS | F1.1 (1), J1.3 (+12V), J2.1 (+) |
| VFUSE | D1.2 (A), F1.2 (2) |
| VIN12 | C1.1 (1), C2.1 (1), D1.1 (K), D2.1 (K), U3.1 (IN) |

| Ref | Value | Footprint | Description |
|---|---|---|---|
| C1 | 100uF 25V | GPI_CP_RAD_D6.3_P2.5 | Electrolytic capacitor, input |
| C2 | 330nF | GPI_C_RAD_0.2 | Ceramic capacitor 50 V X7R |
| C3 | 100nF | GPI_C_RAD_0.2 | Ceramic capacitor 50 V X7R |
| C4 | 47uF 16V | GPI_CP_RAD_D5_P2.0 | Electrolytic capacitor, output |
| C5 | 100nF | GPI_C_RAD_0.2 | Ceramic capacitor 50 V X7R |
| C6 | 100nF | GPI_C_RAD_0.2 | Ceramic capacitor 50 V X7R |
| C7 | 100nF | GPI_C_RAD_0.2 | ADC filter |
| C8 | 100nF | GPI_C_RAD_0.2 | ADC filter |
| D1 | SS34 | GPI_DO-214AC_SMA | Schottky 3 A 40 V: reverse-polarity protection |
| D2 | SMBJ15A | GPI_DO-214AA_SMB | TVS 15 V unidirectional on the 12 V input (DEC-08) |
| D3 | SM712 | GPI_SOT-23 | TVS array for RS485 A/B (-7/+12 V), SOT-23 (DEC-08) |
| D4 | LED green | GPI_LED_D3.0 | Status LED 3 mm |
| F1 | 0.5A PTC | GPI_PTC_RAD_5.0 | Resettable fuse 500 mA hold (DEC-08) |
| J1 | BUS | GPI_TB_1x4_5.08 | Bus terminal: RS485 A/B + 12 V + GND (5.08 mm pluggable screw terminal) |
| J2 | DC 12V | GPI_DCJACK_PJ002 | DC barrel jack 5.5/2.1 mm (bench / standalone power) |
| J3 | DHT22 | GPI_HDR_1x3_2.54 | DHT22 / AM2302 cable connector (sensor in vented shield) |
| J4 | SOIL | GPI_HDR_1x3_2.54 | Capacitive soil moisture sensor v1.2 connector |
| J5 | LDR | GPI_HDR_1x2_2.54 | LDR (GL5528) connector |
| J6 | HC-05 | GPI_HDR_1x6_2.54 | HC-05 Bluetooth module socket (ZS-040 board, 3.3 V logic, 5 V supply) |
| J7 | RTC | GPI_HDR_1x4_2.54 | DS3231 RTC module (ZS-042) I2C connector |
| J8 | BH1750 | GPI_HDR_1x5_2.54 | BH1750 light sensor (optional, real lux) |
| J9 | MICROSD | GPI_HDR_1x6_2.54 | microSD module (with 3.3 V regulator and level shifter) |
| JP1 | PROG | GPI_HDR_1x2_2.54 | PROG jumper: closed = RS485 to D0; open to upload firmware over USB |
| JP2 | TERM | GPI_HDR_1x2_2.54 | Bus termination 120 ohm: close at both ends of the bus only |
| R1 | 120R | GPI_R_AXIAL_0.4 | Termination resistor 1/4 W |
| R10 | 4k7 | GPI_R_AXIAL_0.4 | I2C pull-up (DNP if the modules have pull-ups) |
| R11 | 1k | GPI_R_AXIAL_0.4 | LED series resistor |
| R2 | 10k | GPI_R_AXIAL_0.4 | Pull-up on RO (idle high while receiver is disabled) |
| R3 | 680R | GPI_R_AXIAL_0.4 | Bus bias: A to +5 V (gateway only) |
| R4 | 680R | GPI_R_AXIAL_0.4 | Bus bias: B to GND (gateway only) |
| R5 | 10k | GPI_R_AXIAL_0.4 | DHT22 data pull-up |
| R6 | 10k | GPI_R_AXIAL_0.4 | LDR divider lower resistor |
| R7 | 1k | GPI_R_AXIAL_0.4 | HC-05 RXD level shift: series (DEC-01) |
| R8 | 2k2 | GPI_R_AXIAL_0.4 | HC-05 RXD level shift: to GND (5 V -> 3.4 V) |
| R9 | 4k7 | GPI_R_AXIAL_0.4 | I2C pull-up (DNP if the modules have pull-ups) |
| U1 | Arduino Nano V3 | GPI_NANO_DIP30_600 | Arduino Nano (ATmega328P, 5 V, 16 MHz) on 2x15 sockets |
| U2 | MAX485 | GPI_SOIC-8 | RS485 transceiver 5 V, half duplex (MAX485ESA / SP485EEN) |
| U3 | LM7805 | GPI_TO-220-3_V | 5 V 1.5 A linear regulator, TO-220 with small heatsink |
