package net.longhaul.mixin;

import net.longhaul.road.OutpostSystem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Some keepers are monsters. You can sleep at their camps all the same. */
@Mixin(Monster.class)
abstract class MonsterMixin {
    @Inject(method = "isPreventingPlayerRest", at = @At("HEAD"), cancellable = true)
    private void longhaul$keepersLetYouSleep(ServerLevel level, Player player, CallbackInfoReturnable<Boolean> cir) {
        if (((Monster) (Object) this).hasAttached(OutpostSystem.KEEPER)) {
            cir.setReturnValue(false);
        }
    }
}
