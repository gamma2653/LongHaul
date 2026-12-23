package net.longhaul.map;

import io.netty.buffer.ByteBuf;
import net.longhaul.LongHaul;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client to server: my map is open, send what is new. {@code all} asks for everything again. */
public record MapRequestPayload(boolean all) implements CustomPacketPayload {
    public static final Type<MapRequestPayload> TYPE = new Type<>(LongHaul.id("map_request"));
    public static final StreamCodec<ByteBuf, MapRequestPayload> CODEC = ByteBufCodecs.BOOL.map(MapRequestPayload::new, MapRequestPayload::all);

    @Override
    public Type<MapRequestPayload> type() {
        return TYPE;
    }
}
