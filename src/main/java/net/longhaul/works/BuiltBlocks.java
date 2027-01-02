package net.longhaul.works;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.LongStream;
import java.util.stream.Stream;
import net.longhaul.LongHaul;
import net.longhaul.road.Outposts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * Who built what in the Overworld: blocks placed by hand on outpost land, and everything made with Long Haul's tools
 * anywhere. Used for building allowances and for thanking people.
 */
public final class BuiltBlocks extends SavedData {
    public static final class Builder {
        static final Codec<Builder> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(b -> b.id),
                Codec.STRING.fieldOf("name").forGetter(b -> b.name),
                Codec.LONG_STREAM.fieldOf("placed").forGetter(b -> LongStream.of(b.placed.toLongArray())),
                Codec.LONG_STREAM.fieldOf("works").forGetter(b -> LongStream.of(b.works.toLongArray())),
                Codec.INT.optionalFieldOf("thanks", 0).forGetter(b -> b.thanks),
                Codec.INT.listOf().optionalFieldOf("unseen", List.of()).forGetter(b -> b.unseen),
                Codec.LONG_STREAM.optionalFieldOf("cairns", LongStream.empty()).forGetter(b -> LongStream.of(b.cairns.toLongArray()))
        ).apply(i, Builder::new));

        public final UUID id;
        String name;
        /** By hand on outpost land. These count toward the allowance there. */
        final LongOpenHashSet placed;
        /** With Long Haul's tools. These don't. */
        final LongOpenHashSet works;
        /** The works that are cairns. */
        final LongOpenHashSet cairns;
        int thanks;
        /** Outposts where thanks were given that the builder hasn't heard about, -1 for open country. */
        final List<Integer> unseen;

        Builder(UUID id, String name, LongStream placed, LongStream works, int thanks, List<Integer> unseen, LongStream cairns) {
            this.id = id;
            this.name = name;
            this.placed = new LongOpenHashSet(placed.toArray());
            this.works = new LongOpenHashSet(works.toArray());
            this.thanks = thanks;
            this.unseen = new ArrayList<>(unseen);
            this.cairns = new LongOpenHashSet(cairns.toArray());
        }

        public String name() {
            return name;
        }
    }

    private static final Codec<BuiltBlocks> CODEC = RecordCodecBuilder.create(i -> i.group(
            Builder.CODEC.listOf().optionalFieldOf("builders", List.of()).forGetter(b -> List.copyOf(b.builders.values())),
            Ziplines.Line.CODEC.listOf().optionalFieldOf("ziplines", List.of()).forGetter(b -> b.ziplines)
    ).apply(i, BuiltBlocks::new));
    private static final SavedDataType<BuiltBlocks> TYPE = new SavedDataType<>(LongHaul.id("built_blocks"),
            () -> new BuiltBlocks(List.of(), List.of()), CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    private final Map<UUID, Builder> builders = new HashMap<>();
    private final Long2ObjectOpenHashMap<Builder> byPos = new Long2ObjectOpenHashMap<>();
    final List<Ziplines.Line> ziplines;

    private BuiltBlocks(List<Builder> saved, List<Ziplines.Line> ziplines) {
        this.ziplines = new ArrayList<>(ziplines);
        for (Builder b : saved) {
            builders.put(b.id, b);
            b.placed.forEach(pos -> byPos.put(pos, b));
            b.works.forEach(pos -> byPos.put(pos, b));
        }
    }

    public static BuiltBlocks get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    Builder builder(ServerPlayer player) {
        Builder b = builders.computeIfAbsent(player.getUUID(), id -> new Builder(id, "", LongStream.empty(), LongStream.empty(), 0, List.of(), LongStream.empty()));
        b.name = player.getGameProfile().name();
        return b;
    }

    Builder byId(UUID id) {
        return builders.get(id);
    }

    public Builder at(BlockPos pos) {
        return byPos.get(pos.asLong());
    }

    /** Who built what stands here now. Forgets them if it is gone. */
    Builder standing(ServerLevel level, BlockPos pos) {
        Builder builder = at(pos);
        if (builder != null && isGone(level.getBlockState(pos))) {
            remove(pos);
            return null;
        }
        return builder;
    }

    /** Nothing is left but air, or what ran or burns in its place. */
    private static boolean isGone(BlockState state) {
        return state.isAir() || state.is(Blocks.FIRE) || state.getFluidState().createLegacyBlock().is(state.getBlock());
    }

    public void add(ServerPlayer player, BlockPos pos, boolean work) {
        add(builder(player), pos, work);
    }

    void add(Builder builder, BlockPos pos, boolean work) {
        remove(pos);
        (work ? builder.works : builder.placed).add(pos.asLong());
        byPos.put(pos.asLong(), builder);
        setDirty();
    }

    public void remove(BlockPos pos) {
        Builder old = byPos.remove(pos.asLong());
        if (old != null) {
            old.placed.remove(pos.asLong());
            old.works.remove(pos.asLong());
            old.cairns.remove(pos.asLong());
            setDirty();
        }
    }

    void addCairn(ServerPlayer player, BlockPos pos) {
        add(player, pos, true);
        builder(player).cairns.add(pos.asLong());
    }

    public Stream<BlockPos> cairns() {
        return builders.values().stream().flatMapToLong(b -> LongStream.of(b.cairns.toLongArray())).mapToObj(BlockPos::of);
    }

    /** Where a player has built, rounded down to a grid, without height or repeats. */
    public List<BlockPos> worksOf(ServerPlayer player, int grid, int most) {
        Builder b = builders.get(player.getUUID());
        return b == null ? List.of() : LongStream.concat(LongStream.of(b.works.toLongArray()), LongStream.of(b.placed.toLongArray())).mapToObj(BlockPos::of)
                .map(p -> new BlockPos(Math.floorDiv(p.getX(), grid) * grid, 0, Math.floorDiv(p.getZ(), grid) * grid)).distinct().limit(most).toList();
    }

    /** How much of a player's allowance on this land is used. */
    public int countIn(ServerPlayer player, Outposts.Outpost land) {
        Builder b = builders.get(player.getUUID());
        if (b == null) {
            return 0;
        }
        Outposts outposts = Outposts.get(player.level().getServer());
        int count = 0;
        for (LongIterator it = b.placed.iterator(); it.hasNext(); ) {
            if (outposts.at(BlockPos.of(it.nextLong())) == land) {
                count++;
            }
        }
        return count;
    }

    /** Forgets blocks that were blown up, burnt or pushed away. Only looks where the world is loaded. */
    public void prune(ServerPlayer player) {
        Builder b = builders.get(player.getUUID());
        if (b == null) {
            return;
        }
        ServerLevel level = player.level().getServer().overworld();
        for (long key : LongStream.concat(LongStream.of(b.placed.toLongArray()), LongStream.of(b.works.toLongArray())).toArray()) {
            BlockPos pos = BlockPos.of(key);
            if (level.isLoaded(pos) && isGone(level.getBlockState(pos))) {
                remove(pos);
            }
        }
    }
}
