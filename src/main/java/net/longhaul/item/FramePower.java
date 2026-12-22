package net.longhaul.item;

import net.longhaul.data.Settings;
import net.longhaul.pack.PackLoad;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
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
        if (strength == 0 || !working) {
            return 0;
        }
        ItemStack frame = player.getItemBySlot(EquipmentSlot.CHEST);
        int charge = frame.getOrDefault(ModItems.CHARGE, 0);
        if (charge <= 0) {
            if (!takeDust(player.getInventory())) {
                return 0;
            }
            charge = Settings.of(player).config().secondsPerRedstone();
            frame.set(ModItems.CHARGE, charge);
        } else if (player.tickCount % 20 == 0) {
            frame.set(ModItems.CHARGE, charge - 1);
        }
        return strength;
    }

    private static boolean takeDust(Inventory inventory) {
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            if (inventory.getItem(slot).is(Items.REDSTONE)) {
                inventory.removeItem(slot, 1);
                return true;
            }
        }
        return false;
    }
}
