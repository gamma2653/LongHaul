package net.longhaul.road;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.longhaul.LongHaul;
import net.longhaul.config.LongHaulConfig;
import net.longhaul.data.FrameStats;
import net.longhaul.data.Settings;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.entity.player.Player;

/**
 * How far one player has come.
 *
 * @param done     condition, in percent, of each finished story delivery
 * @param story    the story delivery being carried
 * @param order    the ordinary order being carried
 * @param standing trust earned at each outpost. An outpost is linked once it is in here
 * @param runs     how many loads have been handed out
 * @param orders   how many orders are finished
 */
public record Journey(List<Integer> done, Optional<Haul> story, Optional<Haul> order, Map<Integer, Integer> standing, int runs, int orders) {
    public static final Journey START = new Journey(List.of(), Optional.empty(), Optional.empty(), Map.of(), 0, 0);

    public static final Codec<Journey> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.listOf().optionalFieldOf("done", List.of()).forGetter(Journey::done),
            Haul.CODEC.optionalFieldOf("story").forGetter(Journey::story),
            Haul.CODEC.optionalFieldOf("order").forGetter(Journey::order),
            Codec.unboundedMap(Codec.STRING.xmap(Integer::valueOf, String::valueOf), Codec.INT)
                    .optionalFieldOf("standing", Map.of()).forGetter(Journey::standing),
            Codec.INT.optionalFieldOf("runs", 0).forGetter(Journey::runs),
            Codec.INT.optionalFieldOf("orders", 0).forGetter(Journey::orders)
    ).apply(i, Journey::new));

    /** Where to go next when there is nothing to deliver. */
    public record Waymark(String name, BlockPos pos) {
        static final Codec<Waymark> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("name").forGetter(Waymark::name),
                BlockPos.CODEC.fieldOf("pos").forGetter(Waymark::pos)
        ).apply(i, Waymark::new));
    }

    public static final AttachmentType<Journey> TYPE = AttachmentRegistry.create(LongHaul.id("journey"),
            b -> b.persistent(CODEC).copyOnDeath().syncWith(ByteBufCodecs.fromCodecTrusted(CODEC), AttachmentSyncPredicate.targetOnly()));
    public static final AttachmentType<Waymark> WAYMARK = AttachmentRegistry.create(LongHaul.id("waymark"),
            b -> b.syncWith(ByteBufCodecs.fromCodecTrusted(Waymark.CODEC), AttachmentSyncPredicate.targetOnly()));

    public static void init() {
        // Loads the class, which registers the types.
    }

    public static Journey of(Player player) {
        return player.getAttachedOrElse(TYPE, START);
    }

    public void save(Player player) {
        player.setAttached(TYPE, this);
    }

    public Journey withStory(Haul haul) {
        return new Journey(done, Optional.ofNullable(haul), order, standing, haul == null ? runs : Math.max(runs, haul.run()), orders);
    }

    public Journey withOrder(Haul haul) {
        return new Journey(done, story, Optional.ofNullable(haul), standing, haul == null ? runs : Math.max(runs, haul.run()), orders);
    }

    public Journey finishStory(int condition) {
        List<Integer> all = new ArrayList<>(done);
        all.add(condition);
        return new Journey(List.copyOf(all), Optional.empty(), order, standing, runs, orders);
    }

    public Journey finishOrder() {
        return new Journey(done, story, Optional.empty(), standing, runs, orders + 1);
    }

    /** Adds trust at an outpost, never below 0. This also links the outpost. */
    public Journey addStanding(int outpost, int amount) {
        Map<Integer, Integer> all = new HashMap<>(standing);
        all.merge(outpost, Math.max(0, amount), (old, ignored) -> Math.max(0, old + amount));
        return new Journey(done, story, order, Map.copyOf(all), runs, orders);
    }

    public int standingAt(int outpost) {
        return standing.getOrDefault(outpost, 0);
    }

    public boolean isLinked(int outpost) {
        return standing.containsKey(outpost);
    }

    /** Whether parcels from this run are still wanted. */
    public boolean isActive(int run) {
        return story.filter(h -> h.run() == run).isPresent() || order.filter(h -> h.run() == run).isPresent();
    }

    /** Index into the config's ranks plus one, 0 before the first. */
    public int rank(LongHaulConfig config) {
        int rank = 0;
        for (LongHaulConfig.Rank r : config.ranks()) {
            if (done.size() >= r.deliveries()) {
                rank++;
            }
        }
        return rank;
    }

    /** A practised back gets more out of the same frame. */
    public static FrameStats practised(Player player, FrameStats frame) {
        LongHaulConfig config = Settings.of(player).config();
        int rank = of(player).rank(config);
        if (rank == 0) {
            return frame;
        }
        LongHaulConfig.Rank r = config.ranks().get(rank - 1);
        return new FrameStats(frame.height(), frame.rating() * (1 + r.rating()), Math.min(1, frame.stability() + r.stability()), frame.autoSteady(), frame.attachments());
    }
}
