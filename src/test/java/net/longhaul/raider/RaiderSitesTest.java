package net.longhaul.raider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;
import java.util.function.Predicate;
import net.longhaul.config.BoatsConfig;
import net.longhaul.road.Route;
import net.longhaul.road.RoutePlanner;
import net.longhaul.road.RoutePlanner.Ground;
import net.longhaul.road.RoutePlanner.Sample;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class RaiderSitesTest {
    private static final BlockPos START = new BlockPos(0, 64, 0);
    private static final BlockPos END = new BlockPos(960, 64, 0);
    private static final Ground FLAT = (x, z) -> new Sample(64, false);
    private static final BoatsConfig BOATS = BoatsConfig.DEFAULT;

    private static Route route(Ground ground) {
        return RoutePlanner.between(ground, (x, z) -> true, START, END, BOATS);
    }

    private static RaiderSites.Site find(Ground ground, Predicate<BlockPos> clear) {
        return RaiderSites.find(ground, (x, z) -> true, route(ground), pos -> pos, clear, 0.25F, new Random(1), BOATS);
    }

    @Test
    void campsBesideTheMiddleOfTheWay() {
        Route route = route(FLAT);
        RaiderSites.Site site = find(FLAT, pos -> true);
        assertNotNull(site);
        double off = RaiderSites.distance(route.path(), site.pos());
        assertTrue(off >= RaiderSites.NEAREST && off <= RaiderSites.FURTHEST, "off the road by " + off);
        int along = RaiderSites.along(route.path(), site.pos());
        assertTrue(along > 200 && along < 760, "at " + along);
    }

    @Test
    void theWayRoundKeepsClearAndIsNotMuchHarder() {
        RaiderSites.Site site = find(FLAT, pos -> true);
        assertTrue(RaiderSites.distance(site.detour().path(), site.pos()) > RaiderSites.BERTH - RoutePlanner.STEP);
        assertTrue(site.detour().effort() <= route(FLAT).effort() * 1.25F);
        assertEquals(END, site.detour().end());
    }

    @Test
    void withoutAWayRoundThereIsNoCamp() {
        // A pass with room for the camp, but not for anybody to keep clear of it.
        Ground pass = (x, z) -> new Sample((z < -16 || z > 48) && x > 100 && x < 860 ? 200 : 64, false);
        assertNull(find(pass, pos -> true));
    }

    @Test
    void needsRoomAndLevelGround() {
        assertNull(find(FLAT, pos -> false));
        Ground rough = (x, z) -> new Sample(64 + Math.floorMod(x / 7 + z / 7, 2) * 12, false);
        assertNull(find(rough, pos -> true));
        Ground marsh = (x, z) -> new Sample(63, Math.abs(z) > 8);
        assertNull(find(marsh, pos -> true));
    }

    @Test
    void distanceToAPath() {
        List<BlockPos> path = List.of(new BlockPos(0, 0, 0), new BlockPos(100, 0, 0), new BlockPos(100, 0, 100));
        assertEquals(30, RaiderSites.distance(path, new BlockPos(50, 90, 30)), 0.01);
        assertEquals(5, RaiderSites.distance(path, new BlockPos(105, 0, 70)), 0.01);
        assertEquals(50, RaiderSites.distance(path, new BlockPos(-30, 0, -40)), 0.01);
    }
}
