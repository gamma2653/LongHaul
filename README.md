<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/banner-dark.png">
  <img src="docs/images/banner.png" alt="Long Haul, written in the smoke of a campfire on a hilltop. A porter climbs up to the camp while the load on their back goes over">
</picture>

# Long Haul (Minecraft mod, early prototype)

Long Haul is a Fabric mod about carrying things across hard country. Your inventory is a load strapped to your back: you can see it, it has weight, and if you lose your balance it falls off.

![Four porters with loaded packs cross a long wooden bridge over a badlands canyon at sunrise](docs/images/bridge.jpg)

| | |
|---|---|
| ![A porter climbs a rope ladder up a wall of ice with a stack of cargo on their back](docs/images/ladder.jpg) | ![A porter rides a zipline down a green hillside beside the water](docs/images/zipline.jpg) |
| **The short way up.** Rope ladders hold under any load. | **The quick way down.** Tie a lead between two anchors and ride. |
| ![Hay and wool go over the side of a hill, away from a player who lost their balance](docs/images/stumble.jpg) | ![A loaded porter talks to Tobin the Shepherd beside a campfire at dusk](docs/images/camp.jpg) |
| **Mind the slope.** Lose your balance and the top of the stack goes without you. | **Someone is waiting.** Every delivery ends at a fire, with a reason it mattered. |

The design is in [docs/DESIGN.md](docs/DESIGN.md).

## What works

- **Pack.** Apart from the hotbar and offhand, everything you carry is stacked on your back. The frame you wear sets how many stacks fit. Chests and other screens show the same slots, with the ones you can't use shaded.
- **Visible load.** The stack is drawn on your back for you and other players, and tilts as you lose balance. In first person a small tower in the corner shows it instead.
- **Weight.** Every item has a weight, shown in its tooltip. Shulker boxes and bundles count what's inside.
- **Balance.** Side slopes, water, hits and sharp turns tip you. The load creaks from the side it leans to, faster as it gets worse. Lean against it, or stand still to recover. If you fall, the top one to three stacks go over the side, and fragile things may break.
- **Frames.** Four craftable frames, worn in the chest slot, with room for attachments.

![The pack screen: the stack on your back, its weight, height and stability](docs/images/pack.jpg)

| Load, compared with the frame's rating | Effect |
|---|---|
| up to 50% | none |
| over 50% | 10% slower, no sprinting uphill |
| over 80% | 25% slower, no sprinting, jumps 30% lower (too low for a full block), 25% more fall damage |
| over 100% | 50% slower, no sprinting, jumping or climbing, 25% more fall damage |

| Frame | Stacks | Rated weight | Attachments | Notes |
|---|---|---|---|---|
| none | 2 | 48 | 0 | very unsteady |
| Sack | 4 | 120 | 1 | leather and string |
| Wooden Frame | 8 | 280 | 1 | sticks, planks and leather |
| Reinforced Frame | 12 | 560 | 2 | wooden frame and iron |
| Redstone Frame | 14 | 560 | 2 | reinforced frame, redstone and pistons; steadies itself, burning one redstone dust from your inventory per minute of use |

For scale, a stack of stone weighs 64 and a stack of logs about 38.

Creative and spectator players are exempt.

## Attachments

