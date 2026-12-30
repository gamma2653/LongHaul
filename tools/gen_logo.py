"""Draws the logo: a porter on a steep hill whose load is going over, and a camp whose smoke spells the name. Needs Pillow.

    python tools/gen_logo.py

Writes the mod's icon, docs/images/logo.png for mod sites, and the README's banner at dusk and at night. Edit the drawing below,
not the PNGs. Always the same pixels, but CI doesn't compare them, as it has no Pillow.
"""
import math
import random
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
ICON = ROOT / "src/main/resources/assets/longhaul/icon.png"
IMAGES = ROOT / "docs/images"

# Mostly the colours of gen_assets.py.
OUTLINE, DARK_WOOD, WOOD, LIGHT_WOOD = (43, 29, 18), (84, 55, 32), (122, 82, 48), (163, 116, 70)
CANVAS, LIGHT_CANVAS, STRING, WOOL_SHADE = (190, 150, 98), (214, 180, 128), (226, 220, 204), (196, 190, 176)
DARK_IRON, IRON, FLAME, GLOW = (92, 96, 104), (156, 162, 170), (250, 206, 92), (255, 246, 214)
DARK_GREEN, GREEN, RED, SKIN = (62, 92, 74), (98, 134, 104), (176, 58, 40), (214, 160, 120)
HAY, DARK_HAY = (208, 164, 52), (170, 124, 36)
FAR_LEG, NEAR_LEG, HILLS = (58, 66, 92), (72, 82, 112), (96, 92, 92)
TENT, LIGHT_TENT, DARK_TENT, TENT_INSIDE = (92, 112, 140), (120, 142, 170), (66, 82, 108), (58, 44, 40)
ROBE, SLEEVE, CAP, NOSE, EYE = (112, 72, 54), (140, 92, 68), (120, 60, 40), (190, 134, 98), (60, 120, 70)
EMBER, FIRELIGHT = (226, 126, 40), (250, 170, 80)
# From which height, and what colour.
DUSK = {0: (38, 56, 78), 12: (56, 78, 98), 22: (92, 104, 112), 30: (150, 122, 108), 37: (206, 142, 92), 43: (238, 176, 100)}
NIGHT = [(9, 13, 28), (13, 20, 40), (19, 30, 54), (28, 42, 68), (40, 55, 82)]
MOON, MOON_SPOT, MOON_HALO = (226, 232, 238), (186, 196, 212), (200, 214, 230)

LETTERS = {
    "L": "X.... X.... X.... X.... X.... X.... XXXXX",
    "O": ".XXX. X...X X...X X...X X...X X...X .XXX.",
    "N": "X...X X...X X...X X...X X...X X...X X...X",  # its diagonal is drawn separately
    "G": ".XXX. X...X X.... X.XXX X...X X...X .XXX.",
    "H": "X...X X...X X...X XXXXX X...X X...X X...X",
    "A": ".XXX. X...X X...X XXXXX X...X X...X X...X",
    "U": "X...X X...X X...X X...X X...X X...X .XXX.",
    " ": "..... ..... ..... ..... ..... ..... .....",
}
CELL = 3  # pixels to a cell of a letter
ADVANCE = 6 * CELL + 2

# From faint to thick, then the edge around it: a colour, and how much of it covers what's behind.
SMOKE = [((150, 178, 198), 0.45), ((164, 190, 208), 0.75), ((190, 210, 222), 1), ((234, 242, 246), 1), ((26, 36, 54), 0.55)]

PORTER = 37  # where they stand, in every picture
CREST = 33  # height of the hilltop
FIRE, LANTERN_POST = 150, 124


