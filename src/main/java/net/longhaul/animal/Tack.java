package net.longhaul.animal;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.longhaul.LongHaul;
import net.longhaul.data.Settings;
import net.longhaul.data.TackStats;
import net.longhaul.road.Deliveries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.animal.equine.AbstractChestedHorse;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** What a pack animal wears besides its chests. Put on by hand, taken off with shears, and dropped when the animal dies. */
public final class Tack {
    private static final AttachmentType<List<ItemStack>> WORN = AttachmentRegistry.create(LongHaul.id("tack"),
            b -> b.persistent(ItemStack.CODEC.listOf()));

    private Tack() {
    }

    static void init() {
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (!(entity instanceof AbstractChestedHorse animal) || player.isSpectator()) {
                return InteractionResult.PASS;
            }
            ItemStack held = player.getItemInHand(hand);
            Settings settings = Settings.of(player);
            if (settings.isTack(held) && animal.isTamed() && !animal.isBaby() && settings.animal(animal.getType()) != null) {
                if (player instanceof ServerPlayer serverPlayer) {
                    ItemStack one = held.copyWithCount(1);
                    held.consume(1, player);
                    ItemStack old = put(animal, one);
                    if (!old.isEmpty()) {
                        Deliveries.give(serverPlayer, old);
                    }
                    level.playSound(null, animal, SoundEvents.HORSE_SADDLE.value(), SoundSource.NEUTRAL, 0.6F, 1);
                    AnimalSystem.publish(animal);
                }
                return InteractionResult.SUCCESS;
            }
            if (held.is(Items.SHEARS) && isWorn(animal)) {
                if (player instanceof ServerPlayer serverPlayer) {
                    List<ItemStack> worn = new ArrayList<>(of(animal));
                    ItemStack off = worn.removeLast();
                    set(animal, worn);
                    Deliveries.give(serverPlayer, off);
                    level.playSound(null, animal, SoundEvents.SHEARS_SNIP, SoundSource.NEUTRAL, 0.8F, 1);
                    AnimalSystem.publish(animal);
                }
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof AbstractHorse animal && animal.level() instanceof ServerLevel level) {
                of(animal).forEach(stack -> animal.spawnAtLocation(level, stack));
                set(animal, List.of());
            }
        });
    }

    /** Clients only know what they are shown. */
    private static boolean isWorn(AbstractHorse animal) {
        if (!animal.level().isClientSide()) {
            return !of(animal).isEmpty();
        }
        AnimalLoad load = animal.getAttached(AnimalSystem.LOAD);
        return load != null && !load.tack().isEmpty();
    }

    /** Server only. These are the live stacks. */
    static List<ItemStack> of(AbstractHorse animal) {
        return animal.getAttachedOrElse(WORN, List.of());
    }

    static void set(AbstractHorse animal, List<ItemStack> worn) {
        if (worn.isEmpty()) {
            animal.removeAttached(WORN);
        } else {
            animal.setAttached(WORN, List.copyOf(worn));
        }
    }

    /** Puts one piece on. Returns what was in its place. */
    public static ItemStack put(AbstractHorse animal, ItemStack piece) {
        Settings settings = Settings.server();
        TackStats.Place place = settings.tack(piece.getItem()).place();
        List<ItemStack> worn = new ArrayList<>(of(animal));
        ItemStack old = worn.stream().filter(s -> settings.tack(s.getItem()).place() == place).findFirst().orElse(ItemStack.EMPTY);
        worn.remove(old);
        worn.add(piece);
        set(animal, worn);
        return old;
    }

    /** What everything an animal wears does together. */
    static TackStats stats(AbstractHorse animal) {
        TackStats all = TackStats.NONE;
        for (ItemStack stack : of(animal)) {
            all = all.and(Settings.server().tack(stack.getItem()));
        }
        return all;
    }
}
