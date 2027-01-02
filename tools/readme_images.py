"""Turns the pictures from `./gradlew runReadmeScreenshots` into the README's, in docs/images. Needs Pillow."""

import sys
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
SHOTS = ROOT / "build/run/readmeScreenshots/screenshots"
IMAGES = ROOT / "docs/images"
WIDTHS = {"bridge": 1600, "zipline": 1200, "ladder": 1200, "stumble": 1200, "camp": 1200, "offer": 854, "map": 854, "pack": 854}

if not any((SHOTS / f"{name}.png").exists() for name in WIDTHS):
    sys.exit(f"No pictures in {SHOTS}. Run ./gradlew runReadmeScreenshots first")

IMAGES.mkdir(parents=True, exist_ok=True)
for name, width in WIDTHS.items():
    shot = SHOTS / f"{name}.png"
    if not shot.exists():
        print(f"no {name}, keeping the old one")
        continue
    image = Image.open(shot).convert("RGB")
    image = image.resize((width, round(image.height * width / image.width)), Image.Resampling.LANCZOS)
    image.save(IMAGES / f"{name}.jpg", quality=88, optimize=True, progressive=True)
    print(f"{name}.jpg {image.width}x{image.height}")
