package net.longhaul.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;
import net.longhaul.config.LongHaulConfig;
import net.longhaul.road.OrderTemplate;
import net.longhaul.road.Stop;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Everything the simulation needs to know: config, item weights and frames. Loaded by the server, synced to clients. */
public record Settings(LongHaulConfig config, WeightTable weights, Map<Identifier, FrameStats> frames,
                       List<Stop> road, List<OrderTemplate> orders) {
    public static final Codec<Settings> CODEC = RecordCodecBuilder.create(i -> i.group(
            LongHaulConfig.CODEC.fieldOf("config").forGetter(Settings::config),
            WeightTable.CODEC.fieldOf("weights").forGetter(Settings::weights),
            Codec.unboundedMap(Identifier.CODEC, FrameStats.CODEC).fieldOf("frames").forGetter(Settings::frames),
            Stop.CODEC.listOf().fieldOf("road").forGetter(Settings::road),
            OrderTemplate.CODEC.listOf().fieldOf("orders").forGetter(Settings::orders)
    ).apply(i, Settings::new));

    private static final Settings EMPTY =
            new Settings(LongHaulConfig.DEFAULT, new WeightTable(WeightTable.FALLBACK, List.of()), Map.of(), List.of(), List.of());

    // Kept apart because an integrated server and its client share these classes.
    private static volatile Settings server = EMPTY;
    private static volatile Settings client = EMPTY;

    public static Settings server() {
        return server;
    }

    public static Settings client() {
        return client;
    }

    public static Settings of(Player player) {
        return player.level().isClientSide() ? client : server;
    }

    public static void setServer(Settings settings) {
        server = settings;
    }

    public static void setClient(Settings settings) {
        client = settings;
    }

    public FrameStats frame(ItemStack worn) {
        return worn.isEmpty() ? config.noFrame() : frames.getOrDefault(BuiltInRegistries.ITEM.getKey(worn.getItem()), config.noFrame());
    }

    public boolean isFrame(ItemStack stack) {
        return !stack.isEmpty() && frames.containsKey(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }
}
