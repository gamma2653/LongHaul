# Long Haul design

## Pitch

Minecraft lets you carry a chest's worth of stone up a cliff without noticing. Long Haul makes carrying the game. What you carry sits on your back where you and other players can see it. It has weight, it shifts, and a bad step on a steep slope can scatter it down the hill. Planning a route, packing well and building infrastructure (roads, ladders, ziplines, bridges) become the point of moving through the world.

## Pillars

1. **You can see the load.** Ten logs look like ten logs strapped to you. No hidden inventory.
2. **Weight is felt, not just read.** Movement, jumping and falling change with the load.
3. **Balance is a skill.** Packing well and leaning well keep the load on. Mistakes cost items, not sudden death.
4. **Infrastructure pays off.** Every bridge, road and rope makes the next trip easier, for you and later for other players.

## Systems

### Pack load

- An ordered stack of slots on the player's back, bottom to top. Each slot holds one item stack.
- Every item has a weight: default by tag (ores and stone heavy, wood medium, plants and wool light), overridable in data JSON.
- **Height:** the number of occupied slots. Each frame has a height limit.
- **Centre of mass:** heavier items lower make the load more stable. The pack screen shows a stability readout.
- The hotbar and offhand stay. The 27 main inventory slots are replaced by the pack (configurable).

### Weight effects (default curve, all tunable)

| Load vs. frame rating | Effect |
|---|---|
| under 50% | none |
| 50–80% | walk speed -10%, can't sprint up slopes |
| 80–100% | walk -25%, no sprint, jump -30%, fall damage +25% |
| over 100% | walk -50%, can't climb ladders or vines, can't jump |

In a boat the same ratio, added up over everyone aboard and a chest boat's hold, sets the boat's speed. Each pack counts against its own carrier's frame, the hold and a llama's load against the rower's. The speed is full up to 50%, about walking pace at 100%, and less beyond that. Over 100% the boat takes on water, faster the worse it is, and sinks. A loaded boat has no advantage on ice. Without a load a boat is vanilla.

### Balance

- A balance value from -1 (falling left) to +1 (falling right), with 0 steady. Also forward/back if it feels good in testing.
- Pushed by: slope under the player, moving water, taking damage, sharp turns at speed, and load height times instability.
- In a boat, pushed by sharp turns, hitting the bank and rough water instead. Rivers are calm. Elsewhere waves grow with the distance from shore, and in rain and thunder, so hugging the coast is slower but safer. Rough water also throws spray over fragile cargo that has no rain cover.
- Pulled back by the lean keys (default Q/E while carrying a load, rebindable) and by standing still.
- Past the threshold the player stumbles: the top 1–3 slots drop as item entities with a small scatter. Fragile items (glass, eggs, potions) may break. What falls into water floats where it fell, unbroken, and can be fetched.
- A HUD arc shows balance only when it isn't near 0.

### Frames

| Frame | Recipe idea | Height | Weight rating | Stability |
|---|---|---|---|---|
| Sack | leather and string | 4 | low | low |
| Wooden frame | sticks, planks, leather | 8 | medium | medium |
| Reinforced frame | iron and wooden frame | 12 | high | medium |
| Redstone frame | reinforced frame, redstone, pistons | 14 | high | auto-steadies slowly while powered (fuel: redstone dust) |

A sack or wooden frame has one attachment slot, a reinforced or redstone frame two. Seven attachments compete for them, so a pack is built for a trip: lantern, rain cover, side pouch, spring, wind charge vent, crafting board and small furnace. The first three are crafted, the rest are earned on the road, and keepers pay with all of them for requests. They are kept on the frame item, with their own state, and hang at the sides where everyone can see them.

Worn in the chest slot by default. Armor conflicts to be decided in testing (maybe frames give a little armor).

### Pack animals

- Llamas, mules and donkeys get a load you can see and a balance of their own. The vanilla chests are the cargo space, so uninstalling is safe.
- They carry more than a person but can't lean, so how you pack them matters: the three rows of slots are left side, back and right side.
- They need food and looking after, which gives camps and the land something to offer a traveller: a hitching post, leads, hay.
- They can't climb ladders or use most road tools, and only llamas fit in boats, so your own pack still matters.
- Tack is their line of upgrades, from a pack saddle to a redstone harness.

### Haul helpers (later)

- **Drag sled:** an entity you hitch to and drag. Big capacity, slow, bad on stairs.
- **Carts:** wheeled cargo for flat roads.

### The road

