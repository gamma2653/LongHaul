package net.longhaul.camp;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import net.longhaul.road.Outposts;
import net.longhaul.works.BuiltBlocks;
import net.longhaul.works.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;

/** The workstations of a camp, which anybody may use, and finding room for them where a camp already stands. */
public final class CampWorks {
    public enum Station {
        TABLE(0, "table", Blocks.CRAFTING_TABLE),
        /** For pack animals: the keeper feeds what is hitched. */
        HITCH(0, "hitch", s -> s.is(BlockTags.FENCES), Component.translatable("message.longhaul.camp_hitch")),
        FURNACE(0, "furnace", Blocks.FURNACE),
        STEW_POT(0, "stew", ModBlocks.STEW_POT),
        SMOKER(1, "smoker", Blocks.SMOKER),
        /** Known by the basin of water in its middle. */
        GARDEN(1, "garden", s -> s.getBlock() instanceof SlabBlock, Component.translatable("message.longhaul.camp_garden")),
        STONECUTTER(2, "stonecutter", Blocks.STONECUTTER),
        GRINDSTONE(2, "grindstone", Blocks.GRINDSTONE),
        /** Still an anvil when it's chipped. */
        ANVIL(3, "anvil", s -> s.is(BlockTags.ANVIL), Blocks.ANVIL.getName());

        private final int stage;
        private final String kind;
        private final Predicate<BlockState> block;
        private final Component label;

        Station(int stage, String kind, Block block) {
            this(stage, kind, s -> s.is(block), block.getName());
        }

        Station(int stage, String kind, Predicate<BlockState> block, Component label) {
            this.stage = stage;
            this.kind = kind;
            this.block = block;
            this.label = label;
        }

        /** How grown a camp must be to have it. */
        public int stage() {
            return stage;
        }

        /** What {@link CampLayout.Prop#kind} calls it, and a camp's saved data. */
        public String kind() {
            return kind;
        }

        public Component label() {
            return label;
        }

        /** Whether this block is the station, in working order. */
        public boolean stands(BlockState state) {
            return block.test(state) && (this != GARDEN || !state.getFluidState().isEmpty());
        }
    }

    /** How far from the keeper there may be a station that didn't fit where it belongs. */
    private static final int SEARCH = 9;
    /** The keeper's own things are this close, and so are people talking to them. */
    private static final double ELBOW_ROOM = 2.5;
    /** About how far from the keeper things look at home. */
    private static final int COMFORTABLE = 5;

    private CampWorks() {
    }

    /** Whether a camp has this, as far as anybody knows: one that was taken away a moment ago counts until it's given up on. */
    public static boolean has(Outposts.Outpost camp, Station station) {
        return camp.works().containsKey(station.kind);
    }

    public static boolean isStation(CampLayout.Prop prop) {
        for (Station station : Station.values()) {
            if (station.kind.equals(prop.kind())) {
                return true;
            }
        }
        return false;
    }

