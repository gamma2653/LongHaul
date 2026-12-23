package net.longhaul.animal;

import java.util.ArrayList;
import java.util.List;
import net.longhaul.config.AnimalsConfig;
import net.longhaul.data.AnimalStats;
import net.longhaul.data.Settings;
import net.longhaul.data.TackStats;
import net.longhaul.mixin.AbstractHorseAccessor;
import net.longhaul.pack.PackLoad;
import net.longhaul.pack.PackSlots;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.equine.Llama;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * What an animal is carrying right now. Server only.
 *
 * <p>The items are in its vanilla chests, so nothing is lost without the mod. The three rows of slots are its left side, its
 * back and its right side.
 *
 * @param sides  weight on the left, on top and on the right
 * @param riders weight of riders with a load, and of their loads
 */
record Burden(List<List<ItemStack>> rows, float[] sides, float riders, float rating, TackStats tack, AnimalStats stats) {
    static final int LEFT = 0;
    static final int TOP = 1;
    static final int RIGHT = 2;
    static final int ROWS = 3;

    static Burden of(AbstractHorse animal, AnimalStats stats) {
        Settings settings = Settings.server();
        AnimalsConfig config = settings.config().animals();
        Container chests = chests(animal);
        List<List<ItemStack>> rows = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        float[] sides = new float[ROWS];
        for (int slot = 0; slot < chests.getContainerSize(); slot++) {
            ItemStack stack = chests.getItem(slot);
            if (!stack.isEmpty()) {
                int row = row(chests, slot);
                rows.get(row).add(stack);
                sides[row] += settings.weights().weigh(stack);
            }
        }
        float riders = 0;
        for (Entity passenger : animal.getPassengers()) {
            if (passenger instanceof Player rider && !PackSlots.isExempt(rider) && !PackLoad.of(rider).isEmpty()) {
                riders += PackLoad.of(rider).weight() + config.riderWeight();
            }
        }
        TackStats tack = Tack.stats(animal);
        float rating = (stats.rating() + (animal instanceof Llama llama ? stats.perStrength() * llama.getStrength() : 0)) * (1 + tack.rating());
        return new Burden(rows, sides, riders, AnimalSystem.isHungry(animal) ? rating * config.hungryRating() : rating, tack, stats);
    }

    static Container chests(AbstractHorse animal) {
        return ((AbstractHorseAccessor) animal).longhaul$inventory();
    }

    static int row(Container chests, int slot) {
        return Math.min(slot * ROWS / Math.max(1, chests.getContainerSize()), ROWS - 1);
    }

    int filled() {
        return rows.stream().mapToInt(List::size).sum();
    }

    float cargo() {
        return sides[LEFT] + sides[TOP] + sides[RIGHT];
    }

    float weight() {
        return cargo() + riders;
    }

    float ratio() {
        return weight() / rating;
    }

    float tilt(AnimalsConfig config) {
        return AnimalBalance.tilt(sides[LEFT], sides[TOP], sides[RIGHT], tack.evens(), config.lopsided());
    }

    float instability() {
        return AnimalBalance.instability(filled(), sides[LEFT], sides[TOP], sides[RIGHT], stats.stability() + tack.stability(), ratio());
    }

    float footing() {
        return 1 - (1 - stats.footing()) * (1 - tack.footing());
    }
}
