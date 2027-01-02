package net.longhaul.road;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Objects;
import net.longhaul.LongHaul;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server to client: what an outpost has to say to a player, and the business it can do with them.
 *
 * @param other for a story camp, what the camp is called. For a wayside camp, the keeper. For a village, empty
 * @param talk  what the conversation is about
 * @param stop  id of the {@link Stop} the talk is about, or empty
 * @param value depends on the talk: parcels missing, condition in percent, emeralds paid
 * @param limit blocks the player may place here, or -1
 * @param asks  whether the keeper is waiting for something the player could bring
 * @param raiders how many blocks along the offered way raiders wait, or 0
 * @param detour  how much more effort it takes to go round them
 * @param coming  what is on its way to any of the player's lockers, soonest first
 */
public record OutpostView(int outpost, String name, String other, Talk talk, String stop, int value, Land land,
                          List<Offer> offers, List<Target> targets, int lockerStacks, Route route, boolean asks,
                          int raiders, int detour, List<Coming> coming) implements CustomPacketPayload {
    public OutpostView(int outpost, String name, String other, Talk talk, String stop, int value, Land land,
                       List<Offer> offers, List<Target> targets, int lockerStacks, Route route) {
        this(outpost, name, other, talk, stop, value, land, offers, targets, lockerStacks, route, false, 0, 0, List.of());
    }

    public enum Talk {
        /** Here is the next delivery. */
        OFFER,
        /** There will be one once the way has been worked out. */
        SCOUTING,
        /** You already have mine: get going. */
        CARRYING,
        /** You brought some of it. */
        MISSING,
        DELIVERED,
        ORDER_MISSING,
        ORDER_DONE,
        AFTER,
        /** Story keepers further up the road, and villages. */
        STRANGER,
        VILLAGE,
        /** The keeper of a wayside camp. {@code value} says which greeting they use. */
        CAMP;

        static final Codec<Talk> CODEC = Codec.intRange(0, values().length - 1).xmap(i -> values()[i], Talk::ordinal);
    }

    public record Offer(List<Cargo> cargo, String reason, int to, String toName, int distance, int pay, int minutes, boolean raiders) {
        public Offer(List<Cargo> cargo, String reason, int to, String toName, int distance, int pay, int minutes) {
            this(cargo, reason, to, toName, distance, pay, minutes, false);
        }

        /** Tells an offer from others, also from those of another day. The same on client and server. */
        public int key() {
            return Objects.hash(cargo.stream().map(Cargo::name).toList(), Cargo.parcels(cargo), reason, to, distance, pay, minutes, raiders);
        }

        static final Codec<Offer> CODEC = RecordCodecBuilder.create(i -> i.group(
                Cargo.CODEC.listOf().fieldOf("cargo").forGetter(Offer::cargo),
                Codec.STRING.fieldOf("reason").forGetter(Offer::reason),
                Codec.INT.fieldOf("to").forGetter(Offer::to),
                Codec.STRING.fieldOf("to_name").forGetter(Offer::toName),
                Codec.INT.fieldOf("distance").forGetter(Offer::distance),
                Codec.INT.fieldOf("pay").forGetter(Offer::pay),
                Codec.INT.fieldOf("minutes").forGetter(Offer::minutes),
                Codec.BOOL.optionalFieldOf("raiders", false).forGetter(Offer::raiders)
        ).apply(i, Offer::new));
    }

    /** Somewhere the locker can be sent. */
    public record Target(int outpost, String name, int minutes) {
        static final Codec<Target> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("outpost").forGetter(Target::outpost),
                Codec.STRING.fieldOf("name").forGetter(Target::name),
                Codec.INT.fieldOf("minutes").forGetter(Target::minutes)
        ).apply(i, Target::new));
    }

    /**
     * A shipment on its way to a locker.
     *
     * @param minutes until it arrives, or 0 if it is there and the locker has no room
     */
    public record Coming(String toName, int stacks, int minutes) {
        static final Codec<Coming> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("to_name").forGetter(Coming::toName),
                Codec.INT.fieldOf("stacks").forGetter(Coming::stacks),
                Codec.INT.fieldOf("minutes").forGetter(Coming::minutes)
        ).apply(i, Coming::new));
    }

    /** Where the player stands with the people here. */
    public record Land(boolean linked, int standing, int tier, int used, int limit, int next) {
        static final Codec<Land> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.BOOL.fieldOf("linked").forGetter(Land::linked),
                Codec.INT.fieldOf("standing").forGetter(Land::standing),
                Codec.INT.fieldOf("tier").forGetter(Land::tier),
                Codec.INT.fieldOf("used").forGetter(Land::used),
                Codec.INT.fieldOf("limit").forGetter(Land::limit),
                Codec.INT.fieldOf("next").forGetter(Land::next)
        ).apply(i, Land::new));
    }

    private static final Codec<OutpostView> DATA = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("outpost").forGetter(OutpostView::outpost),
            Codec.STRING.fieldOf("name").forGetter(OutpostView::name),
            Codec.STRING.fieldOf("other").forGetter(OutpostView::other),
            Talk.CODEC.fieldOf("talk").forGetter(OutpostView::talk),
            Codec.STRING.fieldOf("stop").forGetter(OutpostView::stop),
            Codec.INT.fieldOf("value").forGetter(OutpostView::value),
            Land.CODEC.fieldOf("land").forGetter(OutpostView::land),
            Offer.CODEC.listOf().fieldOf("offers").forGetter(OutpostView::offers),
            Target.CODEC.listOf().fieldOf("targets").forGetter(OutpostView::targets),
            Codec.INT.fieldOf("locker").forGetter(OutpostView::lockerStacks),
            Route.CODEC.fieldOf("route").forGetter(OutpostView::route),
            Codec.BOOL.optionalFieldOf("asks", false).forGetter(OutpostView::asks),
            Codec.INT.optionalFieldOf("raiders", 0).forGetter(OutpostView::raiders),
            Codec.INT.optionalFieldOf("detour", 0).forGetter(OutpostView::detour),
            Coming.CODEC.listOf().optionalFieldOf("coming", List.of()).forGetter(OutpostView::coming)
    ).apply(i, OutpostView::new));

    public static final Type<OutpostView> TYPE = new Type<>(LongHaul.id("outpost"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OutpostView> CODEC = ByteBufCodecs.fromCodecTrusted(DATA).cast();

    @Override
    public Type<OutpostView> type() {
        return TYPE;
    }
}
