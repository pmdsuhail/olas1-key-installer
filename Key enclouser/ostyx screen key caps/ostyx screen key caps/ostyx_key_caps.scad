// OSTYX desk screen - key tip strikers (clicky caps)
//
// Fixes hard, mushy key presses. In v2 the 6x6x5 switch drops into a 1 mm pocket in the
// switch bed, so the plunger ends ~1.2 mm below the 3 mm printed key tip (0.2 mm intended).
// The striker slides over the printed tip (d3 x 1.5 on the key underside), its rim seats
// against the key panel, and a solid domed nose hits the centre of the switch plunger.
// Pick the size that leaves ~0.1 mm: almost no free travel, so the press goes straight into
// the switch's snap and clicks crisply. The dome loads the plunger centre and stays square
// even if the key flexes or is pressed off-centre.
//
// Size code = notches on the rim: n notches = +(0.6 + 0.1 n) mm longer than the bare tip
// (1 = +0.7 ... 7 = +1.3). Model gap: 5 notches = +1.1 -> ~0.1 mm left.
//
// part = "cap" (uses lift) | "set" (7 sizes x pcs, print layout: rim on the bed, dome up)
part = "set";
lift = 1.1;

$fn = 96;
tip_d = 3.0;                // printed key tip (keys(): cylinder d = 3, nub_h = 1.5)
tip_h = 1.5;
bore_d = tip_d + 0.3;       // FDM: small hole prints ~0.15 under, printed post ~0.05 over -> snug
bore_h = tip_h + 0.1;       // rim bears on the key panel, not on the tip end
cap_d = 7.0;
chamfer = 0.4;
dome_d = 4.4;               // plunger is ~3.5 across
dome_h = 0.3;
dome_r = (pow(dome_d / 2, 2) + dome_h * dome_h) / (2 * dome_h);
lifts = [0.7, 0.8, 0.9, 1.0, 1.1, 1.2, 1.3];
pcs = 4;
pitch = cap_d + 3;

// Mounted orientation: z = 0 is the dome apex (touches the plunger), bore opens upwards.
module cap(l, notches) {
    h = tip_h + l;
    difference() {
        union() {
            hull() {
                translate([0, 0, dome_h]) cylinder(d = cap_d - 2 * chamfer, h = 0.01);
                translate([0, 0, dome_h + chamfer]) cylinder(d = cap_d, h = h - dome_h - chamfer - 0.3);
                translate([0, 0, h - 0.01]) cylinder(d = cap_d - 0.6, h = 0.01);    // elephant-foot relief
            }
            intersection() {
                translate([0, 0, dome_r]) sphere(r = dome_r, $fn = 192);
                cylinder(d = dome_d, h = dome_h + 0.01);
            }
        }
        translate([0, 0, h - bore_h]) cylinder(d = bore_d, h = h);
        translate([0, 0, h - 0.3]) cylinder(d1 = bore_d, d2 = bore_d + 0.6, h = 0.31);   // lead-in
        for (i = [0 : notches - 1]) rotate([0, 0, i * 36])
            translate([cap_d / 2, 0, h - bore_h]) cylinder(d = 1.2, h = h, $fn = 16);
    }
}

module printed(l, notches) translate([0, 0, tip_h + l]) mirror([0, 0, 1]) cap(l, notches);

if (part == "cap") printed(lift, search(lift, lifts)[0] + 1);
else if (part == "set")
    for (j = [0 : len(lifts) - 1], i = [0 : pcs - 1])
        translate([i * pitch, j * pitch, 0]) printed(lifts[j], j + 1);
