package net.longhaul.net;

import io.netty.buffer.ByteBuf;
import net.longhaul.LongHaul;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client to server: use something that is fitted to the worn frame. */
public record AttachmentPayload(Action action) implements CustomPacketPayload {
    public enum Action {
        BLOW, CRAFT, SMELT
    }

    public static final Type<AttachmentPayload> TYPE = new Type<>(LongHaul.id("attachment"));
    public static final StreamCodec<ByteBuf, AttachmentPayload> CODEC = ByteBufCodecs.VAR_INT.map(
            i -> new AttachmentPayload(Action.values()[Math.floorMod(i, Action.values().length)]), payload -> payload.action.ordinal());

    @Override
    public Type<AttachmentPayload> type() {
        return TYPE;
    }
}
