# Cargo raiders

What raiders do, and why. The numbers are the defaults of the `raiders` section in `config/longhaul.json`.

## Why

The road has many ways to carry more: frames, attachments, animals, boats, tools. Otherwise only terrain and weather push back. Raiders add somebody who wants what is on your back, and that makes the choice of way matter more. They should feel like sneaking past a guard: tense, but forgiving. Not like a monster that jumps out.

**What they are in the story.** Vesna used to be one: *"You take a thing, and it weighs nothing, because it isn't yours."* Raiders are people who carry only what they took. So they don't kill for loot. They pull it off your back and run.

## Rules

1. **You see them first.** The keeper tells you before you set off, the map marks them, and a camp has tall smoke and a banner. No ambush out of nowhere.
2. **There is always a way round,** and it is never much longer.
3. **They are after the cargo.** Being robbed is a setback you can put right, not a death.
4. **Nothing is gone for good.** What they take lies in their camp until somebody fetches it, and a story delivery can always be packed again.
5. **Firelight is still safe.** They stop at a keeper's camp like any monster.
6. **Your load decides how it goes,** and how you carry it counts for more than how big it is.

## The camp

- Three to five illagers, a banner, a smoking fire and a **stash** chest, beside the road, not on it. One or two have crossbows, and one of those does the talking. The rest have their hands free.
- **Where:** near the middle of a leg, off the route by 24 to 48 blocks, at least 160 from any keeper's camp or possible village. At most one per leg, never before the fifth delivery. Of the legs with room for a camp, 45% get one, which is about one leg in three.
- **The way round** is worked out when the leg is planned: `RoutePlanner` searches again with 56 blocks around the camp closed. If that costs over 25% more effort, there is no camp. The map shows it in green.
- **Beaten camps stay empty** for seven days, for everybody. Whoever has parcels in the stash is told that it's free to fetch them, or when they next join. Then somebody moves in again, when nobody is looking, and keepers and the map warn of them from that day on.

## Four ways past

| Way | What it takes | What it costs |
|---|---|---|
| **Go round** | reading the map | up to 25% more effort |
| **Slip by** | a steady back, a slow step, dusk or rain, no lantern | time, and nerves |
| **Pay the toll** | emeralds: right-click one of them | half of what an order for the same way and load would pay, at least 4. They let you by for 20 minutes, one day |
| **Fight** | a weapon | health, and knocks to your balance |

You can also turn back while they are talking. They let you go.

## Being noticed

Each raider notices you at a distance that depends on what you carry and how. They have to see you, unless your load creaks: that they hear.

`32 blocks x height x light x step x noise`, and never over 48

| Factor | Value |
|---|---|
| Height | 0.75 with an empty back, up to 1.15 at 14 stacks |
| Light | 0.6 at night or in rain, but 1.5 with a pack lantern lit then |
| Step | 0.4 sneaking, 1.3 sprinting |
| Noise | 0.8 with a load that sits still, 1.4 once it creaks (a balance over 0.25), 2 when it is about to go |

So a full redstone frame passes at 12 blocks if its carrier sneaks and keeps it still, and at 18 walking by night. By day it is seen from about 30, and from 48 when it creaks. Animals count with their own height and can't sneak.

While they are busy with somebody who has nothing to take, they pay half as much heed to others.

## How they carry themselves

They talk in the world, in short lines over their heads, while you can still move. There is no dialog screen. Every kind of line has several versions.

| When | What they do |
|---|---|
| Not noticed | arms crossed, idling by the fire |
| They see you | they stop, and their heads follow you |
| *"That looks heavy."* | one steps into your way, leans in with a raised crossbow, and names a price. The others come up behind, fist in hand |
| You pay | the crossbow goes down, and they nod you through |
| You don't | they straighten up, tilt their head and say nothing more. Then the horn |
| They have your things | they run with them on their back, holding the straps |
| Done | arms up, jumping round the fire |

An empty back gets *"Nothing worth taking."* and is left alone.

## Being robbed

- They wait 8 seconds for an answer. Then a horn sounds, and those with free hands run at you. If there are none left, those with crossbows do it. A hit does half a heart, shoves your balance, and takes the **top slot**. A shield stops it. With almost no health left they only shove.
- The thief runs for the stash, slower the heavier it is. Hit them and they drop it.
- **Junk works once.** With dirt or cobblestone on top, the first one throws it away and is annoyed. After that they look for the topmost thing worth having.
- Each takes one slot. Once they have as many as there are hands, the camp is content and leaves you alone for 20 minutes.
- From an animal they take from the heavier side, which can even straighten a lopsided load.
- Hit one of them yourself and it's a fight: crossbows fire, and hits on an empty back hurt more.
- Hotbar, frame and attachments are never taken.

## Stolen, or lost

Raiders take parcels too, of orders and of the story.

- **Stolen.** The journal says how many they have, and the map marks the camp. Parcels take a knock when they are pulled off, then wait in the stash for ever and don't wear out. Fetch them whenever you like. Opening or breaking the stash while they watch starts a chase, also if you paid.
- **Lost.** If fetching them is not an option, go back to the sender of a story delivery and choose *Give up for lost*. They pack it again, in worse condition. The old parcels are void from then on, and vanish from the stash. Nobody packs an order again: that one can only be dropped, in the journal.

There is no timer. The road can never get stuck, and nothing is paid twice.

## What you get for dealing with them

- The stash: your things, whatever other players lost there, the tolls, and a few goods of the land.
- 5 standing with the outposts at both ends of the leg. If you only know one of them, it gets all of it.
- Orders that lead past raiders say so, and pay 25% more.
- An advancement for passing a camp unnoticed with at least eight stacks.

## With others

- One walks ahead without a load and keeps them busy while the other carries.
- A camp belongs to the world. A toll only covers whoever paid.
- What was taken from others is in the stash too, with the owner's name on parcels, so you can bring them back.

## Decided with the user

1. They may take story parcels, since those can be taken back, or given up for lost.
2. They are on in existing worlds, but only on legs planned from then on.
3. They only stand on the story road at first, not between other outposts.
4. There is a toll, but dear enough not to be the easy answer every time.
5. They came before storms, sleds and carts.

## How it is built

- **Vanilla mobs with our own goals:** pillagers and vindicators with an attachment that says which camp they belong to. No new entity type, so removing the mod leaves ordinary illagers.
- `RaiderSites` finds the place, `RaiderStructure` and `RaiderPiece` generate the camp with the world. In land that already exists it is only built where nobody has lived, or there is none.
- `RaiderCamps` is the saved state. What a thief carries is kept there and not on them, so it can't get lost with them. So is who still has to hear that their parcels are in a beaten camp (`untold`).
- `Encounter` is what goes on between a camp and one player at a time. It is forgotten when the server stops. `RaiderGoal` only moves them, and `Manner` is what clients are told: `RaiderLook` turns it into poses.
- On Peaceful nobody mans the camps, so nobody warns of them and orders pay nothing extra.
- Operators can make a camp with `/longhaul raiders place [size]`, and end the nearest with `/longhaul raiders remove`.

## Can the way round be trusted?

Routes are planned from the generator's idea of the land before it exists, which leaves out caves and canyons that are carved later. `runRaiderRoadClientGameTest` compares the two. In three worlds with eight legs each, 15 of 5,260 places on the way were 5 blocks or more lower than planned, in 8 holes, the deepest 18. That is rare enough to walk around, so the planner doesn't look for them.
