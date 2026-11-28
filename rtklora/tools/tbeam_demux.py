#!/usr/bin/env python3
"""Split the rtklora ROVER USB stream into its parts.

The rover writes three things to one serial port:
  * UBX frames  (B5 62 ...)  - its own NEO-6M RXM-RAW / RXM-SFRB
  * RTCM3 frames (D3 ...)    - corrections received from the base over LoRa
  * text lines starting '#'  - status
Every binary frame is checksum-verified before it is passed on.

Live (needs pyserial):
  tbeam_demux.py /dev/ttyUSB1                 -> TCP 127.0.0.1:5001 (UBX), :5002 (RTCM3)
  tbeam_demux.py /dev/ttyUSB1 --log run1      -> also run1.ubx / run1.rtcm3
Offline (raw capture file):
  tbeam_demux.py --file capture.bin --log run1

RTKLIB: rover input  tcpcli://localhost:5001  format ubx  option -TADJ=1
        base  input  tcpcli://localhost:5002  format rtcm3
"""
import argparse, socket, sys, threading, time


def crc24q(b):
    crc = 0
    for x in b:
        crc ^= x << 16
        for _ in range(8):
            crc <<= 1
            if crc & 0x1000000:
                crc ^= 0x1864CFB
    return crc & 0xFFFFFF


class Splitter:
    """Incremental parser; feed() returns list of (kind, bytes)."""

    def __init__(self):
        self.buf = bytearray()

    def feed(self, data):
        self.buf += data
        out, b = [], self.buf
        while b:
            c = b[0]
            if c == 0xB5:
                if len(b) < 6:
                    break
                if b[1] != 0x62:
                    del b[0]; continue
                n = b[4] | b[5] << 8
                if n > 2000:
                    del b[0]; continue
                if len(b) < n + 8:
                    break
                ca = cb = 0
                for x in b[2:n + 6]:
                    ca = (ca + x) & 255; cb = (cb + ca) & 255
                if ca == b[n + 6] and cb == b[n + 7]:
                    out.append(('ubx', bytes(b[:n + 8]))); del b[:n + 8]
                else:
                    del b[0]
            elif c == 0xD3:
                if len(b) < 3:
                    break
                if b[1] & 0xFC:
                    del b[0]; continue
                n = (b[1] & 3) << 8 | b[2]
                if len(b) < n + 6:
                    break
                if crc24q(b[:n + 3]) == int.from_bytes(b[n + 3:n + 6], 'big'):
                    out.append(('rtcm', bytes(b[:n + 6]))); del b[:n + 6]
                else:
                    del b[0]
            elif c == 0x23:  # '#'
                e = b.find(b'\n')
                if e < 0:
                    if len(b) > 300:
                        del b[0]
                    break
                out.append(('text', bytes(b[:e]).decode('ascii', 'replace').strip()))
                del b[:e + 1]
            else:
                del b[0]
        return out


class TcpFanout:
    def __init__(self, port):
        self.clients, self.lock = [], threading.Lock()
        s = socket.socket(); s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        s.bind(('127.0.0.1', port)); s.listen(4)
        threading.Thread(target=self._accept, args=(s,), daemon=True).start()

    def _accept(self, s):
        while True:
            c, _ = s.accept()
            with self.lock:
                self.clients.append(c)

    def send(self, data):
        with self.lock:
            for c in self.clients[:]:
                try:
                    c.sendall(data)
                except OSError:
                    self.clients.remove(c)


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument('port', nargs='?')
    ap.add_argument('--file')
    ap.add_argument('--baud', type=int, default=115200)
    ap.add_argument('--ubx-port', type=int, default=5001)
    ap.add_argument('--rtcm-port', type=int, default=5002)
    ap.add_argument('--log', help='prefix for .ubx/.rtcm3 log files')
    a = ap.parse_args()
    if not a.port and not a.file:
        ap.error('give a serial port or --file')

    logs = {}
    if a.log:
        logs = {'ubx': open(a.log + '.ubx', 'wb'), 'rtcm': open(a.log + '.rtcm3', 'wb')}
    sp, counts = Splitter(), {'ubx': 0, 'rtcm': 0, 'text': 0}

    if a.file:
        with open(a.file, 'rb') as f:
            for kind, data in sp.feed(f.read()):
                counts[kind] += 1
                if kind == 'text':
                    print(data, file=sys.stderr)
                elif kind in logs:
                    logs[kind].write(data)
        print('frames:', counts, file=sys.stderr)
        return

    import serial  # pyserial
    outs = {'ubx': TcpFanout(a.ubx_port), 'rtcm': TcpFanout(a.rtcm_port)}
    ser = serial.Serial()
    ser.port, ser.baudrate, ser.timeout = a.port, a.baud, 0.1
    ser.dtr, ser.rts = True, False     # T-Beam resets only on RTS=1,DTR=0: never pass through it
    ser.open()
    print(f'# demux {a.port}: UBX -> :{a.ubx_port}, RTCM3 -> :{a.rtcm_port}', file=sys.stderr)
    try:
        while True:
            for kind, data in sp.feed(ser.read(4096)):
                counts[kind] += 1
                if kind == 'text':
                    print(time.strftime('%H:%M:%S'), data, file=sys.stderr, flush=True)
                    continue
                outs[kind].send(data)
                if kind in logs:
                    logs[kind].write(data); logs[kind].flush()
    except KeyboardInterrupt:
        print('frames:', counts, file=sys.stderr)


if __name__ == '__main__':
    main()
