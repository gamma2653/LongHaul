package net.longhaul.raider;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.longhaul.LongHaul;
import net.longhaul.data.Settings;
import net.longhaul.road.Route;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Every raiders' camp, and what they have taken. All in the Overworld. What changes with time is worked out from the game time. */
public final class RaiderCamps extends SavedData {
    /** Parcels of one delivery that are in a camp. */
    public record Taken(UUID owner, int run, int count) {
        static final Codec<Taken> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("owner").forGetter(Taken::owner),
                Codec.INT.fieldOf("run").forGetter(Taken::run),
                Codec.INT.fieldOf("count").forGetter(Taken::count)
        ).apply(i, Taken::new));
    }

    public static final class Camp {
        static final Codec<Camp> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("id").forGetter(c -> c.id),
                BlockPos.CODEC.fieldOf("pos").forGetter(c -> c.pos),
                Codec.INT.optionalFieldOf("from", -1).forGetter(c -> c.from),
                Codec.INT.optionalFieldOf("to", -1).forGetter(c -> c.to),
                Codec.INT.fieldOf("size").forGetter(c -> c.size),
                Codec.BOOL.optionalFieldOf("opened", false).forGetter(c -> c.opened),
                BlockPos.CODEC.optionalFieldOf("stash").forGetter(c -> Optional.ofNullable(c.stash)),
                UUIDUtil.CODEC.listOf().optionalFieldOf("crew", List.of()).forGetter(c -> c.crew),
                Codec.LONG.optionalFieldOf("quiet_until", 0L).forGetter(c -> c.quietUntil),
                Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.LONG).optionalFieldOf("passes", Map.of()).forGetter(c -> c.passes),
                ItemStack.CODEC.listOf().optionalFieldOf("held", List.of()).forGetter(c -> c.held),
                Codec.unboundedMap(UUIDUtil.STRING_CODEC, ItemStack.CODEC).optionalFieldOf("carried", Map.of()).forGetter(c -> c.carried),
                Taken.CODEC.listOf().optionalFieldOf("parcels", List.of()).forGetter(c -> c.parcels),
                BlockPos.CODEC.listOf().optionalFieldOf("detour", List.of()).forGetter(c -> c.detour),
                Codec.INT.optionalFieldOf("extra", 0).forGetter(c -> c.extra),
                UUIDUtil.CODEC.listOf().optionalFieldOf("untold", List.of()).forGetter(c -> c.untold)
        ).apply(i, Camp::new));

        public final int id;
        BlockPos pos;
        /** The outposts at both ends of the leg it lies on, or -1 for one that was placed by command. */
        public final int from;
        public final int to;
        public final int size;
        /** Whether anybody has come near enough for it to be manned. */
        boolean opened;
        BlockPos stash;
        final List<UUID> crew;
        /** Nobody takes the place of the fallen before this. */
        long quietUntil;
        /** Whom they leave alone, and until when. */
        final Map<UUID, Long> passes;
        /** Things that belong in the stash but don't fit, or can't be put there yet. */
        final List<ItemStack> held;
        /** What each raider is running off with. Kept here and not on them, so that it can't get lost with them. */
        final Map<UUID, ItemStack> carried;
        /** Parcels in all of the above and in the chest, as of the last time somebody was near. */
        List<Taken> parcels;
        public final List<BlockPos> detour;
        /** How much more effort the way round takes. */
        public final int extra;
        /** Who had parcels here when the camp was beaten, and hasn't heard of it yet. */
        final List<UUID> untold;

        private Camp(int id, BlockPos pos, int from, int to, int size, boolean opened, Optional<BlockPos> stash, List<UUID> crew, long quietUntil,
                     Map<UUID, Long> passes, List<ItemStack> held, Map<UUID, ItemStack> carried, List<Taken> parcels, List<BlockPos> detour, int extra,
                     List<UUID> untold) {
            this.id = id;
            this.pos = pos;
            this.from = from;
            this.to = to;
            this.size = size;
            this.opened = opened;
            this.stash = stash.orElse(null);
            this.crew = new ArrayList<>(crew);
            this.quietUntil = quietUntil;
            this.passes = new HashMap<>(passes);
            this.held = new ArrayList<>(held);
            this.carried = new HashMap<>(carried);
            this.parcels = parcels;
            this.detour = detour;
            this.extra = extra;
            this.untold = new ArrayList<>(untold);
        }

        public BlockPos pos() {
            return pos;
        }

        public BlockPos stash() {
            return stash;
        }

        public boolean isOpened() {
            return opened;
        }

        public List<UUID> crew() {
            return List.copyOf(crew);
        }

        public long quietUntil() {
            return quietUntil;
        }

        public boolean lets(UUID player, long now) {
            return passLeft(player, now) > 0;
        }

        /** How many ticks they still leave somebody alone, or 0. */
        public long passLeft(UUID player, long now) {
            return Math.max(0, passes.getOrDefault(player, now) - now);
        }

        /**
         * Whether somebody going this way has to reckon with raiders. Nobody has to on Peaceful. An empty camp counts once its
         * quiet time is over: it fills again as soon as somebody comes near.
         */
        public boolean isManned(MinecraftServer server) {
            return Settings.server().config().raiders().enabled() && server.overworld().getDifficulty() != Difficulty.PEACEFUL
                    && (!crew.isEmpty() || server.overworld().getGameTime() >= quietUntil);
        }

        public int parcels(UUID owner, int run) {
            return parcels.stream().filter(t -> t.owner.equals(owner) && t.run == run).mapToInt(Taken::count).sum();
        }

        public ItemStack carriedBy(UUID raider) {
            return carried.getOrDefault(raider, ItemStack.EMPTY);
        }
    }

    private static final Codec<RaiderCamps> CODEC = RecordCodecBuilder.create(i -> i.group(
            Camp.CODEC.listOf().optionalFieldOf("camps", List.of()).forGetter(c -> c.all),
            Codec.INT.optionalFieldOf("next", 0).forGetter(c -> c.next)
    ).apply(i, RaiderCamps::new));
    private static final SavedDataType<RaiderCamps> TYPE = new SavedDataType<>(LongHaul.id("raiders"), RaiderCamps::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    private final List<Camp> all;
    private int next;

    private RaiderCamps() {
        this(List.of(), 0);
    }

    private RaiderCamps(List<Camp> all, int next) {
        this.all = new ArrayList<>(all);
        this.next = next;
    }

    public static RaiderCamps get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public List<Camp> all() {
        return List.copyOf(all);
    }

    public Camp byId(int id) {
        return all.stream().filter(c -> c.id == id).findFirst().orElse(null);
    }

    /** The camp on the leg to this outpost, or null. */
    public Camp onLegTo(int outpost) {
        return all.stream().filter(c -> c.to == outpost).findFirst().orElse(null);
    }

    public Camp nearest(BlockPos pos, double within) {
        Camp best = null;
        for (Camp camp : all) {
            double distance = Route.flat(camp.pos, pos);
            if (distance <= within) {
                within = distance;
                best = camp;
            }
        }
        return best;
    }

    /** Whether somebody walking straight from one place to the other comes past a manned camp. */
    public boolean areBetween(MinecraftServer server, BlockPos from, BlockPos to) {
        return all.stream().anyMatch(c -> c.isManned(server) && RaiderSites.distance(from, to, c.pos) <= RaiderSites.BERTH);
    }

    public Camp add(BlockPos pos, int from, int to, int size, List<BlockPos> detour, int extra) {
        Camp camp = new Camp(next++, pos, from, to, size, false, Optional.empty(), List.of(), 0, Map.of(), List.of(), Map.of(), List.of(), detour, extra, List.of());
        all.add(camp);
        setDirty();
        return camp;
    }

    public void remove(Camp camp) {
        all.remove(camp);
        setDirty();
    }
}
