package net.longhaul.road;

import com.mojang.serialization.Codec;
import net.longhaul.road.RoutePlanner.Ground;
import net.longhaul.road.RoutePlanner.Sample;
import net.longhaul.works.BridgeKitItem;
import net.longhaul.works.RopeLadderBlock;
import net.longhaul.works.Ziplines;
import net.minecraft.core.BlockPos;
import net.minecraft.util.StringRepresentable;

/**
 * Finds places where a road tool beats walking: cliffs for a rope ladder, canyons for a bridge and drops for a zipline.
 *
 * <p>{@link RoutePlanner} looks at the ground every {@value RoutePlanner#STEP} blocks. This looks at the line between two
 * of its points every {@value #FINE}, to tell a cliff from a steep hill.
 */
public final class Crossings {
    static final int FINE = 2;
    /** Lower than this, a pile of dirt does as well. */
    static final int LOWEST_CLIFF = 8;
    /**
     * A ladder only unrolls downwards. From below, each one can be hung about six blocks up, and the keeper hands over two.
     */
    static final int HIGHEST_CLIMB = 12;
    private static final int NARROWEST = 4;
    private static final int DEEP = 6;
    /** How far apart in height two banks may be. A block or two of earth evens that out. */
    private static final int LEVEL = 2;
    /** More than this between two samples is a wall, not a slope. */
    private static final int WALL = 4;
    private static final int LEAST_DROP = 4;
    /** What water costs next to walking. The little there is around a crossing isn't worth getting a boat out for. */
    private static final float SWIM = 2.5F;

    /** What lies across the way. */
    public enum Kind implements StringRepresentable {
        CLIFF("cliff"), CANYON("canyon"), DROP("drop");

        public static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);
        private final String name;

        Kind(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }

        /** How many steps of the planner's grid one of these can take. */
        int reach() {
            return switch (this) {
                case CLIFF -> 1;
                case CANYON -> 3;
                case DROP -> Ziplines.LONGEST / RoutePlanner.STEP;
            };
        }