class Canvas:
    """A picture. Everything drawn with rect() is down lower, and counts as standing in front of the sky."""

    def __init__(self, width, height, down=0):
        self.image = Image.new("RGB", (width, height))
        self.width, self.height, self.down = width, height, down
        self.pixels = self.image.load()
        self.solid = set()

    def rect(self, x, y, w, h, colour, solid=True):
        for i in range(max(x, 0), min(x + w, self.width)):
            for j in range(max(y + self.down, 0), min(y + self.down + h, self.height)):
                self.pixels[i, j] = colour
                if solid:
                    self.solid.add((i, j))

    def box(self, x, y, w, h, colour):
        self.rect(x, y, w, h, OUTLINE)
        self.rect(x + 1, y + 1, w - 2, h - 2, colour)

    def blend(self, x, y, colour, share):
        y += self.down
        if 0 <= x < self.width and 0 <= y < self.height:
            self.pixels[x, y] = tuple(round(a * (1 - share) + b * share) for a, b in zip(self.pixels[x, y], colour))

    def save(self, path, scale):
        path.parent.mkdir(parents=True, exist_ok=True)
        size = (self.width * scale, self.height * scale)
        self.image.resize(size, Image.Resampling.NEAREST).save(path, optimize=True)
        print(f"{path.relative_to(ROOT).as_posix()} {size[0]}x{size[1]}")


def ground(x):
    """Height of the hill, with the porter at 0: steep, and level once it's over the top."""
    return 51 - x // 2 if x < 36 else CREST


