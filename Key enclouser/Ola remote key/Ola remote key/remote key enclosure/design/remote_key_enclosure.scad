// OSTYX remote key fob: XIAO ESP32-C6 + 26.7x45 perf board (3x 6x6x4.3 tact) + 27x13 LiPo
// Frame: origin = perf board bottom-left corner (BOOT end), z = 0 at tray floor top.
// XIAO sits under the battery end; shield edge flush with perf top edge, USB-C exits the top wall.
// XIAO dimensions from seeed-studio-xiao-esp32c6.step (ref/).
// Style: tapered fob, soft edges, recessed key island with big keys, LED dots at top, strap slot at bottom.
use <fonts/ElementalEnd.ttf>
part = "assembly"; // badge | badge_inlay | back | tray | lid | lid_inlay | key_unlock | key_lock | key_seat | key_*_inlay | block | block_pipes | assembly | inside | section | usb_end

$fn = 48;
eps = 0.01;

// ---------- internals (measured) ----------
pw = 26.7; pl = 45; pt = 1.6;            // perf board
clr = 0.3;
xw = 17.78; xl = 20.96; xpcb = 1.0; shield_h = 3.05;
shield_len = 10.6;
usb_out = 1.51; usb_w = 8.94; usb_z0 = 1.0; usb_z1 = 4.21;
xiao_under_perf = 14.25;                 // shield USB-side edge flush with perf top edge
sw = 6; sw_h = 4.3;                      // KFC-A06B-4.3
bat_h = 4.0; bat_w = 13; bat_l = 27;
bat_over = 3;                            // LiPo overhangs perf top edge
sw_boot   = [pw/2,      18];     // bottom key = seat/boot unlock
sw_unlock = [pw/2 - 10, 30];
sw_lock   = [pw/2 + 10, 30];

xz  = 1.0;
pz0 = xz + shield_h;
pz1 = pz0 + pt;
stem_z = pz1 + sw_h;
lid_z0 = max(stem_z, pz1 + bat_h) + 0.15;   // lid underside = tray wall top
lid_t  = 2.6;
lid_z1 = lid_z0 + lid_t;

wall = 2.2; floor_t = 1.4;
xa = pl - xiao_under_perf; xb = xa + xl;
cav = [[-clr, -clr], [pw + clr, xb + clr]];
r_in = 1.0;
xx0 = (pw - xw) / 2;
bat_y1 = pl + bat_over; bat_y0 = bat_y1 - bat_l;

led_y = xa + 15.9;  led_x = [xx0 + 3.30, xx0 + 14.54];     // [R (left), B (right)]
xb_y  = xa + 20.04; xb_x  = [xx0 + 2.51, xx0 + 15.26];
comp_top = xz + 1.53;

blk_z0 = comp_top + 0.55;
blk_y0 = pl + clr; blk_y1 = cav[1][1] - 0.1;
blk_low_top = pz1 - 0.15;
blk_tower_y0 = bat_y1 + 0.4;
pipe_d = 1.6; pipe_y = blk_tower_y0 + pipe_d/2 + 0.1;
pin_d = 1.3;  pin_y = xb_y + 0.5;
usb_x0 = pw/2 - usb_w/2 - 0.25; usb_x1 = pw/2 + usb_w/2 + 0.25;

// ---------- shell ----------
top_y = cav[1][1] + wall;                // USB end (flat for the USB-C port)
bot_y = -14;                             // strap end
fob_r_top = 5; fob_top_x = [-3.5, pw + 3.5];
chamfer = 1.2;                           // 45deg bottom edge
fillet = 1.6;                            // lid top edge
tongue_w = 1.0; tongue_h = 0.9; groove_c = 0.12;
slot = [13, 3.8]; slot_y = bot_y + 6.2;  // strap / keyring slot

// strap end = superellipse: one smooth curve, tangent to the straight sides
fob_se_n = 2.6; fob_se_cy = 6;
module superellipse(a, b, n, steps = 180)
  polygon([for (i = [0 : steps - 1]) let(t = 360 * i / steps, c = cos(t), s = sin(t))
           [a * sign(c) * pow(abs(c), 2 / n), b * sign(s) * pow(abs(s), 2 / n)]]);
