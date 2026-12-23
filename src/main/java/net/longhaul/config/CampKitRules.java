package net.longhaul.config;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * Where a camp kit may be pitched.
 *
 * @param clearance       how many blocks to keep from anything another player is on record as having built
 * @param otherDimensions whether it unfolds outside the Overworld. The bedroll explodes in the Nether like any bed
 */
public record CampKitRules(int clearance, boolean otherDimensions) {
    public static final CampKitRules DEFAULT = new CampKitRules(4, true);
    public static final Codec<CampKitRules> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(0, 16).optionalFieldOf("clearance", DEFAULT.clearance).forGetter(CampKitRules::clearance),
            Codec.BOOL.optionalFieldOf("other_dimensions", DEFAULT.otherDimensions).forGetter(CampKitRules::otherDimensions)
    ).apply(i, CampKitRules::new));
}
