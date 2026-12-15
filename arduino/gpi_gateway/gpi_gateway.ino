/*
 * GPI field gateway — Arduino Nano (ATmega328P, 5 V, 16 MHz)
 *
 * Bluetooth (HC-05, SPP) link to the GPI Android app + its own sensors + RS485 master for up to 8 nodes.
 * Design decisions: DEC-01 (pins), DEC-05 (Modbus), DEC-06 (raw values), DEC-07 (timing),
 * DEC-11 (JSON line protocol with CRC-16/CCITT-FALSE), DEC-12 (identity and time).
 *
 *   D0/D1  MAX485 RO/DI (hardware UART, Modbus RTU 9600 8N1)  — open jumper JP1 to upload over USB
 *   D3     status LED
 *   D4     MAX485 DE + /RE
 *   D5     DHT22 data (10 k pull-up)
 *   D8     HC-05 TXD -> Nano RX  (AltSoftSerial)
 *   D9     Nano TX -> 1k/2k divider -> HC-05 RXD (AltSoftSerial)
 *   D10-13 microSD (CS, MOSI, MISO, SCK)
 *   A0     capacitive soil moisture sensor (raw ADC)
 *   A1     LDR divider (raw ADC; the app shows a relative light index, never lux)
 *   A4/A5  I2C: DS3231 RTC (+ optional BH1750)
 *
 * Phone -> gateway: info, set_time{ts}, set_interval{s}, scan_nodes, get_hist{from}
 * Gateway -> phone: rd, hb, ns, info, ack, err      (one JSON object per line, <= 128 bytes)
 *
 * Build options (config.h): GPI_USE_SD, GPI_USE_BH1750, GPI_SIM (Proteus).
 */
#include "config.h"
#include <EEPROM.h>
#include <avr/wdt.h>
#include <Wire.h>
#include <AltSoftSerial.h>
#include <DHT.h>
#include <RTClib.h>
#if GPI_USE_SD
#include <SPI.h>
#include <SD.h>
#endif
#if GPI_USE_BH1750
#include <BH1750.h>
#endif
#include "protocol.h"

// ----------------------------------------------------------------------------------------------- pins
const uint8_t PIN_LED = 3, PIN_DE = 4, PIN_DHT = 5, PIN_SD_CS = 10, PIN_SOIL = A0, PIN_LDR = A1;

// ------------------------------------------------------------------------------------------- objects
AltSoftSerial bt;                 // RX D8, TX D9 (fixed by the library: Timer1)
DHT dht(PIN_DHT, DHT22);
RTC_DS3231 rtc;
#if GPI_USE_BH1750
BH1750 lux;
#endif

// --------------------------------------------------------------------------------------------- state
struct Node {
  int16_t T, H, S, L;             // T, H x10; S, L raw ADC
  uint16_t st, fw, up;
  uint8_t misses;                 // consecutive polling cycles without an answer
  bool known, online, fresh;
};
Node nodes[GPI_MAX_NODES + 1];    // [0] = the gateway's own sensors

uint16_t serialNo;
uint16_t seqNo = 1;
uint16_t pollSec = GPI_POLL_DEFAULT_S;
uint32_t lastPoll = 0, lastHb = 0, lastLog = 0, lastDht = 0, lastBlink = 0;
bool rtcPresent = false, rtcOk = false, sdOk = false;
uint8_t cycle = 0;
uint32_t lastBusUs = 0;                 // last RS485 activity (for the 3.5-character gap)

// scan_nodes and get_hist are long: they are acknowledged at once and run from loop(), never from inside
// pollAll(), so commands can be serviced while the bus is being polled without re-entering it
bool scanPending = false, histPending = false;
uint32_t histFrom = 0;

char rx[GPI_RX_MAX + 2];                // phone commands are short (< 64 bytes)
uint8_t rxLen = 0;
bool rxDrop = false;                    // an over-long line is being skipped up to its '\n'

static void serviceBt();

static inline void feedWdt() {
#if GPI_USE_WDT
  wdt_reset();
#endif
}
char tx[GPI_LINE_MAX + 2];
#if GPI_USE_BH1750
int32_t luxNow = -1;
#endif


// ===================================================================================== JSON lines
// Builds tx = body + ,"c":"XXXX"}\n where XXXX = CRC-16/CCITT-FALSE over the body (DEC-11).
static void sendBody(uint8_t len) {
  const uint8_t maxBody = GPI_LINE_MAX - 13;                      // room for ,"c":"XXXX"}\n
  if (len > maxBody) len = maxBody;                               // never write past tx (cannot happen today)
  uint16_t crc = crc16ccitt((const uint8_t *)tx, len);
  len += snprintf_P(tx + len, sizeof(tx) - len, PSTR(",\"c\":\"%04X\"}\n"), crc);
  bt.write((const uint8_t *)tx, len);
}

