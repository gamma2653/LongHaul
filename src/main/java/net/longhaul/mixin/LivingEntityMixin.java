package net.longhaul.mixin;

import net.longhaul.camp.SafeCamps;
import net.longhaul.pack.PackSystem;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
abstract class LivingEntityMixin {
    @ModifyVariable(method = "setSprinting", at = @At("HEAD"), argsOnly = true)
    private boolean longhaul$tooHeavyToSprint(boolean sprinting) {
        return sprinting && !((Object) this instanceof Player player && !PackSystem.canSprint(player));
    }

    @Inject(method = "canAttack", at = @At("HEAD"), cancellable = true)
    private void longhaul$peaceAtTheFire(LivingEntity target, CallbackInfoReturnable<Boolean> cir) {
        if (SafeCamps.isSheltered((LivingEntity) (Object) this, target)) {
            cir.setReturnValue(false);
        }
    }
}
