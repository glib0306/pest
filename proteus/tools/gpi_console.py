#!/usr/bin/env python3
"""GPI gateway console: talks to a gateway (HC-05 COM port, USB-serial adapter, or a Proteus COMPIM via a
virtual COM pair such as com0com) with the same JSON-line protocol as the Android app (DEC-11).

  python gpi_console.py COM5               # monitor and type commands: info, time, iv 30, scan, hist 0
  python gpi_console.py --selftest         # check CRC implementations against reference values

Requires pyserial (pip install pyserial) except for --selftest.
"""
import json, sys, threading, time

def crc16_ccitt(data: bytes) -> int:            # CRC-16/CCITT-FALSE = Crc16.java = protocol.h
    crc = 0xFFFF
    for b in data:
        crc ^= b << 8
        for _ in range(8):
            crc = ((crc << 1) ^ 0x1021) & 0xFFFF if crc & 0x8000 else (crc << 1) & 0xFFFF
    return crc

def crc16_modbus(data: bytes) -> int:
    crc = 0xFFFF
    for b in data:
        crc ^= b
        for _ in range(8):
            crc = (crc >> 1) ^ 0xA001 if crc & 1 else crc >> 1
    return crc

def build(t, q, **fields):
    body = '{"t":"%s"' % t + "".join(',"%s":%s' % (k, json.dumps(v)) for k, v in fields.items()) + ',"q":%d' % q
    return body + ',"c":"%04X"}\n' % crc16_ccitt(body.encode("ascii"))

def check(line):
    i = line.rfind(',"c":"')
    if i < 0: return False
    return "%04X" % crc16_ccitt(line[:i].encode("ascii")) == line[i + 6:i + 10].upper()

def selftest():
    assert crc16_ccitt(b"123456789") == 0x29B1, "CCITT-FALSE check value"
    assert crc16_modbus(b"123456789") == 0x4B37, "MODBUS check value"
    req = bytes([1, 4, 0, 0, 0, 7]); c = crc16_modbus(req)
    print("Modbus request node 1:", " ".join("%02X" % b for b in req + bytes([c & 0xFF, c >> 8])))
    line = build("set_time", 1, ts=1765360000)
    assert check(line.strip())
    print("example command:", line.strip())
    rd = '{"t":"rd","q":17,"n":2,"ts":1765360000,"T":253,"H":612,"S":512,"L":780,"st":0'
    print("example reading:", rd + ',"c":"%04X"}' % crc16_ccitt(rd.encode()))
    print("self-test OK")

def main():
    if "--selftest" in sys.argv: return selftest()
    import serial
    port = serial.Serial(sys.argv[1], int(sys.argv[2]) if len(sys.argv) > 2 else 9600, timeout=0.2)
    seq = [1]
    def reader():
        buf = b""
        while True:
            buf += port.read(256)
            while b"\n" in buf:
                raw, buf = buf.split(b"\n", 1)
                s = raw.decode("ascii", "replace").strip()
                if s: print(("OK  " if check(s) else "CRC ") + s)
    threading.Thread(target=reader, daemon=True).start()
    print("commands: info | time | iv <s> | scan | hist <from_ts> | quit")
    for cmd in sys.stdin:
        p = cmd.split()
        if not p: continue
        if p[0] == "quit": break
        msg = {"info": lambda: build("info", seq[0]),
               "time": lambda: build("set_time", seq[0], ts=int(time.time())),
               "iv": lambda: build("set_interval", seq[0], s=int(p[1])),
               "scan": lambda: build("scan_nodes", seq[0]),
               "hist": lambda: build("get_hist", seq[0], **{"from": int(p[1]) if len(p) > 1 else 0})}.get(p[0])
        if not msg: print("?"); continue
        line = msg(); seq[0] += 1
        port.write(line.encode("ascii")); print(">>  " + line.strip())

if __name__ == "__main__":
    main()
