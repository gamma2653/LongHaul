package net.longhaul.animal;

import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Taking things off a pack animal. */
public final class Robbery {
    private Robbery() {
    }

    /** The animals somebody has with them that carry anything. */
    public static List<AbstractHorse> loaded(ServerPlayer player) {
        return Companions.with(player).stream().filter(a -> stacks(a) > 0).toList();
    }

    public static int stacks(AbstractHorse animal) {
        return Burden.of(animal, AnimalSystem.stats(animal)).filled();
    }

    public static float weight(AbstractHorse animal) {
        return AnimalSystem.cargo(animal);
    }

    public static boolean has(AbstractHorse animal, TagKey<Item> except) {
        return slot(animal, except) >= 0;
    }

    /**
     * Takes one stack, from the heavier side if there is anything on it. It can even be better balanced afterwards.
     *
     * @param except what to leave, or null
     */
    public static ItemStack take(AbstractHorse animal, TagKey<Item> except) {
        int slot = slot(animal, except);
        if (slot < 0) {
            return ItemStack.EMPTY;
        }
        Container chests = Burden.chests(animal);
        ItemStack stack = chests.removeItemNoUpdate(slot);
        chests.setChanged();
        AnimalSystem.publish(animal);
        return stack;
    }

    private static int slot(AbstractHorse animal, TagKey<Item> except) {
        float[] sides = Burden.of(animal, AnimalSystem.stats(animal)).sides();
        boolean left = sides[Burden.LEFT] >= sides[Burden.RIGHT];
        Container chests = Burden.chests(animal);
        for (int row : new int[] {left ? Burden.LEFT : Burden.RIGHT, Burden.TOP, left ? Burden.RIGHT : Burden.LEFT}) {
            for (int slot = chests.getContainerSize() - 1; slot >= 0; slot--) {
                ItemStack stack = chests.getItem(slot);
                if (Burden.row(chests, slot) == row && !stack.isEmpty() && (except == null || !stack.is(except))) {
                    return slot;
                }
            }
        }
        return -1;
    }
}
