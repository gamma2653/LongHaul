package net.longhaul.keeper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.longhaul.config.Keepers;
import net.longhaul.keeper.Minding.Kind;
import org.junit.jupiter.api.Test;

class MindingTest {
    private static final long START = 50_000;

    @Test
    void nothingIsReadyAtOnce() {
        assertEquals(0, Minding.ready(16, START, 200, 0, START));
        assertEquals(0, Minding.ready(16, START, 200, 0, START + 199));
        assertEquals(1, Minding.ready(16, START, 200, 0, START + 200));
    }

    @Test
    void readyInProportionToTheTimePassed() {
        assertEquals(8, Minding.ready(16, START, 200, 0, START + 1700));
        assertEquals(16, Minding.ready(16, START, 200, 0, START + 3200));
    }

    @Test
    void neverMoreThanWasLeft() {
        assertEquals(16, Minding.ready(16, START, 200, 0, START + 10_000_000));
        assertEquals(64, Minding.ready(64, 0, 1, 0, Long.MAX_VALUE));
    }

    @Test
    void whatWasCollectedIsNotReadyAgain() {
        assertEquals(3, Minding.ready(16, START, 200, 5, START + 1700));
        assertEquals(0, Minding.ready(16, START, 200, 16, START + 10_000_000));
    }

    @Test
    void timeGoingBackwardsLosesNothing() {
        assertEquals(0, Minding.done(16, START, 200, START - 5000));
        assertEquals(0, Minding.ready(16, START, 200, 0, 0));
        assertEquals(0, Minding.ready(16, START, 200, 5, START + 400));
    }

    @Test
    void grownCampsCookTwiceAsFast() {
        Keepers config = Keepers.DEFAULT;
        assertEquals(200, Minding.ticks(Kind.COOKING, config, 0));
        assertEquals(100, Minding.ticks(Kind.COOKING, config, 1));
        assertEquals(100, Minding.ticks(Kind.COOKING, config, 3));
        assertEquals(200, Minding.ticks(Kind.SMELTING, config, 0));
        assertEquals(200, Minding.ticks(Kind.SMELTING, config, 3));
        assertEquals(1, Minding.ticks(Kind.COOKING, new Keepers(3, 1, 1, 1000, true), 1));
    }

    @Test
    void youngCampsGrowNothing() {
        assertFalse(Minding.canGrow(0));
        assertTrue(Minding.canGrow(1));
        assertTrue(Minding.canGrow(3));
    }

    @Test
    void stocksAreFilledUpEveryDay() {
        assertEquals(Trade.day(0), Trade.day(23_999));
        assertEquals(Trade.day(0) + 1, Trade.day(24_000));
    }
}
