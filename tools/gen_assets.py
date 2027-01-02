"""Draws the textures, and writes the matching model and block state files, plus recipes, their unlocks and drops for canvas.

    python tools/gen_assets.py            write the files
    python tools/gen_assets.py --check    fail if any file is missing or out of date, or left over

Standard library only. Edit the pixel art below, not the PNGs.
"""
import json
import struct
import sys
import zlib
from pathlib import Path

RESOURCES = Path(__file__).resolve().parent.parent / "src/main/resources"
ASSETS = RESOURCES / "assets/longhaul"
DATA = RESOURCES / "data/longhaul"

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
    "y": (250, 206, 92, 255),   # flame
    "o": (226, 126, 40, 255),   # embers
    "n": (62, 92, 74, 255),     # waxed cloth dark
    "N": (98, 134, 104, 255),   # waxed cloth
    "a": (176, 212, 232, 255),  # wind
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
    "bedroll": """
................
................
................
................
....kkkkkkkkk...
..kkccccccccck..
.kcttbbbbbbbbdk.
.kctckbbsbbbbsk.
.ktckckbsbbbbsk.
.ktckckbsbbbbsk.
.kctckbbsbbbbsk.
.kcttddddddddsk.
..kkkkkkkkkkkk..
................
................
................
""",
    "camp_kit": """
................
.kk..........kk.
.klk........klk.
..klkkkkkkkklk..
..kkccccccccdk..
.kcctcctcctccdk.
.kcttttttttttdk.
.kssssssssssssk.
.kctttttttttbdk.
.kcttttttttbbdk.
.kssssssssssssk.
.kbbrbbbbbbrbdk.
..kddddddddddk..
...kkkgiigkkk...
.....kgggk......
......kkk.......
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
    "pack_lantern": """
......kkkk......
.....k....k.....
.....k....k.....
....kkkkkkkk....
...kgiiiiiigk...
...kkkkkkkkkk...
....kgyyyygk....
....kgyccygk....
....kgyccygk....
....kgycsygk....
....kgyccygk....
....kgyyyygk....
...kkkkkkkkkk...
...kgiiiiiigk...
....kkkkkkkk....
................
""",
    "rain_cover": """
................
...kkkkkkkkkk...
..kNNNNNNNNNNk..
.kNNnNNNNnNNNNk.
.kNNnNNNNnNNNnk.
.kNnNNNNNnNNNnk.
.kNnNNNNNNnNNnk.
.kNnNNNNNNnNNnk.
.kNNnNNNNNnNnnk.
.kNNnNNNNnNNnnk.
.knNnNNNNnNNnnk.
.ksnnnnnnnnnnsk.
.kskkkkkkkkkksk.
..s..........s..
..s..........s..
................
""",
    "side_pouch": """
................
................
...kkkkkkkkkk...
..kblllllllllk..
.kbllllllllllbk.
.kbbllllllllbbk.
.kdbbbbbbbbbbdk.
.kddddkiikddddk.
.kbbbbkwikbbbbk.
.kbllbbkkbbllbk.
.kblllllllllbbk.
.kbllllllllbbdk.
.kbbbllllbbbddk.
..kddddddddddk..
...kkkkkkkkkk...
................
""",
    "spring": """
................
...kkkkkkkkkk...
..kwiiiiiiiigk..
...kkkkkkkkkk...
....kwwiiigk....
...kgkkkkkkk....
....kwwiiigk....
.....kkkkkkgk...
....kwwiiigk....
...kgkkkkkkk....
....kwwiiigk....
.....kkkkkkgk...
...kkkkkkkkkk...
..kiiiiiiigggk..
...kkkkkkkkkk...
................
""",
    "wind_vent": """
................
..a...a....a....
...a...a....a...
...a...a....a...
..a...a....a....
..kkkkkkkkkkkk..
..kwiiiiiiiigk..
...kikgkgkgik...
...kikgkgkgik...
....kikgkgik....
....kiiiiigk....
.....kaawik.....
.....kawaik.....
.....kwaaik.....
......kkkk......
................
""",
    "crafting_board": """