        /** Ladders and bridges go straight ahead. A rope can go any way. */
        boolean anyWay() {
            return this == DROP;
        }
    }

    /**
     * A way across, with a tool.
     *
     * @param from where the tool goes on this side, in the first free block above the ground
     * @param to   where it ends
     * @param cost what it takes to get from the first point asked about to the second. With the tool, the crossing itself
     *             is no harder than flat ground
     */
    record Crossing(Kind kind, BlockPos from, BlockPos to, float cost) {
    }

    private Crossings() {
    }

    /** The ground along a line, evenly spaced. Only looked at where it's asked for. */
    private static final class Line {
        final Ground ground;
        final BlockPos start;
        final BlockPos end;
        final Sample[] samples;
        final float spacing;

        Line(Ground ground, BlockPos start, BlockPos end) {
            this.ground = ground;
            this.start = start;
            this.end = end;
            double length = Math.hypot(end.getX() - start.getX(), end.getZ() - start.getZ());
            samples = new Sample[Math.max(1, (int) Math.round(length / FINE)) + 1];
            spacing = (float) (length / last());
        }

        Sample sample(int i) {
            if (samples[i] == null) {
                samples[i] = ground.at(at(start.getX(), end.getX(), i, last()), at(start.getZ(), end.getZ(), i, last()));
            }
            return samples[i];
        }

        private static int at(int from, int to, int i, int steps) {
            return from + Math.round((to - from) * (float) i / steps);
        }

        int last() {
            return samples.length - 1;
        }

        int height(int i) {
            return sample(i).height();
        }

        boolean water(int i) {
            return sample(i).water();
        }

        BlockPos pos(int i) {
            return new BlockPos(at(start.getX(), end.getX(), i, last()), height(i), at(start.getZ(), end.getZ(), i, last()));
        }

        /** What it takes to walk part of the line, or infinity if there is another wall in it. */
        float walk(int from, int to) {
            float cost = 0;
            int step = RoutePlanner.STEP / FINE;
            for (int i = from; i < to; i++) {
                if (Math.abs(height(i + 1) - height(i)) > WALL) {
                    return Float.POSITIVE_INFINITY;
                }
            }
            for (int i = from; i < to; i += step) {
                int next = Math.min(to, i + step);
                cost += RoutePlanner.stepCost((next - i) * spacing, height(next) - height(i)) * (water(next) ? SWIM : 1);
            }
            return cost;
        }

        /** The crossing between two samples, or null if the rest of the line can't be walked. */
        Crossing crossing(Kind kind, int from, int to) {
            float cost = walk(0, from) + (to - from) * spacing + walk(to, last());
            return Float.isInfinite(cost) ? null : new Crossing(kind, pos(from), pos(to), cost);
        }
    }

    /** The first crossing of this kind on the straight line between two points, or null. */
    static Crossing find(Kind kind, Ground ground, BlockPos start, BlockPos end) {
        return switch (kind) {
            case CLIFF -> cliff(ground, start, end);
            case CANYON -> canyon(ground, start, end);
            case DROP -> drop(ground, start, end);
        };
    }

    /** A sheer face: all of its height within two samples. */
    static Crossing cliff(Ground ground, BlockPos start, BlockPos end) {
        Line line = new Line(ground, start, end);
        for (int i = 0; i < line.last(); i++) {
            int side = Integer.signum(line.height(i + 1) - line.height(i));
            int foot = i;
            while (foot < line.last() && (line.height(foot + 1) - line.height(foot)) * side > WALL) {
                foot++;
            }
            if (foot == i) {
                continue;
            }
            int rise = line.height(foot) - line.height(i);
            boolean fits = Math.abs(rise) >= LOWEST_CLIFF && rise <= HIGHEST_CLIMB && -rise <= RopeLadderBlock.LENGTH;
            return fits && foot - i <= 2 && !line.water(i) && !line.water(foot) ? line.crossing(Kind.CLIFF, i, foot) : null;
        }
        return null;
    }

    /** Two banks at about the same height, with nothing but a long way down or water between them. */
    static Crossing canyon(Ground ground, BlockPos start, BlockPos end) {
        Line line = new Line(ground, start, end);
        for (int i = 0; i < line.last(); i++) {
            if (line.water(i)) {
                continue;
            }
            for (int j = i + 1; j <= line.last() && (j - i) * line.spacing <= BridgeKitItem.LONGEST; j++) {
                boolean bank = !line.water(j) && Math.abs(line.height(j) - line.height(i)) <= LEVEL;
                if (bank && (j - i) * line.spacing >= NARROWEST && isOpen(line, i, j)) {
                    Crossing crossing = line.crossing(Kind.CANYON, i, j);
                    if (crossing != null) {
                        return crossing;
                    }
                }
                if (!line.water(j) && line.height(j) > line.height(i) - DEEP + LEVEL) {
                    break;
                }
            }
        }
        return null;
    }

    private static boolean isOpen(Line line, int from, int to) {
        int bank = Math.min(line.height(from), line.height(to));
        for (int i = from + 1; i < to; i++) {
            if (!line.water(i) && line.height(i) > bank - DEEP) {
                return false;
            }
        }
        return to > from + 1;
    }

    /** From a high edge down to the second point, with room under the rope for a rider. */
    static Crossing drop(Ground ground, BlockPos start, BlockPos end) {
        Line line = new Line(ground, start, end);
        if (line.water(line.last())) {
            return null;
        }
        for (int i = 0; i < line.last() && i * line.spacing < RoutePlanner.STEP; i++) {
            if (!line.water(i) && isClear(line, i)) {
                Crossing crossing = line.crossing(Kind.DROP, i, line.last());
                if (crossing != null) {
                    return crossing;
                }
            }
        }
        return null;
    }

    /** The same limits as {@link Ziplines#tie}, with a steeper slope so that small bumps don't matter. */
    private static boolean isClear(Line line, int from) {
        float flat = (line.last() - from) * line.spacing;
        int fall = line.height(from) - line.height(line.last());
        double length = Math.hypot(flat, fall);
        if (length < Ziplines.SHORTEST || length > Ziplines.LONGEST || fall < Math.max(LEAST_DROP, length / 8)) {
            return false;
        }
        // Coarse first: most lines hit something big.
        for (int step = 8; step > 0; step /= 2) {
            for (int i = from + step; i < line.last(); i += step) {
                double along = length * (i - from) / (line.last() - from);
                // The rope is tied near the top of the anchor.
                int rope = (int) Math.floor(line.height(from) + 0.8 - fall * along / length);
                boolean rider = along > 3 && along < length - 3;
                if (line.height(i) > (rider ? rope - 1 : rope)) {
                    return false;
                }
            }
        }
        return true;
    }
}
