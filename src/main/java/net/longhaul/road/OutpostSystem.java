package net.longhaul.road;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.longhaul.LongHaul;
import net.longhaul.data.Settings;
import net.longhaul.pack.PackSlots;
import net.longhaul.road.Outposts.Outpost;
import net.longhaul.road.Outposts.Shipment;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Util;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntitySpawnRequest;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Lays out the road, puts up its camps, looks after the keepers and moves shipments. */
public final class OutpostSystem {
    /** On a keeper: the outpost they keep. */
    public static final AttachmentType<Integer> KEEPER = AttachmentRegistry.create(LongHaul.id("keeper"),
            b -> b.persistent(com.mojang.serialization.Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

    private static final int INTERVAL = 20;
    private static final double BUILD_RANGE = 112;
    private static final int SITE_RADIUS = 14;
    private static final int TRAILHEAD_DISTANCE = 40;
    private static final int VILLAGE_RADIUS = 48;
    private static final int VILLAGE_PEOPLE = 3;
    private static final int VILLAGE_NAMES = 10;

    /** The search under way, or the last one. Never cleared by the search itself: it can be over before this is even set. */
    private static CompletableFuture<?> planning;
    private static final Map<UUID, Integer> LAST_LAND = new HashMap<>();

    private OutpostSystem() {
    }

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(OutpostSystem::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            planning = null;
            LAST_LAND.clear();
        });
        ServerPlayerEvents.LEAVE.register(player -> LAST_LAND.remove(player.getUUID()));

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
        if (server.getTickCount() % INTERVAL != 0 || players.isEmpty()) {
            return;
        }
        ServerLevel level = server.overworld();
        Outposts outposts = Outposts.get(server);
        if (Settings.server().config().road()) {
            planAhead(level, outposts, players);
        }
        for (Outpost outpost : outposts.stations()) {
            tend(level, outposts, outpost);
        }
        deliverShipments(server, level, outposts);
        for (ServerPlayer player : players) {
            Parcel.tidy(player);
            showWay(player, outposts);
            announceLand(player, outposts);
        }
    }

    // The road

    static RoutePlanner.Ground ground(ServerLevel level) {
        var generator = level.getChunkSource().getGenerator();
        var random = level.getChunkSource().randomState();
        return (x, z) -> {
            var column = generator.getBaseColumn(x, z, level, random);
            return new RoutePlanner.Sample(column.topBlockY() + 1, column.topBlockY() > column.findTopSolidBlockY());
        };
    }

    /** Keeps one more leg worked out than anyone online needs. The search runs in the background. */
    private static void planAhead(ServerLevel level, Outposts outposts, List<ServerPlayer> players) {
        List<Stop> road = Settings.server().road();
        List<Outpost> stations = outposts.stations();
        int furthest = players.stream().mapToInt(p -> Journey.of(p).done().size()).max().orElse(0);
        if (planning != null && !planning.isDone() || road.isEmpty() || stations.size() >= Math.min(road.size(), furthest + 3)) {
            return;
        }
        RoutePlanner.Ground ground = ground(level);
        var border = level.getWorldBorder();
        int index = stations.size();
        Stop stop = road.get(index);
        BlockPos spawn = level.getRespawnData().pos();
        List<BlockPos> visited = stations.stream().map(Outpost::pos).toList();
        BlockPos from = index == 0 ? spawn : visited.getLast();
        float minimum = index < 2 ? 0 : minimumEffort(road.get(index - 1), stations.getLast().route, stop);

        long began = Util.getMillis();
        planning = CompletableFuture
                .supplyAsync(() -> index == 0 ? trailhead(ground, spawn)
                        : RoutePlanner.choose(ground, (x, z) -> border.isWithinBounds(x, z), from, minimum, stop.effort(), stop.grade(), visited), Util.backgroundExecutor())
                .handleAsync((route, error) -> {
                    if (error != null || route == null) {
                        LongHaul.LOGGER.error("Could not find a place for {}", stop.id(), error);
                        return null;
                    }
                    if (outposts.stations().size() != index) {
                        return null;
                    }
                    outposts.add(stop.id(), stop.key("name"), route.end(), route);
                    LongHaul.LOGGER.info("The road goes on to {}: {} blocks, climbs {}, steepest {}%, effort {} (worked out in {} ms)",
                            stop.id(), route.distance(), route.climb(), route.steepest(), route.effort(), Util.getMillis() - began);
                    return null;
                }, level.getServer());
    }

    /** Each delivery must be harder than the last, counting both the walk and the load. */
    static float minimumEffort(Stop last, Route lastRoute, Stop next) {
        return lastRoute.effort() * Cargo.loadFactor(last.cargo()) * 1.05F / Cargo.loadFactor(next.cargo());
    }

