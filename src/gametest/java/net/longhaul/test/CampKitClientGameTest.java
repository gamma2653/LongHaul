package net.longhaul.test;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.longhaul.item.ModItems;
import net.longhaul.works.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;

/** Pitches a camp kit with real clicks, looks at it, and packs it up again. */
@SuppressWarnings("UnstableApiUsage")
public class CampKitClientGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        if (!System.getProperty("longhaul.clientTest", "features").equals("features")) {
            return; // Another run is doing this one.
        }
        Quiet.mute(context);
        try (TestSingleplayerContext game = context.worldBuilder().create()) {
            game.getServer().runCommand("gamemode survival @a");
            game.getServer().runCommand("time set noon");
            game.getServer().runCommand("kill @e[type=!player]");
            game.getServer().runCommand("item replace entity @a hotbar.0 with longhaul:camp_kit");
            game.getServer().runCommand("execute as @a at @s run tp @s ~ ~ ~ 0 40");
            context.waitTicks(20);
            game.getConnection().waitForChunksRender();

            BlockPos ground = context.computeOnClient(c -> ((BlockHitResult) c.hitResult).getBlockPos());
            context.getInput().pressKey(options -> options.keyUse);
            context.waitFor(c -> c.level.getBlockState(ground.above()).is(ModBlocks.KIT_CAMPFIRE));
            check(context.computeOnClient(c -> c.player.getMainHandItem().isEmpty()), "the kit is used up");
            context.waitTicks(20);
            context.takeScreenshot("camp-kit-front");
            game.getServer().runCommand("tp @a %d %d %d facing %d %d %d".formatted(
                    ground.getX() + 5, ground.getY() + 4, ground.getZ() - 2, ground.getX(), ground.getY() + 1, ground.getZ() + 2));
            context.waitTicks(10);
            context.takeScreenshot("camp-kit-side");
            game.getServer().runCommand("tp @a %d %d %d facing %d %d %d".formatted(
                    ground.getX() - 4, ground.getY() + 3, ground.getZ() + 7, ground.getX(), ground.getY() + 1, ground.getZ() + 2));
            context.waitTicks(10);
            context.takeScreenshot("camp-kit-back");

            // From the step between the fire and the tent, into bed.
            game.getServer().runCommand("time set midnight");
            game.getServer().runCommand("difficulty peaceful");
            game.getServer().runCommand("tp @a %d.5 %d %d.5 0 54".formatted(ground.getX(), ground.getY() + 1, ground.getZ() + 1));
            context.waitTicks(10);
            context.getInput().pressKey(options -> options.keyUse);
            context.waitFor(c -> c.player.isSleeping());
            check(game.getServer().computeOnServer(s -> s.getPlayerList().getPlayers().getFirst().getRespawnConfig() != null), "wakes here from now on");
            context.waitFor(c -> !c.player.isSleeping(), 200);
            context.waitTicks(10);
            context.takeScreenshot("camp-kit-woken");
            context.setScreen(() -> null);

            game.getServer().runCommand("tp @a %d.5 %d %d.5 0 32".formatted(ground.getX(), ground.getY() + 1, ground.getZ() - 2));
            context.waitTicks(10);
            context.getInput().holdKey(options -> options.keyShift);
            context.waitTicks(5);
            context.getInput().pressKey(options -> options.keyUse);
            context.waitFor(c -> c.level.getBlockState(ground.above()).isAir());
            context.getInput().releaseKey(options -> options.keyShift);
            context.waitTicks(5);
            check(context.computeOnClient(c -> c.player.getInventory().countItem(ModItems.CAMP_KIT)) == 1, "and comes back");
            context.takeScreenshot("camp-kit-packed");
        }
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError("Failed: " + what);
        }
    }
}
