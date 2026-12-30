# CLAUDE.md

Guidance for Claude Code working in this repository.

## Project

Long Haul is a Fabric mod for Minecraft Java Edition. Its core idea: your inventory is a visible, weighted load on your back that you have to keep balanced while crossing terrain. A story road of deliveries, and outposts with orders, give you reasons to cross it. The full design is in `docs/DESIGN.md`. Read it before starting.

## Current state

Milestones 1 to 7 are in place for Minecraft 26.4.1 (Fabric, official Mojang names). So are cargo raiders (`docs/RAIDERS.md`). What's left in the design (sleds, carts, storms) needs the user.

- **Java 25.** The machine's JDK 17 only launches Gradle. `gradle/gradle-daemon-jvm.properties` makes Gradle download and use its own JDK 25. Don't change the system Java.
- **The pack is stored in the 27 vanilla main slots** (inventory slots 9 to 35, bottom to top). `PackLoad` is a snapshot of them. This keeps chests, crafting, saving, death drops and uninstalling safe. `PackSlots` decides how many are usable, from the worn frame's height.
- **Decided with the user:** all 27 main slots blocked except as pack space; Q/E lean while a load is on and don't drop or open the inventory then. B opens the pack, and the pack screen has a button to the vanilla inventory.
- **The road** (`road/`): one shared chain of stops per world, from `data/longhaul/road/*.json`. A stop's file holds its keeper and the delivery that leads to it, and its text is `road.longhaul.<id>.*`. `RoutePlanner` picks each destination in the background from the world generator's terrain. Every delivery must be harder than the last (`OutpostSystem.minimumEffort`, `tools/check_resources.py`). A stop with a `crossing` gets a leg where the tool in its gifts helps: `Crossings` finds the place, `Route.works` records it, and the route itself stays the one without the tool. `LoadCheck` decides whether a load fits, for the server and the keeper's screen.
- **Camps** (`camp/`): generated with the world (`CampStructure`, sets `camps` and `road`). `CampLayout` is what a camp looks like at each stage; `CampPiece` generates it and `CampBuilder` builds it live where land already exists. The first three legs are planned before the first player joins, so their land isn't generated yet. `CampWorks` is the workstations: `OutpostSystem.keepWorks` adopts, places and replaces them in every camp, old saves included, and `Outpost.works` records where they stand. `Meals` counts bowls from the stew pot. `SafeCamps` keeps monsters off. The looks and names of each kind of land are in `data/longhaul/lands`.
- **Camp kit** (`kit/`): one item that unfolds into the `kit_*` blocks, which have no items and no drops. `CampKits` (saved per level) knows which piece belongs to whose kit and is the only thing that gives the item back, once. It isn't safe from monsters and isn't in `BuiltBlocks`, on purpose.
- **Keepers** (`keeper/`): `KeeperBusiness` holds what they do besides deliveries, `KeeperStore` what players left with them and bought today. `Minding` works progress out from the game time on request; nothing ticks. `Trade` picks a keeper's goods from their land's, by position. Seeds are in `data/longhaul/growing`. `Requests` works out who asks for what from the camp's position and land, and `KeeperStore` only keeps the ids of finished ones; requests that need a grown camp come last, so growth never changes the open one. Their files are in `data/longhaul/requests`, their text is `request.longhaul.<id>.*`, and `Growing.Loader` loads them. `KeeperScreen` has a section for each kind of business.
- **Map** (`map/`): one `Atlas` per player, sent as tiles while the map is open.
- **Land** (`works/Territories`): decided with the user. Players build with vanilla blocks around outposts, with a limit that rises with standing and ends at the top tier. Long Haul's own structures don't count.
- **Lockers ship, they don't share:** sending things between outposts takes time, so carrying still matters.
- **Attachments** (`item/Attachments`): kept in a component on the frame item, at most its `attachments` slots. `AttachmentSystem` runs them. Anything that keeps cargo dry registers a `pack/CargoCover`, and anything that wets it calls `Exposure.wet`.
- **Pack animals** (`animal/`): `AnimalSystem` runs every `AbstractHorse` whose kind is in `data/longhaul/animals`. The cargo is the vanilla chests: `Burden` reads their three rows as left side, back and right side, and `AnimalLoad` is what clients are told. Balance only runs while someone leads or rides the animal, with the rules in `AnimalBalance`. `Tack` is worn in an attachment on the animal, not in its equipment slots. `Companions` decides which animals are with a player: parcels are loaded onto, counted on and handed in from those. Riders still balance their own pack.
- **Boats** (`boat/`): `BoatSystem` works out a `BoatState` on the server and syncs it to the rower only. `AbstractBoatMixin` applies it on whichever side moves the boat, so the client predicts and nothing rubber-bands. No state means an untouched vanilla boat: keep it that way. The rules are in `BoatLoad` and `Waves`, and `RoutePlanner` uses the same `boats` config for what water costs.
- **Raiders** (`raider/`): `docs/RAIDERS.md` has the rules and what was decided. `RaiderSites` places a camp beside a planned leg, only if there is a way round. `RaiderCamps` is saved, and holds what a thief carries, so it can't get lost with them. `Encounter` is one camp and one player at a time, and isn't saved. `RaiderSystem.init` has to run before `SafeCamps.init`: it takes the vanilla goals away. Looks are `Manner` on the server and `RaiderLook` on the client. What they say is `raider.longhaul.<line>.<n>`, with as many versions as `Manner.Line` says.
- **Tuning:** `config/longhaul.json` (server side, synced), item weights in `data/longhaul/weights`, frames in `data/longhaul/frames`, attachments in `data/longhaul/attachments`, animals in `data/longhaul/animals`, tack in `data/longhaul/tack`, orders in `data/longhaul/orders`, lands and their goods in `data/longhaul/lands`, what keepers grow in `data/longhaul/growing`, what they ask for in `data/longhaul/requests`.