static uint32_t nowTs() {
  if (!rtcOk) return 0;           // 0 = clock unknown: the app stamps the reading with phone time
  uint32_t t = rtc.now().unixtime();
  if (t < 1600000000UL || t > 4102444800UL) { rtcOk = false; return 0; }   // RTC lost or I2C failure
  return t;
}

static uint16_t gatewayStatus() {
  uint16_t st = nodes[0].st;
  if (!rtcOk) st |= ST_RTC;
#if GPI_USE_SD
  if (!sdOk) st |= ST_SD;
#endif
  for (uint8_t a = 1; a <= GPI_MAX_NODES; a++) if (nodes[a].known && !nodes[a].online) { st |= ST_BUS; break; }
  return st;
}

static void sendReading(uint8_t n, uint32_t ts, const Node &d, bool hist) {
  uint8_t len;
  // live gateway readings carry the current gateway status; logged ones keep the status stored with them
  uint16_t st = (n == 0 && !hist) ? gatewayStatus() : d.st;
  if (d.st & ST_DHT)
    len = snprintf_P(tx, sizeof(tx), PSTR("{\"t\":\"rd\",\"q\":%u,\"n\":%u,\"ts\":%lu,\"S\":%d,\"L\":%d,\"st\":%u"),
                     seqNo++, n, ts, d.S, d.L, st);
  else
    len = snprintf_P(tx, sizeof(tx), PSTR("{\"t\":\"rd\",\"q\":%u,\"n\":%u,\"ts\":%lu,\"T\":%d,\"H\":%d,\"S\":%d,\"L\":%d,\"st\":%u"),
                     seqNo++, n, ts, d.T, d.H, d.S, d.L, st);
#if GPI_USE_BH1750
  if (n == 0 && !hist && luxNow >= 0) len += snprintf_P(tx + len, sizeof(tx) - len, PSTR(",\"X\":%ld"), luxNow);
#endif
  if (hist) len += snprintf_P(tx + len, sizeof(tx) - len, PSTR(",\"h\":1"));
  sendBody(len);
}

static void sendAck(uint16_t q, bool ok, uint8_t err) {
  uint8_t len = ok ? snprintf_P(tx, sizeof(tx), PSTR("{\"t\":\"ack\",\"q\":%u,\"r\":%u,\"ok\":1"), seqNo++, q)
                   : snprintf_P(tx, sizeof(tx), PSTR("{\"t\":\"ack\",\"q\":%u,\"r\":%u,\"ok\":0,\"e\":%u"), seqNo++, q, err);
  sendBody(len);
}

static void sendErr(uint8_t code, const char *msgP) {
  uint8_t len = snprintf_P(tx, sizeof(tx), PSTR("{\"t\":\"err\",\"q\":%u,\"e\":%u,\"m\":\"%S\""), seqNo++, code, msgP);
  sendBody(len);
}

static int freeRam() {
  extern int __heap_start, *__brkval;
  int v;
  return (int)&v - (__brkval == 0 ? (int)&__heap_start : (int)__brkval);
}

static void sendInfo() {
  uint8_t known = 0;
  for (uint8_t a = 1; a <= GPI_MAX_NODES; a++) if (nodes[a].known) known++;
  uint8_t len = snprintf_P(tx, sizeof(tx), PSTR("{\"t\":\"info\",\"q\":%u,\"gw\":\"GW-%04X\",\"fw\":\"%S\",\"iv\":%u,\"nodes\":%u,\"rtc\":%u,\"sd\":%u,\"fr\":%d"),
                           seqNo++, serialNo, PSTR(GPI_FW_VERSION), pollSec, known, rtcOk, sdOk, freeRam());
  sendBody(len);
}

static void sendHeartbeat() {
  uint8_t on = 0;
  for (uint8_t a = 1; a <= GPI_MAX_NODES; a++) if (nodes[a].online) on++;
  uint8_t len = snprintf_P(tx, sizeof(tx), PSTR("{\"t\":\"hb\",\"q\":%u,\"ts\":%lu,\"up\":%lu,\"on\":%u,\"st\":%u"),
                           seqNo++, nowTs(), millis() / 60000UL, on, gatewayStatus());
  sendBody(len);
}

