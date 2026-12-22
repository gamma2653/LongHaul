package net.longhaul.road;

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
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Every outpost in the world, with players' lockers and the goods travelling between them. All in the Overworld. */
public final class Outposts extends SavedData {
    public static final int LOCKER_SIZE = 27;

    /** A keeper's camp on the story road, or a village that somebody rang the bell of. */
    public static final class Outpost {
        static final Codec<Outpost> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("id").forGetter(o -> o.id),
                Codec.STRING.optionalFieldOf("stop", "").forGetter(o -> o.stop),
                Codec.STRING.fieldOf("name").forGetter(o -> o.name),
                BlockPos.CODEC.fieldOf("pos").forGetter(o -> o.pos),
                Codec.BOOL.optionalFieldOf("built", false).forGetter(o -> o.built),
                UUIDUtil.CODEC.optionalFieldOf("keeper").forGetter(o -> Optional.ofNullable(o.keeper)),
                Route.CODEC.optionalFieldOf("route", Route.NONE).forGetter(o -> o.route)
        ).apply(i, Outpost::new));

        public final int id;
        /** Id of the {@link Stop}, or empty for a village. */
        public final String stop;
        public final String name;
        public final Route route;
        BlockPos pos;
        boolean built;
        UUID keeper;

        private Outpost(int id, String stop, String name, BlockPos pos, boolean built, Optional<UUID> keeper, Route route) {
            this.id = id;
            this.stop = stop;
            this.name = name;
            this.pos = pos;
            this.built = built;
            this.keeper = keeper.orElse(null);
            this.route = route;
        }

        public BlockPos pos() {
            return pos;
        }

        public boolean isBuilt() {
            return built;
        }

        public UUID keeper() {
            return keeper;
        }

        public boolean isVillage() {
            return stop.isEmpty();
        }
    }

    record Shipment(UUID owner, int to, long arrives, List<ItemStack> items) {
        static final Codec<Shipment> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("owner").forGetter(Shipment::owner),
                Codec.INT.fieldOf("to").forGetter(Shipment::to),
                Codec.LONG.fieldOf("arrives").forGetter(Shipment::arrives),
                ItemStack.CODEC.listOf().fieldOf("items").forGetter(Shipment::items)
        ).apply(i, Shipment::new));
    }

    private static final Codec<Outposts> CODEC = RecordCodecBuilder.create(i -> i.group(
            Outpost.CODEC.listOf().optionalFieldOf("outposts", List.of()).forGetter(o -> o.all),
            Codec.unboundedMap(Codec.STRING, ItemStack.OPTIONAL_CODEC.listOf()).optionalFieldOf("lockers", Map.of()).forGetter(o -> o.lockers),
            Shipment.CODEC.listOf().optionalFieldOf("shipments", List.of()).forGetter(o -> o.shipments)
    ).apply(i, Outposts::new));
    private static final SavedDataType<Outposts> TYPE = new SavedDataType<>(LongHaul.id("outposts"), Outposts::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    private final List<Outpost> all;
    private final Map<String, List<ItemStack>> lockers;
    final List<Shipment> shipments;

    private Outposts() {
        this(List.of(), Map.of(), List.of());
    }

    private Outposts(List<Outpost> all, Map<String, List<ItemStack>> lockers, List<Shipment> shipments) {
        this.all = new ArrayList<>(all);
        this.lockers = new HashMap<>(lockers);
        this.shipments = new ArrayList<>(shipments);
    }

    public static Outposts get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public List<Outpost> all() {
        return all;
    }

    /** The camps of the story road, in order. */
    public List<Outpost> stations() {
        return all.stream().filter(o -> !o.isVillage()).toList();
    }

    public Outpost byId(int id) {
        return all.stream().filter(o -> o.id == id).findFirst().orElse(null);
    }

    public Outpost add(String stop, String name, BlockPos pos, Route route) {
        Outpost outpost = new Outpost(all.size(), stop, name, pos, stop.isEmpty(), Optional.empty(), route);
        all.add(outpost);
        setDirty();
        return outpost;
    }

    /** The outpost whose land this is, or null. Where two overlap, the nearer one has it. */
    public Outpost at(BlockPos pos) {
        int radius = Settings.server().config().territory().radius();
        Outpost best = null;
        for (Outpost o : all) {
            boolean inside = Math.abs((pos.getX() >> 4) - (o.pos.getX() >> 4)) <= radius && Math.abs((pos.getZ() >> 4) - (o.pos.getZ() >> 4)) <= radius;
            if (inside && (best == null || o.pos.distSqr(pos) < best.pos.distSqr(pos))) {
                best = o;
            }
        }
        return best;
    }

    private static String lockerKey(int outpost, UUID owner) {
        return outpost + "/" + owner;
    }

    /** A copy of what is in a player's locker, always {@value #LOCKER_SIZE} long. */
    public NonNullList<ItemStack> locker(int outpost, UUID owner) {
        NonNullList<ItemStack> out = NonNullList.withSize(LOCKER_SIZE, ItemStack.EMPTY);
        List<ItemStack> saved = lockers.getOrDefault(lockerKey(outpost, owner), List.of());
        for (int i = 0; i < Math.min(saved.size(), LOCKER_SIZE); i++) {
            out.set(i, saved.get(i).copy());
        }
        return out;
    }

    public void setLocker(int outpost, UUID owner, List<ItemStack> items) {
        if (items.stream().allMatch(ItemStack::isEmpty)) {
            lockers.remove(lockerKey(outpost, owner));
        } else {
            lockers.put(lockerKey(outpost, owner), items.stream().map(ItemStack::copy).toList());
        }
        setDirty();
    }

    /** Empties a locker onto the road to another outpost. False if there was nothing in it. */
    public boolean ship(UUID owner, int from, int to, long arrives) {
        List<ItemStack> items = locker(from, owner).stream().filter(s -> !s.isEmpty()).toList();
        if (items.isEmpty()) {
            return false;
        }
        setLocker(from, owner, List.of());
        shipments.add(new Shipment(owner, to, arrives, items));
        setDirty();
        return true;
    }

    /** Puts a due shipment in the locker it was sent to. What doesn't fit waits outside. True once all of it is in. */
    boolean unload(Shipment shipment) {
        NonNullList<ItemStack> locker = locker(shipment.to, shipment.owner);
        List<ItemStack> left = new ArrayList<>(shipment.items);
        for (int i = 0; i < LOCKER_SIZE && !left.isEmpty(); i++) {
            if (locker.get(i).isEmpty()) {
                locker.set(i, left.removeFirst());
            }
        }
        if (left.size() == shipment.items.size()) {
            return false;
        }
        setLocker(shipment.to, shipment.owner, locker);
        shipments.remove(shipment);
        if (!left.isEmpty()) {
            shipments.add(new Shipment(shipment.owner, shipment.to, shipment.arrives, List.copyOf(left)));
        }
        return left.isEmpty();
    }
}
