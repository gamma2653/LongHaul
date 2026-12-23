package net.longhaul.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.longhaul.animal.AnimalSystem;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Vanilla animals only eat to heal, grow or breed. One that works eats for that too. */
@Mixin(AbstractHorse.class)
abstract class AbstractHorseMixin {
    @WrapOperation(method = "fedFood",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/animal/equine/AbstractHorse;handleEating(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/item/ItemStack;)Z"))
    private boolean longhaul$eatForWork(AbstractHorse animal, Player player, ItemStack food, Operation<Boolean> original) {
        // The food first: eating doesn't use it up yet, but another mod may.
        boolean eats = AnimalSystem.wants(animal, food);
        boolean ate = original.call(animal, player, food);
        if (ate || eats) {
            AnimalSystem.feed(animal, !ate);
        }
        return ate || eats;
    }
}
