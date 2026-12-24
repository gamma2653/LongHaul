# Cargo raiders (proposal)

Status: a design to decide on. Nothing here is built. The open decisions are at the end.

## Why

The road has many ways to carry more: frames, attachments, animals, boats, tools. Only terrain and weather push back. Raiders add somebody who wants what is on your back, and that makes the choice of way matter more. They should feel like a toll on a bad road, not like a monster that jumps out.

**What they are in the story.** Vesna used to be one: *"You take a thing, and it weighs nothing, because it isn't yours."* Raiders are people who carry only what they took. So they don't kill for loot. They pull it off your back and run.

## Rules it has to keep

1. **You see them first.** A camp has smoke and a banner, and the map marks it once you've seen it. No ambush out of nowhere.
2. **There is always a way round,** and it is never much longer.
3. **They are after the cargo.** Being robbed is a setback you can put right, not a death.
4. **Nothing is gone for good.** What they take lies in their camp until somebody fetches it.
5. **Firelight is still safe.** They stop at a keeper's camp like any monster.
6. **Your load decides how it goes.** A small, steady load slips past. A tall, creaking one doesn't.

## The camp

- Three to five illagers, a banner, a fire and a **stash** chest, beside the road, not on it.
- **Where:** near the middle of a leg, off the route by 24 to 48 blocks, at least 160 from any keeper's camp or village bell. At most one per leg, on about one leg in three, never before the fifth delivery.
- **The way round** is checked when the leg is planned: `RoutePlanner` searches again with the camp's surroundings closed. If that costs over 25% more effort, there's no camp.
- **Beaten camps stay empty** for seven days, for everybody. Then somebody may move in again.

## Four ways past

| Way | What it takes | What it costs |
|---|---|---|
| **Go round** | reading the map | up to 25% more effort |
| **Slip by** | a low load, a steady back, dusk or rain, no lantern | time, and nerves |
| **Pay the toll** | emeralds, handed to the one at the banner | about a third of an order's pay. They let you by for the day |
| **Fight** | a weapon, and putting your load down first | health, and knocks to your balance |

## Being noticed

Each raider notices you at a distance that depends on what you carry:

`24 blocks x height x light x step x noise`

| Factor | Value |
|---|---|
| Height | 0.5 with an empty back, up to 1.5 at 14 stacks |
| Light | 0.6 at night or in rain, but 1.5 with a pack lantern lit |
| Step | 0.4 sneaking, 1.3 sprinting |
| Noise | 1.5 while the load creaks (a balance over 0.25) |

So a sneaking carrier with four stacks at night passes at 5 blocks, and a sprinting one with a full redstone frame by day is seen from over 40. Animals count with their own height and can't sneak. A horn sounds when you're noticed, which leaves you a few seconds to turn back, lean, or drop your load.

## Being robbed

- A **snatcher** runs at you. Its hit does half a heart, shoves your balance like any hit, and takes the **top slot**.
- It then runs for the stash with it, slower the heavier it is, and carries it on its back where you can see it. Hit it and it drops the stack.
- Each snatcher takes one slot. Once they have as many as there are snatchers, the camp is content and leaves you alone for the day.
- From an animal they take from the heavier side, which can even straighten a lopsided load.
- Parcels lose condition as in a fall, wait in the stash for ever, and never wear out there. Asking the sender to make the delivery up again still works too.
- Hotbar, frame and attachments are never taken.

## What you get for dealing with them

- The stash: your things, whatever other players lost there, and a few goods of the land.
- Standing with the outposts at both ends of the leg.
- Orders past a raider camp say so, and pay 25% more.
- An advancement for passing a camp unnoticed with at least eight stacks.

## With others

- One walks ahead without a load and keeps them busy while the other carries.
- A camp belongs to the world. A toll only covers whoever paid.
- What was taken from others is in the stash too, with the owner's name on parcels, so you can bring them back.

## How it fits the code

- **Vanilla mobs with our own goals,** as with keepers: pillagers and vindicators with an attachment that says which camp they belong to. No new entity type, so removing the mod leaves ordinary illagers.
- **Structure:** a second one next to `CampStructure`, planned with the leg before its land is generated. In land that already exists there's none at first.
- **State** in a `RaiderCamps` saved data: place, stash, beaten until, who has paid. Like `Minding`, it's worked out from the game time and doesn't tick.
- **Reused:** `Stumble` for taking the top slot, `Parcel.wear`, `BalanceSystem` for the shove, the back-load layer for what a snatcher carries, `SafeCamps` for where they stop, `Creaking` for noise.
- **Config:** a `raiders` section with everything above, and `enabled`. On peaceful there are none.

## In what order

Each step can be played by itself.

1. Camps in the world, on the map and in the offer, with the way round. They only stand there.
2. Noticing: the distances, the horn, and giving chase.
3. Snatching, the stash and getting things back.
4. The toll, standing, and better pay for orders.
5. Animals, other players, and play-throughs with two clients.

## To decide

1. **May they take story parcels?** Suggested: yes. The stash keeps them, and the stakes are the point.
2. **On by default in existing worlds?** Suggested: yes, but only on legs that are planned from then on.
3. **Do they only stand on the road, or also between other outposts?** Suggested: the road first. Orders between other outposts have no route until they are taken, so camps there would be placed differently.
4. **Is a toll in the spirit of the mod?** Suggested: yes. It gives emeralds a use on the road, and lets people who don't want to fight choose something other than a detour.
5. **Do they come before storms, sleds and carts?** Suggested: yes. Those add to carrying, and this gives it something to be careful about.
