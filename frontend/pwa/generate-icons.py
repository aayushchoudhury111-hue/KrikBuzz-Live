"""Generate the bundled, dependency-free PWA cricket icons."""
from pathlib import Path
import math
import struct
import zlib

OUT = Path(__file__).resolve().parents[1] / "public"


def segment(x, y, ax, ay, bx, by, width):
    dx, dy = bx - ax, by - ay
    t = max(0, min(1, ((x - ax) * dx + (y - ay) * dy) / (dx * dx + dy * dy)))
    return (x - ax - t * dx) ** 2 + (y - ay - t * dy) ** 2 <= width * width


def color(x, y):
    base = (23, 63, 48)
    cream = (248, 243, 222)
    for sx in (0.34, 0.43, 0.52):
        if segment(x, y, sx, 0.43, sx, 0.72, 0.016):
            base = cream
    if segment(x, y, 0.33, 0.41, 0.53, 0.41, 0.014):
        base = cream
    dx, dy = x - 0.66, y - 0.35
    if dx * dx + dy * dy < 0.105 ** 2:
        base = (185, 60, 48)
        if abs(dx + 0.40 * dy) < 0.009 or abs(dx + 0.40 * dy - 0.027) < 0.006:
            base = cream
    return base


def chunk(kind, data):
    return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data) & 0xffffffff)


def generate(size):
    raw = bytearray()
    for py in range(size):
        raw.append(0)
        for px in range(size):
            samples = [color((px + ox) / size, (py + oy) / size)
                       for ox, oy in ((0.25, 0.25), (0.75, 0.25), (0.25, 0.75), (0.75, 0.75))]
            raw.extend(sum(c[i] for c in samples) // len(samples) for i in range(3))
    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 2, 0, 0, 0))
    png += chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")
    (OUT / f"icon-{size}.png").write_bytes(png)


OUT.mkdir(parents=True, exist_ok=True)
for dimension in (192, 512):
    generate(dimension)
