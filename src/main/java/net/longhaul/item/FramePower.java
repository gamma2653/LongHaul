package net.longhaul.item;

import net.longhaul.data.Settings;
import net.longhaul.pack.PackLoad;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Runs the redstone frame: burns charge while it is working, and feeds itself redstone dust from what you carry. */
public final class FramePower {
    private FramePower() {
    }

    /**
     * How strongly the worn frame rights the load this tick.
     *
     * @param working whether there is any lean to correct; an upright load costs nothing
     */
    public static float steadying(ServerPlayer player, PackLoad load, boolean working) {
        float strength = load.frame().autoSteady();
        ItemStack frame = player.getItemBySlot(EquipmentSlot.CHEST);
        // The charge is kept on the frame. Without one, whatever the config says, dust would burn every tick.
        if (strength == 0 || !working || !Settings.of(player).isFrame(frame)) {
            return 0;
        }
        int charge = frame.getOrDefault(ModItems.CHARGE, 0);
        if (charge <= 0) {
            if (!take(player.getInventory(), Items.REDSTONE)) {
                return 0;
            }
            charge = Settings.of(player).config().secondsPerRedstone();
            frame.set(ModItems.CHARGE, charge);
        } else if (player.tickCount % 20 == 0) {
            frame.set(ModItems.CHARGE, charge - 1);
        }
        return strength;
    }

    /** Uses up one of an item from anywhere in the inventory. */
    static boolean take(Inventory inventory, Item item) {
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            if (inventory.getItem(slot).is(item)) {
                inventory.removeItem(slot, 1);
                return true;
            }
        }
        return false;
    }
}
