package net.longhaul.works;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.Fluids;

/** Hangs from its top rung, so only that one needs a wall. Can be climbed under any load. */
public class RopeLadderBlock extends LadderBlock {
    public static final BooleanProperty TOP = BooleanProperty.create("top");
    public static final int LENGTH = 24;

    public RopeLadderBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(TOP, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(TOP);
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return state.getValue(TOP) ? super.canSurvive(state, level, pos) : isRope(level, pos.above(), state.getValue(FACING));
    }

    private boolean isRope(BlockGetter level, BlockPos pos, Direction facing) {
        BlockState state = level.getBlockState(pos);
        return state.is(this) && state.getValue(FACING) == facing;
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction side,
                                     BlockPos neighbourPos, BlockState neighbour, RandomSource random) {
        if (state.getValue(WATERLOGGED)) {
            ticks.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        }
        return canSurvive(state, level, pos) ? state : Blocks.AIR.defaultBlockState();
    }

    /** Rungs that fall with the one above them were built by nobody any more, as if they had been broken by hand. */
    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
        if (level.dimension() == Level.OVERWORLD) {
            BuiltBlocks.get(level.getServer()).remove(pos);
        }
    }

    /** Lets the rest of the ladder down from its top rung. Returns its length. */
    public static int unroll(Level level, BlockPos top, ServerPlayer player) {
        BlockState rung = level.getBlockState(top).setValue(TOP, false);
        int length = 1;
        for (BlockPos pos = top.below(); length < LENGTH && level.getBlockState(pos).canBeReplaced(); pos = pos.below()) {
            level.setBlockAndUpdate(pos, rung.setValue(WATERLOGGED, level.getFluidState(pos).isSourceOfType(Fluids.WATER)));
            Territories.placed(player, pos, rung.getBlock());
            length++;
        }
        return length;
    }
}
