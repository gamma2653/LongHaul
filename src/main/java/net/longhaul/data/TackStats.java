package net.longhaul.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/**
 * What a piece of tack does for a pack animal. An animal wears one of each {@link Place}.
 *
 * @param rating     share added to what the animal is rated for, 0.25 is 25%
 * @param stability  added to how well the load sits
 * @param evens      share of a lopsided load that it makes up for
 * @param footing    share of slopes, currents and blows that it takes away
 * @param covers     whether it keeps cargo dry
 * @param autoSteady strength of powered self-righting, 0 for none
 */
public record TackStats(Place place, float rating, float stability, float evens, float footing, boolean covers, float autoSteady) {
    public enum Place implements StringRepresentable {
        SADDLE, COVER, HARNESS;

        static final Codec<Place> CODEC = StringRepresentable.fromEnum(Place::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final TackStats NONE = new TackStats(Place.SADDLE, 0, 0, 0, 0, false, 0);

    public static final Codec<TackStats> CODEC = RecordCodecBuilder.create(i -> i.group(
            Place.CODEC.fieldOf("place").forGetter(TackStats::place),
            Codec.floatRange(0, 10).optionalFieldOf("rating", 0F).forGetter(TackStats::rating),
            Codec.floatRange(0, 1).optionalFieldOf("stability", 0F).forGetter(TackStats::stability),
            Codec.floatRange(0, 1).optionalFieldOf("evens", 0F).forGetter(TackStats::evens),
            Codec.floatRange(0, 1).optionalFieldOf("footing", 0F).forGetter(TackStats::footing),
            Codec.BOOL.optionalFieldOf("covers", false).forGetter(TackStats::covers),
            Codec.floatRange(0, 1).optionalFieldOf("auto_steady", 0F).forGetter(TackStats::autoSteady)
    ).apply(i, TackStats::new));

    /** Two pieces together. */
    public TackStats and(TackStats other) {
        return new TackStats(place, rating + other.rating, stability + other.stability, 1 - (1 - evens) * (1 - other.evens),
                1 - (1 - footing) * (1 - other.footing), covers || other.covers, Math.max(autoSteady, other.autoSteady));
    }
}
