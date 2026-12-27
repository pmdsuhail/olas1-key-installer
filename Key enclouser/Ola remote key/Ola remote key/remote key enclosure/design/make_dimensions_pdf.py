"""Dimension sheet (A4 PDF) for the OSTYX remote key enclosure.
Values mirror remote_key_enclosure.scad. Run: python make_dimensions_pdf.py (needs matplotlib)."""
import os, re, subprocess, tempfile
import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
from matplotlib.backends.backend_pdf import PdfPages
from matplotlib.patches import Rectangle, FancyBboxPatch, Circle, Polygon

# --- parameters (same as the .scad) ---
pw, pl, pt, clr = 26.7, 45.0, 1.6, 0.3
xw, xl, xpcb, shield_h, shield_len = 17.78, 20.96, 1.0, 3.05, 10.6
usb_out, usb_w, usb_z0, usb_z1 = 1.51, 8.94, 1.0, 4.21
xiao_under = 14.25
sw, sw_h, bat_w, bat_l, bat_h = 6.0, 4.3, 13.0, 27.0, 4.0
btn = {"SEAT": (pw / 2, 18), "UNLOCK": (pw / 2 - 10, 30), "LOCK": (pw / 2 + 10, 30)}
xz = 1.0
pz0 = xz + shield_h; pz1 = pz0 + pt; stem_z = pz1 + sw_h
lid_z0 = max(stem_z, pz1 + bat_h) + 0.15; lid_t = 2.6; lid_z1 = lid_z0 + lid_t
wall, floor_t = 2.2, 1.4
xa = pl - xiao_under; xb = xa + xl
xx0 = (pw - xw) / 2
cav = ((-clr, -clr), (pw + clr, xb + clr))
bot_y = -14.0; slot_y, slot_l, slot_h = bot_y + 6.2, 13.0, 3.8
outer = ((-3.5, bot_y), (pw + 3.5, cav[1][1] + wall))
key_c = {"UNLOCK": (6.0, 30), "LOCK": (pw - 6.0, 30), "SEAT": (pw / 2, 18)}
key_s = {"UNLOCK": (10, 8), "LOCK": (10, 8), "SEAT": (14, 6)}
key_top = {"UNLOCK": 0.45, "LOCK": 0.45, "SEAT": 0.2}
SCAD = os.path.join(os.path.dirname(os.path.abspath(__file__)), "remote_key_enclosure.scad")


def scad_paths(expr):
    """2D outline(s) of a module call in the .scad, via OpenSCAD SVG export."""
    with tempfile.TemporaryDirectory() as d:
        src, out = os.path.join(d, "o.scad"), os.path.join(d, "o.svg")
        open(src, "w").write(f"use <{SCAD}>\n{expr}\n")
        subprocess.run(["openscad", "-o", out, src], capture_output=True, check=True)
        svg = open(out).read()
    paths = []
    for d_attr in re.findall(r' d="([^"]+)"', svg):
        for sub in re.split(r"[Zz]", d_attr):
            pts = [(float(a), -float(b)) for a, b in re.findall(r"(-?[\d.]+),(-?[\d.]+)", sub)]
            if len(pts) > 2: paths.append(pts)
    return paths
bat_over = 3.0
bat_x0 = pw / 2 - bat_w / 2; bat_y0 = pl + bat_over - bat_l
led_y = xa + 15.9; led_x = [xx0 + 3.30, xx0 + 14.54]
xb_y = xa + 20.04; xb_x = [xx0 + 2.51, xx0 + 15.26]
pipe_y = bat_y0 + bat_l + 0.4 + 0.9; pin_y = xb_y + 0.5
snap_y = [9, 39.5]
A4 = (8.27, 11.69)
BLUE, RED = "#1f4e9c", "#c0392b"


