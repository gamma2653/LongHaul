package net.longhaul.pack;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.longhaul.item.ModItems;
import net.longhaul.road.Parcel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** What water does to cargo: fragile parcels suffer, unless something covers them. */
public final class Exposure {
    static final List<CargoCover> COVERS = new CopyOnWriteArrayList<>();

    private Exposure() {
    }

    /** Lowers the condition of every fragile parcel by this many points, unless they are covered. Returns whether anything was worn. */
    public static boolean wet(ServerPlayer player, int amount) {
        if (CargoCover.isCovered(player)) {
            return false;
        }
        boolean worn = false;
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            Parcel parcel = Parcel.of(stack);
            if (parcel != null) {
                Parcel after = soak(parcel, amount);
                if (after.condition() != parcel.condition()) {
                    stack.set(ModItems.PARCEL_DATA, after);
                    worn = true;
                }
            }
        }
        return worn;
    }

    /** One parcel after getting wet. */
    static Parcel soak(Parcel p, int amount) {
        return !p.fragile() || amount <= 0 ? p
                : new Parcel(p.owner(), p.run(), p.weight(), true, Math.max(0, p.condition() - amount));
    }

    /** Whether the player carries anything that water would harm. */
    static boolean isExposed(ServerPlayer player) {
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            Parcel parcel = Parcel.of(player.getInventory().getItem(slot));
            if (parcel != null && parcel.fragile() && parcel.condition() > 0) {
                return !CargoCover.isCovered(player);
            }
        }
        return false;
    }
}
