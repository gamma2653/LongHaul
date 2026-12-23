package net.longhaul.config;

import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * What weather does to fragile cargo without a rain cover.
 *
 * @param rainSeconds seconds in the rain for each bit of wear
 * @param rainWear    points of condition lost each time. 0 turns this off
 */
public record ExposureConfig(int rainSeconds, int rainWear) {
    public static final ExposureConfig DEFAULT = new ExposureConfig(30, 1);
    public static final Codec<ExposureConfig> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(1, 86_400).optionalFieldOf("rain_seconds", DEFAULT.rainSeconds).forGetter(ExposureConfig::rainSeconds),
            Codec.intRange(0, 100).optionalFieldOf("rain_wear", DEFAULT.rainWear).forGetter(ExposureConfig::rainWear)
    ).apply(i, ExposureConfig::new));

    JsonObject write() {
        JsonObject json = new JsonObject();
        json.addProperty("rain_seconds", rainSeconds);
        json.addProperty("rain_wear", rainWear);
        return json;
    }
}