static void sendNodeStatus(uint8_t a, bool on) {
  uint8_t len = snprintf_P(tx, sizeof(tx), PSTR("{\"t\":\"ns\",\"q\":%u,\"n\":%u,\"on\":%u"), seqNo++, a, on ? 1 : 0);
  sendBody(len);
}

// ======================================================================================== sensors
static int readAvg(uint8_t pin) {
  uint16_t sum = 0;
  for (uint8_t i = 0; i < 8; i++) { sum += analogRead(pin); delayMicroseconds(200); }
  return sum / 8;
}

static void readLocal() {
  Node &g = nodes[0];
  g.st = 0;
  if (millis() - lastDht >= 2100UL || lastDht == 0) {          // DHT22: at most every 2 s (DEC-07)
    lastDht = millis();
    float h = dht.readHumidity(), t = dht.readTemperature();
    if (isnan(h) || isnan(t)) g.st |= ST_DHT;
    else { g.T = (int16_t)lround(t * 10); g.H = (int16_t)lround(h * 10); }
  }
  g.S = readAvg(PIN_SOIL);
  g.L = readAvg(PIN_LDR);
  if (g.S < 5 || g.S > 1018) g.st |= ST_SOIL;                  // open or shorted sensor
  if (g.L < 2 || g.L > 1021) g.st |= ST_LDR;
#if GPI_USE_BH1750
  float lx = lux.readLightLevel();
  luxNow = lx < 0 ? -1 : (int32_t)lx;
#endif
  g.fresh = true;
  g.online = true;
}

// ================================================================================ RS485 / Modbus
static void rs485Tx(bool on) { digitalWrite(PIN_DE, on ? HIGH : LOW); }

// Reads the 7 input registers of node a (function 0x04). Returns true on a valid answer.
static bool pollNode(uint8_t a) {
  uint8_t req[8] = {a, 0x04, 0x00, 0x00, 0x00, GPI_REG_COUNT, 0, 0};
  uint16_t c = crc16modbus(req, 6);
  req[6] = c & 0xFF; req[7] = c >> 8;
  for (uint8_t attempt = 0; attempt < 3; attempt++) {             // 3 tries x 200 ms (DEC-05)
    feedWdt();
    // Modbus RTU needs 3.5 characters of silence before a request; without it the previous node's answer
    // and this request run together into one frame at the receivers and the first try is lost
    while (Serial.available()) { Serial.read(); lastBusUs = micros(); }
    while (micros() - lastBusUs < GPI_FRAME_GAP_US) {
      if (Serial.available()) { Serial.read(); lastBusUs = micros(); }
    }
    rs485Tx(true);
    Serial.write(req, 8);
    Serial.flush();                                               // wait for the last stop bit
    rs485Tx(false);
    uint8_t resp[5 + 2 * GPI_REG_COUNT];
    uint8_t n = 0;
    uint32_t t0 = millis();
    while (millis() - t0 < GPI_MODBUS_TIMEOUT_MS && n < sizeof(resp)) {
      if (Serial.available()) {
        resp[n++] = Serial.read();
        if (n == 5 && (resp[1] & 0x80)) break;                    // exception answer: no need to wait it out
      }
      serviceBt();                                                // phone commands keep flowing while we wait
    }
    lastBusUs = micros();
    if (n == sizeof(resp) && resp[0] == a && resp[1] == 0x04 && resp[2] == 2 * GPI_REG_COUNT) {
      if (crc16modbusOk(resp, n)) {
        Node &d = nodes[a];
        d.T = (int16_t)((resp[3] << 8) | resp[4]);
        d.H = (int16_t)((resp[5] << 8) | resp[6]);
        d.S = (int16_t)((resp[7] << 8) | resp[8]);
        d.L = (int16_t)((resp[9] << 8) | resp[10]);
        d.st = (resp[11] << 8) | resp[12];
        d.fw = (resp[13] << 8) | resp[14];
        d.up = (resp[15] << 8) | resp[16];
        return true;
      }
    }
  }
  return false;
}

static void pollAll(bool scan) {
  uint32_t ts = nowTs();
  readLocal();
  sendReading(0, ts, nodes[0], false);
  for (uint8_t a = 1; a <= GPI_MAX_NODES; a++) {
    Node &d = nodes[a];
    // known nodes every cycle; unknown addresses only on scan_nodes and every 10th cycle
    if (!d.known && !scan && (cycle % 10) != 0) continue;
    bool ok = pollNode(a);
    if (ok) {
      d.misses = 0;
      d.fresh = true;
      if (!d.known || !d.online) { d.known = true; d.online = true; sendNodeStatus(a, true); }
      sendReading(a, ts, d, false);
    } else if (d.known) {
      d.fresh = false;
      if (d.online && ++d.misses >= 3) { d.online = false; sendNodeStatus(a, false); }   // OFFLINE after 3 cycles
    }
    // phone bytes wait in the AltSoftSerial buffer (80 B) while the bus is polled
  }
  cycle++;
}