def dim(ax, p0, p1, off, text, horiz=True, color=RED, fs=7):
    """Linear dimension between p0 and p1, offset perpendicular by off."""
    (x0, y0), (x1, y1) = p0, p1
    if horiz:
        y = y0 + off
        ax.plot([x0, x0], [y0, y], color=color, lw=0.4); ax.plot([x1, x1], [y1, y], color=color, lw=0.4)
        ax.annotate("", (x0, y), (x1, y), arrowprops=dict(arrowstyle="<->", color=color, lw=0.6, shrinkA=0, shrinkB=0))
        ax.text((x0 + x1) / 2, y + 0.4, text, ha="center", va="bottom", fontsize=fs, color=color)
    else:
        x = x0 + off
        ax.plot([x0, x], [y0, y0], color=color, lw=0.4); ax.plot([x1, x], [y1, y1], color=color, lw=0.4)
        ax.annotate("", (x, y0), (x, y1), arrowprops=dict(arrowstyle="<->", color=color, lw=0.6, shrinkA=0, shrinkB=0))
        ax.text(x + 0.4, (y0 + y1) / 2, text, ha="left", va="center", fontsize=fs, color=color, rotation=90)


def rect(ax, x0, y0, w, h, **kw):
    ax.add_patch(Rectangle((x0, y0), w, h, **kw))


