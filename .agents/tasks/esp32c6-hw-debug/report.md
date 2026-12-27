# ESP32-C6 hardware debug report (draft, waiting for the user's visual observations)

Device: ESP32-C6 SuperMini on the carrier PCB, firmware `esp32c6-zigbee` (ESPHome 2026.12.2), COM9.
Evidence files: `boot.log` (reset + 45 s capture), `buttons.log` (capture while the user pressed buttons).

## Carrier PCB netlist (from `.agents\tasks\pcb-gerber\pads.txt`)

- U1 = ESP32-C6 SuperMini 2x10. The pin map matches the firmware exactly:
  SDA U1.15 = GPIO19, SCL U1.14 = GPIO20, LED4 U1.18 = GPIO14 -> R4 -> D4, BTN4 U1.6 = GPIO3 -> SW4 (diagonal pins) -> GND.
- **There are no I2C pull-up resistors on the carrier.**
- U2 = BH1750 5-pin module (ADDR tied to GND, so address 0x23). U3 = 4-pin 1.27 mm header (GND, 3V3, SDA, SCL) for the SHT40. U4 = OLED footprint (not fitted).

So a firmware pin error is ruled out. The causes below are hardware or assembly faults.

## Problem 1: temperature, humidity and lux show "unknown"

Evidence (`boot.log`):

```
[I][i2c:301]: Performing bus recovery
[E][component:204]: sht4x.sensor was marked as failed
[E][component:204]: bh1750.sensor was marked as failed
[C][i2c:175]:   SDA Pin: GPIO19  SCL Pin: GPIO20  Frequency: 400000 Hz
[C][i2c:191]:   Recovery: bus successfully recovered
[C][i2c:040]: Results from bus scan:
[C][i2c:042]: Found no devices
[W][sht4x:068]: Get serial number failed
[E][component:143]:   sht4x.sensor is marked FAILED: Communication failed
[E][component:143]:   bh1750.sensor is marked FAILED: Communication failed
```

No device acknowledges at any address. The bus is not shorted to GND, because the recovery succeeded. Both sensors failing together means the shared bus is at fault, not one sensor.

Diagnosis (pending the user's answers): the carrier has no pull-ups, and the OLED module that normally carried them is not fitted. Many BH1750 breakout boards include 4.7k–10k pull-ups, but a bare part or a module without them leaves only the ESP32's ~45k internal pull-ups, which are too weak at 400 kHz. Also check sensor power (3V3 and GND at U2/U3) and the U3 pin order.

## Problem 2: LED 4 does not work

Evidence (`buttons.log`): the firmware sees every button, including Button 4 on GPIO3:

```
[D][main:465]: Button 1 pressed
[D][main:481]: Button 2 pressed
[D][main:497]: Button 3 pressed
[D][main:513]: Button 4 pressed
```

`boot.log` shows LED 4 set up on GPIO14 (ledc channel 3) with no errors. Button 4 and the firmware side of LED 4 both work. The fault is in the LED path GPIO14 (U1.18) -> R4 -> D4 -> GND: D4 fitted backwards, an open or bad R4/D4 solder joint, a dead LED, or the wrong R4 value.

(Pending: the user's report on whether LED 4 lit during the boot chase and whether LEDs 1-3 toggle.)
