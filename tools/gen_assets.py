"""Draws the item textures and icon, and writes the matching item model files.

    python tools/gen_assets.py            write the files
    python tools/gen_assets.py --check    fail if any file is missing or out of date

Standard library only. Edit the pixel art below, not the PNGs.
"""
import json
import struct
import sys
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


def png(pixels):
    height, width = len(pixels), len(pixels[0])
    raw = b"".join(b"\0" + b"".join(bytes(p) for p in row) for row in pixels)

    def chunk(kind, data):
        body = kind + data
        return struct.pack(">I", len(data)) + body + struct.pack(">I", zlib.crc32(body))

    return (b"\x89PNG\r\n\x1a\n"
            + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(raw, 9))
            + chunk(b"IEND", b""))


def content(path, data):
    """What a file says, without how it was compressed: zlib builds differ in their output."""
    if path.suffix != ".png":
        return data.replace(b"\r\n", b"\n")
    pos, header, pixels = 8, b"", b""
    while pos < len(data):
        size, kind = struct.unpack(">I4s", data[pos:pos + 8])
        body = data[pos + 8:pos + 8 + size]
        header += body if kind == b"IHDR" else b""
        pixels += body if kind == b"IDAT" else b""
        pos += size + 12
    return header, zlib.decompress(pixels)


def build():
    files = {}

    def add_json(name, value):
        files[ASSETS / name] = (json.dumps(value, indent=2) + "\n").encode()

    for item in ART:
        files[ASSETS / f"textures/item/{item}.png"] = png(parse(item))
        add_json(f"models/item/{item}.json",
                 {"parent": "minecraft:item/generated", "textures": {"layer0": f"longhaul:item/{item}"}})
        add_json(f"items/{item}.json",
                 {"model": {"type": "minecraft:model", "model": f"longhaul:item/{item}"}})

    scale = 8
    background = (96, 128, 104, 255)
    files[ASSETS / "icon.png"] = png([
        [p if p[3] else background for p in row for _ in range(scale)]
        for row in parse("wooden_frame") for _ in range(scale)
    ])
    return files


def main():
    files = build()
    if "--check" in sys.argv[1:]:
        stale = [p for p, data in files.items() if not p.exists() or content(p, p.read_bytes()) != content(p, data)]
        for path in stale:
            print(f"Out of date: {path.relative_to(ASSETS)}")
        if stale:
            sys.exit("Run: python tools/gen_assets.py")
        print(f"{len(files)} generated files are up to date")
        return
    for path, data in files.items():
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(data)
    print(f"Wrote {len(files)} files")


if __name__ == "__main__":
    main()
