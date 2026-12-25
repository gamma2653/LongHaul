"""Makes the mod's sounds: creaking wood and rope, straining straps, a load going over, and the raiders' horn.

    python tools/gen_sounds.py            write the files (needs ffmpeg on the path)

Standard library only, and always the same samples. The files themselves can differ a little between versions of ffmpeg, so CI
doesn't compare them. Edit the recipes below, not the .ogg files. They are mono, or the game couldn't place them left or right.
"""
import math
import random
import struct
import subprocess
import sys
from pathlib import Path

SOUNDS = Path(__file__).resolve().parent.parent / "src/main/resources/assets/longhaul/sounds"
RATE = 44100


def resonate(source, modes):
    """Runs a signal through ringing modes: (frequency in Hz, decay in seconds, loudness)."""
    out = [0.0] * len(source)
    for frequency, decay, gain in modes:
        r = math.exp(-1 / (decay * RATE))
        a1, a2 = 2 * r * math.cos(2 * math.pi * frequency / RATE), -r * r
        scale = gain * (1 - r)
        y1 = y2 = 0.0
        for i, x in enumerate(source):
            y = scale * x + a1 * y1 + a2 * y2
            out[i] += y
            y1, y2 = y, y1
    return out


def creak(rng, seconds, rate_from, rate_to, wood, roughness):
    """Wood that sticks and slips: a run of small clicks, faster or slower as it goes, ringing in the beam."""
    n = int(seconds * RATE)
    source = [0.0] * n
    at = 0.01
    while at < seconds - 0.05:
        share = at / seconds
        loud = math.sin(math.pi * min(1, share * 1.15)) ** 0.7
        i = int(at * RATE)
        for k in range(40):
            if i + k < n:
                source[i + k] += loud * rng.uniform(0.6, 1) * (1 - k / 40) * rng.uniform(-1, 1) * 8
        rate = rate_from + (rate_to - rate_from) * share
        at += (1 + rng.uniform(-roughness, roughness)) / rate
    return resonate(source, wood)


def noise_burst(rng, seconds, attack, decay, low):
    """Soft noise, darker the smaller low is."""
    out, y = [], 0.0
    for i in range(int(seconds * RATE)):
        t = i / RATE
        y += low * (rng.uniform(-1, 1) - y)
        out.append(y * min(1, t / attack) * math.exp(-t / decay))
    return out


def mix(*parts):
    """Each part is (samples, start in seconds, loudness)."""
    n = max(int(start * RATE) + len(s) for s, start, _ in parts)
    out = [0.0] * n
    for samples, start, gain in parts:
        peak = max(map(abs, samples)) or 1
        for i, x in enumerate(samples):
            out[int(start * RATE) + i] += gain * x / peak
    return out


def beam(rng, base):
    return [(base * m * rng.uniform(0.97, 1.03), d, g) for m, d, g in ((1, 0.018, 1), (2.3, 0.012, 0.8), (3.9, 0.008, 0.5), (6.1, 0.005, 0.25))]


def horn(rng, seconds, pitch, rise):
    """A blown animal horn: it cracks up to its note, wavers, and sags as the breath runs out."""
    out, phase = [], 0.0
    y = 0.0
    for i in range(int(seconds * RATE)):
        t = i / RATE
        left = seconds - t
        slide = 1 - rise * math.exp(-t / 0.07) - 0.05 * math.exp(-left / 0.12)
        phase += 2 * math.pi * pitch * slide * (1 + 0.006 * math.sin(2 * math.pi * 5.3 * t) * min(1, t)) / RATE
        loud = min(1, t / 0.06) * min(1, left / 0.25)
        # Louder is also brighter, as with anything blown.
        tone = sum(math.sin(phase * k) * (0.55 + 0.25 * loud) ** (k - 1) for k in range(1, 12))
        y += 0.25 * (rng.uniform(-1, 1) - y)
        out.append(loud * (tone + 0.5 * y))
    return out


def recipes():
    for i, (seconds, start, end, base) in enumerate(((0.42, 38, 62, 310), (0.5, 55, 34, 270), (0.36, 44, 70, 350), (0.55, 30, 52, 240)), 1):
        rng = random.Random(i)
        yield f"load/creak{i}", creak(rng, seconds, start, end, beam(rng, base), 0.25), 0.6
    for i, (seconds, start, end, base) in enumerate(((0.75, 48, 120, 260), (0.85, 40, 135, 225)), 1):
        rng = random.Random(100 + i)
        yield f"load/strain{i}", mix((creak(rng, seconds, start, end, beam(rng, base), 0.15), 0, 1),
                                     (creak(rng, seconds * 0.8, 90, 160, beam(rng, base * 2.7), 0.3), 0.1, 0.3),
                                     (noise_burst(rng, seconds, seconds * 0.7, 0.4, 0.08), 0, 0.12)), 0.75
    for i in (1, 2):
        rng = random.Random(200 + i)
        parts = [(noise_burst(rng, 0.35, 0.004, 0.07, 0.3), 0, 0.5)]  # The strap lets go.
        at = 0.12
        for k in range(5):
            thud = resonate(noise_burst(rng, 0.3, 0.001, 0.012, 0.5), beam(rng, rng.uniform(110, 210)))
            parts.append((thud, at, 1 - k * 0.15))
            at += rng.uniform(0.07, 0.17)
        yield f"load/tumble{i}", mix(*parts), 0.85
    for i, (pitch, second) in enumerate(((175, 1.0), (165, 1.335)), 1):
        rng = random.Random(300 + i)
        # A short call and a long one, with the hills answering.
        call = mix((horn(rng, 0.4, pitch, 0.25), 0, 0.8), (horn(rng, 1.5, pitch * second, 0.2), 0.47, 1))
        yield f"raider/horn{i}", mix((call, 0, 1), (call, 0.21, 0.16), (call, 0.43, 0.08)), 0.8


def write(name, samples, loudness):
    peak = max(map(abs, samples))
    fade = int(0.01 * RATE)
    n = len(samples)
    pcm = b"".join(struct.pack("<h", int(32767 * loudness * x / peak * min(1, i / 60, (n - i) / fade))) for i, x in enumerate(samples))
    path = SOUNDS / f"{name}.ogg"
    path.parent.mkdir(parents=True, exist_ok=True)
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "s16le", "-ar", str(RATE), "-ac", "1", "-i", "-", "-map_metadata", "-1",
                    "-fflags", "+bitexact", "-flags:a", "+bitexact", "-c:a", "libvorbis", "-q:a", "4", str(path)], input=pcm, check=True)
    print(f"{path.name}: {n / RATE:.2f} s, {path.stat().st_size} bytes")


def main():
    try:
        for name, samples, loudness in recipes():
            write(name, samples, loudness)
    except FileNotFoundError:
        sys.exit("ffmpeg isn't on the path")


if __name__ == "__main__":
    main()
