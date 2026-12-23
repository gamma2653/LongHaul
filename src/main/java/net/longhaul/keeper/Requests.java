package net.longhaul.keeper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import net.longhaul.camp.Lands;
import net.longhaul.config.Keepers;
import net.longhaul.data.Settings;
import net.longhaul.road.Deliveries;
import net.longhaul.road.Journey;
import net.longhaul.road.Outposts;
import net.longhaul.road.Outposts.Outpost;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Things that some keepers ask for, one after another, and pay for with attachments and with work on their camp. */
public final class Requests {
    private static volatile List<Request> all = List.of();

    /**
     * How far a player is with a keeper's requests.
     *
     * @param open what the keeper wants now, if anything
     * @param done how many of them are finished
     * @param all  how many there are. 0 for a keeper who doesn't ask
     */
    public record Progress(Optional<Request> open, int done, int all) {
        static final Progress NONE = new Progress(Optional.empty(), 0, 0);
    }

    /**
     * A request that was finished just now.
     *
     * @param grew whether the camp grows for it
     */
    public record Finished(Request request, boolean grew) {
        /** The keeper's words. They don't promise anything to a camp that has nothing left to grow. */
        public String thanks() {
            return request.key(request.pay().camp() && !grew ? "thanks_grown" : "thanks");
        }
    }

    private Requests() {
    }

    /** Every request there is, by id. */
    public static List<Request> all() {
        return all;
    }

    static void set(List<Request> requests) {
        all = requests;
    }

    // Who asks for what

    private static long seed(Outpost here) {
        return here.pos().asLong();
    }

    /** Random starts out much alike for seeds that are near each other, as positions are. */
    private static Random random(long seed, int use) {
        long mixed = (seed + use) * 0x9E3779B97F4A7C15L;
        mixed = (mixed ^ mixed >>> 32) * 0xD6E8FEB86659FD93L;
        return new Random(mixed ^ mixed >>> 32);
    }

    /** Whether the keeper of a wayside camp is one who asks. It depends on where the camp is, so it never changes. */
    static boolean asks(long seed, float share) {
        return random(seed, 1).nextFloat() < share;
    }

    /**
     * What one keeper asks for, in order. Camp upgrades and attachments take turns, as far as possible with a different kind of
     * errand each time. What needs a grown camp comes last, so growing never changes which request is open.
     */
    static List<Request> sequence(List<Request> from, String land, long seed, int length) {
        Random random = random(seed, 2);
        List<Request> pool = new ArrayList<>(from.stream().filter(r -> r.lands().isEmpty() || r.lands().contains(land))
                .sorted(Comparator.comparing(Request::id)).toList());
        Collections.shuffle(pool, random);
        boolean camp = random.nextBoolean();
        List<Request> out = new ArrayList<>();
        while (out.size() < length && !pool.isEmpty()) {
            boolean wanted = camp;
            boolean early = out.size() < 2;
            Request.Kind last = out.isEmpty() ? null : out.getLast().kind();
            // The first of the best ones: the right pay counts most, then that the first two can be asked at once, then variety.
            Request next = Collections.min(pool, Comparator.comparing((Request r) -> r.pay().camp() != wanted)
                    .thenComparing(r -> early && r.stage() > 0).thenComparing(r -> r.kind() == last));
            pool.remove(next);
            out.add(next);
            camp = !camp;
        }
        out.sort(Comparator.comparingInt(Request::stage));
        return List.copyOf(out);
    }

    /** All that this keeper will ever ask for. Empty if they don't ask. */
    public static List<Request> of(Outpost here) {
        Keepers config = Settings.server().config().keepers();
        if (here.isVillage() || !here.isStation() && !asks(seed(here), config.asking())) {
            return List.of();
        }
        return sequence(all, Lands.byId(here.land()).id(), seed(here), config.requests());
    }

    /** Keepers on the story road only ask people who have brought them their delivery. */
    private static boolean knows(ServerPlayer player, Outpost here) {
        if (!here.isStation()) {
            return true;
        }
        int index = Settings.server().road().stream().map(net.longhaul.road.Stop::id).toList().indexOf(here.stop);
        return index > 0 && index <= Journey.of(player).done().size();
    }

    public static Progress progress(ServerPlayer player, Outpost here) {
        List<Request> asked = knows(player, here) ? of(here) : List.of();
        if (asked.isEmpty()) {
            return Progress.NONE;
        }
        List<String> done = KeeperStore.get(player.level().getServer()).requests(here.id, player.getUUID());
        List<Request> left = asked.stream().filter(r -> !done.contains(r.id())).toList();
        return new Progress(left.stream().filter(r -> r.stage() <= here.stage()).findFirst(), asked.size() - left.size(), asked.size());
    }

    // Handing in

    /**
     * Hands over what the open request is for, and pays.
     *
     * @param step how many requests the player thinks are done, so that a second click doesn't pay for the next one
     * @return what was finished, or null if nothing happened
     */
    public static Finished handIn(ServerPlayer player, Outpost here, int step) {
        Progress progress = progress(player, here);
        Request request = progress.open().orElse(null);
        if (request == null || step != progress.done() || request.carried(player) < request.count()) {
            return null;
        }
        request.take(player);
        UUID who = player.getUUID();
        KeeperStore.get(player.level().getServer()).addRequest(here.id, who, request.id());

        Request.Pay pay = request.pay();
        boolean grows = pay.camp() && Outposts.get(player.level().getServer()).promote(here);
        if (!grows) {
            pay.attachment().ifPresent(item -> Deliveries.give(player, new ItemStack(BuiltInRegistries.ITEM.getValue(item))));
        }
        if (pay.emeralds() > 0) {
            Deliveries.give(player, new ItemStack(Items.EMERALD, pay.emeralds()));
        }
        player.giveExperiencePoints(pay.xp());
        Journey.of(player).addStanding(here.id, pay.standing()).save(player);
        Deliveries.award(player, "request");
        player.level().playSound(null, player, SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8F, 1);
        return new Finished(request, grows);
    }
}
