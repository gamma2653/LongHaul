package net.longhaul.camp;

import java.util.ArrayList;
import java.util.List;
import net.longhaul.works.BedrollBlock;
import net.longhaul.works.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.levelgen.Heightmap;

/** Adds to camps in land that is already there. Only ever fills empty space, and leaves out what doesn't fit. */
public final class CampBuilder {
    /** How far above or below the keeper a thing may stand. */
    static final int UNEVEN = 2;
    private static final int BED_SEARCH = 9;

    private CampBuilder() {
    }

    public static int surface(ServerLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    }

    public static boolean fits(ServerLevel level, BlockPos centre, Rotation turn, CampLayout.Prop prop) {
        return base(level, centre, turn, prop) != null;
    }

    /** The keeper's spot at the height this would stand, or null unless there is level, empty ground for all of it. */
    static BlockPos base(ServerLevel level, BlockPos centre, Rotation turn, CampLayout.Prop prop) {
        int base = Integer.MIN_VALUE;
        for (CampLayout.Part part : prop.parts()) {
            if (part.at().getY() == 0) {
                BlockPos at = centre.offset(part.at().rotate(turn));
                int ground = surface(level, at.getX(), at.getZ());
                if (base != Integer.MIN_VALUE && ground != base || !holds(level, at.atY(ground - 1))) {
                    return null;
                }
                base = ground;
            }
        }
        if (Math.abs(base - centre.getY()) > UNEVEN) {
            return null;
        }
        BlockPos origin = centre.atY(base);
        return prop.parts().stream().allMatch(p -> isEmpty(level, origin.offset(p.at().rotate(turn)))) ? origin : null;
    }

    /** Puts up one thing. False if it doesn't fit. */
    public static boolean place(ServerLevel level, BlockPos centre, Rotation turn, CampLayout.Prop prop) {
        BlockPos origin = base(level, centre, turn, prop);
        if (origin == null) {
            return false;
        }
        for (CampLayout.Part part : prop.parts()) {
            set(level, origin.offset(part.at().rotate(turn)), part.state().rotate(turn));
        }
        return true;
    }

    /** Whether things can stand on this. A camp's own trodden paths are a little too low to count as sturdy. */
    static boolean holds(ServerLevel level, BlockPos ground) {
        BlockState state = level.getBlockState(ground);
        return state.isFaceSturdy(level, ground, Direction.UP) || state.is(Blocks.DIRT_PATH);
    }

    /** Known shape, so that the first half of a bed doesn't fall apart before the second is there. */
    static void set(ServerLevel level, BlockPos pos, BlockState state) {
        level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    static boolean isEmpty(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.canBeReplaced() && state.getFluidState().isEmpty();
    }

    /** The foot ends of the bedrolls that really are where this layout has them, up to a stage. */
    public static List<BlockPos> beds(ServerLevel level, BlockPos centre, Rotation turn, List<CampLayout.Prop> props) {
        List<BlockPos> out = new ArrayList<>();
        for (CampLayout.Prop prop : props) {
            for (CampLayout.Part part : prop.parts()) {
                if (part.state().is(ModBlocks.BEDROLL) && part.state().getValue(BedrollBlock.PART) == BedPart.FOOT) {
                    for (int dy = -UNEVEN; dy <= UNEVEN; dy++) {
                        BlockPos at = centre.offset(part.at().rotate(turn)).above(dy);
                        if (level.getBlockState(at).is(ModBlocks.BEDROLL)) {
                            out.add(at);
                        }
                    }
                }
            }
        }
        return out;
    }

    /** Lays a single bedroll near the fire, out of the keeper's way. Returns its foot end, or null if there's no room. */
    public static BlockPos layBed(ServerLevel level, BlockPos centre) {
        BlockPos best = null;
        Direction bestFacing = null;
        double bestScore = Double.MAX_VALUE;
        for (int dx = -BED_SEARCH; dx <= BED_SEARCH; dx++) {
            for (int dz = -BED_SEARCH; dz <= BED_SEARCH; dz++) {
                double score = Math.abs(Math.hypot(dx, dz) - 4);
                if (Math.hypot(dx, dz) < 2.5 || score >= bestScore) {
                    continue;
                }
                BlockPos foot = new BlockPos(centre.getX() + dx, surface(level, centre.getX() + dx, centre.getZ() + dz), centre.getZ() + dz);
                for (Direction facing : Direction.Plane.HORIZONTAL) {
                    if (Math.abs(foot.getY() - centre.getY()) <= UNEVEN + 2 && canLie(level, foot) && canLie(level, foot.relative(facing))) {
                        best = foot;
                        bestFacing = facing;
                        bestScore = score;
                        break;
                    }
                }
            }
        }
        if (best != null) {
            layBed(level, best, bestFacing);
        }
        return best;
    }

    static boolean canLie(ServerLevel level, BlockPos pos) {
        return isEmpty(level, pos) && isEmpty(level, pos.above()) && holds(level, pos.below());
    }

    /** Puts back a bedroll that was there before. */
    public static boolean relayBed(ServerLevel level, BlockPos foot) {
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            if (canLie(level, foot) && canLie(level, foot.relative(facing))) {
                layBed(level, foot, facing);
                return true;
            }
        }
        return false;
    }

    private static void layBed(ServerLevel level, BlockPos foot, Direction facing) {
        BlockState state = ModBlocks.BEDROLL.defaultBlockState().setValue(BedrollBlock.FACING, facing);
        set(level, foot, state);
        set(level, foot.relative(facing), state.setValue(BedrollBlock.PART, BedPart.HEAD));
    }
}
