package net.longhaul.net;

import io.netty.buffer.ByteBuf;
import net.longhaul.LongHaul;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client to server: a button pressed at an outpost, in the journal, or the thank-you key. The server checks all of it. */
public record OutpostActionPayload(int outpost, Action action, int argument) implements CustomPacketPayload {
    public enum Action {
        TALK, ACCEPT, REPLACE, TAKE_ORDER, DROP_ORDER, OPEN_LOCKER, SEND_LOCKER, THANK
    }

    public static final Type<OutpostActionPayload> TYPE = new Type<>(LongHaul.id("outpost_action"));
    public static final StreamCodec<ByteBuf, OutpostActionPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, OutpostActionPayload::outpost,
            ByteBufCodecs.VAR_INT.map(i -> Action.values()[Math.floorMod(i, Action.values().length)], Action::ordinal), OutpostActionPayload::action,
            ByteBufCodecs.VAR_INT, OutpostActionPayload::argument,
            OutpostActionPayload::new);

    @Override
    public Type<OutpostActionPayload> type() {
        return TYPE;
    }
}
