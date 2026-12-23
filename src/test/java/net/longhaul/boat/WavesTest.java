package net.longhaul.boat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.longhaul.config.BoatsConfig;
import org.junit.jupiter.api.Test;

class WavesTest {
    private static final BoatsConfig.Sea SEA = BoatsConfig.Sea.DEFAULT;

    private static float fair(float shore) {
        return Waves.roughness(shore, false, false, false, SEA);
    }

    @Test
    void riversAreAlwaysCalm() {
        assertEquals(0F, Waves.roughness(500, true, true, true, SEA));
    }

    @Test
    void growWithDistanceFromShore() {
        assertEquals(0F, fair(0));
        assertEquals(0F, fair(SEA.nearShore()));
        float last = 0;
        for (int shore = SEA.nearShore() + 1; shore <= SEA.farShore(); shore++) {
            assertTrue(fair(shore) > last);
            last = fair(shore);
        }
        assertEquals(SEA.openWaves(), last);
        assertEquals(last, fair(1000));
    }

    @Test
    void weatherAdds() {
        float rain = Waves.roughness(20, false, true, false, SEA);
        float thunder = Waves.roughness(20, false, true, true, SEA);
        assertTrue(fair(20) < rain && rain < thunder);
        assertTrue(Waves.roughness(0, false, true, true, SEA) <= SEA.sprayRoughness(), "the coast is dry even in a storm");
    }

    @Test
    void neverPassOne() {
        assertEquals(1F, Waves.roughness(100, false, true, true, new BoatsConfig.Sea(0, 10, 1, 1, 1, 0, 0, 1, 1)));
    }
}
