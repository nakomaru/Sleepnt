#!/usr/bin/env python3
"""
Generates Sleepn't's launcher icons from one description each, so they stay consistent:
  - Android adaptive icon XML + vector foreground/background/monochrome   -> app/src/main/res
  - SVG previews                                                          -> docs/icons
Run:  python3 tools/gen_icons.py   (PNGs are made by tools/render_icons.js)

Art lives on a 108x108 canvas; the launcher mask shows roughly the middle 72x72, so keep key
shapes inside x,y in [18, 90].
"""
import math, os, sys

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
RES = os.path.join(ROOT, "app/src/main/res")
DOCS = os.path.join(ROOT, "docs/icons")

# ---------- tiny shape DSL (every shape becomes an SVG path string) ----------
def circle(cx, cy, r, fill):
    return dict(d=f"M{cx - r},{cy}a{r},{r} 0 1,0 {2 * r},0a{r},{r} 0 1,0 {-2 * r},0z", fill=fill)

def rect(x, y, w, h, fill, rx=0):
    if rx == 0:
        return dict(d=f"M{x},{y}h{w}v{h}h{-w}z", fill=fill)
    return dict(d=f"M{x + rx},{y}h{w - 2 * rx}a{rx},{rx} 0 0 1 {rx},{rx}v{h - 2 * rx}a{rx},{rx} 0 0 1 {-rx},{rx}h{-(w - 2 * rx)}a{rx},{rx} 0 0 1 {-rx},{-rx}v{-(h - 2 * rx)}a{rx},{rx} 0 0 1 {rx},{-rx}z", fill=fill)

def path(d, fill):
    return dict(d=d, fill=fill)

def stroke(d, color, width, cap="round"):
    return dict(d=d, stroke=color, width=width, cap=cap)

def line(x1, y1, x2, y2, color, width):
    return stroke(f"M{x1},{y1}L{x2},{y2}", color, width)

CREAM, SUN, SUN2, CORAL, NIGHT, INDIGO, INK, MINT = "#FFF3E0", "#FFCA28", "#FFA000", "#FF7043", "#1A1F4B", "#283593", "#1B1B2F", "#26C6DA"

def rays(cx, cy, r1, r2, n, a0, a1, color, w):
    out = []
    for i in range(n):
        a = math.radians(a0 + (a1 - a0) * i / (n - 1))
        out.append(line(round(cx + r1 * math.cos(a), 2), round(cy + r1 * math.sin(a), 2), round(cx + r2 * math.cos(a), 2), round(cy + r2 * math.sin(a), 2), color, w))
    return out

def zee(x, y, s, color, w):
    return stroke(f"M{x},{y}h{s}l{-s},{s}h{s}", color, w)

ICONS = {}

# 1. Sunrise: the sun coming up on a deep-blue morning
ICONS["ic_launcher_sun"] = dict(
    title="Sunrise",
    bg=[rect(0, 0, 108, 108, "#1E2A78"), circle(54, 66, 46, "#3949AB"), circle(54, 66, 34, "#E57373"), circle(54, 66, 24, "#FFB74D")],
    fg=[path("M32,66A22,22 0 0 1 76,66z", SUN)] + rays(54, 66, 28, 36, 7, 200, 340, SUN, 3.2) +
       [rect(18, 66, 72, 3, CREAM, 1.5), rect(18, 72, 72, 18, "#1A1F4B", 0), line(30, 78, 78, 78, "#3949AB", 2), line(40, 84, 68, 84, "#3949AB", 2)],
)

# 2. Moon & Zzz: the thing we are fighting
ICONS["ic_launcher_moon"] = dict(
    title="Moon",
    bg=[rect(0, 0, 108, 108, NIGHT), circle(30, 28, 1.2, CREAM), circle(86, 70, 1.4, CREAM), circle(24, 80, 1, CREAM), circle(70, 22, 1.2, CREAM)],
    fg=[circle(46, 58, 23, SUN), circle(57, 50, 20, NIGHT), circle(40, 66, 3, SUN2), circle(50, 72, 2, SUN2),
        zee(62, 34, 9, CREAM, 3.2), zee(73, 24, 7, CREAM, 2.8), zee(81, 17, 5, CREAM, 2.4)],
)

# 3. The default, brand icon: an alarm clock that is wide awake. Sleepn't.
ICONS["ic_launcher"] = dict(
    title="Wide Awake",
    bg=[rect(0, 0, 108, 108, "#E64A19"), circle(54, 58, 44, "#F4511E")],
    fg=[circle(33, 31, 9, CREAM), circle(75, 31, 9, CREAM), circle(33, 31, 5, "#FFB300"), circle(75, 31, 5, "#FFB300"),
        line(40, 85, 33, 94, CREAM, 4), line(68, 85, 75, 94, CREAM, 4),
        circle(54, 58, 29, CREAM), circle(54, 58, 25, "#FFFFFF"),
        circle(44, 54, 8, "#FFFFFF"), circle(64, 54, 8, "#FFFFFF"),
        stroke("M36,54a8,8 0 1,0 16,0a8,8 0 1,0 -16,0", INK, 2.2), stroke("M56,54a8,8 0 1,0 16,0a8,8 0 1,0 -16,0", INK, 2.2),
        circle(45, 55, 3.4, INK), circle(65, 55, 3.4, INK),
        stroke("M38,44l10,3", INK, 2.6), stroke("M70,44l-10,3", INK, 2.6),
        stroke("M46,69q8,6 16,0", INK, 2.6)],
)

