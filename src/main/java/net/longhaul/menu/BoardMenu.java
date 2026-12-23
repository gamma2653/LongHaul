package net.longhaul.menu;

import net.longhaul.item.Attachments;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;

/** A crafting table that is wherever you are, for as long as the board is on your frame. */
public class BoardMenu extends CraftingMenu {
    public BoardMenu(int containerId, Inventory inventory) {
        super(containerId, inventory, ContainerLevelAccess.create(inventory.player.level(), inventory.player.blockPosition()));
    }

    @Override
    public boolean stillValid(Player player) {
        return Attachments.stats(player).crafting();
    }
}
