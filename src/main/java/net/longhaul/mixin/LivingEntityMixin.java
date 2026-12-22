package net.longhaul.mixin;

import net.longhaul.pack.PackSystem;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(LivingEntity.class)
abstract class LivingEntityMixin {
    @ModifyVariable(method = "setSprinting", at = @At("HEAD"), argsOnly = true)
    private boolean longhaul$tooHeavyToSprint(boolean sprinting) {
        return sprinting && !((Object) this instanceof Player player && !PackSystem.canSprint(player));
    }
}
