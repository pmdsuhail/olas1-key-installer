"""1:1 scale A4 verification sheet for the OSTYX remote key enclosure.
PRINT AT 100% / "ACTUAL SIZE" (no fit-to-page). Check the 100 mm bars with a ruler first.
All outlines and sections are exported from remote_key_enclosure.scad via OpenSCAD.
Run: python make_scale_pdf.py (needs matplotlib + openscad)."""
import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
from matplotlib.backends.backend_pdf import PdfPages
from matplotlib.patches import Rectangle, Circle, PathPatch
from matplotlib.path import Path

import make_dimensions_pdf as D

MM = 1 / 25.4
PAGE = (210, 297)
RED, BLUE, GREEN, PURPLE = "#c0392b", "#1f4e9c", "#1e7b34", "#8e44ad"


def page():
    fig = plt.figure(figsize=(PAGE[0] * MM, PAGE[1] * MM))
    return fig


def mm_axes(fig, x, y, w, h, x0, y0):
    """Axes placed at (x, y) mm on the page, w x h mm, data (x0, y0) at its lower-left corner. 1 unit = 1 mm."""
    ax = fig.add_axes([x / PAGE[0], y / PAGE[1], w / PAGE[0], h / PAGE[1]])
    ax.set_xlim(x0, x0 + w); ax.set_ylim(y0, y0 + h)
    ax.set_aspect("equal"); ax.axis("off")
    return ax


def paths_or_empty(expr):
    try:
        return D.scad_paths(expr)
    except Exception:          # empty cut (part not crossed by the section plane)
        return []


def shape(ax, expr, swap=False, **kw):
    paths = paths_or_empty(expr)
    if swap:
        paths = [[(b, a) for a, b in p] for p in paths]
    if not paths:
        return
    verts, codes = [], []
    for p in paths:
        verts += p + [p[0]]
        codes += [Path.MOVETO] + [Path.LINETO] * (len(p) - 1) + [Path.CLOSEPOLY]
    ax.add_patch(PathPatch(Path(verts, codes), **kw))


def cross(ax, x, y, s=2.5, c=RED, lw=0.35):
    ax.plot([x - s, x + s], [y, y], color=c, lw=lw); ax.plot([x, x], [y - s, y + s], color=c, lw=lw)


def rect(ax, x, y, w, h, **kw):
    ax.add_patch(Rectangle((x, y), w, h, **kw))


def scale_bars(fig):
    # horizontal 100 mm at the bottom, vertical 100 mm at the left edge, 10 mm ticks
    ax = mm_axes(fig, 0, 0, PAGE[0], PAGE[1], 0, 0)
    x0, y0 = 55, 12
    ax.plot([x0, x0 + 100], [y0, y0], color="k", lw=0.6)
    for i in range(11):
        t = 2.5 if i % 5 == 0 else 1.5
        ax.plot([x0 + 10 * i, x0 + 10 * i], [y0, y0 + t], color="k", lw=0.5)
    ax.text(x0 + 50, y0 - 4, "100 mm - measure with a ruler; must be exactly 100", ha="center", fontsize=6.5)
    xv, yv = 8, 60
    ax.plot([xv, xv], [yv, yv + 100], color="k", lw=0.6)
    for i in range(11):
        t = 2.5 if i % 5 == 0 else 1.5
        ax.plot([xv, xv + t], [yv + 10 * i, yv + 10 * i], color="k", lw=0.5)
    ax.text(xv - 3, yv + 50, "100 mm", rotation=90, ha="center", va="center", fontsize=6.5)
    rect(ax, 170, 8, 20, 20, fc="none", ec="k", lw=0.5)
    ax.text(180, 18, "20 x 20", ha="center", va="center", fontsize=6)
    return ax


