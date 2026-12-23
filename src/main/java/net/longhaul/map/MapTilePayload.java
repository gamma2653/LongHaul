package net.longhaul.map;

import io.netty.buffer.ByteBuf;
import net.longhaul.LongHaul;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server to client: one tile of an {@link Atlas}, in packed map colours. 0 is unexplored. */
public record MapTilePayload(long key, byte[] colors) implements CustomPacketPayload {
    public static final Type<MapTilePayload> TYPE = new Type<>(LongHaul.id("map_tile"));
    public static final StreamCodec<ByteBuf, MapTilePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.LONG, MapTilePayload::key,
            ByteBufCodecs.byteArray(Atlas.TILE * Atlas.TILE), MapTilePayload::colors,
            MapTilePayload::new);

    @Override
    public Type<MapTilePayload> type() {
        return TYPE;
    }
}
