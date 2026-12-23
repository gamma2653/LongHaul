package net.longhaul.camp;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.longhaul.keeper.Trade;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;

/**
 * A kind of country: what its camps are made of, and how its places and people are named. Loaded from
 * {@code data/<namespace>/lands/*.json}. The first one, by priority, whose biomes match is used.
 *
 * @param biomes   biome ids, or tags starting with #. {@code default} has none and is used where nothing else fits
 * @param patterns ways to build a name, by kind: region, camp, village, person. Words in braces are filled in
 * @param words    what may stand in for each word. Anything missing comes from {@code default}
 * @param goods    what its keepers sell. If there are none, those of {@code default}
 */
public record Land(String id, int priority, List<String> biomes, Look look, Map<String, List<String>> patterns, Map<String, List<String>> words,
                   List<Trade.Good> goods) {
    public static final String DEFAULT = "default";

    public Land(String id, int priority, List<String> biomes, Look look, Map<String, List<String>> patterns, Map<String, List<String>> words) {
        this(id, priority, biomes, look, patterns, words, List.of());
    }

    /**
     * @param cloth    canvas, red_canvas or blue_canvas
     * @param wood     a vanilla wood, like spruce
     * @param shelters any of tent, lean_to and hut
     * @param paths    what the ground is worn down to
     * @param fill     what holds the camp up on a slope
     * @param extras   things lying about
     * @param trades   villager professions a keeper here may have
     */
    public record Look(String cloth, String wood, List<String> shelters, List<Identifier> paths, Identifier fill, List<Identifier> extras, List<Identifier> trades) {
        public static final Look PLAIN = new Look("canvas", "oak", List.of("tent"), List.of(Identifier.withDefaultNamespace("dirt_path")),
                Identifier.withDefaultNamespace("dirt"), List.of(), List.of(Identifier.withDefaultNamespace("cartographer")));
        static final Codec<Look> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.optionalFieldOf("cloth", PLAIN.cloth).forGetter(Look::cloth),
                Codec.STRING.optionalFieldOf("wood", PLAIN.wood).forGetter(Look::wood),
                Codec.STRING.listOf(1, 8).optionalFieldOf("shelters", PLAIN.shelters).forGetter(Look::shelters),
                Identifier.CODEC.listOf(1, 16).optionalFieldOf("paths", PLAIN.paths).forGetter(Look::paths),
                Identifier.CODEC.optionalFieldOf("fill", PLAIN.fill).forGetter(Look::fill),
                Identifier.CODEC.listOf().optionalFieldOf("extras", PLAIN.extras).forGetter(Look::extras),
                Identifier.CODEC.listOf(1, 32).optionalFieldOf("trades", PLAIN.trades).forGetter(Look::trades)
        ).apply(i, Look::new));
    }

    private static final Codec<Map<String, List<String>>> LISTS = Codec.unboundedMap(Codec.STRING, Codec.STRING.listOf(1, 256));
    public static final Codec<Land> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("id", "").forGetter(Land::id),
            Codec.INT.optionalFieldOf("priority", 0).forGetter(Land::priority),
            Codec.STRING.listOf().optionalFieldOf("biomes", List.of()).forGetter(Land::biomes),
            Look.CODEC.optionalFieldOf("look", Look.PLAIN).forGetter(Land::look),
            LISTS.optionalFieldOf("patterns", Map.of()).forGetter(Land::patterns),
            LISTS.optionalFieldOf("words", Map.of()).forGetter(Land::words),
            Trade.Good.CODEC.listOf().optionalFieldOf("goods", List.of()).forGetter(Land::goods)
    ).apply(i, Land::new));

    /** With its id, and with the words and patterns it doesn't have taken from another land. */
    public Land complete(String newId, Land base) {
        Map<String, List<String>> allPatterns = new HashMap<>(base == null ? Map.of() : base.patterns);
        allPatterns.putAll(patterns);
        Map<String, List<String>> allWords = new HashMap<>(base == null ? Map.of() : base.words);
        allWords.putAll(words);
        return new Land(newId, priority, biomes, look, Map.copyOf(allPatterns), Map.copyOf(allWords),
                goods.isEmpty() && base != null ? base.goods : goods);
    }

    public boolean covers(Holder<Biome> biome) {
        for (String entry : biomes) {
            boolean match = entry.startsWith("#")
                    ? biome.is(TagKey.create(Registries.BIOME, Identifier.parse(entry.substring(1))))
                    : biome.is(Identifier.parse(entry));
            if (match) {
                return true;
            }
        }
        return false;
    }
}
