package net.longhaul.road;

import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import net.longhaul.LongHaul;
import net.longhaul.camp.CampSites;
import net.longhaul.camp.RoadPlacement;
import net.longhaul.data.Settings;
import net.longhaul.raider.RaiderCamps;
import net.longhaul.raider.RaiderSites;
import net.longhaul.raider.RaiderSystem;
import net.longhaul.road.Outposts.Outpost;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Util;
import net.minecraft.world.level.ChunkPos;

/** Plans the road: where the next stop goes and the way there, and the ways for orders. Searches run in the background. */
final class RoadPlanning {
    private static final int TRAILHEAD_DISTANCE = 56;
    /** A camp this close to spawn will do for the first one. */
    private static final int TRAILHEAD_REACH = 160;
    private static final int LEGS_AHEAD = 3;

    /** The search under way, or the last one. Never cleared by the search itself: it can be over before this is even set. */
    private static CompletableFuture<?> search;
    /** Some worlds have no place for the next stop, such as inside a small border. Searching without a pause would never stop. */
    private static final Retry SEARCH_AGAIN = new Retry();

    private RoadPlanning() {
    }

    static void reset() {
        search = null;
        SEARCH_AGAIN.reset();
        RoadPlacement.clear();
    }

    /** The start of the road has to be known before the first player's land is generated. It takes under a second. */
    static void planStart(MinecraftServer server, Outposts outposts) {
        outposts.stations().stream().filter(o -> !o.built).forEach(o -> RoadPlacement.plan(ChunkPos.containing(o.pos)));
        for (int i = outposts.stations().size(); i < LEGS_AHEAD && Settings.server().config().road(); i++) {
            planAhead(server.overworld(), outposts, List.of());
            CompletableFuture<?> leg = search;
            if (leg != null) {
                server.managedBlock(leg::isDone);
            }
        }
    }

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
    static void planAhead(ServerLevel level, Outposts outposts, List<ServerPlayer> players) {
        List<Stop> road = Settings.server().road();
        List<Outpost> stations = outposts.stations();
        int furthest = players.stream().mapToInt(p -> Journey.of(p).done().size()).max().orElse(0);
        if (search != null && !search.isDone() || !SEARCH_AGAIN.isDue(level.getServer().getTickCount())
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
        search = CompletableFuture
                .supplyAsync(() -> index == 0 ? trailhead(level, spawn)
                        : withRaiders(level, nextLeg(level, visited, known, minimum, stop), index, crowded), Util.backgroundExecutor())
                .handleAsync((leg, error) -> {
                    // A stopped server runs this at once, on the thread of the search. What is planned now would end up in the next world.
                    if (level.getServer().isStopped()) {
                        return null;
                    }
                    if (error != null || leg == null) {
                        LongHaul.LOGGER.error("Could not find a place for {}", stop.id(), error);
                        SEARCH_AGAIN.failed(level.getServer().getTickCount());
                        return null;
                    }
                    if (outposts.stations().size() != index) {
                        return null;
                    }
                    SEARCH_AGAIN.reset();
                    Route route = leg.route;
                    if (leg.generate) {
                        RoadPlacement.plan(ChunkPos.containing(route.end()));
                    }
                    Outpost station = outposts.add(stop.id(), stop.key("name"), route.end(), route);
                    CampKeeping.name(level, station);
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
                .filter(c -> known.stream().noneMatch(k -> Route.flat(k, c) < CampKeeping.SAME_CAMP)).toList();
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
            int distance = (int) Route.flat(camp, spawn);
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
    static void resumeRoute(ServerPlayer player) {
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
}
