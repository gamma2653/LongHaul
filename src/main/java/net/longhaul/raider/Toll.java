package net.longhaul.raider;

import net.longhaul.config.RaidersConfig;

/** What raiders ask for. It goes by the same things as the pay for an order: how far, how heavy and how much. */
public final class Toll {
    private static final int MOST = 64;

    private Toll() {
    }

    public static int of(RaidersConfig config, int distance, float weight, int stacks) {
        float pay = distance / 100F * (1 + weight / 1000 + stacks * 0.03F);
        return Math.clamp(Math.round(config.tollShare() * pay), Math.min(config.tollLeast(), MOST), MOST);
    }
}
