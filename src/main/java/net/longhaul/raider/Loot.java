package net.longhaul.raider;

import net.longhaul.LongHaul;
import net.longhaul.pack.PackLoad;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Taking things off somebody's back. The hands, the frame and what's fitted to it are never touched. */
public final class Loot {
    /** Not worth carrying off. They fall for it once. */
    public static final TagKey<Item> JUNK = TagKey.create(Registries.ITEM, LongHaul.id("junk"));

    private Loot() {
    }

    /** The topmost slot worth taking, or -1. */
    static int top(ServerPlayer player, boolean picky) {
        for (int slot = Inventory.INVENTORY_SIZE - 1; slot >= PackLoad.FIRST_SLOT; slot--) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (!stack.isEmpty() && !(picky && stack.is(JUNK))) {
                return slot;
            }
        }
        return -1;
    }

    /** @param picky whether they have learnt to look at what they take */
    static ItemStack take(ServerPlayer player, boolean picky) {
        int slot = top(player, picky);
        if (slot < 0) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = player.getInventory().removeItemNoUpdate(slot);
        player.getInventory().setChanged();
        return stack;
    }

    static int emeralds(ServerPlayer player) {
        int count = 0;
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            count += stack.is(Items.EMERALD) ? stack.getCount() : 0;
        }
        return count;
    }

    static void pay(ServerPlayer player, int emeralds) {
        for (int slot = 0; slot < player.getInventory().getContainerSize() && emeralds > 0; slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.is(Items.EMERALD)) {
                int some = Math.min(emeralds, stack.getCount());
                player.getInventory().removeItem(slot, some);
                emeralds -= some;
            }
        }
    }
}
