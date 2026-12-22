"""Draws the item textures and icon, and writes the matching item model files.

Run from the repository root: python tools/gen_assets.py
Standard library only. Edit the pixel art below, not the PNGs.
"""
import json
import struct
import zlib
from pathlib import Path

ASSETS = Path(__file__).resolve().parent.parent / "src/main/resources/assets/longhaul"

PALETTE = {
    ".": (0, 0, 0, 0),
    "k": (43, 29, 18, 255),     # outline
    "d": (84, 55, 32, 255),     # dark wood / leather
    "b": (122, 82, 48, 255),    # wood
    "l": (163, 116, 70, 255),   # light wood
    "t": (190, 150, 98, 255),   # canvas
    "c": (214, 180, 128, 255),  # canvas light
    "s": (226, 220, 204, 255),  # string
    "g": (92, 96, 104, 255),    # iron dark
    "i": (156, 162, 170, 255),  # iron
    "w": (216, 222, 228, 255),  # iron light
    "r": (150, 18, 12, 255),    # redstone dark
    "R": (240, 48, 28, 255),    # redstone lit
}

ART = {
    "sack": """
................
.....k.ss.k.....
.....kstsk......
......ksk.......
.....ktctk......
....kttcctk.....
...kdttccttk....
...kdtttcttk....
..kddtttcctdk...
..kdbttttctdk...
..kdbttttttdk...
..kdbbtttttdk...
..kddbbttttdk...
...kddbbbbdk....
....kkkkkkk.....
................
""",
    "wooden_frame": """
..kk........kk..
..kl........lk..
..klkkkkkkkklk..
..klbbbbbbbblk..
..klkkkkkkkklk..
..kls......slk..
..kl.s....s.lk..
..klkkkkkkkklk..
..klbbbbbbbblk..
..klkkkkkkkklk..
..kl.s....s.lk..
..kls......slk..
..klkkkkkkkklk..
..klddddddddlk..
..kkkkkkkkkkkk..
................
""",
    "reinforced_frame": """
..kk........kk..
..ki........ik..
..kwkkkkkkkkwk..
..kibbbbbbbbik..
..kikkkkkkkkik..
..kgig....gigk..
..kl.gi..ig.lk..
..kwkkkkkkkkwk..
..kibbbbbbbbik..
..kikkkkkkkkik..
..kl.gi..ig.lk..
..kgig....gigk..
..kwkkkkkkkkwk..
..kiggggggggik..
..kkkkkkkkkkkk..
................
""",
    "redstone_frame": """
..kk........kk..
..kR........Rk..
..kwkkkkkkkkwk..
..kibbbRRbbbik..
..kikkkkkkkkik..
..krig....girk..
..kR.gi..ig.Rk..
..kwkkkkkkkkwk..
..kirrrRRrrrik..
..kikkkkkkkkik..
..kR.gi..ig.Rk..
..krig....girk..
..kwkkkkkkkkwk..
..kigrRggRrgik..
..kkkkkkkkkkkk..
................
""",
}


def parse(name):
    rows = ART[name].split()
    assert len(rows) == 16 and all(len(r) == 16 for r in rows), f"{name} must be 16x16"
    return [[PALETTE[ch] for ch in row] for row in rows]


def write_png(path, pixels):
    height, width = len(pixels), len(pixels[0])
    raw = b"".join(b"\0" + b"".join(bytes(p) for p in row) for row in pixels)

    def chunk(kind, data):
        body = kind + data
        return struct.pack(">I", len(data)) + body + struct.pack(">I", zlib.crc32(body))

    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(b"\x89PNG\r\n\x1a\n"
                     + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0))
                     + chunk(b"IDAT", zlib.compress(raw, 9))
                     + chunk(b"IEND", b""))


def write_json(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2) + "\n", encoding="utf-8", newline="\n")


for item in ART:
    art = parse(item)
    write_png(ASSETS / f"textures/item/{item}.png", art)
    write_json(ASSETS / f"models/item/{item}.json",
               {"parent": "minecraft:item/generated", "textures": {"layer0": f"longhaul:item/{item}"}})
    write_json(ASSETS / f"items/{item}.json",
               {"model": {"type": "minecraft:model", "model": f"longhaul:item/{item}"}})

SCALE = 8
icon = parse("wooden_frame")
background = (96, 128, 104, 255)
write_png(ASSETS / "icon.png", [
    [p if p[3] else background for p in row for _ in range(SCALE)]
    for row in icon for _ in range(SCALE)
])
