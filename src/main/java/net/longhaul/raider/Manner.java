package net.longhaul.raider;

import java.util.Locale;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

/**
 * How a raider carries themselves, for players to see.
 *
 * @param since   the game time from which they do
 * @param line    what they are saying
 * @param carries a picture of what they have on their back
 */
public record Manner(Mood mood, long since, Optional<Component> line, ItemStack carries) {
    public enum Mood {
        /** Arms crossed by the fire. */
        IDLE,
        /** They've seen you, and their heads follow you. */
        WATCHING,
        /** The one who comes up to you, leaning in. */
        THREATENING,
        /** Those behind them. */
        LOOMING,
        /** You paid: a nod. */
        NODDING,
        /** You didn't: nobody moves. */
        STILL,
        CHASING,
        /** With your things on their back. */
        RUNNING,
        CELEBRATING
    }

    /** What they say. Each has as many versions in the language file, numbered from 1. */
    public enum Line {
        WATCH(4), NOTHING(3), THREAT(5), PAID(3), REFUSED(3), LEAVE(3), JUNK(3), GLOAT(4), PRICE(2), BROKE(2), THIEF(2), ROBBED(3);

        final int versions;

        Line(int versions) {
            this.versions = versions;
        }

        String key(int version) {
            return "raider.longhaul." + name().toLowerCase(Locale.ROOT) + "." + (version + 1);
        }
    }

    static final Manner PLAIN = new Manner(Mood.IDLE, 0, Optional.empty(), ItemStack.EMPTY);
    public static final StreamCodec<RegistryFriendlyByteBuf, Manner> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT.map(i -> Mood.values()[i], Mood::ordinal), Manner::mood,
            ByteBufCodecs.VAR_LONG, Manner::since,
            ComponentSerialization.OPTIONAL_STREAM_CODEC, Manner::line,
            ItemStack.OPTIONAL_STREAM_CODEC, Manner::carries,
            Manner::new);

    Manner in(Mood newMood, long now) {
        return newMood == mood ? this : new Manner(newMood, now, line, carries);
    }

    Manner saying(Component newLine) {
        return new Manner(mood, since, Optional.ofNullable(newLine), carries);
    }

    Manner carrying(ItemStack load) {
        return new Manner(mood, since, line, load);
    }
}
