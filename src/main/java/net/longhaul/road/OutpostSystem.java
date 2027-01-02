package net.longhaul.road;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.longhaul.LongHaul;
import net.longhaul.camp.Lands;
import net.longhaul.camp.Names;
import net.longhaul.data.Settings;
import net.longhaul.pack.PackSlots;
import net.longhaul.road.Outposts.Outpost;
import net.longhaul.road.Outposts.Shipment;
import net.longhaul.works.BuiltBlocks;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/**
 * What happens around outposts: passes events on, runs {@link RoadPlanning} and {@link CampKeeping}, finds villages, moves shipments
 * and tells players where they are and where to go.
 */
public final class OutpostSystem {
    /** On a keeper: the outpost they keep. */
    public static final AttachmentType<Integer> KEEPER = AttachmentRegistry.create(LongHaul.id("keeper"),
            b -> b.persistent(com.mojang.serialization.Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

    private static final int INTERVAL = 20;
    private static final int VILLAGE_RADIUS = 48;
    private static final int VILLAGE_PEOPLE = 3;

    /** The land each player was last seen in. */
    private static final Map<UUID, Integer> LAST_LAND = new HashMap<>();

    private OutpostSystem() {
    }

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(OutpostSystem::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            RoadPlanning.reset();
            CampKeeping.reset();
            LAST_LAND.clear();
        });
        ServerLifecycleEvents.SERVER_STARTED.register(server -> RoadPlanning.planStart(server, Outposts.get(server)));
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> {
            if (level instanceof ServerLevel serverLevel && !player.isCreative() && CampKeeping.isCampBed(serverLevel, pos, state)) {
                player.sendOverlayMessage(Component.translatable("message.longhaul.camp_bed"));
                return false;
            }
            return true;
        });
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> {
            if (level instanceof ServerLevel serverLevel && !player.isCreative() && CampKeeping.isCampWork(serverLevel, pos, state)) {
                if (player instanceof ServerPlayer serverPlayer && serverPlayer.connection != null) {
                    player.sendOverlayMessage(Component.translatable("message.longhaul.camp_work"));
                }
                return false;
            }
            return true;
        });
        ServerPlayerEvents.LEAVE.register(player -> LAST_LAND.remove(player.getUUID()));
        ServerPlayerEvents.JOIN.register(RoadPlanning::resumeRoute);

        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            Integer id = entity.getAttached(KEEPER);
            if (id == null) {
                return InteractionResult.PASS;
            }
            if (player instanceof ServerPlayer serverPlayer && hand == InteractionHand.MAIN_HAND && !player.isSpectator()) {
                Outpost here = Outposts.get(serverPlayer.level().getServer()).byId(id);
                entity.lookAt(EntityAnchorArgument.Anchor.EYES, player.getEyePosition());
                entity.setYHeadRot(entity.getYRot());
                Deliveries.talk(serverPlayer, here);
            }
            return InteractionResult.SUCCESS;
        });
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (player instanceof ServerPlayer serverPlayer && hand == InteractionHand.MAIN_HAND && !player.isSpectator()
                    && level.dimension() == Level.OVERWORLD && level.getBlockState(hit.getBlockPos()).is(Blocks.BELL)) {
                Outpost village = village(serverPlayer.level(), hit.getBlockPos());
                if (village != null) {
                    Deliveries.talk(serverPlayer, village);
                }
            }
            return InteractionResult.PASS; // The bell still rings.
        });

        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            Integer post = entity.getAttached(KEEPER);
            if (post != null) {
                // Somebody else took over while this one was away.
                Outpost outpost = Outposts.get(level.getServer()).byId(post);
                if (outpost == null || !entity.getUUID().equals(outpost.keeper)) {
                    entity.discard();
                }
            }
            if (entity instanceof ItemEntity item && Parcel.of(item.getItem()) != null) {
                item.setUnlimitedLifetime();
            }
        });
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
            if (entity instanceof ServerPlayer player && taken >= 1) {
                Parcel.wearAll(player, (int) Math.ceil(taken / 2));
            }
        });
    }

    private static void tick(MinecraftServer server) {
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        if (!players.isEmpty() && server.getTickCount() % INTERVAL != 0) {
            return;
        }
        ServerLevel level = server.overworld();
        Outposts outposts = Outposts.get(server);
        if (Settings.server().config().road()) {
            RoadPlanning.planAhead(level, outposts, players);
        }
        if (players.isEmpty()) {
            return;
        }
        for (ServerPlayer player : players) {
            if (player.level() == level) {
                CampKeeping.discover(level, outposts, player);
            }
        }
        for (Outpost outpost : List.copyOf(outposts.all())) {
            CampKeeping.tend(level, outposts, outpost);
        }
        for (ServerPlayer player : players) {
            deliverShipments(player, outposts);
            Parcel.tidy(player);
            showWay(player, outposts);
            announceLand(player, outposts);
        }
    }

    // Villages

    /** The village this bell belongs to, added to the map if it has people. Null for a bell on its own. */
    static Outpost village(ServerLevel level, BlockPos bell) {
        Outposts outposts = Outposts.get(level.getServer());
        List<Outpost> near = outposts.all().stream().filter(o -> o.pos.distManhattan(bell) < VILLAGE_RADIUS).toList();
        // Villages that moved to a new bell can be close to each other.
        Outpost village = near.stream().filter(Outpost::isVillage).min(Comparator.comparingInt(o -> o.pos.distManhattan(bell))).orElse(null);
        if (village != null) {
            if (!level.getBlockState(village.pos).is(Blocks.BELL)) {
                // Its bell is gone, and this is the new one. People have to be able to find them.
                village.pos = bell.immutable();
                outposts.changed();
            }
            return village;
        }
        if (!near.isEmpty()) {
            return null;
        }
        int people = level.getEntitiesOfClass(Villager.class, new AABB(bell).inflate(VILLAGE_RADIUS), v -> !v.hasAttached(KEEPER)).size();
        if (people < VILLAGE_PEOPLE) {
            return null;
        }
        return outposts.add("", Names.make(Lands.at(level, bell.getX(), bell.getZ()), "village", Names.seed(level.getSeed(), bell.getX(), bell.getZ())), bell, Route.NONE);
    }

    // Shipments and players

    /**
     * Puts what has arrived for a player in their lockers, and says so, or says once that there is no room for it. What is due while
     * they are away waits until they are back to hear of it.
     */
    public static void deliverShipments(ServerPlayer owner, Outposts outposts) {
        // Wait for an open locker to be closed: closing it writes its contents back.
        if (owner.containerMenu != owner.inventoryMenu) {
            return;
        }
        long now = owner.level().getGameTime();
        for (Shipment shipment : outposts.shipments.stream().filter(s -> s.owner().equals(owner.getUUID()) && now >= s.arrives()).toList()) {
            Component place = Component.translatable(outposts.byId(shipment.to()).name);
            Shipment left = outposts.unload(shipment);
            if (left == null) {
                Deliveries.tell(owner, Component.translatable("message.longhaul.shipment_in", place));
            } else if (!left.told()) {
                outposts.markTold(left);
                Deliveries.tell(owner, Component.translatable("message.longhaul.shipment_full", place, left.items().size()));
            }
        }
    }

    private static void showWay(ServerPlayer player, Outposts outposts) {
        Journey journey = Journey.of(player);
        List<Outpost> stations = outposts.stations();
        int at = journey.done().size();
        Journey.Waymark mark = null;
        if (Settings.server().config().road() && journey.story().isEmpty() && at < stations.size() && at + 1 < Settings.server().road().size()) {
            mark = new Journey.Waymark(stations.get(at).name, stations.get(at).pos);
        }
        Journey.Waymark old = player.getAttached(Journey.WAYMARK);
        if (!java.util.Objects.equals(old, mark)) {
            if (old == null && at == 0) {
                Deliveries.tell(player, Component.translatable("message.longhaul.welcome", Component.keybind("key.longhaul.journal")));
            }
            player.setAttached(Journey.WAYMARK, mark);
        }
        // A camp may have moved a few steps to flatter ground since the load was taken on, and a village may have a new bell.
        journey.story().flatMap(story -> moved(outposts, story)).ifPresent(story -> Journey.of(player).withStory(story).save(player));
        journey.order().flatMap(order -> moved(outposts, order)).ifPresent(order -> Journey.of(player).withOrder(order).save(player));
    }

    /** A delivery with the place its destination is at now, or empty if that hasn't changed. */
    private static Optional<Haul> moved(Outposts outposts, Haul haul) {
        Outpost to = outposts.byId(haul.to());
        return to == null || to.pos.equals(haul.toPos()) ? Optional.empty() : Optional.of(haul.withDestination(to.pos));
    }

    private static void announceLand(ServerPlayer player, Outposts outposts) {
        Outpost land = player.level().dimension() == Level.OVERWORLD ? outposts.at(player.blockPosition()) : null;
        int id = land == null ? -1 : land.id;
        Integer last = LAST_LAND.put(player.getUUID(), id);
        if (land == null || last != null && last == id || !Settings.server().config().territory().enabled() || PackSlots.isExempt(player)) {
            return;
        }
        BuiltBlocks.get(player.level().getServer()).prune(player);
        OutpostView.Land here = Deliveries.land(player, land);
        player.sendOverlayMessage(here.limit() < 0
                ? Component.translatable("message.longhaul.land_free", Component.translatable(land.name))
                : Component.translatable("message.longhaul.land", Component.translatable(land.name), here.used(), here.limit()));
    }
}
