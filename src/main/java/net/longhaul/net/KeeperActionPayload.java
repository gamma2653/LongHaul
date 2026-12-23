package net.longhaul.net;

import io.netty.buffer.ByteBuf;
import net.longhaul.LongHaul;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client to server: a button pressed on a keeper's screen. The server checks all of it. */
public record KeeperActionPayload(int outpost, Action action, int argument) implements CustomPacketPayload {
    public enum Action {
        /** Show me what you have. */
        OPEN,
        /** Leave things to be minded. The argument is {@link #FIRE} or {@link #GROUND}. */
        LEAVE,
        /** Collect what is ready of the job with this id. */
        COLLECT,
        /** Buy a lot of the good at this place in the list. */
        BUY,
        /** Collect what is ready of the job with this id, and take back the rest as it is. */
        TAKE_BACK,
        /** Hand over what the keeper asked for. The argument is how many requests are finished already. */
        HAND_IN
    }

    /** Ore and raw food. */
    public static final int FIRE = 0;
    /** Seeds. */
    public static final int GROUND = 1;

    public static final Type<KeeperActionPayload> TYPE = new Type<>(LongHaul.id("keeper_action"));
    public static final StreamCodec<ByteBuf, KeeperActionPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, KeeperActionPayload::outpost,
            ByteBufCodecs.VAR_INT.map(i -> Action.values()[Math.floorMod(i, Action.values().length)], Action::ordinal), KeeperActionPayload::action,
            ByteBufCodecs.VAR_INT, KeeperActionPayload::argument,
            KeeperActionPayload::new);

    @Override
    public Type<KeeperActionPayload> type() {
        return TYPE;
    }
}
