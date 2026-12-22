package net.longhaul.net;

import io.netty.buffer.ByteBuf;
import net.longhaul.LongHaul;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client to server: open my pack screen. */
public record OpenPackPayload() implements CustomPacketPayload {
    public static final Type<OpenPackPayload> TYPE = new Type<>(LongHaul.id("open_pack"));
    public static final StreamCodec<ByteBuf, OpenPackPayload> CODEC = StreamCodec.unit(new OpenPackPayload());

    @Override
    public Type<OpenPackPayload> type() {
        return TYPE;
    }
}
