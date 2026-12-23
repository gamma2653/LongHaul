package net.longhaul.item;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.longhaul.data.AttachmentStats;
import net.longhaul.data.FrameStats;
import net.longhaul.data.Settings;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.component.ItemContainerContents;

/** What is fitted to a pack frame. It is kept on the frame item, so it goes wherever the frame goes. */
public final class Attachments {
    private Attachments() {
    }

    /** Copies of what is fitted to a frame. Change them with {@link #set}. */
    public static List<ItemStack> fitted(ItemStack frame) {
        return contents(frame).nonEmptyItemCopyStream().toList();
    }

    public static boolean has(Player player, Item attachment) {
        for (ItemStackTemplate fitted : worn(player).nonEmptyItems()) {
            if (fitted.item().value() == attachment) {
                return true;
            }
        }
        return false;
    }

    /** What an attachment does. */
    public static AttachmentStats stats(Player player, ItemStack attachment) {
        return Settings.of(player).attachment(attachment.getItem());
    }

    /** What everything on the worn frame does together. */
    public static AttachmentStats stats(Player player) {
        AttachmentStats all = AttachmentStats.NONE;
        for (ItemStackTemplate fitted : worn(player).nonEmptyItems()) {
            all = all.and(Settings.of(player).attachment(fitted.item().value()));
        }
        return all;
    }

    /** How many attachments this frame takes. */
    public static int slots(Settings settings, ItemStack frame) {
        return settings.isFrame(frame) ? settings.frame(frame).attachments() : 0;
    }

    /** A copy of what is in one of a frame's attachment slots. */
    public static ItemStack at(ItemStack frame, int slot) {
        return contents(frame).itemCopies().skip(slot).findFirst().orElse(ItemStack.EMPTY);
    }

    public static void set(ItemStack frame, int slot, ItemStack attachment) {
        if (frame.isEmpty() || slot < 0 || slot >= FrameStats.MAX_ATTACHMENTS) {
            return;
        }
        List<ItemStack> all = new ArrayList<>(contents(frame).itemCopies().toList());
        while (all.size() <= slot) {
            all.add(ItemStack.EMPTY);
        }
        all.set(slot, attachment.copy());
        if (all.stream().allMatch(ItemStack::isEmpty)) {
            frame.remove(ModItems.FITTED);
        } else {
            frame.set(ModItems.FITTED, ItemContainerContents.fromItems(all));
        }
    }

    /** The slot of the worn frame that holds the first attachment that does something, or -1. */
    static int find(Player player, Predicate<AttachmentStats> does) {
        List<ItemStack> all = worn(player).itemCopies().toList();
        for (int slot = 0; slot < all.size(); slot++) {
            if (!all.get(slot).isEmpty() && does.test(stats(player, all.get(slot)))) {
                return slot;
            }
        }
        return -1;
    }

    private static ItemContainerContents worn(Player player) {
        ItemStack frame = player.getItemBySlot(EquipmentSlot.CHEST);
        return frame.has(ModItems.FITTED) && Settings.of(player).isFrame(frame) ? contents(frame) : ItemContainerContents.EMPTY;
    }

    private static ItemContainerContents contents(ItemStack frame) {
        return frame.getOrDefault(ModItems.FITTED, ItemContainerContents.EMPTY);
    }
}
