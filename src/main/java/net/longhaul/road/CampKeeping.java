package net.longhaul.road;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.longhaul.LongHaul;
import net.longhaul.camp.CampBuilder;
import net.longhaul.camp.CampLayout;
import net.longhaul.camp.CampPiece;
import net.longhaul.camp.CampSites;
import net.longhaul.camp.CampWorks;
import net.longhaul.camp.Land;
import net.longhaul.camp.Lands;
import net.longhaul.camp.Names;
import net.longhaul.data.Settings;
import net.longhaul.road.Outposts.Outpost;
import net.longhaul.works.BedrollBlock;
import net.longhaul.works.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntitySpawnRequest;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.VillagerType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;

/** Looks after the camps on the road and beside it: opens them, keeps their beds and workstations, lets them grow and hires their keepers. */
public final class CampKeeping {
    /** How close somebody has to be for a camp to be set up, and to hear that it grew. */
    private static final double BUILD_RANGE = 112;
    /** Two camps can't be this close, so it must be the same one. */
    static final int SAME_CAMP = 24;
    private static final int SITE_RADIUS = 14;
    private static final int DECK = 8;
    /** How long a lost bed or workstation stays away. */
    private static final int REPLACE_TICKS = 6000;

    private static final Map<BlockPos, Long> LOST_BEDS = new HashMap<>();
    /** Camps with no room for a bed. Not tried again until the world is loaded again. */
    private static final Set<Integer> BEDLESS = new HashSet<>();
    private static final Map<BlockPos, Long> LOST_WORKS = new HashMap<>();

    private record NoRoom(int camp, CampWorks.Station station) {
    }

    /** Workstations that didn't fit. Not tried again until the world is loaded again. */
    private static final Set<NoRoom> CRAMPED = new HashSet<>();

    private CampKeeping() {
    }

    static void reset() {
        LOST_BEDS.clear();
        BEDLESS.clear();
        LOST_WORKS.clear();
        CRAMPED.clear();
    }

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

    static void name(ServerLevel level, Outpost camp) {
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
            name(level, camp);
        } else {
            name(level, camp);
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
            name(level, camp);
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
            } else if (level.getGameTime() - LOST_BEDS.computeIfAbsent(bed, b -> level.getGameTime()) > REPLACE_TICKS) {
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
                if (now - LOST_WORKS.computeIfAbsent(old, b -> now) <= REPLACE_TICKS) {
                    continue;
                }
                LOST_WORKS.remove(old);
                if (trampled) {
                    name(level, camp);
                    CampWorks.mendGarden(level, old, Rotation.values()[camp.turn], layout(level, camp));
                    continue;
                }
            }
            name(level, camp);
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
    static boolean isCampBed(ServerLevel level, BlockPos pos, BlockState state) {
        if (!state.is(ModBlocks.BEDROLL) || level.dimension() != Level.OVERWORLD) {
            return false;
        }
        BlockPos foot = state.getValue(BedrollBlock.PART) == BedPart.FOOT ? pos : pos.relative(state.getValue(BedrollBlock.FACING).getOpposite());
        return Outposts.get(level.getServer()).all().stream().anyMatch(o -> o.beds.contains(foot));
    }

    /** Whether this is part of a camp's workstations. Those are for everybody too. */
    static boolean isCampWork(ServerLevel level, BlockPos pos, BlockState state) {
        return level.dimension() == Level.OVERWORLD
                && Outposts.get(level.getServer()).all().stream().anyMatch(o -> !o.works.isEmpty() && CampWorks.isPart(o, pos, state));
    }

    /** Adds the camps that were generated around a player to the world's outposts. */
    static void discover(ServerLevel level, Outposts outposts, ServerPlayer player) {
        for (CampPiece piece : CampSites.loaded(level, player.blockPosition(), (int) BUILD_RANGE)) {
            BlockPos at = piece.centre();
            if (outposts.all().stream().noneMatch(o -> !o.isVillage() && Route.flat(o.pos, at) < SAME_CAMP)) {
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
        entity.setAttached(OutpostSystem.KEEPER, outpost.id);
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
}
