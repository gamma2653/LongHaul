package net.longhaul.boat;

import net.longhaul.config.BoatsConfig.Sea;

/** How rough water is, free of any game classes. */
public final class Waves {
    private Waves() {
    }

    /**
     * @param shore blocks to the nearest land
     * @return 0 for calm water to 1
     */
    public static float roughness(float shore, boolean river, boolean rain, boolean thunder, Sea sea) {
        if (river) {
            return 0;
        }
        float out = Math.clamp((shore - sea.nearShore()) / Math.max(1F, sea.farShore() - sea.nearShore()), 0F, 1F);
        float waves = sea.openWaves() * out + (rain ? sea.rainWaves() : 0) + (thunder ? sea.thunderWaves() : 0);
        return Math.min(waves, 1);
    }
}
