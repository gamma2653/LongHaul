# CLAUDE.md

Guidance for Claude Code working in this repository.

Long Haul is a Fabric mod for Minecraft Java Edition. Its core idea: your inventory is a visible, weighted load on your back that you have to keep balanced while crossing terrain. A story road of deliveries, and outposts with orders, give you reasons to cross it.

- How the code is laid out, how each part works, and every command: `docs/DEVELOPING.md`, included below. Keep it current.
- The full design: `docs/DESIGN.md`. Read it before starting. Raiders and what was decided about them: `docs/RAIDERS.md`.

@docs/DEVELOPING.md

## What's left

Everything in the design is in place except sleds, carts and storms. Don't start those without the user.

## Decided with the user

Don't change these without asking:

- All 27 main slots are blocked except as pack space. Q and E lean while a load is on and don't drop or open the inventory then. B opens the pack, and the pack screen has a button to the vanilla inventory.
- Players build with vanilla blocks around outposts, with a limit that rises with standing and ends at the top tier.
- The look of the logo and the banners.

## Working here

- **Java 25.** The machine's JDK 17 only launches Gradle. `gradle/gradle-daemon-jvm.properties` makes Gradle download and use its own JDK 25. Don't change the system Java.
- **The showcase world** in `run/saves` is the user's, who plays it. Don't replace it without asking.
- **Two-player, trip and raider-road runs** are for this computer only, not CI.
- Look at new screenshots and pictures before committing them.

## Conventions

- Java, Fabric API, official Mojang mappings.
- Server-authoritative gameplay. The client only renders and sends input.
- Tunable numbers live in a config or data JSON, not hard-coded.
- Player-facing text goes in `assets/longhaul/lang/en_us.json`.
- Keep README.md current: what the mod does and how to install it. It's for players. How to work on the mod goes in `docs/DEVELOPING.md`, and what only concerns Claude goes here.
