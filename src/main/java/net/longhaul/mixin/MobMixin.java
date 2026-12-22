package net.longhaul.mixin;

import net.longhaul.road.OutpostSystem;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some keepers are monsters, and stay at their posts on Peaceful too. */
@Mixin(Mob.class)
abstract class MobMixin {
    @Inject(method = "checkDespawn", at = @At("HEAD"), cancellable = true)
    private void longhaul$keepersStay(CallbackInfo ci) {
        if (((Mob) (Object) this).hasAttached(OutpostSystem.KEEPER)) {
            ci.cancel();
        }
    }
}
