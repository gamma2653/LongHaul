package net.longhaul.test;

import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.longhaul.balance.BalanceSystem;
import net.longhaul.client.PackKeys;
import net.longhaul.client.screen.PackScreen;
import net.longhaul.pack.PackAttachments;
import net.longhaul.pack.PackLoad;
import net.longhaul.road.Journey;
import net.longhaul.works.ModBlocks;
import net.longhaul.works.RopeLadderBlock;
import net.longhaul.works.Ziplines;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;

/**
 * Not a test: takes the pictures for the README, in a normally generated world. Run it with runReadmeScreenshots, then
 * tools/readme_images.py. In the wide shots the camera is the player and the porters are stand-ins, drawn like any
 * other player. The land, the structures and the loads are the game's own.
 */
@SuppressWarnings("UnstableApiUsage")
public class ReadmeScreenshots implements FabricClientGameTest {
    private static final int REACH = 110;
    private static final String[][] LOADS = {
            {"iron_block 40", "oak_log 32", "barrel 4", "hay_block 8", "white_wool 20", "lantern 2"},
            {"stone 64", "spruce_log 20", "chest 3", "red_wool 12", "bell 1"},
            {"copper_block 30", "bookshelf 12", "pumpkin 4", "yellow_wool 9"},
            {"cobblestone 40", "birch_log 12", "barrel 2", "blue_wool 20", "cake 1"},
    };
    private static final String[] FRAMES = {"redstone_frame", "reinforced_frame", "wooden_frame", "wooden_frame"};

    private ClientGameTestContext context;
    private TestSingleplayerContext game;
    private final List<Integer> actors = new ArrayList<>();

