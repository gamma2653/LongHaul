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

### Balance

- A balance value from -1 (falling left) to +1 (falling right), with 0 steady. Also forward/back if it feels good in testing.
- Pushed by: slope under the player, moving water, taking damage, sharp turns at speed, and load height times instability.
- Pulled back by the lean keys (default Q/E while carrying a load, rebindable) and by standing still.
- Past the threshold the player stumbles: the top 1–3 slots drop as item entities with a small scatter. Fragile items (glass, eggs, potions) may break.
- A HUD arc shows balance only when it isn't near 0.

### Frames

| Frame | Recipe idea | Height | Weight rating | Stability |
|---|---|---|---|---|
| Sack | leather and string | 4 | low | low |
| Wooden frame | sticks, planks, leather | 8 | medium | medium |
| Reinforced frame | iron and wooden frame | 12 | high | medium |
| Redstone frame | reinforced frame, redstone, pistons | 14 | high | auto-steadies slowly while powered (fuel: redstone dust) |

Worn in the chest slot by default. Armor conflicts to be decided in testing (maybe frames give a little armor).

### Haul helpers (later)

- **Drag sled:** an entity you hitch to and drag. Big capacity, slow, bad on stairs.
- **Pack animals:** llamas, mules and donkeys get a load you can see and a balance of their own.
- **Carts:** wheeled cargo for flat roads.

### Outposts and deliveries (later)

- New outpost structures in the world, plus villages, post delivery orders: items, quantity, destination, fragility, time limit (optional).
- Delivered condition (damage taken on the way) sets the reward.
- Linking an outpost (first finished delivery) adds it to your **haul network**: shared storage between linked outposts, cargo transfer between them (not the player), new frame and tool recipes.

### Shared structures (later, servers)

- Roads, ladders, ropes, ziplines and bridges placed with Long Haul tools are registered as shared. Other players can use them and give a thumbs-up, and the builder gets a small reward.
- Road paver blocks take material contributions from anyone. A finished road segment speeds travel and steadies balance.

### Hazards (later, ideas to test)

- **Weathering storms:** a weather type that wears down cargo condition and unroofed wooden structures.
- **Cargo raiders:** illager variant camps along routes that target your pack, so stealth or fighting become route choices.

## Open questions

- Minecraft version and loader (Fabric assumed).
- Keep the 27 main slots as a small belt or remove them completely?
- Lean key defaults (Q is drop item in vanilla).
- Multiplayer: does other players' load rendering need throttling for performance?