// ======================================================================================== microSD
#if GPI_USE_SD
// One CSV file per day: /YYMMDD.CSV, lines "ts,n,T,H,S,L,st"
static void dayFile(char *name, uint32_t ts) {
  DateTime d(ts);
  snprintf_P(name, 13, PSTR("%02u%02u%02u.CSV"), d.year() % 100, d.month(), d.day());
}

static void logAll() {
  uint32_t ts = nowTs();
  if (!rtcOk) return;
  if (!sdOk) {                                                    // card removed or failed: try again every log
    SD.end();                                                     // interval, so a re-inserted card resumes logging
    sdOk = SD.begin(PIN_SD_CS);
    feedWdt();
    if (!sdOk) return;
  }
  char name[13];
  dayFile(name, ts);
  File f = SD.open(name, FILE_WRITE);
  if (!f) { sdOk = false; return; }
  for (uint8_t a = 0; a <= GPI_MAX_NODES; a++) {
    Node &d = nodes[a];
    if (!d.fresh) continue;
    f.print(ts); f.print(','); f.print(a); f.print(',');
    f.print(d.T); f.print(','); f.print(d.H); f.print(',');
    f.print(d.S); f.print(','); f.print(d.L); f.print(',');
    f.println(a == 0 ? gatewayStatus() : d.st);
  }
  f.close();
}

// Sends logged readings newer than 'from' (at most GPI_HIST_MAX lines per request, newest days last).
static void sendHistory(uint32_t from) {
  uint32_t now = nowTs();
  if (!sdOk || !rtcOk) return;
  if (from < now - GPI_HIST_DAYS * 86400UL) from = now - GPI_HIST_DAYS * 86400UL;   // no overflow for a huge 'from'
  rxLen = 0;                                                      // rx is reused below: drop any partial command
  uint16_t sent = 0;
  char name[13];
  char *line = rx;                                                // the command is already parsed: reuse its buffer
  for (uint32_t day = from - (from % 86400UL); day <= now && sent < GPI_HIST_MAX; day += 86400UL) {
    dayFile(name, day);
    feedWdt();
    File f = SD.open(name, FILE_READ);
    if (!f) continue;
    while (f.available() && sent < GPI_HIST_MAX) {
      feedWdt();                                                  // 500 lines at 9600 baud take about a minute
      uint8_t n = f.readBytesUntil('\n', line, GPI_RX_MAX);
      line[n] = 0;
      static Node d;
      unsigned long ts; unsigned int addr, st; int T, H, S, L;
      if (sscanf_P(line, PSTR("%lu,%u,%d,%d,%d,%d,%u"), &ts, &addr, &T, &H, &S, &L, &st) != 7) continue;
      if (ts <= from || addr > GPI_MAX_NODES) continue;
      d.T = T; d.H = H; d.S = S; d.L = L; d.st = st;
      sendReading(addr, ts, d, true);
      sent++;
      bt.flushOutput();
    }
    f.close();
  }
  rxLen = 0;
}
#endif

// ================================================================================ phone commands
static bool jsonNum(const char *line, const char *keyP, uint32_t &out) {
  char key[12];
  strncpy_P(key, keyP, sizeof(key));
  const char *p = strstr(line, key);
  if (!p) return false;
  p += strlen(key);
  while (*p == ' ') p++;
  if (*p < '0' || *p > '9') return false;
  out = strtoul(p, NULL, 10);
  return true;
}

static bool isType(const char *line, const char *typeP) {
  char key[24];
  snprintf_P(key, sizeof(key), PSTR("\"t\":\"%S\""), typeP);
  return strstr(line, key) != NULL;
}

