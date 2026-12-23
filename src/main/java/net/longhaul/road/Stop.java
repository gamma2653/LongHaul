package net.longhaul.road;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.Identifier;

/**
 * One keeper on the story road, and the delivery that leads to them. The keeper before hands it over. The first stop
 * has no delivery. Loaded from {@code data/<namespace>/road/*.json}; the text is in the language file under
 * {@code road.longhaul.<id>}.
 *
 * @param effort the difficulty of the walk to aim for, in metres of flat ground
 * @param grade  the average climb to look for, 0.1 for 10%
 * @param bonus  extra rewards for a load in near perfect condition
 * @param crossing what the walk should lead past, if the land has one: somewhere for the tools in the gifts
 */
public record Stop(String id, int order, int chapter, Keeper keeper, List<Identifier> decor, int effort, float grade, int xp,
                   List<Cargo> cargo, List<Reward> gifts, List<Reward> rewards, List<Reward> bonus, Optional<Crossings.Kind> crossing) {
    public record Keeper(Identifier entity, CompoundTag nbt) {
        static final Codec<Keeper> CODEC = RecordCodecBuilder.create(i -> i.group(
                Identifier.CODEC.fieldOf("entity").forGetter(Keeper::entity),
                TagParser.LENIENT_CODEC.optionalFieldOf("nbt", new CompoundTag()).forGetter(Keeper::nbt)
        ).apply(i, Keeper::new));
    }

    public record Reward(Identifier item, int count) {
        static final Codec<Reward> CODEC = RecordCodecBuilder.create(i -> i.group(
                Identifier.CODEC.fieldOf("item").forGetter(Reward::item),
                Codec.intRange(1, 64).optionalFieldOf("count", 1).forGetter(Reward::count)
        ).apply(i, Reward::new));
    }

    /** The id comes from the file name when loading, and travels in the data when syncing. */
    public static final Codec<Stop> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("id", "").forGetter(Stop::id),
            Codec.INT.fieldOf("order").forGetter(Stop::order),
            Codec.INT.optionalFieldOf("chapter", 0).forGetter(Stop::chapter),
            Keeper.CODEC.fieldOf("keeper").forGetter(Stop::keeper),
            Identifier.CODEC.listOf().optionalFieldOf("decor", List.of()).forGetter(Stop::decor),
            Codec.intRange(0, 10_000).optionalFieldOf("effort", 0).forGetter(Stop::effort),
            Codec.floatRange(0, 2).optionalFieldOf("grade", 0F).forGetter(Stop::grade),
            Codec.intRange(0, 100_000).optionalFieldOf("xp", 0).forGetter(Stop::xp),
            Cargo.CODEC.listOf().optionalFieldOf("cargo", List.of()).forGetter(Stop::cargo),
            Reward.CODEC.listOf().optionalFieldOf("gifts", List.of()).forGetter(Stop::gifts),
            Reward.CODEC.listOf().optionalFieldOf("rewards", List.of()).forGetter(Stop::rewards),
            Reward.CODEC.listOf().optionalFieldOf("bonus", List.of()).forGetter(Stop::bonus),
            Crossings.Kind.CODEC.optionalFieldOf("crossing").forGetter(Stop::crossing)
    ).apply(i, Stop::new));

    public Stop(String id, int order, int chapter, Keeper keeper, List<Identifier> decor, int effort, float grade, int xp,
                List<Cargo> cargo, List<Reward> gifts, List<Reward> rewards, List<Reward> bonus) {
        this(id, order, chapter, keeper, decor, effort, grade, xp, cargo, gifts, rewards, bonus, Optional.empty());
    }

    public Stop withId(String newId) {
        return new Stop(newId, order, chapter, keeper, decor, effort, grade, xp, cargo, gifts, rewards, bonus, crossing);
    }

    public String key(String part) {
        return "road.longhaul." + id + "." + part;
    }
}
