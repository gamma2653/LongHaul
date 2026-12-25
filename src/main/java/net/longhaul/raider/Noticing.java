package net.longhaul.raider;

/**
 * How far off raiders notice somebody, free of any game classes so it can be tested by itself.
 *
 * <p>How a load is carried counts for more than how big it is: a tall one that is kept quiet gets past, and a small one that
 * creaks doesn't.
 */
public final class Noticing {
    /** Balance from which a load creaks, as in {@link net.longhaul.balance.Creaking}. */
    static final float CREAKS = 0.25F;
    /** Nobody is noticed from further away than this, whatever they do. */
    static final float FURTHEST = 48;
    private static final int TALL = 14;

    /**
     * What there is to notice.
     *
     * @param height    stacks carried
     * @param dark      night, or rain
     * @param lantern   carries a light. By day nobody minds it
     * @param balance   of the load, from -1 to 1
     */
    public record Carrier(int height, boolean dark, boolean lantern, boolean sneaking, boolean sprinting, float balance) {
    }

    private Noticing() {
    }

    /** 0.75 for an empty back, 1.15 for a tall load. */
    static float height(int stacks) {
        return 0.75F + 0.4F * Math.min(stacks, TALL) / TALL;
    }

    static float light(boolean dark, boolean lantern) {
        return !dark ? 1 : lantern ? 1.5F : 0.6F;
    }

    static float step(boolean sneaking, boolean sprinting) {
        return sneaking ? 0.4F : sprinting ? 1.3F : 1;
    }

    /** 0.8 for a load that sits still, 1.4 once it creaks, 2 when it's about to go. */
    static float noise(float balance) {
        float lean = Math.min(Math.abs(balance), 1);
        return lean < CREAKS ? 0.8F + 0.2F * lean / CREAKS : 1.4F + 0.6F * (lean - CREAKS) / (1 - CREAKS);
    }

    /** Whether this can be heard, without being seen. */
    public static boolean isLoud(Carrier c) {
        return Math.abs(c.balance) >= CREAKS;
    }

    /** @param sight how far they notice an ordinary walker */
    public static float distance(float sight, Carrier c) {
        return Math.min(FURTHEST, sight * height(c.height) * light(c.dark, c.lantern) * step(c.sneaking, c.sprinting) * noise(c.balance));
    }
}
