package net.longhaul.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.util.List;
import net.longhaul.config.BoatsConfig;
import net.longhaul.road.RoutePlanner.Ground;
import net.longhaul.road.RoutePlanner.Sample;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class WaterRouteTest {
    private static final BlockPos START = new BlockPos(0, 64, 0);
    private static final BoatsConfig.Crossing COST = BoatsConfig.Crossing.DEFAULT;

    private static Route between(Ground ground, int x, int z) {
        return RoutePlanner.between(ground, (a, b) -> true, START, new BlockPos(x, 64, z));
    }

    @Test
    void waterCostsMoreFurtherOut() {
        assertEquals(COST.calmCost(), RoutePlanner.waterCost(1, BoatsConfig.DEFAULT));
        assertTrue(RoutePlanner.waterCost(1, BoatsConfig.DEFAULT) < 1, "easier than walking");
        assertTrue(RoutePlanner.waterCost(2, BoatsConfig.DEFAULT) > RoutePlanner.waterCost(1, BoatsConfig.DEFAULT));
        assertEquals(COST.openCost(), RoutePlanner.waterCost(3, BoatsConfig.DEFAULT));
        assertEquals(COST.openCost(), RoutePlanner.waterCost(50, BoatsConfig.DEFAULT));
    }

    @Test
    void everyChangeOfBoatIsCharged() {
        // A river two cells wide, in a canyon too long to walk round. Then two of them.
        Ground one = (x, z) -> new Sample(64, x >= 64 && x < 96);
        Ground two = (x, z) -> new Sample(64, x >= 64 && x < 96 || x >= 160 && x < 192);
        float river = 32 * COST.calmCost() + 2 * COST.portageCost();
        assertEquals(256 - 32 + river, between(one, 256, 0).effort(), 1);
        assertEquals(256 - 64 + 2 * river, between(two, 256, 0).effort(), 1);
        assertEquals(32, between(one, 256, 0).water());
        assertEquals(64, between(two, 256, 0).water());
    }

    @Test
    void takesTheRiverAlongTheWay() {
        // It runs beside the way there, one cell off.
        Ground river = (x, z) -> new Sample(64, z == 16 && x > 0 && x < 640);
        Route route = between(river, 640, 0);
        assertTrue(route.water() > 500, "by boat: " + route.water());
        assertTrue(route.effort() < 640, "effort " + route.effort());
        assertFalse(between(river, 32, 0).water() > 0, "not worth it for a few steps");
    }

    @Test
    void followsTheShoreOfASea() {
        // Land to the west, with a wide bay cut into it between the two ends.
        Ground bay = (x, z) -> new Sample(64, x > 8 || z > 100 && z < 700 && x > -300);
        Route route = between(bay, 0, 800);
        for (BlockPos p : route.path()) {
            if (bay.at(p.getX(), p.getZ()).water()) {
                boolean land = false;
                for (int dx = -32; dx <= 32; dx += 16) {
                    for (int dz = -32; dz <= 32; dz += 16) {
                        land |= !bay.at(p.getX() + dx, p.getZ() + dz).water();
                    }
                }
                assertTrue(land, "out at sea at " + p);
            }
        }
        assertTrue(route.water() > 0);
    }

    @Test
    void neverEndsInWater() {
        Ground islands = (x, z) -> new Sample(64, Math.floorMod(x, 160) > 60 || Math.floorMod(z, 160) > 60);
        for (float target : new float[] {200, 400, 800}) {
            BlockPos end = RoutePlanner.choose(islands, (x, z) -> true, START, 0, target, 0, List.of(START)).end();
            assertFalse(islands.at(end.getX(), end.getZ()).water());
        }
    }

    @Test
    void prefersALegThatIsPartlyByBoat() {
        // A river runs east. Everywhere else is as good a walk.
        Ground river = (x, z) -> new Sample(64, z == 32 && x > 32 && x < 1200);
        Route route = RoutePlanner.choose(river, (x, z) -> true, START, 0, 600, 0, List.of(START));
        float share = route.water() / (float) route.distance();
        assertTrue(share >= COST.minShare() - 0.01F && share <= COST.maxShare() + 0.01F, "share " + share);
        assertTrue(RoutePlanner.shareScore(0, COST) > RoutePlanner.shareScore(0.1F, COST));
        assertEquals(0F, RoutePlanner.shareScore(0.5F, COST));
        assertEquals(COST.shareWeight(), RoutePlanner.shareScore(1, COST), 1e-6F);
    }

    @Test
    void oldRoutesStillLoad() {
        String saved = "{\"path\": [[0, 64, 0], [16, 64, 0]], \"distance\": 16, \"climb\": 0, \"steepest\": 0, \"effort\": 16}";
        Route route = Route.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(saved)).getOrThrow();
        assertEquals(new Route(List.of(START, new BlockPos(16, 64, 0)), 16, 0, 0, 16), route);
        assertEquals(0, route.water());
        Route wet = new Route(route.path(), 16, 0, 0, 16, List.of(), 7);
        assertEquals(wet, Route.CODEC.parse(JsonOps.INSTANCE, Route.CODEC.encodeStart(JsonOps.INSTANCE, wet).getOrThrow()).getOrThrow());
        assertEquals(7, wet.endingAt(START).water());
    }
}
