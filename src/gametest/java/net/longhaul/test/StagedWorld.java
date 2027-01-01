package net.longhaul.test;

import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.longhaul.LongHaul;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;

/** For what isn't a test but sets up scenes in ordinary land: travels to a kind of land and finds the best spot in it. */
@SuppressWarnings("UnstableApiUsage")
abstract class StagedWorld implements FabricClientGameTest {
    /** How far from the camera to look for a spot. */
    private static final int REACH = 110;
    /** How far the land has to be loaded before looking at it. */
    private static final int LOADED = 168;

    protected ClientGameTestContext context;
    protected TestSingleplayerContext game;

    protected interface Score {
        /** Higher is better. Zero and below is unusable. */
        int of(ServerLevel level, BlockPos feet);
    }

    protected void command(String command) {
        game.getServer().runCommand(command);
    }

    protected <T> T onServer(Function<ServerLevel, T> what) {
        return game.getServer().computeOnServer(s -> what.apply(s.overworld()));
    }

    /** Flies to the nearest land of this kind, and waits for it to load. */
    protected void goTo(ResourceKey<Biome> biome) {
        BlockPos at = onServer(l -> {
            var found = l.findClosestBiome3d(b -> b.is(biome), new BlockPos(0, 90, 0), 6400, 32, 64);
            return found == null ? null : found.getFirst();
        });
        if (at == null) {
            throw new AssertionError("no " + biome);
        }
        command("gamemode spectator @a");
        command("tp @a %d 200 %d".formatted(at.getX(), at.getZ()));
        context.waitTicks(20);
        for (int i = 0; i < 90 && !onServer(l -> isLoadedAround(l, at)); i++) {
            context.waitTicks(10);
        }
    }

    private static boolean isLoadedAround(ServerLevel level, BlockPos at) {
        for (int turn = 0; turn < 360; turn += 10) {
            double angle = Math.toRadians(turn);
            for (int far = 40; far <= LOADED; far += 32) {
                if (!level.hasChunk((int) (at.getX() + Math.cos(angle) * far) >> 4, (int) (at.getZ() + Math.sin(angle) * far) >> 4)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** The best dry spot in the open. Null if there is none. */
    protected BlockPos search(Score score) {
        return search((level, p) -> isOpen(level, p.getX(), p.getZ()) && level.getFluidState(p.below()).isEmpty() ? 0 : -1, score);
    }

    /**
     * The best spot in the loaded land around the camera. Null if there is none.
     *
     * @param usable below zero for spots not to look at any further
     */
    protected BlockPos search(Score usable, Score score) {
        return onServer(level -> {
            BlockPos centre = level.players().getFirst().blockPosition();
            BlockPos best = null;
            int bestScore = 0;
            for (int x = centre.getX() - REACH; x <= centre.getX() + REACH; x += 2) {
                for (int z = centre.getZ() - REACH; z <= centre.getZ() + REACH; z += 2) {
                    BlockPos p = new BlockPos(x, ground(level, x, z), z);
                    if (usable.of(level, p) < 0) {
                        continue;
                    }
                    int s = score.of(level, p);
                    if (s > bestScore) {
                        bestScore = s;
                        best = p;
                    }
                }
            }
            LongHaul.LOGGER.info("SPOT {} scores {}", best, bestScore);
            return best;
        });
    }

    /** Height of the land without the trees on it. */
    protected static int ground(ServerLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    }

    /** Height of whatever is on top, leaves too. */
    protected static int top(ServerLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
    }

    /** No tree overhead, and not standing on one. */
    private static boolean isOpen(ServerLevel level, int x, int z) {
        int y = ground(level, x, z);
        return top(level, x, z) == y && level.getBlockState(new BlockPos(x, y - 1, z)).isSolidRender();
    }
}
