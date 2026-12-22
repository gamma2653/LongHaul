package net.longhaul.mixin;

import net.longhaul.pack.PackSlots;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps pickups and crafting returns out of slots above the frame. Both methods search upward from slot 0, so if
 * the slot they found is locked, no usable one was available.
 */
@Mixin(Inventory.class)
abstract class InventoryMixin {
    @Shadow
    @Final
    public Player player;

    @Inject(method = "getFreeSlot", at = @At("RETURN"), cancellable = true)
    private void longhaul$skipLockedFree(CallbackInfoReturnable<Integer> cir) {
        longhaul$rejectLocked(cir);
    }

    @Inject(method = "getSlotWithRemainingSpace", at = @At("RETURN"), cancellable = true)
    private void longhaul$skipLockedPartial(ItemStack stack, CallbackInfoReturnable<Integer> cir) {
        longhaul$rejectLocked(cir);
    }

    private void longhaul$rejectLocked(CallbackInfoReturnable<Integer> cir) {
        if (PackSlots.isPackSlot(cir.getReturnValueI()) && !PackSlots.isUsable(player, cir.getReturnValueI())) {
            cir.setReturnValue(Inventory.NOT_FOUND_INDEX);
        }
    }
}
