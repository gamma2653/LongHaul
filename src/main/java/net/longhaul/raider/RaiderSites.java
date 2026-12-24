package net.longhaul.raider;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;
import net.longhaul.config.BoatsConfig;
import net.longhaul.road.Route;
import net.longhaul.road.RoutePlanner;
import net.minecraft.core.BlockPos;

/** Finds a place for raiders beside a leg of the road, and the way round it. */
public final class RaiderSites {
    /** How far from the road a camp is. */
    static final int NEAREST = 24;
    static final int FURTHEST = 48;
    /** The way round keeps this far from the camp. */
    public static final int BERTH = 56;
    /** Away from keepers' camps and villages. */
    public static final int CLEAR = 160;
    /** The part of the way that counts as the middle of it. */
    private static final float FROM = 0.3F;
    private static final float TO = 0.7F;
    /** Looking for a way round is a whole search, so only for so many places. */
    private static final int TRIES = 6;
    /** How much higher or lower than the road, and how uneven, the ground there may be. */
    private static final int LEVEL = 14;
    private static final int ROUGH = 5;

    /**
     * @param pos    of the camp
     * @param detour the way round
     */
    public record Site(BlockPos pos, Route detour) {
    }

    private RaiderSites() {
    }

    /**
     * @param settle moves a place to where a camp can really be, or returns null
     * @param clear  whether a place is far enough from everybody else's
     * @param most   how much harder the way round may be, as a share of the road's effort
     */
    public static Site find(RoutePlanner.Ground ground, BiPredicate<Integer, Integer> allowed, Route route, Function<BlockPos, BlockPos> settle,
                            Predicate<BlockPos> clear, float most, Random random, BoatsConfig boats) {
        // Every search looks at mostly the same ground, and that is the slow part.
        Map<Long, RoutePlanner.Sample> looked = new HashMap<>();
        RoutePlanner.Ground known = (x, z) -> looked.computeIfAbsent((long) x << 32 | z & 0xFFFFFFFFL, k -> ground.at(x, z));
        List<BlockPos> places = places(route.path());
        Collections.shuffle(places, random);
        int tries = 0;
        for (BlockPos place : places) {
            if (tries >= TRIES) {
                break;
            }
            RoutePlanner.Sample sample = known.at(place.getX(), place.getZ());
            BlockPos site = sample.water() || Math.abs(sample.height() - place.getY()) > LEVEL ? null : settle.apply(place.atY(sample.height()));
            if (site == null || !isLevel(known, site)) {
                continue;
            }
            double off = distance(route.path(), site);
            if (off < NEAREST || off > FURTHEST || !clear.test(site)) {
                continue;
            }
            tries++;
            Route round = RoutePlanner.between(known, (x, z) -> allowed.test(x, z) && Math.hypot(x - site.getX(), z - site.getZ()) > BERTH,
                    route.path().getFirst(), route.end(), boats);
            if (round != null && round.effort() <= route.effort() * (1 + most)) {
                return new Site(site, round);
            }
        }
        return null;
    }

    /** Spots on both sides of the middle of the way, at the height of the road there. */
    private static List<BlockPos> places(List<BlockPos> path) {
        List<BlockPos> out = new ArrayList<>();
        int last = path.size() - 1;
        for (int i = Math.max(1, Math.round(last * FROM)); i <= Math.min(last - 1, Math.round(last * TO)); i++) {
            BlockPos before = path.get(i - 1);
            BlockPos after = path.get(i + 1);
            double dx = after.getX() - before.getX();
            double dz = after.getZ() - before.getZ();
            double length = Math.hypot(dx, dz);
            for (int side : length == 0 ? new int[0] : new int[] {-1, 1}) {
                int off = (NEAREST + FURTHEST) / 2;
                out.add(path.get(i).offset((int) Math.round(-dz / length * off * side), 0, (int) Math.round(dx / length * off * side)));
            }
        }
        return out;
    }

    private static boolean isLevel(RoutePlanner.Ground ground, BlockPos site) {
        for (int i = 0; i < 9; i++) {
            RoutePlanner.Sample sample = ground.at(site.getX() + (i % 3 - 1) * 7, site.getZ() + (i / 3 - 1) * 7);
            if (sample.water() || Math.abs(sample.height() - site.getY()) > ROUGH) {
                return false;
            }
        }
        return true;
    }

    /** From a place to the nearest point of a way, seen from above. */
    public static double distance(List<BlockPos> path, BlockPos pos) {
        double best = path.isEmpty() ? Double.MAX_VALUE : flat(path.getFirst(), pos);
        for (int i = 1; i < path.size(); i++) {
            best = Math.min(best, distance(path.get(i - 1), path.get(i), pos));
        }
        return best;
    }

    public static double distance(BlockPos from, BlockPos to, BlockPos pos) {
        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        double length = dx * dx + dz * dz;
        double at = length == 0 ? 0 : Math.clamp(((pos.getX() - from.getX()) * dx + (pos.getZ() - from.getZ()) * dz) / length, 0.0, 1.0);
        return Math.hypot(from.getX() + dx * at - pos.getX(), from.getZ() + dz * at - pos.getZ());
    }

    static double flat(BlockPos a, BlockPos b) {
        return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
    }

    /** How far along the way somebody passes the camp. */
    public static int along(List<BlockPos> path, BlockPos camp) {
        double walked = 0;
        double nearest = Double.MAX_VALUE;
        double best = 0;
        for (int i = 0; i < path.size(); i++) {
            walked += i == 0 ? 0 : flat(path.get(i - 1), path.get(i));
            if (flat(path.get(i), camp) < nearest) {
                nearest = flat(path.get(i), camp);
                best = walked;
            }
        }
        return (int) Math.round(best);
    }
}