def page1(pdf):
    fig = page()
    base = scale_bars(fig)
    base.text(105, 290, "OSTYX remote key - 1:1 TOP VIEW (print at 100% / Actual size)", ha="center", fontsize=10, weight="bold")
    base.text(105, 285, "Lay the parts on the drawing. Red crosses = switch centres. Origin = perf board bottom-left corner.",
              ha="center", fontsize=6.5)

    # --- full fob top view, perf frame origin placed at page (30, 85)
    ox, oy = 28, 95
    ax = mm_axes(fig, ox - 10, oy - 20, 60, 180, -10, -20)
    shape(ax, "fob2d();", fc="#f0f0f0", ec="k", lw=0.6)
    shape(ax, "fob2d(-1.2);", fc="none", ec="#888", lw=0.3, ls="--")
    shape(ax, "cav2d();", fc="white", ec="k", lw=0.4)
    shape(ax, "slot2d();", fc="white", ec="k", lw=0.5)
    rect(ax, 0, 0, D.pw, D.pl, fc="#dff0df", ec=GREEN, lw=0.5)
    rect(ax, D.xx0, D.xa, D.xw, D.xl, fc="none", ec=BLUE, lw=0.5, ls="--")
    rect(ax, D.pw / 2 - D.usb_w / 2, D.xb + D.usb_out - 7.9, D.usb_w, 7.9, fc="#ddd", ec="k", lw=0.4)
    rect(ax, D.bat_x0, D.bat_y0, D.bat_w, D.bat_l, fc="#fff3b0", ec="#a08000", lw=0.5)
    for n, (cx, cy) in D.btn.items():
        rect(ax, cx - D.sw / 2, cy - D.sw / 2, D.sw, D.sw, fc="none", ec="k", lw=0.5)
        cross(ax, cx, cy)
    shape(ax, "for (i = [0 : 2]) key2d(i);", fc="none", ec=PURPLE, lw=0.5, ls="--")
    for i in range(2):
        cross(ax, D.led_x[i], D.led_y, 1.0, c="r")
        ax.add_patch(Circle((D.led_x[i], D.pipe_y), 0.8, fc="none", ec="k", lw=0.4))
        ax.add_patch(Circle((D.xb_x[i], D.pin_y), 0.65, fc="k"))
        rect(ax, D.xb_x[i] - 0.83, D.xb_y - 1.5, 1.66, 3, fc="none", ec="k", lw=0.3)
    ax.text(D.pw / 2, D.pl / 2 - 6, "perf\n26.7 x 45", ha="center", fontsize=5, color=GREEN)
    ax.text(D.pw / 2, D.bat_y0 + D.bat_l - 4, "LiPo 27 x 13", ha="center", fontsize=5, color="#806000")
    ax.text(D.pw / 2, -18.5, "fob 68.2 x 33.7", ha="center", fontsize=6)

    # --- loose templates on the right (each with its own origin)
    tx = 110
    # perf board template
    ax = mm_axes(fig, tx, 170, 40, 60, -3, -3)
    rect(ax, 0, 0, D.pw, D.pl, fc="none", ec=GREEN, lw=0.6)
    for n, (cx, cy) in D.btn.items():
        rect(ax, cx - D.sw / 2, cy - D.sw / 2, D.sw, D.sw, fc="none", ec="k", lw=0.4)
        cross(ax, cx, cy, 4)
        ax.text(cx, cy - 4.6, n, ha="center", fontsize=4.5)
    rect(ax, D.bat_x0, D.bat_y0, D.bat_w, D.bat_l, fc="none", ec="#a08000", lw=0.4, ls=":")
    ax.text(D.pw / 2, D.pl + 1.2, "PERF BOARD 26.7 x 45 (place board here)", ha="center", fontsize=5)
    # distances from the TOP edge (battery / USB end) to the switch body tops
    for x, n, lab in [(D.pw + 1.5, "LOCK", None), (D.pw / 2 + 4, "SEAT", None)]:
        y_top = D.btn[n][1] + D.sw / 2
        d = D.pl - y_top
        ax.annotate("", (x, D.pl), (x, y_top), arrowprops=dict(arrowstyle="<->", color=RED, lw=0.5, shrinkA=0, shrinkB=0))
        ax.plot([x - 1, x + 1], [y_top, y_top], color=RED, lw=0.4)
        ax.text(x + 0.6, (D.pl + y_top) / 2, f"{d:.0f}", color=RED, fontsize=5.5, va="center")

    # XIAO template (USB end up)
    ax = mm_axes(fig, tx + 45, 190, 30, 40, -6, -3)
    rect(ax, 0, 0, D.xw, D.xl, fc="none", ec=BLUE, lw=0.6)
    rect(ax, D.xw / 2 - D.usb_w / 2, D.xl + D.usb_out - 7.9, D.usb_w, 7.9, fc="none", ec="k", lw=0.4)
    rect(ax, (D.xw - 12.6) / 2, D.xiao_under - D.shield_len, 12.6, D.shield_len, fc="none", ec="gray", lw=0.4, ls="--")
    for i in range(2):
        cross(ax, D.led_x[i] - D.xx0, D.led_y - D.xa, 1.0, c="r")
        rect(ax, D.xb_x[i] - D.xx0 - 0.83, D.xb_y - D.xa - 1.5, 1.66, 3, fc="none", ec="k", lw=0.3)
    ax.text(D.xw / 2, -2.2, "XIAO ESP32-C6 17.78 x 20.96", ha="center", fontsize=4.5, color=BLUE)
    ax.text(D.xw / 2, D.xl / 2 - 4, "shield", ha="center", fontsize=4, color="gray")

    # LiPo template
    ax = mm_axes(fig, tx + 50, 140, 20, 35, -3, -3)
    rect(ax, 0, 0, D.bat_w, D.bat_l, fc="none", ec="#a08000", lw=0.6)
    ax.text(D.bat_w / 2, D.bat_l / 2, "LiPo\n13 x 27", ha="center", va="center", fontsize=5)

    # 6x6 switch template
    ax = mm_axes(fig, tx, 140, 30, 20, -2, -2)
    for k in range(3):
        rect(ax, k * 8, 0, 6, 6, fc="none", ec="k", lw=0.5); cross(ax, k * 8 + 3, 3, 2)
    ax.text(11, 8, "6 x 6 tact switch", ha="center", fontsize=5)

    # key outlines 1:1 (as printed) + badge outline
    ax = mm_axes(fig, tx, 60, 85, 70, -2, 5)
    shape(ax, "for (i = [0 : 2]) key2d(i);", fc="#eee", ec="k", lw=0.5)
    shape(ax, "for (i = [0 : 2]) key2d(i, 0.8);", fc="none", ec="k", lw=0.3, ls=":")
    shape(ax, "for (i = [0 : 2]) key_icon(i);", fc="#555", ec="none")
    ax.text(13.35, 34, "KEYS 1:1 (dotted = flange)", ha="center", fontsize=5.5)
    shape(ax, "translate([60, 20]) badge2d();", fc="#eee", ec="k", lw=0.5)
    shape(ax, "translate([60, 20]) badge_art();", fc="#555", ec="none")
    ax.text(60, 31, "BACK BADGE 28 x 16.5", ha="center", fontsize=5.5)
    pdf.savefig(fig); plt.close(fig)