    @Override
    public void runTest(ClientGameTestContext testContext) {
        if (!System.getProperty("longhaul.clientTest", "").equals("readme")) {
            return;
        }
        Quiet.mute(testContext);
        context = testContext;
        List<String> only = Arrays.asList(System.getProperty("longhaul.shots", "zipline,bridge,ladder,stumble,camp,screens").split(","));
        try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(creator -> {
            creator.setSeed("longhaul");
            creator.setWorldType(new WorldCreationUiState.WorldTypeEntry(creator.getSettings().worldgenLoadContext()
                    .lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)));
        }).create()) {
            game = world;
            command("difficulty peaceful");
            command("gamerule advance_time false");
            command("gamerule advance_weather false");
            command("weather clear");
            command("time set noon");
            context.waitFor(c -> c.player.hasAttached(Journey.WAYMARK), 600);
            RoadClientGameTest.waitForStations(context, game, 3);
            if (only.contains("screens")) {
                screens();
            }
            context.getInput().pressKey(o -> o.keyToggleGui);
            if (only.contains("camp")) {
                camp();
            }
            command("gamemode spectator @a");
            context.runOnClient(c -> c.options.renderDistance().set(16));
            shoot(only, "zipline", this::zipline);
            shoot(only, "bridge", this::bridge);
            shoot(only, "ladder", this::ladder);
            shoot(only, "stumble", this::stumble);
        }
    }

    private void shoot(List<String> only, String name, Runnable shot) {
        if (only.contains(name)) {
            shot.run();
            clearActors();
        }
    }

    // The shots.

    private void screens() {
        command("gamemode survival @a");
        RoadClientGameTest.visit(context, game, 0);
        context.waitTicks(100);
        context.getInput().pressKey(o -> o.keyUse);
        context.waitForScreen(net.longhaul.client.screen.OutpostScreen.class);
        for (int i = 0; i < 5; i++) {
            context.clickScreenButton("button.longhaul.next");
            context.waitTicks(2);
        }
        screen("offer");
        context.setScreen(() -> null);
        // A few camps' worth of land, as if walked.
        for (int station : new int[] {1, 2, 0}) {
            RoadClientGameTest.visit(context, game, station);
            context.waitTicks(80);
        }
        game.getServer().runOnServer(s -> {
            ServerPlayer player = RoadClientGameTest.player(s);
            Journey j = Journey.of(player);
            new Journey(List.of(100, 97), j.story(), j.order(), j.standing(), j.runs(), j.orders()).save(player);
        });
        context.getInput().pressKey(PackKeys.MAP);
        context.waitForScreen(net.longhaul.client.screen.MapScreen.class);
        context.waitTicks(60);
        screen("map");
        context.setScreen(() -> null);
        equip(0);
        context.waitTicks(10);
        context.getInput().pressKey(PackKeys.OPEN_PACK);
        context.waitForScreen(PackScreen.class);
        context.waitTicks(10);
        screen("pack");
        context.setScreen(() -> null);
        command("clear @a");
    }

    /** Dusk at a keeper's fire, with someone just in from the road. */
    private void camp() {
        command("gamemode survival @a");
        RoadClientGameTest.visit(context, game, 1);
        BlockPos keeper = context.computeOnClient(c -> c.player.blockPosition()).north(3);
        command("time set 12900");
        command("gamemode spectator @a");
        Vec3 between = Vec3.atBottomCenterOf(keeper).add(0, 0, 0.9);
        actor(0, between.add(0.3, 0, 0.9), 180, 0, 0);
        camera(between.add(-5.4, 2.1, 3.6), between.add(-0.3, 0.9, 0), 60);
        // Smoke that has had time to rise hides faces.
        context.runOnClient(c -> c.particleEngine.clearParticles());
        context.waitTicks(12);
        picture("camp");
        clearActors();
    }

    private void zipline() {
        if (!goTo(Biomes.CHERRY_GROVE, 1500)) {
            return;
        }
        int[] d = {20, 70};
        Vec3 along = new Vec3(d[0], 0, d[1]);
        BlockPos high = new BlockPos(370, 92, -1726);
        BlockPos low = onServer(l -> new BlockPos(high.getX() + d[0], ground(l, high.getX() + d[0], high.getZ() + d[1]), high.getZ() + d[1]));
        boolean tied = game.getServer().computeOnServer(s -> {
            ServerLevel level = s.overworld();
            level.setBlockAndUpdate(high, ModBlocks.ZIPLINE_ANCHOR.defaultBlockState());
            level.setBlockAndUpdate(low, ModBlocks.ZIPLINE_ANCHOR.defaultBlockState());
            ItemStack leads = new ItemStack(Items.LEAD, 2);
            ServerPlayer player = RoadClientGameTest.player(s);
            return !Ziplines.tie(player, high, leads) && Ziplines.tie(player, low, leads);
        });
        if (!tied) {
            return;
        }
        Vec3 from = Vec3.atCenterOf(high).add(0, 0.3, 0);
        Vec3 to = Vec3.atCenterOf(low).add(0, 0.3, 0);
        Vec3 rider = from.lerp(to, 0.24).subtract(0, 2.1, 0);
        float yaw = yaw(along);
        actor(0, rider, yaw, -0.25F, 0);
        sit(rider);
        Vec3 dir = along.normalize();
        Vec3 side = new Vec3(-dir.z, 0, dir.x);
        camera(rider.add(dir.scale(-4.5)).add(side.scale(2.8)).add(0, 1.1, 0), rider.add(dir.scale(4)).add(0, 0.9, 0), 70);
        picture("zipline");
    }

    private void bridge() {
        if (!goTo(Biomes.ERODED_BADLANDS, 23600)) {
            return;
        }
        int[] span = new int[1];
        for (Direction ahead : List.of(Direction.NORTH, Direction.EAST)) {
            BlockPos bank = search((level, p) -> {
                int depth = 0;
                for (int i = 1; i <= 31; i++) {
                    BlockPos q = p.relative(ahead, i);
                    int y = top(level, q.getX(), q.getZ());
                    if (y >= p.getY()) {
                        return y == p.getY() && i >= 14 && depth / i >= 9 ? depth : -1;
                    }
                    depth += Math.min(p.getY() - y, 30);
                }
                return -1;
            });
            if (bank == null) {
                continue;
            }
            game.getServer().runOnServer(s -> {
                BlockPos floor = bank.below();
                span[0] = net.longhaul.works.BridgeKitItem.gap(s.overworld(), floor, ahead);
                for (int i = 1; i <= span[0]; i++) {
                    for (int across = -1; across <= 1; across++) {
                        s.overworld().setBlockAndUpdate(floor.relative(ahead, i).relative(ahead.getClockWise(), across), ModBlocks.BRIDGE_DECK.defaultBlockState());
                    }
                }
            });
            Vec3 dir = Vec3.atLowerCornerOf(ahead.getUnitVec3i());
            Vec3 side = Vec3.atLowerCornerOf(ahead.getClockWise().getUnitVec3i());
            Vec3 middle = Vec3.atBottomCenterOf(bank).add(dir.scale(span[0] * 0.45));
            for (int i = 0; i < 4; i++) {
                actor(i, middle.add(dir.scale(3.4 * i - 4)), ahead.toYRot(), new float[] {0.3F, -0.15F, 0.2F, 0}[i], 0.8F);
            }
            camera(middle.add(dir.scale(-3)).add(side.scale(-9)).add(0, 3.6, 0), middle.add(dir.scale(1)).add(0, 0.4, 0), 54);
            picture("bridge");
            clearActors();
            break;
        }
    }

    private void ladder() {
        if (!goTo(Biomes.STONY_SHORE, 1000)) {
            return;
        }
        for (Direction out : List.of(Direction.EAST, Direction.SOUTH, Direction.NORTH, Direction.WEST)) {
            BlockPos edge = search((level, p) -> {
                BlockPos over = p.relative(out);
                int drop = p.getY() - top(level, over.getX(), over.getZ());
                for (int i = 2; i <= 9; i++) {
                    for (int across = -4; across <= 5; across += 3) {
                        BlockPos q = p.relative(out, i).relative(out.getClockWise(), across);
                        if (top(level, q.getX(), q.getZ()) > p.getY() - 7) {
                            return -1;
                        }
                    }
                }
                return drop < 9 ? -1 : Math.min(drop, 24);
            });
            if (edge == null) {
                continue;
            }
            BlockPos rung = edge.below().relative(out);
            game.getServer().runOnServer(s -> {
                s.overworld().setBlockAndUpdate(rung, ModBlocks.ROPE_LADDER.defaultBlockState().setValue(LadderBlock.FACING, out).setValue(RopeLadderBlock.TOP, true));
                RopeLadderBlock.unroll(s.overworld(), rung, RoadClientGameTest.player(s));
            });
            Vec3 dir = Vec3.atLowerCornerOf(out.getUnitVec3i());
            Vec3 side = Vec3.atLowerCornerOf(out.getClockWise().getUnitVec3i());
            Vec3 climber = Vec3.atBottomCenterOf(rung).add(0, -3.6, 0);
            actor(0, climber, out.getOpposite().toYRot(), 0.2F, 0.6F);
            camera(climber.add(dir.scale(5)).add(side.scale(4)).add(0, 0.2, 0), climber.add(0, 1.9, 0), 65);
            picture("ladder");
            clearActors();
            break;
        }
    }

    /** A real stumble, on a real hillside, with the real consequences. */
    private void stumble() {
        if (!goTo(Biomes.MEADOW, 9000)) {
            return;
        }
        BlockPos spot = new BlockPos(-376, 111, -1044);
        command("gamemode survival @a");
        command("tp @a %.1f %d %.1f 0 12".formatted(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5));
        equip(0);
        command("attribute @a minecraft:camera_distance base set 4.5");
        context.runOnClient(c -> c.options.setCameraType(CameraType.THIRD_PERSON_BACK));
        context.waitTicks(80);
        // Facing +z, downhill is to the left. One to three stacks fall: keep the try where three do.
        for (int i = 0; i < 12; i++) {
            equip(0);
            context.waitTicks(80);
            game.getServer().runOnServer(s -> BalanceSystem.push(RoadClientGameTest.player(s), -0.5F));
            context.waitTicks(6);
            if (context.computeOnClient(c -> PackLoad.of(c.player).height()) <= LOADS[0].length - 3) {
                picture("stumble");
                break;
            }
            command("kill @e[type=item]");
        }
        context.runOnClient(c -> c.options.setCameraType(CameraType.FIRST_PERSON));
        command("gamemode spectator @a");
    }

    // Staging.

    private interface Score {
        /** Higher is better, below zero is unusable. */
        int of(ServerLevel level, BlockPos feet);
    }

    private void command(String command) {
        game.getServer().runCommand(command);
    }

    private <T> T onServer(Function<ServerLevel, T> what) {
        return game.getServer().computeOnServer(s -> what.apply(s.overworld()));
    }

    private void equip(int which) {
        command("item replace entity @a armor.chest with longhaul:" + FRAMES[which]);
        for (int i = 0; i < LOADS[which].length; i++) {
            command("item replace entity @a inventory." + i + " with minecraft:" + LOADS[which][i]);
        }
    }

    private boolean goTo(ResourceKey<Biome> biome, int time) {
        BlockPos at = onServer(l -> {
            var found = l.findClosestBiome3d(b -> b.is(biome), new BlockPos(0, 90, 0), 6400, 32, 64);
            return found == null ? null : found.getFirst();
        });
        if (at == null) {
            return false;
        }
        command("time set " + time);
        command("tp @a %d 200 %d".formatted(at.getX(), at.getZ()));
        for (int i = 0; i < 60 && !onServer(l -> loadedAround(l, at)); i++) {
            context.waitTicks(10);
        }
        return true;
    }

    private static boolean loadedAround(ServerLevel level, BlockPos at) {
        for (int turn = 0; turn < 360; turn += 10) {
            double angle = Math.toRadians(turn);
            for (int far = 40; far <= 200; far += 40) {
                if (!level.hasChunk((int) (at.getX() + Math.cos(angle) * far) >> 4, (int) (at.getZ() + Math.sin(angle) * far) >> 4)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** The best spot in the loaded land around the camera. */
    private BlockPos search(Score score) {
        return onServer(level -> {
            BlockPos centre = level.players().getFirst().blockPosition();
            BlockPos best = null;
            int bestScore = 0;
            for (int x = -REACH; x <= REACH; x += 2) {
                for (int z = -REACH; z <= REACH; z += 2) {
                    int px = centre.getX() + x;
                    int pz = centre.getZ() + z;
                    BlockPos p = new BlockPos(px, ground(level, px, pz), pz);
                    if (!clear(level, px, pz) || !level.getFluidState(p.below()).isEmpty()) {
                        continue;
                    }
                    int s = score.of(level, p);
                    if (s > bestScore) {
                        bestScore = s;
                        best = p;
                    }
                }
            }
            net.longhaul.LongHaul.LOGGER.info("SHOT {} scores {}", best, bestScore);
            return best;
        });
    }

    private static int ground(ServerLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    }

    private static int top(ServerLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
    }

    /** No tree overhead, and not standing on one. */
    private static boolean clear(ServerLevel level, int x, int z) {
        int y = ground(level, x, z);
        return top(level, x, z) == y && level.getBlockState(new BlockPos(x, y - 1, z)).isSolidRender();
    }

    private static float yaw(Vec3 dir) {
        return (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
    }

    /** Puts the eye somewhere and points it at something. */
    private void camera(Vec3 eye, Vec3 target, int fov) {
        Vec3 look = target.subtract(eye);
        float pitch = (float) -Math.toDegrees(Math.atan2(look.y, look.horizontalDistance()));
        command("tp @a %.3f %.3f %.3f %.2f %.2f".formatted(eye.x, eye.y - 1.62, eye.z, yaw(look), pitch));
        context.runOnClient(c -> c.options.fov().set(fov));
        settle(60);
    }

    /** Waits for the land to be there and drawn. At this view distance the far edge may never count as done. */
    private void settle(int most) {
        context.waitTicks(20);
        for (int i = 0; i < most && !context.computeOnClient(c -> c.levelRenderer.hasRenderedAllSections()); i += 5) {
            context.waitTicks(5);
        }
    }

    /** @param stride 0 to stand still */
    private void actor(int which, Vec3 at, float yaw, float balance, float stride) {
        context.runOnClient(c -> {
            // The default skin depends on the id.
            RemotePlayer actor = new RemotePlayer(c.level, new GameProfile(new UUID(77, new long[] {4, 9, 14, 1}[which]), "porter" + which));
            actor.setId(-1000 - which);
            actor.snapTo(at, yaw, 0);
            actor.setOldPosAndRot();
            actor.setItemSlot(EquipmentSlot.CHEST, new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("longhaul", FRAMES[which]))));
            List<ItemStack> load = new ArrayList<>();
            for (String line : LOADS[which]) {
                String[] parts = line.split(" ");
                load.add(PackAttachments.toVisible(new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(parts[0])), Integer.parseInt(parts[1]))));
            }
            actor.setAttached(PackAttachments.VISIBLE_LOAD, load);
            actor.setAttached(PackAttachments.BALANCE, Math.round(balance * PackAttachments.BALANCE_STEPS));
            c.level.addEntity(actor);
            actors.add(actor.getId());
            strides.put(actor.getId(), new float[] {yaw, stride, 5 + which * 3});
        });
    }

    private final java.util.Map<Integer, float[]> strides = new java.util.HashMap<>();

    /** Hangs the first porter on a rope. */
    private void sit(Vec3 at) {
        context.runOnClient(c -> {
            Display.BlockDisplay seat = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, c.level);
            seat.setId(-2000);
            seat.setPos(at);
            c.level.addEntity(seat);
            actors.add(seat.getId());
            c.level.getEntity(-1000).startRiding(seat, true, false);
        });
    }

    private void clearActors() {
        context.runOnClient(c -> {
            actors.forEach(id -> c.level.removeEntity(id, Entity.RemovalReason.DISCARDED));
            actors.clear();
            strides.clear();
        });
    }

    /** Menus are laid out for the window, so they are taken at its size. */
    private void screen(String name) {
        context.runOnClient(ReadmeScreenshots::quiet);
        context.takeScreenshot(TestScreenshotOptions.of(name).disableCounterPrefix());
    }

    private static void quiet(Minecraft c) {
        c.gui.toastManager().clear();
        c.gui.hud.getChat().clearMessages(true);
    }

    private void picture(String name) {
        context.runOnClient(c -> {
            quiet(c);
            strides.forEach((id, pose) -> {
                if (c.level.getEntity(id) instanceof RemotePlayer actor) {
                    actor.yBodyRot = actor.yBodyRotO = actor.yHeadRot = actor.yHeadRotO = pose[0];
                    for (int i = 0; i < pose[2] && pose[1] > 0; i++) {
                        actor.walkAnimation.update(pose[1], 1, 1);
                    }
                }
            });
        });
        context.takeScreenshot(TestScreenshotOptions.of(name).withSize(1600, 900).disableCounterPrefix());
    }
}
