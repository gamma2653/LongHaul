package net.longhaul.balance;

import net.longhaul.LongHaul;
import net.longhaul.boat.Flotsam;
import net.longhaul.config.LongHaulConfig;
import net.longhaul.data.Settings;
import net.longhaul.pack.PackLoad;
import net.longhaul.road.Parcel;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Losing balance: the top of the load goes over the side. */
public final class Stumble {
    public static final TagKey<Item> FRAGILE = TagKey.create(Registries.ITEM, LongHaul.id("fragile"));
    /** Condition a parcel loses by falling off. */
    private static final int PARCEL_WEAR = 12;

    private Stumble() {
    }

    /**
     * Throws the top slots off.
     *
     * @param side -1 to the player's left, +1 to the right
     * @return how many slots were emptied
     */
    public static int spill(ServerPlayer player, float side) {
        LongHaulConfig.Stumble rules = Settings.of(player).config().stumble();
        int most = Math.max(rules.minSlots(), rules.maxSlots());
        int slots = Mth.nextInt(player.getRandom(), rules.minSlots(), most);
        Inventory inventory = player.getInventory();

        boolean overWater = Flotsam.overWater(player, side);
        int emptied = 0;
        int broken = 0;
        for (int slot = Inventory.INVENTORY_SIZE - 1; slot >= PackLoad.FIRST_SLOT && emptied < slots; slot--) {
            ItemStack stack = inventory.removeItemNoUpdate(slot);
            if (stack.isEmpty()) {
                continue;
            }
            emptied++;
            if (stack.is(FRAGILE) && !overWater) {
                int lost = 0;
                for (int i = 0; i < stack.getCount(); i++) {
                    if (player.getRandom().nextFloat() < rules.fragileBreakChance()) {
                        lost++;
                    }
                }
                stack.shrink(lost);
                broken += lost;
            }
            Parcel.wear(stack, PARCEL_WEAR);
            if (!stack.isEmpty()) {
                toss(player, stack, side, overWater);
            }
        }
        if (emptied == 0) {
            return 0;
        }
        inventory.setChanged();

        player.level().playSound(null, player, SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 1, 0.6F);
        if (broken > 0) {
            SoundEvents.GLASS.breakSound().ifPresent(sound ->
                    player.level().playSound(null, player, sound, SoundSource.PLAYERS, 0.8F, 1));
        }
        if (player.connection == null) {
            return emptied; // A fake player has nobody to tell.
        }
        player.sendOverlayMessage(broken > 0
                ? Component.translatable("message.longhaul.stumble_broken", broken)
                : Component.translatable("message.longhaul.stumble"));
        return emptied;
    }

    private static void toss(ServerPlayer player, ItemStack stack, float side, boolean overWater) {
        ItemEntity item = player.createItemStackToDrop(stack, true, false);
        if (item == null) {
            return;
        }
        float yaw = player.getYRot() * Mth.DEG_TO_RAD;
        double power = 0.15 + player.getRandom().nextFloat() * 0.15;
        double scatter = 0.08;
        item.setDeltaMovement(
                -Mth.cos(yaw) * side * power + (player.getRandom().nextFloat() - 0.5) * scatter,
                0.2,
                -Mth.sin(yaw) * side * power + (player.getRandom().nextFloat() - 0.5) * scatter);
        if (overWater) {
            Flotsam.mark(player, item);
        }
        player.level().addFreshEntity(item);
    }
}
