package net.longhaul.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * What a pack frame can take.
 *
 * @param height     how many slots it stacks
 * @param rating     the weight it is built for
 * @param stability  0 (none) to 1 (a rock)
 * @param autoSteady strength of powered self-righting, 0 for none
 * @param attachments how many attachments fit on it
 */
public record FrameStats(int height, float rating, float stability, float autoSteady, int attachments) {
    public static final int MAX_HEIGHT = 27;
    public static final int MAX_ATTACHMENTS = 2;

    public static final Codec<FrameStats> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(0, MAX_HEIGHT).fieldOf("height").forGetter(FrameStats::height),
            Codec.floatRange(1, 1_000_000).fieldOf("rating").forGetter(FrameStats::rating),
            Codec.floatRange(0, 1).fieldOf("stability").forGetter(FrameStats::stability),
            Codec.floatRange(0, 1).optionalFieldOf("auto_steady", 0F).forGetter(FrameStats::autoSteady),
            Codec.intRange(0, MAX_ATTACHMENTS).optionalFieldOf("attachments", 1).forGetter(FrameStats::attachments)
    ).apply(i, FrameStats::new));

    public FrameStats(int height, float rating, float stability, float autoSteady) {
        this(height, rating, stability, autoSteady, 1);
    }
}
