package net.longhaul.road;

import java.util.List;
import java.util.Optional;
import net.longhaul.animal.Companions;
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
 * @param free   slots there are for them, in the pack and on animals
 * @param aside  how many of the parcels animals would take, because the pack is full
 * @param load   weight of the parcels that go on the back
 * @param total  weight on the back with them
 * @param rating what the frame is built for
 */
public record LoadCheck(int needed, int free, int aside, float load, float total, float rating) {
    /** @param gifts what comes with the delivery: a frame among them is put on first if none is worn */
    public static LoadCheck of(Player player, List<Cargo> cargo, List<Stop.Reward> gifts) {
        Settings settings = Settings.of(player);
        PackLoad now = PackLoad.of(player);
        Optional<FrameStats> gift = player.getItemBySlot(EquipmentSlot.CHEST).isEmpty() ? giftFrame(settings, gifts) : Optional.empty();
        FrameStats frame = gift.map(f -> Journey.practised(player, f)).orElse(now.frame());
        int capacity = gift.map(f -> PackSlots.capacity(player, f)).orElse(PackSlots.capacity(player));
        return of(cargo, capacity, now.height(), now.weight(), frame.rating(), Companions.room(player));
    }

    static LoadCheck of(List<Cargo> cargo, int capacity, int height, float weight, float rating) {
        return of(cargo, capacity, height, weight, rating, 0);
    }

    /** @param animals free slots on animals. The pack is filled first, as {@link Parcel#load} does */
    static LoadCheck of(List<Cargo> cargo, int capacity, int height, float weight, float rating, int animals) {
        int needed = Cargo.parcels(cargo);
        int pack = Math.max(0, capacity - height);
        int aside = Math.clamp(needed - pack, 0, animals);
        float load = Cargo.weight(cargo);
        int left = aside;
        // The last parcels are the ones that no longer fit.
        for (int i = cargo.size() - 1; i >= 0 && left > 0; i--) {
            int off = Math.min(left, cargo.get(i).count());
            load -= off * cargo.get(i).weight();
            left -= off;
        }
        return new LoadCheck(needed, pack + animals, aside, load, weight + load, rating);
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
