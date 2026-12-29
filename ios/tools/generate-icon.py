#!/usr/bin/env python3
"""Generate the opaque iOS app icon from CarbonRounds' three-bar geometry.

No third-party packages, downloaded assets, or personal identifiers. iOS itself
masks square icons into the current system shape.
"""
from pathlib import Path
import math
import struct
import zlib

SIZE = 1024
BASE = (25, 27, 30)
MARK = (245, 228, 76)
BARS = [(5.2, 12.4, 11.0, 25.2), (13.1, 6.8, 18.9, 25.2),
        (21.0, 10.2, 26.8, 25.2)]
SCALE = SIZE / 32
RADIUS = 1.2 * SCALE

def coverage(x, y, bounds):
    l, t, r, b = [v * SCALE for v in bounds]
    if x < l - 1 or y < t - 1 or x > r + 1 or y > b + 1:
        return 0.0
    cx = min(max(x + 0.5, l + RADIUS), r - RADIUS)
    cy = min(max(y + 0.5, t + RADIUS), b - RADIUS)
    distance = math.hypot(x + 0.5 - cx, y + 0.5 - cy)
    return max(0.0, min(1.0, RADIUS + 0.5 - distance))

def chunk(name, data):
    return struct.pack(">I", len(data)) + name + data + struct.pack(">I", zlib.crc32(name + data))

rows = bytearray()
for y in range(SIZE):
    rows.append(0)
    row = bytearray(BASE * SIZE)
    for bar in BARS:
        l, t, r, b = [v * SCALE for v in bar]
        if y < int(t) - 1 or y > int(b) + 1:
            continue
        for x in range(max(0, int(l) - 1), min(SIZE, int(r) + 2)):
            alpha = coverage(x, y, bar)
            row[x * 3:x * 3 + 3] = bytes(round(a + (b - a) * alpha) for a, b in zip(BASE, MARK))
    rows.extend(row)
png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", SIZE, SIZE, 8, 2, 0, 0, 0))
png += chunk(b"IDAT", zlib.compress(bytes(rows), 9)) + chunk(b"IEND", b"")
path = Path(__file__).resolve().parents[1] / "CarbonRoundsApp/Assets.xcassets/AppIcon.appiconset/AppIcon.png"
path.write_bytes(png)
print(path.name, len(png), "bytes")
