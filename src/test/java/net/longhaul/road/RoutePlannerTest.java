package net.longhaul.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.longhaul.road.RoutePlanner.Ground;
import net.longhaul.road.RoutePlanner.Sample;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class RoutePlannerTest {
    private static final BlockPos START = new BlockPos(0, 64, 0);
    private static final Ground FLAT = (x, z) -> new Sample(64, false);
    /** Rolling hills, steeper to the east. */
    private static final Ground HILLS = (x, z) ->
            new Sample((int) (90 + Math.sin(x / 60.0) * 24 * Math.clamp(x / 400.0, 0.1, 1.5) + Math.cos(z / 75.0) * 12), false);

    private static Route between(Ground ground, BlockPos to) {
        return RoutePlanner.between(ground, (x, z) -> true, START, to);
    }

    @Test
    void flatGroundCostsItsLength() {
        Route route = between(FLAT, new BlockPos(320, 64, 0));
        assertEquals(320, route.distance());
        assertEquals(320, route.effort());
        assertEquals(0, route.climb());
        assertEquals(START, route.path().getFirst());
        assertEquals(new BlockPos(320, 64, 0), route.end());
    }

    @Test
    void climbingIsHarderThanDescending() {
        Ground ramp = (x, z) -> new Sample(64 + x / 4, false);
        Route up = between(ramp, new BlockPos(320, 0, 0));
        Route down = between(ramp, new BlockPos(-320, 0, 0));
        assertEquals(80, up.climb());
        assertEquals(25, up.steepest());
        assertEquals(25, up.grade());
        assertEquals(0, down.climb());
        assertTrue(up.effort() > down.effort() && down.effort() > 320, up.effort() + " up, " + down.effort() + " down");
    }

    @Test
    void goesRoundAHillThroughTheGap() {
        // A ridge across the way, with a pass at z = 160.
        Ground ridge = (x, z) -> new Sample(Math.abs(x - 160) < 24 && Math.abs(z - 160) > 24 ? 140 : 64, false);
        Route route = between(ridge, new BlockPos(320, 64, 0));
        assertEquals(0, route.climb());
        assertTrue(route.distance() > 320, "took the detour");
    }

    @Test
    void walksAroundALakeButCrossesARiver() {
        Ground lake = (x, z) -> new Sample(63, Math.hypot(x - 160, z) < 80);
        assertTrue(between(lake, new BlockPos(320, 63, 0)).path().stream().noneMatch(p -> Math.hypot(p.getX() - 160, p.getZ()) < 80));
        Ground river = (x, z) -> new Sample(63, x > 150 && x < 170);
        assertNotNull(between(river, new BlockPos(320, 63, 0)));
    }

    @Test
    void chosenRouteReallyIsTheEasiestOne() {
        Route chosen = RoutePlanner.choose(HILLS, (x, z) -> true, START, 0, 600, 0.1F, List.of(START));
        Route again = between(HILLS, chosen.end());
        assertEquals(chosen.effort(), again.effort(), 1);
    }

    @Test
    void everyDeliveryIsHarderThanTheLast() {
        BlockPos from = START;
        List<BlockPos> visited = new java.util.ArrayList<>(List.of(START));
        float effort = 0;
        for (float target : new float[] {160, 240, 330, 440, 560, 700, 850}) {
            Route route = RoutePlanner.choose(HILLS, (x, z) -> true, from, effort * 1.05F, target, 0.15F, visited);
            assertTrue(route.effort() > effort, route.effort() + " after " + effort);
            assertEquals(target, route.effort(), target * 0.2);
            effort = route.effort();
            from = route.end();
            visited.add(from);
        }
        assertTrue(Math.hypot(from.getX(), from.getZ()) > 500, "the road leads away, not in circles");
    }

    @Test
    void looksForTheClimbItWasAskedFor() {
        Route gentle = RoutePlanner.choose(HILLS, (x, z) -> true, START, 0, 800, 0, List.of(START));
        Route steep = RoutePlanner.choose(HILLS, (x, z) -> true, START, 0, 800, 0.3F, List.of(START));
        assertTrue(steep.grade() > gentle.grade(), steep.grade() + "% against " + gentle.grade() + "%");
    }

    @Test
    void staysOnDryLandWhenThereIsAny() {
        Ground coast = (x, z) -> new Sample(63, x > 40);
        assertFalse(coast.at(RoutePlanner.choose(coast, (x, z) -> true, START, 0, 500, 0, List.of(START)).end().getX(), 0).water());
        // Nothing but sea still gives an answer.
        assertNotNull(RoutePlanner.choose((x, z) -> new Sample(63, true), (x, z) -> true, START, 0, 500, 0, List.of(START)));
    }

    @Test
    void keepsInsideTheBorder() {
        Route route = RoutePlanner.choose(FLAT, (x, z) -> Math.abs(x) < 300 && Math.abs(z) < 300, START, 0, 250, 0, List.of(START));
        assertTrue(Math.abs(route.end().getX()) < 300 && Math.abs(route.end().getZ()) < 300);
    }
}