# 4. Bell: the classic
ICONS["ic_launcher_bell"] = dict(
    title="Bell",
    bg=[rect(0, 0, 108, 108, "#00695C"), circle(54, 54, 44, "#00897B")],
    fg=[path("M54,24c-11,0 -18,8 -18,19v13c0,5 -3,9 -7,12v4h50v-4c-4,-3 -7,-7 -7,-12V43c0,-11 -7,-19 -18,-19z", SUN),
        stroke("M44,32c3,-3 7,-4 10,-4", "#FFF8E1", 2.4),
        circle(54, 21, 4, SUN), circle(54, 79, 6, SUN2),
        stroke("M24,40q-3,10 0,20", CREAM, 3), stroke("M84,40q3,10 0,20", CREAM, 3),
        stroke("M17,35q-5,15 0,30", CREAM, 2.4), stroke("M91,35q5,15 0,30", CREAM, 2.4)],
)

# 5. Pixel sun: 8-bit morning
def pixel_sun():
    rows = [
        "..XXXX..",
        ".XXXXXX.",
        "XXXXXXXX",
        "XXXXXXXX",
        "XXXXXXXX",
        "XXXXXXXX",
        ".XXXXXX.",
        "..XXXX..",
    ]
    s, ox, oy = 7, 26, 22
    out = []
    for r, row in enumerate(rows):
        for c, ch in enumerate(row):
            if ch == "X":
                edge = r in (0, 7) or c in (0, 7) or (r in (1, 6) and c in (1, 6))
                out.append(rect(ox + c * s, oy + r * s, s + 0.6, s + 0.6, SUN2 if edge else SUN))
    return out

ICONS["ic_launcher_pixel"] = dict(
    title="Pixel Sun",
    bg=[rect(0, 0, 108, 108, "#0D1B2A")] + [rect(x, y, 4, 4, CREAM) for x, y in [(14, 20), (90, 28), (22, 88), (82, 84), (60, 12)]],
    fg=pixel_sun() + [rect(14, 82, 80, 6, "#43A047"), rect(14, 88, 80, 6, "#2E7D32")],
)

# ---------- emitters ----------
def vec_path(el, mono=False):
    if "fill" in el:
        col = "#FF000000" if mono else to_argb(el["fill"])
        return f'    <path\n        android:fillColor="{col}"\n        android:pathData="{el["d"]}" />\n'
    col = "#FF000000" if mono else to_argb(el["stroke"])
    return (f'    <path\n        android:pathData="{el["d"]}"\n        android:strokeColor="{col}"\n'
            f'        android:strokeWidth="{el["width"]}"\n        android:strokeLineCap="{el["cap"]}"\n        android:strokeLineJoin="round" />\n')

def to_argb(c):
    c = c.lstrip("#")
    return "#FF" + c.upper() if len(c) == 6 else "#" + c.upper()

def vector(elements, mono=False):
    body = "".join(vec_path(e, mono) for e in elements)
    return ('<?xml version="1.0" encoding="utf-8"?>\n<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            '    android:width="108dp"\n    android:height="108dp"\n    android:viewportWidth="108"\n    android:viewportHeight="108">\n' + body + '</vector>\n')

def svg_el(el):
    if "fill" in el:
        return f'<path d="{el["d"]}" fill="{el["fill"]}"/>'
    return f'<path d="{el["d"]}" fill="none" stroke="{el["stroke"]}" stroke-width="{el["width"]}" stroke-linecap="{el["cap"]}" stroke-linejoin="round"/>'

def svg(icon, masked=True):
    inner = "".join(svg_el(e) for e in icon["bg"] + icon["fg"])
    clip = '<clipPath id="m"><rect x="0" y="0" width="108" height="108" rx="26"/></clipPath>' if masked else ""
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108" width="512" height="512"><defs>{clip}</defs><g clip-path="url(#m)">{inner}</g></svg>\n'

def write(path_, text):
    os.makedirs(os.path.dirname(path_), exist_ok=True)
    with open(path_, "w") as f:
        f.write(text)

def main():
    for name, icon in ICONS.items():
        suffix = name.replace("ic_launcher", "").lstrip("_") or "clock"
        write(f"{RES}/drawable/ic_fg_{suffix}.xml", vector(icon["fg"]))
        write(f"{RES}/drawable/ic_bg_{suffix}.xml", vector(icon["bg"]))
        write(f"{RES}/drawable/ic_mono_{suffix}.xml", vector(icon["fg"], mono=True))
        write(f"{RES}/mipmap-anydpi-v26/{name}.xml",
              '<?xml version="1.0" encoding="utf-8"?>\n<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
              f'    <background android:drawable="@drawable/ic_bg_{suffix}" />\n    <foreground android:drawable="@drawable/ic_fg_{suffix}" />\n'
              f'    <monochrome android:drawable="@drawable/ic_mono_{suffix}" />\n</adaptive-icon>\n')
        write(f"{DOCS}/{name}.svg", svg(icon))
    # old single-icon resources are superseded
    for stale in (f"{RES}/drawable/ic_launcher_foreground.xml", f"{RES}/values/ic_launcher_background.xml"):
        if os.path.exists(stale):
            os.remove(stale)
    print("generated", len(ICONS), "icons:", ", ".join(i["title"] for i in ICONS.values()))

if __name__ == "__main__":
    main()
