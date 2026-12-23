package net.longhaul.test;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.longhaul.client.screen.KeeperScreen;
import net.longhaul.client.screen.OutpostScreen;
import net.longhaul.keeper.Request;
import net.longhaul.keeper.Requests;
import net.longhaul.keeper.Requests.Progress;
import net.longhaul.road.Outposts;
import net.longhaul.road.Outposts.Outpost;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Brings a keeper what they ask for, through the real screens. */
@SuppressWarnings("UnstableApiUsage")
public class RequestClientGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        if (!System.getProperty("longhaul.clientTest", "features").equals("features")) {
            return; // Another run is doing this one.
        }
        Quiet.mute(context);
        try (TestSingleplayerContext game = context.worldBuilder().create()) {
            game.getServer().runCommand("gamemode survival @a");
            game.getServer().runCommand("time set noon");
            game.getServer().runCommand("item replace entity @a armor.chest with longhaul:reinforced_frame");
            context.waitTicks(20);
            int id = findAsking(context, game);
            BlockPos pos = game.getServer().computeOnServer(s -> Outposts.get(s).byId(id).pos());
            Vec3 at = Vec3.atBottomCenterOf(pos);
            game.getServer().runCommand("tp @a %.1f %d %.1f 180 15".formatted(at.x, pos.getY(), at.z + 2.2));
            game.getConnection().waitForChunksRender();
            context.waitTicks(10);

            context.getInput().pressKey(options -> options.keyUse);
            context.waitForScreen(OutpostScreen.class);
            context.waitTicks(3);
            context.takeScreenshot("request-talk");
            context.clickScreenButton("button.longhaul.keeper");
            context.waitForScreen(KeeperScreen.class);
            context.clickScreenButton("button.longhaul.asks");
            context.waitTicks(3);
            check(!canHandOver(context), "nothing to hand over yet");
            context.takeScreenshot("request-empty-handed");

            give(game, id);
            context.waitTicks(5);
            check(canHandOver(context), "enough to hand over");
            context.takeScreenshot("request-ready");
            context.clickScreenButton("button.longhaul.hand_over");
            context.waitTicks(5);
            check(game.getServer().computeOnServer(s -> progress(s, id).done()) == 1, "one request is done");
            context.takeScreenshot("request-thanks");
            context.clickScreenButton("button.longhaul.continue");
            context.waitTicks(3);
            check(!canHandOver(context), "the next one has to be fetched first");
            context.takeScreenshot("request-next");

            give(game, id);
            context.waitTicks(5);
            context.clickScreenButton("button.longhaul.hand_over");
            context.waitTicks(5);
            check(game.getServer().computeOnServer(s -> progress(s, id).done()) == 2, "two are done");
            context.setScreen(() -> null);
            // One of the first two is a camp upgrade.
            for (int i = 0; i < 40 && game.getServer().computeOnServer(s -> Outposts.get(s).byId(id).stage()) == 0; i++) {
                context.waitTicks(10);
            }
            check(game.getServer().computeOnServer(s -> Outposts.get(s).byId(id).stage()) == 1, "the camp has grown");
        }
    }

    /** Sets camps up around the player until one has a keeper who asks for something. */
    private static int findAsking(ClientGameTestContext context, TestSingleplayerContext game) {
        for (int i = 0; i < 10; i++) {
            int[] offset = {24 + 24 * (i / 4), 0};
            BlockPos by = new BlockPos(i % 4 < 2 ? offset[i % 2] : -offset[i % 2], 0, i % 4 < 2 ? offset[1 - i % 2] : -offset[1 - i % 2]);
            int id = game.getServer().computeOnServer(s -> Outposts.get(s).addWayside("Larch Fire", "Sigrid", player(s).blockPosition().offset(by)).id);
            for (int wait = 0; wait < 40 && game.getServer().computeOnServer(s -> Outposts.get(s).byId(id).keeper() == null); wait++) {
                context.waitTicks(10);
            }
            if (game.getServer().computeOnServer(s -> Outposts.get(s).byId(id).keeper() != null && progress(s, id).open().isPresent())) {
                return id;
            }
        }
        throw new AssertionError("Failed: nobody asks for anything");
    }

    private static Progress progress(MinecraftServer server, int id) {
        Outpost here = Outposts.get(server).byId(id);
        return Requests.progress(player(server), here);
    }

    /** What the open request is for, straight into the pack. */
    private static void give(TestSingleplayerContext game, int id) {
        game.getServer().runOnServer(s -> {
            Request request = progress(s, id).open().orElseThrow();
            var item = request.want().tag() ? BuiltInRegistries.ITEM.getTagOrEmpty(request.tag()).iterator().next().value()
                    : BuiltInRegistries.ITEM.getValue(request.want().id());
            player(s).getInventory().add(new ItemStack(item, request.count()));
        });
    }

    private static boolean canHandOver(ClientGameTestContext context) {
        String text = Component.translatable("button.longhaul.hand_over").getString();
        return context.computeOnClient(c -> c.gui.screen().children().stream()
                .anyMatch(w -> w instanceof Button b && b.getMessage().getString().equals(text) && b.active));
    }

    private static ServerPlayer player(MinecraftServer server) {
        return server.getPlayerList().getPlayers().getFirst();
    }

    private static void check(boolean condition, String what) {
        if (!condition) {
            throw new AssertionError("Failed: " + what);
        }
    }
}
