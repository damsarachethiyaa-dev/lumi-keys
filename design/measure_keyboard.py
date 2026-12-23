"""Measure keyboard geometry/colours from a 1440x3120 screenshot. px -> dp at 3.5."""
import sys
from collections import Counter
from PIL import Image

D = 3.5
img = Image.open(sys.argv[1]).convert("RGB")
W, H = img.size
px = img.load()
NAV_TOP = int(sys.argv[2]) if len(sys.argv) > 2 else 2950  # stop above nav bar


def diff(a, b):
    return max(abs(a[i] - b[i]) for i in range(3))


def hexc(c):
    return "#%02X%02X%02X" % c

# keyboard background: sample far left of the gap between row 2 and 3 region -> find via mode of x=2 column bottom part
col = Counter(px[2, y] for y in range(2000, NAV_TOP))
bg = col.most_common(1)[0][0]
# keyboard top: scan upward from 2100 at x=2 until colour differs from bg
y = 2300
while y > 1500 and diff(px[2, y], bg) < 6:
    y -= 1
kb_top = y + 1
# nav area colour
nav = px[W // 2 - 400, 3060]
print(f"image {sys.argv[1]}")
print(f"keyboard bg {hexc(bg)}  top y={kb_top}  nav-bar colour {hexc(nav)}")


def is_key_col(x, y0, y1):
    n = sum(1 for yy in range(y0, y1) if diff(px[x, yy], bg) > 10)
    return n > (y1 - y0) * 0.5

# row bands: rows where many pixels differ from bg (keys) below the suggestion strip
rowmask = []
for yy in range(kb_top, NAV_TOP):
    n = sum(1 for x in range(0, W, 4) if diff(px[x, yy], bg) > 10)
    rowmask.append(n > (W // 4) * 0.55)
bands = []
start = None
for i, m in enumerate(rowmask):
    yy = kb_top + i
    if m and start is None:
        start = yy
    if not m and start is not None:
        if yy - start > 60:
            bands.append((start, yy - 1))
        start = None
if start is not None:
    bands.append((start, NAV_TOP))

print(f"strip (toolbar/suggestions) height: {bands[0][0]-kb_top}px = {(bands[0][0]-kb_top)/D:.1f}dp")
prev_bottom = None
for bi, (y0, y1) in enumerate(bands):
    h = y1 - y0 + 1
    gapv = (y0 - prev_bottom - 1) if prev_bottom else None
    prev_bottom = y1
    # x runs
    ym0, ym1 = y0 + h // 3, y1 - h // 3
    runs = []
    s = None
    for x in range(W):
        k = is_key_col(x, ym0, ym1)
        if k and s is None:
            s = x
        if not k and s is not None:
            runs.append((s, x - 1)); s = None
    if s is not None:
        runs.append((s, W - 1))
    runs = [r for r in runs if r[1] - r[0] > 40]
    print(f"\nrow {bi+1}: y {y0}-{y1} height {h}px={h/D:.1f}dp" + (f"  gap above {gapv}px={gapv/D:.1f}dp" if gapv is not None else ""))
    for (a, b) in runs:
        w = b - a + 1
        # fill colour = mode in the key's lower-left quadrant
        c = Counter(px[x, yy] for x in range(a + 6, a + w // 3) for yy in range(y1 - h // 3, y1 - 8)).most_common(1)[0][0]
        # corner radius: walk down the left edge column until key colour
        r = 0
        while r < h // 2 and diff(px[a, y0 + r], bg) <= 10:
            r += 1
        # glyph bbox (pixels that differ strongly from fill)
        gx = [x for x in range(a, b + 1) for yy in range(y0, y1 + 1) if diff(px[x, yy], c) > 60 and diff(px[x, yy], bg) > 60]
        gy = [yy for x in range(a, b + 1) for yy in range(y0, y1 + 1) if diff(px[x, yy], c) > 60 and diff(px[x, yy], bg) > 60]
        g = f" glyph {min(gx)-a},{min(gy)-y0} {max(gx)-min(gx)+1}x{max(gy)-min(gy)+1}px" if gx else ""
        print(f"  x {a:4d}-{b:4d} w {w:4d}px={w/D:5.1f}dp fill {hexc(c)} radius~{r}px={r/D:.1f}dp{g}")
    gaps = [runs[i + 1][0] - runs[i][1] - 1 for i in range(len(runs) - 1)]
    if gaps:
        print(f"  horizontal gaps px {gaps}  left margin {runs[0][0]}px right margin {W-1-runs[-1][1]}px")
