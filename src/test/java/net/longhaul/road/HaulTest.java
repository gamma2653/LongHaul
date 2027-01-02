package net.longhaul.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class HaulTest {
    private static Haul due(long deadline) {
        return new Haul(1, 0, 1, "somewhere", new BlockPos(0, 64, 0), List.of(), "reason", 10, deadline, Route.NONE);
    }

    @Test
    void lateOnlyOnceTheDeadlineHasPassed() {
        assertFalse(due(1000).isLate(999));
        assertFalse(due(1000).isLate(1000));
        assertTrue(due(1000).isLate(1001));
    }

    @Test
    void neverLateWithoutADeadline() {
        assertFalse(due(-1).isLate(0));
        assertFalse(due(-1).isLate(1_000_000));
    }

    @Test
    void timeLeftIsInMinutesAndSeconds() {
        assertEquals("12:05", due(14500).timeLeft(0));
        assertEquals("0:09", due(14500).timeLeft(14500 - 9 * 20));
        assertEquals("0:00", due(14500).timeLeft(20000));
    }
}
