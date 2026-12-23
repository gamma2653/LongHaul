package net.longhaul.animal;

import net.longhaul.balance.BalanceModel;
import net.longhaul.config.AnimalsConfig;

/** How a load sits on an animal, free of any game classes. Two sides and a top, where a person has one stack. */
public final class AnimalBalance {
    /** How high the weight on each side and on top counts, 0 at the bottom of a stack to 1 at its top. */
    private static final float SIDE = 0.3F;
    private static final float TOP = 0.9F;
    /** An animal's own way of going: it hardly sways and doesn't spin on its heels. */
    private static final float GAIT = 0.4F;

    private AnimalBalance() {
    }

    /** What a full load that hangs all on one side adds to its instability. */
    private static final float DRAG = 0.5F;

    /** Which way a load pulls, from -1 (all of it on the left) to 1, after what doesn't matter and what a saddle evens out. */
    public static float tilt(float left, float top, float right, float evens, float lopsided) {
        float total = left + top + right;
        if (total <= 0) {
            return 0;
        }
        float side = (right - left) / total;
        float over = Math.max(0, Math.abs(side) - lopsided) / Math.max(0.01F, 1 - lopsided);
        return over == 0 ? 0 : Math.signum(side) * over * (1 - evens);
    }

    /** @param slots how many of the animal's slots are filled. They hang on two sides, so they stack half as high */
    public static float instability(int slots, float left, float top, float right, float stability, float ratio) {
        float total = left + top + right;
        float centre = total <= 0 ? 0 : (top * TOP + (left + right) * SIDE) / total;
        return BalanceModel.instability((slots + 1) / 2, centre, Math.min(stability, 1), ratio);
    }

    /**
     * One tick on the move.
     *
     * @param tilt    see {@link #tilt}. A heavy load that hangs to one side drags itself further over, however low it is
     * @param ratio   weight against the rating
     * @param slope   sideways, as for a person
     * @param footing how little slopes and water bother it
     */
    public static BalanceModel.Input input(float instability, float tilt, float ratio, float slope, float footing, float speed, float turn, float water,
                                           float noise, float autoSteady, AnimalsConfig config) {
        float dragging = instability + Math.abs(tilt) * Math.min(ratio, 1) * DRAG;
        return new BalanceModel.Input(dragging, slope * (1 - footing) + tilt * config.tilt(), speed, turn * GAIT, water * (1 - footing), 0,
                noise * GAIT, config.steady() + autoSteady);
    }
}
