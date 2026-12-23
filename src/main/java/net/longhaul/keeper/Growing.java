package net.longhaul.keeper;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.resource.v1.reloader.SimpleReloadListener;
import net.longhaul.LongHaul;
import net.longhaul.data.HaulDataLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * Something a keeper can grow. Loaded from {@code data/<namespace>/growing/*.json}.
 *
 * @param yield   how much of the crop one seed makes
 * @param minutes game time for one seed, in minutes of 1200 ticks. A stack is grown one after another
 */
public record Growing(Identifier seed, Identifier crop, int yield, float minutes) {
    public static final Codec<Growing> CODEC = RecordCodecBuilder.create(i -> i.group(
            Identifier.CODEC.fieldOf("seed").forGetter(Growing::seed),
            Identifier.CODEC.fieldOf("crop").forGetter(Growing::crop),
            Codec.intRange(1, 64).optionalFieldOf("yield", 1).forGetter(Growing::yield),
            Codec.floatRange(0, 10_000).fieldOf("minutes").forGetter(Growing::minutes)
    ).apply(i, Growing::new));

    private static volatile Map<Identifier, Growing> table = Map.of();

    /** By seed. */
    public static Map<Identifier, Growing> all() {
        return table;
    }

    /** What this grows into, or null. */
    static Growing of(ItemStack stack) {
        return table.get(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    int ticks() {
        return Math.max(1, Math.round(minutes * 1200));
    }

    /** Everything about keepers that is in data files of its own. */
    record Loaded(Map<Identifier, Growing> growing, List<Request> requests) {
    }

    /** Also loads the {@link Requests}. */
    public static final class Loader extends SimpleReloadListener<Loaded> {
        public static final Identifier ID = LongHaul.id("growing");
        private static final FileToIdConverter FILES = FileToIdConverter.json("growing");
        private static final FileToIdConverter REQUESTS = FileToIdConverter.json("requests");

        @Override
        protected Loaded prepare(SharedState state) {
            Map<Identifier, Growing> out = new HashMap<>();
            HaulDataLoader.read(state.resourceManager(), FILES, CODEC).forEach((file, growing) -> {
                if (BuiltInRegistries.ITEM.containsKey(growing.seed) && BuiltInRegistries.ITEM.containsKey(growing.crop)) {
                    out.put(growing.seed, growing);
                } else {
                    LongHaul.LOGGER.error("Skipping {}: there is no {} or no {}", file, growing.seed, growing.crop);
                }
            });
            List<Request> requests = new ArrayList<>();
            HaulDataLoader.read(state.resourceManager(), REQUESTS, Request.CODEC).forEach((file, request) -> {
                boolean real = (request.want().tag() || BuiltInRegistries.ITEM.containsKey(request.want().id()))
                        && request.pay().attachment().stream().allMatch(BuiltInRegistries.ITEM::containsKey);
                if (real) {
                    requests.add(request.withId(REQUESTS.fileToId(file).getPath()));
                } else {
                    LongHaul.LOGGER.error("Skipping {}: it wants or pays with an item that doesn't exist", file);
                }
            });
            return new Loaded(Map.copyOf(out), List.copyOf(requests));
        }

        @Override
        protected void apply(Loaded prepared, SharedState state) {
            table = prepared.growing;
            Requests.set(prepared.requests);
        }
    }
}
