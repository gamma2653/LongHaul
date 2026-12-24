package net.longhaul.balance;

import net.longhaul.LongHaul;
import net.longhaul.boat.Flotsam;
import net.longhaul.config.LongHaulConfig;
import net.longhaul.data.Settings;
import net.longhaul.pack.ModSounds;
import net.longhaul.pack.PackLoad;
import net.longhaul.road.Parcel;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Losing balance: the top of the load goes over the side. */
public final class Stumble {
    public static final TagKey<Item> FRAGILE = TagKey.create(Registries.ITEM, LongHaul.id("fragile"));
    /** Condition a parcel loses by falling off. */
    private static final int PARCEL_WEAR = 12;
    private static final int PICKUP_DELAY = 40;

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

        int emptied = 0;
        int broken = 0;
        for (int slot = Inventory.INVENTORY_SIZE - 1; slot >= PackLoad.FIRST_SLOT && emptied < slots; slot--) {
            ItemStack stack = inventory.removeItemNoUpdate(slot);
            if (!stack.isEmpty()) {
                emptied++;
                broken += throwOff(player, stack, side, rules);
            }
        }
        if (emptied == 0) {
            return 0;
        }
        inventory.setChanged();

        player.level().playSound(null, player, ModSounds.TUMBLE, SoundSource.PLAYERS, 1, 1);
        if (player.connection == null) {
            return emptied; // A fake player has nobody to tell.
        }
        player.sendOverlayMessage(broken > 0
                ? Component.translatable("message.longhaul.stumble_broken", broken)
                : Component.translatable("message.longhaul.stumble"));
        return emptied;
    }

    /**
     * One stack goes over the side of whoever carries it, and takes its knocks.
     *
     * @return how many of its items broke
     */
    public static int throwOff(Entity carrier, ItemStack stack, float side, LongHaulConfig.Stumble rules) {
        ServerLevel level = (ServerLevel) carrier.level();
        RandomSource random = carrier.getRandom();
        boolean overWater = Flotsam.overWater(carrier, side);
        int broken = 0;
        if (stack.is(FRAGILE) && !overWater) {
            for (int i = 0; i < stack.getCount(); i++) {
                broken += random.nextFloat() < rules.fragileBreakChance() ? 1 : 0;
            }
            stack.shrink(broken);
        }
        if (broken > 0) {
            SoundEvents.GLASS.breakSound().ifPresent(sound -> level.playSound(null, carrier, sound, carrier.getSoundSource(), 0.8F, 1));
        }
        Parcel.wear(stack, PARCEL_WEAR);
        ItemEntity item = stack.isEmpty() ? null : drop(carrier, stack);
        if (item == null) {
            return broken;
        }
        float yaw = carrier.getYRot() * Mth.DEG_TO_RAD;
        double power = 0.15 + random.nextFloat() * 0.15;
        double scatter = 0.08;
        item.setDeltaMovement(
                -Mth.cos(yaw) * side * power + (random.nextFloat() - 0.5) * scatter,
                0.2,
                -Mth.sin(yaw) * side * power + (random.nextFloat() - 0.5) * scatter);
        if (overWater) {
            Flotsam.mark(item);
        }
        level.addFreshEntity(item);
        return broken;
    }

    private static ItemEntity drop(Entity carrier, ItemStack stack) {
        if (carrier instanceof ServerPlayer player) {
            return player.createItemStackToDrop(stack, true, false);
        }
        ItemEntity item = new ItemEntity(carrier.level(), carrier.getX(), carrier.getY(0.8), carrier.getZ(), stack);
        item.setPickUpDelay(PICKUP_DELAY);
        return item;
    }
}
