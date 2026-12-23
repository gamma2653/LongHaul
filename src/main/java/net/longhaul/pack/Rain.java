package net.longhaul.pack;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.longhaul.config.ExposureConfig;
import net.longhaul.data.Settings;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** Rain slowly gets into fragile cargo that isn't covered. */
public final class Rain {
    private static final class Soaking {
        int ticks;
        long warned = -WARN_INTERVAL;
    }

    private static final int WARN_INTERVAL = 5 * 60 * 20;
    private static final Map<UUID, Soaking> SOAKING = new ConcurrentHashMap<>();

    private Rain() {
    }

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(server -> server.getPlayerList().getPlayers().forEach(player -> {
            if (player.level().isRaining()) {
                tick(player, isRainedOn(player));
            }
        }));
        ServerPlayerEvents.LEAVE.register(player -> SOAKING.remove(player.getUUID()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> SOAKING.clear());
    }

    public static boolean isRainedOn(ServerPlayer player) {
        return player.level().isRainingAt(BlockPos.containing(player.getEyePosition()));
    }

    /** Counts only time in the rain with something to lose. Shelter stops the count but doesn't dry anything. */
    public static void tick(ServerPlayer player, boolean rainedOn) {
        ExposureConfig config = Settings.of(player).config().exposure();
        if (!rainedOn || config.rainWear() == 0 || !player.isAlive() || PackSlots.isExempt(player) || !Exposure.isExposed(player)) {
            return;
        }
        Soaking soaking = SOAKING.computeIfAbsent(player.getUUID(), id -> new Soaking());
        long now = player.level().getGameTime();
        if (now - soaking.warned >= WARN_INTERVAL && player.connection != null) {
            soaking.warned = now;
            player.sendOverlayMessage(Component.translatable("message.longhaul.cargo_wet"));
        }
        if (++soaking.ticks >= config.rainSeconds() * 20) {
            soaking.ticks = 0;
            Exposure.wet(player, config.rainWear());
        }
    }
}
