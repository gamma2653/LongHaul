package net.longhaul.works;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Thin planks, level with the top of the ground on either bank. */
public class BridgeDeckBlock extends WorkBlock {
    private static final VoxelShape SHAPE = Block.box(0, 13, 0, 16, 16, 16);

    public BridgeDeckBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }
}
