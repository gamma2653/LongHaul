package net.longhaul.road;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.resources.Identifier;

/**
 * A kind of parcel in a delivery.
 *
 * @param name   translation key
 * @param item   the item whose model the parcel borrows
 * @param weight weight of one parcel
 * @param count  how many parcels, each taking a pack slot
 */
public record Cargo(String name, Identifier item, float weight, int count, boolean fragile) {
    public static final Codec<Cargo> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("name").forGetter(Cargo::name),
            Identifier.CODEC.fieldOf("item").forGetter(Cargo::item),
            Codec.floatRange(0, 100_000).fieldOf("weight").forGetter(Cargo::weight),
            Codec.intRange(1, 27).optionalFieldOf("count", 1).forGetter(Cargo::count),
            Codec.BOOL.optionalFieldOf("fragile", false).forGetter(Cargo::fragile)
    ).apply(i, Cargo::new));

    public Cargo withCount(int newCount) {
        return new Cargo(name, item, weight, newCount, fragile);
    }

    public static int parcels(List<Cargo> cargo) {
        return cargo.stream().mapToInt(Cargo::count).sum();
    }

    public static float weight(List<Cargo> cargo) {
        return (float) cargo.stream().mapToDouble(c -> c.weight * c.count).sum();
    }

    /** How much harder a load makes the same walk: heavier and taller both count. */
    public static float loadFactor(List<Cargo> cargo) {
        return 1 + weight(cargo) / 1000 + parcels(cargo) * 0.03F;
    }
}
