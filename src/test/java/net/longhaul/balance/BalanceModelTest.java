package net.longhaul.balance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.longhaul.balance.BalanceModel.Input;
import net.longhaul.balance.BalanceModel.Params;
import net.longhaul.balance.BalanceModel.State;
import org.junit.jupiter.api.Test;

class BalanceModelTest {
    private static final Params P = Params.DEFAULT;
    private static final float WALK = 0.216F;

    // Full loads, evenly packed, at 80% of the frame's rating.
    private static final float SACK = BalanceModel.instability(4, 0.5F, 0.3F, 0.8F);
    private static final float WOODEN = BalanceModel.instability(8, 0.5F, 0.5F, 0.8F);
    private static final float REINFORCED = BalanceModel.instability(12, 0.5F, 0.55F, 0.8F);

    private static Input walk(float instability, float slope, int lean) {
        return new Input(instability, slope, WALK, 0, 0, lean, 0, 0);
    }

    /** Ticks until the load falls, or -1 if it survives. */
    private static int ticksToFall(State state, Input input, int limit) {
        for (int t = 1; t <= limit; t++) {
            BalanceModel.step(state, input, P);
            if (state.fallen()) {
                return t;
            }
        }
        return -1;
    }

    @Test
    void noLoadIsStable() {
        assertEquals(0, BalanceModel.instability(0, 0, 0.5F, 0));
    }

    @Test
    void heavyItemsLowAreSteadier() {
        assertTrue(BalanceModel.instability(8, 0.3F, 0.5F, 1) < BalanceModel.instability(8, 0.7F, 0.5F, 1));
    }

    @Test
    void sackOnFlatGroundRightsItself() {
        State state = new State();
        state.balance = 0.4F;
        assertEquals(-1, ticksToFall(state, walk(SACK, 0, 0), 1200));
        assertTrue(Math.abs(state.balance) < 0.1F, "still at " + state.balance);
    }

    @Test
    void tallLoadFeedsItsOwnLean() {
        State state = new State();
        state.balance = 0.2F;
        assertTrue(ticksToFall(state, walk(REINFORCED, 0, 0), 1200) > 20);
    }

    @Test
    void standingStillRecoversEvenATallLoad() {
        State state = new State();
        state.balance = 0.6F;
        assertEquals(-1, ticksToFall(state, new Input(REINFORCED, 0, 0, 0, 0, 0, 0, 0), 200));
        assertTrue(Math.abs(state.balance) < 0.05F, "still at " + state.balance);
    }

    @Test
    void crossingASteepSlopeThrowsTheLoadDownhillButLeavesTimeToReact() {
        State state = new State();
        int ticks = ticksToFall(state, walk(WOODEN, 1, 0), 1200);
        assertTrue(ticks > 20 && ticks < 200, "fell after " + ticks);
        assertEquals(1, state.balance);
    }

    @Test
    void leaningUphillCanHoldASteepSlope() {
        for (float instability : new float[] {SACK, WOODEN, REINFORCED}) {
            State state = new State();
            for (int t = 0; t < 1200; t++) {
                // A plain player: lean against the fall once it shows on the HUD, let go once it's back.
                int lean = state.balance > 0.1F ? -1 : state.balance < -0.1F ? 1 : 0;
                BalanceModel.step(state, walk(instability, 1, lean), P);
                assertFalse(state.fallen(), "instability " + instability + " fell at " + t);
            }
        }
    }

    @Test
    void turningRightSwingsTheLoadLeft() {
        State state = new State();
        BalanceModel.step(state, new Input(WOODEN, 0, WALK, 30, 0, 0, 0, 0), P);
        assertTrue(state.balance < 0);
    }

    @Test
    void poweredFrameSteadiesATallLoad() {
        State state = new State();
        state.balance = 0.4F;
        assertEquals(-1, ticksToFall(state, new Input(REINFORCED, 0, WALK, 0, 0, 0, 0, 0.02F), 1200));
        assertTrue(Math.abs(state.balance) < 0.1F, "still at " + state.balance);
    }
}
