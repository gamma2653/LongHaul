package net.longhaul.test;

import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.longhaul.LongHaul;
import net.longhaul.client.screen.MapScreen;
import net.longhaul.client.screen.OutpostScreen;
import net.longhaul.config.LongHaulConfig;
import net.longhaul.config.RaidersConfig;
import net.longhaul.data.Settings;
import net.longhaul.raider.RaiderCamps;
import net.longhaul.raider.RaiderCamps.Camp;
import net.longhaul.raider.RaiderSites;
import net.longhaul.road.Journey;
import net.longhaul.road.Outposts;
import net.longhaul.road.Outposts.Outpost;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/** Plans the road through a normal world with raiders on every leg that has room for them. Not part of CI: its report is in the log. */
@SuppressWarnings("UnstableApiUsage")
public class RaiderRoadClientGameTest implements FabricClientGameTest {
    private static final int STATIONS = 9;
    /** Lower than planned by this much is a hole. */
    private static final int HOLE = 5;
    private static final int LEGS_MEASURED = STATIONS - 1;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!System.getProperty("longhaul.clientTest", "features").equals("raiderRoad")) {
            return; // Another run is doing this one.
        }
        Quiet.mute(context);
        try (TestSingleplayerContext game = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(creator -> {
            creator.setSeed(System.getProperty("longhaul.seed", "longhaul"));
            creator.setWorldType(new WorldCreationUiState.WorldTypeEntry(creator.getSettings().worldgenLoadContext()
                    .lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)));
        }).create()) {
            game.getServer().runCommand("gamemode creative @a");
            game.getServer().runCommand("time set noon");
            game.getServer().runCommand("weather clear");
            game.getServer().runOnServer(s -> {
                everywhere();
                player(s).getAbilities().flying = true;
                player(s).onUpdateAbilities();
                Journey journey = Journey.START;
                for (int i = 0; i < STATIONS - 3; i++) {
                    journey = journey.finishStory(100);
                }
                journey.save(player(s));
            });
            RoadClientGameTest.waitForStations(context, game, STATIONS);

            List<Camp> camps = game.getServer().computeOnServer(s -> RaiderCamps.get(s).all());
            game.getServer().runOnServer(RaiderRoadClientGameTest::report);
            check(camps.size() >= 2, "raiders on two legs or more, but only on " + camps.size());
            for (int i = 0; i < Math.min(3, camps.size()); i++) {
                visit(context, game, camps.get(i), i);
            }
            offer(context, game, camps.getFirst());
            for (int leg = 1; leg <= LEGS_MEASURED; leg++) {
                int to = leg;
                game.getServer().runOnServer(s -> holes(s, to));
            }
        }
    }

    private static void everywhere() {
        Settings old = Settings.server();
        LongHaulConfig c = old.config();
        RaidersConfig r = c.raiders();
        RaidersConfig always = new RaidersConfig(true, 1, 1, r.detour(), r.smallest(), r.largest(), r.sight(), r.patienceSeconds(), r.tollShare(), r.tollLeast(),
                r.passMinutes(), r.quietDays(), r.snatchDamage(), r.fightDamage(), r.orderBonus(), r.standing());
        Settings.setServer(new Settings(new LongHaulConfig(c.blockMainInventory(), c.noFrame(), c.loadTiers(), c.balance(), c.stumble(),
                c.secondsPerRedstone(), c.road(), c.ranks(), c.territory(), c.camps(), c.mapRadius(), c.exposure(), c.campKit(),
                c.keepers(), c.boats(), c.animals(), always),
                old.weights(), old.frames(), old.road(), old.orders(), old.lands(), old.attachments(), old.animals(), old.tack()));
    }

    private static void report(MinecraftServer s) {
        List<Outpost> stations = Outposts.get(s).stations();
        for (int i = 1; i < stations.size(); i++) {
            Outpost to = stations.get(i);
            Camp camp = RaiderCamps.get(s).onLegTo(to.id);
            LongHaul.LOGGER.info("RAIDERS leg {} to {}, {} m, effort {}: {}", i, to.stop, to.route.distance(), to.route.effort(), camp == null ? "none"
                    : "%d of them, %d m along, %.0f m off the road, way round +%d".formatted(camp.size, RaiderSites.along(to.route.path(), camp.pos()),
                            RaiderSites.distance(to.route.path(), camp.pos()), camp.extra));
        }
    }

    private static void visit(ClientGameTestContext context, TestSingleplayerContext game, Camp camp, int i) {
        BlockPos planned = camp.pos();
        game.getServer().runCommand("tp @a %d %d %d 135 30".formatted(planned.getX() + 11, planned.getY() + 9, planned.getZ() + 11));
        for (int t = 0; t < 1200 && !game.getServer().computeOnServer(s -> camp.isOpened() || !RaiderCamps.get(s).all().contains(camp)); t++) {
            context.waitTick();
        }
        check(game.getServer().computeOnServer(s -> camp.isOpened()), "raiders at " + planned.toShortString());
        BlockPos pos = camp.pos();
        LongHaul.LOGGER.info("RAIDERS camp {} planned at {}, stands at {}", i, planned.toShortString(), pos.toShortString());
        game.getServer().runCommand("tp @a %d %d %d 135 30".formatted(pos.getX() + 11, pos.getY() + 9, pos.getZ() + 11));
        context.waitTicks(40);
        game.getConnection().waitForChunksRender();
        context.takeScreenshot("raider-road-camp-" + i);
        check(game.getServer().computeOnServer(s -> camp.crew().size()) == camp.size, "all of them are there");
    }

    /** The keeper before the first camp warns of it, and the map shows it once you've set off. */
    private static void offer(ClientGameTestContext context, TestSingleplayerContext game, Camp camp) {
        int before = game.getServer().computeOnServer(s -> {
            List<Outpost> stations = Outposts.get(s).stations();
            int leg = stations.stream().map(o -> o.id).toList().indexOf(camp.from);
            Journey journey = Journey.START;
            for (int i = 0; i < leg; i++) {
                journey = journey.finishStory(100);
            }
            journey.save(player(s));
            return leg;
        });
        game.getServer().runCommand("gamemode survival @a");
        game.getServer().runCommand("item replace entity @a armor.chest with longhaul:redstone_frame");
        RoadClientGameTest.visit(context, game, before);
        context.getInput().pressKey(o -> o.keyUse);
        context.waitForScreen(OutpostScreen.class);
        context.waitTicks(3);
        while (context.computeOnClient(c -> c.gui.screen().children().stream().anyMatch(w -> w instanceof net.minecraft.client.gui.components.Button b
                && b.getMessage().equals(net.minecraft.network.chat.Component.translatable("button.longhaul.next"))))) {
            context.clickScreenButton("button.longhaul.next");
            context.waitTicks(2);
        }
        context.takeScreenshot("raider-road-offer");
        context.clickScreenButton("button.longhaul.orders");
        context.waitTicks(3);
        context.takeScreenshot("raider-road-orders");
        context.clickScreenButton("button.longhaul.talk");
        context.waitTicks(3);
        context.clickScreenButton("button.longhaul.accept");
        context.waitTicks(10);
        context.setScreen(MapScreen::new);
        context.waitTicks(30);
        for (int i = 0; i < 4; i++) {
            context.runOnClient(c -> c.gui.screen().mouseScrolled(c.gui.screen().width / 2.0, c.gui.screen().height / 2.0, 0, -1));
        }
        context.waitTicks(5);
        context.takeScreenshot("raider-road-map");
        context.setScreen(() -> null);
    }

    /** Walks a leg on paper, and compares what the generator promised with what is there. */
    private static void holes(MinecraftServer s, int leg) {
        ServerLevel level = s.overworld();
        var generator = level.getChunkSource().getGenerator();
        var random = level.getChunkSource().randomState();
        List<BlockPos> path = Outposts.get(s).stations().get(leg).route.path();
        int looked = 0;
        int low = 0;
        int holes = 0;
        int deepest = 0;
        boolean in = false;
        for (int i = 1; i < path.size(); i++) {
            BlockPos from = path.get(i - 1);
            BlockPos to = path.get(i);
            double length = Math.hypot(to.getX() - from.getX(), to.getZ() - from.getZ());
            for (double at = 0; at < length; at += 2) {
                int x = (int) Math.round(from.getX() + (to.getX() - from.getX()) * at / length);
                int z = (int) Math.round(from.getZ() + (to.getZ() - from.getZ()) * at / length);
                int planned = generator.getBaseColumn(x, z, level, random).topBlockY() + 1;
                level.getChunk(x >> 4, z >> 4);
                int real = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                looked++;
                boolean hole = planned - real >= HOLE;
                if (hole) {
                    low++;
                    deepest = Math.max(deepest, planned - real);
                    holes += in ? 0 : 1;
                    if (!in) {
                        LongHaul.LOGGER.info("RAIDERS hole at {} {} {}, planned {}", x, real, z, planned);
                    }
                }
                in = hole;
            }
        }
        LongHaul.LOGGER.info("RAIDERS leg {}: {} places looked at, {} lower than planned, in {} holes, the deepest {}", leg, looked, low, holes, deepest);
    }

    private static ServerPlayer player(MinecraftServer server) {
        return server.getPlayerList().getPlayers().getFirst();
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError("Expected: " + what);
        }
    }
}
