package net.longhaul.road;

import java.util.List;
import java.util.Optional;
import net.longhaul.data.FrameStats;
import net.longhaul.data.Settings;
import net.longhaul.pack.PackLoad;
import net.longhaul.pack.PackSlots;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;

/**
 * What taking on a delivery would mean for a carrier. The keeper's screen shows it and the server decides by it, so they
 * always agree.
 *
 * @param needed pack slots the parcels take
 * @param free   pack slots there are for them
 * @param load   weight of the parcels
 * @param total  weight on the back with them
 * @param rating what the frame is built for
 */
public record LoadCheck(int needed, int free, float load, float total, float rating) {
    /** @param gifts what comes with the delivery: a frame among them is put on first if none is worn */
    public static LoadCheck of(Player player, List<Cargo> cargo, List<Stop.Reward> gifts) {
        Settings settings = Settings.of(player);
        PackLoad now = PackLoad.of(player);
        Optional<FrameStats> gift = player.getItemBySlot(EquipmentSlot.CHEST).isEmpty() ? giftFrame(settings, gifts) : Optional.empty();
        FrameStats frame = gift.map(f -> Journey.practised(player, f)).orElse(now.frame());
        int capacity = gift.map(f -> PackSlots.capacity(player, f)).orElse(PackSlots.capacity(player));
        return of(cargo, capacity, now.height(), now.weight(), frame.rating());
    }

    static LoadCheck of(List<Cargo> cargo, int capacity, int height, float weight, float rating) {
        float load = Cargo.weight(cargo);
        return new LoadCheck(Cargo.parcels(cargo), Math.max(0, capacity - height), load, weight + load, rating);
    }

    /** The frame that would be put on: the first among the gifts. */
    static Optional<FrameStats> giftFrame(Settings settings, List<Stop.Reward> gifts) {
        return gifts.stream().map(gift -> settings.frames().get(gift.item())).filter(java.util.Objects::nonNull).findFirst();
    }

    public boolean fits() {
        return needed <= free;
    }

    /** Weight against the frame's rating with the load on. Over 1 is overloaded. */
    public float ratio() {
        return total / rating;
    }

    public boolean overloads() {
        return ratio() > 1;
    }
}
