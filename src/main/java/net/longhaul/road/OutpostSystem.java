package net.longhaul.road;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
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
import net.longhaul.camp.CampBuilder;
import net.longhaul.camp.CampLayout;
import net.longhaul.camp.CampPiece;
import net.longhaul.camp.CampSites;
import net.longhaul.camp.CampWorks;
import net.longhaul.camp.Land;
import net.longhaul.camp.Lands;
import net.longhaul.camp.Names;
import net.longhaul.camp.RoadPlacement;
import net.longhaul.data.Settings;
import net.longhaul.pack.PackSlots;
import net.longhaul.raider.RaiderCamps;
import net.longhaul.raider.RaiderSites;
import net.longhaul.raider.RaiderSystem;
import net.longhaul.road.Outposts.Outpost;
import net.longhaul.road.Outposts.Shipment;
import net.longhaul.works.BedrollBlock;
import net.longhaul.works.ModBlocks;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.MutableComponent;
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
import net.minecraft.world.entity.npc.villager.VillagerType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Lays out the road, opens camps, looks after them and their keepers, and moves shipments. */
public final class OutpostSystem {
    /** On a keeper: the outpost they keep. */
    public static final AttachmentType<Integer> KEEPER = AttachmentRegistry.create(LongHaul.id("keeper"),
            b -> b.persistent(com.mojang.serialization.Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

    private static final int INTERVAL = 20;
    private static final double BUILD_RANGE = 112;
    private static final int SITE_RADIUS = 14;
    private static final int TRAILHEAD_DISTANCE = 56;
    /** A camp this close to spawn will do for the first one. */
    private static final int TRAILHEAD_REACH = 160;
    private static final int LEGS_AHEAD = 3;
    /** Two camps can't be this close, so it must be the same one. */
    private static final int SAME_CAMP = 24;
    private static final int DECK = 8;
    private static final int NEW_BED_TICKS = 6000;
    private static final int VILLAGE_RADIUS = 48;
    private static final int VILLAGE_PEOPLE = 3;

    /** The search under way, or the last one. Never cleared by the search itself: it can be over before this is even set. */
    private static CompletableFuture<?> planning;
    /** Some worlds have no place for the next stop, such as inside a small border. Searching without a pause would never stop. */
    private static final Retry PLANNING_AGAIN = new Retry();
    private static final Map<UUID, Integer> LAST_LAND = new HashMap<>();
    private static final Map<BlockPos, Long> LOST_BEDS = new HashMap<>();
    /** Camps with no room for a bed. Not tried again until the world is loaded again. */
    private static final Set<Integer> BEDLESS = new HashSet<>();
    private static final Map<BlockPos, Long> LOST_WORKS = new HashMap<>();

    private record NoRoom(int camp, CampWorks.Station station) {
    }

    /** Workstations that didn't fit. Not tried again until the world is loaded again. */
    private static final Set<NoRoom> CRAMPED = new HashSet<>();

    private OutpostSystem() {
    }

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(OutpostSystem::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            planning = null;
            PLANNING_AGAIN.reset();
            LAST_LAND.clear();
            LOST_BEDS.clear();
            BEDLESS.clear();
            LOST_WORKS.clear();
            CRAMPED.clear();
            RoadPlacement.clear();
        });
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            Outposts outposts = Outposts.get(server);
            outposts.stations().stream().filter(o -> !o.built).forEach(o -> RoadPlacement.plan(ChunkPos.containing(o.pos)));
            // The start of the road has to be known before the first player's land is generated. It takes under a second.
            for (int i = outposts.stations().size(); i < LEGS_AHEAD && Settings.server().config().road(); i++) {
                planAhead(server.overworld(), outposts, List.of());
                CompletableFuture<?> leg = planning;
                if (leg != null) {
                    server.managedBlock(leg::isDone);
                }
            }
        });
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> {
            if (level instanceof ServerLevel serverLevel && !player.isCreative() && isCampBed(serverLevel, pos, state)) {
                player.sendOverlayMessage(Component.translatable("message.longhaul.camp_bed"));
                return false;
            }
            return true;
        });
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> {
            if (level instanceof ServerLevel serverLevel && !player.isCreative() && isCampWork(serverLevel, pos, state)) {
                if (player instanceof ServerPlayer serverPlayer && serverPlayer.connection != null) {
                    player.sendOverlayMessage(Component.translatable("message.longhaul.camp_work"));
                }
                return false;
            }
            return true;
        });
        ServerPlayerEvents.LEAVE.register(player -> LAST_LAND.remove(player.getUUID()));
        ServerPlayerEvents.JOIN.register(OutpostSystem::resumeRoute);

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
            planAhead(level, outposts, players);
        }
        if (players.isEmpty()) {
            return;
        }
        for (ServerPlayer player : players) {
            if (player.level() == level) {
                discover(level, outposts, player);
            }
        }
        for (Outpost outpost : List.copyOf(outposts.all())) {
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

    /** Where the next stop goes, and whether a camp should be generated there for it. */
    private record Leg(Route route, boolean generate, RaiderSites.Site raiders) {
        Leg(Route route, boolean generate) {
            this(route, generate, null);
        }
    }

    /**
     * Keeps one more leg worked out than anyone online needs. The search runs in the background. The first few are worked
     * out before anybody joins, so that a new world is generated with its camps in it.
     */
    private static void planAhead(ServerLevel level, Outposts outposts, List<ServerPlayer> players) {
        List<Stop> road = Settings.server().road();
        List<Outpost> stations = outposts.stations();
        int furthest = players.stream().mapToInt(p -> Journey.of(p).done().size()).max().orElse(0);
        if (planning != null && !planning.isDone() || !PLANNING_AGAIN.isDue(level.getServer().getTickCount())
                || road.isEmpty() || stations.size() >= Math.min(road.size(), furthest + LEGS_AHEAD)) {
            return;
        }
        int index = stations.size();
        Stop stop = road.get(index);
        BlockPos spawn = level.getRespawnData().pos();
        List<BlockPos> visited = stations.stream().map(Outpost::pos).toList();
        List<BlockPos> known = outposts.all().stream().map(Outpost::pos).toList();
        List<BlockPos> crowded = Stream.concat(known.stream(), RaiderCamps.get(level.getServer()).all().stream().map(RaiderCamps.Camp::pos)).toList();
        float minimum = index < 2 ? 0 : minimumEffort(road.get(index - 1), stations.getLast().route, stop);

        long began = Util.getMillis();
        planning = CompletableFuture
                .supplyAsync(() -> index == 0 ? trailhead(level, spawn)
                        : withRaiders(level, nextLeg(level, visited, known, minimum, stop), index, crowded), Util.backgroundExecutor())
                .handleAsync((leg, error) -> {
                    // A stopped server runs this at once, on the thread of the search. What is planned now would end up in the next world.
                    if (level.getServer().isStopped()) {
                        return null;
                    }
                    if (error != null || leg == null) {
                        LongHaul.LOGGER.error("Could not find a place for {}", stop.id(), error);
                        PLANNING_AGAIN.failed(level.getServer().getTickCount());
                        return null;
                    }
                    if (outposts.stations().size() != index) {
                        return null;
                    }
                    PLANNING_AGAIN.reset();
                    Route route = leg.route;
                    if (leg.generate) {
                        RoadPlacement.plan(ChunkPos.containing(route.end()));
                    }
                    Outpost station = outposts.add(stop.id(), stop.key("name"), route.end(), route);
                    nameCamp(level, station);
                    if (leg.raiders != null) {
                        RaiderSystem.settle(level, leg.raiders, route, stations.getLast().id, station.id);
                    }
                    LongHaul.LOGGER.info("The road goes on to {} at {}: {} blocks, climbs {}, steepest {}%, effort {} (worked out in {} ms)",
                            stop.id(), station.place, route.distance(), route.climb(), route.steepest(), route.effort(), Util.getMillis() - began);
                    return null;
                }, level.getServer());
    }

    /** The same leg, with raiders beside it if there are to be any. */
    private static Leg withRaiders(ServerLevel level, Leg leg, int index, List<BlockPos> crowded) {
        if (leg == null) {
            return null;
        }
        List<BlockPos> others = Stream.concat(crowded.stream(), Stream.of(leg.route.end())).toList();
        return new Leg(leg.route, leg.generate, RaiderSystem.plan(level, ground(level), leg.route, index, others));
    }

    private static Leg nextLeg(ServerLevel level, List<BlockPos> visited, List<BlockPos> known, float minimum, Stop stop) {
        BlockPos from = visited.getLast();
        var border = level.getWorldBorder();
        var boats = Settings.server().config().boats();
        int reach = (int) (RoutePlanner.aim(minimum, stop.effort()) * 1.15F / boats.crossing().cheapest());
        List<BlockPos> camps = CampSites.around(level, from, reach).stream()
                .filter(c -> known.stream().noneMatch(k -> Math.hypot(k.getX() - c.getX(), k.getZ() - c.getZ()) < SAME_CAMP)).toList();
        Route route = RoutePlanner.choose(ground(level), (x, z) -> border.isWithinBounds(x, z), from, minimum, stop.effort(), stop.grade(), visited, camps,
                stop.crossing().orElse(null), boats);
        if (route == null) {
            return null;
        }
        if (stop.crossing().isPresent() && route.works().isEmpty()) {
            LongHaul.LOGGER.info("Found no {} worth crossing on the way to {}, so it goes wherever suits", stop.crossing().get().getSerializedName(), stop.id());
        }
        route.works().forEach(work -> LongHaul.LOGGER.info("There is a {} on the way to {}, from {} to {}: a tool saves {}",
                work.kind().getSerializedName(), stop.id(), work.from().toShortString(), work.to().toShortString(), work.saves()));
        return camps.contains(route.end()) ? new Leg(route, false) : settle(level, route);
    }

    /** Moves the end of a route to where a camp can be generated. If that's in water, it's left to be built on a deck. */
    private static Leg settle(ServerLevel level, Route route) {
        BlockPos site = CampSites.areGenerated(level) ? CampSites.roadSite(level, route.end()) : null;
        return site == null ? new Leg(route, false) : new Leg(route.endingAt(site), true);
    }

    /** Each delivery must be harder than the last, counting both the walk and the load. */
    static float minimumEffort(Stop last, Route lastRoute, Stop next) {
        return lastRoute.effort() * Cargo.loadFactor(last.cargo()) * 1.05F / Cargo.loadFactor(next.cargo());
    }

    /** The first camp: one the world has close to spawn, or a new one. */
    private static Leg trailhead(ServerLevel level, BlockPos spawn) {
        BlockPos camp = CampSites.around(level, spawn, TRAILHEAD_REACH).stream().min(Comparator.comparingDouble(spawn::distSqr)).orElse(null);
        if (camp != null) {
            int distance = (int) Math.hypot(camp.getX() - spawn.getX(), camp.getZ() - spawn.getZ());
            return new Leg(new Route(List.of(spawn, camp), distance, 0, 0, distance), false);
        }
        RoutePlanner.Ground ground = ground(level);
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
        return settle(level, new Route(List.of(spawn, best), TRAILHEAD_DISTANCE, 0, 0, TRAILHEAD_DISTANCE));
    }

    /** Works out the way for an order again if its carrier left before it was found. */
    private static void resumeRoute(ServerPlayer player) {
        Haul order = Journey.of(player).order().filter(o -> o.route().path().isEmpty()).orElse(null);
        if (order == null) {
            return;
        }
        Outposts outposts = Outposts.get(player.level().getServer());
        Outpost from = outposts.byId(order.from());
        Outpost to = outposts.byId(order.to());
        if (from != null && to != null) {
            routeOrder(player, from, to, order.run());
        }
    }

    static void routeOrder(ServerPlayer player, Outpost from, Outpost to, int run) {
        MinecraftServer server = player.level().getServer();
        ServerLevel level = server.overworld();
        RoutePlanner.Ground ground = ground(level);
        var border = level.getWorldBorder();
        BlockPos start = from.pos();
        BlockPos end = to.pos();
        var boats = Settings.server().config().boats();
        CompletableFuture
                .supplyAsync(() -> RoutePlanner.between(ground, (x, z) -> border.isWithinBounds(x, z), start, end, boats), Util.backgroundExecutor())
                .whenCompleteAsync((route, error) -> {
                    if (server.isStopped()) {
                        return;
                    }
                    if (error != null) {
                        LongHaul.LOGGER.error("Could not work out the way for an order from {} to {}", start.toShortString(), end.toShortString(), error);
                        return;
                    }
                    // Whoever died or came back in the meantime is a new player with the same id.
                    ServerPlayer online = server.getPlayerList().getPlayer(player.getUUID());
                    ServerPlayer carrier = online == null ? player : online;
                    Journey journey = Journey.of(carrier);
                    if (route != null && journey.order().filter(o -> o.run() == run).isPresent()) {
                        journey.withOrder(journey.order().get().withRoute(route)).save(carrier);
                    }
                }, server);
    }

    // Camps and keepers

    /** Looks after one outpost, if it's loaded. Public for tests. */
    public static void tend(ServerLevel level, Outposts outposts, Outpost outpost) {
        Stop stop = Settings.server().road().stream().filter(s -> s.id().equals(outpost.stop)).findFirst().orElse(null);
        if (outpost.isVillage() || outpost.isStation() && stop == null
                || !level.isPositionEntityTicking(outpost.pos) || !level.areEntitiesLoaded(ChunkPos.pack(outpost.pos))) {
            return;
        }
        if (!outpost.built) {
            boolean close = level.players().stream()
                    .anyMatch(p -> Math.hypot(p.getX() - outpost.pos.getX(), p.getZ() - outpost.pos.getZ()) < BUILD_RANGE);
            if (!close) {
                return;
            }
            open(level, outpost, stop);
            outpost.built = true;
            outposts.changed();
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
        keepBeds(level, outposts, outpost);
        boolean grew = grow(level, outposts, outpost);
        List<CampWorks.Station> news = keepWorks(level, outposts, outpost, level.getGameTime());
        if (grew) {
            tellOfGrowth(level, outpost, news);
        }
    }

    private static void nameCamp(ServerLevel level, Outpost camp) {
        if (camp.land.isEmpty()) {
            camp.land = Lands.at(level, camp.pos.getX(), camp.pos.getZ()).id();
        }
        if (camp.isStation() && camp.place.isEmpty()) {
            camp.place = Names.make(Lands.byId(camp.land), "camp", Names.seed(level.getSeed(), camp.pos.getX(), camp.pos.getZ()));
        }
    }

    private static List<CampLayout.Prop> layout(ServerLevel level, Outpost camp) {
        return CampLayout.of(Lands.byId(camp.land).look(), Names.seed(level.getSeed(), camp.pos.getX(), camp.pos.getZ()));
    }

    /** Moves into the camp that was generated here, or builds one if the land is older than the road. */
    private static void open(ServerLevel level, Outpost camp, Stop stop) {
        CampPiece piece = CampSites.at(level, ChunkPos.containing(camp.pos));
        if (piece != null) {
            camp.pos = piece.centre();
            camp.land = piece.land();
            nameCamp(level, camp);
        } else {
            nameCamp(level, camp);
            camp.pos = pitch(level, camp.pos);
            piece = level.getFluidState(camp.pos.below()).isEmpty() && !level.getBlockState(camp.pos.below()).is(Blocks.SPRUCE_PLANKS)
                    && CampSites.areGenerated(level) ? CampPiece.build(level, camp.pos, camp.land) : null;
        }
        if (piece != null) {
            camp.turn = CampLayout.turn(Names.seed(level.getSeed(), camp.pos.getX(), camp.pos.getZ())).ordinal();
            camp.beds.addAll(CampBuilder.beds(level, camp.pos, Rotation.values()[camp.turn], layout(level, camp)));
        } else {
            put(level, camp, layout(level, camp).stream().filter(p -> p.stage() == 0 && !CampWorks.isStation(p)).toList());
        }
        List<Identifier> decor = stop != null ? stop.decor() : List.of(workplace(camp, level));
        for (int i = 0; i < Math.min(CampLayout.DECOR.size(), decor.size()); i++) {
            BlockPos spot = CampLayout.DECOR.get(decor.size() == 1 ? 2 : i).rotate(Rotation.values()[camp.turn]);
            put(level, camp.pos, spot.getX(), spot.getZ(), BuiltInRegistries.BLOCK.getValue(decor.get(i)).defaultBlockState());
        }
    }

    /** Puts up as much of this as fits, turned whichever way most of it does. */
    private static void put(ServerLevel level, Outpost camp, List<CampLayout.Prop> props) {
        int most = -1;
        for (Rotation turn : Rotation.values()) {
            int fit = props.stream().filter(p -> CampBuilder.fits(level, camp.pos, turn, p))
                    .mapToInt(p -> p.kind().equals("fire") || p.kind().equals("shelter") ? 5 : 1).sum();
            if (fit > most) {
                most = fit;
                camp.turn = turn.ordinal();
            }
        }
        Rotation turn = Rotation.values()[camp.turn];
        for (CampLayout.Prop prop : props) {
            boolean placed = CampBuilder.place(level, camp.pos, turn, prop);
            if (!placed && prop.kind().equals("fire")) {
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    if (put(level, camp.pos, 2 * side.getStepX(), 2 * side.getStepZ(), Blocks.CAMPFIRE.defaultBlockState())) {
                        break;
                    }
                }
            }
        }
        camp.beds.addAll(CampBuilder.beds(level, camp.pos, turn, props));
    }

    /** Every camp has somewhere to sleep: camps from before there were bedrolls get one, and lost ones are replaced after a while. */
    private static void keepBeds(ServerLevel level, Outposts outposts, Outpost camp) {
        if (camp.beds.isEmpty() && !BEDLESS.contains(camp.id)) {
            nameCamp(level, camp);
            put(level, camp, layout(level, camp).stream().filter(p -> p.stage() == 0 && p.kind().equals("shelter")).toList());
            if (camp.beds.isEmpty()) {
                BlockPos bed = CampBuilder.layBed(level, camp.pos);
                if (bed == null) {
                    BEDLESS.add(camp.id);
                } else {
                    camp.beds.add(bed);
                }
            }
            outposts.setDirty();
        }
        for (BlockPos bed : camp.beds()) {
            if (level.getBlockState(bed).is(ModBlocks.BEDROLL)) {
                LOST_BEDS.remove(bed);
            } else if (level.getGameTime() - LOST_BEDS.computeIfAbsent(bed, b -> level.getGameTime()) > NEW_BED_TICKS) {
                LOST_BEDS.remove(bed);
                if (!CampBuilder.relayBed(level, bed)) {
                    // Something else stands there now.
                    camp.beds.remove(bed);
                    outposts.setDirty();
                }
            }
        }
    }

    /**
     * Every camp has the workstations for how far it has grown, whether it came with the land, was built by the road or is
     * from before there were any. Lost ones are replaced after a while. Returns the ones the camp didn't have before.
     */
    public static List<CampWorks.Station> keepWorks(ServerLevel level, Outposts outposts, Outpost camp, long now) {
        List<CampWorks.Station> news = new ArrayList<>();
        for (CampWorks.Station station : CampWorks.Station.values()) {
            NoRoom key = new NoRoom(camp.id, station);
            if (station.stage() > camp.stage || CRAMPED.contains(key)) {
                continue;
            }
            BlockPos old = camp.works.get(station.kind());
            if (old != null) {
                boolean stands = station.stands(level.getBlockState(old));
                boolean trampled = stands && station == CampWorks.Station.GARDEN && CampWorks.isTrampled(level, old);
                if (stands && !trampled) {
                    LOST_WORKS.remove(old);
                    continue;
                }
                if (now - LOST_WORKS.computeIfAbsent(old, b -> now) <= NEW_BED_TICKS) {
                    continue;
                }
                LOST_WORKS.remove(old);
                if (trampled) {
                    nameCamp(level, camp);
                    CampWorks.mendGarden(level, old, Rotation.values()[camp.turn], layout(level, camp));
                    continue;
                }
            }
            nameCamp(level, camp);
            List<CampLayout.Prop> layout = layout(level, camp);
            BlockPos at = CampWorks.set(level, camp.pos, Rotation.values()[camp.turn], layout, station, old);
            if (at == null) {
                CRAMPED.add(key);
                camp.works.remove(station.kind());
            } else {
                camp.works.put(station.kind(), at);
                if (old == null) {
                    news.add(station);
                }
            }
            outposts.setDirty();
        }
        return news;
    }

    /** A camp that things get delivered to does well. Returns whether it grew. */
    private static boolean grow(ServerLevel level, Outposts outposts, Outpost camp) {
        int stage = Math.min(Settings.server().config().camps().stage(camp.deliveries), Outposts.TOP_STAGE);
        if (stage <= camp.stage) {
            return false;
        }
        List<CampLayout.Prop> news = layout(level, camp).stream().filter(p -> p.stage() > camp.stage && p.stage() <= stage && !CampWorks.isStation(p)).toList();
        Rotation turn = Rotation.values()[camp.turn];
        news.forEach(prop -> CampBuilder.place(level, camp.pos, turn, prop));
        camp.beds.addAll(CampBuilder.beds(level, camp.pos, turn, news));
        camp.stage = stage;
        outposts.setDirty();
        return true;
    }

    private static void tellOfGrowth(ServerLevel level, Outpost camp, List<CampWorks.Station> news) {
        MutableComponent text = Component.translatable("message.longhaul.camp_grows", camp.isStation() ? camp.place : camp.name);
        if (!news.isEmpty()) {
            text.append(" ").append(Component.translatable("message.longhaul.camp_gains",
                    ComponentUtils.formatList(news.stream().map(CampWorks.Station::label).toList(), Component.literal(", "))));
        }
        for (ServerPlayer player : level.players()) {
            if (player.blockPosition().closerThan(camp.pos, BUILD_RANGE)) {
                Deliveries.tell(player, text);
            }
        }
    }

    /** Whether this bedroll came with a camp. Travellers share those. */
    private static boolean isCampBed(ServerLevel level, BlockPos pos, BlockState state) {
        if (!state.is(ModBlocks.BEDROLL) || level.dimension() != Level.OVERWORLD) {
            return false;
        }
        BlockPos foot = state.getValue(BedrollBlock.PART) == BedPart.FOOT ? pos : pos.relative(state.getValue(BedrollBlock.FACING).getOpposite());
        return Outposts.get(level.getServer()).all().stream().anyMatch(o -> o.beds.contains(foot));
    }

    /** Whether this is part of a camp's workstations. Those are for everybody too. */
    private static boolean isCampWork(ServerLevel level, BlockPos pos, BlockState state) {
        return level.dimension() == Level.OVERWORLD
                && Outposts.get(level.getServer()).all().stream().anyMatch(o -> !o.works.isEmpty() && CampWorks.isPart(o, pos, state));
    }

    /** Adds the camps that were generated around a player to the world's outposts. */
    private static void discover(ServerLevel level, Outposts outposts, ServerPlayer player) {
        for (CampPiece piece : CampSites.loaded(level, player.blockPosition(), (int) BUILD_RANGE)) {
            BlockPos at = piece.centre();
            if (outposts.all().stream().noneMatch(o -> !o.isVillage() && Math.hypot(o.pos.getX() - at.getX(), o.pos.getZ() - at.getZ()) < SAME_CAMP)) {
                Land land = Lands.byId(piece.land());
                long seed = Names.seed(level.getSeed(), at.getX(), at.getZ());
                outposts.addWayside(Names.make(land, "camp", seed), Names.make(land, "person", seed), at);
            }
        }
    }

    private static Identifier trade(Outpost camp, ServerLevel level) {
        List<Identifier> trades = Lands.byId(camp.land).look().trades();
        return trades.get((int) Math.floorMod(Names.seed(level.getSeed(), camp.pos.getZ(), camp.pos.getX()), (long) trades.size()));
    }

    private static Identifier workplace(Outpost camp, ServerLevel level) {
        return Identifier.withDefaultNamespace(switch (trade(camp, level).getPath()) {
            case "armorer" -> "blast_furnace";
            case "butcher" -> "smoker";
            case "cleric" -> "brewing_stand";
            case "farmer" -> "composter";
            case "fisherman" -> "barrel";
            case "fletcher" -> "fletching_table";
            case "leatherworker" -> "cauldron";
            case "librarian" -> "lectern";
            case "mason" -> "stonecutter";
            case "shepherd" -> "loom";
            case "toolsmith" -> "smithing_table";
            case "weaponsmith" -> "grindstone";
            default -> "cartography_table";
        });
    }

    private static CompoundTag wayfarer(ServerLevel level, Outpost camp) {
        CompoundTag data = new CompoundTag();
        data.putString("profession", trade(camp, level).toString());
        data.putString("type", VillagerType.byBiome(level.getBiome(camp.pos)).identifier().toString());
        data.putInt("level", 2);
        CompoundTag nbt = new CompoundTag();
        nbt.put("VillagerData", data);
        nbt.putString("id", "minecraft:villager");
        return nbt;
    }

    private static void hire(ServerLevel level, Outpost outpost, Stop stop) {
        // Hostile keepers are allowed on Peaceful: the spawn checks are skipped.
        CompoundTag nbt = stop == null ? wayfarer(level, outpost) : stop.keeper().nbt().copy();
        nbt.putBoolean("Invulnerable", true);
        if (stop != null) {
            nbt.putString("id", stop.keeper().entity().toString());
        }
        Entity entity = EntityType.loadEntityRecursive(nbt, level, new EntitySpawnRequest(EntitySpawnReason.EVENT, true), e -> {
            e.snapTo(Vec3.atBottomCenterOf(outpost.pos));
            return e;
        });
        if (entity == null) {
            LongHaul.LOGGER.error("Can't make a keeper from {}", nbt);
            return;
        }
        entity.setCustomName(Component.translatable(stop == null ? outpost.person : outpost.name));
        entity.setCustomNameVisible(true);
        entity.setAttached(KEEPER, outpost.id);
        if (entity instanceof Mob mob) {
            mob.setNoAi(true);
            mob.setPersistenceRequired();
        }
        outpost.keeper = entity.getUUID();
        level.addFreshEntity(entity);
    }

    /** Finds a flat, dry, open spot near the planned one. If it's all water, makes a deck. */
    private static BlockPos pitch(ServerLevel level, BlockPos planned) {
        BlockPos best = null;
        int bestScore = Integer.MAX_VALUE;
        for (int dx = -SITE_RADIUS; dx <= SITE_RADIUS; dx += 2) {
            for (int dz = -SITE_RADIUS; dz <= SITE_RADIUS; dz += 2) {
                int x = planned.getX() + dx;
                int z = planned.getZ() + dz;
                int y = CampBuilder.surface(level, x, z);
                int score = Math.abs(dx) + Math.abs(dz);
                for (int ox = -6; ox <= 6; ox += 3) {
                    for (int oz = -6; oz <= 6; oz += 3) {
                        score += 2 * Math.abs(CampBuilder.surface(level, x + ox, z + oz) - y);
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
            for (BlockPos deck : BlockPos.betweenClosed(best.offset(-DECK, -1, -DECK), best.offset(DECK, -1, DECK))) {
                fill(level, deck, Blocks.SPRUCE_PLANKS.defaultBlockState());
            }
        }
        return best;
    }

    private static boolean put(ServerLevel level, BlockPos centre, int dx, int dz, BlockState state) {
        int y = CampBuilder.surface(level, centre.getX() + dx, centre.getZ() + dz);
        return Math.abs(y - centre.getY()) <= 2 && fill(level, new BlockPos(centre.getX() + dx, y, centre.getZ() + dz), state);
    }

    private static boolean fill(ServerLevel level, BlockPos pos, BlockState state) {
        return level.getBlockState(pos).canBeReplaced() && level.setBlock(pos, state, Block.UPDATE_ALL);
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
        OutpostView.Land here = Deliveries.land(player, land);
        player.sendOverlayMessage(here.limit() < 0
                ? Component.translatable("message.longhaul.land_free", Component.translatable(land.name))
                : Component.translatable("message.longhaul.land", Component.translatable(land.name), here.used(), here.limit()));
    }
}