def page2(pdf):
    fig = page()
    base = scale_bars(fig)
    base.text(105, 290, "OSTYX remote key - 1:1 SECTIONS (print at 100% / Actual size)", ha="center", fontsize=10, weight="bold")
    base.text(105, 285, "Sections cut through the real 3D model. z = 0 is the tray floor top.", ha="center", fontsize=6.5)

    parts = [("tray();", "#bbb"), ("lid();", "#888"), ("guide_block();", "#555"), ("light_pipes();", "white"),
             ("keys_placed();", "#333")]
    sw_expr = " ".join(f"translate([{x - D.sw / 2}, {y - D.sw / 2}, {D.pz1}]) cube([{D.sw}, {D.sw}, {D.sw_h - 0.8}]);"
                       f"translate([{x}, {y}, {D.pz1 + D.sw_h - 0.8}]) cylinder(d = 3.4, h = 0.8);" for x, y in D.btn.values())
    parts += [
        (f"translate([{D.xx0}, {D.xa}, {D.xz}]) cube([{D.xw}, {D.xl}, {D.xpcb}]);", "#4a78c8"),                       # XIAO PCB
        (f"translate([{D.xx0 + (D.xw - 12.6) / 2}, {D.pl - D.shield_len}, {D.xz + D.xpcb}]) cube([12.6, {D.shield_len}, {D.shield_h - D.xpcb}]);", "#c8c8c8"),
        (f"translate([{D.pw / 2 - D.usb_w / 2}, {D.xb + D.usb_out - 7.9}, {D.xz + D.usb_z0}]) cube([{D.usb_w}, 7.9, {D.usb_z1 - D.usb_z0}]);", "#a0a0a0"),
        (f"translate([0, 0, {D.pz0}]) cube([{D.pw}, {D.pl}, {D.pt}]);", "#7fbf7f"),                                  # perf
        (f"translate([{D.bat_x0}, {D.bat_y0}, {D.pz1}]) cube([{D.bat_w}, {D.bat_l}, {D.bat_h}]);", "#f2d64b"),         # LiPo
        (f"union() {{ {sw_expr} }}", "#666"),
    ]

    # long section at x = pw/2 (through SEAT key, LiPo, USB-C); plotted as (y, z)
    ax = mm_axes(fig, 25, 215, 170, 45, -20, -6)
    cut = f"translate([-{D.pw / 2}, 0, 0])"
    for expr, c in parts:
        shape(ax, f"projection(cut = true) rotate([0, 90, 0]) {cut} {expr}", swap=True, fc=c, ec="k", lw=0.3)
    for z, t in [(0, "0 floor"), (D.pz0, f"{D.pz0:.2f} perf bottom"), (D.pz1, f"{D.pz1:.2f} perf top"),
                 (D.stem_z, f"{D.stem_z:.2f} stem top"), (D.lid_z0, f"{D.lid_z0:.2f} lid underside"), (D.lid_z1, f"{D.lid_z1:.2f} lid top")]:
        ax.plot([D.cav[1][1] + D.wall + 1, D.cav[1][1] + D.wall + 6], [z, z], color=RED, lw=0.3)
    ax.text(D.cav[1][1] + D.wall + 7, 6, "\n".join(f"{z:.2f}  {t.split(' ', 1)[1]}" for z, t in
            [(D.lid_z1, "x lid top"), (D.lid_z0, "x lid underside"), (D.stem_z, "x stem top"), (D.pz1, "x perf top"),
             (D.pz0, "x perf bottom"), (0, "x floor top"), (-D.floor_t, "x case bottom")]), fontsize=5, va="center")
    ax.text(15, 16, "LONG SECTION at x = 13.35 (strap end left, USB-C right)", ha="center", fontsize=6)

    # cross section through LOCK / UNLOCK; plotted as (x, z)
    ys = D.btn["LOCK"][1]
    ax = mm_axes(fig, 25, 150, 80, 45, -8, -8)
    for expr, c in parts:
        shape(ax, f"projection(cut = true) rotate([-90, 0, 0]) translate([0, -{ys}, 0]) {expr}", fc=c, ec="k", lw=0.3)
    ax.text(D.pw / 2, 19, f"CROSS SECTION at y = {ys} (LOCK / UNLOCK)", ha="center", fontsize=6)

    # cross section at y = 49.3 (through LED light pipes)
    ax = mm_axes(fig, 110, 150, 80, 45, -8, -8)
    for expr, c in parts:
        shape(ax, f"projection(cut = true) rotate([-90, 0, 0]) translate([0, -{D.pipe_y}, 0]) {expr}", fc=c, ec="k", lw=0.3)
    ax.text(D.pw / 2, 19, f"CROSS SECTION at y = {D.pipe_y:.1f} (LED pipes)", ha="center", fontsize=6)

    # cross section at y = 51.3 (B/R pin holes) and USB end view
    ax = mm_axes(fig, 25, 85, 80, 45, -8, -8)
    for expr, c in parts:
        shape(ax, f"projection(cut = true) rotate([-90, 0, 0]) translate([0, -{D.pin_y}, 0]) {expr}", fc=c, ec="k", lw=0.3)
    ax.text(D.pw / 2, 19, f"CROSS SECTION at y = {D.pin_y:.1f} (R/B pin holes, USB-C)", ha="center", fontsize=6)

    # side profile (outside view)
    ax = mm_axes(fig, 110, 85, 85, 45, -20, -8)
    shape(ax, "projection() rotate([0, 90, 0]) union() { tray(); lid(); keys_placed(); }", swap=True, fc="#ddd", ec="k", lw=0.4)
    ax.text(20, 19, "SIDE PROFILE (14.1 tall incl. keys)", ha="center", fontsize=6)

    leg = [("tray", "#bbb"), ("lid", "#888"), ("guide block", "#555"), ("light pipe", "white"), ("keys", "#333"),
           ("XIAO", "#4a78c8"), ("shield", "#c8c8c8"), ("USB-C", "#a0a0a0"), ("perf", "#7fbf7f"), ("LiPo", "#f2d64b"), ("switch", "#666")]
    for k, (n, c) in enumerate(leg):
        rect(base, 25 + k * 15, 268, 4, 3, fc=c, ec="k", lw=0.3); base.text(30 + k * 15, 269.5, n, fontsize=5, va="center")
    base.text(105, 70, "Checks: 1) both 100 mm bars measure 100.  2) perf board / XIAO / LiPo / switches sit on their outlines (page 1).\n"
                       "3) switch stems reach 9.95 above floor top = 5.65 perf top + 4.3.  4) LiPo top <= 9.65 (lid underside 10.10).",
              ha="center", fontsize=6.5)
    pdf.savefig(fig); plt.close(fig)


if __name__ == "__main__":
    out = "remote_key_dimensions_1to1_A4.pdf"
    with PdfPages(out) as pdf:
        page1(pdf); page2(pdf)
    print("written", out, "- print at 100% / Actual size")
