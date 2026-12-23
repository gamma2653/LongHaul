"""Draws the textures and icon, and writes the matching model and block state files.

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
    "parcel": """
................
................
..kkkkkkkkkkkk..
.klltlllllltllk.
.klltlllllltllk.
.kttttttttttttk.
.kbbtbbbbbbtbbk.
.kbbtbbssbbtbbk.
.kbbtbbssbbtbbk.
.kttttttttttttk.
.kbbtbbbbbbtbbk.
.kddtddddddtddk.
.kddtddddddtddk.
..kkkkkkkkkkkk..
................
................
""",
    "bridge_kit": """
................
................
..........kkk...
........kkllbk..
......kkllbbdk..
....kkllbsdkk...
..kkllbbsdkllk..
.kllbsbdkkllbk..
.kbbsddkllbbdk..
.kddkkllbsdkk...
..kkllbbsdkk....
.kllbsbdkk......
.kbbsddk........
.kddkk..........
..kk............
................
""",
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


def grain(seed, x, y):
    """A repeatable number from 0 to 1 for each pixel."""
    return zlib.crc32(f"{seed}/{x}/{y}".encode()) % 1000 / 999


def shade(color, amount):
    return tuple(max(0, min(255, round(c * amount))) for c in color[:3]) + (255,)


def paint(rule):
    return [[rule(x, y) for x in range(16)] for y in range(16)]


def stone(x, y):
    """Flat stones with worn edges, in rows that don't line up."""
    row = y // 4
    across = (x + (row % 2) * 4 + (row // 2) * 2) % 16
    if y % 4 == 3 or across % 8 == 7:
        return shade((96, 88, 76), 0.85 + 0.2 * grain("gap", x, y))
    stone_id = grain("stone", across // 8, row)
    return shade((150, 142, 126), 0.86 + 0.16 * stone_id + 0.08 * grain("road", x, y))


def planks(x, y):
    if y % 4 == 3:
        return shade(PALETTE["d"], 0.9)
    return shade(PALETTE["b"], 0.92 + 0.2 * grain("plank", x // 5, y) + (0.08 if y % 4 == 0 else 0))


def paver_side(x, y):
    if x in (0, 15) or y in (0, 15):
        return shade(PALETTE["g"], 0.9 + 0.2 * grain("rim", x, y))
    return planks(x, y)


def paver_front(x, y):
    if 4 <= x <= 11 and 5 <= y <= 12:
        return shade((40, 34, 28), 1) if (x in (4, 11) or y in (5, 12)) else stone(x, y)
    return paver_side(x, y)


def paver_top(x, y):
    if 3 <= x <= 12 and 3 <= y <= 12:
        # An arrow in the stones: which way it will go.
        arrow = y >= 5 and abs(x - 7.5) < 1 or 4 <= y <= 7 and abs(x - 7.5) <= y - 3
        return PALETTE["c"] if arrow else shade((112, 104, 92), 0.85 + 0.25 * grain("fill", x, y))
    return paver_side(x, y)


def rope_ladder(x, y):
    if x in (3, 12):
        return shade(PALETTE["t"], 0.8 if y % 3 == 0 else 1)
    if y % 4 == 1 and 2 <= x <= 13:
        return PALETTE["l"]
    if y % 4 == 2 and 2 <= x <= 13:
        return PALETTE["d"]
    return PALETTE["."]


def post(x, y):
    if y in (2, 3, 12, 13):
        return PALETTE["i"] if y in (2, 12) else PALETTE["g"]
    return shade(PALETTE["b"], 0.8 + 0.3 * grain("post", x, y // 5))


BLOCK_ART = {"road": stone, "paver_side": paver_side, "paver_front": paver_front, "paver_top": paver_top,
             "rope_ladder": rope_ladder, "bridge_deck": planks, "zipline_anchor": post}


def box(start, end, texture, **faces):
    names = ("down", "up", "north", "south", "west", "east")
    return {"from": start, "to": end, "faces": {n: {"texture": faces.get(n, texture)} for n in names}}


def blocks(add_json):
    """Models and block states for everything in BLOCK_ART."""
    def tex(name):
        return f"longhaul:block/{name}"

    facing = {"north": 0, "east": 90, "south": 180, "west": 270}

    def turned(model, y):
        return {"model": model, **({"y": y} if y else {})}

    add_json("models/block/road.json", {"parent": "minecraft:block/cube_all", "textures": {"all": tex("road")}})
    add_json("blockstates/road.json", {"variants": {"": {"model": tex("road")}}})

    add_json("models/block/road_paver.json", {"parent": "minecraft:block/orientable", "textures": {
        "front": tex("paver_front"), "side": tex("paver_side"), "top": tex("paver_top")}})
    add_json("blockstates/road_paver.json", {"variants": {
        f"facing={f}": turned(tex("road_paver"), y) for f, y in facing.items()}})

    add_json("models/block/rope_ladder.json", {"parent": "minecraft:block/ladder", "textures": {
        "texture": tex("rope_ladder"), "particle": tex("rope_ladder")}})
    add_json("blockstates/rope_ladder.json", {"variants": {
        f"facing={f}": turned(tex("rope_ladder"), y) for f, y in facing.items()}})

    add_json("models/block/bridge_deck.json", {"parent": "minecraft:block/block", "textures": {
        "all": tex("bridge_deck"), "particle": tex("bridge_deck")}, "elements": [box([0, 13, 0], [16, 16, 16], "#all")]})
    add_json("blockstates/bridge_deck.json", {"variants": {"": {"model": tex("bridge_deck")}}})

    add_json("models/block/zipline_anchor.json", {"parent": "minecraft:block/block", "textures": {
        "post": tex("zipline_anchor"), "particle": tex("zipline_anchor")}, "elements": [
        box([6, 0, 6], [10, 16, 10], "#post"), box([5, 11, 5], [11, 14, 11], "#post"), box([4, 0, 4], [12, 2, 12], "#post")]})
    add_json("blockstates/zipline_anchor.json", {"variants": {"": {"model": tex("zipline_anchor")}}})

    for item in ("road", "road_paver", "zipline_anchor"):
        add_json(f"items/{item}.json", {"model": {"type": "minecraft:model", "model": tex(item)}})
    add_json("models/item/rope_ladder.json", {"parent": "minecraft:item/generated", "textures": {"layer0": tex("rope_ladder")}})
    add_json("items/rope_ladder.json", {"model": {"type": "minecraft:model", "model": "longhaul:item/rope_ladder"}})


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

    for block, rule in BLOCK_ART.items():
        files[ASSETS / f"textures/block/{block}.png"] = png(paint(rule))
    blocks(add_json)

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
