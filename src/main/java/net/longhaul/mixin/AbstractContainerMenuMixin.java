package net.longhaul.mixin;

import net.longhaul.menu.PackSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Every container screen builds its main inventory rows here, so chests and tables get pack slots too. */
@Mixin(AbstractContainerMenu.class)
abstract class AbstractContainerMenuMixin {
    @ModifyArg(method = "addInventoryExtendedSlots", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/inventory/AbstractContainerMenu;addSlot(Lnet/minecraft/world/inventory/Slot;)Lnet/minecraft/world/inventory/Slot;"))
    private Slot longhaul$usePackSlot(Slot slot) {
        return slot.container instanceof Inventory inventory
                ? new PackSlot(inventory, slot.getContainerSlot(), slot.x, slot.y, false)
                : slot;
    }
}