## Commands

- `./gradlew build`: compile, unit tests (`src/test`) and server game tests (`src/gametest`).
- `./gradlew runClientGameTest runRoadClientGameTest runRoadEndClientGameTest runRaidersClientGameTest`: play through the pack, the start of the road, the rest of it and raiders in real clients, side by side, and save screenshots to `build/run/<run>/screenshots`. They can run together with `build`. Look at them after changing anything visual.
- `./gradlew runTwoPlayersHostClientGameTest runTwoPlayersGuestClientGameTest --continue`: two real clients in one world (`TwoPlayersClientGameTest`), on this computer only. Always run both at once. Not part of CI. Run it after changing what players share: loads others see, parcels, animals, boats, thanks.
- `./gradlew runTripClientGameTest` (`-Plegs=8`, `-Pseed=...`): an autopilot walks the road with a load and a donkey in a normal world (`TripClientGameTest`). Not part of CI. Its report is the `TRIP` lines in the log.
- `./gradlew runRaiderRoadClientGameTest` (`-Pseed=...`): raiders on every leg of a normal world, and how much of the way isn't as planned (`RaiderRoadClientGameTest`). Not part of CI. Its report is the `RAIDERS` lines in the log.
- `./gradlew runClient`: play it.
- `./gradlew genSources`: decompile Minecraft to read it. Run it alone, not together with `build`.
- `./gradlew spotlessApply`: fix formatting. `build` fails on unformatted files.
- `python tools/gen_assets.py`: redraw textures and write their models and block states. Edit the script, not the output. CI fails if they differ.
- `python tools/gen_logo.py`: draw the logo, the README's banners (dusk and night, by GitHub's theme) and the mod's icon again (needs Pillow). Edit the script, not the PNGs. The look was decided with the user. CI doesn't compare them.
- `python tools/gen_sounds.py`: make the sounds again (needs ffmpeg). Edit the script, not the `.ogg` files. CI doesn't compare them.
- `./gradlew runReadmeScreenshots` (`-Pshots=bridge,camp` for some), then `python tools/readme_images.py`: retake the README's pictures (`ReadmeScreenshots`). Not part of CI. Look at them before committing.
- `./gradlew runShowcaseWorld`: build the world *Long Haul Showcase*, a tour of the mod's features (`ShowcaseWorld`), in `build/run/showcaseWorld/saves`, with a screenshot of every stop. Not part of CI. It has fixed places in it, so run it again after changing how the world generates. Add a stop for a new feature. To play it, move it to `run/saves` and use `./gradlew runClient --args="--username Player0 --quickPlaySingleplayer 'Long Haul Showcase'"`. Don't replace the one that's there without asking: the user plays it.
- `python tools/check_resources.py`: find missing or unused translations, missing frame, block and road files, and deliveries out of order of difficulty.
- `npx changeset` (after `npm ci`), or write `.changeset/<name>.md` by hand: say what a pull request changes for players. The format is in `.changeset/README.md`.
- `node tools/sync_version.mjs --check`: check that `package.json` and `mod_version` agree.

