package net.longhaul.works;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Anyone can feed it stone. Once full, it lays a stretch of road ahead, following the ground, and moves to the end of it.
 * Only natural ground is paved, never what somebody else built.
 */
public class RoadPaverBlock extends WorkBlock {
    public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
    public static final int FULL = 8;
    public static final IntegerProperty FILL = IntegerProperty.create("fill", 0, FULL);
    /** Stones in one step of {@link #FILL}. */
    public static final int STONES = 4;
    private static final int LENGTH = 12;

    public RoadPaverBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(FILL, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, FILL);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection());
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(ModBlocks.PAVING) || stack.getCount() < STONES) {
            return InteractionResult.TRY_WITH_EMPTY_HAND;
        }
        if (level instanceof ServerLevel serverLevel) {
            int steps = Math.min(FULL - state.getValue(FILL), stack.getCount() / STONES);
            stack.consume(steps * STONES, player);
            int fill = state.getValue(FILL) + steps;
            level.setBlockAndUpdate(pos, state.setValue(FILL, fill));
            ModBlocks.placeSound(level, pos, SoundEvents.GRAVEL);
            if (fill == FULL && pave(serverLevel, pos, player instanceof ServerPlayer p ? p : null) == 0) {
                player.sendOverlayMessage(Component.translatable("message.longhaul.paver_blocked"));
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel serverLevel) {
            // Try again if something was in the way last time.
            if (state.getValue(FILL) < FULL || pave(serverLevel, pos, player instanceof ServerPlayer p ? p : null) == 0) {
                player.sendOverlayMessage(state.getValue(FILL) < FULL
                        ? Component.translatable("message.longhaul.paver", state.getValue(FILL) * STONES, FULL * STONES)
                        : Component.translatable("message.longhaul.paver_blocked"));
            }
        }
        return InteractionResult.SUCCESS;
    }

    /** Returns how many rows were laid. */
    public static int pave(ServerLevel level, BlockPos paver, ServerPlayer player) {
        BlockState state = level.getBlockState(paver);
        Direction ahead = state.getValue(FACING);
        Direction side = ahead.getClockWise();
        BuiltBlocks built = level.dimension() == Level.OVERWORLD ? BuiltBlocks.get(level.getServer()) : null;
        BuiltBlocks.Builder owner = built == null ? null : built.at(paver);
        if (owner == null && built != null && player != null) {
            owner = built.builder(player);
        }

        int rows = 0;
        BlockPos centre = paver.below();
        for (int i = 0; i < LENGTH; i++) {
            BlockPos next = ground(level, centre.relative(ahead));
            if (next == null || !layable(level, next, built, owner)) {
                break;
            }
            centre = next;
            lay(level, centre, built, owner);
            for (Direction to : new Direction[] {side, side.getOpposite()}) {
                BlockPos edge = ground(level, centre.relative(to));
                if (edge != null && layable(level, edge, built, owner)) {
                    lay(level, edge, built, owner);
                }
            }
            rows++;
        }
        if (rows == 0) {
            return 0;
        }

        level.removeBlock(paver, false);
        BlockPos end = centre.above();
        level.setBlockAndUpdate(end, state.setValue(FILL, 0));
        if (built != null) {
            built.remove(paver);
            if (owner != null) {
                built.add(owner, end, true);
            }
        }
        ModBlocks.placeSound(level, end, SoundEvents.STONE);
        return rows;
    }

    /** The top of the ground at most one step up or down from here. */
    private static BlockPos ground(ServerLevel level, BlockPos near) {
        for (int dy = 1; dy >= -1; dy--) {
            BlockPos pos = near.above(dy);
            BlockState above = level.getBlockState(pos.above());
            if (!level.getBlockState(pos).canBeReplaced() && above.canBeReplaced() && above.getFluidState().isEmpty()) {
                return pos;
            }
        }
        return null;
    }

    private static boolean layable(ServerLevel level, BlockPos pos, BuiltBlocks built, BuiltBlocks.Builder owner) {
        BlockState state = level.getBlockState(pos);
        BuiltBlocks.Builder other = built == null ? null : built.at(pos);
        return state.is(ModBlocks.ROAD) || state.is(ModBlocks.PAVABLE) && (other == null || other == owner);
    }

    private static void lay(ServerLevel level, BlockPos pos, BuiltBlocks built, BuiltBlocks.Builder owner) {
        if (level.getBlockState(pos).is(ModBlocks.ROAD)) {
            return;
        }
        if (!level.getBlockState(pos.above()).isAir()) {
            level.destroyBlock(pos.above(), true);
        }
        level.setBlockAndUpdate(pos, ModBlocks.ROAD.defaultBlockState());
        if (built != null && owner != null) {
            built.add(owner, pos, true);
        }
    }
}
