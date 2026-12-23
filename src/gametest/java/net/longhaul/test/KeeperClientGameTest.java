package net.longhaul.test;

import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.longhaul.client.screen.KeeperScreen;
import net.longhaul.client.screen.OutpostScreen;
import net.longhaul.keeper.KeeperBusiness;
import net.longhaul.keeper.KeeperStore;
import net.longhaul.road.Cargo;
import net.longhaul.road.Deliveries;
import net.longhaul.road.Haul;
import net.longhaul.road.Journey;
import net.longhaul.road.Outposts;
import net.longhaul.road.Outposts.Outpost;
import net.longhaul.road.Parcel;
import net.longhaul.road.Route;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** Leaves things with a keeper and buys from them, through the real screens. */
@SuppressWarnings("UnstableApiUsage")
public class KeeperClientGameTest implements FabricClientGameTest {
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
            int id = game.getServer().computeOnServer(s -> Outposts.get(s).addWayside("Larch Fire", "Sigrid", player(s).blockPosition().offset(24, 0, 0)).id);
            await(context, game, id, "a keeper", o -> o.keeper() != null);
            stand(context, game, id);

            // A stranger can only trade.
            openKeeper(context);
            context.takeScreenshot("keeper-stranger");
            context.setScreen(() -> null);

            // Bringing something makes a friend, and the camp grows.
            game.getServer().runOnServer(s -> {
                Outpost here = Outposts.get(s).byId(id);
                Haul haul = new Haul(1, id, id, here.name, here.pos(), List.of(new Cargo("cargo.longhaul.o_bread", Items.HAY_BLOCK.builtInRegistryHolder().key().identifier(), 1, 1, false)),
                        "order.longhaul.bread", 12, -1, Route.NONE);
                Journey.of(player(s)).withOrder(haul).save(player(s));
                Parcel.create(player(s), haul, 100).forEach(p -> Parcel.load(player(s), p));
                Deliveries.talk(player(s), here);
            });
            await(context, game, id, "a grown camp", o -> o.stage() > 0);
            context.setScreen(() -> null);
            stand(context, game, id);
            openKeeper(context);

            context.clickScreenButton("button.longhaul.leave_fire");
            context.waitForScreen(ContainerScreen.class);
            game.getServer().runOnServer(s -> {
                player(s).containerMenu.getSlot(0).set(new ItemStack(Items.RAW_IRON, 32));
                player(s).containerMenu.getSlot(1).set(new ItemStack(Items.BEEF, 10));
                player(s).containerMenu.getSlot(2).set(new ItemStack(Items.DIAMOND, 1));
            });
            context.waitTicks(3);
            context.takeScreenshot("keeper-box");
            context.runOnClient(c -> c.player.closeContainer());
            context.waitForScreen(KeeperScreen.class);
            check(game.getServer().computeOnServer(s -> jobs(s, id).size()) == 2, "two stacks are minded");
            check(game.getServer().computeOnServer(s -> player(s).getInventory().countItem(Items.DIAMOND)) == 1, "the diamond comes back");

            context.clickScreenButton("button.longhaul.leave_seeds");
            context.waitForScreen(ContainerScreen.class);
            game.getServer().runOnServer(s -> player(s).containerMenu.getSlot(0).set(new ItemStack(Items.CARROT, 16)));
            context.waitTicks(2);
            context.runOnClient(c -> c.player.closeContainer());
            context.waitForScreen(KeeperScreen.class);

            // Some time ago.
            game.getServer().runOnServer(s -> {
                KeeperStore.get(s).setJobs(id, player(s).getUUID(), jobs(s, id).stream().map(j ->
                        new KeeperStore.Job(j.id(), j.kind(), j.input(), j.result(), j.started() - 2500, j.ticks(), j.taken())).toList());
                KeeperBusiness.show(player(s), Outposts.get(s).byId(id), true);
            });
            context.waitTicks(5);
            context.takeScreenshot("keeper-mind");
            context.clickScreenButton("button.longhaul.collect");
            context.waitTicks(5);
            check(game.getServer().computeOnServer(s -> player(s).getInventory().countItem(Items.IRON_INGOT)) >= 12, "ingots");

            context.clickScreenButton("button.longhaul.trade");
            context.waitTicks(3);
            context.takeScreenshot("keeper-trade");
            int before = game.getServer().computeOnServer(s -> player(s).getInventory().countItem(Items.EMERALD));
            context.clickScreenButton("button.longhaul.buy");
            context.waitTicks(5);
            check(game.getServer().computeOnServer(s -> player(s).getInventory().countItem(Items.EMERALD)) < before, "paid");
            check(context.computeOnClient(c -> c.gui.screen() instanceof KeeperScreen), "the screen stays open");
            context.takeScreenshot("keeper-bought");
            context.clickScreenButton("button.longhaul.talk");
            context.waitForScreen(OutpostScreen.class);
            context.setScreen(() -> null);
        }
    }

    private static void openKeeper(ClientGameTestContext context) {
        context.getInput().pressKey(options -> options.keyUse);
        context.waitForScreen(OutpostScreen.class);
        context.waitTicks(3);
        context.takeScreenshot("keeper-tabs");
        context.clickScreenButton("button.longhaul.keeper");
        context.waitForScreen(KeeperScreen.class);
        context.waitTicks(3);
    }

    private static void stand(ClientGameTestContext context, TestSingleplayerContext game, int id) {
        BlockPos pos = game.getServer().computeOnServer(s -> Outposts.get(s).byId(id).pos());
        Vec3 at = Vec3.atBottomCenterOf(pos);
        game.getServer().runCommand("tp @a %.1f %d %.1f 180 15".formatted(at.x, pos.getY(), at.z + 2.2));
        game.getConnection().waitForChunksRender();
        context.waitTicks(10);
    }

    private static void await(ClientGameTestContext context, TestSingleplayerContext game, int id, String what, java.util.function.Predicate<Outpost> test) {
        for (int i = 0; i < 40; i++) {
            if (game.getServer().computeOnServer(s -> test.test(Outposts.get(s).byId(id)))) {
                return;
            }
            context.waitTicks(10);
        }
        check(false, what);
    }

    private static List<KeeperStore.Job> jobs(MinecraftServer server, int id) {
        return KeeperStore.get(server).jobs(id, player(server).getUUID());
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
