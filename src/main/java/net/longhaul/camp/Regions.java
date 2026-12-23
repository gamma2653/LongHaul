package net.longhaul.camp;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerLevel;

/**
 * The Overworld divided into named regions of about {@value #SIZE} blocks across. Each square of a grid has one point
 * somewhere in it, and a region is everywhere nearer to its point than to any other. The biome at the point decides what
 * sort of name it gets.
 */
public final class Regions {
    public static final int SIZE = 640;
    private static final Map<Region, String> NAMES = new ConcurrentHashMap<>();

    /** @param x and z of its point */
    public record Region(int cellX, int cellZ, int x, int z) {
        public long key() {
            return (long) cellX << 32 | cellZ & 0xFFFFFFFFL;
        }
    }

    private Regions() {
    }

    public static void clear() {
        NAMES.clear();
    }

    private static Region cell(long seed, int cellX, int cellZ) {
        long h = Names.seed(seed, cellX, cellZ);
        int margin = SIZE / 8;
        int span = SIZE - 2 * margin;
        return new Region(cellX, cellZ, cellX * SIZE + margin + (int) Math.floorMod(h, (long) span),
                cellZ * SIZE + margin + (int) Math.floorMod(h >> 24, (long) span));
    }

    public static Region byKey(long seed, long key) {
        return cell(seed, (int) (key >> 32), (int) key);
    }

    public static Region at(long seed, int x, int z) {
        int cellX = Math.floorDiv(x, SIZE);
        int cellZ = Math.floorDiv(z, SIZE);
        Region best = null;
        double bestDistance = Double.MAX_VALUE;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                Region region = cell(seed, cellX + dx, cellZ + dz);
                double distance = Math.hypot(region.x - x, region.z - z);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = region;
                }
            }
        }
        return best;
    }

    public static String name(ServerLevel level, Region region) {
        return NAMES.computeIfAbsent(region, r -> Names.make(Lands.at(level, r.x, r.z), "region", Names.seed(level.getSeed(), r.x, r.z)));
    }
}