static void handleLine(char *line) {
  // CRC check: the CRC covers everything before ,"c":"
  char *c = strstr_P(line, PSTR(",\"c\":\""));
  if (!c || strlen(c) < 10) { sendErr(1, PSTR("no crc")); return; }
  uint16_t want = (uint16_t)strtoul(c + 6, NULL, 16);
  if (crc16ccitt((const uint8_t *)line, c - line) != want) { sendErr(2, PSTR("bad crc")); return; }
  *c = 0;
  uint32_t q = 0, v = 0;
  jsonNum(line, PSTR("\"q\":"), q);

  if (isType(line, PSTR("info"))) { sendInfo(); sendAck(q, true, 0); }
  else if (isType(line, PSTR("set_time"))) {
    if (!rtcPresent) rtcPresent = rtc.begin();                    // module plugged in after power-up?
    if (rtcPresent && jsonNum(line, PSTR("\"ts\":"), v) && v > 1600000000UL) {
      rtc.adjust(DateTime(v));
      rtcOk = true;
      sendAck(q, true, 0);
    } else sendAck(q, false, 3);                                  // bad time or no RTC: rtc stays 0 in info
  }
  else if (isType(line, PSTR("set_interval"))) {
    if (jsonNum(line, PSTR("\"s\":"), v) && v >= 10 && v <= 3600) {
      pollSec = v;
      EEPROM.put(GPI_EE_INTERVAL, pollSec);
      sendAck(q, true, 0);
    } else sendAck(q, false, 3);
  }
  else if (isType(line, PSTR("scan_nodes"))) { sendAck(q, true, 0); scanPending = true; }
  else if (isType(line, PSTR("get_hist"))) {
    if (!jsonNum(line, PSTR("\"from\":"), v)) v = 0;
    sendAck(q, true, 0);
    histFrom = v;
    histPending = true;
  }
  else sendAck(q, false, 4);                                      // unknown command
}

static void serviceBt() {
  while (bt.available()) {
    char ch = bt.read();
    if (ch == '\n') {
      rx[rxLen] = 0;
      if (rxLen > 0 && !rxDrop) handleLine(rx);
      rxLen = 0;
      rxDrop = false;
    } else if (ch != '\r' && !rxDrop) {
      if (rxLen < GPI_RX_MAX) rx[rxLen++] = ch;
      else { rxLen = 0; rxDrop = true; }                          // too long: skip the rest of this line
    }
  }
}

// ===================================================================================== setup/loop
void setup() {
  MCUSR = 0;
  wdt_disable();                                                  // in case a watchdog reset brought us here
  pinMode(PIN_LED, OUTPUT);
  pinMode(PIN_DE, OUTPUT);
  rs485Tx(false);
  Serial.begin(9600);                                             // Modbus RTU master (DEC-05)
  bt.begin(GPI_BT_BAUD);
  dht.begin();
  Wire.begin();
  Wire.setWireTimeout(25000, true);                               // a stuck I2C bus (RTC/BH1750) must not hang us

  EEPROM.get(GPI_EE_SERIAL, serialNo);
  if (serialNo == 0xFFFF || serialNo == 0) {                      // first boot: make a serial number
    randomSeed(analogRead(A2) ^ (analogRead(A3) << 3) ^ micros());
    serialNo = random(1, 0xFFFE);
    EEPROM.put(GPI_EE_SERIAL, serialNo);
  }
  EEPROM.get(GPI_EE_INTERVAL, pollSec);
  if (pollSec < 10 || pollSec > 3600) pollSec = GPI_POLL_DEFAULT_S;

  rtcPresent = rtc.begin();
  rtcOk = rtcPresent && !rtc.lostPower();
#if GPI_USE_SD
  sdOk = SD.begin(PIN_SD_CS);
#endif
#if GPI_USE_BH1750
  lux.begin();
#endif
  memset(nodes, 0, sizeof(nodes));
  delay(2000);                                                    // DHT22 warm-up
  sendInfo();
  pollAll(true);                                                  // find the nodes at power-up
  lastPoll = lastHb = lastLog = millis();
#if GPI_USE_WDT
  wdt_enable(WDTO_8S);                                            // longest step: one node, 3 x 200 ms; SD init <= 2 s
#endif
}

void loop() {
  feedWdt();
  serviceBt();
  if (scanPending) { scanPending = false; pollAll(true); lastPoll = millis(); }
  if (histPending) {
    histPending = false;
#if GPI_USE_SD
    sendHistory(histFrom);
#endif
  }
  uint32_t now = millis();
  if (now - lastPoll >= (uint32_t)pollSec * 1000UL) { lastPoll = now; pollAll(false); }
  if (now - lastHb >= GPI_HB_MS) { lastHb = now; sendHeartbeat(); }
#if GPI_USE_SD
  if (now - lastLog >= GPI_LOG_MS) { lastLog = now; logAll(); }
#endif
  // LED: short blink every 2 s when healthy, fast blink on a fault
  uint16_t period = gatewayStatus() ? 250 : 2000;
  if (now - lastBlink >= period) { lastBlink = now; digitalWrite(PIN_LED, HIGH); }
  if (now - lastBlink >= 60) digitalWrite(PIN_LED, LOW);
}
