package net.longhaul.map;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.nio.ByteBuffer;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.longhaul.LongHaul;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** What one player has seen of the Overworld: a picture in tiles, and the regions they have been in. */
public final class Atlas extends SavedData {
    /** Blocks to a pixel. */
    public static final int SCALE = 4;
    /** Pixels along the side of a tile. */
    public static final int TILE = 64;
    /** Blocks along the side of a tile. */
    public static final int SPAN = SCALE * TILE;

    private record SavedTile(long key, ByteBuffer colors) {
        static final Codec<SavedTile> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.LONG.fieldOf("key").forGetter(SavedTile::key),
                Codec.BYTE_BUFFER.fieldOf("colors").forGetter(SavedTile::colors)
        ).apply(i, SavedTile::new));
    }

    /** The middle of what has been seen of a region, which is where its name goes. */
    public record Seen(long region, long x, long z, int chunks) {
        static final Codec<Seen> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.LONG.fieldOf("region").forGetter(Seen::region),
                Codec.LONG.fieldOf("x").forGetter(Seen::x),
                Codec.LONG.fieldOf("z").forGetter(Seen::z),
                Codec.INT.fieldOf("chunks").forGetter(Seen::chunks)
        ).apply(i, Seen::new));

        public BlockPos middle() {
            return new BlockPos((int) (x / chunks), 0, (int) (z / chunks));
        }
    }

    private static final Codec<Atlas> CODEC = RecordCodecBuilder.create(i -> i.group(
            SavedTile.CODEC.listOf().optionalFieldOf("tiles", List.of())
                    .forGetter(a -> a.tiles.long2ObjectEntrySet().stream().map(e -> new SavedTile(e.getLongKey(), ByteBuffer.wrap(e.getValue()))).toList()),
            Seen.CODEC.listOf().optionalFieldOf("regions", List.of()).forGetter(a -> List.copyOf(a.regions.values())),
            Codec.LONG.listOf().optionalFieldOf("entered", List.of()).forGetter(a -> List.copyOf(a.entered))
    ).apply(i, Atlas::new));

    private final Long2ObjectOpenHashMap<byte[]> tiles = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<Seen> regions = new Long2ObjectOpenHashMap<>();
    /** Regions the player has set foot in, not just seen from outside. */
    private final Set<Long> entered;
    /** Counts changes to each tile since the world was loaded. */
    private final Long2IntOpenHashMap versions = new Long2IntOpenHashMap();

    private Atlas(List<SavedTile> tiles, List<Seen> regions, List<Long> entered) {
        for (SavedTile tile : tiles) {
            byte[] colors = new byte[TILE * TILE];
            tile.colors.duplicate().get(colors, 0, Math.min(colors.length, tile.colors.remaining()));
            this.tiles.put(tile.key, colors);
        }
        regions.forEach(r -> this.regions.put(r.region, r));
        this.entered = new HashSet<>(entered);
    }

    public static Atlas get(MinecraftServer server, UUID player) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedDataType<>(LongHaul.id("atlas/" + player),
                () -> new Atlas(List.of(), List.of(), List.of()), CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE));
    }

    /** Blocks of the Overworld to one of this level, going by where a portal would take you. */
    public static int scale(Level level) {
        return level.dimension() == Level.NETHER ? 8 : 1;
    }

    public static long key(int tileX, int tileZ) {
        return (long) tileX << 32 | tileZ & 0xFFFFFFFFL;
    }

    public static int tileX(long key) {
        return (int) (key >> 32);
    }

    public static int tileZ(long key) {
        return (int) key;
    }

    public byte color(int blockX, int blockZ) {
        byte[] tile = tiles.get(key(Math.floorDiv(blockX, SPAN), Math.floorDiv(blockZ, SPAN)));
        return tile == null ? 0 : tile[Math.floorMod(blockX, SPAN) / SCALE + Math.floorMod(blockZ, SPAN) / SCALE * TILE];
    }

    public boolean hasSeen(BlockPos pos) {
        return color(pos.getX(), pos.getZ()) != 0;
    }

    void paint(int blockX, int blockZ, byte color) {
        long key = key(Math.floorDiv(blockX, SPAN), Math.floorDiv(blockZ, SPAN));
        byte[] tile = tiles.computeIfAbsent(key, k -> new byte[TILE * TILE]);
        int at = Math.floorMod(blockX, SPAN) / SCALE + Math.floorMod(blockZ, SPAN) / SCALE * TILE;
        if (tile[at] != color) {
            tile[at] = color;
            versions.addTo(key, 1);
            setDirty();
        }
    }

    /** Counts a chunk toward the region it is in. */
    void seeRegion(long region, int x, int z) {
        Seen old = regions.get(region);
        regions.put(region, old == null ? new Seen(region, x, z, 1) : new Seen(region, old.x + x, old.z + z, old.chunks + 1));
        setDirty();
    }

    /** Returns whether this is the first time. */
    boolean enter(long region) {
        boolean first = entered.add(region);
        if (first) {
            setDirty();
        }
        return first;
    }

    public List<Seen> entered() {
        return regions.values().stream().filter(r -> entered.contains(r.region)).toList();
    }

    Iterable<Long> tileKeys() {
        return tiles.keySet();
    }

    byte[] tile(long key) {
        return tiles.get(key);
    }

    int version(long key) {
        return versions.get(key);
    }
}
