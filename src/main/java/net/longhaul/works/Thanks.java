package net.longhaul.works;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.longhaul.road.Deliveries;
import net.longhaul.road.Journey;
import net.longhaul.road.Outposts;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/** Thanking whoever built the thing you are standing on. Once a day for each builder and chunk. */
public final class Thanks {
    private static final int XP = 5;
    private static final int STANDING = 2;

    /** By player: "builder/chunk" already thanked today, and already pointed out this session. */
    private static final Map<UUID, Map<String, Long>> THANKED = new HashMap<>();
    private static final Map<UUID, Set<String>> NOTICED = new HashMap<>();

    private Thanks() {
    }

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 10 == 0) {
                server.getPlayerList().getPlayers().forEach(Thanks::notice);
            }
        });
        ServerPlayerEvents.JOIN.register(Thanks::hear);
        ServerPlayerEvents.LEAVE.register(player -> NOTICED.remove(player.getUUID()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            THANKED.clear();
            NOTICED.clear();
        });
    }

    /** Who made what this player is standing on, climbing or riding. Null for nobody, or the player themselves. */
    private static BuiltBlocks.Builder builderUnder(ServerPlayer player) {
        if (player.level().dimension() != Level.OVERWORLD) {
            return null;
        }
        BuiltBlocks built = BuiltBlocks.get(player.level().getServer());
        BuiltBlocks.Builder builder = Ziplines.builderOfRide(player, built);
        if (builder == null) {
            builder = built.at(player.blockPosition());
        }
        if (builder == null) {
            builder = built.at(player.getOnPos());
        }
        return builder == null || builder.id.equals(player.getUUID()) ? null : builder;
    }

    private static String key(ServerPlayer player, BuiltBlocks.Builder builder) {
        BlockPos pos = player.blockPosition();
        return builder.id + "/" + (pos.getX() >> 4) + "/" + (pos.getZ() >> 4);
    }

    private static void notice(ServerPlayer player) {
        BuiltBlocks.Builder builder = builderUnder(player);
        if (builder != null && NOTICED.computeIfAbsent(player.getUUID(), id -> new HashSet<>()).add(key(player, builder))) {
            player.sendOverlayMessage(Component.translatable("message.longhaul.built_by", builder.name, Component.keybind("key.longhaul.thank")));
        }
    }

    public static boolean thank(ServerPlayer player) {
        BuiltBlocks.Builder builder = builderUnder(player);
        if (builder == null) {
            return false;
        }
        long day = player.level().getGameTime() / 24000;
        Long last = THANKED.computeIfAbsent(player.getUUID(), id -> new HashMap<>()).put(key(player, builder), day);
        if (last != null && last == day) {
            return false;
        }
        MinecraftServer server = player.level().getServer();
        Outposts.Outpost land = Outposts.get(server).at(player.blockPosition());
        builder.thanks++;
        builder.unseen.add(land == null ? -1 : land.id);
        BuiltBlocks.get(server).setDirty();
        if (player.connection != null) {
            player.sendOverlayMessage(Component.translatable("message.longhaul.thanked", builder.name));
        }
        ServerPlayer online = server.getPlayerList().getPlayer(builder.id);
        if (online != null) {
            hear(online);
        }
        return true;
    }

    /** Passes on the thanks a builder hasn't heard yet. */
    public static void hear(ServerPlayer player) {
        BuiltBlocks built = BuiltBlocks.get(player.level().getServer());
        BuiltBlocks.Builder builder = built.byId(player.getUUID());
        if (builder == null || builder.unseen.isEmpty()) {
            return;
        }
        List<Integer> news = List.copyOf(builder.unseen);
        builder.unseen.clear();
        built.setDirty();
        Journey journey = Journey.of(player);
        for (int outpost : news) {
            if (journey.isLinked(outpost)) {
                journey = journey.addStanding(outpost, STANDING);
            }
        }
        journey.save(player);
        player.giveExperiencePoints(XP * news.size());
        Deliveries.award(player, "thanked");
        if (player.connection != null) {
            player.sendSystemMessage(Component.translatable("message.longhaul.thanks_heard", news.size(), builder.thanks));
        }
    }
}
