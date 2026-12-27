# OSTYX remote key fob — final printable

Designed & made by **SUHAIL** (OSTYX).
An ESP32-C6 key fob for scooter lock / unlock / seat unlock, built from a Seeed XIAO ESP32-C6, a perf board with 3 tact switches, and a 200 mAh LiPo.

## Files in this folder

| File | What it is |
|---|---|
| `OSTYX_remote_key_X2D_PETG_black-white.gcode.3mf` | **Sliced, ready-to-print** Bambu Studio project for the Bambu Lab X2D. All parts are on one plate. |
| `OSTYX_screen_key_caps_x5_plus0.9mm_X2D_PETG_black.gcode.3mf` | **5 × OSTYX screen key caps** (+0.9 mm size) for the OSTYX desk screen. Separate file because the caps need 0.10 mm layers. About 6 min, 0.47 g black PETG. |
| `remote_key_dimensions_1to1_A4.pdf` | **1:1 scale** verification sheet. Print at **100% / Actual size**, check the 100 mm bars, then lay the parts on it. |
| `remote_key_dimensions_A4.pdf` | Dimension drawings: top view, sections, full dimension table. |
| `renders/` | Previews: `1_fob`, `2_front`, `3_back`, `4_exploded`, `5_inside`, `6_usb_cover`. |

The editable source is in `../design/`. To rebuild everything into this folder, run `../design/build_all.sh`.

## Print settings (already applied in the .gcode.3mf)

- **Printer:** Bambu Lab X2D, 0.4 mm nozzle, Textured PEI plate
- **Filament 1:** PETG black (ELEGOO Rapid PETG) for the body, keys, guide block and badge
- **Filament 2:** PETG white for the inlay text and icons, and the LED light pipes
- **Settings:** 0.16 mm layers (0.2 mm first layer), 3 walls, 5 top / 4 bottom layers, 25 % gyroid infill
- **Supports:** none. Prime tower on, no brim.
- **Estimate:** about 1 h 29 min, 20.9 g black + 2.95 g white

### Parts on the plate

| Part | Print orientation | Colours |
|---|---|---|
| Bottom shell (tray) | floor down | black |
| Top shell (lid) | **top face up** (text and icons are on top, never on the plate) | black + white "OLA", R / B |
| Unlock key | flange down | black + white open padlock |
| Lock key | flange down | black + white padlock + pairing waves |
| Seat-unlock key | flange down | black + white open-box / up-arrow |
| Guide block | upright | black + white light-pipe cores |
| Back badge | face up | black + white "OSTYX / DESIGNED & MADE BY / SUHAIL" |
| USB-C dust cover (tethered) | front face down (flat) | black |

### OSTYX screen key caps (separate print)

- **What they are:** clicky strikers for the OSTYX desk screen keys. Each one slides over a printed key tip, and its domed nose presses the 6 × 6 switch plunger.
- **Size:** +0.9 mm, 5 pieces. This is the size marked with **3 notches** on the rim (notches n = +(0.6 + 0.1 n) mm).
- **Print:** PETG black, 0.10 mm layers, rim down and dome up, no supports. The 0.10 mm profile is copied from `ostyx screen key caps`.
- **Other sizes:** STLs and the source are in `../../ostyx screen key caps/`. To change the size or count, edit `../design/print/assemble_keycaps.json` and run `build_all.sh`.

## Key functions

| Key | Position | Function |
|---|---|---|
| Open padlock (left) | upper left | **Unlock** |
| Padlock + waves (right) | upper right | **Lock**. **Long press = pairing.** |
| Box + up arrow (bottom pill) | centre | **Seat / boot unlock** |
| R / B pin holes (top) | next to the LED dots | XIAO on-board **R**eset / **B**oot buttons (use a paper clip) |
| R / B LED dots (top) | white light pipes | XIAO LEDs: B = button feedback, R = battery / charge |

## Bill of materials

- Seeed Studio XIAO ESP32-C6
- Perf board 26.7 × 45 × 1.6 mm
- 3 × tact switch KFC-A06B-4.3 (6 × 6 × 4.3 mm, 2-pin long leg)
- LiPo 3.7 V 200 mAh (Witty Fox), 27 × 13 × 3–4 mm
- A strap or keyring through the 13 × 3.8 mm slot
- A drop of CA (super) glue for the USB-C cover's anchor pin. Optional: a dot for the back badge.

## Verified layout (mm, perf board bottom-left corner = 0,0, strap end at the bottom)

- **Perf board:** 26.7 × 45. It rests on the XIAO RF shield, and the shield edge is flush with the perf **top** edge.
- **Switches** (measured from the perf **top** edge):
  - LOCK / UNLOCK bodies start 12 mm down, centres at (3.35, 30) and (23.35, 30).
  - SEAT body starts 24 mm down, centre at (13.35, 18).
  - All three are 10 mm apart horizontally.
- **LiPo:** x 6.85–19.85, y 21–48. It sits between LOCK and UNLOCK and overhangs the perf top edge by 3 mm.
- **XIAO:** sits under the battery end, x 4.46–22.24, y 30.75–51.71. The USB-C port exits the top end.
- **Stack heights** (above the floor top): XIAO PCB 1.0 → shield / perf bottom 4.05 → perf top 5.65 → switch stem 9.95 → lid underside 10.10 → lid top 12.70.
- **Outer size:** 68.2 × 33.7 × 14.1 mm, including the keys.

## Assembly

1. **Back badge:** press it, face out, into the pocket on the back of the tray. Add a dot of glue if it's loose.
2. **Guide block:** slide it onto the XIAO's USB end, with the USB-C going through the block's tunnel. Do this **before** fitting the electronics into the tray, because the block's lower lip goes under the LiPo overhang.
3. **Electronics into the tray:**
   - Lower the XIAO, perf board and LiPo stack into the tray, USB-C end first, so the USB-C lines up with the end-wall opening.
   - Push the perf board down until the 4 wall snap hooks click over its edge.
4. **USB-C dust cover:** press its anchor pin into the 1.8 mm hole beside the USB-C port (USB end wall, on the LOCK-key side) with a drop of CA glue. Then push the cover into the port: the plate seats in the recess and the sleeve slides around the USB-C tongue.
5. **Keys:** drop the three keys into the top shell from the underside. Each key's flange stays trapped inside the shell.
6. **Close:** press the top shell onto the tray. The groove snaps over the tongue and its snap ridges.
   - To open it again, lever at the two small notches near the strap end.
7. **Test:**
   - Each key clicks.
   - Both LED dots light up.
   - A paper clip through the R / B holes presses the XIAO buttons.
   - USB-C charging works through the end wall.
   - The dust cover clicks in, and swings aside on its strap when you open it.

## Notes

- **Antenna:** the ceramic antenna sits under the perf board and LiPo. If range is short, use the XIAO's u.FL connector with an external antenna.
- **Lid fit:** the groove has 0.12 mm clearance. If it's too tight or too loose, change `groove_c` in `../design/remote_key_enclosure.scad` and run `build_all.sh`.
- **USB-C cover:** the strap is 0.52 mm PETG, flexible enough for everyday opening. If it ever breaks, reprint just `usb_cover.stl` (or print it in TPU for longer life). Lift it with a fingernail under the proud edge.
- **Off-centre key presses:** the LOCK / UNLOCK keys are wider than the switches, so the switch sits about 2.6 mm from each key's centre. Pressing the middle of a key tilts it slightly before the switch clicks.
