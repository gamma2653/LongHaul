package net.longhaul.works;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Something made with Long Haul's tools. Once it is gone, by whatever means, nobody has built it any more. */
public class WorkBlock extends Block {
    public WorkBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
        forget(level, pos);
    }

    /** Takes a place off the record of who built what. */
    static void forget(ServerLevel level, BlockPos pos) {
        if (level.dimension() == Level.OVERWORLD) {
            BuiltBlocks.get(level.getServer()).remove(pos);
        }
    }
}
