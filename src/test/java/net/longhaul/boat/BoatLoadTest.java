package net.longhaul.boat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.longhaul.config.BoatsConfig;
import org.junit.jupiter.api.Test;

class BoatLoadTest {
    private static final BoatsConfig.Hull HULL = BoatsConfig.Hull.DEFAULT;
    private static final float WALKING = 4.317F;

    @Test
    void aLightLoadCostsNothing() {
        assertEquals(1F, BoatLoad.speed(0, HULL));
        assertEquals(1F, BoatLoad.speed(0.3F, HULL));
        assertEquals(1F, BoatLoad.speed(HULL.lightRatio(), HULL));
    }

    @Test
    void aFullLoadIsAboutWalkingPace() {
        assertEquals(HULL.ratedSpeed(), BoatLoad.speed(1, HULL), 1e-5F);
        assertEquals(WALKING, BoatLoad.speed(1, HULL) * BoatLoad.TOP_SPEED, 0.3F);
    }

    @Test
    void moreWeightIsNeverFaster() {
        float last = 1;
        for (float ratio = 0; ratio < 5; ratio += 0.01F) {
            float speed = BoatLoad.speed(ratio, HULL);
            assertTrue(speed <= last && speed >= HULL.minSpeed(), speed + " at " + ratio);
            last = speed;
        }
        assertEquals(HULL.minSpeed(), last);
    }

    @Test
    void onlyAnOverloadTakesOnWater() {
        assertEquals(0F, BoatLoad.water(0, 1, HULL));
        assertTrue(BoatLoad.water(0.5F, 1, HULL) < 0.5F, "drains at the rating");
        float slight = BoatLoad.water(0, 1.1F, HULL);
        float heavy = BoatLoad.water(0, 2, HULL);
        assertTrue(slight > 0 && heavy > slight);
        assertEquals(1F / (HULL.fillSeconds() * 20), heavy, 1e-6F);
        assertEquals(1F, BoatLoad.water(1, 3, HULL));
    }

    @Test
    void drainsTheSameTickByTickOrAtOnce() {
        float water = 0.8F;
        for (int i = 0; i < 200; i++) {
            water = BoatLoad.water(water, 0, HULL);
        }
        assertEquals(water, BoatLoad.drained(0.8F, 200, HULL), 1e-4F);
        assertEquals(0F, BoatLoad.drained(0.8F, 1_000_000, HULL));
    }

    @Test
    void warnsAgainAfterDraining() {
        assertEquals(1, BoatLoad.warning(0, 0.1F, 1.5F));
        assertEquals(2, BoatLoad.warning(1, 0.7F, 1.5F));
        assertEquals(2, BoatLoad.warning(2, 0.65F, 1.5F), "a wave or two is no news");
        assertEquals(1, BoatLoad.warning(2, 0.3F, 1.5F), "drained on a sandbank");
        assertEquals(0, BoatLoad.warning(2, 0.8F, 0.9F), "lighter");
        assertEquals(2, BoatLoad.warning(0, 0.8F, 1.5F), "and overloaded again");
        assertEquals(0, BoatLoad.warning(1, 0, 1.5F));
    }

    @Test
    void statesChangeInSteps() {
        BoatState state = BoatState.of(0.7012F, 0.31F, 0.42F, 0.9F);
        assertEquals(state, BoatState.of(0.6981F, 0.29F, 0.38F, 0.9F));
        assertEquals(0.7F, state.speed(), 1e-6F);
        assertEquals(0.9F, state.friction(), 1e-6F);
        assertEquals(1F, BoatState.of(1, 0, 0, 0.9F).speed(), "a light load rows exactly as fast as none");
    }

    @Test
    void hittingTheBankShovesButCoastingDoesNot() {
        float shove = BoatsConfig.Sea.DEFAULT.bankShove();
        assertTrue(BoatBalance.knock(0.4F, 0.02F, 0.5F, shove) > BoatBalance.knock(0.2F, 0.02F, 0.5F, shove));
        assertEquals(0F, BoatBalance.knock(0.4F, 0.4F * 0.59F, 0.5F, shove));
        assertEquals(0F, BoatBalance.knock(0.05F, 0, 0.5F, shove));
    }
}
