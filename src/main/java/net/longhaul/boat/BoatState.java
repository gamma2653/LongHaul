package net.longhaul.boat;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * What the server tells whoever is rowing about their boat. Kept in coarse steps, so that it changes rarely.
 * A boat without one is a vanilla boat.
 *
 * @param speedStep     hundredths of a boat's usual push
 * @param waterStep     water on board, in twentieths
 * @param roughnessStep tenths
 * @param frictionStep  thousandths
 */
public record BoatState(int speedStep, int waterStep, int roughnessStep, int frictionStep) {
    public static final StreamCodec<ByteBuf, BoatState> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, BoatState::speedStep,
            ByteBufCodecs.VAR_INT, BoatState::waterStep,
            ByteBufCodecs.VAR_INT, BoatState::roughnessStep,
            ByteBufCodecs.VAR_INT, BoatState::frictionStep,
            BoatState::new);

    public static BoatState of(float speed, float water, float roughness, float friction) {
        return new BoatState(Math.round(speed * 100), Math.round(water * 20), Math.round(roughness * 10), Math.round(friction * 1000));
    }

    public float speed() {
        return speedStep / 100F;
    }

    public float water() {
        return waterStep / 20F;
    }

    public float roughness() {
        return roughnessStep / 10F;
    }

    /** The most of its speed the boat may keep each tick on the ground. */
    public float friction() {
        return frictionStep / 1000F;
    }
}
