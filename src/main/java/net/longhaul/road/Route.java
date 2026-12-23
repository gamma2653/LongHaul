package net.longhaul.road;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.core.BlockPos;

/**
 * The easiest way between two places.
 *
 * @param path     points along it, start to end
 * @param distance length in blocks
 * @param climb    blocks gained in total
 * @param steepest steepest climb between two points, in percent
 * @param effort   what it takes to walk, in metres of flat ground
 */
public record Route(List<BlockPos> path, int distance, int climb, int steepest, int effort) {
    public static final Route NONE = new Route(List.of(), 0, 0, 0, 0);
    public static final Codec<Route> CODEC = RecordCodecBuilder.create(i -> i.group(
            BlockPos.CODEC.listOf().fieldOf("path").forGetter(Route::path),
            Codec.INT.fieldOf("distance").forGetter(Route::distance),
            Codec.INT.fieldOf("climb").forGetter(Route::climb),
            Codec.INT.fieldOf("steepest").forGetter(Route::steepest),
            Codec.INT.fieldOf("effort").forGetter(Route::effort)
    ).apply(i, Route::new));

    /** The same route, ending at a spot a few steps from where it did. */
    public Route endingAt(BlockPos end) {
        List<BlockPos> moved = new java.util.ArrayList<>(path);
        moved.set(moved.size() - 1, end);
        return new Route(List.copyOf(moved), distance, climb, steepest, effort);
    }

    public BlockPos end() {
        return path.getLast();
    }

    /** Average climb in percent. */
    public int grade() {
        return distance == 0 ? 0 : Math.round(100F * climb / distance);
    }
}
