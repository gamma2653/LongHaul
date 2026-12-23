package net.longhaul.menu;

import net.longhaul.data.FrameStats;
import net.longhaul.data.Settings;
import net.longhaul.pack.PackLoad;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ArmorSlot;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** The pack from the side: columns of slots that fill from the bottom up, plus the frame and its attachments, hotbar and offhand. */
public class PackMenu extends AbstractContainerMenu {
    public static final int WIDTH = 248;
    public static final int HEIGHT = 184;
    public static final int ROWS = 7;
    public static final int PACK_X = 88;
    public static final int PACK_BOTTOM = 126;
    public static final int COLUMN_WIDTH = 20;
    public static final int HOTBAR_X = 44;
    public static final int HOTBAR_Y = 158;
    public static final int FRAME_X = 8;
    public static final int FRAME_Y = 126;
    public static final int OFFHAND_X = 8;
    public static final int FITTED_X = 32;

    private static final int HOTBAR_START = PackLoad.SLOT_COUNT;
    private static final int FRAME_SLOT = HOTBAR_START + 9;
    private static final int OFFHAND_SLOT = FRAME_SLOT + 1;
    private static final int FITTED_START = OFFHAND_SLOT + 1;
    private static final int FITTED_END = FITTED_START + FrameStats.MAX_ATTACHMENTS;

    public PackMenu(int containerId, Inventory inventory) {
        super(ModMenus.PACK, containerId);
        Player player = inventory.player;
        for (int i = 0; i < PackLoad.SLOT_COUNT; i++) {
            int x = PACK_X + i / ROWS * COLUMN_WIDTH;
            int y = PACK_BOTTOM - i % ROWS * 18;
            addSlot(new PackSlot(inventory, PackLoad.FIRST_SLOT + i, x, y, true));
        }
        addInventoryHotbarSlots(inventory, HOTBAR_X, HOTBAR_Y);
        addSlot(new ArmorSlot(inventory, player, EquipmentSlot.CHEST, EquipmentSlot.CHEST.getIndex(Inventory.INVENTORY_SIZE),
                FRAME_X, FRAME_Y, InventoryMenu.EMPTY_ARMOR_SLOT_CHESTPLATE));
        addSlot(new Slot(inventory, Inventory.SLOT_OFFHAND, OFFHAND_X, HOTBAR_Y, Slot.Section.EQUIPMENT) {
            @Override
            public void setByPlayer(ItemStack stack, ItemStack previous) {
                player.onEquipItem(EquipmentSlot.OFFHAND, previous, stack);
                super.setByPlayer(stack, previous);
            }

            @Override
            public net.minecraft.resources.Identifier getNoItemIcon() {
                return InventoryMenu.EMPTY_ARMOR_SLOT_SHIELD;
            }
        });
        FittedContainer fitted = new FittedContainer(player);
        for (int i = 0; i < FrameStats.MAX_ATTACHMENTS; i++) {
            addSlot(fitted.new FittedSlot(i, FITTED_X + i * COLUMN_WIDTH, FRAME_Y));
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        boolean moved;
        if (index < FRAME_SLOT && Settings.of(player).isAttachment(stack) && moveItemStackTo(stack, FITTED_START, FITTED_END, false)) {
            moved = true;
        } else if (index < HOTBAR_START) {
            moved = moveItemStackTo(stack, HOTBAR_START, FRAME_SLOT, false);
        } else if (index < FRAME_SLOT) {
            moved = Settings.of(player).isFrame(stack) && moveItemStackTo(stack, FRAME_SLOT, OFFHAND_SLOT, false)
                    || moveItemStackTo(stack, 0, HOTBAR_START, false);
        } else {
            moved = moveItemStackTo(stack, HOTBAR_START, FRAME_SLOT, false) || moveItemStackTo(stack, 0, HOTBAR_START, false);
        }
        if (!moved) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY, before);
        } else {
            slot.setChanged();
        }
        slot.onTake(player, stack);
        return before;
    }
}