- A story of twelve deliveries, the same road for everyone in a world. Whoever receives one hands over the next.
- **Theme:** a burden is what ties people to each other. Every delivery has a reason that starts from something in the game (iron golems, zombie villagers, trail ruins, illagers, piglins, the deep dark, endermen) and a lesson about carrying. The story's reading of that lore is ours, not official.
- **Difficulty** = effort of the easiest route x load. Effort counts distance, climbs (steeper is much worse) and descents. Water near land is easier than walking, open water harder the further out it is, and every change between land and water adds a fixed cost. Legs that are partly by boat are preferred, but some carrying always remains, and a leg never ends in water. The load factor grows with weight and number of parcels. Each delivery is at least 5% harder than the one before.
- Ranks for every three deliveries raise rated weight and stability and teach tool recipes. Frames are given along the way, so the story can be finished without crafting.
- **Tools are handed over before they help:** rope ladders and a road paver at Anselm, bridge kits at Wyke, a zipline at Halden, each just after the rank that teaches them. The leg that follows has a `crossing` (cliff, canyon, drop): it goes where one use of the tool saves at least 15% of the walk and 60 metres of effort, if the land has such a place. The route, and the difficulty, are still those of walking. A ladder counts for cliffs 8 to 24 down, or 12 up, because it only unrolls downwards and two are given.
- Keepers say what a load needs in slots and weight before it's taken on, for the story and for orders.

### Camps, night and names

- Camps are world generation: a structure in every Overworld biome, dressed by a **land** (cloth, wood, shelters, paths, trades and words for names). The road is planned a few legs ahead of anybody, picks generated camps where they suit, and otherwise has one generated where it stops.
- **Night is for the open country.** Monsters don't spawn or hunt in a camp's firelight, and every camp has a bedroll. The offer says when a walk would run into the dark. The player decides.
- Camps grow in three steps with the deliveries they get.
- **Workstations are for everybody.** A crafting table, a furnace and a stew pot from the start, then a smoker and a garden, a stonecutter and a grindstone, and an anvil. A camp that already stands gets them in free space, never in place of anything a player built.
- **Stew** takes the edge off the first days without replacing food: a bowl for each player, in each camp, each day.
- **Regions** of about 640 blocks, camps, villages and keepers are named from patterns of words that belong to the land.

### Camp kit

- For nights between camps: one heavy item that unfolds into a tent, a bedroll, a fire and a crafting table, and folds back into one item. You never settle, so home is something you carry, and its weight is the price.
- It does **not** keep monsters away. Only keepers' camps are safe, so reaching one still matters.
- It only fills empty space, keeps its distance from other players' builds and stays out of keepers' camps. It doesn't use up a land allowance. Everyone can use it, only its owner can take it down, and nothing blows it up.

### Map

- One per player, filled in by walking. It shows what you've explored (land and named regions) and what you've influenced (standing, land, routes, works).
- **Cairns** are waymarks for everyone.

### Outposts and deliveries

- Keepers' camps, on the road or not, plus villages whose bell somebody has used, post delivery orders: cargo, destination, fragility and sometimes a time limit.
- Delivered condition (damage and drops on the way, and for fragile cargo also rain) sets the reward. A covered pack stays dry.
- Delivering to an outpost, or taking the road's cargo from one, links it to your **haul network**: a private locker there, and shipping between lockers. Shipping takes time and never moves the player. Instant shared storage was left out, because it would make carrying pointless.
- **Keepers do the settled work,** since a carrier never settles. Ore, raw food or seeds left with one are smelted, cooked or grown by game time, worked out when somebody asks, so nothing has to stay loaded. The result still has to be fetched and carried. Growing and faster cooking need a camp that has grown, which is one more reason to deliver there.
- **Keepers trade** a few goods of their land for emeralds, in small lots with a daily limit, so what you can buy depends on where you walk.
- **Some keepers ask for things** that nobody has packed yet: ore, crops, wool, hides. It gives ordinary Minecraft a place on the road. Each keeper has a short, fixed list and one open request per player, sized as a detour and not a grind. Pay alternates between frame attachments, which are the player's own, and camp upgrades, which everyone shares.

### Land and standing

- Each outpost covers a square of chunks. Players build there with vanilla blocks, up to a limit.
- Deliveries raise your standing with an outpost. The limit goes up in steps (32, 128, 512, 2048) and disappears at the top.

### Shared structures

- Roads, rope ladders, ziplines and bridges placed with Long Haul tools can be used by anyone and don't count toward the land limit. Travellers can thank the builder, who gets some experience.
- Road pavers take stone from anyone. A finished road speeds travel and steadies balance.

### Hazards (later, ideas to test)

- **Weathering storms:** a weather type that wears down cargo condition and unroofed wooden structures.
- **Cargo raiders** are built: camps along the road that are after your pack, so that a detour, stealth, a toll or a fight become route choices. See [RAIDERS.md](RAIDERS.md).

## Decided

- Minecraft 26.4.1 on Fabric.
- The 27 main slots are the pack. Only as many as the frame holds are usable (configurable).
- Q and E lean while a load is on, and do their vanilla jobs otherwise.

## Open questions

- Multiplayer: does other players' load rendering need throttling for performance?
- Should other dimensions get outposts?
