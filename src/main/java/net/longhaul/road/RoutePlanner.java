package net.longhaul.road;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.PriorityQueue;
import java.util.function.BiPredicate;
import net.longhaul.config.BoatsConfig;
import net.minecraft.core.BlockPos;

/**
 * Finds the easiest way over the terrain, and uses it to choose where deliveries go.
 *
 * <p>Works on a grid of {@value #STEP} blocks. Each step costs its length, more for climbing, more still for steep
 * climbing, and a little for going down. Water near land is easier than walking, because there it's calm enough for a
 * loaded boat, and it gets harder further out. Getting into and out of the boat costs something too. The search spreads
 * out from the start, so it knows the cheapest way to everywhere in reach, and a destination can be picked by how hard
 * its best route really is.
 */
public final class RoutePlanner {
    public static final int STEP = 16;
    private static final int MAX_CELLS = 120_000;
    private static final int MAX_POINTS = 96;
    private static final float CAMP_BONUS = 0.35F;
    /** Two outposts closer than this would share their land. */
    private static final int CAMP_ROOM = 128;
    /** A tool has to save this much of the walk to be worth leading somebody to. */
    private static final float WORTHWHILE = 0.15F;
    private static final int LEAST_SAVED = 60;
    /** How often to look at the ground for crossings. About as often as the search on foot does for the longest legs. */
    private static final int MAX_LOOKS = 20_000;
    /** Outweighs everything but ending up in water. */
    private static final float CROSSING_BONUS = 5;

    /** @param height the first free block above the surface */
    public record Sample(int height, boolean water) {
    }

    @FunctionalInterface
    public interface Ground {
        Sample at(int x, int z);
    }

    private static final class Cell {
        final int cx;
        final int cz;
        final Sample ground;
        Cell from;
        float cost = Float.MAX_VALUE;
        float length;
        float climb;
        float steepest;
        float water;
        /** What a block of this ground costs next to walking, or 0 while not worked out. */
        float ease;
        boolean settled;
        /** The easiest way here that uses one tool, and what it crosses. */
        float toolCost = Float.MAX_VALUE;
        Crossings.Crossing tool;

        Cell(int cx, int cz, Sample ground) {
            this.cx = cx;
            this.cz = cz;
            this.ground = ground;
        }

        float grade() {
            return length == 0 ? 0 : climb / length;
        }

        /** How much of the way here is by water. */
        float share() {
            return length == 0 ? 0 : water / length;
        }
    }

    private record Entry(Cell cell, float priority) {
    }

    /** Two places a tool might join, and what it could save at best. */
    private record Span(Cell from, Cell to, float saves) {
    }

    private final Ground ground;
    private final BiPredicate<Integer, Integer> allowed;
    private final BlockPos start;
    private final BoatsConfig boats;
    private final Long2ObjectOpenHashMap<Cell> cells = new Long2ObjectOpenHashMap<>();

    private RoutePlanner(Ground ground, BiPredicate<Integer, Integer> allowed, BlockPos start, BoatsConfig boats) {
        this.ground = ground;
        this.allowed = allowed;
        this.start = start;
        this.boats = boats;
    }

    /** What one step costs on foot. {@code rise} is negative going down. */
    static float stepCost(float length, float rise) {
        float grade = Math.abs(rise) / length;
        float slope = rise > 0 ? 1 + 4 * grade + 4 * grade * grade : 1 + grade + 2 * grade * grade;
        return length * slope;
    }

    /** What a block of this ground costs next to walking on the flat: 1 on land, and by the distance to land on water. */
    private float ease(Cell cell) {
        if (cell.ease == 0) {
            cell.ease = cell.ground.water ? waterCost(shore(cell), boats) : 1;
        }
        return cell.ease;
    }

    /** @param shore cells to the nearest land, 1 for water right beside it */
    static float waterCost(int shore, BoatsConfig boats) {
        BoatsConfig.Crossing c = boats.crossing();
        int far = reach(boats);
        float out = far <= 1 ? 0 : Math.clamp((shore - 1F) / (far - 1), 0F, 1F);
        return c.calmCost() + (c.openCost() - c.calmCost()) * out;
    }

    /** Cells from land at which water is as open as it gets. */
    private static int reach(BoatsConfig boats) {
        return Math.ceilDiv(boats.sea().farShore(), STEP);
    }

