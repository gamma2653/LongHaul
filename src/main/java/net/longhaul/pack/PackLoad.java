package net.longhaul.pack;

import java.util.ArrayList;
import java.util.List;
import net.longhaul.balance.BalanceModel;
import net.longhaul.data.FrameStats;
import net.longhaul.data.Settings;
import net.longhaul.road.Journey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * The load on a player's back: an ordered stack of item stacks, bottom (index 0) to top.
 *
 * <p>This is a snapshot. The items themselves live in the 27 main slots of the vanilla inventory, so saving,
 * death drops, keepInventory and every container screen work without special cases, and removing the mod
 * loses nothing. {@link PackSlots} decides which of those slots may be used.
 */
public final class PackLoad {
    public static final int FIRST_SLOT = Inventory.getSelectionSize();
    public static final int SLOT_COUNT = Inventory.INVENTORY_SIZE - FIRST_SLOT;

    private final List<ItemStack> items;
    private final float weight;
    private final float centre;
    private final FrameStats frame;

    private PackLoad(List<ItemStack> items, float weight, float centre, FrameStats frame) {
        this.items = items;
        this.weight = weight;
        this.centre = centre;
        this.frame = frame;
    }

    /** Reads the load of a player whose inventory is known here: any player on a server, only yourself on a client. */
    public static PackLoad of(Player player) {
        Settings settings = Settings.of(player);
        List<ItemStack> items = new ArrayList<>();
        for (int i = 0; i < SLOT_COUNT; i++) {
            ItemStack stack = player.getInventory().getItem(FIRST_SLOT + i);
            if (!stack.isEmpty()) {
                items.add(stack);
            }
        }
        ItemStack worn = player.getItemBySlot(EquipmentSlot.CHEST);
        PackLoad load = of(items, settings, Journey.practised(player, settings.frame(worn)));
        // Fitted things hang at the sides: they weigh, but they don't make the stack any taller or tippier.
        float fitted = settings.isFrame(worn) ? settings.weights().fitted(worn) : 0;
        return fitted == 0 ? load : new PackLoad(load.items, load.weight + fitted, load.centre, load.frame);
    }

    public static PackLoad of(List<ItemStack> items, Settings settings, FrameStats frame) {
        float total = 0;
        float moment = 0;
        for (int i = 0; i < items.size(); i++) {
            float w = settings.weights().weigh(items.get(i));
            total += w;
            moment += w * (i + 0.5F);
        }
        float centre = total > 0 ? moment / total / items.size() : 0;
        return new PackLoad(List.copyOf(items), total, centre, frame);
    }

    /** Bottom to top. These are the live stacks, not copies: don't change them. */
    public List<ItemStack> items() {
        return items;
    }

    public boolean isEmpty() {
        return items.isEmpty();
    }

    /** Occupied slots. */
    public int height() {
        return items.size();
    }

    public float weight() {
        return weight;
    }

    /** 0 when all the weight is at the bottom, 1 when it is all at the top. */
    public float centreOfMass() {
        return centre;
    }

    public FrameStats frame() {
        return frame;
    }

    /** Weight against the frame's rating. 1 is fully loaded. */
    public float ratio() {
        return weight / frame.rating();
    }

    public float instability() {
        return BalanceModel.instability(height(), centre, frame.stability(), ratio());
    }

    /** For display: 1 is rock solid, 0 is about to go. */
    public float stability() {
        return Math.max(0, 1 - instability());
    }
}
