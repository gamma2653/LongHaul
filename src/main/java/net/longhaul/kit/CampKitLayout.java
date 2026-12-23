package net.longhaul.kit;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.longhaul.works.BedrollBlock;
import net.longhaul.works.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * What goes where when a camp kit unfolds. The fire goes where the player pointed, the crafting table to its right, and
 * the tent behind it with its open end to the player and a step of free ground in between.
 */
final class CampKitLayout {
    private static final int WIDE = 1;
    private static final int GAP = 1;
    private static final int TENT = 2;
    private static final int BACK = 4;
    /** Marks ground that won't do. */
    private static final int NONE = Integer.MIN_VALUE;

    private final Level level;
    private final BlockPos fire;
    private final Direction ahead;
    private final Direction right;
    private final Map<BlockPos, BlockState> pieces = new LinkedHashMap<>();

    private CampKitLayout(Level level, BlockPos fire, Direction ahead) {
        this.level = level;
        this.fire = fire;
        this.ahead = ahead;
        this.right = ahead.getClockWise();
    }

    /** Every block of the kit in the order to place them, or an empty map if there is no room. */
    static Map<BlockPos, BlockState> fit(Level level, BlockPos fire, Direction ahead) {
        CampKitLayout layout = new CampKitLayout(level, fire, ahead);
        return layout.build() ? layout.pieces : Map.of();
    }

    private BlockPos at(int x, int y, int z) {
        return fire.relative(right, x).relative(ahead, z).above(y);
    }

    private boolean isFree(BlockPos pos) {
        return level.isLoaded(pos) && level.isInWorldBounds(pos) && level.getWorldBorder().isWithinBounds(pos)
                && level.getBlockState(pos).canBeReplaced() && level.getFluidState(pos).isEmpty();
    }

    /** Height of the topmost free block on sturdy ground, compared with the fire's, or {@link #NONE}. */
    private int ground(int x, int z) {
        for (int y = 1; y >= -1; y--) {
            BlockPos pos = at(x, y, z);
            BlockPos below = pos.below();
            if (isFree(pos) && level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) {
                return y;
            }
        }
        return NONE;
    }

    private boolean build() {
        if (!isFree(fire) || !level.getBlockState(fire.below()).isFaceSturdy(level, fire.below(), Direction.UP)) {
            return false;
        }
        int low = 0;
        int high = 0;
        int floor = NONE;
        List<int[]> columns = new ArrayList<>(List.of(new int[] {WIDE, 0}, new int[] {0, BACK}));
        for (int z = GAP; z < BACK; z++) {
            for (int x = -WIDE; x <= WIDE; x++) {
                columns.add(new int[] {x, z});
            }
        }
        for (int[] column : columns) {
            int ground = ground(column[0], column[1]);
            if (ground == NONE) {
                return false;
            }
            low = Math.min(low, ground);
            high = Math.max(high, ground);
            if (column[1] >= TENT) {
                floor = Math.max(floor, ground);
            }
            // Room to stand between the fire and the tent, and to get up from the bed.
            if (column[1] == GAP && !isFree(at(column[0], ground + 1, GAP))) {
                return false;
            }
        }
        // The canvas may hang over a dip, but nobody sleeps on air.
        if (high - low > 1 || ground(0, TENT) != floor || ground(0, TENT + 1) != floor) {
            return false;
        }

        BlockState stairs = ModBlocks.KIT_CANVAS_STAIRS.defaultBlockState();
        BlockState bed = ModBlocks.KIT_BEDROLL.defaultBlockState().setValue(BedrollBlock.FACING, ahead);
        pieces.put(at(0, floor, TENT), bed);
        pieces.put(at(0, floor, TENT + 1), bed.setValue(BedrollBlock.PART, BedPart.HEAD));
        for (int z = TENT; z < BACK; z++) {
            pieces.put(at(-WIDE, floor, z), stairs.setValue(StairBlock.FACING, right));
            pieces.put(at(WIDE, floor, z), stairs.setValue(StairBlock.FACING, right.getOpposite()));
            pieces.put(at(0, floor + 1, z), ModBlocks.KIT_CANVAS_SLAB.defaultBlockState());
        }
        pieces.put(at(0, floor, BACK), stairs.setValue(StairBlock.FACING, ahead.getOpposite()));
        pieces.put(at(WIDE, ground(WIDE, 0), 0), ModBlocks.KIT_CRAFTING_TABLE.defaultBlockState());
        pieces.put(fire, ModBlocks.KIT_CAMPFIRE.defaultBlockState().setValue(CampfireBlock.FACING, ahead));
        return pieces.entrySet().stream().allMatch(p -> isFree(p.getKey()) && level.isUnobstructed(p.getValue(), p.getKey(), CollisionContext.empty()));
    }
}
