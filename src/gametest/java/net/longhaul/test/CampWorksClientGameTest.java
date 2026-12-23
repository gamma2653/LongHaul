package net.longhaul.test;

import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.longhaul.camp.CampWorks;
import net.longhaul.camp.CampWorks.Station;
import net.longhaul.road.Outposts;
import net.longhaul.road.Outposts.Outpost;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;

/** The first camp of a new world: somewhere to work, and something to eat. */
@SuppressWarnings("UnstableApiUsage")
public class CampWorksClientGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        if (!System.getProperty("longhaul.clientTest", "features").equals("features")) {
            return; // Another run is doing this one.
        }
        Quiet.mute(context);
        try (TestSingleplayerContext game = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(creator -> {
            creator.setSeed("longhaul");
            creator.setWorldType(new WorldCreationUiState.WorldTypeEntry(creator.getSettings().worldgenLoadContext()
                    .lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)));
        }).create()) {
            game.getServer().runCommand("gamemode survival @a");
            game.getServer().runCommand("difficulty peaceful");
            game.getServer().runCommand("time set noon");
            RoadClientGameTest.waitForStations(context, game, 1);
            RoadClientGameTest.visit(context, game, 0);
            context.waitTicks(25);
            BlockPos pot = game.getServer().computeOnServer(s -> {
                Outpost camp = Outposts.get(s).stations().getFirst();
                for (Station station : List.of(Station.TABLE, Station.FURNACE, Station.STEW_POT)) {
                    check(CampWorks.has(camp, station), "the camp has a " + station);
                    BlockPos at = camp.works().get(station.kind());
                    check(station.stands(s.overworld().getBlockState(at)) && at.closerThan(camp.pos(), 9), station + " stands at " + at);
                }
                return camp.works().get(Station.STEW_POT.kind());
            });
            BlockPos keeper = game.getServer().computeOnServer(s -> Outposts.get(s).stations().getFirst().pos());

            // Peaceful fills you up by itself.
            game.getServer().runCommand("difficulty easy");
            game.getServer().runOnServer(s -> s.getPlayerList().getPlayers().getFirst().getFoodData().setFoodLevel(8));
            aim(context, game, pot, keeper);
            context.takeScreenshot("camp-stew-pot");
            context.getInput().pressKey(options -> options.keyUse);
            context.waitTicks(5);
            check(game.getServer().computeOnServer(s -> s.getPlayerList().getPlayers().getFirst().getFoodData().getFoodLevel()) == 14, "a bowl of stew helps");
            context.takeScreenshot("camp-stew-eaten");

            // The same camp once it has grown as far as it goes, from above.
            game.getServer().runOnServer(s -> {
                Outposts outposts = Outposts.get(s);
                while (outposts.promote(outposts.stations().getFirst())) {
                    // Once more.
                }
            });
            game.getServer().runCommand("gamemode spectator @a");
            context.waitTicks(30);
            check(game.getServer().computeOnServer(s -> Outposts.get(s).stations().getFirst().works().size()) == Station.values().length, "a grown camp has everything");
            context.takeScreenshot("camp-grown-message");
            context.getInput().pressKey(o -> o.keyToggleGui);
            Vec3 middle = Vec3.atCenterOf(keeper);
            look(context, game, middle.add(0, 8, 13), middle);
            game.getConnection().waitForChunksRender();
            context.waitTicks(20);
            context.takeScreenshot("camp-grown-south");
            look(context, game, middle.add(0, 15, 1), middle);
            context.waitTicks(20);
            context.takeScreenshot("camp-grown-above");
            context.getInput().pressKey(o -> o.keyToggleGui);
        }
    }

    /** Stands next to something, on the keeper's side of it, and looks at it. */
    private static void aim(ClientGameTestContext context, TestSingleplayerContext game, BlockPos at, BlockPos from) {
        double dx = from.getX() - at.getX();
        double dz = from.getZ() - at.getZ();
        double length = Math.hypot(dx, dz);
        look(context, game, new Vec3(at.getX() + 0.5 + 2 * dx / length, at.getY(), at.getZ() + 0.5 + 2 * dz / length), Vec3.atCenterOf(at));
    }

    private static void look(ClientGameTestContext context, TestSingleplayerContext game, Vec3 from, Vec3 to) {
        Vec3 way = to.subtract(from.add(0, 1.62, 0));
        double yaw = Math.toDegrees(Math.atan2(-way.x, way.z));
        double pitch = -Math.toDegrees(Math.atan2(way.y, Math.hypot(way.x, way.z)));
        game.getServer().runCommand("tp @a %.2f %.2f %.2f %.1f %.1f".formatted(from.x, from.y, from.z, yaw, pitch));
        context.waitTicks(10);
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError("Failed: " + what);
        }
    }
}