    private static Route trailhead(RoutePlanner.Ground ground, BlockPos spawn) {
        BlockPos best = null;
        int bestScore = Integer.MAX_VALUE;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos at = spawn.relative(direction, TRAILHEAD_DISTANCE);
            RoutePlanner.Sample sample = ground.at(at.getX(), at.getZ());
            int score = Math.abs(sample.height() - spawn.getY()) + (sample.water() ? 1000 : 0);
            if (score < bestScore) {
                bestScore = score;
                best = at.atY(sample.height());
            }
        }
        return new Route(List.of(spawn, best), TRAILHEAD_DISTANCE, 0, 0, TRAILHEAD_DISTANCE);
    }

    static void routeOrder(ServerPlayer player, Outpost from, Outpost to, int run) {
        ServerLevel level = player.level();
        RoutePlanner.Ground ground = ground(level);
        var border = level.getWorldBorder();
        BlockPos start = from.pos();
        BlockPos end = to.pos();
        CompletableFuture
                .supplyAsync(() -> RoutePlanner.between(ground, (x, z) -> border.isWithinBounds(x, z), start, end), Util.backgroundExecutor())
                .thenAcceptAsync(route -> {
                    Journey journey = Journey.of(player);
                    if (route != null && journey.order().filter(o -> o.run() == run).isPresent()) {
                        journey.withOrder(journey.order().get().withRoute(route)).save(player);
                    }
                }, level.getServer());
    }

    // Camps and keepers

    private static void tend(ServerLevel level, Outposts outposts, Outpost outpost) {
        Stop stop = Settings.server().road().stream().filter(s -> s.id().equals(outpost.stop)).findFirst().orElse(null);
        if (stop == null || !level.isPositionEntityTicking(outpost.pos) || !level.areEntitiesLoaded(ChunkPos.pack(outpost.pos))) {
            return;
        }
        if (!outpost.built) {
            boolean close = level.players().stream()
                    .anyMatch(p -> Math.hypot(p.getX() - outpost.pos.getX(), p.getZ() - outpost.pos.getZ()) < BUILD_RANGE);
            if (!close) {
                return;
            }
            outpost.pos = pitch(level, outpost.pos, stop);
            outpost.built = true;
            outposts.setDirty();
        }

        Entity keeper = outpost.keeper == null ? null : level.getEntity(outpost.keeper);
        if (keeper == null || !keeper.isAlive()) {
            hire(level, outpost, stop);
            outposts.setDirty();
        } else if (keeper.isPassenger() || keeper.position().distanceToSqr(Vec3.atBottomCenterOf(outpost.pos)) > 4) {
            // Boats and minecarts can carry anyone off.
            keeper.stopRiding();
            keeper.snapTo(Vec3.atBottomCenterOf(outpost.pos));
        }
    }

    private static void hire(ServerLevel level, Outpost outpost, Stop stop) {
        // Hostile keepers are allowed on Peaceful: the spawn checks are skipped.
        CompoundTag nbt = stop.keeper().nbt().copy();
        nbt.putBoolean("Invulnerable", true);
        nbt.putString("id", stop.keeper().entity().toString());
        Entity entity = EntityType.loadEntityRecursive(nbt, level, new EntitySpawnRequest(EntitySpawnReason.EVENT, true), e -> {
            e.snapTo(Vec3.atBottomCenterOf(outpost.pos));
            return e;
        });
        if (entity == null) {
            LongHaul.LOGGER.error("Can't make a keeper from {}", stop.keeper().entity());
            return;
        }
        entity.setCustomName(Component.translatable(outpost.name));
        entity.setCustomNameVisible(true);
        entity.setAttached(KEEPER, outpost.id);
        if (entity instanceof Mob mob) {
            mob.setNoAi(true);
            mob.setPersistenceRequired();
        }
        outpost.keeper = entity.getUUID();
        level.addFreshEntity(entity);
    }

    private static int surface(ServerLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    }

    /** Finds a flat, dry, open spot near the planned one and sets up camp. Only ever fills empty space. */
    static BlockPos pitch(ServerLevel level, BlockPos planned, Stop stop) {
        BlockPos best = null;
        int bestScore = Integer.MAX_VALUE;
        for (int dx = -SITE_RADIUS; dx <= SITE_RADIUS; dx += 2) {
            for (int dz = -SITE_RADIUS; dz <= SITE_RADIUS; dz += 2) {
                int x = planned.getX() + dx;
                int z = planned.getZ() + dz;
                int y = surface(level, x, z);
                int score = Math.abs(dx) + Math.abs(dz);
                for (int ox = -3; ox <= 3; ox += 3) {
                    for (int oz = -3; oz <= 3; oz += 3) {
                        score += 6 * Math.abs(surface(level, x + ox, z + oz) - y);
                    }
                }
                for (int up = 0; up < 3; up++) {
                    // Not inside a tree.
                    score += level.getBlockState(new BlockPos(x, y + up, z)).canBeReplaced() ? 0 : 60;
                }
                BlockState below = level.getBlockState(new BlockPos(x, y - 1, z));
                if (!below.getFluidState().isEmpty()) {
                    score += 500;
                } else if (!below.isFaceSturdy(level, new BlockPos(x, y - 1, z), Direction.UP)) {
                    score += 100;
                }
                if (score < bestScore) {
                    bestScore = score;
                    best = new BlockPos(x, y, z);
                }
            }
        }

        if (!level.getFluidState(best.below()).isEmpty()) {
            for (BlockPos deck : BlockPos.betweenClosed(best.offset(-3, -1, -3), best.offset(3, -1, 3))) {
                fill(level, deck, Blocks.SPRUCE_PLANKS.defaultBlockState());
            }
        }
        put(level, best, 2, 0, Blocks.CAMPFIRE.defaultBlockState());
        int[][] spots = {{-2, -1}, {-2, 1}, {0, -2}};
        for (int i = 0; i < Math.min(spots.length, stop.decor().size()); i++) {
            Identifier id = stop.decor().get(i);
            put(level, best, spots[i][0], spots[i][1], BuiltInRegistries.BLOCK.getValue(id).defaultBlockState());
        }
        // A light on a pole, to walk toward.
        BlockPos foot = column(level, best, 2, -3);
        if (foot != null) {
            for (int i = 0; i < 5; i++) {
                fill(level, foot.above(i), Blocks.SPRUCE_FENCE.defaultBlockState());
            }
            fill(level, foot.above(5), Blocks.LANTERN.defaultBlockState());
        }
        return best;
    }

    private static BlockPos column(ServerLevel level, BlockPos centre, int dx, int dz) {
        int y = surface(level, centre.getX() + dx, centre.getZ() + dz);
        return Math.abs(y - centre.getY()) > 2 ? null : new BlockPos(centre.getX() + dx, y, centre.getZ() + dz);
    }

    private static void put(ServerLevel level, BlockPos centre, int dx, int dz, BlockState state) {
        BlockPos pos = column(level, centre, dx, dz);
        if (pos != null) {
            fill(level, pos, state);
        }
    }

    private static void fill(ServerLevel level, BlockPos pos, BlockState state) {
        if (level.getBlockState(pos).canBeReplaced()) {
            level.setBlock(pos, state, Block.UPDATE_ALL);
        }
    }

    // Villages

    /** The village this bell belongs to, added to the map if it has people. Null for a bell on its own. */
    static Outpost village(ServerLevel level, BlockPos bell) {
        Outposts outposts = Outposts.get(level.getServer());
        for (Outpost o : outposts.all()) {
            if (o.pos.distManhattan(bell) < VILLAGE_RADIUS) {
                return o.isVillage() ? o : null;
            }
        }
        int people = level.getEntitiesOfClass(Villager.class, new AABB(bell).inflate(VILLAGE_RADIUS), v -> !v.hasAttached(KEEPER)).size();
        if (people < VILLAGE_PEOPLE) {
            return null;
        }
        return outposts.add("", "village.longhaul." + Math.floorMod(bell.hashCode(), VILLAGE_NAMES), bell, Route.NONE);
    }

    // Shipments and players

    public static void deliverShipments(MinecraftServer server, ServerLevel level, Outposts outposts) {
        for (Shipment shipment : new ArrayList<>(outposts.shipments)) {
            ServerPlayer owner = server.getPlayerList().getPlayer(shipment.owner());
            // Wait for an open locker to be closed: closing it writes its contents back.
            boolean busy = owner != null && owner.containerMenu != owner.inventoryMenu;
            if (!busy && level.getGameTime() >= shipment.arrives() && outposts.unload(shipment)) {
                if (owner != null) {
                    Deliveries.tell(owner, Component.translatable("message.longhaul.shipment_in",
                            Component.translatable(outposts.byId(shipment.to()).name)));
                }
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
        // The camp may have moved a few steps to flatter ground since the load was taken on.
        journey.story().ifPresent(story -> {
            Outpost to = outposts.byId(story.to());
            if (to != null && !to.pos.equals(story.toPos())) {
                journey.withStory(new Haul(story.run(), story.from(), story.to(), story.toName(), to.pos, story.cargo(), story.reason(), story.pay(), story.deadline(), story.route())).save(player);
            }
        });
    }

    private static void announceLand(ServerPlayer player, Outposts outposts) {
        Outpost land = player.level().dimension() == Level.OVERWORLD ? outposts.at(player.blockPosition()) : null;
        int id = land == null ? -1 : land.id;
        Integer last = LAST_LAND.put(player.getUUID(), id);
        if (land == null || last != null && last == id || !Settings.server().config().territory().enabled() || PackSlots.isExempt(player)) {
            return;
        }
        OutpostView.Land here = Deliveries.land(player, land);
        player.sendOverlayMessage(here.limit() < 0
                ? Component.translatable("message.longhaul.land_free", Component.translatable(land.name))
                : Component.translatable("message.longhaul.land", Component.translatable(land.name), here.used(), here.limit()));
    }
}
