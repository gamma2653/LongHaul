package net.longhaul.mixin;

import net.longhaul.works.Territories;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Building allowances around outposts, and remembering who built what. */
@Mixin(BlockItem.class)
abstract class BlockItemMixin {
    @Inject(method = "place", at = @At("HEAD"), cancellable = true)
    private void longhaul$checkAllowance(BlockPlaceContext context, CallbackInfoReturnable<InteractionResult> cir) {
        if (context.getPlayer() instanceof ServerPlayer player && context.canPlace()
                && !Territories.mayPlace(player, context.getClickedPos(), ((BlockItem) (Object) this).getBlock())) {
            // The client has already taken one from the stack.
            player.containerMenu.sendAllDataToRemote();
            cir.setReturnValue(InteractionResult.FAIL);
        }
    }

    @Inject(method = "place", at = @At("RETURN"))
    private void longhaul$remember(BlockPlaceContext context, CallbackInfoReturnable<InteractionResult> cir) {
        if (context.getPlayer() instanceof ServerPlayer player && cir.getReturnValue().consumesAction()) {
            Territories.placed(player, context.getClickedPos(), ((BlockItem) (Object) this).getBlock());
        }
    }
}