    private int shore(Cell cell) {
        int far = reach(boats);
        for (int ring = 1; ring < far; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    Cell near = Math.max(Math.abs(dx), Math.abs(dz)) == ring ? cell(cell.cx + dx, cell.cz + dz) : null;
                    if (near != null && !near.ground.water) {
                        return ring;
                    }
                }
            }
        }
        return far;
    }

    /** Getting into the boat, or out of it. */
    private float portage(Cell from, Cell to) {
        return from.ground.water == to.ground.water ? 0 : boats.crossing().portageCost();
    }

    /** 0 for a leg that is partly by boat, up to {@code share_weight} for one that is all on foot or all afloat. */
    static float shareScore(float share, BoatsConfig.Crossing c) {
        float off = share < c.minShare() ? 1 - share / c.minShare()
                : share > c.maxShare() ? (share - c.maxShare()) / (1 - c.maxShare()) : 0;
        return c.shareWeight() * off;
    }

    public static Route choose(Ground ground, BiPredicate<Integer, Integer> allowed, BlockPos start,
                               float minEffort, float target, float grade, Collection<BlockPos> visited) {
        return choose(ground, allowed, start, minEffort, target, grade, visited, List.of(), null, BoatsConfig.DEFAULT);
    }

    /** How hard a delivery will be aimed at being. */
    static float aim(float minEffort, float target) {
        return Math.max(target, minEffort * 1.05F);
    }

    /** The same with the usual costs for water. */
    public static Route choose(Ground ground, BiPredicate<Integer, Integer> allowed, BlockPos start, float minEffort, float target, float grade,
                               Collection<BlockPos> visited, Collection<BlockPos> camps, Crossings.Kind crossing) {
        return choose(ground, allowed, start, minEffort, target, grade, visited, camps, crossing, BoatsConfig.DEFAULT);
    }

    /**
     * Picks the destination for a delivery.
     *
     * <p>With a crossing, looks for a way that a road tool would make much shorter. The route is still the one without the
     * tool, and {@link Route#works} says where the tool goes. It's empty if there is no such place in reach.
     *
     * @param minEffort the route must be at least this hard
     * @param target    how hard it should be
     * @param grade     the average climb to look for
     * @param visited   places to keep away from, so the road leads somewhere new
     * @param camps     places where there will be a camp anyway. One of these is taken if it's about as good, and
     *                  otherwise somewhere well away from all of them
     * @param crossing  what should lie across the straight way, or null
     * @param boats     what water costs, and how much of it to look for
     */
    public static Route choose(Ground ground, BiPredicate<Integer, Integer> allowed, BlockPos start, float minEffort, float target, float grade,
                               Collection<BlockPos> visited, Collection<BlockPos> camps, Crossings.Kind crossing, BoatsConfig boats) {
        float aim = aim(minEffort, target);
        RoutePlanner planner = new RoutePlanner(ground, allowed, start, boats);
        planner.search(null, aim * 1.15F);
        if (crossing != null) {
            planner.searchWithTool(crossing, Math.max(minEffort, aim * 0.9F));
        }

        Cell best = null;
        BlockPos camp = null;
        float bestScore = Float.MAX_VALUE;
        for (BlockPos site : camps) {
            Cell cell = planner.cells.get(key(Math.round((site.getX() - start.getX()) / (float) STEP), Math.round((site.getZ() - start.getZ()) / (float) STEP)));
            if (cell != null && cell.settled && cell.cost >= Math.max(minEffort, aim * 0.9F)) {
                float score = planner.score(cell, aim, grade, visited) - CAMP_BONUS - planner.crossingBonus(cell);
                if (score < bestScore) {
                    bestScore = score;
                    best = cell;
                    camp = site;
                }
            }
        }
        for (Cell cell : planner.cells.values()) {
            if (!cell.settled || cell.cost < Math.max(minEffort, aim * 0.9F)) {
                continue;
            }
            float score = planner.score(cell, aim, grade, visited) - planner.crossingBonus(cell);
            for (BlockPos site : camps) {
                score += Math.hypot(planner.x(cell) - site.getX(), planner.z(cell) - site.getZ()) < CAMP_ROOM ? 2 : 0;
            }
            if (score < bestScore) {
                bestScore = score;
                best = cell;
                camp = null;
            }
        }
        if (best == null) {
            return null;
        }
        Route route = planner.trace(best).withWorks(planner.works(best));
        return camp == null ? route : route.endingAt(camp);
    }

    /** Whether one tool makes the way here clearly shorter. */
    private static boolean isWorthATool(Cell cell) {
        return cell.cost - cell.toolCost >= Math.max(LEAST_SAVED, cell.cost * WORTHWHILE);
    }

    private float crossingBonus(Cell cell) {
        return isWorthATool(cell) ? CROSSING_BONUS : 0;
    }

    private List<Route.Work> works(Cell cell) {
        return isWorthATool(cell)
                ? List.of(new Route.Work(cell.tool.kind(), cell.tool.from(), cell.tool.to(), Math.round(cell.cost - cell.toolCost))) : List.of();
    }

    /**
     * After the search without tools, finds the easiest ways that use a tool once. Once, because that's what a keeper hands over.
     *
     * @param nearest the least effort a destination takes
     */
    private void searchWithTool(Crossings.Kind kind, float nearest) {
        // What a tool saves further on, it saves right behind the crossing too. So most pairs of places can be ruled out
        // without looking at the ground again, which is the slow part. The rest are looked at best first.
        float worthwhile = Math.max(LEAST_SAVED, nearest * WORTHWHILE);
        List<Span> spans = new ArrayList<>();
        int reach = kind.reach();
        for (Cell cell : cells.values()) {
            if (!cell.settled || cell.ground.water) {
                continue;
            }
            for (int dx = -reach; dx <= reach; dx++) {
                for (int dz = -reach; dz <= reach; dz++) {
                    if (dx == 0 && dz == 0 || !kind.anyWay() && dx != 0 && dz != 0 || dx * dx + dz * dz > reach * reach) {
                        continue;
                    }
                    Cell next = cells.get(key(cell.cx + dx, cell.cz + dz));
                    float saves = next == null || !next.settled ? 0 : next.cost - cell.cost - STEP * (float) Math.hypot(dx, dz);
                    if (saves >= worthwhile && (kind != Crossings.Kind.DROP || mayHangFree(cell, next))) {
                        spans.add(new Span(cell, next, saves));
                    }
                }
            }
        }
        spans.sort((a, b) -> Float.compare(b.saves, a.saves));

        PriorityQueue<Entry> open = new PriorityQueue<>((a, b) -> Float.compare(a.priority, b.priority));
        Long2ObjectOpenHashMap<Sample> looked = new Long2ObjectOpenHashMap<>();
        Ground closer = (x, z) -> looked.computeIfAbsent(key(x, z), k -> ground.at(x, z));
        for (Span span : spans) {
            Cell next = span.to;
            if (next.cost - span.saves >= next.toolCost) {
                continue;
            }
            if (looked.size() > MAX_LOOKS) {
                break;
            }
            Crossings.Crossing crossing = Crossings.find(kind, closer, pos(span.from), pos(next));
            if (crossing != null && span.from.cost + crossing.cost() < next.toolCost) {
                next.toolCost = span.from.cost + crossing.cost();
                next.tool = crossing;
                open.add(new Entry(next, next.toolCost));
            }
        }
        while (!open.isEmpty()) {
            Entry entry = open.poll();
            Cell cell = entry.cell;
            if (entry.priority > cell.toolCost) {
                continue;
            }
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    Cell next = dx == 0 && dz == 0 ? null : cells.get(key(cell.cx + dx, cell.cz + dz));
                    if (next == null || !next.settled) {
                        continue;
                    }
                    float length = dx != 0 && dz != 0 ? STEP * 1.41421356F : STEP;
                    float cost = cell.toolCost + stepCost(length, next.ground.height - cell.ground.height) * ease(next) + portage(cell, next);
                    if (cost < next.toolCost && cost < next.cost) {
                        next.toolCost = cost;
                        next.tool = cell.tool;
                        open.add(new Entry(next, cost));
                    }
                }
            }
        }
    }

    /** Whether a rope between two places clears the ground, as far as the grid shows. */
    private boolean mayHangFree(Cell high, Cell low) {
        int steps = Math.max(Math.abs(low.cx - high.cx), Math.abs(low.cz - high.cz));
        int fall = high.ground.height - low.ground.height;
        for (int i = 1; i < steps; i++) {
            Cell under = cells.get(key(high.cx + Math.round((low.cx - high.cx) * (float) i / steps), high.cz + Math.round((low.cz - high.cz) * (float) i / steps)));
            if (under != null && under.ground.height > high.ground.height - fall * i / steps) {
                return false;
            }
        }
        return fall > 0;
    }

    private BlockPos pos(Cell cell) {
        return new BlockPos(x(cell), cell.ground.height, z(cell));
    }

    private float score(Cell cell, float aim, float grade, Collection<BlockPos> visited) {
        float score = Math.abs(cell.cost / aim - 1) + 2 * Math.max(0, grade - cell.grade()) + (cell.ground.water ? 100 : 0);
        score += shareScore(cell.share(), boats.crossing());
        float spread = aim * 0.6F;
        for (BlockPos other : visited) {
            float distance = (float) Math.hypot(x(cell) - other.getX(), z(cell) - other.getZ());
            score += Math.max(0, 1 - distance / spread);
        }
        return score;
    }

    private static long key(int cx, int cz) {
        return (long) cx << 32 | cz & 0xFFFFFFFFL;
    }

    public static Route between(Ground ground, BiPredicate<Integer, Integer> allowed, BlockPos start, BlockPos end) {
        return between(ground, allowed, start, end, BoatsConfig.DEFAULT);
    }

    /** The easiest route to a known place, or null if there is none within reach. */
    public static Route between(Ground ground, BiPredicate<Integer, Integer> allowed, BlockPos start, BlockPos end, BoatsConfig boats) {
        RoutePlanner planner = new RoutePlanner(ground, allowed, start, boats);
        Cell goal = planner.search(end, Float.MAX_VALUE);
        return goal == null ? null : planner.trace(goal);
    }

    private int x(Cell cell) {
        return start.getX() + cell.cx * STEP;
    }

    private int z(Cell cell) {
        return start.getZ() + cell.cz * STEP;
    }

    private Cell cell(int cx, int cz) {
        long key = key(cx, cz);
        Cell cell = cells.get(key);
        if (cell == null) {
            int x = start.getX() + cx * STEP;
            int z = start.getZ() + cz * STEP;
            if (!allowed.test(x, z)) {
                return null;
            }
            cell = new Cell(cx, cz, ground.at(x, z));
            cells.put(key, cell);
        }
        return cell;
    }

    private Cell search(BlockPos goal, float limit) {
        int gx = goal == null ? 0 : Math.round((goal.getX() - start.getX()) / (float) STEP);
        int gz = goal == null ? 0 : Math.round((goal.getZ() - start.getZ()) / (float) STEP);
        PriorityQueue<Entry> open = new PriorityQueue<>((a, b) -> Float.compare(a.priority, b.priority));
        Cell first = cell(0, 0);
        if (first == null) {
            return null;
        }
        first.cost = 0;
        open.add(new Entry(first, 0));

        while (!open.isEmpty() && cells.size() < MAX_CELLS) {
            Cell cell = open.poll().cell;
            if (cell.settled) {
                continue;
            }
            if (cell.cost > limit) {
                break;
            }
            cell.settled = true;
            if (goal != null && cell.cx == gx && cell.cz == gz) {
                return cell;
            }
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    Cell next = dx == 0 && dz == 0 ? null : cell(cell.cx + dx, cell.cz + dz);
                    if (next == null || next.settled) {
                        continue;
                    }
                    float length = dx != 0 && dz != 0 ? STEP * 1.41421356F : STEP;
                    float rise = next.ground.height - cell.ground.height;
                    float cost = cell.cost + stepCost(length, rise) * ease(next) + portage(cell, next);
                    if (cost < next.cost) {
                        next.cost = cost;
                        next.from = cell;
                        next.length = cell.length + length;
                        next.water = cell.water + (next.ground.water ? length : 0);
                        next.climb = cell.climb + Math.max(0, rise);
                        next.steepest = Math.max(cell.steepest, rise / length);
                        // No step costs less than the easiest water, so the straight line at that price is a safe estimate.
                        float left = goal == null ? 0 : (float) Math.hypot(next.cx - gx, next.cz - gz) * STEP * boats.crossing().cheapest();
                        open.add(new Entry(next, cost + left));
                    }
                }
            }
        }
        return null;
    }

    private Route trace(Cell end) {
        List<BlockPos> path = new ArrayList<>();
        for (Cell cell = end; cell != null; cell = cell.from) {
            path.addFirst(pos(cell));
        }
        List<BlockPos> thinned = path;
        if (path.size() > MAX_POINTS) {
            thinned = new ArrayList<>();
            for (int i = 0; i < MAX_POINTS; i++) {
                thinned.add(path.get(Math.round(i * (path.size() - 1) / (MAX_POINTS - 1F))));
            }
        }
        return new Route(List.copyOf(thinned), Math.round(end.length), Math.round(end.climb), Math.round(end.steepest * 100), (int) Math.ceil(end.cost), List.of(),
                Math.round(end.water));
    }
}
