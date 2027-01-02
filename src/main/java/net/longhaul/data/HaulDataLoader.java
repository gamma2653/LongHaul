package net.longhaul.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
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
import net.longhaul.camp.Land;
import net.longhaul.config.LongHaulConfig;
import net.longhaul.road.OrderTemplate;
import net.longhaul.road.Stop;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

/** Loads {@code data/<namespace>/weights/*.json} frames, attachments, animals, tack, road, orders and lands the same way, plus the config file. */
public final class HaulDataLoader extends SimpleReloadListener<Settings> {
    public static final Identifier ID = LongHaul.id("haul_data");

    private static final FileToIdConverter WEIGHTS = FileToIdConverter.json("weights");
    private static final FileToIdConverter FRAMES = FileToIdConverter.json("frames");
    private static final FileToIdConverter ROAD = FileToIdConverter.json("road");
    private static final FileToIdConverter ORDERS = FileToIdConverter.json("orders");

    private static final FileToIdConverter LANDS = FileToIdConverter.json("lands");
    private static final FileToIdConverter ATTACHMENTS = FileToIdConverter.json("attachments");
    private static final FileToIdConverter ANIMALS = FileToIdConverter.json("animals");
    private static final FileToIdConverter TACK = FileToIdConverter.json("tack");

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

    private record AttachmentFile(Identifier item, AttachmentStats stats) {
        static final Codec<AttachmentFile> CODEC = RecordCodecBuilder.create(i -> i.group(
                Identifier.CODEC.fieldOf("item").forGetter(AttachmentFile::item),
                AttachmentStats.CODEC.optionalFieldOf("stats", AttachmentStats.NONE).forGetter(AttachmentFile::stats)
        ).apply(i, AttachmentFile::new));
    }

    private record AnimalFile(Identifier entity, AnimalStats stats) {
        static final Codec<AnimalFile> CODEC = RecordCodecBuilder.create(i -> i.group(
                Identifier.CODEC.fieldOf("entity").forGetter(AnimalFile::entity),
                AnimalStats.CODEC.fieldOf("stats").forGetter(AnimalFile::stats)
        ).apply(i, AnimalFile::new));
    }

    private record TackFile(Identifier item, TackStats stats) {
        static final Codec<TackFile> CODEC = RecordCodecBuilder.create(i -> i.group(
                Identifier.CODEC.fieldOf("item").forGetter(TackFile::item),
                TackStats.CODEC.fieldOf("stats").forGetter(TackFile::stats)
        ).apply(i, TackFile::new));
    }

    @Override
    protected Settings prepare(SharedState state) {
        ResourceManager manager = state.resourceManager();

        List<WeightFile> files = new ArrayList<>(read(manager, WEIGHTS, WeightFile.CODEC).values());
        files.sort(Comparator.comparingInt(WeightFile::priority).reversed());
        List<WeightTable.Rule> rules = new ArrayList<>(files.stream().flatMap(f -> f.rules.stream()).toList());
        float fallback = files.stream().flatMap(f -> f.defaultWeight.stream()).findFirst().orElse(WeightTable.FALLBACK);

        Map<Identifier, FrameStats> frames = new HashMap<>();
        read(manager, FRAMES, FrameFile.CODEC).values().forEach(f -> frames.put(f.item, f.stats));

        // An attachment's own file says what it weighs, unless a weights file names it.
        Map<Identifier, AttachmentStats> attachments = new HashMap<>();
        read(manager, ATTACHMENTS, AttachmentFile.CODEC).values().forEach(f -> attachments.put(f.item, f.stats));
        attachments.forEach((item, stats) -> rules.add(new WeightTable.Rule(item.toString(), stats.weight())));

        Map<Identifier, AnimalStats> animals = new HashMap<>();
        read(manager, ANIMALS, AnimalFile.CODEC).values().forEach(f -> animals.put(f.entity, f.stats));
        Map<Identifier, TackStats> tack = new HashMap<>();
        read(manager, TACK, TackFile.CODEC).values().forEach(f -> tack.put(f.item, f.stats));

        List<Stop> road = read(manager, ROAD, Stop.CODEC).entrySet().stream()
                .map(e -> e.getValue().withId(ROAD.fileToId(e.getKey()).getPath()))
                .sorted(Comparator.comparingInt(Stop::order))
                .toList();

        Map<Identifier, Land> landFiles = read(manager, LANDS, Land.CODEC);
        Land base = landFiles.get(LANDS.idToFile(LongHaul.id(Land.DEFAULT)));
        List<Land> lands = landFiles.entrySet().stream()
                .map(e -> e.getValue().complete(LANDS.fileToId(e.getKey()).getPath(), base))
                .sorted(Comparator.comparingInt(Land::priority).reversed())
                .toList();

        return new Settings(LongHaulConfig.load(), new WeightTable(fallback, rules), Map.copyOf(frames),
                road, List.copyOf(read(manager, ORDERS, OrderTemplate.CODEC).values()), lands, Map.copyOf(attachments),
                Map.copyOf(animals), Map.copyOf(tack));
    }

    @Override
    protected void apply(Settings prepared, SharedState state) {
        Settings.setServer(prepared);
        LongHaul.LOGGER.info("Loaded {} pack frames, {} stops on the road and {} kinds of order",
                prepared.frames().size(), prepared.road().size(), prepared.orders().size());
    }

    /** Every readable file of a kind. Broken ones are logged and left out. */
    public static <T> Map<Identifier, T> read(ResourceManager manager, FileToIdConverter converter, Codec<T> codec) {
        Map<Identifier, T> out = new java.util.TreeMap<>();
        for (Map.Entry<Identifier, Resource> entry : converter.listMatchingResources(manager).entrySet()) {
            try (Reader reader = entry.getValue().openAsReader()) {
                parse(entry.getKey(), JsonParser.parseReader(reader), codec).ifPresent(value -> out.put(entry.getKey(), value));
            } catch (IOException | RuntimeException e) {
                LongHaul.LOGGER.error("Could not read {}", entry.getKey(), e);
            }
        }
        return out;
    }

    /** All of a file or nothing: half a file could mean anything. */
    static <T> Optional<T> parse(Identifier file, JsonElement json, Codec<T> codec) {
        DataResult<T> read = codec.parse(JsonOps.INSTANCE, json);
        read.error().ifPresent(error -> LongHaul.LOGGER.error("Skipping {}: {}", file, error.message()));
        return read.result();
    }
}
