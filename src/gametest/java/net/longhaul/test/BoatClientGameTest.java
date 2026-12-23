package net.longhaul.test;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.longhaul.LongHaul;
import net.longhaul.boat.BoatLoad;
import net.longhaul.boat.BoatState;
import net.longhaul.boat.BoatSystem;
import net.longhaul.config.BoatsConfig;
import net.longhaul.item.ModItems;
import net.longhaul.pack.PackLoad;
import net.longhaul.road.Parcel;
import net.minecraft.client.CameraType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/** Rows a real boat with different loads, and checks that the client gets as far as it should without being put back. */
@SuppressWarnings("UnstableApiUsage")
public class BoatClientGameTest implements FabricClientGameTest {
    private static final int ROWING = 80;
    private static final int Y = 150;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!System.getProperty("longhaul.clientTest", "features").equals("features")) {
            return; // Another run is doing this one.
        }
        Quiet.mute(context);
        try (TestSingleplayerContext game = context.worldBuilder().create()) {
            game.getServer().runCommand("gamemode creative @a");
            game.getServer().runCommand("time set noon");
            game.getServer().runCommand("weather clear");
            game.getServer().runCommand("fill -4 %d -4 4 %d 60 minecraft:stone".formatted(Y - 2, Y));
            game.getServer().runCommand("fill -3 %d -3 3 %d 59 minecraft:water".formatted(Y - 1, Y));
            game.getServer().runCommand("tp @a 0.5 %d 0.5 0 0".formatted(Y + 1));
            context.waitTicks(20);
            game.getConnection().waitForChunksRender();

            // A creative rower never has a state: this is vanilla.
            double vanilla = row(context, game, 0);
            game.getServer().runCommand("gamemode survival @a");
            double empty = row(context, game, 0);
            double half = row(context, game, 0.75F);
            double full = row(context, game, 1);
            LongHaul.LOGGER.info("Rowed {} in creative, {} empty, {} at three quarters, {} at the rating", vanilla, empty, half, full);
            close(empty, vanilla, 0.02, "an empty boat is a vanilla boat");
            BoatsConfig.Hull hull = BoatsConfig.Hull.DEFAULT;
            close(half / empty, BoatLoad.speed(0.75F, hull), 0.15, "three quarters loaded");
            close(full / empty, BoatLoad.speed(1, hull), 0.15, "loaded to the rating");
            int corrections = game.getServer().computeOnServer(s -> BoatSystem.corrections(player(s)));
            check(corrections == 0, "the server never put the boat back, but did " + corrections + " times");

            roughWater(context, game);
        }
    }

    /** Sits in a new boat with this load and rows ahead. Returns how far it got. */
    private static double row(ClientGameTestContext context, TestSingleplayerContext game, float ratio) {
        game.getServer().runCommand("ride @p dismount");
        game.getServer().runCommand("kill @e[type=minecraft:oak_boat]");
        game.getServer().runCommand("clear @a");
        game.getServer().runOnServer(s -> {
            ServerPlayer player = player(s);
            player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(ModItems.WOODEN_FRAME));
            if (ratio > 0) {
                ItemStack load = new ItemStack(net.minecraft.world.item.Items.STONE);
                load.set(ModItems.PARCEL_DATA, new Parcel(net.minecraft.util.Util.NIL_UUID, 1, PackLoad.of(player).frame().rating() * ratio, false, 100));
                player.getInventory().setItem(PackLoad.FIRST_SLOT, load);
            }
        });
        board(context, game);
        BoatState state = context.computeOnClient(c -> c.player.getAttached(BoatSystem.STATE));
        check(ratio == 0 ? state == null : state != null && Math.abs(state.speed() - BoatLoad.speed(ratio, BoatsConfig.Hull.DEFAULT)) < 0.011F,
                "the client knows about a load of " + ratio + ": " + state);

        double from = context.computeOnClient(c -> c.player.getVehicle().getZ());
        context.getInput().holdKeyFor(options -> options.keyUp, ROWING);
        double to = context.computeOnClient(c -> c.player.getVehicle().getZ());
        check(to < 57, "the pool is long enough");
        return to - from;
    }

    private static void board(ClientGameTestContext context, TestSingleplayerContext game) {
        game.getServer().runCommand("summon minecraft:oak_boat 0.5 %d.6 0.5".formatted(Y));
        game.getServer().runCommand("ride @p mount @e[type=minecraft:oak_boat,limit=1]");
        context.waitFor(c -> c.player.isPassenger(), 40);
        context.waitTicks(20);
    }

    /** Shows waves the size a storm far out would have, which a pool doesn't. */
    private static void roughWater(ClientGameTestContext context, TestSingleplayerContext game) {
        game.getServer().runCommand("weather thunder");
        game.getServer().runOnServer(s -> net.longhaul.balance.BalanceSystem.push(player(s), 0.04F));
        context.runOnClient(c -> {
            c.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            BoatState old = c.player.getAttached(BoatSystem.STATE);
            c.player.setAttached(BoatSystem.STATE, new BoatState(old.speedStep(), 12, 10, old.frictionStep()));
        });
        for (int i = 0; i < 3; i++) {
            context.waitTicks(9);
            context.takeScreenshot("longhaul-boat-rough-" + i);
        }
    }

    private static ServerPlayer player(MinecraftServer server) {
        return server.getPlayerList().getPlayers().getFirst();
    }

    private static void close(double actual, double expected, double share, String what) {
        check(Math.abs(actual - expected) <= expected * share, what + ": " + actual + " instead of " + expected);
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError("Failed: " + what);
        }
    }
}
