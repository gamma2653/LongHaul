package net.longhaul.pack;

import net.longhaul.data.FrameStats;
import net.longhaul.data.Settings;
import net.longhaul.item.Attachments;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Which main inventory slots count as pack space, and keeping the stack free of gaps. */
public final class PackSlots {
    private PackSlots() {
    }

    /** Creative and spectator players ignore the pack rules. */
    public static boolean isExempt(Player player) {
        return player.hasInfiniteMaterials() || player.isSpectator();
    }

    public static boolean isPackSlot(int inventorySlot) {
        return inventorySlot >= PackLoad.FIRST_SLOT && inventorySlot < Inventory.INVENTORY_SIZE;
    }

    /** How many slots the player may fill right now. */
    public static int capacity(Player player) {
        FrameStats frame = Settings.of(player).frame(player.getItemBySlot(EquipmentSlot.CHEST));
        return usable(player, frame.height() + Attachments.stats(player).extraHeight());
    }

    /** How many slots the player could fill with this frame on and nothing fitted to it. */
    public static int capacity(Player player, FrameStats frame) {
        return usable(player, frame.height());
    }

    private static int usable(Player player, int height) {
        if (!Settings.of(player).config().blockMainInventory() || isExempt(player)) {
            return PackLoad.SLOT_COUNT;
        }
        return Math.min(height, PackLoad.SLOT_COUNT);
    }

    /** False only for main slots above the frame's height. */
    public static boolean isUsable(Player player, int inventorySlot) {
        return !isPackSlot(inventorySlot) || inventorySlot - PackLoad.FIRST_SLOT < capacity(player);
    }

    /**
     * Drops floating stacks down onto the ones below, keeping their order. Stacks above the frame's height
     * (after swapping to a smaller frame, or from before the mod was added) stay and can only be taken out.
     */
    public static boolean settle(Inventory inventory) {
        boolean moved = false;
        int target = PackLoad.FIRST_SLOT;
        for (int slot = PackLoad.FIRST_SLOT; slot < Inventory.INVENTORY_SIZE; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.isEmpty()) {
                continue;
            }
            if (slot != target) {
                inventory.setItem(target, stack);
                inventory.setItem(slot, ItemStack.EMPTY);
                moved = true;
            }
            target++;
        }
        return moved;
    }
}