module fob2d(o = 0) {
  offset(o) hull() {
    for (x = [fob_top_x[0] + fob_r_top, fob_top_x[1] - fob_r_top]) translate([x, top_y - fob_r_top]) circle(fob_r_top, $fn = 96);
    intersection() {
      translate([pw/2, fob_se_cy]) superellipse((fob_top_x[1] - fob_top_x[0]) / 2, fob_se_cy - bot_y, fob_se_n);
      translate([-50, -50]) square([150, 50 + fob_se_cy]);
    }
  }
}
module rrect(p0, p1, r) {
  translate([p0[0] + r, p0[1] + r]) offset(r) square([p1[0] - p0[0] - 2*r, p1[1] - p0[1] - 2*r]);
}
module cav2d(o = 0) { offset(o) rrect(cav[0], cav[1], r_in); }
module slot2d() { translate([pw/2, slot_y]) offset(slot[1]/2) square([slot[0] - slot[1], eps], center = true); }

// ---------- keys ----------
key_clr = 0.25; key_fl = 0.8; key_fl_t = 0.8; key_play = 0.25;
key_c = [[6.0, sw_unlock[1]], [pw - 6.0, sw_lock[1]], [sw_boot[0], sw_boot[1]]];   // unlock, lock, boot
key_s = [[10, 8], [10, 8], [14, 6]];
key_r = [2.2, 2.2, 2.8];
key_proud = [0.45, 0.45, 0.2];           // above lid top; seat-unlock key a little lower
island_m = 1.6; island_d = 0.5;
cb_depth = key_fl_t + key_play - (lid_z0 - stem_z) + 0.05;

module key2d(i, o = 0) { translate(key_c[i]) offset(o) offset(key_r[i]) square([key_s[i][0] - 2*key_r[i], key_s[i][1] - 2*key_r[i]], center = true); }
module island2d() { offset(island_m) hull() for (i = [0 : 2]) key2d(i); }

// modern line/solid icons, strokes >= 0.55 mm for the 0.4 nozzle
icon_w = 0.6;
module rline(p0, p1, w = icon_w) hull() { translate(p0) circle(d = w, $fn = 24); translate(p1) circle(d = w, $fn = 24); }
module arc(r, a0, a1, w = icon_w) {
  difference() {
    circle(r + w/2, $fn = 72); circle(r - w/2, $fn = 72);
    rotate(a1) translate([-50, 0]) square([100, 50]);           // keep a0..a1 (a1 - a0 <= 180)
    rotate(a0) translate([-50, -50]) square([100, 50]);
  }
  for (a = [a0, a1]) translate([r * cos(a), r * sin(a)]) circle(d = w, $fn = 24);
}
module padlock(open = false) {
  // ~4.2 x 5.6, solid rounded body with keyhole, stroked shackle
  bw = 4.2; bh = 3.0; sr = 1.25;
  difference() {
    translate([0, -bh/2]) offset(0.7) square([bw - 1.4, bh - 1.4], center = true);
    translate([0, -bh/2 + 0.25]) circle(d = 0.9, $fn = 24);
    translate([-0.22, -bh/2 - 0.75]) square([0.44, 1.0]);
  }
  lift = open ? 0.9 : 0;
  translate([0, 0.9 + lift]) arc(sr, 0, 180);
  rline([sr, 0.9 + lift], [sr, -0.2]);                           // right leg into body
  rline([-sr, 0.9 + lift], [-sr, open ? 0.9 + lift - 0.35 : -0.2]);   // left leg (lifted when open)
}
module pair_icon() {
  // wireless waves = long-press pairing
  translate([0, 0]) circle(d = 0.8, $fn = 24);
  arc(1.05, 0, 90, 0.5);
  arc(1.85, 0, 90, 0.5);
}
module seat_unlock_icon() {
  // open storage box (scooter boot) with lifted lid + up arrow
  translate([-0.9, -1.25]) difference() {
    offset(0.5) square([4.2 - 1.0, 2.2 - 1.0], center = true);
    offset(0.5 - icon_w) square([4.2 - 1.0, 2.2 - 1.0], center = true);
  }
  rline([-3.0, 0.15], [1.0, 1.35]);                              // lid, hinged at left
  rline([3.0, -1.8], [3.0, 1.6]);                                // arrow shaft
  rline([3.0, 1.6], [2.2, 0.8]); rline([3.0, 1.6], [3.8, 0.8]);  // arrow head
}
module key_icon(i) {
  translate(key_c[i]) {
    if (i == 0) translate([0, -0.15]) scale(0.85) padlock(open = true);
    if (i == 1) { translate([-1.3, 0.25]) scale(0.85) padlock(open = false); translate([1.35, 0.2]) pair_icon(); }
    if (i == 2) translate([-0.5, 0.2]) seat_unlock_icon();
  }
}
inlay_d = 0.6;
function key_top(i) = lid_z1 + key_proud[i];
module key(i) {
  // z = 0 at switch stem top; flat bottom rests on the stem
  h = key_top(i) - stem_z;
  difference() {
    union() {
      linear_extrude(key_fl_t) key2d(i, key_fl);
      hull() {
        linear_extrude(h - 0.5) key2d(i);
        linear_extrude(h) key2d(i, -0.5);
      }
    }
    translate([0, 0, h - inlay_d]) linear_extrude(1) key_icon(i);
  }
}
module key_inlay(i) { translate([0, 0, key_top(i) - stem_z - inlay_d]) linear_extrude(inlay_d) key_icon(i); }

