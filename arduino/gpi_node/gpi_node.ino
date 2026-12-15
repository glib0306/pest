/*
 * GPI remote sensor node — Arduino Nano (ATmega328P, 5 V, 16 MHz)
 *
 * Modbus RTU slave on RS485 (DEC-02, DEC-05). Answers function 0x04 (read input registers 0..6):
 *   0 temperature x10 (°C)   1 humidity x10 (%)   2 soil raw ADC   3 LDR raw ADC
 *   4 status bits            5 firmware version   6 uptime (minutes)
 * A sensor fault only sets a status bit; the node always answers (DEC-05).
 *
 *   D0/D1  MAX485 RO/DI (open jumper JP1 to upload over USB)
 *   D4     MAX485 DE + /RE
 *   D5     DHT22 data (10 k pull-up)
 *   D6..D8 DIP switch (to GND, ON = 1): address = value + 1 (1..8)
 *   D13    status LED (blinks on every answered request)
 *   A0     capacitive soil moisture sensor     A1  LDR divider
 */
#include <DHT.h>
#include <avr/wdt.h>
#include "protocol.h"

#define NODE_FW_VERSION 100        // 1.0.0
#define REG_COUNT       7
#ifndef GPI_USE_WDT
#define GPI_USE_WDT     1          // 2 s watchdog: a hung node restarts instead of staying silent on the bus
#endif

const uint8_t PIN_DE = 4, PIN_DHT = 5, PIN_A0SW = 6, PIN_A1SW = 7, PIN_A2SW = 8, PIN_LED = 13, PIN_SOIL = A0, PIN_LDR = A1;

DHT dht(PIN_DHT, DHT22);
uint8_t address;
int16_t regs[REG_COUNT];
uint32_t lastDht = 0, lastSensors = 0, ledOn = 0;
bool dhtRead = false, ledLit = false;

uint8_t frame[8];                  // the only request we answer (fn 0x04) is exactly 8 bytes
uint8_t frameLen = 0;
bool frameOverflow = false;        // longer frames (e.g. another node's 19-byte answer) are not for us
uint32_t lastByteUs = 0;
// Modbus RTU: a frame ends after 3.5 character times of silence (≈ 4 ms at 9600 baud)
const uint32_t FRAME_GAP_US = 4000;

static uint8_t readAddress() {
  uint8_t v = 0;
  if (digitalRead(PIN_A0SW) == LOW) v |= 1;
  if (digitalRead(PIN_A1SW) == LOW) v |= 2;
  if (digitalRead(PIN_A2SW) == LOW) v |= 4;
  return v + 1;
}

static int readAvg(uint8_t pin) {
  uint16_t sum = 0;
  for (uint8_t i = 0; i < 8; i++) { sum += analogRead(pin); delayMicroseconds(200); }
  return sum / 8;
}

static void updateSensors() {
  uint16_t st = regs[4] & ST_DHT;                                 // keep the DHT state between DHT reads
  if (!dhtRead || millis() - lastDht >= 2100UL) {                 // DHT22: at most every 2 s (DEC-07)
    dhtRead = true;
    lastDht = millis();
    float h = dht.readHumidity(), t = dht.readTemperature();
    if (isnan(h) || isnan(t)) st |= ST_DHT;
    else { st &= ~ST_DHT; regs[0] = (int16_t)lround(t * 10); regs[1] = (int16_t)lround(h * 10); }
  }
  regs[2] = readAvg(PIN_SOIL);
  regs[3] = readAvg(PIN_LDR);
  if (regs[2] < 5 || regs[2] > 1018) st |= ST_SOIL;
  if (regs[3] < 2 || regs[3] > 1021) st |= ST_LDR;
  regs[4] = st;
  regs[5] = NODE_FW_VERSION;
  regs[6] = (int16_t)(millis() / 60000UL);
}

static void sendFrame(uint8_t *b, uint8_t n) {
  uint16_t c = crc16modbus(b, n);
  b[n++] = c & 0xFF;
  b[n++] = c >> 8;
  digitalWrite(PIN_DE, HIGH);
  Serial.write(b, n);
  Serial.flush();                                                 // wait until the last bit has left
  digitalWrite(PIN_DE, LOW);
}

static void exception(uint8_t fn, uint8_t code) {
  uint8_t b[5] = {address, (uint8_t)(fn | 0x80), code};
  sendFrame(b, 3);
}

static void handleFrame() {
  if (frameOverflow || frameLen != 8 || frame[0] != address) return;   // not for us (or broadcast): stay silent
  if (!crc16modbusOk(frame, 8)) return;                           // bad CRC: ignore
  uint8_t fn = frame[1];
  if (fn != 0x04) { exception(fn, 0x01); return; }                // illegal function
  uint16_t start = (frame[2] << 8) | frame[3], count = (frame[4] << 8) | frame[5];
  // written so that start + count cannot wrap around (16-bit int on AVR)
  if (count == 0 || start >= REG_COUNT || count > REG_COUNT - start) { exception(fn, 0x02); return; }   // illegal address
  uint8_t b[5 + 2 * REG_COUNT];
  b[0] = address; b[1] = 0x04; b[2] = count * 2;
  for (uint16_t i = 0; i < count; i++) {
    b[3 + 2 * i] = (uint16_t)regs[start + i] >> 8;
    b[4 + 2 * i] = regs[start + i] & 0xFF;
  }
  sendFrame(b, 3 + 2 * count);
  digitalWrite(PIN_LED, HIGH);
  ledLit = true;
  ledOn = millis();
}

void setup() {
  MCUSR = 0;
  wdt_disable();                                                  // in case a watchdog reset brought us here
  pinMode(PIN_DE, OUTPUT);
  digitalWrite(PIN_DE, LOW);                                      // receive
  pinMode(PIN_LED, OUTPUT);
  pinMode(PIN_A0SW, INPUT_PULLUP);
  pinMode(PIN_A1SW, INPUT_PULLUP);
  pinMode(PIN_A2SW, INPUT_PULLUP);
  address = readAddress();
  Serial.begin(9600);                                             // Modbus RTU 9600 8N1 (DEC-05)
  dht.begin();
  for (uint8_t i = 0; i < address; i++) { digitalWrite(PIN_LED, HIGH); delay(150); digitalWrite(PIN_LED, LOW); delay(250); }  // show address
  delay(1500);
  updateSensors();
  lastSensors = millis();
#if GPI_USE_WDT
  wdt_enable(WDTO_2S);
#endif
}

void loop() {
#if GPI_USE_WDT
  wdt_reset();
#endif
  while (Serial.available()) {
    uint8_t ch = Serial.read();
    if (frameLen < sizeof(frame)) frame[frameLen++] = ch;
    else frameOverflow = true;
    lastByteUs = micros();
  }
  if (frameLen > 0 && micros() - lastByteUs > FRAME_GAP_US) {    // unsigned differences: rollover-safe
    handleFrame();
    frameLen = 0;
    frameOverflow = false;
  }
  // refresh sensors between requests (not while a frame is arriving)
  if (frameLen == 0 && millis() - lastSensors >= 2500UL) { lastSensors = millis(); updateSensors(); }
  if (ledLit && millis() - ledOn >= 40) { digitalWrite(PIN_LED, LOW); ledLit = false; }   // rollover-safe
}
