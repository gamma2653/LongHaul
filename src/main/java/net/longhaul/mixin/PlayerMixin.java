package net.longhaul.mixin;

import net.longhaul.pack.PackSystem;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
abstract class PlayerMixin {
    @Inject(method = "onClimbable", at = @At("RETURN"), cancellable = true)
    private void longhaul$tooHeavyToClimb(CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && !PackSystem.tier((Player) (Object) this).climb()) {
            cir.setReturnValue(false);
        }
    }
}