def page_top(pdf):
    fig = plt.figure(figsize=A4); ax = fig.add_axes([0.06, 0.05, 0.9, 0.86])
    fig.suptitle("OSTYX remote key - TOP VIEW (lid removed), all mm\n"
                 "Origin (0,0) = perf board bottom-left corner at strap end", fontsize=11)
    (ox0, oy0), (ox1, oy1) = outer
    for pts in scad_paths("fob2d();"):
        ax.add_patch(Polygon(pts, closed=True, fc="#e8e8e8", ec="k", lw=1))
    ax.add_patch(FancyBboxPatch((cav[0][0], cav[0][1]), cav[1][0] - cav[0][0], cav[1][1] - cav[0][1],
                                boxstyle="round,pad=0,rounding_size=1", fc="white", ec="k", lw=0.8))
    for pts in scad_paths("slot2d();"):
        ax.add_patch(Polygon(pts, closed=True, fc="white", ec="k", lw=0.8))
    ax.text(pw / 2, slot_y - 3.2, f"strap slot {slot_l} x {slot_h}", ha="center", fontsize=6)
    # XIAO (under perf), shield, USB
    rect(ax, xx0, xa, xw, xl, fc="#9db8e8", ec=BLUE, lw=1, ls="--", alpha=0.6)
    rect(ax, xx0 + (xw - 12.6) / 2, pl - shield_len, 12.6, shield_len, fc="#c8c8c8", ec="gray", lw=0.6, alpha=0.7)
    rect(ax, pw / 2 - usb_w / 2, xb + usb_out - 7.9, usb_w, 7.9, fc="#aaaaaa", ec="k", lw=0.6)
    ax.text(pw / 2, xb - 1.5, "USB-C", ha="center", fontsize=7)
    ax.text(xx0 + 0.5, xb - 4.5, "XIAO ESP32-C6\n(under perf)", fontsize=6.5, color=BLUE)
    # perf
    rect(ax, 0, 0, pw, pl, fc="#7fbf7f", ec="darkgreen", lw=1, alpha=0.55)
    ax.text(1, 1, "perf board", fontsize=7, color="darkgreen")
    # battery
    rect(ax, bat_x0, bat_y0, bat_w, bat_l, fc="#f2d64b", ec="#a08000", lw=1, alpha=0.9)
    ax.text(pw / 2, bat_y0 + bat_l / 2, "LiPo\n27 x 13 x 4", ha="center", va="center", fontsize=7)
    rect(ax, cav[0][0] + 0.15, pl + clr, cav[1][0] - cav[0][0] - 0.3, cav[1][1] - 0.1 - pl - clr, fc="none", ec="k", lw=0.8, ls="-.")
    for i, n in enumerate("RB"):
        ax.add_patch(Circle((led_x[i], led_y), 0.5, fc="red", ec="k", lw=0.4))
        ax.add_patch(Circle((led_x[i], pipe_y), 0.8, fc="white", ec="k", lw=0.6))
        ax.plot([led_x[i]] * 2, [led_y, pipe_y], color="k", lw=0.5, ls=":")
        rect(ax, xb_x[i] - 0.83, xb_y - 1.5, 1.66, 3, fc="#ddd", ec="k", lw=0.4)
        ax.add_patch(Circle((xb_x[i], pin_y), 0.65, fc="k"))
        ax.text(pw + 0.6 if i else -0.6, pipe_y + 1, f"{n} LED pipe ({led_x[i]:.2f}, {pipe_y:.2f})\n{n} btn pin ({xb_x[i]:.2f}, {pin_y:.2f})",
                fontsize=5.5, ha="left" if i else "right", va="center")
    for y in snap_y:
        for x in (cav[0][0], cav[1][0] - 0.8):
            rect(ax, x, y - 2, 0.8, 4, fc="#d35400", ec="k", lw=0.4)
    ax.text(cav[0][0] + 1, snap_y[0] + 2.4, "snap hook", fontsize=5.5, color="#d35400")
    # switches
    for n, (cx, cy) in btn.items():
        rect(ax, cx - sw / 2, cy - sw / 2, sw, sw, fc="#444", ec="k")
        ax.add_patch(Circle((cx, cy), 1.7, fc="#111", ec="w", lw=0.5))
        ax.text(cx, cy - sw / 2 - 1.2, f"{n}\n({cx:.2f}, {cy:.0f})", ha="center", va="top", fontsize=6.5)
    for pts in scad_paths("for (i = [0 : 2]) key2d(i);"):
        ax.add_patch(Polygon(pts, closed=True, fc="none", ec="#8e44ad", lw=1.0, ls="--"))
    for pts in scad_paths("island2d();"):
        ax.add_patch(Polygon(pts, closed=True, fc="none", ec="#8e44ad", lw=0.5, ls=":"))
    for n, (kx, ky) in key_c.items():
        ax.text(kx, ky + key_s[n][1] / 2 + 0.3, f"key {key_s[n][0]}x{key_s[n][1]} @({kx:.2f},{ky})", ha="center", fontsize=5.5, color="#8e44ad")
    # dimensions
    dim(ax, (0, 4), (pw, 4), 0, f"perf {pw}")
    dim(ax, (ox0, oy1), (ox1, oy1), 3, f"outer {ox1 - ox0:.1f}")
    dim(ax, (0, 0), (0, pl), -4.5, f"perf {pl:.0f}", horiz=False)
    dim(ax, (ox0, oy0), (ox0, oy1), -4.5, f"outer {oy1 - oy0:.2f}", horiz=False)
    dim(ax, (pw, 0), (pw, btn['SEAT'][1]), 4, f"{btn['SEAT'][1]:.0f}", horiz=False)
    dim(ax, (pw, 0), (pw, btn['LOCK'][1]), 7.5, f"{btn['LOCK'][1]:.0f}", horiz=False)
    dim(ax, (pw, xa), (pw, xb), 11, f"XIAO {xl}", horiz=False, color=BLUE)
    dim(ax, (pw, pl), (pw, xb + usb_out), 4, f"{xb + usb_out - pl:.2f}", horiz=False, color=BLUE)
    for n in btn:
        ax.plot([btn[n][0]] * 2, [8.5, btn[n][1]], color=RED, lw=0.3, ls=":")
    dim(ax, (btn["UNLOCK"][0], 8.5), (btn["SEAT"][0], 8.5), 0, "10")
    dim(ax, (btn["SEAT"][0], 8.5), (btn["LOCK"][0], 8.5), 0, "10")
    dim(ax, (bat_x0, 41), (bat_x0 + bat_w, 41), 0, "13", fs=6)
    dim(ax, (bat_x0 + 1.5, bat_y0), (bat_x0 + 1.5, bat_y0 + bat_l), 0, "27", horiz=False, fs=6)
    dim(ax, (xx0, xa), (xx0 + xw, xa), -1.5, f"{xw}", color=BLUE, fs=6)
    ax.text(pw + 0.5, bat_y0 - 0.2, f"LiPo y {bat_y0:.0f}-{bat_y0 + bat_l:.0f}\n(3 past perf edge)", fontsize=6, va="top")
    ax.text(pw + 0.4, pl + 0.3, "shield edge = perf top edge", fontsize=6, color="gray")
    ax.set_xlim(ox0 - 16, ox1 + 16); ax.set_ylim(oy0 - 11, oy1 + 17)
    ax.set_aspect("equal"); ax.axis("off")
    pdf.savefig(fig); plt.close(fig)


