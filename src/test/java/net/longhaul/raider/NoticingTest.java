package net.longhaul.raider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.longhaul.config.RaidersConfig;
import net.longhaul.raider.Noticing.Carrier;
import org.junit.jupiter.api.Test;

class NoticingTest {
    private static final float SIGHT = RaidersConfig.DEFAULT.sight();

    private static float distance(int height, boolean dark, boolean lantern, boolean sneaking, boolean sprinting, float balance) {
        return Noticing.distance(SIGHT, new Carrier(height, dark, lantern, sneaking, sprinting, balance));
    }

    @Test
    void anOrdinaryWalkerIsSeenAboutThatFar() {
        assertEquals(SIGHT, distance(7, false, false, false, false, 0.24F), 3);
    }

    @Test
    void howYouCarryItCountsForMoreThanHowMuch() {
        float tallAndQuiet = distance(14, false, false, true, false, 0);
        float smallAndLoud = distance(3, false, false, true, false, 0.5F);
        assertTrue(tallAndQuiet < smallAndLoud, tallAndQuiet + " against " + smallAndLoud);
        // The tallest load costs less than letting any load creak.
        assertTrue(Noticing.height(14) / Noticing.height(0) < Noticing.noise(Noticing.CREAKS) / Noticing.noise(0));
    }

    @Test
    void aTallLoadCanStillGetPast() {
        // The road runs at least 24 blocks from the camp.
        assertTrue(distance(14, false, false, true, false, 0.1F) < 16);
        assertTrue(distance(14, true, false, false, false, 0.1F) < 24);
        // But by day, on two feet and in the open, it is a risk.
        assertTrue(distance(14, false, false, false, false, 0.1F) > 28);
        assertTrue(distance(14, false, false, false, false, 0.3F) > 45);
    }

    @Test
    void aLanternGivesYouAwayInTheDarkOnly() {
        assertTrue(distance(5, true, true, false, false, 0) > distance(5, false, false, false, false, 0));
        assertEquals(distance(5, false, false, false, false, 0), distance(5, false, true, false, false, 0));
    }

    @Test
    void noiseOnlyGrowsAndHasALimit() {
        float before = 0;
        for (float balance = 0; balance <= 1; balance += 0.05F) {
            assertTrue(Noticing.noise(balance) >= before);
            assertEquals(Noticing.noise(balance), Noticing.noise(-balance));
            before = Noticing.noise(balance);
        }
        assertTrue(distance(40, true, true, false, true, 5) <= Noticing.FURTHEST);
    }

    @Test
    void theTollFollowsTheLoadAndTheWay() {
        RaidersConfig config = RaidersConfig.DEFAULT;
        assertEquals(config.tollLeast(), Toll.of(config, 100, 0, 1));
        assertTrue(Toll.of(config, 1500, 600, 12) > Toll.of(config, 1500, 100, 3));
        assertTrue(Toll.of(config, 3000, 100, 3) > Toll.of(config, 1500, 100, 3));
        assertEquals(64, Toll.of(config, 100_000, 5000, 27));
    }
}
