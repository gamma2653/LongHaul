package net.longhaul.config;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.longhaul.LongHaul;
import net.longhaul.balance.BalanceModel;
import net.longhaul.data.FrameStats;

/**
 * Gameplay tuning, read from {@code config/longhaul.json}. The server's copy is authoritative and is
 * sent to clients. Every field is optional, so an old or partial file keeps working.
 */
public record LongHaulConfig(boolean blockMainInventory, FrameStats noFrame, List<LoadTier> loadTiers,
                             BalanceModel.Params balance, Stumble stumble, int secondsPerRedstone,
                             boolean road, List<Rank> ranks, Territory territory, Camps camps, int mapRadius,
                             ExposureConfig exposure, CampKitRules campKit, Keepers keepers, BoatsConfig boats, AnimalsConfig animals,
                             RaidersConfig raiders) {

    public LongHaulConfig {
        // A carrier's rank is a place in this list, so it has to rise whatever order the file has.
        ranks = ranks.stream().sorted(Comparator.comparingInt(Rank::deliveries)).toList();
    }

    public LongHaulConfig(boolean blockMainInventory, FrameStats noFrame, List<LoadTier> loadTiers,
                          BalanceModel.Params balance, Stumble stumble, int secondsPerRedstone,
                          boolean road, List<Rank> ranks, Territory territory, Camps camps, int mapRadius) {
        this(blockMainInventory, noFrame, loadTiers, balance, stumble, secondsPerRedstone, road, ranks, territory, camps, mapRadius,
                ExposureConfig.DEFAULT, CampKitRules.DEFAULT, Keepers.DEFAULT, BoatsConfig.DEFAULT, AnimalsConfig.DEFAULT,
                RaidersConfig.DEFAULT);
    }

    /** What finished story deliveries do for a carrier: more rated weight (0.1 is 10%) and stability from any frame. */
    public record Rank(int deliveries, float rating, float stability) {
        public static final Codec<Rank> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(0, 1000).fieldOf("deliveries").forGetter(Rank::deliveries),
                Codec.floatRange(0, 10).optionalFieldOf("rating", 0F).forGetter(Rank::rating),
                Codec.floatRange(0, 1).optionalFieldOf("stability", 0F).forGetter(Rank::stability)
        ).apply(i, Rank::new));
    }

    /** From this much standing, this many blocks may be placed around an outpost. -1 is no limit. */
    public record Allowance(int standing, int blocks) {
        public static final Codec<Allowance> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(0, 1_000_000).fieldOf("standing").forGetter(Allowance::standing),
                Codec.intRange(-1, 1_000_000).fieldOf("blocks").forGetter(Allowance::blocks)
        ).apply(i, Allowance::new));
    }

    /**
     * The land an outpost looks after: a square of chunks around it, {@code 2 * radius + 1} to a side.
     *
     * @param tiers in rising order of standing
     */
    public record Territory(boolean enabled, int radius, List<Allowance> tiers) {
        public static final Territory DEFAULT = new Territory(true, 3, List.of(
                new Allowance(0, 32), new Allowance(10, 128), new Allowance(30, 512), new Allowance(60, 2048), new Allowance(100, -1)));
        public static final Codec<Territory> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.BOOL.optionalFieldOf("enabled", DEFAULT.enabled).forGetter(Territory::enabled),
                Codec.intRange(0, 32).optionalFieldOf("radius_chunks", DEFAULT.radius).forGetter(Territory::radius),
                Allowance.CODEC.listOf().optionalFieldOf("tiers", DEFAULT.tiers).forGetter(Territory::tiers)
        ).apply(i, Territory::new));

        public Territory {
            // A standing is a place in this list, as a rank is.
            tiers = tiers.stream().sorted(Comparator.comparingInt(Allowance::standing)).toList();
        }

        /** Index of the best tier this standing reaches. */
        public int tier(int standing) {
            int best = 0;
            for (int i = 0; i < tiers.size(); i++) {
                if (standing >= tiers.get(i).standing) {
                    best = i;
                }
            }
            return best;
        }

        /** Blocks allowed at this standing, or -1 for no limit. */
        public int blocks(int standing) {
            return !enabled || tiers.isEmpty() ? -1 : tiers.get(tier(standing)).blocks;
        }
    }

    /**
     * @param safeRadius     how far from a camp's fire monsters keep away, in blocks. 0 turns this off
     * @param growth         how many deliveries a camp must have had for each time it grows
     * @param stewFood       hunger that a bowl from a camp's stew pot restores
     * @param stewSaturation how long a bowl lasts, as a saturation modifier like food has
     * @param stewPerDay     bowls for each player, in each camp, each day
     */
    public record Camps(int safeRadius, List<Integer> growth, int stewFood, float stewSaturation, int stewPerDay) {
        public static final Camps DEFAULT = new Camps(24, List.of(1, 3, 6), 6, 0.6F, 1);
        public static final Codec<Camps> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(0, 64).optionalFieldOf("safe_radius", DEFAULT.safeRadius).forGetter(Camps::safeRadius),
                Codec.intRange(0, 100_000).listOf().optionalFieldOf("growth", DEFAULT.growth).forGetter(Camps::growth),
                Codec.intRange(0, 20).optionalFieldOf("stew_food", DEFAULT.stewFood).forGetter(Camps::stewFood),
                Codec.floatRange(0, 10).optionalFieldOf("stew_saturation", DEFAULT.stewSaturation).forGetter(Camps::stewSaturation),
                Codec.intRange(0, 64).optionalFieldOf("stew_per_day", DEFAULT.stewPerDay).forGetter(Camps::stewPerDay)
        ).apply(i, Camps::new));

        public Camps(int safeRadius, List<Integer> growth) {
            this(safeRadius, growth, DEFAULT.stewFood, DEFAULT.stewSaturation, DEFAULT.stewPerDay);
        }

        public int stage(int deliveries) {
            return (int) growth.stream().filter(needed -> deliveries >= needed).count();
        }
    }

    /** What a load does to its carrier once weight / rating goes above {@code above}. */
    public record LoadTier(float above, float speed, float jump, float fallDamage,
                           boolean sprint, boolean sprintUphill, boolean climb) {
        public static final LoadTier NONE = new LoadTier(0, 0, 0, 0, true, true, true);
        public static final Codec<LoadTier> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.floatRange(0, 100).fieldOf("above").forGetter(LoadTier::above),
                Codec.floatRange(-1, 10).optionalFieldOf("speed", 0F).forGetter(LoadTier::speed),
                Codec.floatRange(-1, 10).optionalFieldOf("jump_height", 0F).forGetter(LoadTier::jump),
                Codec.floatRange(-1, 10).optionalFieldOf("fall_damage", 0F).forGetter(LoadTier::fallDamage),
                Codec.BOOL.optionalFieldOf("can_sprint", true).forGetter(LoadTier::sprint),
                Codec.BOOL.optionalFieldOf("can_sprint_uphill", true).forGetter(LoadTier::sprintUphill),
                Codec.BOOL.optionalFieldOf("can_climb", true).forGetter(LoadTier::climb)
        ).apply(i, LoadTier::new));
    }

    /** What happens when balance is lost. */
    public record Stumble(int minSlots, int maxSlots, float fragileBreakChance, int graceTicks) {
        public static final Stumble DEFAULT = new Stumble(1, 3, 0.35F, 60);
        public static final Codec<Stumble> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(0, 27).optionalFieldOf("min_slots", DEFAULT.minSlots).forGetter(Stumble::minSlots),
                Codec.intRange(0, 27).optionalFieldOf("max_slots", DEFAULT.maxSlots).forGetter(Stumble::maxSlots),
                Codec.floatRange(0, 1).optionalFieldOf("fragile_break_chance", DEFAULT.fragileBreakChance).forGetter(Stumble::fragileBreakChance),
                Codec.intRange(0, 1200).optionalFieldOf("grace_ticks", DEFAULT.graceTicks).forGetter(Stumble::graceTicks)
        ).apply(i, Stumble::new));
    }

    public static final LongHaulConfig DEFAULT = new LongHaulConfig(
            true,
            new FrameStats(2, 48, 0.1F, 0),
            List.of(
                    new LoadTier(0.5F, -0.10F, 0, 0, true, false, true),
                    new LoadTier(0.8F, -0.25F, -0.30F, 0.25F, false, false, true),
                    new LoadTier(1.0F, -0.50F, -1.00F, 0.25F, false, false, false)),
            BalanceModel.Params.DEFAULT,
            Stumble.DEFAULT,
            60,
            true,
            List.of(new Rank(3, 0.15F, 0.04F), new Rank(6, 0.30F, 0.08F), new Rank(9, 0.45F, 0.12F), new Rank(12, 0.60F, 0.16F)),
            Territory.DEFAULT,
            Camps.DEFAULT,
            6);

    public static final Codec<LongHaulConfig> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.BOOL.optionalFieldOf("block_main_inventory", DEFAULT.blockMainInventory).forGetter(LongHaulConfig::blockMainInventory),
            FrameStats.CODEC.optionalFieldOf("no_frame", DEFAULT.noFrame).forGetter(LongHaulConfig::noFrame),
            LoadTier.CODEC.listOf().optionalFieldOf("load_tiers", DEFAULT.loadTiers).forGetter(LongHaulConfig::loadTiers),
            BalanceModel.Params.CODEC.optionalFieldOf("balance", DEFAULT.balance).forGetter(LongHaulConfig::balance),
            Stumble.CODEC.optionalFieldOf("stumble", DEFAULT.stumble).forGetter(LongHaulConfig::stumble),
            Codec.intRange(1, 86400).optionalFieldOf("seconds_per_redstone", DEFAULT.secondsPerRedstone).forGetter(LongHaulConfig::secondsPerRedstone),
            Codec.BOOL.optionalFieldOf("road", DEFAULT.road).forGetter(LongHaulConfig::road),
            Rank.CODEC.listOf().optionalFieldOf("ranks", DEFAULT.ranks).forGetter(LongHaulConfig::ranks),
            Territory.CODEC.optionalFieldOf("territory", DEFAULT.territory).forGetter(LongHaulConfig::territory),
            Camps.CODEC.optionalFieldOf("camps", DEFAULT.camps).forGetter(LongHaulConfig::camps),
            Codec.intRange(0, 16).optionalFieldOf("map_radius_chunks", DEFAULT.mapRadius).forGetter(LongHaulConfig::mapRadius),
            ExposureConfig.CODEC.optionalFieldOf("exposure", DEFAULT.exposure).forGetter(LongHaulConfig::exposure),
            CampKitRules.CODEC.optionalFieldOf("camp_kit", DEFAULT.campKit).forGetter(LongHaulConfig::campKit),
            Keepers.CODEC.optionalFieldOf("keepers", DEFAULT.keepers).forGetter(LongHaulConfig::keepers),
            BoatsConfig.CODEC.optionalFieldOf("boats", DEFAULT.boats).forGetter(LongHaulConfig::boats),
            // A codec group takes sixteen, so the last one is two. Anything new can be paired up in the same way.
            Codec.mapPair(AnimalsConfig.CODEC.optionalFieldOf("animals", DEFAULT.animals), RaidersConfig.CODEC.optionalFieldOf("raiders", DEFAULT.raiders))
                    .forGetter(c -> Pair.of(c.animals, c.raiders))
    ).apply(i, (block, frame, tiers, balance, stumble, redstone, road, ranks, territory, camps, map, exposure, kit, keepers, boats, last) ->
            new LongHaulConfig(block, frame, tiers, balance, stumble, redstone, road, ranks, territory, camps, map, exposure, kit, keepers, boats,
                    last.getFirst(), last.getSecond())));

    /** The heaviest tier whose limit the ratio has passed. */
    public LoadTier tierFor(float ratio) {
        LoadTier best = LoadTier.NONE;
        for (LoadTier tier : loadTiers) {
            if (ratio > tier.above && tier.above >= best.above) {
                best = tier;
            }
        }
        return best;
    }

    public static LongHaulConfig load() {
        return load(FabricLoader.getInstance().getConfigDir().resolve("longhaul.json"));
    }

    /**
     * Reads the file, writing the defaults first if there is none. A setting that can't be read gets its default and the
     * others still count. The file is never changed, and one that isn't JSON at all gives the defaults.
     */
    public static LongHaulConfig load(Path path) {
        try {
            if (Files.notExists(path)) {
                JsonElement json = ConfigTemplate.write(DEFAULT);
                Files.createDirectories(path.toAbsolutePath().getParent());
                Files.writeString(path, new GsonBuilder().setPrettyPrinting().create().toJson(json) + "\n");
                return DEFAULT;
            }
            JsonElement json = JsonParser.parseString(Files.readString(path));
            if (json instanceof JsonObject settings) {
                dropUnreadable(settings, path);
            }
            return CODEC.parse(JsonOps.INSTANCE, json).getOrThrow(IllegalArgumentException::new);
        } catch (IOException | RuntimeException e) {
            LongHaul.LOGGER.error("Could not read {}, using default settings", path, e);
            return DEFAULT;
        }
    }

    /** Takes out each top-level setting that can't be read, so that one mistake doesn't undo all the rest. */
    private static void dropUnreadable(JsonObject settings, Path path) {
        for (String name : List.copyOf(settings.keySet())) {
            JsonObject alone = new JsonObject();
            alone.add(name, settings.get(name));
            CODEC.parse(JsonOps.INSTANCE, alone).error().ifPresent(error -> {
                LongHaul.LOGGER.error("Could not read \"{}\" in {}, using its default: {}", name, path, error.message());
                settings.remove(name);
            });
        }
    }
}
