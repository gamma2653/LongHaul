package net.longhaul.balance;

/**
 * When a leaning load makes itself heard, free of any game classes so it can be tested by itself. It creaks faster, louder
 * and higher the further it leans, and strains once when it's about to go.
 */
public final class Creaking {
    public enum Sound {
        NONE, CREAK, STRAIN
    }

    /** Below this a load only sways, as any does. */
    static final float FROM = 0.25F;
    static final float STRAINS = 0.7F;
    /** It has to come back this far before it strains again. */
    static final float RECOVERED = 0.5F;
    private static final int SLOWEST = 28;
    private static final int FASTEST = 9;

    private int wait;
    private boolean strained;

    /** What to play this tick, for a balance from -1 to 1. */
    public Sound tick(float balance) {
        float lean = Math.abs(balance);
        wait = Math.max(0, wait - 1);
        if (lean < RECOVERED) {
            strained = false;
        } else if (lean >= STRAINS && !strained) {
            strained = true;
            wait = SLOWEST;
            return Sound.STRAIN;
        }
        if (lean < FROM || wait > 0) {
            return Sound.NONE;
        }
        wait = Math.round(SLOWEST + (FASTEST - SLOWEST) * share(lean));
        return Sound.CREAK;
    }

    /** 0 where creaking starts, 1 when the load falls. */
    private static float share(float lean) {
        return Math.clamp((lean - FROM) / (1 - FROM), 0F, 1F);
    }

    public static float volume(float balance) {
        return 0.25F + 0.55F * share(Math.abs(balance));
    }

    public static float pitch(float balance) {
        return 0.85F + 0.35F * share(Math.abs(balance));
    }
}
