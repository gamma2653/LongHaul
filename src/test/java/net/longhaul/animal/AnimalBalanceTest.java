package net.longhaul.animal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.longhaul.balance.BalanceModel;
import net.longhaul.config.AnimalsConfig;
import org.junit.jupiter.api.Test;

class AnimalBalanceTest {
    private static final AnimalsConfig CONFIG = AnimalsConfig.DEFAULT;
    private static final float DONKEY_STABILITY = 0.6F;
    private static final float DONKEY_FOOTING = 0.7F;
    private static final float WALK = 0.2F;

    /** Ticks until the load falls on a long walk, or the whole walk. */
    private static int walk(float left, float top, float right, float evens, float slope, float ratio, float stability) {
        BalanceModel.State state = new BalanceModel.State();
        float tilt = AnimalBalance.tilt(left, top, right, evens, CONFIG.lopsided());
        float instability = AnimalBalance.instability(15, left, top, right, stability, ratio);
        for (int tick = 0; tick < 6000; tick++) {
            float noise = (float) Math.sin(tick / 25.0);
            BalanceModel.step(state, AnimalBalance.input(instability, tilt, ratio, slope, DONKEY_FOOTING, WALK, 0, 0, noise, 0, CONFIG), BalanceModel.Params.DEFAULT);
            if (state.fallen()) {
                return tick;
            }
        }
        return 6000;
    }

    @Test
    void theHeavierSidePulls() {
        assertEquals(0, AnimalBalance.tilt(0, 0, 0, 0, 0.15F));
        assertEquals(0, AnimalBalance.tilt(100, 50, 100, 0, 0.15F));
        assertEquals(0, AnimalBalance.tilt(110, 0, 90, 0, 0.15F), "a little doesn't matter");
        assertEquals(-1, AnimalBalance.tilt(100, 0, 0, 0, 0.15F), 1e-5F);
        assertEquals(1, AnimalBalance.tilt(0, 0, 100, 0, 0.15F), 1e-5F);
        assertEquals(0.4F, AnimalBalance.tilt(0, 0, 100, 0.6F, 0.15F), 1e-5F, "a saddle evens it out");
    }

    @Test
    void anEvenLoadStaysOnEvenAcrossASlope() {
        assertEquals(6000, walk(160, 160, 160, 0, 0, 1, DONKEY_STABILITY));
        assertEquals(6000, walk(160, 160, 160, 0, 1, 1, DONKEY_STABILITY));
    }

    @Test
    void aLoadOnOneSideFallsOnASlopeUnlessTheSaddleHelps() {
        assertTrue(walk(0, 0, 480, 0, 1, 1, DONKEY_STABILITY) < 1200, "falls");
        assertEquals(6000, walk(0, 0, 480, 0.6F, 1, 1 / 1.6F, DONKEY_STABILITY + 0.15F), "holds with a sturdy saddle");
        assertFalse(walk(480, 0, 0, 0, -1, 1.5F, DONKEY_STABILITY) == 6000, "and overloaded it's worse");
    }

    @Test
    void weightOnTopIsShakier() {
        assertTrue(AnimalBalance.instability(6, 0, 300, 0, 0.6F, 1) > AnimalBalance.instability(6, 150, 0, 150, 0.6F, 1));
        assertEquals(0, AnimalBalance.instability(0, 0, 0, 0, 0.6F, 0));
    }
}