def page_section(pdf):
    fig = plt.figure(figsize=A4)
    fig.suptitle("OSTYX remote key - SIDE SECTIONS / STACK HEIGHTS, all mm\nz = 0 at tray floor top", fontsize=11)
    # long section through x = centre (SEAT key + battery + XIAO)
    ax = fig.add_axes([0.08, 0.53, 0.86, 0.38]); ax.set_title("Long section (side view, strap end left, USB end right)", fontsize=8)
    (_, oy0), (_, oy1) = outer
    rect(ax, oy0, -floor_t, oy1 - oy0, floor_t, fc="#bbb", ec="k")
    rect(ax, oy0, 0, cav[0][1] - oy0, lid_z0, fc="#bbb", ec="k"); rect(ax, oy1 - wall, 0, wall, lid_z0, fc="#bbb", ec="k")
    rect(ax, slot_y - slot_h / 2, -floor_t, slot_h, lid_z1 + floor_t, fc="white", ec="k", lw=0.5)
    rect(ax, oy0, lid_z0, oy1 - oy0, lid_t, fc="#888", ec="k")
    rect(ax, slot_y - slot_h / 2, lid_z0, slot_h, lid_t, fc="white", ec="k", lw=0.5)
    rect(ax, xa, xz, xl, xpcb, fc="#9db8e8", ec=BLUE)
    rect(ax, pl - shield_len, xz + xpcb, shield_len, shield_h - xpcb, fc="#ccc", ec="gray")
    rect(ax, xb + usb_out - 7.9, xz + usb_z0, 7.9, usb_z1 - usb_z0, fc="#aaa", ec="k")
    rect(ax, 0, pz0, pl, pt, fc="#7fbf7f", ec="darkgreen")
    rect(ax, bat_y0, pz1, bat_l, bat_h, fc="#f2d64b", ec="#a08000")
    by = btn["SEAT"][1]
    rect(ax, by - sw / 2, pz1, sw, sw_h - 0.8, fc="#444", ec="k"); rect(ax, by - 1.7, pz1 + sw_h - 0.8, 3.4, 0.8, fc="#111")
    kh = key_s["SEAT"][1]
    rect(ax, by - kh / 2 - 0.8, stem_z, kh + 1.6, 0.8, fc="#333"); rect(ax, by - kh / 2, stem_z, kh, lid_z1 - stem_z, fc="#333")
    labels = [(0, "0  floor top"), (xz, f"{xz}  XIAO PCB bottom"), (pz0, f"{pz0:.2f}  shield top = perf bottom"),
                 (pz1, f"{pz1:.2f}  perf top"), (pz1 + bat_h, f"{pz1 + bat_h:.2f}  LiPo top"),
                 (stem_z, f"{stem_z:.2f}  switch stem top"), (lid_z0, f"{lid_z0:.2f}  lid underside"),
                 (lid_z1, f"{lid_z1:.2f}  lid top"), (-floor_t, f"{-floor_t}  case bottom")]
    last = -99
    for z, t in sorted(labels):
        ty = max(z, last + 0.9); last = ty
        ax.plot([oy1, oy1 + 2, oy1 + 3.5], [z, z, ty], color=RED, lw=0.4)
        ax.text(oy1 + 3.7, ty, t, fontsize=6.5, va="center", color=RED)
    ax.text(by, lid_z1 + 0.4, "SEAT key\n+0.2 above lid", ha="center", fontsize=6)
    ax.text(xb - 2, xz + usb_z1 + 0.3, "USB-C top 5.21", ha="center", fontsize=6)
    ax.set_xlim(oy0 - 2, oy1 + 30); ax.set_ylim(-3, lid_z1 + 4); ax.set_aspect("equal"); ax.axis("off")

    # cross section through LOCK/UNLOCK row
    ax = fig.add_axes([0.08, 0.08, 0.86, 0.38]); ax.set_title(f"Cross section at y = {btn['LOCK'][1]:.0f} (through LOCK / UNLOCK)", fontsize=8)
    (ox0, _), (ox1, _) = outer
    rect(ax, ox0, -floor_t, ox1 - ox0, floor_t, fc="#bbb", ec="k")
    rect(ax, ox0, 0, cav[0][0] - ox0, lid_z0, fc="#bbb", ec="k"); rect(ax, cav[1][0], 0, ox1 - cav[1][0], lid_z0, fc="#bbb", ec="k")
    rect(ax, ox0, lid_z0, ox1 - ox0, lid_t, fc="#888", ec="k")
    rect(ax, 0, pz0, pw, pt, fc="#7fbf7f", ec="darkgreen")
    rect(ax, bat_x0, pz1, bat_w, bat_h, fc="#f2d64b", ec="#a08000")
    for n in ("UNLOCK", "LOCK"):
        cx = btn[n][0]
        rect(ax, cx - sw / 2, pz1, sw, sw_h - 0.8, fc="#444", ec="k"); rect(ax, cx - 1.7, pz1 + sw_h - 0.8, 3.4, 0.8, fc="#111")
        kx, kw = key_c[n][0], key_s[n][0]
        rect(ax, kx - kw / 2 - 0.8, stem_z, kw + 1.6, 0.8, fc="#333"); rect(ax, kx - kw / 2, stem_z, kw, lid_z1 + key_top[n] - stem_z, fc="#333")
        ax.text(kx, lid_z1 + 1.0, f"{n} key\n+{key_top[n]} above lid", ha="center", fontsize=6)
    dim(ax, (bat_x0, pz1), (bat_x0 + bat_w, pz1), -2.2, "LiPo 13 (0.35 gap each side)", fs=6)
    dim(ax, (ox0, -floor_t), (ox1, -floor_t), -2.5, f"outer {ox1 - ox0:.1f} (at top end)")
    dim(ax, (ox1, -floor_t), (ox1, lid_z1), 2, f"{lid_z1 + floor_t:.1f}", horiz=False)
    ax.text(pw / 2, pz0 - 2, "XIAO is not under this row\n(it starts at y = 30.75)", ha="center", fontsize=6, color=BLUE)
    ax.set_xlim(ox0 - 3, ox1 + 6); ax.set_ylim(-7, lid_z1 + 5); ax.set_aspect("equal"); ax.axis("off")
    pdf.savefig(fig); plt.close(fig)


