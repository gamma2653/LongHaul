package net.longhaul.works;

import net.longhaul.camp.Meals;
import net.longhaul.config.LongHaulConfig;
import net.longhaul.data.Settings;
import net.longhaul.road.Outposts;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A keeper's stew, for whoever comes by. Each camp has a bowl or so a day for everybody. */
public class StewPotBlock extends Block {
    private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 11, 14);
    /** How far from the keeper a pot still counts as theirs. */
    private static final int CAMP = 16;

    public StewPotBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.SUCCESS;
        }
        Outposts.Outpost camp = level.dimension() == Level.OVERWORLD ? Outposts.get(serverPlayer.level().getServer()).campWithin(pos, CAMP) : null;
        LongHaulConfig.Camps rules = Settings.server().config().camps();
        String answer = camp == null ? "message.longhaul.stew_empty"
                : Meals.serve(player, camp.id, rules.stewFood(), rules.stewSaturation(), rules.stewPerDay());
        if (answer.equals(Meals.SERVED)) {
            level.playSound(null, pos, SoundEvents.GENERIC_EAT.value(), SoundSource.PLAYERS, 0.7F, 1);
        }
        if (serverPlayer.connection != null) {
            player.sendOverlayMessage(Component.translatable(answer));
        }
        return InteractionResult.SUCCESS_SERVER;
    }
}