................
.kkkkkkkkkkkkkk.
.kllllllllllllk.
.klbbbkbbbkbblk.
.klbbbkbbbkbblk.
.klbbbkbbbkbblk.
.klkkkkkkkkkklk.
.klbbbkbbbkbblk.
.klbbbkbbbkbblk.
.klkkkkkkkkkklk.
.klbbbkbbbkbblk.
.klbbbkbbbkbblk.
.kddddddddddddk.
.kkkkkkkkkkkkkk.
................
................
""",
    "pack_saddle": """
................
................
....kkk..kkk....
...klbk..kblk...
...klbkkkkblk...
..kllllllllllk..
.kbllllllllllbk.
.kbbkkkkkkkkbbk.
.kbk........kbk.
.kbk........kbk.
.kdk........kdk.
.ksk........ksk.
..s..........s..
..s..........s..
................
................
""",
    "sturdy_pack_saddle": """
................
....kkk..kkk....
...kwik..kiwk...
...kigk..kgik...
...kigkkkkgik...
..kllllllllllk..
.kiiiiiiiiiiiik.
.kbbkkkkkkkkbbk.
.kik........kik.
.kbk........kbk.
.kik........kik.
.kdk........kdk.
.ksk........ksk.
..s..........s..
................
................
""",
    "pack_sheet": """
................
................
....kkkkkkkk....
...kcccccccck...
..kcctttttttck..
..kctttttttttk..
.kcttttttttttck.
.kctttkttktttck.
.kcttktttttkttk.
.kcttktttttkttk.
.kctktttttttktk.
.kskkkkkkkkkksk.
..s..........s..
..s..........s..
................
................
""",
    "trail_harness": """
................
.....kkkkkk.....
....kllllllk....
...klkkkkkklk...
...klk....klk...
...kbk....kbk...
..kiik....kiik..
..kbk......kbk..
..kbk......kbk..
..kbbk....kbbk..
...kbbkkkkbbk...
....kddyyddk....
.....kkyykk.....
......kyyk......
.......kk.......
................
""",
    "redstone_harness": """
................
.....kkkkkk.....
....krrRRrrk....
...klkkkkkklk...
...kRk....kRk...
...kbk....kbk...
..kiik....kiik..
..kRk......kRk..
..kbk......kbk..
..kbRk....kRbk..
...kbbkkkkbbk...
....kdrRRrdk....
.....kRwwRk.....
......kRRk......
.......kk.......
................
""",
    "pack_furnace": """
.........kkk....
.........kgk....
.........kgk....
..kkkkkkkkgkkk..
..kiiiiiiigiik..
..kigggggggggk..
..kgkkkkkkkkgk..
..kgkddddddkgk..
..kgkdoyyodkgk..
..kgkoyyyyokgk..
..kgkkkkkkkkgk..
..kigggggggggk..
..kgirririrgik..
..kgggggggggik..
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


CLOTH = {"canvas": (206, 186, 150), "red_canvas": (158, 74, 56), "blue_canvas": (82, 104, 134)}


