import re, sys, collections
d = r"d:\Ola s1 pro key\.agents\tasks\pcb-gerber\extracted"
out = []
for layer in ("F_Cu", "B_Cu"):
    txt = open(f"{d}\\ZB-REMOTE-4G-USB-v3.3-{layer}.gbr").read()
    attrs = {}
    aper = {}
    cur = None
    x = y = 0
    for m in re.finditer(r"%[^%]*%|[^*%]*\*", txt):
        s = m.group(0).strip()
        if s.startswith("%TO."):
            k, _, v = s[4:-2].partition(",")
            attrs[k] = v
        elif s.startswith("%TD"):
            k = s[3:-2].lstrip(".")
            if k: attrs.pop(k, None)
            else: attrs.clear()
        elif s.startswith("%ADD"):
            mm = re.match(r"%ADD(\d+)([^,*]+),?([^*]*)", s)
            aper[mm.group(1)] = (mm.group(2), mm.group(3))
        elif re.match(r"^D\d+\*$", s) and int(s[1:-1]) >= 10:
            cur = s[1:-1]
        else:
            mm = re.match(r"^(?:G0?1)?(?:X(-?\d+))?(?:Y(-?\d+))?(D0?[123])\*$", s)
            if mm:
                if mm.group(1): x = int(mm.group(1)) / 1e6
                if mm.group(2): y = int(mm.group(2)) / 1e6
                if mm.group(3) in ("D03", "D3") and "P" in attrs:
                    out.append((layer, attrs.get("P"), attrs.get("N"), attrs.get("PF", ""), x, y, aper.get(cur)))
seen = set()
rows = []
for r in out:
    key = (r[1], r[2])
    rows.append(r)
rows.sort(key=lambda r: (r[1].split(",")[0], int(re.sub(r"\D", "", r[1].split(",")[1]) or 0), r[0]))
for r in rows:
    print(f"{r[0]:5} {r[1]:14} {str(r[2]):10} {r[3]:20} ({r[4]:8.3f},{r[5]:8.3f}) {r[6]}")
# nets
print("\n==== NETS ====")
nets = collections.defaultdict(set)
for r in rows: nets[r[2]].add(r[1])
for n in sorted(nets, key=str):
    print(n, ":", " ".join(sorted(nets[n])))
