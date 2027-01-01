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
 * @param effort   what it takes, in metres of walking over flat ground
 * @param works    places off this route where a road tool makes a shorter way
 * @param water    how much of the distance is by water
 */
public record Route(List<BlockPos> path, int distance, int climb, int steepest, int effort, List<Work> works, int water) {
    /**
     * A crossing that a road tool can make.
     *
     * @param from  this side of it
     * @param to    the other side
     * @param saves how much less effort the whole way takes with the tool
     */
    public record Work(Crossings.Kind kind, BlockPos from, BlockPos to, int saves) {
        static final Codec<Work> CODEC = RecordCodecBuilder.create(i -> i.group(
                Crossings.Kind.CODEC.fieldOf("kind").forGetter(Work::kind),
                BlockPos.CODEC.fieldOf("from").forGetter(Work::from),
                BlockPos.CODEC.fieldOf("to").forGetter(Work::to),
                Codec.INT.optionalFieldOf("saves", 0).forGetter(Work::saves)
        ).apply(i, Work::new));

        /** What the tool has to manage: the height of a cliff, the width of a canyon or the length of a rope. */
        public int size() {
            int across = (int) Math.round(flat(from, to));
            int down = Math.abs(to.getY() - from.getY());
            return switch (kind) {
                case CLIFF -> down;
                case CANYON -> across;
                case DROP -> (int) Math.round(Math.hypot(across, down));
            };
        }
    }

    public static final Route NONE = new Route(List.of(), 0, 0, 0, 0);
    public static final Codec<Route> CODEC = RecordCodecBuilder.create(i -> i.group(
            BlockPos.CODEC.listOf().fieldOf("path").forGetter(Route::path),
            Codec.INT.fieldOf("distance").forGetter(Route::distance),
            Codec.INT.fieldOf("climb").forGetter(Route::climb),
            Codec.INT.fieldOf("steepest").forGetter(Route::steepest),
            Codec.INT.fieldOf("effort").forGetter(Route::effort),
            Work.CODEC.listOf().optionalFieldOf("works", List.of()).forGetter(Route::works),
            Codec.INT.optionalFieldOf("water", 0).forGetter(Route::water)
    ).apply(i, Route::new));

    /** How far apart two places are on the map, whatever their height. */
    public static double flat(BlockPos a, BlockPos b) {
        return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
    }

    /** A route on dry land. */
    public Route(List<BlockPos> path, int distance, int climb, int steepest, int effort) {
        this(path, distance, climb, steepest, effort, List.of());
    }

    /** A route on dry land, with places for a road tool. */
    public Route(List<BlockPos> path, int distance, int climb, int steepest, int effort, List<Work> works) {
        this(path, distance, climb, steepest, effort, works, 0);
    }

    /** The same route, ending at a spot a few steps from where it did. */
    public Route endingAt(BlockPos end) {
        List<BlockPos> moved = new java.util.ArrayList<>(path);
        moved.set(moved.size() - 1, end);
        return new Route(List.copyOf(moved), distance, climb, steepest, effort, works, water);
    }

    public Route withWorks(List<Work> newWorks) {
        return new Route(path, distance, climb, steepest, effort, newWorks, water);
    }

    public BlockPos end() {
        return path.getLast();
    }

    /** Average climb in percent. */
    public int grade() {
        return distance == 0 ? 0 : Math.round(100F * climb / distance);
    }
}
