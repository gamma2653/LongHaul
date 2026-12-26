package net.longhaul.test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.longhaul.LongHaul;
import net.longhaul.road.Journey;
import net.longhaul.road.Outposts;
import net.longhaul.works.ModBlocks;
import net.longhaul.works.Ziplines;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Not a test: builds the world "Long Haul Showcase", with a tour of the mod's features as a datapack in it. Every stop hands out a
 * fresh kit and resets itself, and the menu is in the pause menu. It ends by visiting every stop and taking a screenshot of it.
 */
@SuppressWarnings("UnstableApiUsage")
public class ShowcaseWorld implements FabricClientGameTest {
    private static final int REACH = 110;
    private static final String FULL = "iron_block 40|oak_log 32|barrel 4|hay_block 8|white_wool 20|lantern 2";

    private record Stop(String title, String tip, List<String> commands) {
    }

    private ClientGameTestContext context;
    private TestSingleplayerContext game;
    private final List<Stop> stops = new ArrayList<>();
    private final List<String> forced = new ArrayList<>();

    @Override
    public void runTest(ClientGameTestContext testContext) {
        if (!System.getProperty("longhaul.clientTest", "").equals("showcase")) {
            return;
        }
        Quiet.mute(testContext);
        context = testContext;
        TestWorldSave save;
        try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(creator -> {
            creator.setName("Long Haul Showcase");
            creator.setSeed("longhaul");
            creator.setAllowCommands(true);
            creator.setWorldType(new WorldCreationUiState.WorldTypeEntry(creator.getSettings().worldgenLoadContext()
                    .lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)));
        }).create()) {
            game = world;
            for (String c : List.of("difficulty easy", "gamerule advance_time false", "gamerule advance_weather false", "gamerule spawn_monsters false",
                    "gamerule spawn_patrols false", "gamerule spawn_phantoms false", "gamerule spawn_wandering_traders false", "gamerule keep_inventory true",
                    "gamerule send_command_feedback false", "weather clear", "time set noon", "gamemode survival @a")) {
                command(c);
            }
            context.waitFor(c -> c.player.hasAttached(Journey.WAYMARK), 600);
            RoadClientGameTest.waitForStations(context, game, 3);
            build();
            Path pack = game.getServer().computeOnServer(s -> s.getWorldPath(LevelResource.DATAPACK_DIR)).resolve("tour");
            write(pack);
            visit(0);
            save = world.getWorldSave();
        }
        try (TestSingleplayerContext world = save.open()) {
            game = world;
            context.waitTicks(100);
            context.takeScreenshot("tour-welcome");
            context.setScreen(() -> null);
            for (int i = 1; i <= stops.size(); i++) {
                command("scoreboard players set @a tour " + i);
                context.waitTicks(160);
                context.takeScreenshot("tour-" + i);
                int n = i;
                game.getServer().runOnServer(s -> LongHaul.LOGGER.info("TOUR {} at {}, score {}, pack {}", n, player(s).blockPosition(),
                        player(s).getVehicle(), net.longhaul.pack.PackLoad.of(player(s)).height()));
            }
            // Twice over, to see that everything can be shown again.
            command("scoreboard players set @a tour 10");
            context.waitTicks(100);
            context.takeScreenshot("tour-10-again");
            int crew = game.getServer().computeOnServer(s -> {
                var camp = net.longhaul.raider.RaiderCamps.get(s).nearest(player(s).blockPosition(), 64);
                return camp == null ? 0 : net.longhaul.raider.RaiderSystem.crew(s.overworld(), camp).size();
            });
            if (crew != 4) {
                throw new AssertionError("raiders there: " + crew);
            }
            command("scoreboard players set @a tour 1");
            context.waitTicks(60);
            command("clear @a");
            command("tag @a remove toured");
        }
    }

    private void build() {
        visit(0);
        BlockPos maren = onServer(l -> Outposts.get(l.getServer()).stations().get(0).pos());
        stop("The road begins", "Right-click Maren to hear the story and take the first delivery. J opens the journal, M the map.", "noon",
                at(maren.getX() + 0.5, maren.getY(), maren.getZ() + 2.7, 180, 15));

        goTo(Biomes.MEADOW);
        BlockPos hill = new BlockPos(-376, 111, -1044);
        List<String> pack = new ArrayList<>(List.of(at(hill.getX() + 0.5, hill.getY(), hill.getZ() + 0.5, 0, 12)));
        pack.addAll(kit("reinforced_frame", FULL));
        stop("Pack and balance", "Walk across the slope and lean with Q and E. B opens the pack, F5 shows the load. Let it tip over once.", "noon", pack);

        List<String> gear = new ArrayList<>(List.of(at(hill.getX() + 0.5, hill.getY(), hill.getZ() + 0.5, 90, 5)));
        gear.addAll(kit("redstone_frame[longhaul:attachments=[{slot:0,item:{id:\"longhaul:wind_vent\"}},{slot:1,item:{id:\"longhaul:pack_lantern\"}}]]",
                "wind_charge 64|oak_log 16|redstone 16|white_wool 8"));
        for (String item : List.of("spring", "rain_cover", "side_pouch", "crafting_board", "pack_furnace")) {
            gear.add("give @s longhaul:" + item);
        }
        stop("Attachments", "Press V: the wind vent blows you forward and up. The pack lantern lights your way. Swap in the others with B.", "midnight", gear);

        goTo(Biomes.SUNFLOWER_PLAINS);
        BlockPos plain = flat(14);
        clear(plain, 10);
        force(plain, 1);
        List<String> road = new ArrayList<>(cleared(plain, 10));
        road.addAll(List.of(at(plain.getX() + 0.5, plain.getY(), plain.getZ() + 0.5, 0, 25)));
        road.addAll(kit("wooden_frame", "oak_log 32|barrel 2|hay_block 4"));
        road.addAll(List.of("give @s longhaul:road_paver", "give @s cobblestone 64", "give @s longhaul:camp_kit", "give @s longhaul:cairn 2"));
        stop("Road and camp kit", "Use the cobblestone on the placed paver to lay road. Pitch the camp kit on the ground; sneak and use it to pack it up.", "noon", road);

        bridge();
        ladder();
        zipline();
        boat();

        BlockPos field = plain;
        String logs = "{Slot:%db,id:\"minecraft:%s\",count:%d}";
        List<String> items = new ArrayList<>();
        String[] load = {"oak_log", "hay_block", "white_wool", "barrel"};
        for (int slot = 0; slot < 14; slot++) {
            items.add(logs.formatted(slot, load[slot % 4], slot % 4 == 3 ? 6 : 24));
        }
        List<String> animals = new ArrayList<>(List.of(at(field.getX() + 0.5, field.getY(), field.getZ() + 0.5, 0, 12)));
        animals.addAll(kit("wooden_frame", "oak_log 16|white_wool 16"));
        animals.add("summon donkey %d %d %d {Tags:[\"tour\"],Tame:1b,ChestedHorse:1b,equipment:{saddle:{id:\"minecraft:saddle\"}},Items:[%s],\"fabric:attachments\":{\"longhaul:tack\":[{id:\"longhaul:sturdy_pack_saddle\",count:1},{id:\"longhaul:pack_sheet\",count:1}]}}"
                .formatted(field.getX() - 1, field.getY(), field.getZ() + 4, String.join(",", items)));
        animals.add("summon llama %d %d %d {Tags:[\"tour\"],Tame:1b,ChestedHorse:1b,Strength:5,Variant:1,Items:[%s]}"
                .formatted(field.getX() + 2, field.getY(), field.getZ() + 4, String.join(",", items)));
        for (String kind : List.of("donkey", "llama")) {
            animals.add("data modify entity @e[type=%s,tag=tour,limit=1] leash.UUID set from entity @s UUID".formatted(kind));
        }
        animals.addAll(List.of("give @s lead 2", "give @s hay_block 8", "give @s longhaul:trail_harness", "give @s shears"));
        stop("Pack animals", "You lead a donkey and a llama. Sneak and use one to open its chests, or ride the donkey. Pile one side high and it tips.", "noon", animals);

        goTo(Biomes.PLAINS);
        BlockPos camp = flat(14);
        clear(camp, 11);
        force(camp, 2);
        List<String> raiders = new ArrayList<>();
        raiders.add("execute positioned %d %d %d run longhaul raiders remove".formatted(camp.getX(), camp.getY(), camp.getZ()));
        raiders.addAll(cleared(camp, 10));
        raiders.add("execute positioned %d %d %d run kill @e[type=item,distance=..60]".formatted(camp.getX(), camp.getY(), camp.getZ()));
        raiders.add("execute positioned %d %d %d run longhaul raiders place 4".formatted(camp.getX(), camp.getY(), camp.getZ()));
        int start = onServer(l -> ground(l, camp.getX(), camp.getZ() + 38));
        raiders.add(at(camp.getX() + 0.5, start, camp.getZ() + 38.5, 180, 3));
        raiders.addAll(kit("reinforced_frame", FULL));
        raiders.addAll(List.of("give @s emerald 64", "give @s iron_sword", "give @s shield", "give @s bow", "give @s arrow 32"));
        stop("Raiders", "Walk up to the camp. Right-click to pay their price, or wait and be robbed. Hit the thief and they drop it. Sneak to slip by.", "noon", raiders);

        context.runOnClient(c -> c.options.renderDistance().set(6));
        command("gamemode survival @a");
        visit(1);
        for (int i = 0; i < 3; i++) {
            game.getServer().runOnServer(s -> Outposts.get(s).promote(Outposts.get(s).stations().get(1)));
            context.waitTicks(60);
        }
        visit(1);
        game.getServer().runOnServer(s -> {
            ServerPlayer player = player(s);
            int id = Outposts.get(s).stations().get(1).id;
            Map<Integer, Integer> standing = new HashMap<>();
            standing.put(id, 60);
            standing.put(Outposts.get(s).stations().get(0).id, 10);
            Journey j = Journey.of(player);
            new Journey(j.done(), j.story(), j.order(), standing, j.runs(), j.orders()).save(player);
        });
        BlockPos grown = onServer(l -> Outposts.get(l.getServer()).stations().get(1).pos());
        List<String> village = new ArrayList<>(List.of(at(grown.getX() + 0.5, grown.getY(), grown.getZ() + 2.7, 180, 10)));
        village.addAll(kit("reinforced_frame", "oak_log 16|white_wool 8"));
        village.addAll(List.of("give @s emerald 32", "give @s raw_iron 32", "give @s beef 16", "give @s wheat_seeds 16"));
        stop("A grown camp", "Right-click the keeper: orders, your locker, things to sell, and ore or food to mind for you. Monsters stay out of the firelight.", "12900", village);
    }

    private void visit(int station) {
        BlockPos planned = onServer(l -> Outposts.get(l.getServer()).stations().get(station).pos());
        command("effect give @a minecraft:slow_falling 60 0 true");
        command("tp @a %d %d %d".formatted(planned.getX(), planned.getY() + 20, planned.getZ()));
        for (int i = 0; i < 90 && onServer(l -> Outposts.get(l.getServer()).stations().get(station).keeper() == null); i++) {
            context.waitTicks(10);
        }
        if (onServer(l -> Outposts.get(l.getServer()).stations().get(station).keeper() == null)) {
            throw new AssertionError("nobody at station " + station);
        }
        BlockPos pos = onServer(l -> Outposts.get(l.getServer()).stations().get(station).pos());
        command("effect clear @a");
        command(at(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2.7, 180, 15).replace("@s", "@a"));
        context.waitTicks(60);
    }

    private void bridge() {
        goTo(Biomes.ERODED_BADLANDS);
        for (Direction ahead : List.of(Direction.NORTH, Direction.EAST)) {
            BlockPos bank = search((level, p) -> {
                int depth = 0;
                for (int i = 1; i <= 31; i++) {
                    BlockPos q = p.relative(ahead, i);
                    int y = top(level, q.getX(), q.getZ());
                    if (y >= p.getY()) {
                        return y == p.getY() && i >= 12 && depth / i >= 7 && net.longhaul.works.BridgeKitItem.gap(level, p.below(), ahead) > 8 ? depth : -1;
                    }
                    depth += Math.min(p.getY() - y, 30);
                }
                return -1;
            });
            if (bank == null) {
                continue;
            }
            BlockPos far = bank.below().relative(ahead, 32);
            Direction side = ahead.getClockWise();
            BlockPos a = bank.below().relative(side, -2);
            BlockPos b = far.relative(side, 2);
            List<String> c = new ArrayList<>();
            force(bank, 1);
            force(far, 1);
            c.add("fill %d %d %d %d %d %d air replace longhaul:bridge_deck".formatted(a.getX(), a.getY(), a.getZ(), b.getX(), b.getY(), b.getZ()));
            c.add(at(bank.getX() + 0.5, bank.getY(), bank.getZ() + 0.5, ahead.toYRot(), 60));
            c.addAll(kit("wooden_frame", "oak_log 32|barrel 2|hay_block 4"));
            c.add("give @s longhaul:bridge_kit 4");
            stop("Bridge kit", "Use the bridge kit on the block you stand on, facing the far side. It reaches across at once.", "noon", c);
            return;
        }
        throw new AssertionError("no canyon");
    }

    private void ladder() {
        goTo(Biomes.STONY_SHORE);
        for (Direction out : List.of(Direction.EAST, Direction.SOUTH, Direction.NORTH, Direction.WEST)) {
            BlockPos edge = search((level, p) -> {
                BlockPos over = p.relative(out);
                int drop = p.getY() - top(level, over.getX(), over.getZ());
                for (int i = 2; i <= 6; i++) {
                    if (top(level, p.relative(out, i).getX(), p.relative(out, i).getZ()) > p.getY() - 7) {
                        return -1;
                    }
                }
                return drop < 8 ? -1 : Math.min(drop, 24);
            });
            if (edge == null) {
                continue;
            }
            BlockPos foot = edge.relative(out);
            force(edge, 1);
            List<String> c = new ArrayList<>();
            c.add("fill %d %d %d %d %d %d air replace longhaul:rope_ladder".formatted(foot.getX(), edge.getY() - 26, foot.getZ(), foot.getX(), edge.getY(), foot.getZ()));
            c.add(at(edge.getX() + 0.5, edge.getY(), edge.getZ() + 0.5, out.toYRot(), 60));
            c.addAll(kit("wooden_frame", "oak_log 32|barrel 2|hay_block 4"));
            c.add("give @s longhaul:rope_ladder 2");
            stop("Rope ladder", "Use the rope ladder on the edge of the cliff and it unrolls to the bottom. You can climb it under any load.", "noon", c);
            return;
        }
        throw new AssertionError("no cliff");
    }

    private void zipline() {
        goTo(Biomes.CHERRY_GROVE);
        BlockPos high = new BlockPos(370, 92, -1726);
        BlockPos low = onServer(l -> new BlockPos(high.getX() + 20, ground(l, high.getX() + 20, high.getZ() + 70), high.getZ() + 70));
        boolean tied = game.getServer().computeOnServer(s -> {
            ServerLevel level = s.overworld();
            // Something to stand on beside the upper end.
            for (int x = -2; x <= 2; x++) {
                for (int z = -3; z <= 0; z++) {
                    BlockPos p = high.offset(x, -1, z);
                    for (int d = 0; d < 12 && level.getBlockState(p.below(d)).canBeReplaced(); d++) {
                        level.setBlockAndUpdate(p.below(d), d == 0 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.STONE.defaultBlockState());
                    }
                    for (int up = 0; up < 4; up++) {
                        level.setBlockAndUpdate(high.offset(x, up, z), Blocks.AIR.defaultBlockState());
                    }
                }
            }
            level.setBlockAndUpdate(high, ModBlocks.ZIPLINE_ANCHOR.defaultBlockState());
            level.setBlockAndUpdate(low, ModBlocks.ZIPLINE_ANCHOR.defaultBlockState());
            ItemStack leads = new ItemStack(Items.LEAD, 2);
            return !Ziplines.tie(player(s), high, leads) && Ziplines.tie(player(s), low, leads);
        });
        if (!tied) {
            throw new AssertionError("no zipline");
        }
        List<String> c = new ArrayList<>(List.of(at(high.getX() + 0.5, high.getY(), high.getZ() - 1.2, -16, 35)));
        c.addAll(kit("reinforced_frame", FULL));
        c.addAll(List.of("give @s longhaul:zipline_anchor 2", "give @s lead 2"));
        stop("Zipline", "Right-click the anchor with an empty hand (slot 9) to ride down through the cherry grove. Two anchors and a lead make another.", "noon", c);
    }

    private void boat() {
        goTo(Biomes.OCEAN);
        BlockPos water = search((level, p) -> 0, (level, p) -> {
            if (!level.getBlockState(p.below()).is(Blocks.WATER)) {
                return -1;
            }
            int wet = 1;
            for (int far = 8; far <= 56; far += 8) {
                for (int turn = 0; turn < 8; turn++) {
                    BlockPos q = p.offset((int) (Math.cos(turn * Math.PI / 4) * far), -1, (int) (Math.sin(turn * Math.PI / 4) * far));
                    wet += level.getBlockState(q).is(Blocks.WATER) ? 1 : 0;
                }
            }
            return wet;
        });
        force(water, 1);
        List<String> c = new ArrayList<>(List.of(at(water.getX() + 0.5, water.getY(), water.getZ() + 0.5, 0, 10)));
        c.addAll(kit("wooden_frame", "oak_log 32|barrel 2|hay_block 4|white_wool 16"));
        c.add("summon oak_boat %d.5 %d %d.5 {Tags:[\"tour\"]}".formatted(water.getX(), water.getY(), water.getZ()));
        c.add("ride @s mount @e[type=oak_boat,tag=tour,limit=1]");
        c.add("weather rain");
        stop("Boats and waves", "Row out: the load slows you, and waves and sharp turns rock it. Lean with Q and E. Overload the boat and it sinks.", "noon", c);
    }

    // The tour.

    private void stop(String title, String tip, String time, String... commands) {
        stop(title, tip, time, List.of(commands));
    }

    private void stop(String title, String tip, String time, List<String> commands) {
        List<String> all = new ArrayList<>(List.of("time set " + time));
        all.addAll(commands);
        stops.add(new Stop(title, tip, all));
        LongHaul.LOGGER.info("TOUR built {}", title);
    }

    private static String at(double x, double y, double z, float yaw, float pitch) {
        return "tp @s %.1f %.0f %.1f %.0f %.0f".formatted(x, y, z, yaw, pitch);
    }

    private static List<String> kit(String frame, String load) {
        List<String> out = new ArrayList<>(List.of("item replace entity @s armor.chest with longhaul:" + frame));
        String[] parts = load.split("\\|");
        for (int i = 0; i < parts.length; i++) {
            out.add("item replace entity @s inventory." + i + " with minecraft:" + parts[i]);
        }
        return out;
    }

    private void force(BlockPos at, int chunks) {
        int r = chunks * 16;
        forced.add("forceload add %d %d %d %d".formatted(at.getX() - r, at.getZ() - r, at.getX() + r, at.getZ() + r));
    }

    private static List<String> cleared(BlockPos at, int r) {
        return List.of("fill %d %d %d %d %d %d air".formatted(at.getX() - r, at.getY(), at.getZ() - r, at.getX() + r, at.getY() + 14, at.getZ() + r),
                "fill %d %d %d %d %d %d dirt".formatted(at.getX() - r, at.getY() - 3, at.getZ() - r, at.getX() + r, at.getY() - 2, at.getZ() + r),
                "fill %d %d %d %d %d %d grass_block".formatted(at.getX() - r, at.getY() - 1, at.getZ() - r, at.getX() + r, at.getY() - 1, at.getZ() + r));
    }

    private void clear(BlockPos at, int r) {
        cleared(at, r).forEach(this::command);
    }

    private void write(Path pack) {
        try {
            Path functions = pack.resolve("data/tour/function");
            Files.createDirectories(functions);
            Files.createDirectories(pack.resolve("data/tour/dialog"));
            Files.createDirectories(pack.resolve("data/minecraft/tags/function"));
            Files.createDirectories(pack.resolve("data/minecraft/tags/dialog"));
            Files.writeString(pack.resolve("pack.mcmeta"), "{\"pack\":{\"description\":\"Long Haul tour\",\"min_format\":129,\"max_format\":129}}");
            Files.writeString(pack.resolve("data/minecraft/tags/function/tick.json"), "{\"values\":[\"tour:tick\"]}");
            Files.writeString(pack.resolve("data/minecraft/tags/function/load.json"), "{\"values\":[\"tour:load\"]}");
            Files.writeString(pack.resolve("data/minecraft/tags/dialog/pause_screen_additions.json"), "{\"values\":[\"tour:menu\"]}");
            Files.writeString(functions.resolve("load.mcfunction"), "scoreboard objectives add tour trigger\n" + String.join("\n", forced) + "\n");
            StringBuilder tick = new StringBuilder("scoreboard players enable @a tour\n"
                    + "execute as @a[tag=!toured] at @s run function tour:welcome\n"
                    + "execute as @a[scores={tour=99}] at @s run function tour:menu\n");
            StringBuilder buttons = new StringBuilder();
            for (int i = 1; i <= stops.size(); i++) {
                Stop stop = stops.get(i - 1);
                tick.append("execute as @a[scores={tour=%d}] at @s run function tour:stop_%d\n".formatted(i, i));
                buttons.append(i > 1 ? "," : "").append(button(i + ". " + stop.title, stop.tip, i));
                int next = i % stops.size() + 1;
                String text = String.join("\n", "scoreboard players set @s tour 0", "ride @s dismount", "gamemode survival @s", "clear @s", "effect clear @s",
                        "effect give @s instant_health 1 4 true", "effect give @s saturation 1 9 true", "weather clear",
                        "kill @e[tag=tour]", "kill @e[type=item]", String.join("\n", stop.commands), "kill @e[type=item]",
                        "title @s times 5 50 15", "title @s subtitle \"\"", "title @s title {text:\"%s\",color:\"gold\"}".formatted(stop.title),
                        "tellraw @s [\"\\n\",{text:\"%d. %s\",color:\"gold\",bold:true},\"\\n\",{text:\"%s\"},\"\\n\",%s,\"  \",%s,\"  \",%s]".formatted(i, stop.title, stop.tip,
                                link("[Again]", i), link("[Next: " + stops.get(next - 1).title + "]", next), link("[Menu]", 99)), "");
                Files.writeString(functions.resolve("stop_" + i + ".mcfunction"), text);
            }
            Files.writeString(functions.resolve("tick.mcfunction"), tick);
            Files.writeString(functions.resolve("menu.mcfunction"), "scoreboard players set @s tour 0\ndialog show @s tour:menu\n");
            Files.writeString(functions.resolve("welcome.mcfunction"), "tag @s add toured\nfunction tour:menu\n"
                    + "tellraw @s [{text:\"Long Haul tour. \",color:\"gold\"},%s,{text:\" It is also in the pause menu (Esc).\"}]\n".formatted(link("[Menu]", 99)));
            Files.writeString(pack.resolve("data/tour/dialog/menu.json"), ("{\"type\":\"minecraft:multi_action\",\"title\":\"Long Haul\",\"external_title\":\"Long Haul tour\","
                    + "\"body\":{\"type\":\"minecraft:plain_message\",\"width\":300,\"contents\":\"Pick something to show. Each stop hands you a fresh kit and resets itself, so what you carry is cleared.\"},"
                    + "\"columns\":2,\"actions\":[%s],\"exit_action\":{\"label\":\"Close\"}}").formatted(buttons));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String link(String text, int stop) {
        return "{text:\"%s\",color:\"aqua\",underlined:true,click_event:{action:\"run_command\",command:\"trigger tour set %d\"}}".formatted(text, stop);
    }

    private static String button(String label, String tip, int stop) {
        return "{\"label\":\"%s\",\"tooltip\":\"%s\",\"width\":150,\"action\":{\"type\":\"minecraft:run_command\",\"command\":\"trigger tour set %d\"}}".formatted(label, tip, stop);
    }

    // Finding places.

    private interface Score {
        int of(ServerLevel level, BlockPos feet);
    }

    private void command(String command) {
        game.getServer().runCommand(command);
    }

    private <T> T onServer(Function<ServerLevel, T> what) {
        return game.getServer().computeOnServer(s -> what.apply(s.overworld()));
    }

    private static ServerPlayer player(net.minecraft.server.MinecraftServer s) {
        return s.getPlayerList().getPlayers().getFirst();
    }

    private void goTo(ResourceKey<Biome> biome) {
        BlockPos at = onServer(l -> {
            var found = l.findClosestBiome3d(b -> b.is(biome), new BlockPos(0, 90, 0), 6400, 32, 64);
            return found == null ? null : found.getFirst();
        });
        if (at == null) {
            throw new AssertionError("no " + biome);
        }
        command("gamemode spectator @a");
        command("tp @a %d 200 %d".formatted(at.getX(), at.getZ()));
        context.runOnClient(c -> c.options.renderDistance().set(12));
        context.waitTicks(20);
        for (int i = 0; i < 90 && !onServer(l -> loadedAround(l, at)); i++) {
            context.waitTicks(10);
        }
    }

    private static boolean loadedAround(ServerLevel level, BlockPos at) {
        for (int turn = 0; turn < 360; turn += 10) {
            for (int far = 40; far <= 168; far += 32) {
                if (!level.hasChunk((int) (at.getX() + Math.cos(Math.toRadians(turn)) * far) >> 4, (int) (at.getZ() + Math.sin(Math.toRadians(turn)) * far) >> 4)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** The most level open ground around. */
    private BlockPos flat(int r) {
        BlockPos best = search((level, p) -> {
            int uneven = 0;
            for (int x = -r; x <= r; x += 4) {
                for (int z = -r; z <= r + 26; z += 4) {
                    int px = p.getX() + x;
                    int pz = p.getZ() + z;
                    uneven += Math.abs(ground(level, px, pz) - p.getY()) + (top(level, px, pz) - ground(level, px, pz) > 1 ? 4 : 0)
                            + (level.getFluidState(new BlockPos(px, ground(level, px, pz) - 1, pz)).isEmpty() ? 0 : 60);
                }
            }
            return Math.max(1, 5000 - uneven);
        });
        if (best == null) {
            throw new AssertionError("nothing flat");
        }
        return best;
    }

    private BlockPos search(Score score) {
        return search((level, p) -> clear(level, p.getX(), p.getZ()) && level.getFluidState(p.below()).isEmpty() ? 0 : -1, score);
    }

    private BlockPos search(Score usable, Score score) {
        return onServer(level -> {
            BlockPos centre = level.players().getFirst().blockPosition();
            BlockPos best = null;
            int bestScore = 0;
            for (int x = -REACH; x <= REACH; x += 2) {
                for (int z = -REACH; z <= REACH; z += 2) {
                    BlockPos p = new BlockPos(centre.getX() + x, ground(level, centre.getX() + x, centre.getZ() + z), centre.getZ() + z);
                    if (usable.of(level, p) < 0) {
                        continue;
                    }
                    int s = score.of(level, p);
                    if (s > bestScore) {
                        bestScore = s;
                        best = p;
                    }
                }
            }
            LongHaul.LOGGER.info("TOUR spot {} scores {}", best, bestScore);
            return best;
        });
    }

    private static int ground(ServerLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    }

    private static int top(ServerLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
    }

    private static boolean clear(ServerLevel level, int x, int z) {
        int y = ground(level, x, z);
        return top(level, x, z) == y && level.getBlockState(new BlockPos(x, y - 1, z)).isSolidRender();
    }
}
