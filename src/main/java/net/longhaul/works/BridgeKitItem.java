package net.longhaul.works;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** Used on the ground at one bank, facing the other, it spans the gap. */
public class BridgeKitItem extends Item {
    public static final int LONGEST = 32;
    /** Blocks of bridge from one kit. */
    public static final int SPAN = 8;

    public BridgeKitItem(Properties properties) {
        super(properties);
    }

    /** Blocks between the banks, or 0 if there is no far bank within reach. */
    public static int gap(Level level, BlockPos bank, Direction ahead) {
        for (int i = 1; i <= LONGEST + 1; i++) {
            BlockPos pos = bank.relative(ahead, i);
            BlockState state = level.getBlockState(pos);
            if (!state.canBeReplaced()) {
                return state.isFaceSturdy(level, pos, Direction.UP) ? i - 1 : 0;
            }
        }
        return 0;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (!(context.getPlayer() instanceof ServerPlayer player)) {
            return context.getPlayer() == null ? InteractionResult.PASS : InteractionResult.SUCCESS;
        }
        Level level = context.getLevel();
        BlockPos bank = context.getClickedPos();
        Direction ahead = context.getHorizontalDirection();
        int gap = gap(level, bank, ahead);
        int kits = (gap + SPAN - 1) / SPAN;
        if (gap == 0) {
            player.sendOverlayMessage(Component.translatable("message.longhaul.no_bank", LONGEST));
            return InteractionResult.FAIL;
        }
        if (context.getItemInHand().getCount() < kits && !player.hasInfiniteMaterials()) {
            player.sendOverlayMessage(Component.translatable("message.longhaul.more_kits", gap, kits));
            return InteractionResult.FAIL;
        }
        Direction side = ahead.getClockWise();
        for (int i = 1; i <= gap; i++) {
            for (int across = -1; across <= 1; across++) {
                BlockPos pos = bank.relative(ahead, i).relative(side, across);
                if (level.getBlockState(pos).canBeReplaced()) {
                    level.setBlockAndUpdate(pos, ModBlocks.BRIDGE_DECK.defaultBlockState());
                    Territories.placed(player, pos, ModBlocks.BRIDGE_DECK);
                }
            }
        }
        ModBlocks.placeSound(level, bank, SoundEvents.WOOD);
        context.getItemInHand().consume(kits, player);
        return InteractionResult.SUCCESS;
    }
}
