package net.longhaul.menu;

import net.longhaul.pack.PackSlots;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** A main inventory slot that only takes items while it is within the frame's height. Taking out always works. */
public class PackSlot extends Slot {
    private final Inventory inventory;
    private final boolean hideLocked;

    public PackSlot(Inventory inventory, int slot, int x, int y, boolean hideLocked) {
        super(inventory, slot, x, y, Section.INVENTORY);
        this.inventory = inventory;
        this.hideLocked = hideLocked;
    }

    public boolean isLocked() {
        return !PackSlots.isUsable(inventory.player, getContainerSlot());
    }

    @Override
    public boolean mayPlace(ItemStack stack) {
        return !isLocked() && super.mayPlace(stack);
    }

    @Override
    public int getMaxStackSize(ItemStack stack) {
        // Stops a locked stack being topped up, which doesn't go through mayPlace everywhere.
        return isLocked() ? getItem().getCount() : super.getMaxStackSize(stack);
    }

    @Override
    public boolean isHighlightable() {
        return !isLocked() || hasItem();
    }

    @Override
    public boolean isActive() {
        return !hideLocked || !isLocked() || hasItem();
    }
}