// ---------- lid art ----------
module lid_art() {
  translate([pw/2, 4.2]) text("OLA", size = 5.0, font = "Elemental End", halign = "center", valign = "center");
  for (i = [0, 1]) translate([i ? pw + 0.6 : -0.6, pipe_y + 1.0])
    text(i ? "B" : "R", size = 3.0, font = "Liberation Sans:style=Bold", halign = i ? "right" : "left", valign = "center");
}

// ---------- internals: light pipes, guide block, perf snaps ----------
module light_pipes() {
  for (x = led_x) {
    translate([x - pipe_d/2, led_y - 0.8, blk_z0]) cube([pipe_d, pipe_y - led_y + 0.8, 1.6]);
    translate([x, pipe_y, blk_z0]) cylinder(d = pipe_d, h = lid_z1 - blk_z0);
  }
}
module guide_block() {
  difference() {
    union() {
      translate([cav[0][0] + 0.15, blk_y0, blk_z0]) cube([cav[1][0] - cav[0][0] - 0.3, blk_y1 - blk_y0, blk_low_top - blk_z0]);
      translate([cav[0][0] + 0.15, blk_tower_y0, blk_z0]) cube([cav[1][0] - cav[0][0] - 0.3, blk_y1 - blk_tower_y0, lid_z0 - 0.05 - blk_z0]);
    }
    translate([usb_x0, blk_y0 - 1, blk_z0 - 1]) cube([usb_x1 - usb_x0, blk_y1 - blk_y0 + 2, xz + usb_z1 + 1 - blk_z0]);
    translate([usb_x0, blk_y0 - 1, blk_z0 - 1]) cube([usb_x1 - usb_x0, blk_tower_y0 - blk_y0 + 1, lid_z1]);
    for (x = xb_x) translate([x, pin_y, 0]) cylinder(d = pin_d, h = lid_z1 + 1);
    light_pipes();
    translate([0, 0, -1]) linear_extrude(lid_z1 + 2) difference() { square([100, 200], center = true); cav2d(-0.15); }
  }
}

snap_y = [9, 39.5]; snap_len = 4; snap_t = 0.9; snap_gap = 0.6; snap_hook = 0.8;
module snap_finger(side) {
  x_in = side ? cav[1][0] : cav[0][0];
  for (y = snap_y) {
    translate([x_in + (side ? 0 : -snap_t), y - snap_len/2, -eps]) cube([snap_t, snap_len, pz1 + 1.6]);
    translate([x_in, y - snap_len/2, pz1 + 0.1]) rotate([90, 0, 0]) mirror([0, 0, 1])
      linear_extrude(snap_len) polygon(side ? [[0, 0], [-snap_hook, 0], [0, snap_hook + 0.6]]
                                           : [[0, 0], [snap_hook, 0], [0, snap_hook + 0.6]]);
  }
}
module snap_pockets() {
  for (side = [0, 1], y = snap_y) {
    x_in = side ? cav[1][0] : cav[0][0];
    translate([side ? x_in - eps : x_in - snap_t - snap_gap, y - snap_len/2 - 0.5, -eps])
      cube([snap_t + snap_gap + eps, snap_len + 1, pz1 + 2.2]);
  }
}

