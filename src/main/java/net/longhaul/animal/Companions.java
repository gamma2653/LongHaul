package net.longhaul.animal;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import net.longhaul.data.AnimalStats;
import net.longhaul.data.Settings;
import net.longhaul.road.Parcel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** The pack animals somebody has with them: what they carry counts as carried by that player at an outpost. */
public final class Companions {
    private static final double NEAR = 12;

    private Companions() {
    }

    /** Led or ridden by this player, or theirs and not in anybody else's hands. */
    private static boolean isWith(Player player, AbstractHorse animal, Optional<UUID> owner) {
        Entity holder = animal.getLeashHolder();
        if (animal.hasPassenger(player) || holder == player) {
            return true;
        }
        return !(holder instanceof Player) && animal.getPassengers().stream().noneMatch(Player.class::isInstance)
                && owner.filter(player.getUUID()::equals).isPresent();
    }

    private static List<AbstractHorse> near(Player player) {
        return player.level().getEntitiesOfClass(AbstractHorse.class, player.getBoundingBox().inflate(NEAR), a -> a.isAlive() && a.isTamed())
                .stream().sorted(Comparator.comparingDouble(a -> a.distanceToSqr(player))).toList();
    }

    /** Their chests, nearest first. */
    public static List<Container> chests(ServerPlayer player) {
        return with(player).stream().map(Burden::chests).toList();
    }

    static List<AbstractHorse> with(ServerPlayer player) {
        return near(player).stream().filter(a -> AnimalSystem.stats(a) != null && Burden.chests(a).getContainerSize() > 0
                && isWith(player, a, Optional.ofNullable(a.getOwnerReference()).map(EntityReference::getUUID))).toList();
    }

    /** Free slots on all of them. Asked on both sides, and a client goes by what it was last told. */
    public static int room(Player player) {
        if (player instanceof ServerPlayer serverPlayer) {
            int room = 0;
            for (Container chests : chests(serverPlayer)) {
                for (int slot = 0; slot < chests.getContainerSize(); slot++) {
                    room += chests.getItem(slot).isEmpty() ? 1 : 0;
                }
            }
            return room;
        }
        int room = 0;
        for (AbstractHorse animal : near(player)) {
            AnimalLoad load = animal.getAttached(AnimalSystem.LOAD);
            room += load != null && isWith(player, animal, load.owner()) ? load.free() : 0;
        }
        return room;
    }

    /** This player's parcels of a run that their animals carry, going by what clients are told of the loads. */
    public static List<Parcel> parcels(Player player, int run) {
        List<Parcel> out = new ArrayList<>();
        for (AbstractHorse animal : near(player)) {
            AnimalLoad load = animal.getAttached(AnimalSystem.LOAD);
            if (load != null && isWith(player, animal, load.owner())) {
                Stream.of(load.left(), load.top(), load.right()).flatMap(List::stream).map(Parcel::of)
                        .filter(p -> p != null && p.run() == run && p.owner().equals(player.getUUID())).forEach(out::add);
            }
        }
        return out;
    }

    /** Ties something onto the nearest animal with room, on its lighter side. False if there is none. */
    public static boolean load(ServerPlayer player, ItemStack stack) {
        for (AbstractHorse animal : with(player)) {
            int slot = freeSlot(animal);
            if (slot >= 0) {
                Burden.chests(animal).setItem(slot, stack);
                AnimalSystem.publish(animal);
                return true;
            }
        }
        return false;
    }

    private static int freeSlot(AbstractHorse animal) {
        AnimalStats stats = Settings.server().animal(animal.getType());
        float[] sides = Burden.of(animal, stats).sides();
        boolean leftFirst = sides[Burden.LEFT] <= sides[Burden.RIGHT];
        Container chests = Burden.chests(animal);
        for (int row : new int[] {leftFirst ? Burden.LEFT : Burden.RIGHT, leftFirst ? Burden.RIGHT : Burden.LEFT, Burden.TOP}) {
            for (int slot = 0; slot < chests.getContainerSize(); slot++) {
                if (Burden.row(chests, slot) == row && chests.getItem(slot).isEmpty()) {
                    return slot;
                }
            }
        }
        return -1;
    }
}
