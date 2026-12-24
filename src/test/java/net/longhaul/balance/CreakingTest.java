package net.longhaul.balance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CreakingTest {
    private static int count(Creaking load, float balance, Creaking.Sound sound) {
        int heard = 0;
        for (int tick = 0; tick < 200; tick++) {
            heard += load.tick(balance) == sound ? 1 : 0;
        }
        return heard;
    }

    @Test
    void aSteadyLoadIsQuiet() {
        assertEquals(200, count(new Creaking(), 0.2F, Creaking.Sound.NONE));
    }

    @Test
    void creaksMoreTheFurtherItLeansToEitherSide() {
        int little = count(new Creaking(), 0.3F, Creaking.Sound.CREAK);
        int more = count(new Creaking(), -0.65F, Creaking.Sound.CREAK);
        assertTrue(little > 0 && more > little, little + " and " + more);
        assertTrue(Creaking.volume(-0.65F) > Creaking.volume(0.3F));
        assertTrue(Creaking.pitch(-0.65F) > Creaking.pitch(0.3F));
    }

    @Test
    void strainsOnceUntilItHasRecovered() {
        Creaking load = new Creaking();
        assertEquals(1, count(load, 0.8F, Creaking.Sound.STRAIN));
        assertEquals(0, count(load, 0.6F, Creaking.Sound.STRAIN));
        assertEquals(0, count(load, 0.8F, Creaking.Sound.STRAIN));
        load.tick(0.1F);
        assertEquals(1, count(load, -0.8F, Creaking.Sound.STRAIN));
    }
}
