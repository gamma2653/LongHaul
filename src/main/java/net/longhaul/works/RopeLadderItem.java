package net.longhaul.works;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Used on a wall it hangs there. Used on the ground at a cliff's edge it goes over the side. */
public class RopeLadderItem extends BlockItem {
    public RopeLadderItem(Properties properties) {
        super(ModBlocks.ROPE_LADDER, properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Direction out = context.getHorizontalDirection();
        BlockPos over = context.getClickedPos().relative(out);
        BlockState rung = getBlock().defaultBlockState().setValue(LadderBlock.FACING, out);
        if (context.getClickedFace() == Direction.UP && context.getPlayer() != null && level.getBlockState(over).canBeReplaced() && rung.canSurvive(level, over)) {
            if (context.getPlayer() instanceof ServerPlayer player) {
                level.setBlockAndUpdate(over, rung);
                Territories.placed(player, over, getBlock());
                RopeLadderBlock.unroll(level, over, player);
                level.playSound(null, over, SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.BLOCKS, 1, 0.8F);
                context.getItemInHand().consume(1, player);
            }
            return InteractionResult.SUCCESS;
        }
        return super.useOn(context);
    }

    @Override
    public InteractionResult place(BlockPlaceContext context) {
        InteractionResult result = super.place(context);
        if (result.consumesAction() && context.getPlayer() instanceof ServerPlayer player) {
            RopeLadderBlock.unroll(context.getLevel(), context.getClickedPos(), player);
        }
        return result;
    }
}
