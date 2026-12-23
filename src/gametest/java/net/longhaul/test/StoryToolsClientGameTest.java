package net.longhaul.test;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.longhaul.client.screen.MapScreen;
import net.longhaul.client.screen.OutpostScreen;
import net.longhaul.data.Settings;
import net.longhaul.pack.PackLoad;
import net.longhaul.road.Cargo;
import net.longhaul.road.Crossings;
import net.longhaul.road.Haul;
import net.longhaul.road.Journey;
import net.longhaul.road.OutpostView;
import net.longhaul.road.Route;
import net.longhaul.road.Stop;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** What keepers show before you take a load on. The views are made up here; the pack and the screens are real. */
@SuppressWarnings("UnstableApiUsage")
public class StoryToolsClientGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        if (!System.getProperty("longhaul.clientTest", "features").equals("features")) {
            return; // Another run is doing this one.
        }
        Quiet.mute(context);
        try (TestSingleplayerContext game = context.worldBuilder().create()) {
            game.getServer().runCommand("gamemode survival @a");
            game.getServer().runCommand("difficulty peaceful");
            game.getServer().runCommand("time set 18000");
            game.getServer().runCommand("item replace entity @a armor.chest with longhaul:wooden_frame");
            context.waitFor(c -> PackLoad.of(c.player).frame().height() == 8);

            offer(context, "ilse", route(new Route.Work(Crossings.Kind.CLIFF, new BlockPos(150, 90, -120), new BlockPos(152, 70, -120), 68)), true);
            context.takeScreenshot("tools-offer-fits");
            offer(context, "vesna", route(new Route.Work(Crossings.Kind.CANYON, new BlockPos(150, 90, 0), new BlockPos(172, 90, 0), 180)), true);
            context.takeScreenshot("tools-offer-canyon");

            for (int i = 0; i < 4; i++) {
                game.getServer().runCommand("item replace entity @a inventory." + i + " with minecraft:stone 64");
            }
            context.waitFor(c -> PackLoad.of(c.player).height() == 4);
            offer(context, "halden", route(new Route.Work(Crossings.Kind.DROP, new BlockPos(-90, 90, 90), new BlockPos(-150, 70, 90), 230)), false);
            context.takeScreenshot("tools-offer-too-big");
            game.getServer().runCommand("item replace entity @a armor.chest with longhaul:redstone_frame");
            game.getServer().runCommand("item replace entity @a inventory.3 with minecraft:air");
            context.waitTicks(10);
            check(context.computeOnClient(c -> buttons(c.gui.screen(), "button.longhaul.accept").getFirst().active), "a bigger frame makes room while you talk");

            game.getServer().runCommand("item replace entity @a armor.chest with longhaul:wooden_frame");
            context.waitTicks(10);
            context.setScreen(() -> new OutpostScreen(view("", Route.NONE, List.of(order("o_bread", 2, 20), order("o_stone", 5, 40), order("o_books", 6, 20)))));
            context.clickScreenButton("button.longhaul.orders");
            context.waitTicks(3);
            context.takeScreenshot("tools-orders");
            check(context.computeOnClient(c -> buttons(c.gui.screen(), "button.longhaul.take").stream().map(b -> b.active).toList()).equals(List.of(true, true, false)),
                    "only orders that fit can be taken");

            game.getServer().runOnServer(s -> {
                var player = s.getPlayerList().getPlayers().getFirst();
                Stop ilse = Settings.server().road().get(4);
                Journey journey = Journey.START.finishStory(100).finishStory(100).finishStory(100);
                journey.withStory(new Haul(1, 0, 1, ilse.key("name"), new BlockPos(300, 80, 0), ilse.cargo(), ilse.key("reason"), 0, -1,
                        route(new Route.Work(Crossings.Kind.CLIFF, new BlockPos(150, 90, -120), new BlockPos(152, 70, -120), 68)))).save(player);
            });
            context.waitFor(c -> Journey.of(c.player).story().isPresent());
            context.setScreen(MapScreen::new);
            context.waitTicks(30);
            context.takeScreenshot("tools-map");
            context.setScreen(() -> null);
        }
    }

    private static Route route(Route.Work work) {
        List<BlockPos> path = new ArrayList<>();
        for (int i = 0; i <= 20; i++) {
            path.add(new BlockPos(i * 16, 80 + (int) (12 * Math.sin(i / 3.0)), 0));
        }
        return new Route(path, 1234, 123, 45, 1444, List.of(work));
    }

    private static OutpostView.Offer order(String name, int count, float weight) {
        Cargo cargo = new Cargo("cargo.longhaul." + name, Identifier.parse("minecraft:hay_block"), weight, count, false);
        return new OutpostView.Offer(List.of(cargo), "order.longhaul." + name.substring(2), 1, "village.longhaul.3", 1240, 22, 14);
    }

    private static OutpostView view(String stop, Route route, List<OutpostView.Offer> offers) {
        return new OutpostView(0, "village.longhaul.0", "", stop.isEmpty() ? OutpostView.Talk.VILLAGE : OutpostView.Talk.OFFER, stop, 0,
                new OutpostView.Land(true, 12, 1, 3, 128, 30), offers, List.of(), 0, route);
    }

    /** Opens an offer and reads it to the end. */
    private static void offer(ClientGameTestContext context, String stop, Route route, boolean fits) {
        context.setScreen(() -> new OutpostScreen(view(stop, route, List.of())));
        context.waitTicks(2);
        for (int page = 1; !context.computeOnClient(c -> buttons(c.gui.screen(), "button.longhaul.next").isEmpty()); page++) {
            if (page >= 4) {
                context.takeScreenshot("tools-" + stop + "-page-" + page);
            }
            context.clickScreenButton("button.longhaul.next");
            context.waitTicks(2);
        }
        context.waitTicks(3);
        check(context.computeOnClient(c -> buttons(c.gui.screen(), "button.longhaul.accept").getFirst().active) == fits, stop + " can be accepted: " + fits);
    }

    /** By text: buttons that can't be pressed wear another style. */
    private static List<Button> buttons(net.minecraft.client.gui.screens.Screen screen, String key) {
        return screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.getMessage().getString().equals(Component.translatable(key).getString())).toList();
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError("Failed: " + what);
        }
    }
}
