package net.longhaul.item;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.longhaul.LongHaul;
import net.longhaul.data.AttachmentStats;
import net.longhaul.menu.PackFurnaceMenu;
import net.longhaul.pack.CargoCover;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

/** Runs what is fitted to each worn frame, on the server. */
public final class AttachmentSystem {
    private static final class Walk {
        Vec3 last;
        int steps;
    }

    private static final Identifier SPRING = LongHaul.id("spring");
    /** Slower than this, in blocks per tick, is standing still. */
    private static final double STILL = 0.01;
    private static final double TELEPORT = 10;
    /** The furnace catches up once a second of walking, so the frame isn't sent to everybody each tick. */
    private static final int COOK_INTERVAL = 20;
    private static final Map<UUID, Walk> WALKS = new ConcurrentHashMap<>();

    private AttachmentSystem() {
    }

    public static void init() {
        PackLantern.init();
        CargoCover.register(player -> Attachments.stats(player).covers());
        ServerTickEvents.END_SERVER_TICK.register(server -> server.getPlayerList().getPlayers().forEach(AttachmentSystem::tick));
        ServerPlayerEvents.JOIN.register(PackLantern::putOut);
        ServerPlayerEvents.LEAVE.register(AttachmentSystem::forget);
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            if (!alive) {
                PackLantern.putOut(oldPlayer);
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> server.getPlayerList().getPlayers().forEach(PackLantern::putOut));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            WALKS.clear();
            WindVent.clear();
        });
    }

    private static void forget(ServerPlayer player) {
        PackLantern.putOut(player);
        WALKS.remove(player.getUUID());
        WindVent.forget(player);
    }

    public static void tick(ServerPlayer player) {
        AttachmentStats stats = player.isAlive() && !player.isSpectator() ? Attachments.stats(player) : AttachmentStats.NONE;
        PackLantern.tick(player, stats.light());
        apply(player, Attributes.FALL_DAMAGE_MULTIPLIER, stats.fallDamage(), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        apply(player, Attributes.SAFE_FALL_DISTANCE, stats.safeFall(), AttributeModifier.Operation.ADD_VALUE);

        Walk walk = WALKS.computeIfAbsent(player.getUUID(), id -> new Walk());
        double moved = walk.last == null ? 0 : walk.last.distanceTo(player.position());
        walk.last = player.position();
        if (stats.smeltTicks() == 0) {
            walk.steps = 0;
        } else if (moved > STILL && moved < TELEPORT && ++walk.steps >= COOK_INTERVAL) {
            walk.steps = 0;
            PackFurnace furnace = player.containerMenu instanceof PackFurnaceMenu menu && menu.stillValid(player) ? menu.furnace() : PackFurnace.of(player);
            furnace.cook(COOK_INTERVAL);
        }
    }

    private static void apply(ServerPlayer player, Holder<Attribute> attribute, double amount, AttributeModifier.Operation operation) {
        AttributeInstance instance = player.getAttribute(attribute);
        AttributeModifier current = instance == null ? null : instance.getModifier(SPRING);
        if (instance == null || amount == (current == null ? 0 : current.amount())) {
            return;
        }
        if (amount == 0) {
            instance.removeModifier(SPRING);
        } else {
            instance.addOrUpdateTransientModifier(new AttributeModifier(SPRING, amount, operation));
        }
    }
}
