package net.longhaul.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.longhaul.item.ModItems;
import net.longhaul.item.PackFurnace;
import net.longhaul.road.Parcel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;

/**
 * Item weights. An exact item rule always beats a tag rule. Among tag rules the first match wins,
 * and files with a higher priority are listed first.
 */
public final class WeightTable {
    /** {@code match} is an item id, or a tag id starting with {@code #}. */
    public record Rule(String match, float weight) {
        public static final Codec<Rule> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.validate(Rule::checkMatch).fieldOf("match").forGetter(Rule::match),
                Codec.floatRange(0, 100_000).fieldOf("weight").forGetter(Rule::weight)
        ).apply(i, Rule::new));

        private static com.mojang.serialization.DataResult<String> checkMatch(String s) {
            return Identifier.tryParse(s.startsWith("#") ? s.substring(1) : s) != null
                    ? com.mojang.serialization.DataResult.success(s)
                    : com.mojang.serialization.DataResult.error(() -> "Not an item or #tag id: " + s);
        }
    }

    public static final float FALLBACK = 0.25F;
    public static final Codec<WeightTable> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.FLOAT.fieldOf("default").forGetter(t -> t.defaultWeight),
            Rule.CODEC.listOf().fieldOf("rules").forGetter(t -> t.rules)
    ).apply(i, WeightTable::new));

    private final float defaultWeight;
    private final List<Rule> rules;
    private final Map<Item, Float> cache = new ConcurrentHashMap<>();

    public WeightTable(float defaultWeight, List<Rule> rules) {
        this.defaultWeight = defaultWeight;
        this.rules = List.copyOf(rules);
    }

    /** Tags can change under a table when they are reloaded or arrive from the server. */
    public void clearCache() {
        cache.clear();
    }

    /** The weight of one of this item, without anything stored inside it. */
    public float unitWeight(ItemStack stack) {
        return cache.computeIfAbsent(stack.getItem(), item -> resolve(stack));
    }

    /** The weight of the whole stack, including the contents of shulker boxes and bundles, and what is fitted to a frame. */
    public float weigh(ItemStack stack) {
        if (stack.isEmpty()) {
            return 0;
        }
        Parcel parcel = Parcel.of(stack);
        if (parcel != null) {
            return parcel.weight() * stack.getCount();
        }
        float each = unitWeight(stack);
        ItemContainerContents container = stack.get(DataComponents.CONTAINER);
        if (container != null) {
            each += (float) container.nonEmptyItemCopyStream().mapToDouble(this::weigh).sum();
        }
        BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null) {
            each += (float) bundle.itemCopies().mapToDouble(this::weigh).sum();
        }
        each += fitted(stack);
        PackFurnace.State furnace = stack.get(ModItems.FURNACE);
        if (furnace != null) {
            each += (float) furnace.items().nonEmptyItemCopyStream().mapToDouble(this::weigh).sum();
        }
        return each * stack.getCount();
    }

    /** The weight of what is fitted to a frame, without the frame. */
    public float fitted(ItemStack frame) {
        ItemContainerContents attachments = frame.get(ModItems.FITTED);
        return attachments == null ? 0 : (float) attachments.nonEmptyItemCopyStream().mapToDouble(this::weigh).sum();
    }

    private float resolve(ItemStack stack) {
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        Rule tagMatch = null;
        for (Rule rule : rules) {
            if (rule.match.startsWith("#")) {
                if (tagMatch == null && stack.is(TagKey.create(Registries.ITEM, Identifier.parse(rule.match.substring(1))))) {
                    tagMatch = rule;
                }
            } else if (Identifier.parse(rule.match).toString().equals(id)) {
                return rule.weight;
            }
        }
        return tagMatch != null ? tagMatch.weight : defaultWeight;
    }
}
