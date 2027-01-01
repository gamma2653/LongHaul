package net.longhaul.test;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.longhaul.road.Outposts;
import net.longhaul.road.Outposts.Outpost;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/** What the tests in a real client have in common. */
@SuppressWarnings("UnstableApiUsage")
final class TestClient {
    private TestClient() {
    }

    /** Test clients open on somebody's desktop, so they make no sound. */
    static void mute(ClientGameTestContext context) {
        context.runOnClient(c -> c.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(0.0));
    }

    /** Ordinary land in place of the flat world that tests get by default. */
    static void normalWorld(WorldCreationUiState creator, String seed) {
        creator.setSeed(seed);
        creator.setWorldType(new WorldCreationUiState.WorldTypeEntry(creator.getSettings().worldgenLoadContext()
                .lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)));
    }

    /** The one player in a singleplayer world. */
    static ServerPlayer player(MinecraftServer server) {
        return server.getPlayerList().getPlayers().getFirst();
    }

    /** @param what what should be true, for the message if it isn't */
    static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError("Failed: " + what);
        }
    }

    /** Waits until the road has been planned this far. */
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
}