// ---------- back badge (printed face-up, pressed into a pocket on the back) ----------
badge = [28, 16.5]; badge_r = 3; badge_t = 0.8; badge_c = 0.1; badge_y = 24;
module badge2d(o = 0) { offset(o) offset(badge_r) square([badge[0] - 2*badge_r, badge[1] - 2*badge_r], center = true); }
module badge_art() {
  translate([0, 4.6]) text("OSTYX", size = 3.4, font = "Elemental End", halign = "center", valign = "center");
  // small text thickened so strokes print with the 0.4 nozzle
  translate([0, 0.1]) offset(delta = 0.1) scale([0.78, 1]) text("DESIGNED & MADE BY", size = 2.1, font = "Liberation Sans:style=Bold", halign = "center", valign = "center", spacing = 1.04);
  translate([0, -4.3]) offset(delta = 0.05) text("SUHAIL", size = 3.2, font = "Liberation Sans:style=Bold", halign = "center", valign = "center", spacing = 1.1);
}
module badge() { difference() { linear_extrude(badge_t) badge2d(); translate([0, 0, badge_t - 0.4]) linear_extrude(1) badge_art(); } }
module badge_inlay() { translate([0, 0, badge_t - 0.4]) linear_extrude(0.4) badge_art(); }
module badge_placed() {   // face down in the back pocket, readable from the back
  translate([pw/2, badge_y, -floor_t]) mirror([1, 0, 0]) mirror([0, 0, 1]) translate([0, 0, -badge_t]) {
    color("#1c1c1c") badge(); color("white") badge_inlay();
  }
}

// ---------- bottom shell ----------
module tray() {
  difference() {
    union() {
      hull() {
        translate([0, 0, -floor_t]) linear_extrude(eps) fob2d(-chamfer);
        translate([0, 0, -floor_t + chamfer]) linear_extrude(lid_z0 + floor_t - chamfer) fob2d();
      }
      // tongue on the wall top, keys into the lid groove (press/snap fit)
      translate([0, 0, lid_z0 - eps]) linear_extrude(tongue_h + eps) difference() { cav2d(tongue_w); cav2d(); }
      for (s = [0, 1]) translate([s ? cav[1][0] + tongue_w : cav[0][0] - tongue_w, (cav[0][1] + cav[1][1]) / 2, lid_z0 + tongue_h/2])
        rotate([90, 0, 0]) cylinder(d = 0.5, h = 20, center = true, $fn = 4);
    }
    linear_extrude(lid_z1 + 1) cav2d();
    translate([0, 0, -5]) linear_extrude(30) slot2d();
    translate([pw/2, badge_y, -floor_t - 1]) linear_extrude(1 + badge_t) badge2d(badge_c);
    snap_pockets();
    // pry notches at the parting line, either side of the strap end
    for (s = [-1, 1]) translate([pw/2 + s * 9 - 2, bot_y + 2, lid_z0 - 0.7]) rotate([0, 0, s * 30]) cube([4, 3, 1]);
    uz = xz + (usb_z0 + usb_z1) / 2;
    translate([pw/2, cav[1][1] - 1, uz]) rotate([-90, 0, 0])
      linear_extrude(wall + 2) offset(0.6) square([usb_w + 0.4 - 1.2, usb_z1 - usb_z0 + 0.4 - 1.2], center = true);
    translate([pw/2, cav[1][1] + wall - 0.9, uz]) rotate([-90, 0, 0])
      linear_extrude(2) offset(1.5) square([usb_w - 1, usb_z1 - usb_z0 - 0.4], center = true);
  }
  for (side = [0, 1]) snap_finger(side);
  for (x = [xx0 + 1, xx0 + xw - 2.2], y = [xa + 1, xb - 2.2])
    translate([x, y, -eps]) cube([1.2, 1.2, xz + eps]);
  for (x = [xx0 - 1.3, xx0 + xw + 0.3]) translate([x, xb - 6.0, -eps]) cube([1.0, 5.5, xz + 2.0]);
  for (y = [0, 18.5, 33.5, pl - 2.5], x = [cav[0][0] - eps, cav[1][0] - 2.0 + eps])
    translate([x, y, -eps]) cube([2.0, 2.5, pz0 + eps]);
}

