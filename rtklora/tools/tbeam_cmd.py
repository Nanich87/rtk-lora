#!/usr/bin/env python3
"""Send console commands to an rtklora board (base or rover) and print its '#' replies.

  tbeam_cmd.py PORT link                      # show net + key fingerprint
  tbeam_cmd.py PORT "net 7"
  tbeam_cmd.py PORT --key-file secret.key     # set key without putting it on the command line
  tbeam_cmd.py --new-key secret.key           # generate a random key file (mode 600)

Opening the port does not reset the board (DTR held, RTS released).
"""
import argparse, os, secrets, sys, time


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument('port', nargs='?')
    ap.add_argument('cmd', nargs='*')
    ap.add_argument('--key-file')
    ap.add_argument('--new-key', metavar='FILE')
    ap.add_argument('--wait', type=float, default=4.0)
    a = ap.parse_args()

    if a.new_key:
        if os.path.exists(a.new_key):
            sys.exit(f'{a.new_key} exists, not overwriting')
        fd = os.open(a.new_key, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
        os.write(fd, (secrets.token_urlsafe(24) + '\n').encode())
        os.close(fd)
        print(f'new key written to {a.new_key}')
        if not a.port:
            return
    if not a.port:
        ap.error('port required')

    lines = list(a.cmd)
    if a.key_file:
        key = open(a.key_file).read().strip()
        if len(key) < 8 or any(c in key for c in '\r\n'):
            sys.exit('key must be one line, >= 8 chars')
        lines.insert(0, 'key ' + key)
    if not lines:
        lines = ['link']

    import serial
    s = serial.Serial()
    s.port, s.baudrate, s.timeout = a.port, 115200, 0.1
    # T-Beam auto-reset: EN is pulled low only while RTS=1 and DTR=0. Linux raises
    # both on open; keeping DTR=1 and dropping RTS never passes through that state.
    s.dtr, s.rts = True, False
    s.open()
    buf = b''
    # if the board did reboot anyway, wait until its setup() is done
    end = time.time() + 1.5
    while time.time() < end:
        buf += s.read(4096)
    if b'# rtklora' in buf:
        end = time.time() + 12
        while b'# GPS sw' not in buf and time.time() < end:
            buf += s.read(4096)
    buf = b''
    for ln in lines:
        s.write(ln.encode() + b'\n')
        end = time.time() + a.wait
        while time.time() < end:
            buf += s.read(4096)
            while b'\n' in buf:
                raw, buf = buf.split(b'\n', 1)
                i = raw.rfind(b'# ')          # text line may follow binary bytes
                if i < 0:
                    continue
                t = raw[i:].decode('ascii', 'replace').strip()
                if not t.startswith(('# base ep=', '# rover rx=')):   # skip periodic status
                    print(t)
    s.close()


if __name__ == '__main__':
    main()
