package net.longhaul.item;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.longhaul.data.AttachmentStats;
import net.longhaul.pack.PackLoad;
import net.longhaul.pack.PackSlots;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** Lets a wind charge go under the pack: a push forward and up, and a soft landing after it. */
public final class WindVent {
    /** The game time at which each player's vent is ready again. */
    private static final Map<UUID, Long> READY = new ConcurrentHashMap<>();

    private WindVent() {
    }

    static void forget(ServerPlayer player) {
        READY.remove(player.getUUID());
    }

    static void clear() {
        READY.clear();
    }

    /** Asked for by the client. Returns whether anything happened. */
    public static boolean blow(ServerPlayer player) {
        AttachmentStats.Boost boost = Attachments.stats(player).boost().orElse(null);
        if (boost == null || !player.isAlive() || player.isSpectator() || player.isPassenger() || player.isSleeping() || player.getAbilities().flying) {
            return false;
        }
        ServerLevel level = player.level();
        long now = level.getGameTime();
        if (now < READY.getOrDefault(player.getUUID(), 0L)) {
            return false;
        }
        if (!player.hasInfiniteMaterials() && !FramePower.take(player.getInventory(), Items.WIND_CHARGE)) {
            if (player.connection != null) {
                player.sendOverlayMessage(Component.translatable("message.longhaul.vent_empty"));
            }
            return false;
        }
        READY.put(player.getUUID(), now + boost.cooldown());
        if (player.connection != null && boost.cooldown() > 0) {
            // Only to show it: the vent in the pack screen greys out.
            int slot = Attachments.find(player, stats -> stats.boost().isPresent());
            player.getCooldowns().addCooldown(Attachments.at(player.getItemBySlot(EquipmentSlot.CHEST), slot), boost.cooldown());
        }

        float share = PackSlots.isExempt(player) ? 1 : AttachmentStats.Boost.underLoad(PackLoad.of(player).ratio());
        float yaw = player.getYRot() * Mth.DEG_TO_RAD;
        double forward = boost.strength() * share;
        player.setDeltaMovement(new Vec3(-Mth.sin(yaw) * forward, boost.lift() * share, Mth.cos(yaw) * forward));
        player.syncVelocity = true;
        // As with a wind charge underfoot, only a drop below this point counts as a fall.
        player.setIgnoreFallDamageFromCurrentImpulse(true, player.position());

        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WIND_CHARGE_BURST, SoundSource.PLAYERS, 1, 1);
        level.sendParticles(ParticleTypes.GUST_EMITTER_SMALL, player.getX(), player.getY(), player.getZ(), 1, 0, 0, 0, 0);
        return true;
    }
}
