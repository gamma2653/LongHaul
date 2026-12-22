package net.longhaul.net;

import io.netty.buffer.ByteBuf;
import net.longhaul.LongHaul;
import net.longhaul.data.Settings;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server to client: the rules in force, on join and after every data reload. */
public record SettingsPayload(Settings settings) implements CustomPacketPayload {
    public static final Type<SettingsPayload> TYPE = new Type<>(LongHaul.id("settings"));
    public static final StreamCodec<ByteBuf, SettingsPayload> CODEC =
            ByteBufCodecs.fromCodecTrusted(Settings.CODEC).map(SettingsPayload::new, SettingsPayload::settings);

    @Override
    public Type<SettingsPayload> type() {
        return TYPE;
    }
}
