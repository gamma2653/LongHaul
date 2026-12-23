package net.longhaul.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;
import net.longhaul.camp.Land;
import net.longhaul.config.LongHaulConfig;
import net.longhaul.road.OrderTemplate;
import net.longhaul.road.Stop;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Everything the simulation needs to know: config, item weights and frames. Loaded by the server, synced to clients.
 *
 * @param attachments what can be fitted to a frame
 * @param animals what animals can carry, by entity type
 * @param tack what animals can wear for it
 * @param lands kinds of country in the order to try them. Clients don't get these: the server names things
 */
public record Settings(LongHaulConfig config, WeightTable weights, Map<Identifier, FrameStats> frames,
                       List<Stop> road, List<OrderTemplate> orders, List<Land> lands,
                       Map<Identifier, AttachmentStats> attachments, Map<Identifier, AnimalStats> animals, Map<Identifier, TackStats> tack) {
    public static final Codec<Settings> CODEC = RecordCodecBuilder.create(i -> i.group(
            LongHaulConfig.CODEC.fieldOf("config").forGetter(Settings::config),
            WeightTable.CODEC.fieldOf("weights").forGetter(Settings::weights),
            Codec.unboundedMap(Identifier.CODEC, FrameStats.CODEC).fieldOf("frames").forGetter(Settings::frames),
            Stop.CODEC.listOf().fieldOf("road").forGetter(Settings::road),
            OrderTemplate.CODEC.listOf().fieldOf("orders").forGetter(Settings::orders),
            Codec.unboundedMap(Identifier.CODEC, AttachmentStats.CODEC).optionalFieldOf("attachments", Map.of()).forGetter(Settings::attachments),
            Codec.unboundedMap(Identifier.CODEC, AnimalStats.CODEC).optionalFieldOf("animals", Map.of()).forGetter(Settings::animals),
            Codec.unboundedMap(Identifier.CODEC, TackStats.CODEC).optionalFieldOf("tack", Map.of()).forGetter(Settings::tack)
    ).apply(i, (config, weights, frames, road, orders, attachments, animals, tack) ->
            new Settings(config, weights, frames, road, orders, List.of(), attachments, animals, tack)));

    public Settings(LongHaulConfig config, WeightTable weights, Map<Identifier, FrameStats> frames,
                    List<Stop> road, List<OrderTemplate> orders, List<Land> lands) {
        this(config, weights, frames, road, orders, lands, Map.of(), Map.of(), Map.of());
    }

    private static final Settings EMPTY =
            new Settings(LongHaulConfig.DEFAULT, new WeightTable(WeightTable.FALLBACK, List.of()), Map.of(), List.of(), List.of(), List.of());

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

    /** What this kind of animal can carry, or null if it's no pack animal. */
    public AnimalStats animal(EntityType<?> type) {
        return animals.get(BuiltInRegistries.ENTITY_TYPE.getKey(type));
    }

    public TackStats tack(Item item) {
        return tack.getOrDefault(BuiltInRegistries.ITEM.getKey(item), TackStats.NONE);
    }

    public boolean isTack(ItemStack stack) {
        return !stack.isEmpty() && tack.containsKey(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    public AttachmentStats attachment(Item item) {
        return attachments.getOrDefault(BuiltInRegistries.ITEM.getKey(item), AttachmentStats.NONE);
    }

    public boolean isAttachment(ItemStack stack) {
        return !stack.isEmpty() && attachments.containsKey(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }
}
