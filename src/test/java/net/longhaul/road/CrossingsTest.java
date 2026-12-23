package net.longhaul.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.util.List;
import net.longhaul.road.Crossings.Kind;
import net.longhaul.road.RoutePlanner.Ground;
import net.longhaul.road.RoutePlanner.Sample;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class CrossingsTest {
    private static final BlockPos START = new BlockPos(0, 100, 0);

    /** Level ground with a gap across the way, from x = 8. */
    private static Ground gap(int width, int depth, boolean water, int farBank) {
        return (x, z) -> x < 8 ? new Sample(100, false) : x < 8 + width ? new Sample(100 - depth, water) : new Sample(farBank, false);
    }

    /** Level ground that jumps up or down at x = 8. */
    private static Ground face(int rise) {
        return (x, z) -> new Sample(x < 8 ? 100 : 100 + rise, false);
    }

    private static Crossings.Crossing find(Kind kind, Ground ground, int length) {
        return Crossings.find(kind, ground, START, new BlockPos(length, 0, 0));
    }

    private static Route choose(Ground ground, float effort, Kind kind) {
        return RoutePlanner.choose(ground, (x, z) -> Math.abs(z) < 600, START, 0, effort, 0, List.of(START), List.of(), kind);
    }

    @Test
    void aLadderReachesDownTwentyFour() {
        assertNull(find(Kind.CLIFF, face(-7), 16), "too low to bother");
        assertNotNull(find(Kind.CLIFF, face(-8), 16));
        Crossings.Crossing tallest = find(Kind.CLIFF, face(-24), 16);
        assertEquals(24, tallest.from().getY() - tallest.to().getY());
        assertNull(find(Kind.CLIFF, face(-25), 16));
        assertNull(find(Kind.CLIFF, face(-30), 16));
    }

    @Test
    void fromBelowTwoLaddersOnlyGoSoHigh() {
        assertNotNull(find(Kind.CLIFF, face(12), 16));
        assertNull(find(Kind.CLIFF, face(13), 16));
    }

    @Test
    void aSteepHillIsNotACliff() {
        assertNull(find(Kind.CLIFF, (x, z) -> new Sample(100 - x, false), 16));
        assertNull(find(Kind.CLIFF, (x, z) -> new Sample(x < 6 ? 100 : x < 8 ? 85 : 70, false), 16), "two ledges make a face of 30");
    }

    @Test
    void aBridgeSpansThirtyTwo() {
        assertEquals(22, find(Kind.CANYON, gap(20, 30, false, 100), 48).cost() - 26, 0.01, "as easy as flat ground");
        assertNotNull(find(Kind.CANYON, gap(30, 30, false, 100), 48));
        assertNull(find(Kind.CANYON, gap(34, 30, false, 100), 48));
        assertNull(find(Kind.CANYON, gap(40, 30, false, 100), 64));
        assertNotNull(find(Kind.CANYON, gap(20, 1, true, 100), 48), "water needn't be deep");
        assertNull(find(Kind.CANYON, gap(20, 5, false, 100), 48), "a dip");
        assertNotNull(find(Kind.CANYON, gap(20, 30, false, 102), 48));
        assertNull(find(Kind.CANYON, gap(20, 30, false, 103), 48), "the banks have to be level");
    }

    @Test
    void aZiplineNeedsAFallAndRoomBelow() {
        assertNotNull(find(Kind.DROP, gap(56, 50, false, 80), 64));
        assertNull(find(Kind.DROP, gap(56, 50, false, 100), 64), "flat");
        assertNull(find(Kind.DROP, gap(56, 50, false, 120), 64), "uphill");
        assertNull(find(Kind.DROP, (x, z) -> new Sample(x < 8 ? 100 : x < 40 ? 95 : 80, false), 64), "ground in the way");
        assertNotNull(find(Kind.DROP, gap(80, 50, false, 75), 88), "88 blocks of rope at most");
        assertNull(find(Kind.DROP, gap(110, 50, false, 75), 118), "too long");
        assertNull(find(Kind.DROP, (x, z) -> new Sample(x < 1 ? 100 : 96, false), 4), "too short");
    }

    @Test
    void theRoadLeadsPastAGorge() {
        // 20 wide and 60 deep. There is a pass 160 blocks away.
        Ground gorge = (x, z) -> new Sample(x >= 100 && x < 120 && z < 160 && z > -1000 ? 40 : 100, false);
        Route route = choose(gorge, 400, Kind.CANYON);
        assertEquals(1, route.works().size());
        Route.Work bridge = route.works().getFirst();
        assertEquals(Kind.CANYON, bridge.kind());
        assertTrue(bridge.size() >= 20 && bridge.size() <= 32, bridge + "");
        assertTrue(bridge.from().getX() < 100 && bridge.to().getX() >= 120, bridge + "");
        assertTrue(bridge.saves() >= 60 && bridge.saves() >= route.effort() * 0.15F, bridge.saves() + " of " + route.effort());
        assertTrue(route.path().stream().allMatch(p -> p.getY() == 100), "on foot it goes round");
        assertEquals(400, route.effort(), 60);
        assertEquals(RoutePlanner.between(gorge, (x, z) -> true, START, route.end()).effort(), route.effort(), 1, "and is still the easiest walk");
    }

    @Test
    void theRoadLeadsOffAMesa() {
        // A face 20 high, and a ramp far off.
        Ground mesa = (x, z) -> new Sample(z > 300 ? 100 - Math.clamp((x - 100) / 4, 0, 20) : x < 100 ? 100 : 80, false);
        Route route = choose(mesa, 400, Kind.CLIFF);
        assertEquals(List.of(Kind.CLIFF), route.works().stream().map(Route.Work::kind).toList());
        assertEquals(20, route.works().getFirst().size());
    }

    @Test
    void theRoadLeadsAcrossADrop() {
        Ground valley = (x, z) -> new Sample(z > 160 ? 100 : x < 20 ? 100 : x < 84 ? 40 : 80, false);
        Route route = choose(valley, 400, Kind.DROP);
        assertEquals(List.of(Kind.DROP), route.works().stream().map(Route.Work::kind).toList());
        Route.Work rope = route.works().getFirst();
        assertTrue(rope.from().getY() > rope.to().getY() && rope.size() >= 6 && rope.size() <= 96, rope + "");
    }

    @Test
    void withoutOneItGoesWhereverSuits() {
        Ground hills = (x, z) -> new Sample((int) (90 + Math.sin(x / 60.0) * 20 + Math.cos(z / 75.0) * 12), false);
        for (Kind kind : Kind.values()) {
            for (Ground ground : List.of(hills, (Ground) (x, z) -> new Sample(100, false))) {
                Route route = choose(ground, 400, kind);
                assertEquals(choose(ground, 400, null), route);
                assertEquals(List.of(), route.works());
            }
        }
    }

    @Test
    void routesFromBeforeStillLoad() {
        String saved = "{\"path\":[[0,64,0],[16,64,0]],\"distance\":16,\"climb\":0,\"steepest\":0,\"effort\":16}";
        Route route = Route.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(saved)).getOrThrow();
        assertEquals(List.of(), route.works());

        Route.Work work = new Route.Work(Kind.CLIFF, new BlockPos(4, 84, 0), new BlockPos(6, 64, 0), 70);
        Route with = route.withWorks(List.of(work));
        assertEquals(with, Route.CODEC.parse(JsonOps.INSTANCE, Route.CODEC.encodeStart(JsonOps.INSTANCE, with).getOrThrow()).getOrThrow());
        assertEquals(List.of(work), with.endingAt(BlockPos.ZERO).works());
    }
}
