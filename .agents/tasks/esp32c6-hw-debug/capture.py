import sys, time, serial

port = "COM9"
out = sys.argv[1]
seconds = float(sys.argv[2])
reset = len(sys.argv) > 3 and sys.argv[3] == "reset"


def open_port():
    s = serial.Serial()
    s.port = port
    s.baudrate = 115200
    s.timeout = 0.2
    s.dtr = False
    s.rts = False
    s.open()
    return s


s = open_port()
if reset:
    # esptool-style hard reset; on Windows re-write DTR so the RTS change is applied
    s.rts = True
    s.dtr = s.dtr
    time.sleep(0.2)
    s.rts = False
    s.dtr = s.dtr
end = time.time() + seconds
total = 0
with open(out, "wb") as f:
    while time.time() < end:
        try:
            data = s.read(4096)
        except serial.SerialException as e:
            print("serial error, reopening:", e, flush=True)
            try:
                s.close()
            except Exception:
                pass
            time.sleep(1)
            try:
                s = open_port()
            except serial.SerialException:
                pass
            continue
        if data:
            total += len(data)
            f.write(data)
            f.flush()
try:
    s.close()
except Exception:
    pass
print("done bytes=%d" % total, flush=True)
