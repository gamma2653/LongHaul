package net.longhaul.menu;

import net.longhaul.data.FrameStats;
import net.longhaul.data.Settings;
import net.longhaul.item.Attachments;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** The attachment slots of whatever frame is worn at the moment. The frame item is the only copy. */
class FittedContainer implements Container {
    private final Player player;

    FittedContainer(Player player) {
        this.player = player;
    }

    /** One attachment, never two of the same kind. A slot the frame doesn't have only shows if something is in it. */
    class FittedSlot extends Slot {
        FittedSlot(int slot, int x, int y) {
            super(FittedContainer.this, slot, x, y, Section.EQUIPMENT);
        }

        private boolean exists() {
            return getContainerSlot() < Attachments.slots(Settings.of(player), frame());
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            if (!exists() || !Settings.of(player).isAttachment(stack)) {
                return false;
            }
            for (int other = 0; other < getContainerSize(); other++) {
                if (other != getContainerSlot() && FittedContainer.this.getItem(other).is(stack.getItem())) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public boolean isActive() {
            return exists() || hasItem();
        }

        @Override
        public net.minecraft.resources.Identifier getNoItemIcon() {
            return net.longhaul.LongHaul.id("container/slot/attachment");
        }

        @Override
        public net.minecraft.network.chat.Component getNarrationName() {
            return net.minecraft.network.chat.Component.translatable("container.longhaul.attachment");
        }
    }

    private ItemStack frame() {
        ItemStack worn = player.getItemBySlot(EquipmentSlot.CHEST);
        return Settings.of(player).isFrame(worn) ? worn : ItemStack.EMPTY;
    }

    @Override
    public int getContainerSize() {
        return FrameStats.MAX_ATTACHMENTS;
    }

    @Override
    public int getMaxStackSize() {
        return 1;
    }

    @Override
    public boolean isEmpty() {
        return Attachments.fitted(frame()).isEmpty();
    }

    @Override
    public ItemStack getItem(int slot) {
        return Attachments.at(frame(), slot);
    }

    @Override
    public ItemStack removeItem(int slot, int count) {
        return count > 0 ? removeItemNoUpdate(slot) : ItemStack.EMPTY;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        ItemStack out = getItem(slot);
        setItem(slot, ItemStack.EMPTY);
        return out;
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        Attachments.set(frame(), slot, stack);
    }

    @Override
    public void setChanged() {
        player.getInventory().setChanged();
    }

    @Override
    public boolean stillValid(Player viewer) {
        return true;
    }

    @Override
    public void clearContent() {
        for (int slot = 0; slot < getContainerSize(); slot++) {
            setItem(slot, ItemStack.EMPTY);
        }
    }
}
