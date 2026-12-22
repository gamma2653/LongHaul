# Long Haul (Minecraft mod, early prototype)

Long Haul is a Fabric mod about carrying things across hard country. Your inventory is a load strapped to your back: you can see it, it has weight, and if you lose your balance it falls off.

The design is in [docs/DESIGN.md](docs/DESIGN.md).

## What works

- **Pack.** Apart from the hotbar and offhand, everything you carry is stacked on your back. The frame you wear sets how many stacks fit. Chests and other screens show the same slots, with the ones you can't use shaded.
- **Visible load.** The stack is drawn on your back for you and other players, and tilts as you lose balance. In first person a small tower in the corner shows it instead.
- **Weight.** Every item has a weight, shown in its tooltip. Shulker boxes and bundles count what's inside.
- **Balance.** Side slopes, water, hits and sharp turns tip you. Lean against it, or stand still to recover. If you fall, the top one to three stacks go over the side, and fragile things may break.
- **Frames.** Four craftable frames, worn in the chest slot.

| Load, compared with the frame's rating | Effect |
|---|---|
| up to 50% | none |
| over 50% | 10% slower, no sprinting uphill |
| over 80% | 25% slower, no sprinting, jumps 30% lower (too low for a full block), 25% more fall damage |
| over 100% | 50% slower, no sprinting, jumping or climbing, 25% more fall damage |

| Frame | Stacks | Rated weight | Notes |
|---|---|---|---|
| none | 2 | 48 | very unsteady |
| Sack | 4 | 120 | leather and string |
| Wooden Frame | 8 | 280 | sticks, planks and leather |
| Reinforced Frame | 12 | 560 | wooden frame and iron |
| Redstone Frame | 14 | 560 | reinforced frame, redstone and pistons; steadies itself, burning one redstone dust from your inventory per minute of use |

For scale, a stack of stone weighs 64 and a stack of logs about 38.

Creative and spectator players are exempt.

## Controls

| Key | Action |
|---|---|
| Q / E | lean left / right **while you carry a load**. They don't drop items or open the inventory until the pack is empty |
| B | open the pack. Its *Inventory* button leads to armour and crafting |

All of them can be rebound. If you move leaning to other keys, Q and E go back to normal.

## Install

1. Install [Fabric Loader](https://fabricmc.net/use/) 0.20.1 or newer for Minecraft 26.4.1.
2. Put [Fabric API](https://modrinth.com/mod/fabric-api) and `longhaul-<version>.jar` in the `mods` folder. For multiplayer, the server and every player need both.

You can add it to an existing world. Items beyond your frame's height stay where they are: you can take them out, but not put more in, and they count toward weight and balance. Nothing is lost if you remove the mod, except the frames themselves.

## Settings

- `config/longhaul.json` is written on first start. It holds the load effects, balance strengths, stumbling, and `block_main_inventory` (set it to `false` to get all 27 slots back). On a server, the server's file counts. `/reload` applies changes.
- Item weights and frames are data pack files: see `data/longhaul/weights` and `data/longhaul/frames` in `src/main/resources`.

## Build

```
./gradlew build
```

The jar ends up in `build/libs`. Gradle needs any Java 17 or newer to start, and downloads the Java 25 that Minecraft needs by itself. Use `./gradlew runClient` to play, and `./gradlew runClientGameTest` for an automated play-through with screenshots.

### Checks

| Command | What it does |
|---|---|
| `./gradlew spotlessApply` | fixes formatting, which `build` checks |
| `python tools/gen_assets.py` | redraws the item textures from the pixel art in the script |
| `python tools/check_resources.py` | finds missing translations, recipes, models and textures |

GitHub Actions runs all of these, the tests and the client play-through on every pull request, and keeps the jar and screenshots as downloads.

### Release

Set `mod_version` in `gradle.properties`, merge it, then push a matching tag such as `v0.1.0`. A workflow builds it and publishes a GitHub release with the jar.

## Not yet

Outposts with delivery orders, cargo condition, a haul network between outposts, and structures shared between players.
