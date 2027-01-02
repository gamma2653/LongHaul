# Developing Long Haul

How to build, change, test and release the mod. What it should be like to play is in [DESIGN.md](DESIGN.md), and raiders have [a page of their own](RAIDERS.md).

- [Getting started](#getting-started)
- [Where things are](#where-things-are)
- [How it works](#how-it-works)
- [Adding content](#adding-content)
- [Generated files](#generated-files)
- [Testing](#testing)
- [Pull requests](#pull-requests)
- [Releases](#releases)

## Getting started

You need git and any Java 17 or newer. That Java only starts Gradle, which downloads the Java 25 that Minecraft needs by itself. The tools in `tools/` are Python 3 and Node scripts, and you only need those for what they make.

| Command | What it does |
|---|---|
| `./gradlew runClient` | play the mod |
| `./gradlew build` | compile, check formatting, run the unit tests and the server game tests. The jar ends up in `build/libs` |
| `./gradlew spotlessApply` | fix formatting. `build` fails on unformatted files |
| `./gradlew genSources` | decompile Minecraft, to read it. Run it alone, not together with `build` |

The mod is for Fabric and uses Mojang's official names. The versions of Minecraft, Fabric and the mod are in `gradle.properties`.

## Where things are

| Place | What's there |
|---|---|
| `src/main/java` | the rules, on the server and shared |
| `src/client/java` | what you see and press: screens, HUD, rendering, keys |
| `src/main/resources/data/longhaul` | the content, as data pack files |
| `src/main/resources/assets/longhaul` | textures, models, sounds and text |
| `src/test` | unit tests |
| `src/gametest` | tests in a running game, and the builders for the README's pictures and the showcase world |
| `tools` | scripts that make or check files, and their tests in `tools/tests` |
| `docs` | the design, this page and the README's pictures |

Each feature has a package under `net.longhaul`. `LongHaul.onInitialize` starts them all, so it's a good place to begin reading.

| Package | What it does | Start reading at |
|---|---|---|
| `pack` | the load on your back: slots, weight, wear and rain | `PackLoad`, `PackSystem` |
| `balance` | tipping over and stumbling | `BalanceModel`, `BalanceSystem` |
| `item` | frames and their attachments | `ModItems`, `AttachmentSystem` |
| `road` | the story road, orders, outposts and route planning | `OutpostSystem`, `Deliveries`, `RoutePlanner` |
| `camp` | what camps look like and how they get into the world; names of places | `CampLayout`, `CampStructure` |
| `keeper` | what keepers do besides deliveries: minding, trade, requests | `KeeperBusiness` |
| `raider` | raiders beside the road | `RaiderSystem`, `Encounter` |
| `animal` | pack animals and their tack | `AnimalSystem` |
| `boat` | loaded boats and waves | `BoatSystem` |
| `works` | road tools, blocks, land limits and thanks | `ModBlocks`, `Territories` |
| `kit` | the camp kit | `CampKits` |
| `map` | the map | `Atlas`, `MapSystem` |
| `menu`, `net` | the pack's menus, and messages between client and server | `ModMenus`, `ModNetworking` |
| `config`, `data` | settings and data files, and loading them | `Settings`, `HaulDataLoader` |
| `mixin` | changes to Minecraft's own code | |

## How it works

Three rules hold everywhere:

- **The server decides.** The client only draws and sends input. Boats are the one exception, see below.
- **Numbers that can be tuned are data,** in the config or a data file, not in code.
- **Removing the mod leaves your cargo alone.** It stays in vanilla slots and chests. Raiders and keepers are vanilla mobs too, so there are no entity types to lose.

### The pack

- **The pack is stored in the 27 vanilla main slots** (inventory slots 9 to 35, bottom to top), which keeps chests, crafting, saving, death drops and uninstalling safe. `PackLoad` is a snapshot of them. `PackSlots` decides how many are usable, from the height of the frame you wear. All 27 are blocked except as pack space.
- **Q and E** lean while a load is on, and don't drop items or open the inventory then. B opens the pack, and its screen has a button to the vanilla inventory.
- **Attachments** are kept in a component on the frame item, at most its `attachments` slots. `AttachmentSystem` runs them.
- **Keeping dry:** anything that keeps cargo dry registers a `CargoCover`, and anything that wets it calls `Exposure.wet`.

### The road

- There is one chain of stops per world, shared by everybody, from `data/longhaul/road`. A stop's file holds its keeper and the delivery that leads to it.
- `RoutePlanner` picks each destination in the background, from the world generator's terrain. The first three legs are planned before the first player joins, so that their land isn't generated yet and the camps can be part of it.
- Every delivery must be harder than the last. `minimumEffort` sees to it in the game, and `tools/check_resources.py` checks the files.
- A stop with a `crossing` gets a leg where the tool in its gifts helps. `Crossings` finds the place and `Route.works` records it. The route itself stays the one without the tool.
- `LoadCheck` decides whether a load fits, for the server and for the keeper's screen.

### Camps and keepers

- Camps are generated with the world: `CampStructure`, with the structure sets `camps` and `road`. `CampLayout` is what a camp looks like at each stage. `CampPiece` generates it, and `CampBuilder` builds it live where the land already exists.
- `CampWorks` is the workstations. `keepWorks` adopts, places and replaces them in every camp, those in old saves too, and `Outpost.works` records where they stand.
- `Meals` counts bowls from the stew pot, and `SafeCamps` keeps monsters off.
- `KeeperStore` is what players left with keepers and bought from them today. `Minding` works progress out from the game time when somebody asks, so nothing ticks. `Trade` picks a keeper's goods from their land's, by position.
- `Requests` works out who asks for what from the camp's position and land, and `KeeperStore` only keeps the ids of finished ones. Requests that need a grown camp come last, so growth never changes the open one.

### Land, lockers and the camp kit

- Players build with vanilla blocks around outposts, up to a limit that rises with standing and ends at the top tier (`Territories`). Long Haul's own structures don't count.
- `BuiltBlocks` remembers who built what. Long Haul's structures take themselves off it however they go (`WorkBlock`). Blocks placed by hand can burn or blow up unnoticed, so `prune` looks them over when a player talks at an outpost, enters its land, has no room left there or opens the map.
- Lockers ship, they don't share: sending things between outposts takes time, so carrying still matters. A shipment is only put in the locker while its owner is in the game, so that they can be told. What doesn't fit waits outside, and `Shipment.told` remembers that they have heard of it.
- The camp kit is one item that unfolds into the `kit_*` blocks, which have no items and no drops. `CampKits` is saved per level and knows which piece belongs to whose kit. It is the only thing that gives the item back, once. On purpose, the kit isn't safe from monsters and isn't in `BuiltBlocks`.

### Animals, boats, raiders and the map

- **Animals:** `AnimalSystem` runs every `AbstractHorse` whose kind is in `data/longhaul/animals`. The cargo is in the vanilla chests: `Burden` reads their three rows as left side, back and right side, and `AnimalLoad` is what clients are told. Balance (`AnimalBalance`) only runs while someone leads or rides the animal, and riders still balance their own pack. `Tack` is in an attachment on the animal, not in its equipment slots. `Companions` decides which animals are with a player: parcels are loaded onto, counted on and handed in from those.
- **Boats:** `BoatSystem` works out a `BoatState` on the server and syncs it to the rower only. `AbstractBoatMixin` applies it on whichever side moves the boat, so the client predicts and nothing rubber-bands. No state means an untouched vanilla boat: keep it that way. The rules are in `BoatLoad` and `Waves`, and `RoutePlanner` uses the same `boats` config for what water costs.
- **Raiders:** `RaiderSites` places a camp beside a planned leg, only if there is a way round. `RaiderCamps` is saved and holds what a thief carries, so it can't get lost with them. An `Encounter` is one camp and one player at a time, and isn't saved. `RaiderSystem.init` has to run before `SafeCamps.init`, because it takes the vanilla goals away. Looks are `Manner` on the server and `RaiderLook` on the client.
- **Map:** one `Atlas` per player, sent as tiles while the map is open.

## Adding content

Most content needs no code. Settings are in `config/longhaul.json`, which the server reads and sends to its players. The rest are files in `src/main/resources/data/longhaul`, and the easiest way to add one is to copy its neighbour.

| Folder | One file is |
|---|---|
| `weights` | rules for what items weigh |
| `frames`, `attachments`, `tack` | what a frame, attachment or piece of tack does |
| `animals` | an animal that can carry, and how much |
| `road` | a stop on the story road |
| `orders` | a kind of order that outposts offer |
| `lands` | a land: how its camps look, what things are called and what keepers sell |
| `growing` | something keepers can grow |
| `requests` | something keepers ask for |

Recipes, loot tables, tags and advancements are Minecraft's own kinds of file. A new `recipe` also needs a file in `advancement/recipes`, or the recipe book never shows it. Only the road tools go without: ranks teach those (`Deliveries.RANK_RECIPES`). A new block needs a file in `loot_table/blocks`. `DataFilesGameTest` checks all of this in `./gradlew build`, and that these files name only things that exist.

Everything players read is in `assets/longhaul/lang/en_us.json`. A stop's text is `road.longhaul.<id>.*`, a request's is `request.longhaul.<id>.*`, and what raiders say is `raider.longhaul.<line>.<n>`, with as many versions as `Manner.Line` says.

Then run `python tools/check_resources.py`. It finds missing or unused text, gaps in numbered text, missing files of items and blocks, items of the mod that don't exist, and deliveries that are out of order of difficulty.

## Generated files

Edit the script, not what it makes.

| Command | Makes | Needs | Compared by CI |
|---|---|---|---|
| `python tools/gen_assets.py` | textures with their models, item files and block states, and the recipes and drops of camp gear. If it no longer makes a file, delete that yourself | | yes |
| `python tools/gen_sounds.py` | the sounds | ffmpeg | no |
| `python tools/gen_logo.py` | the logo, the mod's icon and the README's banners, at dusk and at night | Pillow | no |
| `./gradlew runReadmeScreenshots`, then `python tools/readme_images.py` | the README's pictures. `-Pshots=bridge,camp` takes only some, and `screens` stands for the offer, the map and the pack | Pillow | no |

Look at pictures before you commit them.

## Testing

`./gradlew build` runs the unit tests and the server game tests. The play-throughs below run the mod in a real client and save screenshots to `build/run/<run>/screenshots`. Look at them after changing anything you can see.

| Command | What it plays | In CI |
|---|---|---|
| `./gradlew runClientGameTest` | the pack and most features | yes |
| `./gradlew runRoadClientGameTest` | the start of the road | yes |
| `./gradlew runRoadEndClientGameTest` | the rest of the road | yes |
| `./gradlew runRaidersClientGameTest` | raiders | yes |
| `./gradlew runTwoPlayersHostClientGameTest runTwoPlayersGuestClientGameTest --continue` | two clients in one world. Always run both at once. For changes to what players share: loads others see, parcels, animals, boats, thanks | no |
| `./gradlew runTripClientGameTest` | an autopilot that walks the road with a load and a donkey. Options: `-Plegs=8`, `-Pseed=...`. Its report is the `TRIP` lines in the log | no |
| `./gradlew runRaiderRoadClientGameTest` | raiders on every leg of a normal world, and how much of the way isn't as planned. Option: `-Pseed=...`. Its report is the `RAIDERS` lines in the log | no |

The four that CI runs can go in one command, together with `build`.

A server game test must wait for every chunk it uses, not only the one it starts in. Otherwise it fails now and then.

The scripts in `tools` have tests of their own, which CI runs too. They need nothing installed besides Python, Node and git:

```
python -m unittest discover -s tools/tests
node --test tools/tests/*.test.mjs
```

### The showcase world

`./gradlew runShowcaseWorld` builds *Long Haul Showcase*, a tour of the mod's features, in `build/run/showcaseWorld/saves`, and takes a screenshot of every stop. To play it, move it to `run/saves` and run:

```
./gradlew runClient --args="--username Player0 --quickPlaySingleplayer 'Long Haul Showcase'"
```

Some of its places are fixed, so build it again after changing how the world generates. Give a new feature a stop.

## Pull requests

CI ([build.yml](../.github/workflows/build.yml)) runs the build, the tests, the play-throughs and the checks on every pull request.

**Every pull request adds its own changeset,** each layer of a stack too, and CI fails without one. It's a small file that says what changes for players. Run `npx changeset` (after `npm ci`) or write it by hand, as [.changeset/README.md](../.changeset/README.md) shows. If players won't notice the change, add an empty one.

If you change how something plays, change the [README](../README.md) too. It's for players, so notes on working on the mod belong here.

## Releases

Merging to `main` opens or updates the pull request *Version Long Haul*. It raises the version in `package.json` and `gradle.properties` together and writes `CHANGELOG.md`. Merging that one builds the mod, tags it and publishes the GitHub release ([release.yml](../.github/workflows/release.yml)).

- Never change `mod_version` or push a version tag by hand. `node tools/sync_version.mjs --check` checks that the two versions agree.
- The version pull request starts no CI by itself. Close and reopen it, or run the *Build* workflow by hand on `changeset-release/main`.
- If publishing fails, the next push to `main` tries again. You can also run the *Release* workflow by hand. Either way it releases the commit that raised the version, so nothing gets in that the changelog doesn't mention.
- If that commit can't be released, because it doesn't build or because GitHub refuses to tag it after a later change to a workflow, run *Release* by hand with *newest* ticked. That releases `main` as it is.
- *Release* fails if the two versions differ, or if a version without a tag has no entry in `CHANGELOG.md`.
- The version pull request can only be opened while *Settings > Actions > General > Workflow permissions > Allow GitHub Actions to create and approve pull requests* is on.
