package net.longhaul.test;

import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.longhaul.LongHaul;
import net.longhaul.client.PackKeys;
import net.longhaul.client.hud.BalanceHud;
import net.longhaul.item.ModItems;
import net.longhaul.pack.PackLoad;
import net.longhaul.road.Deliveries;
import net.longhaul.road.Journey;
import net.longhaul.road.Outposts;
import net.longhaul.road.Outposts.Outpost;
import net.longhaul.road.Parcel;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;

/**
 * Walks the start of the road from camp to camp in a normal world with real key presses, a load on the back and a loaded
 * donkey on a lead. Not part of CI: it takes a while, and what it is for is the report in the log. It walks badly, so it is
 * put a step ahead when it's stuck, which the report counts.
 */
@SuppressWarnings("UnstableApiUsage")
public class TripClientGameTest implements FabricClientGameTest {
    private static final int LEGS = Integer.getInteger("longhaul.legs", 4);
    private static final int STUCK = 100;

    private int spills;
    private int stuck;
    private int leadsLost;
    private int hurt;
    private int nights;
    private int holes;
    private UUID donkey;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!System.getProperty("longhaul.clientTest", "features").equals("trip")) {
            return; // Another run is doing this one.
        }
        Quiet.mute(context);
        try (TestSingleplayerContext game = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(creator -> {
            creator.setSeed(System.getProperty("longhaul.seed", "longhaul"));
            creator.setWorldType(new WorldCreationUiState.WorldTypeEntry(creator.getSettings().worldgenLoadContext()
                    .lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)));
        }).create()) {
            game.getServer().runCommand("gamemode survival @a");
            game.getServer().runCommand("difficulty normal");
            game.getServer().runCommand("gamerule keep_inventory true");
            RoadClientGameTest.waitForStations(context, game, 3);
            RoadClientGameTest.visit(context, game, 0);
            game.getServer().runOnServer(TripClientGameTest::outfit);
            for (int leg = 0; leg < LEGS; leg++) {
                walk(context, game, leg);
            }
        }
    }

    private static void outfit(MinecraftServer s) {
        ServerPlayer player = player(s);
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new ItemStack(ModItems.REINFORCED_FRAME));
        player.getInventory().setItem(1, new ItemStack(Items.IRON_SWORD));
        player.getInventory().setItem(2, new ItemStack(Items.LEAD, 8));
    }

    private void walk(ClientGameTestContext context, TestSingleplayerContext game, int leg) {
        spills = stuck = leadsLost = hurt = nights = holes = 0;
        RoadClientGameTest.waitForStations(context, game, leg + 2);
        List<BlockPos> path = game.getServer().computeOnServer(s -> {
            Outposts outposts = Outposts.get(s);
            ServerPlayer player = player(s);
            check(Deliveries.accept(player, outposts.stations().get(leg)), "took on delivery " + (leg + 1));
            for (int i = 0; i < 3; i++) {
                Parcel.load(player, new ItemStack(Items.OAK_LOG, 48));
            }
            newDonkey(s);
            return outposts.stations().get(leg + 1).route.path();
        });
        int parcels = game.getServer().computeOnServer(s -> parcels(s));
        long began = game.getServer().computeOnServer(s -> s.overworld().getGameTime());
        context.waitTicks(40);
        LongHaul.LOGGER.info("TRIP leg {} sets off with {} parcels along {} points", leg + 1, parcels, path.size());

        for (int point = 1; point < path.size(); point++) {
            goTo(context, game, path.get(point), leg, point);
        }
        context.getInput().releaseKey(o -> o.keyUp);
        context.getInput().releaseKey(o -> o.keyJump);
        lean(context, 0);
        Outpost camp = game.getServer().computeOnServer(s -> Outposts.get(s).stations().get(leg + 1));
        RoadClientGameTest.visit(context, game, leg + 1);
        String state = game.getServer().computeOnServer(s -> {
            ServerPlayer player = player(s);
            bringDonkey(s, false);
            return "%d of %d parcels, condition %s, donkey carries %d stacks, health %.0f, food %d".formatted(parcels(s), parcels, conditions(s), donkeyStacks(s),
                    player.getHealth(), player.getFoodData().getFoodLevel());
        });
        context.waitTicks(20);
        context.takeScreenshot("trip-arrived-" + (leg + 1));
        long ticks = game.getServer().computeOnServer(s -> s.overworld().getGameTime()) - began;
        LongHaul.LOGGER.info("TRIP leg {} to {}: {} m planned, {} minutes. {}. Stumbles {}, donkey's lead lost {}, stuck {}, times hurt {}, nights skipped {}, holes {}",
                leg + 1, camp.stop, camp.route.distance(), "%.1f".formatted(ticks / 1200F), state, spills, leadsLost, stuck, hurt, nights, holes);
        // Whatever fell by the way: the walk is over, and the next leg needs this one done.
        game.getServer().runOnServer(s -> {
            ServerPlayer player = player(s);
            if (parcels(s) < parcels) {
                int run = Journey.of(player).story().orElseThrow().run();
                Parcel.find(player, run).forEach(slot -> player.getInventory().setItem(slot, ItemStack.EMPTY));
                donkey(s).discard();
                clearPack(player);
                Parcel.create(player, Journey.of(player).story().orElseThrow(), 60).forEach(parcel -> Parcel.load(player, parcel));
            }
            Deliveries.talk(player, Outposts.get(s).stations().get(leg + 1));
            check(Journey.of(player).done().size() == leg + 1, "delivered leg " + (leg + 1));
            clearPack(player);
            if (donkey(s) != null) {
                donkey(s).discard();
            }
        });
        context.waitTicks(5);
        context.setScreen(() -> null);
    }

    /** One stretch of the route, with the keys. */
    private void goTo(ClientGameTestContext context, TestSingleplayerContext game, BlockPos to, int leg, int point) {
        Vec3 goal = Vec3.atBottomCenterOf(to);
        double best = Double.MAX_VALUE;
        int since = 0;
        int height = context.computeOnClient(c -> PackLoad.of(c.player).height());
        float health = context.computeOnClient(c -> c.player.getHealth());
        for (int tick = 0; ; tick++) {
            Vec3 at = context.computeOnClient(c -> c.player.position());
            double left = Math.hypot(goal.x - at.x, goal.z - at.z);
            if (left < 3) {
                break;
            }
            if (left < best - 0.5) {
                best = left;
                since = 0;
            }
            // Anybody would see a cave's mouth or a cliff's edge and go round.
            boolean hole = isHoleAhead(context, goal);
            if (hole || ++since > STUCK) {
                stuck += hole ? 0 : 1;
                holes += hole ? 1 : 0;
                if (hole) {
                    LongHaul.LOGGER.info("TRIP a drop on the way at {}", BlockPos.containing(at));
                }
                since = 0;
                best = Double.MAX_VALUE;
                game.getServer().runOnServer(s -> {
                    Vec3 way = new Vec3(goal.x - at.x, 0, goal.z - at.z).normalize();
                    // On past the hole: it may be wide, and its bottom is no place to go on from.
                    for (double step = Math.min(left, 8); ; step += 4) {
                        Vec3 next = at.add(way.scale(step));
                        s.overworld().getChunkAt(BlockPos.containing(next));
                        int y = s.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(next.x), (int) Math.floor(next.z));
                        if (y > at.y - 6 || step > 60) {
                            player(s).teleportTo(next.x, y, next.z);
                            break;
                        }
                    }
                    bringDonkey(s, false);
                });
                context.waitTicks(3);
                continue;
            }
            context.getInput().lookAt((float) Math.toDegrees(Math.atan2(at.x - goal.x, goal.z - at.z)), 10);
            context.getInput().holdKey(o -> o.keyUp);
            if (context.computeOnClient(c -> c.player.horizontalCollision || c.player.isInWater())) {
                context.getInput().holdKey(o -> o.keyJump);
            } else {
                context.getInput().releaseKey(o -> o.keyJump);
            }
            float balance = context.computeOnClient(c -> BalanceHud.balance(c.player));
            lean(context, Math.abs(balance) < 0.15F ? 0 : balance > 0 ? -1 : 1);
            context.waitTick();

            if (tick % 10 == 0) {
                int now = context.computeOnClient(c -> PackLoad.of(c.player).height());
                float feels = context.computeOnClient(c -> c.player.getHealth());
                hurt += feels < health - 0.5F ? 1 : 0;
                health = feels;
                if (now < height) {
                    spills++;
                    context.takeScreenshot("trip-spill-" + leg + "-" + point);
                    LongHaul.LOGGER.info("TRIP stumbled at {}", BlockPos.containing(at));
                }
                height = now;
                game.getServer().runOnServer(s -> bringDonkey(s, true));
                if (game.getServer().computeOnServer(s -> player(s).isDeadOrDying())) {
                    throw new AssertionError("Failed: died on the way at " + at);
                }
                if (game.getServer().computeOnServer(s -> s.overworld().isDarkOutside())) {
                    nights++;
                    game.getServer().runCommand("time set day");
                }
            }
        }
        if (point % 12 == 6) {
            context.runOnClient(c -> c.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
            context.waitTicks(3);
            context.takeScreenshot("trip-" + leg + "-" + point);
            context.runOnClient(c -> c.options.setCameraType(CameraType.FIRST_PERSON));
        }
    }

    private static boolean isHoleAhead(ClientGameTestContext context, Vec3 goal) {
        return context.computeOnClient(c -> {
            Vec3 at = c.player.position();
            Vec3 ahead = at.add(new Vec3(goal.x - at.x, 0, goal.z - at.z).normalize().scale(1.5));
            for (int down = -1; down <= 5; down++) {
                BlockPos pos = BlockPos.containing(ahead.x, at.y - down, ahead.z);
                var state = c.level.getBlockState(pos);
                if (!state.getCollisionShape(c.level, pos).isEmpty() || !state.getFluidState().isEmpty()) {
                    return false;
                }
            }
            return c.player.onGround();
        });
    }

    private static void lean(ClientGameTestContext context, int side) {
        if (side < 0) {
            context.getInput().holdKey(PackKeys.LEAN_LEFT);
        } else {
            context.getInput().releaseKey(PackKeys.LEAN_LEFT);
        }
        if (side > 0) {
            context.getInput().holdKey(PackKeys.LEAN_RIGHT);
        } else {
            context.getInput().releaseKey(PackKeys.LEAN_RIGHT);
        }
    }

    // The donkey

    private void newDonkey(MinecraftServer s) {
        AbstractHorse animal = EntityTypes.DONKEY.create(s.overworld(), EntitySpawnReason.COMMAND);
        animal.snapTo(player(s).position().add(1, 0, 0));
        animal.tameWithName(player(s));
        animal.getSlot(499).set(new ItemStack(Items.CHEST));
        for (int i = 0; i < 15; i++) {
            animal.getSlot(500 + i).set(new ItemStack(Items.OAK_LOG, 24));
        }
        s.overworld().addFreshEntity(animal);
        animal.setLeashedTo(player(s), true);
        donkey = animal.getUUID();
    }

    private AbstractHorse donkey(MinecraftServer s) {
        return donkey != null && s.overworld().getEntity(donkey) instanceof AbstractHorse animal && animal.isAlive() ? animal : null;
    }

    /** Fetches it if its lead has come off, or in any case. */
    private void bringDonkey(MinecraftServer s, boolean onlyIfLost) {
        AbstractHorse animal = donkey(s);
        if (animal == null) {
            LongHaul.LOGGER.info("TRIP the donkey is gone");
            newDonkey(s);
            leadsLost++;
            return;
        }
        boolean lost = animal.getLeashHolder() != player(s);
        leadsLost += onlyIfLost && lost ? 1 : 0;
        if (lost || !onlyIfLost) {
            animal.teleportTo(player(s).getX(), player(s).getY(), player(s).getZ());
            animal.setLeashedTo(player(s), true);
        }
    }

    private int donkeyStacks(MinecraftServer s) {
        int stacks = 0;
        for (int i = 0; i < 15 && donkey(s) != null; i++) {
            stacks += donkey(s).getSlot(500 + i).get().isEmpty() ? 0 : 1;
        }
        return stacks;
    }

    private static int parcels(MinecraftServer s) {
        return Parcel.find(player(s), Journey.of(player(s)).story().orElseThrow().run()).size();
    }

    private static List<Integer> conditions(MinecraftServer s) {
        return Parcel.find(player(s), Journey.of(player(s)).story().orElseThrow().run()).stream()
                .map(slot -> Parcel.of(player(s).getInventory().getItem(slot)).condition()).toList();
    }

    private static void clearPack(ServerPlayer player) {
        for (int slot = PackLoad.FIRST_SLOT; slot < 36; slot++) {
            player.getInventory().setItem(slot, ItemStack.EMPTY);
        }
    }

    private static ServerPlayer player(MinecraftServer server) {
        return server.getPlayerList().getPlayers().getFirst();
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError("Failed: " + what);
        }
    }
}
