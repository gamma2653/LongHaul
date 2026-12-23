package net.longhaul.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * What a kind of animal can carry.
 *
 * @param rating      the weight it is built for
 * @param perStrength added for each point of a llama's strength
 * @param stability   how well a load sits on it, like a frame's: 0 (not at all) to 1 (a rock)
 * @param footing     how little a slope bothers it, 0 (as much as a person) to 1 (not at all)
 */
public record AnimalStats(float rating, float perStrength, float stability, float footing) {
    public static final Codec<AnimalStats> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.floatRange(1, 1_000_000).fieldOf("rating").forGetter(AnimalStats::rating),
            Codec.floatRange(0, 1_000_000).optionalFieldOf("per_strength", 0F).forGetter(AnimalStats::perStrength),
            Codec.floatRange(0, 1).fieldOf("stability").forGetter(AnimalStats::stability),
            Codec.floatRange(0, 1).optionalFieldOf("footing", 0F).forGetter(AnimalStats::footing)
    ).apply(i, AnimalStats::new));
}
