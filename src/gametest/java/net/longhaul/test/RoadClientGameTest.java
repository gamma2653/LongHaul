package net.longhaul.test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.longhaul.LongHaul;
import net.longhaul.camp.CampSites;
import net.longhaul.client.PackKeys;
import net.longhaul.client.map.MapTiles;
import net.longhaul.client.screen.JournalScreen;
import net.longhaul.client.screen.MapScreen;
import net.longhaul.client.screen.OutpostScreen;
import net.longhaul.data.Settings;
import net.longhaul.item.ModItems;
import net.longhaul.map.MapView;
import net.longhaul.pack.PackLoad;
import net.longhaul.road.Cargo;
import net.longhaul.road.Daylight;
import net.longhaul.road.Deliveries;
import net.longhaul.road.Journey;
import net.longhaul.road.OutpostSystem;
import net.longhaul.road.Outposts;
import net.longhaul.road.Outposts.Outpost;
import net.longhaul.road.Route;
import net.longhaul.road.Stop;
import net.longhaul.works.ModBlocks;
import net.longhaul.works.RoadPaverBlock;
import net.longhaul.works.RopeLadderBlock;
import net.longhaul.works.Ziplines;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** The road in a normally generated world: real terrain, real clicks on keepers, real screens. */
@SuppressWarnings("UnstableApiUsage")
public class RoadClientGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        String part = System.getProperty("longhaul.clientTest", "road");
        if (!part.equals("road") && !part.equals("roadEnd")) {
            return; // Another run is doing this one.
        }
        Quiet.mute(context);
        TestWorldSave save;
        try (TestSingleplayerContext game = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(creator -> {
            creator.setSeed("longhaul");
            creator.setWorldType(new WorldCreationUiState.WorldTypeEntry(creator.getSettings().worldgenLoadContext()
                    .lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)));
        }).create()) {
            save = game.getWorldSave();
            game.getServer().runCommand("gamemode survival @a");
            game.getServer().runCommand("difficulty peaceful");
            game.getServer().runCommand("time set noon");
            context.waitFor(c -> c.player.hasAttached(Journey.WAYMARK), 600);
            waitForStations(context, game, 3);

            if (part.equals("roadEnd")) {
                everyKeeperStandsAtTheirPost(context, game);
                zipline(context, game);
                return;
            }
            meetMaren(context, game);
            deliverTheBell(context, game);
            nightAtCamp(context, game);
            ordersAndLocker(context, game);
            journal(context);
            map(context, "road-map");
            waysideCamp(context, game);
            map(context, "road-map-far");
        }
        try (TestSingleplayerContext game = save.open()) {
            context.waitTicks(20);
            check(context.computeOnClient(c -> Journey.of(c.player).done().size()) >= 1, "the journey survives a restart");
            check(game.getServer().computeOnServer(s -> Outposts.get(s).stations().size()) >= 3, "so does the road");
        }
    }

    static void waitForStations(ClientGameTestContext context, TestSingleplayerContext game, int count) {
        for (int i = 0; i < 120; i++) {
            if (game.getServer().computeOnServer(s -> Outposts.get(s).stations().size()) >= count) {
                return;
            }
            context.waitTicks(10);
        }
        throw new AssertionError("Failed: road not worked out in time");
    }

    /** Puts the player in front of a keeper, facing them. */
    static void visit(ClientGameTestContext context, TestSingleplayerContext game, int station) {
        BlockPos planned = game.getServer().computeOnServer(s -> Outposts.get(s).stations().get(station).pos());
        game.getServer().runCommand("effect give @a minecraft:slow_falling 60 0 true");
        game.getServer().runCommand("tp @a %d %d %d".formatted(planned.getX(), planned.getY() + 20, planned.getZ()));
        for (int i = 0; i < 60; i++) {
            context.waitTicks(10);
            if (game.getServer().computeOnServer(s -> Outposts.get(s).stations().get(station).keeper() != null)) {
                break;
            }
        }
        BlockPos pos = game.getServer().computeOnServer(s -> {
            Outpost o = Outposts.get(s).stations().get(station);
            check(o.isBuilt() && s.overworld().getEntity(o.keeper()) != null, "keeper of " + o.stop + " is there");
            return o.pos();
        });
        game.getServer().runCommand("effect clear @a minecraft:slow_falling");
        game.getServer().runCommand("tp @a %.1f %d %.1f 180 15".formatted(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2.7));
        game.getConnection().waitForChunksRender();
        context.waitTicks(10);
    }

    private static void talk(ClientGameTestContext context) {
        context.getInput().pressKey(options -> options.keyUse);
        context.waitForScreen(OutpostScreen.class);
        context.waitTicks(3);
    }

    private static void readOn(ClientGameTestContext context, int pages) {
        for (int i = 0; i < pages; i++) {
            context.clickScreenButton("button.longhaul.next");
            context.waitTicks(2);
        }
    }

    private static void meetMaren(ClientGameTestContext context, TestSingleplayerContext game) {
        visit(context, game, 0);
        context.takeScreenshot("road-camp");
        talk(context);
        context.takeScreenshot("road-story");
        readOn(context, 5);
        context.takeScreenshot("road-offer");
        context.clickScreenButton("button.longhaul.accept");
        context.waitTicks(10);
        check(context.computeOnClient(c -> PackLoad.of(c.player).height()) == 2, "the bell is on your back");
        check(context.computeOnClient(c -> PackLoad.of(c.player).weight()) == 32, "and weighs what it should");
        context.runOnClient(c -> c.options.setCameraType(CameraType.THIRD_PERSON_BACK));
        context.waitTicks(5);
        context.takeScreenshot("road-carrying");
        context.runOnClient(c -> c.options.setCameraType(CameraType.FIRST_PERSON));
    }

    private static void deliverTheBell(ClientGameTestContext context, TestSingleplayerContext game) {
        visit(context, game, 1);
        talk(context);
        readOn(context, 3);
        context.takeScreenshot("road-delivered");
        check(context.computeOnClient(c -> Journey.of(c.player).done().size()) == 1, "delivered");
        context.clickScreenButton("button.longhaul.continue");
        context.waitTicks(10);
        check(context.computeOnClient(c -> c.gui.screen() instanceof OutpostScreen), "the next delivery is offered");
        context.setScreen(() -> null);
    }

    /** Four places 11 blocks from a fire that something could have walked in from: dry land, all the way out of the light. */
    private static List<BlockPos> waysIn(ServerLevel level, BlockPos fire) {
        int angles = 32;
        List<BlockPos> dry = new ArrayList<>();
        for (int i = 0; i < angles; i++) {
            double angle = 2 * Math.PI * i / angles;
            boolean open = true;
            for (int out = 11; out <= 27 && open; out += 2) {
                BlockState ground = level.getBlockState(surface(level, fire, angle, out).below());
                open = ground.getFluidState().isEmpty() && !ground.is(BlockTags.ICE);
            }
            if (open) {
                dry.add(surface(level, fire, angle, 11));
            }
        }
        check(dry.size() >= 4, "there is land around the camp");
        return List.of(dry.get(0), dry.get(dry.size() / 4), dry.get(dry.size() / 2), dry.get(dry.size() * 3 / 4));
    }

    private static BlockPos surface(ServerLevel level, BlockPos fire, double angle, int out) {
        return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                fire.offset((int) Math.round(Math.cos(angle) * out), 0, (int) Math.round(Math.sin(angle) * out)));
    }

    /** Normal difficulty, midnight, nothing but a fire. */
    private static void nightAtCamp(ClientGameTestContext context, TestSingleplayerContext game) {
        visit(context, game, 1);
        game.getServer().runCommand("difficulty normal");
        game.getServer().runCommand("time set 18000");
        BlockPos fire = game.getServer().computeOnServer(s -> Outposts.get(s).stations().get(1).pos());
        game.getServer().runCommand("clear @a");
        List<UUID> strays = game.getServer().computeOnServer(s -> {
            List<UUID> ids = new ArrayList<>();
            for (BlockPos at : waysIn(s.overworld(), fire)) {
                Mob zombie = EntityTypes.ZOMBIE.create(s.overworld(), EntitySpawnReason.COMMAND);
                zombie.snapTo(Vec3.atBottomCenterOf(at));
                zombie.setPersistenceRequired();
                s.overworld().addFreshEntity(zombie);
                ids.add(zombie.getUUID());
            }
            return ids;
        });
        context.waitTicks(20);
        context.takeScreenshot("road-night");
        context.waitTicks(300);
        game.getServer().runOnServer(s -> {
            check(player(s).getHealth() == player(s).getMaxHealth(), "nobody was hurt at the fire");
            int left = 0;
            for (UUID id : strays) {
                Mob zombie = (Mob) s.overworld().getEntity(id);
                if (zombie == null || zombie.isDeadOrDying()) {
                    left++;
                    continue;
                }
                check(zombie.getTarget() != player(s), "it doesn't hunt");
                LongHaul.LOGGER.info("STRAY {} blocks from the fire", Math.round(zombie.position().distanceTo(Vec3.atCenterOf(fire))));
                left += zombie.position().distanceTo(Vec3.atCenterOf(fire)) > 18 ? 1 : 0;
                zombie.discard();
            }
            // One of them may run into a cliff or a pond.
            check(left >= strays.size() - 1, "strays leave, but only " + left + " did");
            int near = 0;
            int far = 0;
            for (var entity : s.overworld().getAllEntities()) {
                if (entity instanceof Enemy && !entity.hasAttached(OutpostSystem.KEEPER) && s.overworld().canSeeSky(entity.blockPosition())) {
                    if (entity.position().distanceTo(Vec3.atCenterOf(fire)) < 16) {
                        near++;
                    } else {
                        far++;
                    }
                }
            }
            LongHaul.LOGGER.info("NIGHT {} monsters near the camp, {} further off", near, far);
            check(near == 0 && far > 0, "monsters outside, not here: " + near + " near, " + far + " far");
            ServerPlayer player = player(s);
            BlockPos bed = Outposts.get(s).stations().get(1).beds().getFirst();
            check(s.overworld().getBlockState(bed).is(ModBlocks.BEDROLL), "there is a bed");
            player.teleportTo(bed.getX() + 0.5, bed.getY() + 0.5, bed.getZ() + 0.5);
            s.overworld().getBlockState(bed).useWithoutItem(s.overworld(), player, new BlockHitResult(Vec3.atCenterOf(bed), Direction.UP, bed, false));
            check(player.isSleeping(), "fell asleep");
            check(player.getRespawnConfig() != null, "will wake here after dying");
        });
        context.waitTicks(140);
        game.getServer().runOnServer(s -> check(Daylight.of(s.overworld().getOverworldClockTime(), 0) == Daylight.FINE && !player(s).isSleeping(), "it's morning"));
        game.getServer().runCommand("difficulty peaceful");
        game.getServer().runCommand("time set noon");
        visit(context, game, 1);
    }

    /** A camp nobody planned: found, named and kept because somebody walked past. */
    private static void waysideCamp(ClientGameTestContext context, TestSingleplayerContext game) {
        BlockPos camp = game.getServer().computeOnServer(s -> CampSites.around(s.overworld(), player(s).blockPosition(), 1500).stream()
                .filter(c -> Outposts.get(s).all().stream().noneMatch(o -> o.pos().closerThan(c, 64)))
                .min(java.util.Comparator.comparingDouble(player(s).blockPosition()::distSqr)).orElseThrow());
        game.getServer().runCommand("effect give @a minecraft:slow_falling 60 0 true");
        game.getServer().runCommand("tp @a %d %d %d".formatted(camp.getX(), camp.getY() + 20, camp.getZ()));
        Outpost found = null;
        for (int i = 0; i < 60 && (found == null || found.keeper() == null); i++) {
            context.waitTicks(10);
            found = game.getServer().computeOnServer(s -> Outposts.get(s).campWithin(camp, 16));
        }
        check(found != null && found.keeper() != null && !found.person.isEmpty() && !found.beds().isEmpty(), "a camp by the way, with a keeper and beds");
        LongHaul.LOGGER.info("WAYSIDE {} at {} {}", found.person, found.name, found.pos());
        BlockPos pos = found.pos();
        game.getServer().runCommand("effect clear @a minecraft:slow_falling");
        game.getServer().runCommand("tp @a %.1f %d %.1f 180 15".formatted(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2.7));
        game.getConnection().waitForChunksRender();
        context.waitTicks(10);
        talk(context);
        context.takeScreenshot("road-wayside-talk");
        context.setScreen(() -> null);
        game.getServer().runCommand("gamemode spectator @a");
        context.getInput().pressKey(o -> o.keyToggleGui);
        game.getServer().runCommand("tp @a %.1f %d %.1f 180 58".formatted(pos.getX() + 0.5, pos.getY() + 15, pos.getZ() + 9.5));
        context.waitTicks(20);
        context.takeScreenshot("road-wayside");
        context.getInput().pressKey(o -> o.keyToggleGui);
        game.getServer().runCommand("gamemode survival @a");
    }

    private static void map(ClientGameTestContext context, String name) {
        context.getInput().pressKey(PackKeys.MAP);
        context.waitForScreen(MapScreen.class);
        context.waitTicks(45);
        for (int i = 0; i < 4 && name.endsWith("far"); i++) {
            context.getInput().scroll(-1);
            context.waitTicks(1);
        }
        context.waitTicks(5);
        context.takeScreenshot(name);
        context.runOnClient(c -> {
            MapView view = MapTiles.view();
            check(!MapTiles.isEmpty(), "land on the map");
            check(view.places().size() >= 2 && !view.regions().isEmpty() && view.routes().size() == 1, "and places, names and the road: " + view);
        });
        context.setScreen(() -> null);
    }

    private static void ordersAndLocker(ClientGameTestContext context, TestSingleplayerContext game) {
        talk(context);
        context.clickScreenButton("button.longhaul.orders");
        context.waitTicks(3);
        context.takeScreenshot("road-orders");
        context.clickScreenButton("button.longhaul.locker");
        context.waitTicks(3);
        context.takeScreenshot("road-locker");
        context.clickScreenButton("button.longhaul.open_locker");
        context.waitForScreen(ContainerScreen.class);
        context.setScreen(() -> null);
        game.getServer().runCommand("clear @a");
        game.getServer().runCommand("item replace entity @a armor.chest with longhaul:redstone_frame");
        check(game.getServer().computeOnServer(s -> Deliveries.takeOrder(player(s), Outposts.get(s).stations().get(1), 0)), "took an order");
        context.waitFor(c -> Journey.of(c.player).order().filter(o -> !o.route().path().isEmpty()).isPresent(), 600);
    }

    private static void journal(ClientGameTestContext context) {
        context.getInput().pressKey(PackKeys.JOURNAL);
        context.waitForScreen(JournalScreen.class);
        context.waitTicks(3);
        context.takeScreenshot("road-journal");
        context.setScreen(() -> null);
    }

    /** Works the whole road out over real terrain and looks at each camp. */
    private static void everyKeeperStandsAtTheirPost(ClientGameTestContext context, TestSingleplayerContext game) {
        int stops = context.computeOnClient(c -> Settings.client().road().size());
        game.getServer().runOnServer(s -> {
            Deliveries.dropOrder(player(s));
            Journey j = Journey.of(player(s));
            new Journey(java.util.Collections.nCopies(stops - 1, 95), j.story(), j.order(), j.standing(), j.runs(), j.orders()).save(player(s));
        });
        for (int i = 0; i < 40 && game.getServer().computeOnServer(s -> Outposts.get(s).stations().size()) < stops; i++) {
            context.waitTicks(20);
        }
        waitForStations(context, game, stops);
        game.getServer().runOnServer(s -> {
            List<Stop> road = Settings.server().road();
            float last = 0;
            for (int i = 1; i < stops; i++) {
                Route route = Outposts.get(s).stations().get(i).route;
                float difficulty = route.effort() * Cargo.loadFactor(road.get(i).cargo());
                net.longhaul.LongHaul.LOGGER.info("ROUTE {} {} m, climb {} ({}%), steepest {}%, difficulty {}", road.get(i).id(), route.distance(), route.climb(), route.grade(), route.steepest(), Math.round(difficulty));
                check(difficulty > last, road.get(i).id() + " is harder than the one before");
                last = difficulty;
            }
        });
        int generated = 0;
        for (int station : new int[] {7, 8, 10, 12}) {
            visit(context, game, station);
            context.takeScreenshot("road-keeper-" + station);
            game.getServer().runOnServer(s -> {
                Outpost camp = Outposts.get(s).stations().get(station);
                LongHaul.LOGGER.info("CAMP {} at {} {}: generated {}, beds {}", camp.stop, camp.place(), camp.pos(), CampSites.at(s.overworld(), ChunkPos.containing(camp.pos())) != null, camp.beds());
                check(!camp.beds().isEmpty() || !s.overworld().getFluidState(camp.pos().below(2)).isEmpty(), "somewhere to sleep at " + camp.stop);
                check(!(s.overworld().getEntity(camp.keeper()) instanceof Monster m) || !m.isPreventingPlayerRest(s.overworld(), player(s)), camp.stop + " lets you sleep");
            });
            generated += game.getServer().computeOnServer(s -> CampSites.at(s.overworld(), ChunkPos.containing(Outposts.get(s).stations().get(station).pos())) != null ? 1 : 0);
        }
        check(generated >= 3, "the road's camps come with the land, but only " + generated + " of 4 did");
        talk(context);
        context.takeScreenshot("road-end");
        context.setScreen(() -> null);
        context.getInput().pressKey(PackKeys.JOURNAL);
        context.waitForScreen(JournalScreen.class);
        context.waitTicks(3);
        context.takeScreenshot("road-journal-finished");
        context.setScreen(() -> null);
    }

    private static void zipline(ClientGameTestContext context, TestSingleplayerContext game) {
        game.getServer().runCommand("clear @a");
        BlockPos high = game.getServer().computeOnServer(s -> {
            ServerPlayer player = player(s);
            BlockPos base = player.blockPosition().atY(200);
            for (int i = -2; i <= 2; i++) {
                for (int j = -2; j <= 2; j++) {
                    s.overworld().setBlockAndUpdate(base.offset(i, -1, j), ModBlocks.ROAD.defaultBlockState());
                    s.overworld().setBlockAndUpdate(base.offset(i, -13, j - 40), Blocks.STONE.defaultBlockState());
                }
            }
            BlockPos low = base.offset(0, -12, -40);
            s.overworld().setBlockAndUpdate(base, ModBlocks.ZIPLINE_ANCHOR.defaultBlockState());
            s.overworld().setBlockAndUpdate(low, ModBlocks.ZIPLINE_ANCHOR.defaultBlockState());
            player.teleportTo(base.getX() + 1.5, base.getY(), base.getZ() + 2.2);
            ItemStack leads = new ItemStack(Items.LEAD, 2);
            check(!Ziplines.tie(player, base, leads) && Ziplines.tie(player, low, leads), "rope run");
            return base;
        });
        game.getServer().runCommand("tp @a %.1f %d %.1f 172 15".formatted(high.getX() + 1.5, high.getY(), high.getZ() + 2.5));
        context.waitTicks(20);
        context.takeScreenshot("road-zipline");
        structures(context, game, high);
        game.getServer().runCommand("tp @a %.1f %d %.1f 172 15".formatted(high.getX() + 1.5, high.getY(), high.getZ() + 2.5));
        check(game.getServer().computeOnServer(s -> Ziplines.ride(player(s), high)), "off we go");
        context.waitTicks(25);
        context.runOnClient(c -> c.options.setCameraType(CameraType.THIRD_PERSON_BACK));
        context.waitTicks(3);
        context.takeScreenshot("road-zipline-riding");
        context.runOnClient(c -> c.options.setCameraType(CameraType.FIRST_PERSON));
        context.waitFor(c -> !c.player.isPassenger(), 200);
        context.waitTicks(10);
        Vec3 end = context.computeOnClient(c -> c.player.position());
        check(end.distanceTo(Vec3.atBottomCenterOf(high.offset(0, -12, -40))) < 3, "got off at the bottom, at " + end);
        game.getServer().runOnServer(s -> {
            s.overworld().destroyBlock(high, false);
            check(s.overworld().getEntities((net.minecraft.world.entity.Entity) null, new net.minecraft.world.phys.AABB(high).inflate(3),
                    e -> e instanceof net.minecraft.world.entity.Display).isEmpty(), "the rope goes with the anchor");
        });
        check(context.computeOnClient(c -> !c.player.getInventory().contains(new ItemStack(ModItems.PARCEL))), "no stray cargo");
    }

    /** The other things to build, seen from the side. */
    private static void structures(ClientGameTestContext context, TestSingleplayerContext game, BlockPos base) {
        game.getServer().runOnServer(s -> {
            var level = s.overworld();
            level.setBlockAndUpdate(base.offset(-2, 0, 0), ModBlocks.ROAD_PAVER.defaultBlockState().setValue(RoadPaverBlock.FACING, Direction.SOUTH));
            for (int i = 3; i <= 9; i++) {
                for (int j = -1; j <= 1; j++) {
                    level.setBlockAndUpdate(base.offset(i, -1, j), ModBlocks.BRIDGE_DECK.defaultBlockState());
                }
            }
            for (int y = 1; y <= 6; y++) {
                level.setBlockAndUpdate(base.offset(0, -y, 2), Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(base.offset(0, -y, 3), ModBlocks.ROPE_LADDER.defaultBlockState()
                        .setValue(LadderBlock.FACING, Direction.SOUTH).setValue(RopeLadderBlock.TOP, y == 1));
            }
            for (int x = -1; x <= 1; x++) {
                level.setBlockAndUpdate(base.offset(x + 2, -1, 8), Blocks.GLASS.defaultBlockState());
            }
        });
        game.getServer().runCommand("tp @a %.1f %d %.1f 165 25".formatted(base.getX() + 2.5, base.getY(), base.getZ() + 8.5));
        context.waitTicks(20);
        context.takeScreenshot("road-structures");
    }

    static ServerPlayer player(MinecraftServer server) {
        return server.getPlayerList().getPlayers().getFirst();
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError("Failed: " + what);
        }
    }
}
