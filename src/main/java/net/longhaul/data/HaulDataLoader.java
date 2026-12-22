package net.longhaul.data;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.resource.v1.reloader.SimpleReloadListener;
import net.longhaul.LongHaul;
import net.longhaul.config.LongHaulConfig;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

/** Loads {@code data/<namespace>/weights/*.json} and {@code data/<namespace>/frames/*.json}, plus the config file. */
public final class HaulDataLoader extends SimpleReloadListener<Settings> {
    public static final Identifier ID = LongHaul.id("haul_data");

    private static final FileToIdConverter WEIGHTS = FileToIdConverter.json("weights");
    private static final FileToIdConverter FRAMES = FileToIdConverter.json("frames");

    private record WeightFile(int priority, Optional<Float> defaultWeight, List<WeightTable.Rule> rules) {
        static final Codec<WeightFile> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.optionalFieldOf("priority", 0).forGetter(WeightFile::priority),
                Codec.floatRange(0, 100_000).optionalFieldOf("default").forGetter(WeightFile::defaultWeight),
                WeightTable.Rule.CODEC.listOf().fieldOf("rules").forGetter(WeightFile::rules)
        ).apply(i, WeightFile::new));
    }

    private record FrameFile(Identifier item, FrameStats stats) {
        static final Codec<FrameFile> CODEC = RecordCodecBuilder.create(i -> i.group(
                Identifier.CODEC.fieldOf("item").forGetter(FrameFile::item),
                FrameStats.CODEC.fieldOf("stats").forGetter(FrameFile::stats)
        ).apply(i, FrameFile::new));
    }

    @Override
    protected Settings prepare(SharedState state) {
        ResourceManager manager = state.resourceManager();

        List<WeightFile> files = new ArrayList<>(read(manager, WEIGHTS, WeightFile.CODEC).values());
        files.sort(Comparator.comparingInt(WeightFile::priority).reversed());
        List<WeightTable.Rule> rules = files.stream().flatMap(f -> f.rules.stream()).toList();
        float fallback = files.stream().flatMap(f -> f.defaultWeight.stream()).findFirst().orElse(WeightTable.FALLBACK);

        Map<Identifier, FrameStats> frames = new HashMap<>();
        read(manager, FRAMES, FrameFile.CODEC).values().forEach(f -> frames.put(f.item, f.stats));

        return new Settings(LongHaulConfig.load(), new WeightTable(fallback, rules), Map.copyOf(frames));
    }

    @Override
    protected void apply(Settings prepared, SharedState state) {
        Settings.setServer(prepared);
        LongHaul.LOGGER.info("Loaded {} pack frames", prepared.frames().size());
    }

    private static <T> Map<Identifier, T> read(ResourceManager manager, FileToIdConverter converter, Codec<T> codec) {
        Map<Identifier, T> out = new java.util.TreeMap<>();
        for (Map.Entry<Identifier, Resource> entry : converter.listMatchingResources(manager).entrySet()) {
            try (Reader reader = entry.getValue().openAsReader()) {
                codec.parse(JsonOps.INSTANCE, JsonParser.parseReader(reader))
                        .resultOrPartial(error -> LongHaul.LOGGER.error("Skipping {}: {}", entry.getKey(), error))
                        .ifPresent(value -> out.put(entry.getKey(), value));
            } catch (IOException | RuntimeException e) {
                LongHaul.LOGGER.error("Could not read {}", entry.getKey(), e);
            }
        }
        return out;
    }
}
