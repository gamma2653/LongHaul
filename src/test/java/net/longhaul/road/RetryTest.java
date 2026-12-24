package net.longhaul.road;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RetryTest {
    @Test
    void waitsLongerAfterEachFailure() {
        Retry retry = new Retry();
        assertTrue(retry.isDue(0));
        long tick = 0;
        for (int wait = Retry.FIRST; wait <= Retry.LONGEST; wait *= 2) {
            retry.failed(tick);
            assertFalse(retry.isDue(tick + wait - 1), "still waiting " + wait);
            tick += wait;
            assertTrue(retry.isDue(tick), "due after " + wait);
        }
        retry.failed(tick);
        assertTrue(retry.isDue(tick + Retry.LONGEST), "never waits longer than the longest");
    }

    @Test
    void startsOverAfterSuccess() {
        Retry retry = new Retry();
        retry.failed(0);
        retry.failed(0);
        retry.reset();
        assertTrue(retry.isDue(0));
        retry.failed(0);
        assertTrue(retry.isDue(Retry.FIRST));
    }
}
