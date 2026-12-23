package net.longhaul.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;

/**
 * What something fitted to a pack frame does. Every field is optional.
 *
 * @param weight      what it weighs, on the frame or in a slot
 * @param extraHeight more slots to stack
 * @param light       light level at the carrier's head, 0 for none
 * @param covers      whether it keeps cargo dry
 * @param fallDamage  change in fall damage, -0.4 is 40% less
 * @param safeFall    how many more blocks a fall may be before it hurts
 * @param crafting    whether it opens a crafting grid
 * @param smeltTicks  how many ticks of walking it takes to smelt what a furnace does in 200, 0 if it doesn't smelt
 */
public record AttachmentStats(float weight, int extraHeight, int light, boolean covers, float fallDamage, float safeFall,
                              Optional<Boost> boost, boolean crafting, int smeltTicks) {
    public static final AttachmentStats NONE = new AttachmentStats(0, 0, 0, false, 0, 0, Optional.empty(), false, 0);

    /**
     * A push that costs a wind charge.
     *
     * @param strength speed forward, in blocks per tick
     * @param lift     speed upward
     * @param cooldown ticks before the next
     */
    public record Boost(float strength, float lift, int cooldown) {
        public static final Codec<Boost> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.floatRange(0, 5).optionalFieldOf("strength", 0.8F).forGetter(Boost::strength),
                Codec.floatRange(0, 5).optionalFieldOf("lift", 0.7F).forGetter(Boost::lift),
                Codec.intRange(0, 72_000).optionalFieldOf("cooldown", 60).forGetter(Boost::cooldown)
        ).apply(i, Boost::new));

        /** Share of the push that is left under a load: all of it with none, two thirds at the frame's rating. */
        public static float underLoad(float ratio) {
            return 1 / (1 + Math.max(0, ratio) / 2);
        }
    }

    public static final Codec<AttachmentStats> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.floatRange(0, 100_000).optionalFieldOf("weight", 0F).forGetter(AttachmentStats::weight),
            Codec.intRange(0, FrameStats.MAX_HEIGHT).optionalFieldOf("extra_height", 0).forGetter(AttachmentStats::extraHeight),
            Codec.intRange(0, 15).optionalFieldOf("light", 0).forGetter(AttachmentStats::light),
            Codec.BOOL.optionalFieldOf("covers", false).forGetter(AttachmentStats::covers),
            Codec.floatRange(-1, 10).optionalFieldOf("fall_damage", 0F).forGetter(AttachmentStats::fallDamage),
            Codec.floatRange(0, 1000).optionalFieldOf("safe_fall", 0F).forGetter(AttachmentStats::safeFall),
            Boost.CODEC.optionalFieldOf("boost").forGetter(AttachmentStats::boost),
            Codec.BOOL.optionalFieldOf("crafting", false).forGetter(AttachmentStats::crafting),
            Codec.intRange(0, 72_000).optionalFieldOf("smelt_ticks", 0).forGetter(AttachmentStats::smeltTicks)
    ).apply(i, AttachmentStats::new));

    /** Two attachments side by side. */
    public AttachmentStats and(AttachmentStats other) {
        return new AttachmentStats(weight + other.weight, extraHeight + other.extraHeight, Math.max(light, other.light), covers || other.covers,
                Math.max(-1, fallDamage + other.fallDamage), safeFall + other.safeFall, boost.or(other::boost), crafting || other.crafting,
                smeltTicks > 0 ? smeltTicks : other.smeltTicks);
    }
}