def land(c):
    c.rect(0, -c.down, c.width, c.height, DUSK[0], solid=False)
    for y, colour in DUSK.items():
        c.rect(0, y, c.width, c.height, colour, solid=False)
    for i in range(-8, 9):
        for j in range(-8, 9):
            if i * i + j * j <= 68:
                c.rect(PORTER + 17 + i, 32 + j, 1, 1, FLAME, solid=False)
    for x in range(c.width):
        far = (44, 43, 42, 41, 40, 40, 41, 42, 43, 44, 45, 46, 46, 45, 44, 43)[(x - PORTER) % 64 // 4]
        c.rect(x, far, 1, c.height, HILLS)
    for x in range(c.width):
        top = ground(x - PORTER)
        c.rect(x, top, 1, c.height, DARK_WOOD)
        c.rect(x, top, 1, 3, DARK_GREEN)
        c.rect(x, top, 1, 1, GREEN)
        if x * 7 % 11 < 2:
            c.rect(x, top + 5 + x * 5 % 4, 1, 1, WOOD)


def porter(c):
    at = PORTER
    for k in range(20):  # the stick
        c.rect(at + 12 - k // 9, ground(12) - 1 - k, 1, 1, LIGHT_WOOD if k else OUTLINE)
    feet = ground(0)
    for k in range(10):
        c.rect(at - 3 - k * 4 // 10, feet - 9 + k, 4, 1, OUTLINE)
        c.rect(at - 2 - k * 4 // 10, feet - 9 + k, 2, 1, FAR_LEG)
    for k in range(7):
        c.rect(at + 1 + k * 5 // 7, feet - 10 + k, 4, 1, OUTLINE)
        c.rect(at + 2 + k * 5 // 7, feet - 10 + k, 2, 1, NEAR_LEG)
    c.rect(at - 7, feet + 1, 4, 1, OUTLINE)
    c.rect(at - 8, feet + 2, 5, 2, OUTLINE)
    c.rect(at + 5, feet - 4, 5, 2, OUTLINE)

    neck = feet - 21
    c.box(at - 3, neck, 8, 13, GREEN)
    c.rect(at - 2, neck + 9, 6, 1, DARK_WOOD)  # belt
    c.rect(at - 2, neck + 1, 2, 8, LIGHT_WOOD)  # shoulder strap
    for k in range(7):  # arm
        c.rect(at + 3 + k, neck + 4 + k // 3, 2, 3, OUTLINE)
    for k in range(6):
        c.rect(at + 3 + k, neck + 5 + k // 3, 1, 1, DARK_GREEN)
    c.rect(at + 9, neck + 6, 2, 2, SKIN)

    c.box(at - 2, neck - 8, 9, 9, SKIN)
    c.rect(at - 1, neck - 7, 3, 6, DARK_WOOD)  # hair
    c.rect(at + 4, neck - 4, 1, 2, OUTLINE)  # eye
    c.rect(at + 5, neck - 2, 1, 1, OUTLINE)  # mouth
    c.rect(at - 3, neck - 9, 11, 2, OUTLINE)  # hat
    c.rect(at - 2, neck - 11, 8, 2, OUTLINE)
    c.rect(at - 1, neck - 10, 6, 2, WOOD)
    c.rect(at - 2, neck - 1, 9, 2, RED)  # scarf
    c.rect(at - 4, neck, 3, 2, RED)

    c.rect(at - 5, neck - 3, 2, 17, OUTLINE)  # frame
    c.rect(at - 5, neck - 2, 1, 15, LIGHT_WOOD)
    c.rect(at - 16, neck + 12, 13, 2, OUTLINE)
    c.rect(at - 15, neck + 12, 11, 1, WOOD)
    return neck + 12


# Cargo, as rectangles: x, y, width, height and colour.
BARREL = (11, 8), [(0, 0, 11, 8, WOOD), (0, 0, 11, 1, LIGHT_WOOD), (3, 0, 1, 8, DARK_WOOD), (7, 0, 1, 8, DARK_WOOD),
                   (0, 1, 11, 1, DARK_IRON), (0, 6, 11, 1, DARK_IRON)]
HAY_BALE = (10, 7), [(0, 0, 10, 7, HAY), (0, 0, 10, 1, FLAME), (2, 0, 1, 7, RED), (7, 0, 1, 7, RED), (5, 3, 1, 2, DARK_HAY)]
WOOL = (9, 6), [(0, 0, 9, 6, STRING), (0, 4, 9, 2, WOOL_SHADE)]
PARCEL = (9, 8), [(0, 0, 9, 8, CANVAS), (0, 0, 9, 1, LIGHT_CANVAS), (4, 0, 1, 8, STRING), (0, 4, 9, 1, STRING)]
LANTERN = (5, 8), [(1, 0, 3, 1, IRON), (0, 1, 5, 1, DARK_IRON), (0, 2, 5, 5, FLAME), (2, 3, 1, 3, GLOW), (0, 7, 5, 1, DARK_IRON)]


def cargo(c, x, y, piece, turn):
    """Draws a piece around a point, turned by some degrees, and outlines it afterwards so that the line stays one pixel wide."""
    (w, h), parts = piece
    flat = Image.new("RGBA", (40, 40))
    for px, py, pw, ph, colour in parts:
        flat.paste((*colour, 255), (20 - w // 2 + px, 20 - h // 2 + py, 20 - w // 2 + px + pw, 20 - h // 2 + py + ph))
    nearest = Image.Resampling.NEAREST
    turned = flat.resize((320, 320), nearest).rotate(turn, nearest).resize((40, 40), nearest).load()
    solid = [(i, j) for i in range(40) for j in range(40) if turned[i, j][3]]
    for i, j in solid:
        c.rect(x + i - 21, y + j - 21, 3, 3, OUTLINE)
    for i, j in solid:
        c.rect(x + i - 20, y + j - 20, 1, 1, turned[i, j][:3])


def climb(c):
    """The hill, and the porter with their load. Each piece has turned further than the one below it, and two are in the air."""
    land(c)
    shelf = porter(c)
    cargo(c, PORTER - 10, shelf - 5, BARREL, 6)
    cargo(c, PORTER - 13, shelf - 14, HAY_BALE, 15)
    cargo(c, PORTER - 19, shelf - 22, WOOL, 30)
    cargo(c, PORTER - 29, shelf - 26, PARCEL, 20)
    cargo(c, PORTER - 31, shelf - 10, LANTERN, -14)
    for x, y in ((-22, -30), (-23, -31), (-24, -32), (-33, -18), (-33, -17), (-29, -19), (-29, -18), (-29, -17)):
        c.rect(PORTER + x, shelf + y, 1, 1, STRING)


def camp(c):
    """On the hilltop, with what the mod's camps have. The fire is drawn by itself, over the light."""
    g = CREST
    for k in range(5):  # a canvas tent, in steps
        c.rect(174 + 3 * k, g - 5 - 3 * k, 34 - 6 * k, 5, OUTLINE)
    for k in range(5):
        x, y, w = 175 + 3 * k, g - 4 - 3 * k, 32 - 6 * k
        c.rect(x, y, w, 4, TENT)
        c.rect(x, y, w, 1, LIGHT_TENT)
        c.rect(x + w - 3, y + 1, 3, 3, DARK_TENT)
    c.rect(186, g - 8, 10, 8, OUTLINE)
    c.rect(188, g - 10, 6, 2, OUTLINE)
    c.rect(188, g - 9, 6, 2, TENT_INSIDE)
    c.rect(187, g - 7, 8, 7, TENT_INSIDE)
    c.rect(187, g - 2, 8, 2, RED)  # bedroll
    c.rect(187, g - 2, 2, 2, STRING)

    k = 163  # the keeper
    c.box(k, g - 12, 7, 11, ROBE)
    c.rect(k + 1, g - 8, 4, 6, STRING)
    c.rect(k, g - 9, 6, 2, OUTLINE)
    c.rect(k + 1, g - 9, 4, 1, SLEEVE)
    c.box(k, g - 19, 7, 8, SKIN)
    c.rect(k, g - 20, 7, 3, OUTLINE)
    c.rect(k + 1, g - 19, 5, 1, CAP)
    c.rect(k - 1, g - 15, 2, 3, OUTLINE)
    c.rect(k - 1, g - 15, 1, 2, NOSE)
    c.rect(k + 2, g - 15, 1, 1, EYE)
    c.rect(k + 1, g - 1, 2, 1, OUTLINE)
    c.rect(k + 4, g - 1, 2, 1, OUTLINE)

    c.rect(131, g - 9, 6, 9, OUTLINE)  # a seat, made of stairs
    c.rect(131, g - 5, 11, 5, OUTLINE)
    c.rect(132, g - 8, 4, 8, WOOD)
    c.rect(132, g - 4, 9, 4, WOOD)
    c.rect(132, g - 8, 4, 1, LIGHT_WOOD)
    c.rect(136, g - 4, 5, 1, LIGHT_WOOD)

    c.box(210, g - 9, 10, 9, LIGHT_WOOD)  # crate
    c.rect(211, g - 5, 8, 1, DARK_WOOD)
    c.rect(214, g - 8, 1, 7, DARK_WOOD)

    c.rect(119, g - 15, 2, 15, OUTLINE)  # lantern post
    c.rect(119, g - 14, 1, 14, LIGHT_WOOD)
    c.rect(119, g - 16, 7, 2, OUTLINE)
    c.rect(120, g - 16, 5, 1, LIGHT_WOOD)
    c.box(122, g - 14, 5, 6, FLAME)
    c.rect(124, g - 13, 1, 3, GLOW)


def fire(c):
    g = CREST
    c.rect(FIRE - 6, g - 3, 13, 3, OUTLINE)
    c.rect(FIRE - 5, g - 2, 11, 1, LIGHT_WOOD)
    c.rect(FIRE - 5, g - 1, 3, 1, WOOD)
    c.rect(FIRE + 3, g - 1, 3, 1, WOOD)
    c.rect(FIRE - 1, g - 1, 3, 1, EMBER)
    for x, h in enumerate((2, 4, 6, 5, 8, 7, 4, 5, 2), -4):
        c.rect(FIRE + x, g - 3 - h, 1, h, EMBER)
    for x, h in enumerate((1, 3, 3, 5, 4, 2, 2), -3):
        c.rect(FIRE + x, g - 3 - h, 1, h, FLAME)
    c.rect(FIRE - 1, g - 5, 3, 2, GLOW)


def firelight(c):
    """At dusk: rings of light around the fire."""
    for x in range(c.width):
        for y in range(-c.down, CREST + 4):
            far = math.hypot((x - FIRE) * 0.8, y - (CREST - 3))
            c.blend(x, y, FIRELIGHT, 0.34 if far < 9 else 0.22 if far < 17 else 0.11 if far < 27 else 0)


def lantern_light(c):
    for x in range(LANTERN_POST - 12, LANTERN_POST + 12):
        for y in range(CREST - 20, CREST):
            if 3.6 < math.hypot(x - LANTERN_POST, y - (CREST - 11)) < 7:
                c.blend(x, y, FLAME, 0.16)


def nightfall(c, lights, bands, moon, clear=lambda x, y: False):
    """Turns dusk into night: a sky of its own, and everything else as bright as the nearest light makes it.

    :param lights: x, y, reach and strength
    :param bands: heights in the picture where the sky changes colour
    :param clear: where no stars belong
    """

    def light(x, y):
        if y > ground(x - PORTER) + 3:
            return 0  # not through the ground
        most = max(strength * max(0, 1 - math.hypot((x - lx) * 0.85, y - ly) / reach) for lx, ly, reach, strength in lights)
        return round(min(1, most * 1.7) * 5) / 5

    chance = random.Random(4)
    stars = {(chance.randrange(224), chance.randrange(52)): chance.random() for _ in range(110)}
    spots = {(i, j) for a, b, w, h in ((-3, -3, 3, 2), (2, -1, 2, 2), (-1, 2, 2, 1), (3, -4, 1, 1))
             for i in range(a, a + w) for j in range(b, b + h)}
    for x in range(c.width):
        for top in range(c.height):
            y = top - c.down
            lit = light(x, y)
            if (x, top) in c.solid:
                c.pixels[x, top] = tuple(min(255, round(v * (dark * (1 - lit) + warm * lit)))
                                         for v, dark, warm in zip(c.pixels[x, top], (0.46, 0.53, 0.74), (1.04, 0.98, 0.86)))
                continue
            colour = [v for band, v in zip(bands, NIGHT) if top >= band][-1]
            i, j = x - moon[0], y - moon[1]
            star = 0 if clear(x, top) or math.hypot(i, j) <= 10 else stars.get((x, top), 0)
            if star:
                colour = (214, 224, 240) if star > 0.8 else (120, 136, 168) if star > 0.4 else (62, 78, 110)
            if i * i + j * j <= 54:
                colour = MOON_SPOT if (i, j) in spots else MOON
            elif i * i + j * j <= 110:
                colour = tuple(round(a * 0.82 + b * 0.18) for a, b in zip(colour, MOON_HALO))
            c.pixels[x, top] = colour
            c.blend(x, y, (214, 120, 52), 0.34 * lit)
    for x in range(c.width):  # moonlight along the hill
        y = ground(x - PORTER)
        if y + c.down < c.height and light(x, y) < 0.3 and c.pixels[x, y + c.down][1] > c.pixels[x, y + c.down][0]:
            c.blend(x, y, (120, 156, 170), 0.45)


def lettering(text, left, top):
    """The pixels of a word."""
    out = set()
    for n, letter in enumerate(text):
        x0 = left + n * ADVANCE
        rows = LETTERS[letter].split()

        def fill(i, j, wanted=lambda a, b: True):
            out.update((x0 + i * CELL + a, top + j * CELL + b) for a in range(CELL) for b in range(CELL) if wanted(a, b))

        for j, row in enumerate(rows):
            for i, cell in enumerate(row):
                if cell == "X":
                    fill(i, j)
        for i, beside in ((0, 1), (4, 3)):  # round corners, so that the strokes join up
            for j, above in ((0, 1), (6, 5)):
                if rows[j][i] != "X" and rows[j][beside] == "X" and rows[above][i] == "X":
                    fill(i, j, lambda a, b: (a if i else CELL - 1 - a) + (b if j else CELL - 1 - b) < CELL)
        if letter == "N":
            out.update((x0 + 1 + round(y * 9 / 20) + a, top + y) for y in range(7 * CELL) for a in range(4))
    return out


def drift(text, left, top):
    """The smoke on its way: up from the fire in one column, along under the name, and up into each letter. Yields x, y, thickness."""

    def stream(x):
        return top + 28 + round(1.6 * math.sin(x * 0.13) + 0.8 * math.sin(x * 0.31 + 1))

    def puffs(x, y, w, h, v):
        return ((x + i, y + j, v) for i in range(w) for j in range(h))

    start, end = CREST - 10, stream(FIRE)
    for y in range(end, start):
        up = (start - y) / (start - end)
        w = 2 + round(3 * up)
        yield from puffs(FIRE + round(2.2 * math.sin((y + 32) * 0.5) * up) - w // 2, y, w, 1, 2 if up > 0.25 else 1)
    first, last = left + 7, left + (len(text) - 1) * ADVANCE + 7
    for x in range(first, last + 1):
        far = abs(x - FIRE) / (FIRE - first)
        h = 4 if far < 0.1 else 3 if far < 0.3 else 2 if far < 0.65 else 1
        yield from puffs(x, stream(x) - h // 2, 1, h, 2 if far < 0.35 or far < 0.5 and x % 2 else 1)
    for n, letter in enumerate(text):
        for foot in {"H": (1, 13), "A": (1, 13), "N": (1,), " ": ()}.get(letter, (7,)):
            x = left + n * ADVANCE + foot
            side = 4 if x < FIRE else -4
            y0, y1 = top + 20, stream(x + side)
            for y in range(y0, y1 + 1):
                t = (y - y0) / (y1 - y0)
                yield from puffs(x + round(side * t * t), y, 2 if abs(x - FIRE) < 70 or t < 0.4 else 1, 1, 2)


def smoke(c, text, left, top):
    """Writes the name in smoke: letters that waver and thin out towards the top, with wisps rising off them."""
    chance = random.Random(8)
    thickness = {}

    def puff(x, y, v):
        thickness[x, y] = max(v, thickness.get((x, y), 0))

    def sway(y):
        return round(1.2 * math.sin((y + c.down) * 0.45))  # a whole row together, or the letters come apart

    letters = lettering(text, left, top)
    for x, y in letters:
        down = (y - top) / (7 * CELL)
        thick = down > 0.42 or down > 0.24 and (x + y + c.down) % 2
        puff(x + sway(y), y, (3 if thick else 2) - ((x - 1, y) not in letters and (y + c.down) % 4 == 0))
    for x, y in sorted(letters):
        if (x, y - 1) in letters or y >= top + 2 * CELL or (x - left) % ADVANCE not in (1, 7, 13):
            continue
        length, lean, phase = chance.randint(6, 10), chance.choice((-1, 1)), chance.random() * 6
        for k in range(1, length + 1):
            if k > length * 0.75 and k % 2:
                continue  # breaking up
            wx = x + sway(y) + round(1.6 * math.sin(k * 0.62 + phase) - 1.6 * math.sin(phase) + lean * k * 0.18)
            v = 2 if k <= length * 0.35 else 1 if k <= length * 0.7 else 0
            puff(wx, y - k, v)
            if k <= length * 0.5:
                puff(wx + 1, y - k, max(0, v - 1))

    for x, y, v in drift(text, left, top):
        puff(x, y, v)

    edge = {(x + i, y + j) for (x, y), v in thickness.items() if v >= 2 for i in (-1, 0, 1) for j in (-1, 0, 1)}
    for x, y in edge - thickness.keys():
        c.blend(x, y, *SMOKE[4])
    for (x, y), v in thickness.items():
        c.blend(x, y, *SMOKE[v])


def logo():
    c = Canvas(64, 64)
    climb(c)
    nightfall(c, [(PORTER - 29, CREST - 3, 42, 0.95)], (0, 9, 20, 30, 38), (PORTER + 17, 25))
    return c


def banner(night):
    c = Canvas(224, 93, 32)
    left, top = 40, 11
    climb(c)
    if not night:
        firelight(c)
    camp(c)
    if night:
        lights = [(FIRE, CREST - 5, 48, 1), (LANTERN_POST, CREST - 11, 17, 0.9), (PORTER - 29, CREST - 3, 42, 0.95)]
        nightfall(c, lights, (0, 20, 36, 46, 54), (PORTER + 23, CREST - 12), lambda x, y: left - 4 < x < left + 180 and 2 < y < 43)
    else:
        lantern_light(c)
    fire(c)
    smoke(c, "LONG HAUL", left, top - c.down)
    return c


def main():
    square = logo()
    square.save(ICON, 2)
    square.save(IMAGES / "logo.png", 8)
    banner(night=False).save(IMAGES / "banner.png", 8)
    banner(night=True).save(IMAGES / "banner-dark.png", 8)


if __name__ == "__main__":
    main()
