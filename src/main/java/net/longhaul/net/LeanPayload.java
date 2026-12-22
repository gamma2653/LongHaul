package net.longhaul.net;

import io.netty.buffer.ByteBuf;
import net.longhaul.LongHaul;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client to server: which way the player is leaning now. -1 left, 0 upright, +1 right. */
public record LeanPayload(int direction) implements CustomPacketPayload {
    public static final Type<LeanPayload> TYPE = new Type<>(LongHaul.id("lean"));
    public static final StreamCodec<ByteBuf, LeanPayload> CODEC =
            ByteBufCodecs.VAR_INT.map(LeanPayload::new, LeanPayload::direction);

    @Override
    public Type<LeanPayload> type() {
        return TYPE;
    }
}
