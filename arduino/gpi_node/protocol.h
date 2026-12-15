// GPI protocol helpers shared by the gateway (copy kept identical in gpi_node/protocol.h)
#pragma once
#include <Arduino.h>
#ifdef __AVR__
#include <util/crc16.h>
#endif

// Status bits (Modbus register 4 and "st" in rd messages); same values as Calib.java in the app
#define ST_DHT  0x01
#define ST_SOIL 0x02
#define ST_LDR  0x04
#define ST_BUS  0x08
#define ST_SD   0x10
#define ST_RTC  0x20

// Both CRCs use avr-libc's hand-written assembler updates when available: same results as the bitwise
// loops below, smaller and faster, and no 512 B lookup table in flash (the gateway is at ~90 % flash).

// CRC-16/CCITT-FALSE (poly 0x1021, init 0xFFFF): Bluetooth JSON lines (DEC-11), = Crc16.java
static inline uint16_t crc16ccitt(const uint8_t *d, size_t n) {
  uint16_t crc = 0xFFFF;
  while (n--) {
#ifdef __AVR__
    crc = _crc_xmodem_update(crc, *d++);
#else
    crc ^= (uint16_t)(*d++) << 8;
    for (uint8_t i = 0; i < 8; i++) crc = (crc & 0x8000) ? (crc << 1) ^ 0x1021 : (crc << 1);
#endif
  }
  return crc;
}

// CRC-16/MODBUS (poly 0xA001 reflected, init 0xFFFF), low byte sent first (DEC-05)
static inline uint16_t crc16modbus(const uint8_t *d, size_t n) {
  uint16_t crc = 0xFFFF;
  while (n--) {
#ifdef __AVR__
    crc = _crc16_update(crc, *d++);
#else
    crc ^= *d++;
    for (uint8_t i = 0; i < 8; i++) crc = (crc & 1) ? (crc >> 1) ^ 0xA001 : (crc >> 1);
#endif
  }
  return crc;
}

// True when a received frame (data + 2 CRC bytes, low byte first) has a valid CRC-16/MODBUS
static inline bool crc16modbusOk(const uint8_t *f, uint8_t n) {
  if (n < 3) return false;
  uint16_t c = crc16modbus(f, n - 2);
  return (uint8_t)c == f[n - 2] && (uint8_t)(c >> 8) == f[n - 1];
}
