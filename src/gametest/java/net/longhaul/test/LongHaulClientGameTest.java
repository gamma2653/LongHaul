package net.longhaul.test;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.longhaul.balance.BalanceSystem;
import net.longhaul.client.PackKeys;
import net.longhaul.client.hud.BalanceHud;
import net.longhaul.client.screen.PackScreen;
import net.longhaul.data.Settings;
import net.longhaul.pack.ModSounds;
import net.longhaul.pack.PackLoad;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.Items;

/** Plays through the main features and leaves screenshots in build/run/clientGameTest/screenshots. */
@SuppressWarnings("UnstableApiUsage")
public class LongHaulClientGameTest implements FabricClientGameTest {
    private static final String[] LOAD = {"iron_block 32", "stone 64", "oak_log 10", "oak_log 3", "glass 40", "diamond_pickaxe 1", "white_wool 64"};

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!System.getProperty("longhaul.clientTest", "features").equals("features")) {
            return; // Another run is doing this one.
        }
        Quiet.mute(context);
        TestWorldSave save;
        try (TestSingleplayerContext game = context.worldBuilder().create()) {
            save = game.getWorldSave();
            game.getServer().runCommand("gamemode survival @a");
            game.getServer().runCommand("time set noon");
            game.getServer().runCommand("item replace entity @a armor.chest with longhaul:wooden_frame");
            game.getServer().runCommand("item replace entity @a hotbar.0 with minecraft:bread 5");
            for (int i = 0; i < LOAD.length; i++) {
                game.getServer().runCommand("item replace entity @a inventory." + i + " with minecraft:" + LOAD[i]);
            }
            context.waitTicks(20);
            game.getConnection().waitForChunksRender();

            check(context.computeOnClient(c -> Settings.client().frames().size() == 4), "settings reached the client");
            check(context.computeOnClient(c -> PackLoad.of(c.player).height() == LOAD.length), "client sees its load");
            context.takeScreenshot("longhaul-first-person");

            context.runOnClient(c -> c.options.setCameraType(CameraType.THIRD_PERSON_BACK));
            context.waitTicks(5);
            context.takeScreenshot("longhaul-back");
            context.getInput().lookAt(60, 10);
            context.waitTicks(5);
            context.takeScreenshot("longhaul-back-side");
            context.runOnClient(c -> c.options.setCameraType(CameraType.FIRST_PERSON));

            leanKeysReplaceDropAndInventory(context, game);

            context.getInput().pressKey(PackKeys.OPEN_PACK);
            context.waitForScreen(PackScreen.class);
            context.waitTicks(5);
            context.takeScreenshot("longhaul-pack-screen");
            context.clickScreenButton("button.longhaul.inventory");
            context.waitForScreen(InventoryScreen.class);
            context.waitTicks(5);
            context.takeScreenshot("longhaul-inventory");
            context.setScreen(() -> null);

            List<Identifier> heard = new CopyOnWriteArrayList<>();
            context.runOnClient(c -> c.getSoundManager().addListener((sound, event, range, loaded) -> heard.add(sound.getIdentifier())));
            // A shove big enough to show the arc, then one that ends in a stumble.
            game.getServer().runOnServer(server -> BalanceSystem.push(player(server), 0.09F));
            context.waitTicks(6);
            context.takeScreenshot("longhaul-balance");
            game.getServer().runOnServer(server -> BalanceSystem.push(player(server), 0.5F));
            context.waitTicks(10);
            check(context.computeOnClient(c -> PackLoad.of(c.player).height() < LOAD.length), "stumbling costs items");
            for (SoundEvent sound : List.of(ModSounds.CREAK, ModSounds.TUMBLE)) {
                check(heard.contains(sound.location()), sound.location() + " among " + heard);
            }
            context.takeScreenshot("longhaul-stumble");

            walkingAcrossAHillsideTipsTheLoad(context, game);
        }

        int before;
        try (TestSingleplayerContext game = save.open()) {
            context.waitTicks(20);
            before = context.computeOnClient(c -> PackLoad.of(c.player).height());
            check(before >= 3 && before < 6, "the load survives a restart, height " + before);

            game.getServer().runCommand("clear @a");
            context.waitTicks(10);
            context.getInput().pressKey(options -> options.keyInventory);
            context.waitForScreen(InventoryScreen.class);
            context.setScreen(() -> null);
        }
    }

    /** Real key presses on real terrain: no shoves from the test. */
    private static void walkingAcrossAHillsideTipsTheLoad(ClientGameTestContext context, TestSingleplayerContext game) {
        // One block up per block toward +x. Facing +z, downhill is to the right.
        game.getServer().runCommand("execute as @a at @s run tp @s 104.5 ~ 0.5 0 0");
        game.getConnection().waitForChunksRender();
        int ground = game.getServer().computeOnServer(s -> player(s).getBlockY());
        for (int i = 0; i < 9; i++) {
            game.getServer().runCommand("fill %d %d 0 %d %d 60 minecraft:stone".formatted(100 + i, ground, 100 + i, ground + i));
        }
        game.getServer().runCommand("tp @a 104.5 %d 0.5 0 0".formatted(ground + 5));
        for (int i = 0; i < 6; i++) {
            game.getServer().runCommand("item replace entity @a inventory." + i + " with minecraft:oak_log 32");
        }
        context.waitTicks(80); // Let the grace period from the last stumble run out.
        check(context.computeOnClient(c -> PackLoad.of(c.player).height()) == 6, "standing still on a slope is safe");

        context.getInput().holdKey(options -> options.keyUp);
        int ticks;
        try {
            ticks = context.waitFor(c -> PackLoad.of(c.player).height() < 6, 300);
        } catch (AssertionError e) {
            context.takeScreenshot("longhaul-hillside-failed");
            String state = game.getServer().computeOnServer(s -> "at %s, turned %.0f, on ground %s, balance %.3f, load %d, ground %s, mode %s".formatted(player(s).position(),
                    player(s).getYRot(), player(s).onGround(), BalanceSystem.balance(player(s)), PackLoad.of(player(s)).height(),
                    player(s).level().getBlockState(player(s).blockPosition().below()), player(s).gameMode()));
            throw new AssertionError("Expected: the load falls on a hillside, from " + ground + ". Player " + state, e);
        }
        context.getInput().releaseKey(options -> options.keyUp);
        check(ticks > 20, "there is time to react, fell after " + ticks);
        context.runOnClient(c -> c.options.setCameraType(CameraType.THIRD_PERSON_BACK));
        context.waitTicks(3);
        context.takeScreenshot("longhaul-hillside");
        context.runOnClient(c -> c.options.setCameraType(CameraType.FIRST_PERSON));
    }

    private static void leanKeysReplaceDropAndInventory(ClientGameTestContext context, TestSingleplayerContext game) {
        context.getInput().holdKeyFor(PackKeys.LEAN_RIGHT, 8);
        check(context.computeOnClient(c -> c.gui.screen() == null), "E leans instead of opening the inventory");
        context.waitTicks(3);
        check(context.computeOnClient(c -> BalanceHud.balance(c.player) > 0), "leaning right tips the load right");
        context.getInput().holdKeyFor(PackKeys.LEAN_LEFT, 3);
        context.waitTicks(3);
        check(game.getServer().computeOnServer(s -> player(s).getInventory().countItem(Items.BREAD) == 5), "Q leans instead of dropping");
        context.waitTicks(60);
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