def weave(color):
    """Coarse cloth: threads over and under, with a seam now and then."""
    def rule(x, y):
        thread = 1.03 if (x + y) % 2 else 0.95
        seam = 0.84 if y == 15 or x == 7 and y % 3 == 0 else 1
        return shade(color, thread * seam * (0.95 + 0.1 * grain("cloth", x // 2, y)))
    return rule


def crate(x, y):
    if x in (0, 15) or y in (0, 15):
        return shade(PALETTE["d"], 0.9 + 0.2 * grain("crate", x, y))
    if x in (1, 2, 13, 14) or y in (1, 2, 13, 14) or abs(x - y) <= 1:
        return shade(PALETTE["l"], 0.88 + 0.16 * grain("batten", x, y))
    return shade(PALETTE["b"], (0.72 if y % 4 == 2 else 0.86) + 0.12 * grain("slat", x // 4, y))


def bedroll_foot(x, y):
    """Seen from above, with the head end at the top."""
    if x in (0, 15) or y == 15:
        return shade(PALETTE["t"], 0.85)
    if y in (11, 12):
        return shade((214, 180, 128), 0.95 + 0.1 * grain("stripe", x, y))
    return shade((122, 62, 48), 0.88 + 0.18 * grain("blanket", x // 2, y))


def bedroll_head(x, y):
    if 3 <= x <= 12 and 2 <= y <= 6:
        return shade(PALETTE["s"], 0.92 + 0.1 * grain("pillow", x, y))
    if x in (0, 15) or y == 0:
        return shade(PALETTE["t"], 0.85)
    if y >= 10:
        return shade((214, 180, 128), 1) if y == 10 else shade((122, 62, 48), 0.88 + 0.18 * grain("blanket", x // 2, y + 16))
    return shade(PALETTE["c"], 0.9 + 0.12 * grain("mat", x, y // 2))


def pot_iron(x, y):
    """Cast iron, sooty toward the bottom, with a pale rim."""
    if y <= 4:
        return shade(PALETTE["i"], 0.62 + 0.1 * grain("rim", x, y))
    return shade(PALETTE["g"], 0.86 - 0.025 * y + 0.12 * grain("pot", x // 2, y))


def stew(x, y):
    """Brown broth with carrot, potato and something green."""
    bit = grain("bit", x // 2, y // 2)
    if bit > 0.9:
        return shade((214, 120, 44), 0.9 + 0.15 * grain("carrot", x, y))
    if bit > 0.78:
        return shade((206, 178, 110), 0.9 + 0.12 * grain("potato", x, y))
    if bit < 0.07:
        return shade((96, 122, 52), 0.95)
    return shade((128, 78, 42), 0.88 + 0.18 * grain("broth", x, y))


def fieldstone(x, y):
    edge = grain("cairn", x // 5, y // 4)
    dark = 0.7 if y % 4 == 3 or x % 5 == 4 else 1
    return shade((134, 134, 130), dark * (0.84 + 0.2 * edge + 0.1 * grain("lichen", x, y)))


def attachment_slot(x, y):
    """A buckle on a strap."""
    strap = 6 <= x <= 9 and 1 <= y <= 14
    buckle = 3 <= x <= 12 and 5 <= y <= 10 and (x in (3, 4, 11, 12) or y in (5, 10))
    return (85, 85, 85, 255) if buckle else (112, 112, 112, 255) if strap else PALETTE["."]


BLOCK_ART = {"road": stone, "paver_side": paver_side, "paver_front": paver_front, "paver_top": paver_top,
             "rope_ladder": rope_ladder, "bridge_deck": planks, "zipline_anchor": post, "crate": crate,
             "bedroll_foot": bedroll_foot, "bedroll_head": bedroll_head, "cairn": fieldstone,
             "stew_pot": pot_iron, "stew": stew,
             **{name: weave(color) for name, color in CLOTH.items()}}


def stairs_state(model):
    """The same turns as vanilla's stairs."""
    variants = {}
    for facing, turn in {"east": 0, "south": 90, "west": 180, "north": 270}.items():
        for half in ("bottom", "top"):
            for shape in ("straight", "inner_left", "inner_right", "outer_left", "outer_right"):
                y = turn
                if half == "bottom" and shape.endswith("_left"):
                    y -= 90
                elif half == "top" and shape.endswith("_right"):
                    y += 90
                kind = shape.split("_")[0]
                entry = {"model": model + ("" if kind == "straight" else "_" + kind)}
                if half == "top":
                    entry["x"] = 180
                if y % 360:
                    entry["y"] = y % 360
                if len(entry) > 1:
                    entry["uvlock"] = True
                variants[f"facing={facing},half={half},shape={shape}"] = entry
    return {"variants": variants}


def drops(item, **extra):
    return {"type": "minecraft:block", "pools": [{"entries": [{"type": "minecraft:item", **extra, "name": item}], "rolls": 1}]}


def shaped(pattern, key, result, count=1):
    return {"type": "minecraft:crafting_shaped", "category": "building", "key": key, "pattern": pattern,
            "result": {"id": result, "count": count}}


def unlocks(recipe, ingredient):
    """Shows a recipe in the recipe book once a player holds the ingredient."""
    return {"parent": "minecraft:recipes/root",
            "criteria": {
                "has_ingredient": {"conditions": {"items": [{"items": ingredient}]}, "trigger": "minecraft:inventory_changed"},
                "has_the_recipe": {"conditions": {"recipes": recipe}, "trigger": "minecraft:recipe_unlocked"}},
            "requirements": [["has_the_recipe", "has_ingredient"]],
            "rewards": {"recipes": [recipe]}}


def camp_gear(add_json, add_data):
    """Canvas in its colours and shapes, the bedroll, the crate and the cairn."""
    def tex(name):
        return f"longhaul:block/{name}"

    for cloth in CLOTH:
        sides = {side: tex(cloth) for side in ("bottom", "top", "side")}
        add_json(f"models/block/{cloth}.json", {"parent": "minecraft:block/cube_all", "textures": {"all": tex(cloth)}})
        add_json(f"blockstates/{cloth}.json", {"variants": {"": {"model": tex(cloth)}}})
        for model, parent in (("_stairs", "stairs"), ("_stairs_inner", "inner_stairs"), ("_stairs_outer", "outer_stairs"),
                              ("_slab", "slab"), ("_slab_top", "slab_top")):
            add_json(f"models/block/{cloth}{model}.json", {"parent": f"minecraft:block/{parent}", "textures": sides})
        add_json(f"blockstates/{cloth}_stairs.json", stairs_state(tex(cloth + "_stairs")))
        add_json(f"blockstates/{cloth}_slab.json", {"variants": {
            "type=bottom": {"model": tex(cloth + "_slab")}, "type=top": {"model": tex(cloth + "_slab_top")}, "type=double": {"model": tex(cloth)}}})
        for part in ("", "_stairs", "_slab"):
            add_json(f"items/{cloth}{part}.json", {"model": {"type": "minecraft:model", "model": tex(cloth + part)}})
        this = f"longhaul:{cloth}"
        add_data(f"loot_table/blocks/{cloth}.json", drops(this))
        add_data(f"loot_table/blocks/{cloth}_stairs.json", drops(this + "_stairs"))
        add_data(f"loot_table/blocks/{cloth}_slab.json", drops(this + "_slab", modifier=[
            {"type": "minecraft:set_count", "condition": {"type": "minecraft:match_block", "blocks": this + "_slab", "state": {"type": "double"}}, "count": 2}]))
        add_data(f"recipe/{cloth}_stairs.json", shaped(["#  ", "## ", "###"], {"#": this}, this + "_stairs", 4))
        add_data(f"recipe/{cloth}_slab.json", shaped(["###"], {"#": this}, this + "_slab", 6))
        for part in ("_stairs", "_slab"):
            add_data(f"advancement/recipes/{cloth}{part}.json", unlocks(this + part, this))
        if cloth != "canvas":
            add_data(f"recipe/{cloth}.json", shaped(["###", "#D#", "###"], {"#": "longhaul:canvas", "D": f"minecraft:{cloth.split('_')[0]}_dye"}, this, 8))
            add_data(f"advancement/recipes/{cloth}.json", unlocks(this, "longhaul:canvas"))
    add_data("recipe/canvas.json", shaped(["WS", "SW"], {"W": "#minecraft:wool", "S": "minecraft:string"}, "longhaul:canvas", 4))
    add_data("advancement/recipes/canvas.json", unlocks("longhaul:canvas", "#minecraft:wool"))

    add_json("models/block/crate.json", {"parent": "minecraft:block/cube_all", "textures": {"all": tex("crate")}})
    add_json("blockstates/crate.json", {"variants": {"": {"model": tex("crate")}}})
    add_json("items/crate.json", {"model": {"type": "minecraft:model", "model": tex("crate")}})
    add_data("loot_table/blocks/crate.json", drops("longhaul:crate"))
    add_data("recipe/crate.json", shaped(["SPS", "P P", "SPS"], {"P": "#minecraft:planks", "S": "minecraft:stick"}, "longhaul:crate", 2))
    add_data("advancement/recipes/crate.json", unlocks("longhaul:crate", "#minecraft:planks"))

    add_json("models/block/cairn.json", {"parent": "minecraft:block/block", "textures": {
        "stone": tex("cairn"), "particle": tex("cairn")}, "elements": [
        box([2, 0, 3], [14, 3, 13], "#stone"), box([3, 3, 2], [13, 5, 12], "#stone"), box([4, 5, 4], [12, 8, 12], "#stone"),
        box([5, 8, 4], [11, 10, 11], "#stone"), box([6, 10, 5], [11, 12, 10], "#stone"), box([6, 12, 6], [9, 14, 9], "#stone")]})
    add_json("blockstates/cairn.json", {"variants": {"": {"model": tex("cairn")}}})
    add_json("items/cairn.json", {"model": {"type": "minecraft:model", "model": tex("cairn")}})
    add_data("loot_table/blocks/cairn.json", drops("longhaul:cairn"))
    add_data("recipe/cairn.json", shaped([" C ", "CCC"], {"C": "#minecraft:stone_crafting_materials"}, "longhaul:cairn"))
    add_data("advancement/recipes/cairn.json", unlocks("longhaul:cairn", "#minecraft:stone_crafting_materials"))

    # A round-bellied pot on short legs, with a ladle in it.
    wood = tex("crate")
    add_json("models/block/stew_pot.json", {"parent": "minecraft:block/block", "textures": {
        "pot": tex("stew_pot"), "stew": tex("stew"), "wood": wood, "particle": tex("stew_pot")}, "elements": [
        *(box([x, 0, z], [x + 2, 2, z + 2], "#pot") for x in (3, 11) for z in (3, 11)),
        box([3, 2, 3], [13, 4, 13], "#pot"),
        box([2, 4, 2], [14, 11, 4], "#pot"), box([2, 4, 12], [14, 11, 14], "#pot"),
        box([2, 4, 4], [4, 11, 12], "#pot"), box([12, 4, 4], [14, 11, 12], "#pot"),
        box([4, 4, 4], [12, 9, 12], "#stew"),
        box([9, 9, 6], [10, 16, 7], "#wood")]})
    add_json("blockstates/stew_pot.json", {"variants": {"": {"model": tex("stew_pot")}}})

    for part in ("foot", "head"):
        elements = [box([0, 0, 0], [16, 2, 16], "#all")]
        if part == "head":
            elements.append(box([3, 2, 2], [13, 4, 7], "#all"))
            elements[1]["faces"] = {n: {"texture": "#all", "uv": [4, 3, 12, 6]} for n in elements[1]["faces"]}
        else:
            elements.append(box([1, 2, 0], [15, 3, 13], "#all"))
        add_json(f"models/block/bedroll_{part}.json", {"parent": "minecraft:block/block", "textures": {
            "all": tex(f"bedroll_{part}"), "particle": tex(f"bedroll_{part}")}, "elements": elements})
    add_json("blockstates/bedroll.json", {"variants": {
        f"facing={f},part={part}": {"model": tex(f"bedroll_{part}"), **({"y": y} if y else {})}
        for f, y in {"north": 0, "east": 90, "south": 180, "west": 270}.items() for part in ("foot", "head")}})
    add_data("loot_table/blocks/bedroll.json", drops("longhaul:bedroll", condition={
        "type": "minecraft:match_block", "blocks": "longhaul:bedroll", "state": {"part": "head"}}))
    add_data("recipe/bedroll.json", shaped(["CCC", "SWS"], {"C": "longhaul:canvas", "S": "minecraft:string", "W": "#minecraft:wool"}, "longhaul:bedroll"))
    add_data("advancement/recipes/bedroll.json", unlocks("longhaul:bedroll", "longhaul:canvas"))


def camp_kit(add_json, add_data):
    """A pitched camp kit wears the looks of the blocks it stands in for. Its pieces have no items and no drops."""
    add_json("blockstates/kit_canvas_stairs.json", stairs_state("longhaul:block/canvas_stairs"))
    add_json("blockstates/kit_canvas_slab.json", {"variants": {
        "type=bottom": {"model": "longhaul:block/canvas_slab"}, "type=top": {"model": "longhaul:block/canvas_slab_top"},
        "type=double": {"model": "longhaul:block/canvas"}}})
    turns = {"south": 0, "west": 90, "north": 180, "east": 270}
    add_json("blockstates/kit_bedroll.json", {"variants": {
        f"facing={f},part={part}": {"model": f"longhaul:block/bedroll_{part}", **({"y": (y + 180) % 360} if (y + 180) % 360 else {})}
        for f, y in turns.items() for part in ("foot", "head")}})
    add_json("blockstates/kit_crafting_table.json", {"variants": {"": {"model": "minecraft:block/crafting_table"}}})
    add_json("blockstates/kit_campfire.json", {"variants": {
        f"facing={f},lit={lit}": {"model": "minecraft:block/campfire" + ("" if lit == "true" else "_off"), **({"y": y} if y else {})}
        for f, y in turns.items() for lit in ("false", "true")}})
    add_data("recipe/camp_kit.json", {**shaped(["CCC", "CCC", "BFT"], {
        "C": "longhaul:canvas", "B": "longhaul:bedroll", "F": "minecraft:campfire", "T": "minecraft:crafting_table"}, "longhaul:camp_kit"),
        "category": "equipment"})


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

    def add_data(name, value):
        files[DATA / name] = (json.dumps(value, indent=2) + "\n").encode()

    for item in ART:
        files[ASSETS / f"textures/item/{item}.png"] = png(parse(item))
        add_json(f"models/item/{item}.json",
                 {"parent": "minecraft:item/generated", "textures": {"layer0": f"longhaul:item/{item}"}})
        add_json(f"items/{item}.json",
                 {"model": {"type": "minecraft:model", "model": f"longhaul:item/{item}"}})

    # Faint, behind an empty attachment slot.
    files[ASSETS / "textures/gui/sprites/container/slot/attachment.png"] = png(paint(attachment_slot))

    for block, rule in BLOCK_ART.items():
        files[ASSETS / f"textures/block/{block}.png"] = png(paint(rule))
    blocks(add_json)
    camp_gear(add_json, add_data)
    camp_kit(add_json, add_data)
    return files


def leftovers(files):
    """Files in the folders that are all ours, but that nothing here makes: after a new name, for one. They would go into the jar."""
    return sorted(path for folder in ("blockstates", "items", "models", "textures") for path in (ASSETS / folder).rglob("*")
                  if path.suffix in (".json", ".png") and path not in files)


def main():
    files = build()
    extra = leftovers(files)
    for path in extra:
        print(f"Not made by this script: {path.relative_to(RESOURCES)}")
    if "--check" in sys.argv[1:]:
        stale = [p for p, data in files.items() if not p.exists() or content(p, p.read_bytes()) != content(p, data)]
        for path in stale:
            print(f"Out of date: {path.relative_to(RESOURCES)}")
        todo = ["Run: python tools/gen_assets.py"] if stale else []
        if extra:
            todo.append("Delete the files that this script doesn't make, or add them to it")
        if todo:
            sys.exit("\n".join(todo))
        print(f"{len(files)} generated files are up to date")
        return
    for path, data in files.items():
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(data)
    print(f"Wrote {len(files)} files")


if __name__ == "__main__":
    main()
