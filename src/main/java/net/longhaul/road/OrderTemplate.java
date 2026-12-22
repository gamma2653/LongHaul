package net.longhaul.road;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/** Ordinary work that outposts post. Loaded from {@code data/<namespace>/orders/*.json}. */
public record OrderTemplate(Cargo cargo, int min, int max, float pay, String reason, float minutesPerKm) {
    public static final Codec<OrderTemplate> CODEC = RecordCodecBuilder.create(i -> i.group(
            Cargo.CODEC.fieldOf("cargo").forGetter(OrderTemplate::cargo),
            Codec.intRange(1, 27).fieldOf("min").forGetter(OrderTemplate::min),
            Codec.intRange(1, 27).fieldOf("max").forGetter(OrderTemplate::max),
            Codec.floatRange(0, 100).optionalFieldOf("pay", 1F).forGetter(OrderTemplate::pay),
            Codec.STRING.fieldOf("reason").forGetter(OrderTemplate::reason),
            Codec.floatRange(0, 1000).optionalFieldOf("minutes_per_km", 0F).forGetter(OrderTemplate::minutesPerKm)
    ).apply(i, OrderTemplate::new));
}
