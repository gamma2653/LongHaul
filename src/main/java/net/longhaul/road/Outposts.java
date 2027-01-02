package net.longhaul.road;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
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
    /** How often a camp can grow. */
    static final int TOP_STAGE = 3;
    private static final int CELL = 64;

    /** A keeper's camp, on the story road or by the wayside, or a village that somebody rang the bell of. */
    public static final class Outpost {
        public static final Codec<Outpost> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("id").forGetter(o -> o.id),
                Codec.STRING.optionalFieldOf("stop", "").forGetter(o -> o.stop),
                Codec.STRING.fieldOf("name").forGetter(o -> o.name),
                BlockPos.CODEC.fieldOf("pos").forGetter(o -> o.pos),
                Codec.BOOL.optionalFieldOf("built", false).forGetter(o -> o.built),
                UUIDUtil.CODEC.optionalFieldOf("keeper").forGetter(o -> Optional.ofNullable(o.keeper)),
                Route.CODEC.optionalFieldOf("route", Route.NONE).forGetter(o -> o.route),
                Codec.STRING.optionalFieldOf("person", "").forGetter(o -> o.person),
                Codec.STRING.optionalFieldOf("place", "").forGetter(o -> o.place),
                Codec.STRING.optionalFieldOf("land", "").forGetter(o -> o.land),
                Codec.INT.optionalFieldOf("turn", 0).forGetter(o -> o.turn),
                Codec.INT.optionalFieldOf("stage", 0).forGetter(o -> o.stage),
                Codec.INT.optionalFieldOf("deliveries", 0).forGetter(o -> o.deliveries),
                BlockPos.CODEC.listOf().optionalFieldOf("beds", List.of()).forGetter(o -> o.beds),
                Codec.unboundedMap(Codec.STRING, BlockPos.CODEC).optionalFieldOf("works", Map.of()).forGetter(o -> o.works)
        ).apply(i, Outpost::new));

        public final int id;
        /** Id of the {@link Stop}, or empty away from the story road. */
        public final String stop;
        /** The keeper on the story road, as a translation key, or else the name of the place. */
        public final String name;
        public final Route route;
        /** The keeper of a wayside camp. Empty for story camps, whose keeper is in {@link #name}, and for villages. */
        public final String person;
        BlockPos pos;
        /** What the camp itself is called, on the story road. */
        String place;
        /** Id of the {@link net.longhaul.camp.Land} it was built for. */
        String land;
        /** Quarter turns of its layout. */
        int turn;
        /** How often it has grown. */
        int stage;
        int deliveries;
        /** Foot ends of the bedrolls that belong to the camp. */
        final List<BlockPos> beds;
        /** Where each {@link net.longhaul.camp.CampWorks.Station} of the camp stands, by its kind. */
        final Map<String, BlockPos> works;
        boolean built;
        UUID keeper;

        private Outpost(int id, String stop, String name, BlockPos pos, boolean built, Optional<UUID> keeper, Route route,
                        String person, String place, String land, int turn, int stage, int deliveries, List<BlockPos> beds, Map<String, BlockPos> works) {
            this.id = id;
            this.stop = stop;
            this.name = name;
            this.pos = pos;
            this.built = built;
            this.keeper = keeper.orElse(null);
            this.route = route;
            this.person = person;
            this.place = place;
            this.land = land;
            this.turn = turn;
            this.stage = stage;
            this.deliveries = deliveries;
            this.beds = new ArrayList<>(beds);
            this.works = new HashMap<>(works);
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

        public String place() {
            return place;
        }

        public String land() {
            return land;
        }

        public int stage() {
            return stage;
        }

        public List<BlockPos> beds() {
            return List.copyOf(beds);
        }

        /** The workstations that belong to the camp: their kind, and where they stand. */
        public Map<String, BlockPos> works() {
            return Map.copyOf(works);
        }

        public boolean isStation() {
            return !stop.isEmpty();
        }

        public boolean isVillage() {
            return stop.isEmpty() && person.isEmpty();
        }
    }

    /** @param told whether the owner has heard that it is there and doesn't fit in the locker */
    record Shipment(UUID owner, int to, long arrives, List<ItemStack> items, boolean told) {
        static final Codec<Shipment> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("owner").forGetter(Shipment::owner),
                Codec.INT.fieldOf("to").forGetter(Shipment::to),
                Codec.LONG.fieldOf("arrives").forGetter(Shipment::arrives),
                ItemStack.CODEC.listOf().fieldOf("items").forGetter(Shipment::items),
                Codec.BOOL.optionalFieldOf("told", false).forGetter(Shipment::told)
        ).apply(i, Shipment::new));
    }

    public static final Codec<Outposts> CODEC = RecordCodecBuilder.create(i -> i.group(
            Outpost.CODEC.listOf().optionalFieldOf("outposts", List.of()).forGetter(o -> o.all),
            Codec.unboundedMap(Codec.STRING, ItemStack.OPTIONAL_CODEC.listOf()).optionalFieldOf("lockers", Map.of()).forGetter(o -> o.lockers),
            Shipment.CODEC.listOf().optionalFieldOf("shipments", List.of()).forGetter(o -> o.shipments)
    ).apply(i, Outposts::new));
    private static final SavedDataType<Outposts> TYPE = new SavedDataType<>(LongHaul.id("outposts"), Outposts::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    private final List<Outpost> all;
    private final Map<String, List<ItemStack>> lockers;
    final List<Shipment> shipments;
    /** Built camps by the {@value #CELL}-block square they are in. Null when it needs working out again. */
    private Long2ObjectOpenHashMap<List<Outpost>> camps;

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
        return all.stream().filter(Outpost::isStation).toList();
    }

    public Outpost byId(int id) {
        return all.stream().filter(o -> o.id == id).findFirst().orElse(null);
    }

    public Outpost add(String stop, String name, BlockPos pos, Route route) {
        return add(new Outpost(all.size(), stop, name, pos, stop.isEmpty(), Optional.empty(), route, "", "", "", 0, 0, 0, List.of(), Map.of()));
    }

    /** A camp off the story road, with a keeper of its own. */
    public Outpost addWayside(String name, String person, BlockPos pos) {
        return add(new Outpost(all.size(), "", name, pos, false, Optional.empty(), Route.NONE, person, "", "", 0, 0, 0, List.of(), Map.of()));
    }

    private Outpost add(Outpost outpost) {
        all.add(outpost);
        changed();
        return outpost;
    }

    /** Call this when a camp has been built or moved. */
    public void changed() {
        camps = null;
        setDirty();
    }

    void delivered(Outpost to) {
        to.deliveries++;
        setDirty();
    }

    /** Lets a camp grow once more, as if enough had been delivered there. False if it is as big as it gets, or no camp at all. */
    public boolean promote(Outpost camp) {
        if (!canGrow(camp)) {
            return false;
        }
        List<Integer> growth = Settings.server().config().camps().growth().stream().sorted().toList();
        camp.deliveries = Math.max(camp.deliveries, growth.get(stageAhead(camp)));
        setDirty();
        return true;
    }

    /** Whether {@link #promote} would do anything. */
    public boolean canGrow(Outpost camp) {
        return !camp.isVillage() && stageAhead(camp) < Math.min(Settings.server().config().camps().growth().size(), TOP_STAGE);
    }

    /** The stage a camp has earned. It gets there the next time somebody looks after it. */
    private static int stageAhead(Outpost camp) {
        return Math.max(camp.stage, Settings.server().config().camps().stage(camp.deliveries));
    }

    /** The nearest built camp no further away than this, or null. Villages aren't camps. {@code radius} is at most {@value #CELL}. */
    public Outpost campWithin(BlockPos pos, int radius) {
        if (camps == null) {
            Long2ObjectOpenHashMap<List<Outpost>> index = new Long2ObjectOpenHashMap<>();
            for (Outpost o : all) {
                if (o.built && !o.isVillage()) {
                    index.computeIfAbsent(cell(Math.floorDiv(o.pos.getX(), CELL), Math.floorDiv(o.pos.getZ(), CELL)), k -> new ArrayList<>()).add(o);
                }
            }
            camps = index;
        }
        Outpost best = null;
        double nearest = radius;
        int x = Math.floorDiv(pos.getX(), CELL);
        int z = Math.floorDiv(pos.getZ(), CELL);
        for (int i = 0; i < 9 && !camps.isEmpty(); i++) {
            for (Outpost o : camps.getOrDefault(cell(x + i % 3 - 1, z + i / 3 - 1), List.of())) {
                double distance = Route.flat(o.pos, pos);
                if (distance <= nearest) {
                    nearest = distance;
                    best = o;
                }
            }
        }
        return best;
    }

    private static long cell(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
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
        shipments.add(new Shipment(owner, to, arrives, items, false));
        setDirty();
        return true;
    }

    /** Puts a due shipment in the locker it was sent to. Returns what doesn't fit and waits outside, or null once all of it is in. */
    Shipment unload(Shipment shipment) {
        NonNullList<ItemStack> locker = locker(shipment.to, shipment.owner);
        List<ItemStack> left = new ArrayList<>(shipment.items);
        for (int i = 0; i < LOCKER_SIZE && !left.isEmpty(); i++) {
            if (locker.get(i).isEmpty()) {
                locker.set(i, left.removeFirst());
            }
        }
        if (left.size() == shipment.items.size()) {
            return shipment;
        }
        setLocker(shipment.to, shipment.owner, locker);
        shipments.remove(shipment);
        if (left.isEmpty()) {
            return null;
        }
        Shipment rest = new Shipment(shipment.owner, shipment.to, shipment.arrives, List.copyOf(left), shipment.told);
        shipments.add(rest);
        return rest;
    }

    /** Remembers that the owner of a shipment without room has heard of it. */
    void markTold(Shipment shipment) {
        shipments.remove(shipment);
        shipments.add(new Shipment(shipment.owner, shipment.to, shipment.arrives, shipment.items, true));
        setDirty();
    }
}
