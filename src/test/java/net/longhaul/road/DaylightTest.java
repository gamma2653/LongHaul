package net.longhaul.road;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class DaylightTest {
    @Test
    void thereIsAllDayForAShortWalk() {
        assertEquals(Daylight.FINE, Daylight.of(1000, 500));
        assertEquals(Daylight.FINE, Daylight.of(24000 * 5 + 6000, 1000));
    }

    @Test
    void lateWhenItGetsDarkOnTheWay() {
        assertEquals(Daylight.LATE, Daylight.of(11000, 500));
        assertEquals(Daylight.LATE, Daylight.of(1000, 3000));
    }

    @Test
    void nightIsNightHoweverShortTheWalk() {
        assertEquals(Daylight.NIGHT, Daylight.of(13000, 1));
        assertEquals(Daylight.NIGHT, Daylight.of(24000 * 3 + 22999, 1));
    }

    @Test
    void firstLightHasTheWholeDayAhead() {
        assertEquals(Daylight.FINE, Daylight.of(23000, 2000));
    }
}
