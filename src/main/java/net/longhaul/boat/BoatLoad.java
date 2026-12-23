package net.longhaul.boat;

import net.longhaul.config.BoatsConfig.Hull;

/** What a load does to a boat, free of any game classes. A ratio is weight against the frame's rating. */
public final class BoatLoad {
    /** Blocks a second a boat does in vanilla, on still water with both oars. */
    public static final float TOP_SPEED = 8;
    private static final int TICKS = 20;

    private BoatLoad() {
    }

    /** Share of a boat's speed that is left. Falls in a line from the light ratio through the rated speed to the least. */
    public static float speed(float ratio, Hull hull) {
        if (ratio <= hull.lightRatio()) {
            return 1;
        }
        float slope = (1 - hull.ratedSpeed()) / (1 - hull.lightRatio());
        return Math.max(Math.min(hull.minSpeed(), hull.ratedSpeed()), 1 - slope * (ratio - hull.lightRatio()));
    }

    /** Water in the boat a tick later, from 0 to 1. Only an overloaded boat takes any on, and faster the worse it is. */
    public static float water(float water, float ratio, Hull hull) {
        float change = ratio > 1 ? (ratio - 1) / (hull.fillSeconds() * TICKS) : -1F / (hull.drainSeconds() * TICKS);
        return Math.clamp(water + change, 0F, 1F);
    }

    /** The same after some time without an overload. */
    public static float drained(float water, long ticks, Hull hull) {
        return Math.max(0, water - (float) ticks / (hull.drainSeconds() * TICKS));
    }
}
