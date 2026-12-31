package net.longhaul.boat;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.longhaul.LongHaul;
import net.longhaul.animal.AnimalSystem;
import net.longhaul.config.BoatsConfig;
import net.longhaul.data.Settings;
import net.longhaul.pack.Exposure;
import net.longhaul.pack.PackLoad;
import net.longhaul.pack.PackSlots;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Util;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.vehicle.boat.AbstractChestBoat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

/**
 * Weight, water and waves for boats.
 *
 * <p>The rower's client moves the boat, as in vanilla. The server works out a {@link BoatState} and sends it to them,
 * and {@code AbstractBoatMixin} applies it on whichever side is moving the boat, so nothing has to be corrected.
 * What costs something (sinking, spray) happens on the server only, which also puts back a boat that ignores its state.
 */
public final class BoatSystem {
    /** On the rower. Nobody else needs it. */
    public static final AttachmentType<BoatState> STATE = AttachmentRegistry.create(LongHaul.id("boat_state"),
            b -> b.syncWith(BoatState.STREAM_CODEC, AttachmentSyncPredicate.targetOnly()));

    /** Water in a boat, from 0 to 1, as it was at a game time. It drains by itself while nobody rows. */
    record Bilge(float water, long time) {
        static final Codec<Bilge> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.FLOAT.fieldOf("water").forGetter(Bilge::water),
                Codec.LONG.fieldOf("time").forGetter(Bilge::time)
        ).apply(i, Bilge::new));
    }

    private static final AttachmentType<Bilge> BILGE = AttachmentRegistry.create(LongHaul.id("bilge"), b -> b.persistent(Bilge.CODEC));

    /** One player's turn at the oars of one boat. */
    private static final class Voyage {
        final int boatId;
        float roughness;
        int untilLook;
        int spray;
        /** When each player on board last heard about the spray. */
        final Map<UUID, Long> sprayWarned = new HashMap<>();
        /** 0 dry, 1 warned that it's filling, 2 warned that it's going down. */
        int warned;

        Vec3 markPos;
        long markTime;
        int markTicks;
        float allowed;
        int strikes;

        Voyage(AbstractBoat boat) {
            boatId = boat.getId();
            mark(boat);
        }

        void mark(AbstractBoat boat) {
            markPos = boat.position();
            markTime = Util.getMillis();
            markTicks = 0;
            allowed = 0;
        }
    }

    private static final int SECOND = 20;
    private static final long SPRAY_WARNING = 60 * SECOND;
    /** Blocks a second that flowing water can add to a boat. */
    private static final float CURRENT = 3;
    private static final float SLACK = 0.5F;
    /** Seconds in a row a boat has to be too fast: lag comes in bursts, cheating doesn't. */
    private static final int STRIKES = 3;
    private static final int RAYS = 16;
    private static final int RAY_STEP = 2;

    private static final Map<UUID, Voyage> VOYAGES = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> CORRECTIONS = new ConcurrentHashMap<>();

    private BoatSystem() {
    }

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(server -> server.getPlayerList().getPlayers().forEach(BoatSystem::tick));
        ServerPlayerEvents.LEAVE.register(player -> {
            VOYAGES.remove(player.getUUID());
            CORRECTIONS.remove(player.getUUID());
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            VOYAGES.clear();
            CORRECTIONS.clear();
        });
    }

    /** What its rower's load does to a boat, or null for a boat that behaves as in vanilla. Asked on both sides. */
    public static BoatState state(AbstractBoat boat) {
        return boat.getControllingPassenger() instanceof Player rower ? rower.getAttached(STATE) : null;
    }

    /** How rough the water is around a boat that somebody rows, from 0 to 1. Server only. */
    public static float roughness(AbstractBoat boat) {
        Voyage voyage = boat.getControllingPassenger() instanceof ServerPlayer rower ? VOYAGES.get(rower.getUUID()) : null;
        return voyage == null || voyage.boatId != boat.getId() ? 0 : voyage.roughness;
    }

    /** Water on board, from 0 to 1. Server only. */
    public static float water(AbstractBoat boat) {
        Bilge bilge = boat.getAttached(BILGE);
        return bilge == null ? 0 : bilge.water;
    }

    /** How often the server had to put this player's boat back. */
    public static int corrections(ServerPlayer player) {
        return CORRECTIONS.getOrDefault(player.getUUID(), 0);
    }

    public static void tick(ServerPlayer player) {
        if (!(player.getVehicle() instanceof AbstractBoat boat) || boat.getControllingPassenger() != player || !player.isAlive()) {
            leave(player);
            return;
        }
        BoatsConfig config = Settings.of(player).config().boats();
        Voyage voyage = VOYAGES.get(player.getUUID());
        if (voyage == null || voyage.boatId != boat.getId()) {
            voyage = new Voyage(boat);
            VOYAGES.put(player.getUUID(), voyage);
        }

        boolean afloat = isAfloat(boat);
        float ratio = load(player, boat);
        float water = fill(boat, afloat ? ratio : 0, config.hull());
        look(voyage, boat, afloat && ratio > 0, config.sea());
        publish(player, ratio == 0 ? null
                : BoatState.of(BoatLoad.speed(ratio, config.hull()), water, voyage.roughness, config.hull().iceFriction()));

        if (warnOfWater(voyage, boat, afloat, water, ratio)) {
            boat.ejectPassengers();
            leave(player);
            return;
        }
        spray(voyage, boat, config.sea());
        watchSpeed(voyage, player, boat, config.hull());
    }

    private static void leave(ServerPlayer player) {
        VOYAGES.remove(player.getUUID());
        publish(player, null);
    }

    private static void publish(ServerPlayer player, BoatState state) {
        BoatState old = player.getAttached(STATE);
        if (state == null ? old != null : !state.equals(old)) {
            player.setAttached(STATE, state);
        }
    }

    private static boolean isLoaded(Player player) {
        return !PackSlots.isExempt(player) && !PackLoad.of(player).isEmpty();
    }

    /**
     * Everything on board against what the frames are rated for. The contents of a chest boat and of a llama's chests count against the rower's
     * frame: otherwise the chest would be a free hold. 0 if the rower is exempt.
     */
    public static float load(ServerPlayer rower, AbstractBoat boat) {
        if (PackSlots.isExempt(rower)) {
            return 0;
        }
        float ratio = 0;
        for (Player player : players(boat)) {
            ratio += isLoaded(player) ? PackLoad.of(player).ratio() : 0;
        }
        for (AbstractHorse animal : animals(boat)) {
            ratio += AnimalSystem.cargo(animal) / PackLoad.of(rower).frame().rating();
        }
        if (boat instanceof AbstractChestBoat chest) {
            float hold = 0;
            for (ItemStack stack : chest.getItemStacks()) {
                hold += Settings.of(rower).weights().weigh(stack);
            }
            ratio += hold / PackLoad.of(rower).frame().rating();
        }
        return ratio;
    }

    private static List<ServerPlayer> players(AbstractBoat boat) {
        return boat.getPassengers().stream().filter(ServerPlayer.class::isInstance).map(ServerPlayer.class::cast).toList();
    }

    /** Only llamas are narrow enough. */
    private static List<AbstractHorse> animals(AbstractBoat boat) {
        return boat.getPassengers().stream().filter(AbstractHorse.class::isInstance).map(AbstractHorse.class::cast).toList();
    }

    static boolean isAfloat(AbstractBoat boat) {
        return boat.level().getFluidState(boat.blockPosition()).is(FluidTags.WATER);
    }

    private static float fill(AbstractBoat boat, float ratio, BoatsConfig.Hull hull) {
        long now = boat.level().getGameTime();
        Bilge bilge = boat.getAttached(BILGE);
        float before = bilge == null ? 0 : BoatLoad.drained(bilge.water, Math.max(0, now - bilge.time - 1), hull);
        float water = BoatLoad.water(before, ratio, hull);
        if (water > 0) {
            boat.setAttached(BILGE, new Bilge(water, now));
        } else if (bilge != null) {
            boat.removeAttached(BILGE);
        }
        return water;
    }

    /** Says how the boat is doing. True when it has gone down. */
    private static boolean warnOfWater(Voyage voyage, AbstractBoat boat, boolean afloat, float water, float ratio) {
        int before = voyage.warned;
        int warning = BoatLoad.warning(before, water, ratio);
        // On land it only drains, however much is in it.
        voyage.warned = afloat ? warning : Math.min(before, warning);
        if (voyage.warned > 0 && water >= 1) {
            tell(boat, "message.longhaul.boat_sunk");
            boat.level().playSound(null, boat, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, SoundSource.NEUTRAL, 0.8F, 0.7F);
            return true;
        }
        if (voyage.warned > before) {
            tell(boat, voyage.warned == 2 ? "message.longhaul.boat_sinking" : "message.longhaul.boat_filling");
            boat.level().playSound(null, boat, SoundEvents.GENERIC_SPLASH, SoundSource.NEUTRAL, 0.5F, 0.8F);
        }
        return false;
    }

    private static void tell(AbstractBoat boat, String key) {
        for (ServerPlayer player : players(boat)) {
            tell(player, Component.translatable(key));
        }
    }

    private static void tell(ServerPlayer player, Component message) {
        if (player.connection != null) {
            player.sendOverlayMessage(message);
        }
    }

    /**
     * Looks at the water around the boat, about once a second.
     *
     * @param rocks whether waves do anything to it: only to a boat that floats and has a load
     */
    private static void look(Voyage voyage, AbstractBoat boat, boolean rocks, BoatsConfig.Sea sea) {
        if (voyage.untilLook-- > 0) {
            return;
        }
        voyage.untilLook = SECOND - 1;
        if (!rocks) {
            voyage.roughness = 0;
            return;
        }
        ServerLevel level = (ServerLevel) boat.level();
        BlockPos pos = boat.blockPosition();
        voyage.roughness = Waves.roughness(shore(level, pos, sea.farShore()), level.getBiome(pos).is(BiomeTags.IS_RIVER),
                level.isRaining(), level.isThundering(), sea);
    }

    /** Blocks to the nearest thing that isn't water at this height, up to a limit. Never loads any land. */
    static float shore(ServerLevel level, BlockPos from, int limit) {
        float nearest = limit;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int ray = 0; ray < RAYS; ray++) {
            double angle = 2 * Math.PI * ray / RAYS;
            for (int out = RAY_STEP; out < nearest; out += RAY_STEP) {
                pos.set(from.getX() + (int) Math.round(Math.cos(angle) * out), from.getY(), from.getZ() + (int) Math.round(Math.sin(angle) * out));
                LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
                if (chunk == null) {
                    break;
                }
                if (!chunk.getFluidState(pos).is(FluidTags.WATER)) {
                    nearest = out;
                }
            }
        }
        return nearest;
    }

    private static void spray(Voyage voyage, AbstractBoat boat, BoatsConfig.Sea sea) {
        if (voyage.roughness <= sea.sprayRoughness() || ++voyage.spray < sea.spraySeconds() * SECOND) {
            return;
        }
        voyage.spray = 0;
        ServerLevel level = (ServerLevel) boat.level();
        level.sendParticles(ParticleTypes.SPLASH, boat.getX(), boat.getY() + 0.6, boat.getZ(), 40, 0.8, 0.3, 0.8, 0.1);
        level.playSound(null, boat, SoundEvents.PLAYER_SPLASH, SoundSource.NEUTRAL, 0.4F, 1.1F);
        long now = level.getGameTime();
        AbstractHorse soaked = null;
        for (AbstractHorse animal : animals(boat)) {
            if (AnimalSystem.wet(animal, sea.sprayWear())) {
                soaked = animal;
            }
        }
        for (ServerPlayer player : players(boat)) {
            boolean own = !PackSlots.isExempt(player) && Exposure.wet(player, sea.sprayWear());
            if ((own || soaked != null) && now - voyage.sprayWarned.getOrDefault(player.getUUID(), -SPRAY_WARNING) >= SPRAY_WARNING) {
                voyage.sprayWarned.put(player.getUUID(), now);
                tell(player, own ? Component.translatable("message.longhaul.spray")
                        : Component.translatable("message.longhaul.animal_spray", soaked.getDisplayName()));
            }
        }
    }

    /** Measures the boat over a second at a time, by whichever clock gives the rower more time. */
    private static void watchSpeed(Voyage voyage, ServerPlayer player, AbstractBoat boat, BoatsConfig.Hull hull) {
        BoatState state = player.getAttached(STATE);
        if (state == null || boat.isLeashed()) {
            voyage.mark(boat);
            voyage.strikes = 0;
            return;
        }
        float allowed = BoatLoad.TOP_SPEED * state.speed() * hull.speedTolerance() + SLACK + (inCurrent(boat) ? CURRENT : 0);
        voyage.allowed = Math.max(voyage.allowed, allowed);
        if (++voyage.markTicks < SECOND) {
            return;
        }
        double seconds = Math.max(1, (Util.getMillis() - voyage.markTime) / 1000.0);
        if (boat.position().subtract(voyage.markPos).horizontalDistance() / seconds <= voyage.allowed) {
            voyage.strikes = 0;
        } else if (++voyage.strikes >= STRIKES) {
            voyage.strikes = STRIKES - 1;
            CORRECTIONS.merge(player.getUUID(), 1, Integer::sum);
            boat.absSnapTo(voyage.markPos.x, voyage.markPos.y, voyage.markPos.z, boat.getYRot(), boat.getXRot());
            if (player.connection != null) {
                player.connection.send(ClientboundMoveVehiclePacket.fromEntity(boat));
            }
        }
        voyage.mark(boat);
    }

    private static boolean inCurrent(AbstractBoat boat) {
        for (BlockPos pos : BlockPos.betweenClosed(boat.getBoundingBox())) {
            if (boat.level().getFluidState(pos).getFlow(boat.level(), pos).horizontalDistanceSqr() > 0) {
                return true;
            }
        }
        return false;
    }
}
