package net.longhaul.config;

import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * Rules for pack animals. What each kind can carry is in {@code data/longhaul/animals}.
 *
 * @param riderWeight  what a rider with a load weighs besides the load. Riders without one weigh nothing, as in vanilla
 * @param fedMinutes   how long an animal works on one feed
 * @param hungryRating share of its rating that a hungry animal has left
 * @param lopsided     how much heavier one side may be before it matters, as a share of the whole load
 * @param tilt         how hard a load that is all on one side pulls, against a slope of 45 degrees
 * @param steady       how strongly an animal rights its load by itself. It has nobody to lean for it
 */
public record AnimalsConfig(float riderWeight, int fedMinutes, float hungryRating, float lopsided, float tilt, float steady) {
    public static final AnimalsConfig DEFAULT = new AnimalsConfig(80, 20, 0.75F, 0.15F, 0.6F, 0.004F);
    public static final Codec<AnimalsConfig> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.floatRange(0, 100_000).optionalFieldOf("rider_weight", DEFAULT.riderWeight).forGetter(AnimalsConfig::riderWeight),
            Codec.intRange(0, 100_000).optionalFieldOf("fed_minutes", DEFAULT.fedMinutes).forGetter(AnimalsConfig::fedMinutes),
            Codec.floatRange(0.05F, 1).optionalFieldOf("hungry_rating", DEFAULT.hungryRating).forGetter(AnimalsConfig::hungryRating),
            Codec.floatRange(0, 1).optionalFieldOf("lopsided", DEFAULT.lopsided).forGetter(AnimalsConfig::lopsided),
            Codec.floatRange(0, 10).optionalFieldOf("tilt", DEFAULT.tilt).forGetter(AnimalsConfig::tilt),
            Codec.floatRange(0, 1).optionalFieldOf("steady", DEFAULT.steady).forGetter(AnimalsConfig::steady)
    ).apply(i, AnimalsConfig::new));

    JsonObject write() {
        JsonObject json = new JsonObject();
        json.addProperty("rider_weight", riderWeight);
        json.addProperty("fed_minutes", fedMinutes);
        json.addProperty("hungry_rating", hungryRating);
        json.addProperty("lopsided", lopsided);
        json.addProperty("tilt", tilt);
        json.addProperty("steady", steady);
        return json;
    }
}
