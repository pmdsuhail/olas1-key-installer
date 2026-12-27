#!/usr/bin/env bash
# Rebuild everything for the OSTYX remote key fob into ../final_printable/
#   STLs -> design/stl, sliced Bambu X2D project, renders, 1:1 + dimension PDFs.
# Needs: openscad, xvfb-run, Bambu Studio CLI (~/tools/bambu/squashfs-root/AppRun), uv (for matplotlib).
# Print: filament 1 = PETG black (body), filament 2 = PETG white (inlays + light pipes). No supports.
#   tray floor-down, lid top-face UP, keys flange-down, guide block upright, back badge face-up.
set -euo pipefail
cd "$(dirname "$0")"
OUT=../final_printable
mkdir -p stl "$OUT/renders"
SCAD=remote_key_enclosure.scad

for p in tray lid lid_inlay key_unlock key_lock key_seat key_unlock_inlay key_lock_inlay key_seat_inlay \
         badge badge_inlay block block_pipes; do
  openscad -o stl/$p.stl -D "part=\"$p\"" $SCAD >/dev/null 2>&1
done
echo "STLs done"

(cd print/profiles && xvfb-run -a ~/tools/bambu/squashfs-root/AppRun --load-settings "machine.json;process_remote.json" \
  --load-filaments "filament_black.json;filament_white.json" --curr-bed-type "Textured PEI Plate" \
  --load-assemble-list ../assemble.json --arrange 1 --slice 0 \
  --export-3mf "$PWD/../../$OUT/OSTYX_remote_key_X2D_PETG_black-white.gcode.3mf" >/dev/null 2>&1)
echo "sliced"

r() { xvfb-run -a openscad -o "$OUT/renders/$1.png" --imgsize=$2 --viewall --autocenter $3 -D "part=\"$4\"" $SCAD >/dev/null 2>&1; }
r 1_fob        1200,900  "--camera=0,0,0,50,0,200,0"               assembly
r 2_front      900,1200  "--projection=o --camera=0,0,0,0,0,0,0"   assembly
r 3_back       900,1200  "--projection=o --camera=0,0,0,0,0,0,0"   back
r 4_exploded   1000,1200 "--camera=0,0,0,60,0,210,0"               exploded
r 5_inside     1200,900  "--camera=0,0,0,50,0,200,0"               inside
echo "renders done"

(cd "$OUT" && uv run -q --python 3.12 --with matplotlib python ../design/make_dimensions_pdf.py \
          && uv run -q --python 3.12 --with matplotlib python ../design/make_scale_pdf.py)
python3 -c "import json;p=json.load(open('print/profiles/result.json'));s=p['sliced_plates'][0];print('slice:',p['error_string'],round(s['total_predication']/60,1),'min',[round(f['total_used_g'],2) for f in s['filaments']],'g',repr(s['warning_message']))"
rm -rf __pycache__ print/profiles/result.json
echo "all written to final_printable/"