def page_tables(pdf):
    fig = plt.figure(figsize=A4); fig.suptitle("OSTYX remote key - DIMENSIONS + DESIGN SUMMARY", fontsize=11)
    rows = [
        ("XIAO ESP32-C6 (from STEP)", ""),
        ("PCB", "20.96 x 17.78 x 1.0 (pads 0.26 below)"),
        ("USB-C", "8.94 wide, top 4.21 above PCB bottom, sticks out 1.51"),
        ("RF shield", "10.6 long, top 3.05 above PCB bottom, edge 14.25 from antenna end"),
        ("On-board B/R buttons", "next to USB, 1.66 x 3, pin holes in lid"),
        ("Ceramic antenna", "far end (y 30.9-32.9 here), under the perf board"),
        ("Your parts", ""),
        ("Perf board", "26.7 x 45 x 1.6  (you said 26-27 wide)"),
        ("Tact switches", "KFC-A06B-4.3: 6 x 6, 4.3 total height incl. stem, 0.25 travel"),
        ("LiPo (Witty Fox 200 mAh)", "27 x 13 x 3-4 (4 used), between LOCK/UNLOCK"),
        ("Layout (switch centres)", ""),
        ("SEAT unlock (bottom)", f"x {btn['SEAT'][0]:.2f}, y {btn['SEAT'][1]:.0f}  (centred; body top 24 from perf top edge)"),
        ("LOCK long press", "pairing (small waves icon on LOCK key)"),
        ("UNLOCK (left)", f"x {btn['UNLOCK'][0]:.2f}, y {btn['UNLOCK'][1]:.0f}  (10 left of SEAT; body top 12 from top edge)"),
        ("LOCK (right)", f"x {btn['LOCK'][0]:.2f}, y {btn['LOCK'][1]:.0f}  (10 right of SEAT; body top 12 from top edge)"),
        ("LiPo", f"x {bat_x0:.2f}-{bat_x0 + bat_w:.2f}, y {bat_y0:.0f}-{bat_y0 + bat_l:.0f} (3 mm past perf edge)"),
        ("R LED / B LED (STEP)", f"({led_x[0]:.2f}, {led_y:.2f}) / ({led_x[1]:.2f}, {led_y:.2f}), under LiPo overhang"),
        ("R / B button (STEP)", f"({xb_x[0]:.2f}, {xb_y:.2f}) / ({xb_x[1]:.2f}, {xb_y:.2f}), 1.66 x 3, top z 2.53"),
        ("XIAO", f"x {xx0:.2f}-{xx0 + xw:.2f}, y {xa:.2f}-{xb:.2f}; USB-C face y {xb + usb_out:.2f}"),
        ("Enclosure", ""),
        ("Outer size", f"{outer[1][0] - outer[0][0]:.1f} W x {outer[1][1] - outer[0][1]:.2f} L x {lid_z1 + floor_t:.1f} H, tapered fob, strap slot"),
        ("Walls / floor / lid", f"{wall} / {floor_t} / {lid_t}; clearance {clr} around perf"),
        ("Keys", "UNLOCK/LOCK 10x8 (+0.45), SEAT-unlock pill 14x6 (+0.2); 0.8 flange trapped; white icons"),
        ("Top shell", "2.6 thick, 1.6 top fillet, groove onto 1.0x0.9 tongue + snap ridges; OLA + R/B inlay"),
        ("Back badge", "OSTYX / DESIGNED & MADE BY / SUHAIL, 28 x 16.5 x 0.8, face-up print, press-fit"),
        ("Bottom shell", "1.2 x 45deg bottom chamfer; pry notches near strap end"),
        ("Perf hold", f"rests on shield + 8 wall posts; 4 snap hooks over perf top edge at y {snap_y}"),
        ("Guide block", "y 45.3-51.9 over XIAO USB end; tunnel ceiling clamps USB shell (z 5.21)"),
        ("LED light pipes", f"white 1.6 mm, jog from LED to y {pipe_y:.2f}, flush with lid top"),
        ("Button pin holes", f"1.3 mm through lid + block at y {pin_y:.2f} (paper clip)"),
        ("Verified", ""),
        ("1:1 sheet", "perf board, XIAO, LiPo and switch positions checked by laying parts on the 1:1 A4"),
        ("Switches", "bodies 12 mm (LOCK/UNLOCK) and 24 mm (SEAT) from the perf top edge, 10 mm apart"),
    ]
    ax = fig.add_axes([0.05, 0.04, 0.9, 0.88]); ax.axis("off")
    y = 1.0
    for k, v in rows:
        if v == "":
            y -= 0.008; ax.text(0, y, k, fontsize=9, weight="bold", color=BLUE, transform=ax.transAxes); y -= 0.028
        else:
            ax.text(0.02, y, k, fontsize=7.5, transform=ax.transAxes)
            ax.text(0.33, y, v, fontsize=7.5, transform=ax.transAxes); y -= 0.024
    pdf.savefig(fig); plt.close(fig)


if __name__ == "__main__":
    import sys
    if "--png" in sys.argv:
        for i, f in enumerate((page_top, page_section, page_tables)):
            class P:
                def savefig(self, fig, i=i): fig.savefig(f"/tmp/dimpg-{i}.png", dpi=80)
            f(P())
        sys.exit()
    out = "remote_key_dimensions_A4.pdf"
    with PdfPages(out) as pdf:
        page_top(pdf); page_section(pdf); page_tables(pdf)
    print("written", out)
