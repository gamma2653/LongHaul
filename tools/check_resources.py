"""Finds resource mistakes that the game only shows as missing text, missing textures or a log line.

    python tools/check_resources.py

Checks that every JSON file parses, every translation key in the code exists and is used, every frame, attachment, piece of tack and block has its
files and name, every land can make all its names and has goods to sell, every request has its text and pay, and every delivery on the road has its text, a possible load, and is harder than the one before.
Standard library only.
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RESOURCES = ROOT / "src/main/resources"
ASSETS = RESOURCES / "assets/longhaul"
DATA = RESOURCES / "data/longhaul"

# Keys the game builds itself, from registry names.
IMPLICIT = re.compile(r"^((item|block|village|road|cargo|order|advancement|request|subtitles|raider)\.longhaul\.|key\.category\.longhaul\.)")
# Any quoted string that looks like one of our keys. One ending in a dot is a prefix completed at run time.
KEY = re.compile(r'"((?:key|item|itemGroup|container|button|screen|tooltip|message|standing|rank|chapter)\.longhaul(?:\.[a-z_]*)*)"')


def main():
    problems = []

    for path in sorted((ROOT / "src").rglob("*.json")):
        try:
            json.loads(path.read_text(encoding="utf-8"))
        except ValueError as e:
            problems.append(f"{path.relative_to(ROOT)}: {e}")
    if problems:
        return problems

    lang = json.loads((ASSETS / "lang/en_us.json").read_text(encoding="utf-8"))
    used, prefixes = set(), set()
    for path in (ROOT / "src").rglob("*.java"):
        for key in KEY.findall(path.read_text(encoding="utf-8")):
            (prefixes if key.endswith(".") else used).add(key)
    problems += [f"No translation for {key}" for key in sorted(used - lang.keys())]
    problems += [f"No translation starts with {p}" for p in sorted(prefixes) if not any(k.startswith(p) for k in lang)]
    problems += [f"Unused translation {key}" for key in sorted(lang.keys() - used)
                 if not IMPLICIT.match(key) and not key.startswith(tuple(prefixes))]

    code = (ROOT / "src/main/java/net/longhaul/item/ModItems.java").read_text(encoding="utf-8")
    frames = re.findall(r'= frame\("(\w+)"\)', code)
    if not frames:
        problems.append("Found no frames in ModItems.java; has the registration code changed?")
    for frame in frames:
        for path in (DATA / f"frames/{frame}.json", DATA / f"recipe/{frame}.json",
                     DATA / f"advancement/recipes/{frame}.json", ASSETS / f"items/{frame}.json",
                     ASSETS / f"models/item/{frame}.json", ASSETS / f"textures/item/{frame}.png"):
            if not path.exists():
                problems.append(f"{frame} has no {path.relative_to(RESOURCES)}")
        if f"item.longhaul.{frame}" not in lang:
            problems.append(f"{frame} has no name in en_us.json")

    attachments = re.findall(r'= attachment\("(\w+)"\)', code)
    if not attachments:
        problems.append("Found no attachments in ModItems.java; has the registration code changed?")
    items = {json.loads(p.read_text(encoding="utf-8"))["item"] for p in (DATA / "attachments").glob("*.json")}
    problems += [f"{name} has no file in attachments" for name in attachments if f"longhaul:{name}" not in items]
    for item in sorted(i.split(":")[1] for i in items if i.startswith("longhaul:")):
        for path in (ASSETS / f"items/{item}.json", ASSETS / f"models/item/{item}.json", ASSETS / f"textures/item/{item}.png"):
            if not path.exists():
                problems.append(f"{item} has no {path.relative_to(RESOURCES)}")
        if f"item.longhaul.{item}" not in lang:
            problems.append(f"{item} has no name in en_us.json")

    tack = re.findall(r'= tack\("(\w+)"\)', code)
    if not tack:
        problems.append("Found no tack in ModItems.java; has the registration code changed?")
    for item in tack:
        for path in (DATA / f"tack/{item}.json", DATA / f"recipe/{item}.json", DATA / f"advancement/recipes/{item}.json",
                     ASSETS / f"items/{item}.json", ASSETS / f"textures/item/{item}.png"):
            if not path.exists():
                problems.append(f"{item} has no {path.relative_to(RESOURCES)}")
        if f"item.longhaul.{item}" not in lang:
            problems.append(f"{item} has no name in en_us.json")

    blocks = re.findall(r'= block\("(\w+)"', (ROOT / "src/main/java/net/longhaul/works/ModBlocks.java").read_text(encoding="utf-8"))
    if not blocks:
        problems.append("Found no blocks in ModBlocks.java; has the registration code changed?")
    for block in blocks:
        if not (ASSETS / f"blockstates/{block}.json").exists():
            problems.append(f"{block} has no block state file")
        if f"block.longhaul.{block}" not in lang:
            problems.append(f"{block} has no name in en_us.json")
    return problems + check_lands() + check_growing() + check_requests(lang) + check_road(lang) + check_translate(lang) + check_sounds(lang) + check_raiders(lang)


def check_translate(lang):
    """Text named in data files: advancements and orders."""
    problems = []
    for path in sorted(DATA.rglob("*.json")):
        for key in re.findall(r'"((?:advancement|cargo|order)\.longhaul\.[\w.]+)"', path.read_text(encoding="utf-8")):
            if key not in lang:
                problems.append(f"No translation for {key}, used in {path.relative_to(DATA)}")
    return problems


def check_sounds(lang):
    """Every sound in the code is in sounds.json, with its files and a subtitle."""
    sounds = json.loads((ASSETS / "sounds.json").read_text(encoding="utf-8"))
    names = re.findall(r'= register\("([\w.]+)"\)', (ROOT / "src/main/java/net/longhaul/pack/ModSounds.java").read_text(encoding="utf-8"))
    problems = [] if names else ["Found no sounds in ModSounds.java; has the registration code changed?"]
    problems += [f"{name} is only in one of ModSounds.java and sounds.json" for name in sorted(set(names) ^ sounds.keys())]
    for name, sound in sounds.items():
        problems += [f"{name} has no file {file}" for file in sound["sounds"] if not (ASSETS / f"sounds/{file.split(':')[1]}.ogg").exists()]
        if sound.get("subtitle") not in lang:
            problems.append(f"{name} has no subtitle in en_us.json")
    return problems


def check_raiders(lang):
    """Everything raiders can say, in as many versions as the code expects."""
    code = (ROOT / "src/main/java/net/longhaul/raider/Manner.java").read_text(encoding="utf-8")
    lines = {f"raider.longhaul.{name.lower()}.{i + 1}" for name, count in re.findall(r"\b([A-Z]+)\((\d+)\)", code) for i in range(int(count))}
    said = {key for key in lang if key.startswith("raider.longhaul.")}
    return ([] if lines else ["Found no lines in Manner.java; has the code changed?"]) + [f"{key} is only in one of Manner.java and en_us.json" for key in sorted(lines ^ said)]


def check_lands():
    """Name patterns must only use words that the land, or the default one, has."""
    lands = {p.stem: json.loads(p.read_text(encoding="utf-8")) for p in sorted((DATA / "lands").glob("*.json"))}
    base = lands.get("default")
    if not base:
        return ["There is no default land"]
    problems = [f"The default land has no {kind} names" for kind in ("region", "camp", "village", "person") if not base["patterns"].get(kind)]
    for name, land in lands.items():
        words = base["words"] | land.get("words", {})
        patterns = base["patterns"] | land.get("patterns", {})
        for text in [p for ps in patterns.values() for p in ps] + [w for ws in words.values() for w in ws]:
            problems += [f"{name}: no words for {{{word}}}" for word in re.findall(r"\{(\w+)}", text) if word != "person" and not words.get(word)]
        look = land.get("look", {})
        if look and look["cloth"] not in ("canvas", "red_canvas", "blue_canvas"):
            problems.append(f"{name}: there is no cloth called {look['cloth']}")
        problems += [f"{name}: there is no shelter called {s}" for s in look.get("shelters", []) if s not in ("tent", "lean_to", "hut")]
        # A keeper offers up to four of them.
        goods = land.get("goods") or base.get("goods", [])
        if len(goods) < 3:
            problems.append(f"{name}: needs at least three goods for its keepers to sell")
        if len({g["item"] for g in goods}) < len(goods):
            problems.append(f"{name}: sells the same item twice")
    return problems


def check_growing():
    seeds = [json.loads(p.read_text(encoding="utf-8"))["seed"] for p in sorted((DATA / "growing").glob("*.json"))]
    return [f"More than one file says how to grow {seed}" for seed in sorted(set(seeds)) if seeds.count(seed) > 1]


def check_requests(lang):
    problems = []
    lands = {p.stem for p in (DATA / "lands").glob("*.json")}
    attachments = {json.loads(p.read_text(encoding="utf-8"))["item"] for p in (DATA / "attachments").glob("*.json")}
    requests = {p.stem: json.loads(p.read_text(encoding="utf-8")) for p in sorted((DATA / "requests").glob("*.json"))}
    for name, request in requests.items():
        # An item has a name of its own, a tag doesn't.
        needed = ["ask", "thanks"] + (["want"] if request["want"].startswith("#") else []) + (["thanks_grown"] if request["pay"].get("camp") else [])
        problems += [f"No translation for request.longhaul.{name}.{part}" for part in needed if f"request.longhaul.{name}.{part}" not in lang]
        problems += [f"Request {name}: there is no land called {land}" for land in request.get("lands", []) if land not in lands]
        if request["pay"].get("attachment") not in attachments:
            problems.append(f"Request {name}: has to pay with an attachment, if only for when the camp can't grow any more")
    problems += [f"Unused translation {key}" for key in sorted(lang) if key.startswith("request.longhaul.") and key.split(".")[2] not in requests]
    problems += [f"Fewer than three requests to {kind} for" for kind in ("mine", "farm", "hunt")
                 if sum(r["kind"] == kind for r in requests.values()) < 3]
    return problems


def check_road(lang):
    problems = []
    tallest = max(json.loads(p.read_text(encoding="utf-8"))["stats"]["height"] for p in (DATA / "frames").glob("*.json"))
    stops = sorted(((json.loads(p.read_text(encoding="utf-8")), p.stem) for p in (DATA / "road").glob("*.json")), key=lambda s: s[0]["order"])
    if [s["order"] for s, _ in stops] != list(range(len(stops))):
        problems.append("The stops of the road should be numbered 0, 1, 2 and so on")
    hardest = 0
    for stop, name in stops:
        needed = ["name", "after"] + (["title", "reason", "lesson", "offer.1", "arrive.1"] if stop["order"] else [])
        problems += [f"No translation for road.longhaul.{name}.{part}" for part in needed if f"road.longhaul.{name}.{part}" not in lang]
        if stop.get("crossing", "cliff") not in ("cliff", "canyon", "drop"):
            problems.append(f"{name}: there is no crossing called {stop['crossing']}")
        for gift in stop.get("gifts", []):
            item = gift["item"].removeprefix("longhaul:")
            if item != gift["item"] and not (ASSETS / f"items/{item}.json").exists():
                problems.append(f"{name}: there is no {gift['item']} to give")
        if not stop["order"]:
            continue
        parcels = sum(c.get("count", 1) for c in stop["cargo"])
        weight = sum(c.get("count", 1) * c["weight"] for c in stop["cargo"])
        if not 0 < parcels <= tallest:
            problems.append(f"{name}: {parcels} parcels don't fit any frame")
        # Same sum as Cargo.loadFactor.
        difficulty = stop["effort"] * (1 + weight / 1000 + parcels * 0.03)
        if difficulty <= hardest:
            problems.append(f"{name}: no harder than the delivery before it ({difficulty:.0f} after {hardest:.0f})")
        hardest = difficulty
    return problems


if __name__ == "__main__":
    found = main()
    for problem in found:
        print(problem)
    if found:
        sys.exit(f"{len(found)} problem(s)")
    print("Resources look fine")
