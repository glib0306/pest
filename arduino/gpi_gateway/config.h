// GPI gateway configuration
#pragma once

#define GPI_FW_VERSION      "1.0.0"
#define GPI_MAX_NODES       8          // DEC-04 (addresses 1..8)
#define GPI_REG_COUNT       7          // DEC-05 input registers 0..6
#define GPI_MODBUS_TIMEOUT_MS 200      // DEC-05
#define GPI_FRAME_GAP_US    4000UL     // Modbus RTU: >= 3.5 character times of bus silence before a request
#define GPI_POLL_DEFAULT_S  60         // DEC-07 (10..3600, set from the app)
#define GPI_HB_MS           10000UL    // DEC-11 heartbeat
#define GPI_LOG_MS          300000UL   // DEC-07 microSD log every 5 min
#define GPI_BT_BAUD         9600       // HC-05 data-mode baud rate (set with AT+UART=9600,0,0)
#define GPI_LINE_MAX        128        // DEC-11 max line length (gateway -> phone)
#define GPI_RX_MAX          80         // phone -> gateway command line
#define GPI_HIST_MAX        500        // readings per get_hist request
#define GPI_HIST_DAYS       30         // history window on the card

#define GPI_EE_SERIAL       0          // EEPROM: uint16 serial number
#define GPI_EE_INTERVAL     2          // EEPROM: uint16 polling interval (s)

// Options
#ifndef GPI_USE_SD
#define GPI_USE_SD          1          // microSD logging + get_hist
#endif
#ifndef GPI_USE_WDT
#define GPI_USE_WDT         1          // 8 s watchdog: restarts the gateway if it hangs (I2C, SD, ...)
#endif
#ifndef GPI_USE_BH1750
#define GPI_USE_BH1750      0          // optional BH1750 lux sensor on I2C (sends "X" = lux)
#endif
#ifdef GPI_SIM                         // Proteus: no SD card model needed, faster cycles
#undef  GPI_USE_SD
#define GPI_USE_SD          0
#undef  GPI_POLL_DEFAULT_S
#define GPI_POLL_DEFAULT_S  10
#endif
