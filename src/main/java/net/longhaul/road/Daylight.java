package net.longhaul.road;

/** Whether a walk will be over before dark. */
public enum Daylight {
    /** You'll be there in time. */
    FINE,
    /** It will get dark on the way. */
    LATE,
    /** It's dark now. */
    NIGHT;

    private static final int DAY = 24000;
    /** Monsters appear from about here until sunrise. */
    private static final int DUSK = 13000;
    private static final int DAWN = 23000;
    /** Ticks to a metre of effort. An unladen walk on the flat takes 4.6. */
    private static final float PACE = 5.5F;

    /** @param effort of the walk, in metres of flat ground */
    public static Daylight of(long clock, int effort) {
        int time = (int) Math.floorMod(clock, (long) DAY);
        if (time >= DUSK && time < DAWN) {
            return NIGHT;
        }
        int left = time >= DAWN ? DAY - time + DUSK : DUSK - time;
        return effort * PACE > left ? LATE : FINE;
    }
}