// ---------- top shell ----------
module lid_body() {
  hull() for (a = [0 : 15 : 90])
    translate([0, 0, lid_z1 - fillet + fillet * sin(a) - eps]) linear_extrude(eps) fob2d(-(fillet - fillet * cos(a)));
  translate([0, 0, lid_z0]) linear_extrude(lid_t - fillet) fob2d();
}
module lid() {
  difference() {
    lid_body();
    translate([0, 0, lid_z0 - 1]) linear_extrude(1 + tongue_h + 0.15) difference() { cav2d(tongue_w + groove_c); cav2d(-groove_c); }
    translate([0, 0, lid_z1 - island_d]) linear_extrude(1) island2d();
    for (i = [0 : 2]) {
      translate([0, 0, lid_z0 - 1]) linear_extrude(lid_t + 2) key2d(i, key_clr);
      translate([0, 0, lid_z0 - 1]) linear_extrude(1 + cb_depth) key2d(i, key_fl + key_clr + 0.1);
    }
    translate([0, 0, -5]) linear_extrude(30) slot2d();
    translate([0, 0, lid_z1 - inlay_d]) linear_extrude(inlay_d + 1) lid_art();
    for (x = led_x) translate([x, pipe_y, lid_z0 - 1]) cylinder(d = pipe_d + 0.25, h = lid_t + 2);
    for (x = xb_x) translate([x, pin_y, lid_z0 - 1]) cylinder(d = pin_d, h = lid_t + 2);
  }
}
module lid_inlay() { translate([0, 0, lid_z1 - inlay_d]) linear_extrude(inlay_d) lid_art(); }

module keys_placed() {
  for (i = [0 : 2]) translate([0, 0, stem_z]) { color("#1c1c1c") key(i); color("white") key_inlay(i); }
}

module ref_parts() {
  color("royalblue") translate([xx0, xa, xz]) cube([xw, xl, xpcb]);
  color("silver") translate([xx0 + (xw - 12.6)/2, pl - shield_len, xz + xpcb]) cube([12.6, shield_len, shield_h - xpcb]);
  color("silver") translate([pw/2 - usb_w/2, xb + usb_out - 7.9, xz + usb_z0]) cube([usb_w, 7.9, usb_z1 - usb_z0]);
  color("darkgreen") translate([0, 0, pz0]) cube([pw, pl, pt]);
  for (b = [sw_boot, sw_unlock, sw_lock]) color("dimgray") translate([b[0] - sw/2, b[1] - sw/2, pz1]) cube([sw, sw, sw_h - 0.8]);
  for (b = [sw_boot, sw_unlock, sw_lock]) color("black") translate([b[0], b[1], pz1 + sw_h - 0.8]) cylinder(d = 3.4, h = 0.8);
  color("gold") translate([pw/2 - bat_w/2, bat_y0, pz1]) cube([bat_w, bat_l, bat_h]);
  for (x = led_x) color("red") translate([x - 0.25, led_y - 0.5, xz + xpcb]) cube([0.5, 1, 0.53]);
  for (x = xb_x) color("white") translate([x - 0.83, xb_y - 1.5, xz + xpcb]) cube([1.66, 3, 0.53]);
}

if (part == "tray") translate([0, 0, floor_t]) tray();
else if (part == "lid") translate([0, 0, -lid_z0]) lid();
else if (part == "lid_inlay") translate([0, 0, -lid_z0]) lid_inlay();
else if (part == "key_unlock") key(0);
else if (part == "key_lock") key(1);
else if (part == "key_seat") key(2);
else if (part == "key_unlock_inlay") key_inlay(0);
else if (part == "key_lock_inlay") key_inlay(1);
else if (part == "key_seat_inlay") key_inlay(2);
else if (part == "badge") badge();
else if (part == "badge_inlay") badge_inlay();
else if (part == "block") translate([0, 0, -blk_z0]) guide_block();
else if (part == "block_pipes") translate([0, 0, -blk_z0]) light_pipes();
else if (part == "assembly") {
  color("#2a2a2a") tray();
  color("#333") lid();
  color("white") lid_inlay();
  keys_placed(); badge_placed();
  color("#1a1a1a") guide_block(); color("white") light_pipes();
}
else if (part == "back") rotate([0, 180, 0]) { color("#2a2a2a") tray(); badge_placed(); }
else if (part == "inside") { color("#2a2a2a") tray(); ref_parts(); color("#3a3a3a") guide_block(); color("white") light_pipes(); }
else if (part == "exploded") {
  color("#2a2a2a") tray(); ref_parts(); color("#1a1a1a") guide_block(); color("white") light_pipes();
  translate([0, 0, 12]) keys_placed();
  translate([0, 0, 22]) { color("#333") lid(); color("white") lid_inlay(); }
}
else if (part == "section") intersection() {
  union() { color("#2a2a2a") tray(); ref_parts(); color("#444") lid(); keys_placed(); color("#1a1a1a") guide_block(); color("white") light_pipes(); }
  translate([-20, -30, -5]) cube([60, 30 + sw_unlock[1], 30]);
}

echo(str("outer L x W x H = ", top_y - bot_y, " x ", fob_top_x[1] - fob_top_x[0], " x ", lid_z1 + floor_t, "  cb_depth=", cb_depth));