    /** Whether this block belongs to one of the camp's stations. Crops don't: those are for picking. */
    public static boolean isPart(Outposts.Outpost camp, BlockPos pos, BlockState state) {
        for (Station station : Station.values()) {
            BlockPos at = camp.works().get(station.kind);
            if (at == null) {
                continue;
            }
            boolean soil = station == Station.GARDEN && at.getY() == pos.getY() && at.distManhattan(pos) == 1
                    && (state.is(Blocks.FARMLAND) || state.is(Blocks.DIRT));
            if (soil || at.equals(pos) && station.block.test(state)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Sees to it that a station stands: back where it was, or else where the layout has it, or else wherever there's room.
     * Only ever fills empty space.
     *
     * @param old where it stood before, or null
     * @return where it stands, or null if there's no room for it
     */
    public static BlockPos set(ServerLevel level, BlockPos centre, Rotation turn, List<CampLayout.Prop> layout, Station station, BlockPos old) {
        CampLayout.Prop prop = layout.stream().filter(p -> p.kind().equals(station.kind)).findFirst().orElseThrow();
        if (old != null && restore(level, old, turn, prop)) {
            return old;
        }
        BlockPos there = adopt(level, centre, turn, prop, station);
        if (there != null) {
            return there;
        }
        CampLayout.Prop fitting = origin(level, centre, turn, prop) != null ? prop : findRoom(level, centre, turn, prop, layout);
        if (fitting == null) {
            return null;
        }
        BlockPos origin = origin(level, centre, turn, fitting);
        CampBuilder.place(level, centre, turn, fitting);
        return origin.offset(marker(fitting).rotate(turn));
    }

    /** Whether some of a garden's soil has been trodden down or lost. Soil that somebody put something on is theirs. */
    public static boolean isTrampled(ServerLevel level, BlockPos garden) {
        return Direction.Plane.HORIZONTAL.stream().anyMatch(side -> isTrampled(level, garden, side));
    }

    private static boolean isTrampled(ServerLevel level, BlockPos garden, Direction side) {
        BlockPos at = garden.relative(side);
        BlockState soil = level.getBlockState(at);
        // Without its soil, the basin leaks.
        boolean lost = soil.is(Blocks.DIRT) || soil.canBeReplaced() && !soil.getFluidState().isSource();
        return lost && !isBuilt(level, at) && CampBuilder.isEmpty(level, at.above()) && CampBuilder.holds(level, at.below());
    }

    /** Digs over what was trodden down and plants it again. The rest stays as it is, picked or not. */
    public static void mendGarden(ServerLevel level, BlockPos garden, Rotation turn, List<CampLayout.Prop> layout) {
        CampLayout.Prop prop = layout.stream().filter(p -> p.kind().equals(Station.GARDEN.kind)).findFirst().orElseThrow();
        List<BlockPos> trampled = Direction.Plane.HORIZONTAL.stream().filter(side -> isTrampled(level, garden, side)).map(garden::relative).toList();
        // The soil comes before what grows on it.
        for (CampLayout.Part part : prop.parts()) {
            BlockPos at = garden.offset(part.at().subtract(marker(prop)).rotate(turn));
            if (trampled.contains(at) || trampled.contains(at.below())) {
                level.setBlockAndUpdate(at, part.state().rotate(turn));
            }
        }
    }

    private static BlockPos marker(CampLayout.Prop prop) {
        return prop.parts().getFirst().at();
    }

    private static boolean isBuilt(ServerLevel level, BlockPos pos) {
        return BuiltBlocks.get(level.getServer()).at(pos) != null;
    }

    /** One that came with the camp. Somebody's own at the same spot stays theirs. */
    private static BlockPos adopt(ServerLevel level, BlockPos centre, Rotation turn, CampLayout.Prop prop, Station station) {
        for (int dy = -CampBuilder.UNEVEN; dy <= CampBuilder.UNEVEN; dy++) {
            BlockPos at = centre.offset(marker(prop).rotate(turn)).above(dy);
            if (station.stands(level.getBlockState(at)) && !isBuilt(level, at)) {
                return at;
            }
        }
        return null;
    }

    /** Puts back what's missing of a station around its old spot. */
    private static boolean restore(ServerLevel level, BlockPos old, Rotation turn, CampLayout.Prop prop) {
        boolean same = level.getBlockState(old).is(prop.parts().getFirst().state().getBlock());
        if (isBuilt(level, old) || !same && !CampBuilder.isEmpty(level, old) || !CampBuilder.holds(level, old.below())) {
            return false;
        }
        for (CampLayout.Part part : prop.parts()) {
            BlockPos at = old.offset(part.at().subtract(marker(prop)).rotate(turn));
            BlockState state = part.state().rotate(turn);
            if (at.equals(old) || CampBuilder.isEmpty(level, at) && state.canSurvive(level, at)) {
                CampBuilder.set(level, at, state);
            }
        }
        return true;
    }

    /** Like {@link CampBuilder#base}, but keeps off what players have built, and off the tops of walls and anything else that sticks up. */
    private static BlockPos origin(ServerLevel level, BlockPos centre, Rotation turn, CampLayout.Prop prop) {
        BlockPos origin = CampBuilder.base(level, centre, turn, prop);
        if (origin == null) {
            return null;
        }
        Set<BlockPos> cells = new HashSet<>();
        prop.parts().forEach(p -> cells.add(origin.offset(p.at().rotate(turn))));
        boolean reachable = false;
        for (BlockPos cell : cells) {
            if (isBuilt(level, cell) || cell.getY() == origin.getY() && isBuilt(level, cell.below())) {
                return null;
            }
            if (cell.getY() != origin.getY()) {
                continue;
            }
            Set<Direction.Axis> firm = new HashSet<>();
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos next = cell.relative(side);
                int height = CampBuilder.surface(level, next.getX(), next.getZ());
                if (height >= origin.getY() && isFurniture(level, next.atY(height - 1))) {
                    continue; // As high as a wall isn't level ground, even with things on all sides of it.
                }
                reachable |= !cells.contains(next) && height == origin.getY();
                if (height >= origin.getY()) {
                    firm.add(side.getAxis());
                }
            }
            if (firm.size() < 2) {
                return null;
            }
        }
        return reachable ? origin : null;
    }

    /** Something put there rather than land: a workstation, or what a player built. */
    private static boolean isFurniture(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return isBuilt(level, pos) || Arrays.stream(Station.values()).anyMatch(station -> station.stands(state));
    }

    /** The same station somewhere else in the camp. Leaves room around it, and for what the camp may still get, if it can. */
    private static CampLayout.Prop findRoom(ServerLevel level, BlockPos centre, Rotation turn, CampLayout.Prop prop, List<CampLayout.Prop> layout) {
        Set<BlockPos> planned = new HashSet<>();
        layout.forEach(p -> p.parts().forEach(part -> planned.add(part.at().atY(0))));
        for (boolean roomy : new boolean[] {true, false}) {
            CampLayout.Prop best = null;
            double bestScore = Double.MAX_VALUE;
            for (int dx = -SEARCH; dx <= SEARCH; dx++) {
                for (int dz = -SEARCH; dz <= SEARCH; dz++) {
                    double score = Math.abs(Math.hypot(dx, dz) - COMFORTABLE);
                    if (score >= bestScore) {
                        continue;
                    }
                    BlockPos move = new BlockPos(dx, 0, dz).subtract(marker(prop));
                    CampLayout.Prop moved = new CampLayout.Prop(prop.kind(), prop.stage(),
                            prop.parts().stream().map(p -> new CampLayout.Part(p.at().offset(move), p.state())).toList());
                    if (moved.parts().stream().anyMatch(p -> isInTheWay(p.at()) || roomy && planned.contains(p.at().atY(0)))) {
                        continue;
                    }
                    BlockPos origin = origin(level, centre, turn, moved);
                    if (origin != null && (!roomy || isOpen(level, origin, turn, moved))) {
                        best = moved;
                        bestScore = score;
                    }
                }
            }
            if (best != null) {
                return best;
            }
        }
        return null;
    }

    /** Too far out, too close to the keeper, or in front of a tent. */
    private static boolean isInTheWay(BlockPos at) {
        double distance = Math.hypot(at.getX(), at.getZ());
        return distance > SEARCH || distance < ELBOW_ROOM || at.getZ() == 1 && Math.abs(at.getX()) >= 3 && Math.abs(at.getX()) <= 7;
    }

    private static boolean isOpen(ServerLevel level, BlockPos origin, Rotation turn, CampLayout.Prop prop) {
        return prop.parts().stream().filter(p -> p.at().getY() == 0).map(p -> origin.offset(p.at().rotate(turn)))
                .allMatch(cell -> BlockPos.betweenClosedStream(cell.offset(-1, 0, -1), cell.offset(1, 0, 1)).allMatch(p -> CampBuilder.isEmpty(level, p)));
    }
}
