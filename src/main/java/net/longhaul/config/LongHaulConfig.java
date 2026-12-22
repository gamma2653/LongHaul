package net.longhaul.config;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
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
                             BalanceModel.Params balance, Stumble stumble, int secondsPerRedstone) {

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
            60);

    public static final Codec<LongHaulConfig> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.BOOL.optionalFieldOf("block_main_inventory", DEFAULT.blockMainInventory).forGetter(LongHaulConfig::blockMainInventory),
            FrameStats.CODEC.optionalFieldOf("no_frame", DEFAULT.noFrame).forGetter(LongHaulConfig::noFrame),
            LoadTier.CODEC.listOf().optionalFieldOf("load_tiers", DEFAULT.loadTiers).forGetter(LongHaulConfig::loadTiers),
            BalanceModel.Params.CODEC.optionalFieldOf("balance", DEFAULT.balance).forGetter(LongHaulConfig::balance),
            Stumble.CODEC.optionalFieldOf("stumble", DEFAULT.stumble).forGetter(LongHaulConfig::stumble),
            Codec.intRange(1, 86400).optionalFieldOf("seconds_per_redstone", DEFAULT.secondsPerRedstone).forGetter(LongHaulConfig::secondsPerRedstone)
    ).apply(i, LongHaulConfig::new));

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

    /** Reads the file, writing the defaults first if there is none. A broken file is left alone and defaults are used. */
    public static LongHaulConfig load(Path path) {
        try {
            if (Files.notExists(path)) {
                JsonElement json = ConfigTemplate.write(DEFAULT);
                Files.createDirectories(path.toAbsolutePath().getParent());
                Files.writeString(path, new GsonBuilder().setPrettyPrinting().create().toJson(json) + "\n");
                return DEFAULT;
            }
            return CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(Files.readString(path)))
                    .getOrThrow(IllegalArgumentException::new);
        } catch (IOException | RuntimeException e) {
            LongHaul.LOGGER.error("Could not read {}, using default settings", path, e);
            return DEFAULT;
        }
    }
}
