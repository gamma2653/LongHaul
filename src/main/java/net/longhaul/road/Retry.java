package net.longhaul.road;

/** Spaces out attempts at something that keeps failing: a minute at first, then twice as long each time, up to sixteen. */
final class Retry {
    static final int FIRST = 20 * 60;
    static final int LONGEST = FIRST * 16;

    private int wait;
    private long next = Long.MIN_VALUE;

    boolean isDue(long tick) {
        return tick >= next;
    }

    void failed(long tick) {
        wait = wait == 0 ? FIRST : Math.min(wait * 2, LONGEST);
        next = tick + wait;
    }

    void reset() {
        wait = 0;
        next = Long.MIN_VALUE;
    }
}
