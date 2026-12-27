import serial, time, sys

# usage: read_log.py PORT SECONDS OUTFILE [reset]
port = sys.argv[1]
secs = float(sys.argv[2])
out = sys.argv[3]
reset = len(sys.argv) > 4 and sys.argv[4] == "reset"

end = time.time() + secs
with open(out, "wb") as f:
    s = None
    while time.time() < end:
        try:
            if s is None:
                s = serial.Serial(port, 115200, timeout=0.2)
                if reset:
                    s.dtr = False
                    s.rts = True
                    time.sleep(0.2)
                    s.rts = False
                    reset = False
            data = s.read(4096)
            if data:
                f.write(data)
                f.flush()
        except Exception as e:
            # Port disappears while the chip reboots after OTA/crash; reopen it.
            f.write(("\n[capture] port error: %s\n" % e).encode())
            f.flush()
            try:
                if s: s.close()
            except Exception:
                pass
            s = None
            time.sleep(0.5)
    if s:
        s.close()
