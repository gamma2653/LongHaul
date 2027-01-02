package net.longhaul.map;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.longhaul.camp.Regions;
import net.longhaul.config.LongHaulConfig;
import net.longhaul.data.Settings;
import net.longhaul.raider.RaiderCamps;
import net.longhaul.raider.RaiderSites;
import net.longhaul.road.Journey;
import net.longhaul.road.Outposts;
import net.longhaul.road.Outposts.Outpost;
import net.longhaul.works.BuiltBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

/** Draws each player's {@link Atlas} as they walk, tells them where they are, and sends the map when they look at it. */
public final class MapSystem {
    private static final int INTERVAL = 4;
    private static final int CHUNKS_AT_ONCE = 4;
    /** Seen again whenever you walk past, so that new buildings show up. */
    private static final int FRESH = 1;
    private static final int TILES_AT_ONCE = 48;
    private static final int MOST_WORKS = 20_000;
    /** Ticks between two answers to the same player. An open map asks half as often. */
    private static final int PAUSE = 10;

    /** What only matters while a player is online. */
    private static final class Session {
        long chunk = Long.MIN_VALUE;
        long region = Long.MIN_VALUE;
        /** The server tick of the last answer. */
        int answered = -PAUSE;
        final Deque<ChunkPos> toDraw = new ArrayDeque<>();
        /** Tile versions the client has, plus one. */
        final Long2IntOpenHashMap sent = new Long2IntOpenHashMap();
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    private MapSystem() {
    }

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % INTERVAL == 0) {
                server.getPlayerList().getPlayers().forEach(MapSystem::explore);
            }
        });
        ServerPlayerEvents.LEAVE.register(player -> SESSIONS.remove(player.getUUID()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            SESSIONS.clear();
            Regions.clear();
        });
    }

    private static Session session(ServerPlayer player) {
        return SESSIONS.computeIfAbsent(player.getUUID(), id -> new Session());
    }

    private static void explore(ServerPlayer player) {
        int radius = Settings.server().config().mapRadius();
        ServerLevel level = player.level();
        if (level.dimension() != Level.OVERWORLD || radius == 0 || player.isSpectator()) {
            return;
        }
        Atlas atlas = Atlas.get(level.getServer(), player.getUUID());
        Session session = session(player);
        ChunkPos here = player.chunkPosition();
        if (session.chunk != here.pack()) {
            session.chunk = here.pack();
            enter(player, atlas, session);
            session.toDraw.clear();
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    ChunkPos chunk = new ChunkPos(here.x() + dx, here.z() + dz);
                    boolean fresh = Math.abs(dx) <= FRESH && Math.abs(dz) <= FRESH;
                    if (Math.hypot(dx, dz) <= radius + 0.5 && (fresh || !atlas.hasSeen(chunk.getWorldPosition()))) {
                        session.toDraw.add(chunk);
                    }
                }
            }
        }
        // Land that hasn't loaded yet goes to the back of the queue.
        for (int i = Math.min(CHUNKS_AT_ONCE, session.toDraw.size()); i > 0; i--) {
            ChunkPos pos = session.toDraw.poll();
            LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
            if (chunk == null) {
                session.toDraw.add(pos);
            } else {
                draw(level, atlas, chunk);
            }
        }
    }

    private static void enter(ServerPlayer player, Atlas atlas, Session session) {
        ServerLevel level = player.level();
        Regions.Region region = Regions.at(level.getSeed(), player.getBlockX(), player.getBlockZ());
        if (session.region == region.key()) {
            return;
        }
        boolean joined = session.region == Long.MIN_VALUE;
        session.region = region.key();
        boolean first = atlas.enter(region.key());
        if (player.connection == null) {
            return;
        }
        Component name = Component.literal(Regions.name(level, region));
        if (first) {
            player.connection.send(new ClientboundSetTitlesAnimationPacket(10, 50, 20));
            player.connection.send(new ClientboundSetSubtitleTextPacket(name));
            player.connection.send(new ClientboundSetTitleTextPacket(Component.empty()));
        } else if (!joined) {
            player.sendOverlayMessage(name);
        }
    }

    // Drawing

    private static void draw(ServerLevel level, Atlas atlas, LevelChunk chunk) {
        int x0 = chunk.getPos().getMinBlockX();
        int z0 = chunk.getPos().getMinBlockZ();
        if (!atlas.hasSeen(new BlockPos(x0, 0, z0))) {
            atlas.seeRegion(Regions.at(level.getSeed(), x0 + 8, z0 + 8).key(), x0 + 8, z0 + 8);
        }
        LevelChunk north = level.getChunkSource().getChunkNow(chunk.getPos().x(), chunk.getPos().z() - 1);
        for (int x = 1; x < 16; x += Atlas.SCALE) {
            int before = north == null ? Integer.MIN_VALUE : north.getHeight(Heightmap.Types.WORLD_SURFACE, x0 + x, z0 - 3);
            for (int z = 1; z < 16; z += Atlas.SCALE) {
                int height = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x0 + x, z0 + z);
                atlas.paint(x0 + x, z0 + z, color(level, chunk, x0 + x, z0 + z, height, before == Integer.MIN_VALUE ? height : before));
                before = height;
            }
        }
    }

    /** The colour a vanilla map would use, or as close as looking at one block in sixteen gets. */
    private static byte color(ServerLevel level, LevelChunk chunk, int x, int z, int height, int north) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, height, z);
        BlockState state = chunk.getBlockState(pos);
        while (state.getMapColor(level, pos) == MapColor.NONE && pos.getY() > level.getMinY()) {
            pos.move(0, -1, 0);
            state = chunk.getBlockState(pos);
        }
        MapColor color = state.getFluidState().isEmpty() ? state.getMapColor(level, pos)
                : state.getFluidState().createLegacyBlock().getMapColor(level, pos);
        MapColor.Brightness brightness;
        if (color == MapColor.WATER) {
            int depth = height - chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
            brightness = depth < 5 ? MapColor.Brightness.HIGH : depth > 12 ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL;
        } else {
            brightness = height > north ? MapColor.Brightness.HIGH : height < north ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL;
        }
        // 0 means not seen, so bare sky gets something else.
        return color == MapColor.NONE ? MapColor.COLOR_BLACK.getPackedId(MapColor.Brightness.NORMAL) : color.getPackedId(brightness);
    }

    // Sending

    /** Asked for by the client. It keeps what it has, so a request that comes too soon can wait for the next one. */
    public static void request(ServerPlayer player, boolean all) {
        MinecraftServer server = player.level().getServer();
        Session session = session(player);
        if (server.getTickCount() - session.answered < PAUSE) {
            return;
        }
        session.answered = server.getTickCount();
        if (all) {
            BuiltBlocks.get(server).prune(player);
        }
        send(player, all);
    }

    private static void send(ServerPlayer player, boolean all) {
        MinecraftServer server = player.level().getServer();
        Atlas atlas = Atlas.get(server, player.getUUID());
        Session session = session(player);
        if (all) {
            session.sent.clear();
        }
        ServerPlayNetworking.send(player, view(player));

        List<Long> changed = new ArrayList<>();
        for (long key : atlas.tileKeys()) {
            if (session.sent.get(key) != atlas.version(key) + 1) {
                changed.add(key);
            }
        }
        // The land in the middle of the screen first.
        double x = player.getX() * Atlas.scale(player.level());
        double z = player.getZ() * Atlas.scale(player.level());
        changed.sort(Comparator.comparingDouble(key -> Math.hypot((Atlas.tileX(key) + 0.5) * Atlas.SPAN - x, (Atlas.tileZ(key) + 0.5) * Atlas.SPAN - z)));
        for (long key : changed.subList(0, Math.min(TILES_AT_ONCE, changed.size()))) {
            session.sent.put(key, atlas.version(key) + 1);
            ServerPlayNetworking.send(player, new MapTilePayload(key, atlas.tile(key).clone()));
        }
    }

    /** What this player knows about: places they have seen, have dealt with, or are on their way to. */
    public static MapView view(ServerPlayer player) {
        ServerLevel level = player.level().getServer().overworld();
        Outposts outposts = Outposts.get(level.getServer());
        Atlas atlas = Atlas.get(level.getServer(), player.getUUID());
        Journey journey = Journey.of(player);
        LongHaulConfig.Territory land = Settings.server().config().territory();

        List<MapView.Place> places = new ArrayList<>();
        for (Outpost o : outposts.all()) {
            boolean bound = journey.story().filter(h -> h.to() == o.id).isPresent() || journey.order().filter(h -> h.to() == o.id).isPresent();
            if (journey.isLinked(o.id) || bound || o.isBuilt() && atlas.hasSeen(o.pos())) {
                MapView.Kind kind = o.isStation() ? MapView.Kind.STATION : o.isVillage() ? MapView.Kind.VILLAGE : MapView.Kind.CAMP;
                boolean named = o.isStation() && !o.place().isEmpty();
                places.add(new MapView.Place(named ? o.place() : o.name, o.isStation() ? o.name : o.person, kind, o.pos(),
                        journey.standingAt(o.id), journey.isLinked(o.id) ? land.tier(journey.standingAt(o.id)) : -1, 0));
            }
        }
        List<List<BlockPos>> detours = new ArrayList<>();
        RaiderCamps.get(level.getServer()).all().forEach(camp -> raiders(player, camp, journey, atlas, places, detours));
        List<Outpost> stations = outposts.stations();
        List<List<BlockPos>> routes = new ArrayList<>();
        for (int i = 1; i <= Math.min(journey.done().size(), stations.size() - 1); i++) {
            routes.add(stations.get(i).route.path());
        }
        List<MapView.Region> regions = atlas.entered().stream()
                .map(r -> new MapView.Region(Regions.name(level, Regions.byKey(level.getSeed(), r.region())), r.middle(), r.chunks())).toList();
        BuiltBlocks built = BuiltBlocks.get(level.getServer());
        return new MapView(regions, places, routes, built.worksOf(player, Atlas.SCALE, MOST_WORKS),
                built.cairns().filter(atlas::hasSeen).toList(), land.enabled() ? land.radius() : -1, detours);
    }

    /** Raiders the player has seen, has been warned of, or was robbed by. */
    private static void raiders(ServerPlayer player, RaiderCamps.Camp camp, Journey journey, Atlas atlas, List<MapView.Place> places, List<List<BlockPos>> detours) {
        boolean ahead = journey.story().filter(h -> h.to() == camp.to).isPresent();
        boolean near = journey.order().filter(h -> RaiderSites.distance(h.route().path(), camp.pos()) <= RaiderSites.BERTH).isPresent();
        int parcels = Stream.of(journey.story(), journey.order()).flatMap(Optional::stream).mapToInt(h -> camp.parcels(player.getUUID(), h.run())).sum();
        boolean manned = camp.isManned(player.level().getServer());
        if (parcels == 0 && !(manned && (ahead || near)) && !(camp.isOpened() && atlas.hasSeen(camp.pos()))) {
            return;
        }
        long left = camp.passLeft(player.getUUID(), player.level().getGameTime());
        boolean paid = manned && left > 0; // With emeralds, or with what they took.
        String state = !manned ? "screen.longhaul.raiders_gone" : paid ? "screen.longhaul.raiders_paid" : "screen.longhaul.raiders_wait";
        int minutes = paid ? (int) Math.max(1, Math.round(left / 1200.0)) : 0;
        places.add(new MapView.Place("screen.longhaul.raiders", state, MapView.Kind.RAIDERS, camp.pos(), parcels, -1, minutes));
        if (ahead && manned && !paid && !camp.detour.isEmpty()) {
            detours.add(camp.detour);
        }
    }
}
