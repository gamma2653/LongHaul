package net.longhaul.menu;

import net.longhaul.item.PackFurnace;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.FurnaceMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** A furnace screen for the furnace on your back. The client sees an ordinary one. */
public class PackFurnaceMenu extends FurnaceMenu {
    private final PackFurnace furnace;

    public PackFurnaceMenu(int containerId, Inventory inventory, PackFurnace furnace) {
        super(containerId, inventory, furnace, furnace);
        this.furnace = furnace;
    }

    public PackFurnace furnace() {
        return furnace;
    }

    /** Only things that smelt go in, so nobody hides cargo or full shulker boxes in it. Called while the menu is being built. */
    @Override
    protected Slot addSlot(Slot slot) {
        if (slots.size() != INGREDIENT_SLOT) {
            return super.addSlot(slot);
        }
        return super.addSlot(new Slot(slot.container, INGREDIENT_SLOT, slot.x, slot.y, slot.getSection()) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return canSmelt(stack);
            }
        });
    }
}
