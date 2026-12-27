#!/usr/bin/env bash
# Rebuild cap STLs + sliced Bambu X2D project (PETG black, 0.1 mm layers, rim down, dome up, no supports).
set -euo pipefail
cd "$(dirname "$0")/.."
openscad -o stl/OSTYX_key_caps_set_7x4.stl -D 'part="set"' ostyx_key_caps.scad >/dev/null 2>&1
for l in 0.7 0.8 0.9 1.0 1.1 1.2 1.3; do
  openscad -o stl/OSTYX_key_cap_plus${l}mm.stl -D 'part="cap"' -D lift=$l ostyx_key_caps.scad >/dev/null 2>&1
done
cd print/profiles
xvfb-run -a ~/tools/bambu/squashfs-root/AppRun --load-settings "machine.json;process.json" \
  --load-filaments "filament_black.json" --curr-bed-type "Textured PEI Plate" --arrange 1 --slice 0 \
  --export-3mf ../OSTYX_key_caps_X2D_PETG_black.gcode.3mf ../../stl/OSTYX_key_caps_set_7x4.stl >/dev/null 2>&1
echo "written print/OSTYX_key_caps_X2D_PETG_black.gcode.3mf"
