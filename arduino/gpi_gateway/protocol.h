// GPI protocol helpers shared by the gateway (copy kept identical in gpi_node/protocol.h)
#pragma once
#include <Arduino.h>

// Status bits (Modbus register 4 and "st" in rd messages); same values as Calib.java in the app
#define ST_DHT  0x01
#define ST_SOIL 0x02
#define ST_LDR  0x04
#define ST_BUS  0x08
#define ST_SD   0x10
#define ST_RTC  0x20

// CRC-16/CCITT-FALSE (poly 0x1021, init 0xFFFF): Bluetooth JSON lines (DEC-11), = Crc16.java
static inline uint16_t crc16ccitt(const uint8_t *d, size_t n) {
  uint16_t crc = 0xFFFF;
  while (n--) {
    crc ^= (uint16_t)(*d++) << 8;
    for (uint8_t i = 0; i < 8; i++) crc = (crc & 0x8000) ? (crc << 1) ^ 0x1021 : (crc << 1);
  }
  return crc;
}

// CRC-16/MODBUS (poly 0xA001 reflected, init 0xFFFF), low byte sent first (DEC-05)
static inline uint16_t crc16modbus(const uint8_t *d, size_t n) {
  uint16_t crc = 0xFFFF;
  while (n--) {
    crc ^= *d++;
    for (uint8_t i = 0; i < 8; i++) crc = (crc & 1) ? (crc >> 1) ^ 0xA001 : (crc >> 1);
  }
  return crc;
}
