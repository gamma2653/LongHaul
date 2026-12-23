package net.longhaul.mixin;

import net.longhaul.camp.SafeCamps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.NaturalSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(NaturalSpawner.class)
abstract class NaturalSpawnerMixin {
    @Inject(method = "isValidPositionForMob", at = @At("HEAD"), cancellable = true)
    private static void longhaul$notByTheFire(ServerLevel level, Mob mob, double nearestPlayer, CallbackInfoReturnable<Boolean> cir) {
        if (SafeCamps.keepsOut(mob)) {
            cir.setReturnValue(false);
        }
    }
}
