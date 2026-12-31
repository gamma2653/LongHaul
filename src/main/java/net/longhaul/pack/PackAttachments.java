package net.longhaul.pack;

import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.longhaul.LongHaul;
import net.longhaul.item.ModItems;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.ItemStack;

/** Player state that clients need for drawing. None of it is saved: it is rebuilt from the inventory. */
public final class PackAttachments {
    /**
     * What other players see on someone's back, bottom to top. Each stack's count is how many copies to draw,
     * and container contents are removed, so nobody learns more than the picture shows.
     * The carrier's own client reads its inventory instead.
     */
    public static final AttachmentType<List<ItemStack>> VISIBLE_LOAD = AttachmentRegistry.create(LongHaul.id("visible_load"),
            b -> b.syncWith(ItemStack.OPTIONAL_LIST_STREAM_CODEC, AttachmentSyncPredicate.allButTarget()));

    /** Balance in steps of 1/{@value #BALANCE_STEPS}, negative to the left. */
    public static final AttachmentType<Integer> BALANCE = AttachmentRegistry.create(LongHaul.id("balance"),
            b -> b.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

    public static final int BALANCE_STEPS = 50;

    private PackAttachments() {
    }

    public static void init() {
        // Loads the class, which registers the types.
    }

    /** One to eight pieces: exact for small counts, then thinning out. */
    public static int visibleCopies(int count) {
        if (count <= 4) {
            return count;
        }
        return count <= 16 ? 5 : count <= 32 ? 6 : count <= 48 ? 7 : 8;
    }

    public static ItemStack toVisible(ItemStack stack) {
        ItemStack visible = stack.copyWithCount(visibleCopies(stack.getCount()));
        visible.remove(DataComponents.CONTAINER);
        visible.remove(DataComponents.BUNDLE_CONTENTS);
        visible.remove(ModItems.FITTED);
        visible.remove(ModItems.FURNACE);
        visible.remove(DataComponents.WRITTEN_BOOK_CONTENT);
        visible.remove(DataComponents.WRITABLE_BOOK_CONTENT);
        return visible;
    }
}