CI (`.github/workflows/build.yml`) runs the build, tests, play-throughs and checks on pull requests.

**Every pull request adds its own changeset**, each layer of a stack too. CI fails without one. If players won't notice the change, add an empty one.

**Releases** (`.github/workflows/release.yml`): merging to `main` opens or updates the pull request *Version Long Haul*, which raises `package.json` and `mod_version` together and writes `CHANGELOG.md`. Merging that one builds, tags `v<mod_version>` and publishes the GitHub release. If publishing fails, the next push to `main` tries again, or run the *Release* workflow by hand. The version pull request can only be opened with *Settings > Actions > General > Workflow permissions > Allow GitHub Actions to create and approve pull requests* on. Never edit `mod_version` or push a version tag by hand. The version pull request starts no CI by itself: close and reopen it, or run *Build* by hand on `changeset-release/main`.

## Milestones

1. **Pack data.** A `PackLoad` component on the player: an ordered stack of item stacks, each with a weight. Persists across save/load and death (dropped on death). Synced server to client. Weight table in a data-driven JSON (`data/longhaul/weights/*.json`) with sensible defaults by item tag.
2. **Pack screen.** Replace or extend the inventory screen with a side-view pack grid. Moving items in and out of the pack. The vanilla main inventory is either disabled or kept as a small "belt" (decide with the user; default: keep hotbar and offhand, block the 27 main slots behind the pack).
3. **Weight effects.** Movement speed, jump height, fall damage and sprint/ladder limits scale with total weight versus the frame's rating. Server-authoritative.
4. **Balance.** A balance value per player, pushed by slope, water, damage, stack height and speed. Lean keybinds (client sends input, server simulates). Past the threshold, the top items fall off as item entities. Small HUD meter.
5. **Rendering.** Draw the stacked items on the player's back (feature renderer), in first and third person.
6. **Frames.** Craftable sack, wooden frame, reinforced frame and redstone frame items worn in the chest slot (or a dedicated slot), each with capacity, height limit and a stability bonus.
7. **Deliveries.** The story road, outposts and orders, cargo condition, haul network, land and standing, shared player structures.
8. **Cargo raiders.** See `docs/RAIDERS.md`.
9. Later (don't start without the user): sleds, carts and storms, see `docs/DESIGN.md`.

## Conventions

- Java, Fabric API, official Mojang mappings unless the template defaults to Yarn for that version (follow the template).
- Server-authoritative gameplay. The client only renders and sends input.
- Tunable numbers live in a config or data JSON, not hard-coded.
- Player-facing text goes in `assets/longhaul/lang/en_us.json`.
- Keep README.md current: what works, how to build, how to install. It's for players. Instructions for the author or for working on the mod go here instead.
