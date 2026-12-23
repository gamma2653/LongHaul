package net.longhaul.road;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.longhaul.animal.Companions;
import net.longhaul.item.ModItems;
import net.longhaul.pack.PackLoad;
import net.longhaul.pack.PackSlots;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * What makes an item somebody's cargo. Anyone can carry a parcel, but only its owner can hand it in.
 *
 * @param condition 100 is as good as new
 */
public record Parcel(UUID owner, int run, float weight, boolean fragile, int condition) {
    public static final Codec<Parcel> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("owner").forGetter(Parcel::owner),
            Codec.INT.fieldOf("run").forGetter(Parcel::run),
            Codec.FLOAT.fieldOf("weight").forGetter(Parcel::weight),
            Codec.BOOL.fieldOf("fragile").forGetter(Parcel::fragile),
            Codec.INT.fieldOf("condition").forGetter(Parcel::condition)
    ).apply(i, Parcel::new));

    public static Parcel of(ItemStack stack) {
        return stack.get(ModItems.PARCEL_DATA);
    }

    public static List<ItemStack> create(ServerPlayer owner, Haul haul, int condition) {
        List<ItemStack> out = new ArrayList<>();
        for (Cargo cargo : haul.cargo()) {
            for (int i = 0; i < cargo.count(); i++) {
                ItemStack stack = new ItemStack(ModItems.PARCEL);
                stack.set(ModItems.PARCEL_DATA, new Parcel(owner.getUUID(), haul.run(), cargo.weight(), cargo.fragile(), condition));
                stack.set(DataComponents.ITEM_NAME, Component.translatable(cargo.name()));
                stack.set(DataComponents.ITEM_MODEL, cargo.item());
                out.add(stack);
            }
        }
        return out;
    }

    /** Wear from falls and blows. Fragile parcels take double. */
    public static void wear(ItemStack stack, int amount) {
        Parcel p = of(stack);
        if (p != null && amount > 0) {
            int left = Math.max(0, p.condition - (p.fragile ? amount * 2 : amount));
            stack.set(ModItems.PARCEL_DATA, new Parcel(p.owner, p.run, p.weight, p.fragile, left));
        }
    }

    public static void wearAll(ServerPlayer player, int amount) {
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            wear(player.getInventory().getItem(slot), amount);
        }
    }

    /** The slots of this player's inventory that hold parcels of a run of theirs. */
    public static List<Integer> find(ServerPlayer player, int run) {
        List<Integer> slots = new ArrayList<>();
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            Parcel p = of(player.getInventory().getItem(slot));
            if (p != null && p.run == run && p.owner.equals(player.getUUID())) {
                slots.add(slot);
            }
        }
        return slots;
    }

    /** Where a parcel is. */
    record Place(Container in, int slot) {
        ItemStack stack() {
            return in.getItem(slot);
        }
    }

    /** All parcels of a run that a player has with them, on their own back and on their animals. */
    static List<Place> findAll(ServerPlayer player, int run) {
        List<Place> places = new ArrayList<>(find(player, run).stream().map(slot -> new Place(player.getInventory(), slot)).toList());
        for (Container chests : Companions.chests(player)) {
            for (int slot = 0; slot < chests.getContainerSize(); slot++) {
                Parcel p = of(chests.getItem(slot));
                if (p != null && p.run == run && p.owner.equals(player.getUUID())) {
                    places.add(new Place(chests, slot));
                }
            }
        }
        return places;
    }

    /** Free places on the back and on the player's animals. */
    public static int room(ServerPlayer player) {
        return Math.max(0, PackSlots.capacity(player) - PackLoad.of(player).height()) + Companions.room(player);
    }

    /** Puts something on the back, on an animal of the player's if it won't fit, or on the ground. */
    public static void load(ServerPlayer player, ItemStack stack) {
        Inventory inventory = player.getInventory();
        for (int slot = PackLoad.FIRST_SLOT; slot < Inventory.INVENTORY_SIZE; slot++) {
            if (inventory.getItem(slot).isEmpty() && PackSlots.isUsable(player, slot)) {
                inventory.setItem(slot, stack);
                return;
            }
        }
        if (Companions.load(player, stack)) {
            return;
        }
        ItemEntity item = player.createItemStackToDrop(stack, false, false);
        if (item != null) {
            item.setPickUpDelay(60);
            player.level().addFreshEntity(item);
        }
    }

    /** Cargo rides on the back, not in the hands, and cargo nobody is waiting for any more is cleared away. */
    public static void tidy(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            Parcel p = of(stack);
            if (p == null) {
                continue;
            }
            ServerPlayer owner = player.level().getServer().getPlayerList().getPlayer(p.owner);
            if (p.owner.equals(player.getUUID())) {
                owner = player;
            }
            if (owner != null && !Journey.of(owner).isActive(p.run)) {
                inventory.setItem(slot, ItemStack.EMPTY);
            } else if (!PackSlots.isPackSlot(slot)) {
                inventory.setItem(slot, ItemStack.EMPTY);
                load(player, stack);
            }
        }
        for (Container chests : Companions.chests(player)) {
            for (int slot = 0; slot < chests.getContainerSize(); slot++) {
                Parcel p = of(chests.getItem(slot));
                if (p != null && p.owner.equals(player.getUUID()) && !Journey.of(player).isActive(p.run)) {
                    chests.setItem(slot, ItemStack.EMPTY);
                }
            }
        }
    }
}