Frames have slots for attachments, next to the frame in the pack screen. They hang at the sides of your pack, add a little weight, and stay on the frame when you take it off, drop it or build a better frame out of it. No two of the same kind fit on one frame. Besides the sources below, keepers pay with them for [requests](#outposts).

| Attachment | What it does | Where from |
|---|---|---|
| Pack Lantern | lights the way as you walk | crafted: lantern, leather, string and iron nuggets |
| Rain Cover | keeps fragile cargo dry | crafted: leather, honeycomb and string |
| Side Pouch | room for 3 more stacks, up to 27 in all | crafted: chest, leather and string |
| Crafting Board | a crafting grid anywhere, from the pack screen | Oda, on the road |
| Frame Spring | 40% less fall damage, and falls of 3 more blocks don't hurt | Vesna |
| Small Furnace | smelts while you walk and waits while you stand. Needs fuel | Grusk |
| Wind Charge Vent | press V to be blown forward and up, less far under a heavy load, with a soft landing. Uses a wind charge from your inventory | Sefa |

## Boats

Water is a good road if you don't ask too much of it. Everything on board counts: the packs of everyone sitting in the boat, and whatever is in a chest boat's chest, all measured against the rower's frame. A boat with nothing on board, or rowed in creative, is the boat you know.

| Load, compared with the frame's rating | The boat |
|---|---|
| up to 50% | as fast as ever |
| 50% to 100% | slower and slower, down to about walking pace |
| over 100% | slower still, and it takes on water. At twice the rating it goes down in half a minute. Get below the rating again and it drains |

- **Balance runs in boats.** Sharp turns, running into the bank and waves rock the load. Lean with Q and E, as on foot.
- **Waves.** Rivers are always calm. Elsewhere waves grow with the distance from land, up to about 48 blocks out, and with rain and thunder. Along the coast is longer, but safer.
- **Spray.** In rough water, spray slowly wears fragile cargo unless you've fitted a rain cover.
- **Overboard.** What falls into water floats where it fell, doesn't break, and stays for half an hour. Parcels still take a knock, and wait for ever.
- **Ice.** A loaded boat doesn't race over it.

## Pack animals

A tame donkey, mule or llama with a chest carries far more than you can. Its load is on its back for everybody to see, and slows it by the same rules as yours. Lead it or ride it: while you do, the load has a balance of its own, shown at the left edge of the screen with its weight.

| Animal | Rated weight | Footing |
|---|---|---|
| Llama | 280 to 680, by its strength | hardly minds slopes, and fits in a boat |
| Donkey | 480 | good |
| Mule | 620 | better |

- **Pack both sides.** In its chests, the first row hangs on the left, the second lies on its back and the third hangs on the right. The screen shows what each weighs. If one side is much heavier, the load works its way over and some of it slides off, sooner on a slope. Nobody can lean for an animal.
- **Feed it.** One feed is good for 20 minutes of work. A hungry animal carries a quarter less. Keepers feed whatever is tied to a fence in their camp, and each camp has a hitching post. Some sell leads.
- **It delivers.** Parcels that don't fit on your back go on your animals, lighter side first, and count as brought when the animal is with you at the outpost.
- **Riding** doesn't take the load off: a horse, camel or donkey carries you and your pack, and you still have to balance it. A rider with an empty pack weighs nothing.
- **In a boat,** a llama's load counts like everything else on board.
- **Tack.** Use it on the animal to put it on, and shears to take it off. One saddle, one sheet and one harness fit, next to a riding saddle or carpet.

| Tack | What it does | Made of |
|---|---|---|
| Pack Saddle | 25% more rated weight, a firmer load, and evens out part of a lopsided one | leather, planks, string |
| Sturdy Pack Saddle | the same, but 60% and better at both | pack saddle, iron, leather |
| Pack Sheet | keeps rain and spray off fragile cargo | canvas, string |
| Trail Harness | slopes, water and knocks matter half as much | leather, iron nuggets |
| Redstone Harness | also rights the load by itself, burning redstone dust from the animal's chests | trail harness, redstone, piston |

## The road

A story in twelve deliveries, told by the people you carry for. Near spawn, Maren the Carter has a bell that needs to go to a shepherd. Each person you reach has a reason for wanting what you brought, and something of their own to send on.

- **Each delivery is harder than the last.** Destinations are picked by working out the easiest route over the real terrain, counting distance, climbs and descents, and then the weight of the load. Water close to land counts as easier than walking, open water as harder, and getting in and out of a boat costs a little each time. Where it can, the road picks legs that a boat helps with for part of the way. The offer shows the route's profile, a difficulty number and how much of the way is best done by boat. The first is a short stroll, the last a long haul.

  ![Maren's offer: a bell for Tobin, with the route's profile, distance, climb and difficulty](docs/images/offer.jpg)
- **Finding the way.** The strip at the top of the screen marks the destination. The green tick below it marks the easiest way there. The journal (J) keeps the story, your current haul and its route.
- **Know the load first.** Before you take anything on, the keeper tells you how many pack slots it needs and how many you have free, and what you'd be carrying against your frame's rating. You can't take what you have no room for.
- **Condition.** Cargo wears when you are hurt or drop it, and fragile cargo wears twice as fast. Rain slowly wears fragile cargo too, unless you have a rain cover. At 90% or better there is a bonus. If you lose some, whoever gave it to you can make it up again, in worse shape.
- **Ranks.** Every three deliveries you get better at carrying: up to 60% more rated weight and a steadier back, plus recipes for road tools. The message says which. The road also gives you every frame you need.
- **Tools when they help.** Brother Anselm hands you rope ladders and a road paver, Captain Wyke bridge kits, and Halden a zipline. Those legs lead past a cliff, a canyon or a long drop if the land has one in reach. You can always walk round, but the offer says where the tool goes and roughly what it saves, and the map marks the place.

## Camps

Camps are part of the world. They generate all over the Overworld, in the look of the land they stand in, and the story road stops at them or has new ones generated where it goes. Every world has its own.

- **Safe firelight.** Within 24 blocks of a camp's fire no monsters appear, none hunt you, and any that stray in leave. Caves below don't count, and neither do raids. Hit something from the firelight and it may hit back.
- **A bed for the night.** Every camp has a spare bedroll to sleep in, which also sets your respawn point. Keepers warn you when a delivery would run into the dark, but you can still go. Maren sends you off with torches and a day's food, and Tobin adds a shield.
- **Somewhere to work.** Every camp has a crafting table and a furnace that anybody may use. Nobody can break them, and lost ones are replaced after a while.
- **Something to eat.** Every camp has a stew pot by the fire. If you're hungry, it's good for one bowl a day in each camp.
- **They grow.** A camp that gets deliveries puts up more tents and stores. It adds a smoker and a small garden first, then a stonecutter and a grindstone, and an anvil in the end.
- **Names.** Camps, keepers, villages and whole regions get names that suit the land: a taiga sounds different from a desert.

## Raiders

From the fifth delivery on, some legs lead past a raiders' camp: smoke, a banner, and three to five illagers who want what is on your back. The keeper warns you before you set off, and the map marks the camp and an easy way round.

- **Slip by.** How far they notice you depends on how you carry more than on how much. Sneak, keep the load still, go by night and without a lantern. A creaking load gives you away.
- **Pay.** If they see you, one of them steps in your way and names a price. Right-click to pay, and they leave you alone for a day. You can also turn back.
- **Or don't.** Then a horn sounds and they grab what's on top, one stack each, off you or your animals. Hit whoever has it and they drop it. Rubbish on top fools them once.
- **Get it back.** What they take waits in their stash for ever, parcels too. If you'd rather not go, the sender can give a delivery up for lost and pack it again, in worse shape.
- **Beat them** and the camp stays empty for a week. The outposts on both sides are grateful, and orders that lead past raiders pay a quarter more.

There are none on Peaceful.

## The map

Press M for a map of everywhere you've been. It shows the regions you've entered, the camps and villages you know with their land and your standing, the routes you've delivered along, and what you've built. Cairns, which are four stones from your pocket, show up on everybody's map once they've been there.

![The map: explored land with named regions, camps, and the road between them](docs/images/map.jpg)

## Outposts

Every camp is an outpost. A village becomes one when you use its bell, if at least three villagers live near it. The road, outposts and land are Overworld only.

- **Orders.** Outposts offer three different deliveries a day to other outposts, paid in emeralds. You can have one at a time, next to the story. Some are timed.
- **Land and standing.** An outpost's land is the 7 by 7 chunks around it. How many blocks you may have placed there depends on your standing, which deliveries raise. Breaking your own blocks gives the room back. Road tools below don't count.

| Standing | Needed | Blocks |
|---|---|---|
| Stranger | 0 | 32 |
| Known face | 10 | 128 |
| Neighbour | 30 | 512 |
| Trusted | 60 | 2048 |
| One of us | 100 | no limit |

- **Lockers.** Once you've delivered to an outpost or taken on a delivery there, you have a private locker in it. You can send its contents to your locker at another such outpost. That takes time, depending on the distance.
- **Minding.** Keepers you've worked with look after things while you walk. Leave up to three stacks of ore or raw food, and collect them smelted or cooked later. Once the camp has grown they cook twice as fast, and grow seeds and other crops too. It goes on however far away you are, and you can take back what isn't finished.
- **Trade.** Every keeper, stranger or not, sells three or four things from their own land for emeralds: berries in the taiga, kelp on the coast, packed ice in the snow. Each has a small stock for you that is filled up every day.
- **Requests.** About two in three keepers off the story road, and the story's keepers once you've brought them their delivery, ask for something you have to mine, farm or hunt for: iron, wool, string. They say so when you talk to them, and the *Asks* tab under *Keeper* shows what it is and what you get. The pay is an attachment for your frame or a step of growth for their camp, plus a few emeralds and some standing. Bring it and they ask for the next thing, about six in all. Everybody has their own requests, but a grown camp is grown for everybody. A camp that can't grow any further pays with an attachment instead.

## Road tools

Build anything you like with normal blocks. These help with the rest, and anyone can use them. The road gives you your first ones, and your rank teaches you to make more:

| Tool | Use |
|---|---|
| Road Paver | Feed it 32 stone, cobblestone or gravel (anyone can add some). It lays 12 blocks of road ahead, three wide, over natural ground, and moves on. Roads and dirt paths make you 20% faster and much steadier |
| Rope Ladder | Use it at the edge of a cliff and it unrolls up to 24 blocks down. From below, hang one as high as you can reach, climb it and hang the next. Climbable under any load |
| Bridge Kit | Use it at the edge of a gap, facing the other side at the same height. One kit for every 8 blocks, up to 32. Bridge decks drop nothing when broken |
| Zipline Anchor | Join two with a lead, 6 to 96 blocks apart, one higher than the other. Use the higher one to ride |

Press G on something another player built to thank them, once a day for each builder and chunk. They get some experience for it, and a little standing if it's on an outpost's land.

## Building blocks

Canvas (plain, red and blue, with stairs and slabs), crates, bedrolls and cairns can be crafted, so you can build camps of your own. Only keepers' camps keep monsters away.

### Camp kit

A camp you carry: craft it from six canvas, a bedroll, a campfire and a crafting table. It weighs 40, a third of what a sack is rated for.

- **Pitch it** by using it on top of a block. It needs dry ground, three blocks wide and five deep, with no more than one block of height difference. A small tent with a bedroll unfolds in front of you, with a lit fire and a crafting table.
- **Pack it up** by sneaking and using any part of it, or by breaking one. You always get the whole kit back, even if parts are missing, and food on the fire drops. Others can sleep, cook and craft there, but only you can take it down.
- **It isn't safe.** Monsters still come, unlike at a keeper's camp.
- **It isn't a building.** It never counts toward your blocks on an outpost's land. It can't be pitched inside a keeper's camp or within 4 blocks of what another player built with road tools or on an outpost's land.

## Controls

| Key | Action |
|---|---|
| Q / E | lean left / right **while you carry a load**. They don't drop items or open the inventory until the pack is empty |
| J | open the journal |
| M | open the map |
| G | thank the builder of what you're standing on or riding |
| B | open the pack. Its *Inventory* button leads to armour and crafting, and a crafting board or small furnace has its own |
| V | use the wind charge vent |

All of them can be rebound. If you move leaning to other keys, Q and E go back to normal.

## Install

1. Install [Fabric Loader](https://fabricmc.net/use/) 0.20.1 or newer for Minecraft 26.4.1.
2. Put [Fabric API](https://modrinth.com/mod/fabric-api) and `longhaul-<version>.jar` in the `mods` folder. For multiplayer, the server and every player need both.

You can add it to an existing world. Items beyond your frame's height stay where they are: you can take them out, but not put more in, and they count toward weight and balance. Camps generate in land nobody has explored yet. In land that has been explored, the story road's camps are set up in empty space, and camps from older versions get a bedroll and the workstations they have grown into, wherever there's free space. If you remove the mod you lose its own items and blocks, anything in lockers or left with keepers, and your progress on the road. The rest of your inventory is safe.

## Settings

- `config/longhaul.json` is written on first start. It holds the load effects, balance strengths, stumbling, ranks, building limits (`territory`, which can be turned off), whether new parts of the road are laid out (`road`), how far firelight reaches, when camps grow and how much their stew feeds you (`camps`), how much keepers mind and how fast, and how many of them ask for how much (`keepers`), how far you see for the map (`map_radius_chunks`), what rain does to fragile cargo (`exposure`), where camp kits may be pitched (`camp_kit`: how far from other players' builds, and whether outside the Overworld, where the bedroll explodes in the Nether like any bed), how boats, waves and spray behave and what water costs the road (`boats`), how long animals work on a feed and how much a lopsided load matters (`animals`), how many raiders there are, how well they see and what they ask for (`raiders`, which can be turned off), and `block_main_inventory` (set it to `false` to get all 27 slots back). On a server, the server's file counts. `/reload` applies changes.
- Item weights, frames, attachments, pack animals and their tack, the road's stops, the outposts' orders, the lands (how camps look, what things are called and what keepers sell), what keepers can grow and what they ask for are data pack files: see `weights`, `frames`, `attachments`, `animals`, `tack`, `road`, `orders`, `lands`, `growing` and `requests` under `data/longhaul` in `src/main/resources`.

## Build

```
./gradlew build
```

The jar ends up in `build/libs`. Gradle needs any Java 17 or newer to start, and downloads the Java 25 that Minecraft needs by itself. Use `./gradlew runClient` to play, and `./gradlew runClientGameTest runRoadClientGameTest runRoadEndClientGameTest runRaidersClientGameTest` for automated play-throughs with screenshots.

### Checks

| Command | What it does |
|---|---|
| `./gradlew spotlessApply` | fixes formatting, which `build` checks |
| `python tools/gen_assets.py` | redraws the textures and writes the models |
| `python tools/gen_logo.py` | redraws the logo, the banners above and the mod's icon (needs Pillow) |
| `python tools/gen_sounds.py` | makes the sounds again (needs ffmpeg) |
| `./gradlew runReadmeScreenshots`, then `python tools/readme_images.py` | retakes the pictures above in the real game (needs Pillow). Most porters in them are posed stand-ins |
| `node tools/sync_version.mjs --check` | finds a `mod_version` that differs from the version in `package.json` |
| `python tools/check_resources.py` | finds missing translations, recipes, models and textures, name patterns that can't be filled in, requests without text or pay, and deliveries that are no harder than the one before |

GitHub Actions runs all of these, the tests and the client play-throughs on every pull request, and keeps the jar and screenshots as downloads.

### Show it off

`./gradlew runShowcaseWorld` builds *Long Haul Showcase*, a world with a tour of eleven stops, from the first delivery to raiders. Each stop hands you a fresh kit and resets itself. Move the world from `build/run/showcaseWorld/saves` to `run/saves`, then play it with:

```
./gradlew runClient --args="--username Player0 --quickPlaySingleplayer 'Long Haul Showcase'"
```

The tour's menu is in the pause menu.

### Release

Versions and the changelog come from [changesets](https://changesets.dev).

1. **Every pull request adds a changeset**, also when it is stacked on another one: a file such as `.changeset/steadier-boats.md`, written by hand or with `npm ci` and `npx changeset`. CI fails without one. [.changeset/README.md](.changeset/README.md) has the details, and what to do when there is nothing to tell players.

   ```
   ---
   "longhaul": minor
   ---

   Boats now carry weight. Overload one and it sinks.
   ```
2. **Merging to `main`** opens or updates the pull request *Version Long Haul*. It raises the version in `package.json` and `mod_version` in `gradle.properties` together, and writes `CHANGELOG.md`.
3. **Merging that pull request** builds and tests the mod, tags it `v<mod_version>` and publishes a GitHub release with the jar and the changelog entry. If that fails, the next push to `main` tries again, or run the *Release* workflow by hand.

Never edit `mod_version` or push a version tag by hand.

The repository needs one setting, once: *Settings > Actions > General > Workflow permissions > Allow GitHub Actions to create and approve pull requests*. Without it the version pull request can't be opened.

GitHub starts no workflows for a pull request that a workflow opened. To get checks on *Version Long Haul*, close and reopen it, or run the *Build* workflow by hand on the branch `changeset-release/main`. Either way, the release builds and tests everything again before it tags anything.

## Not yet

Sleds and carts, and hazards such as storms. See the design.

## License

Long Haul is by gamma2653, under the [MIT license](LICENSE). You can use it in modpacks and videos, and reuse its code and assets, as long as the license stays with copies of them.
