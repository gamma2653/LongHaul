package net.longhaul.config;

import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * What keepers do for travellers.
 *
 * @param jobs        how many stacks a keeper minds for one player at a time
 * @param smeltTicks  game time it takes to smelt one item
 * @param cookTicks   game time it takes to cook one item
 * @param smokerSpeed how many times faster cooking is once a camp has grown
 * @param needsLink   whether a keeper only minds things for people who have carried something to or from the camp
 * @param asking      how many of the keepers off the story road ask for things. 0.5 is every other one
 * @param requests    how many things a keeper asks for, one after another
 */
public record Keepers(int jobs, int smeltTicks, int cookTicks, float smokerSpeed, boolean needsLink, float asking, int requests) {
    public static final Keepers DEFAULT = new Keepers(3, 200, 200, 2, true, 0.67F, 6);
    public static final Codec<Keepers> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(0, 27).optionalFieldOf("jobs", DEFAULT.jobs).forGetter(Keepers::jobs),
            Codec.intRange(1, 1_000_000).optionalFieldOf("smelt_ticks", DEFAULT.smeltTicks).forGetter(Keepers::smeltTicks),
            Codec.intRange(1, 1_000_000).optionalFieldOf("cook_ticks", DEFAULT.cookTicks).forGetter(Keepers::cookTicks),
            Codec.floatRange(0.01F, 1000).optionalFieldOf("smoker_speed", DEFAULT.smokerSpeed).forGetter(Keepers::smokerSpeed),
            Codec.BOOL.optionalFieldOf("needs_link", DEFAULT.needsLink).forGetter(Keepers::needsLink),
            Codec.floatRange(0, 1).optionalFieldOf("asking", DEFAULT.asking).forGetter(Keepers::asking),
            Codec.intRange(0, 1000).optionalFieldOf("requests", DEFAULT.requests).forGetter(Keepers::requests)
    ).apply(i, Keepers::new));

    public Keepers(int jobs, int smeltTicks, int cookTicks, float smokerSpeed, boolean needsLink) {
        this(jobs, smeltTicks, cookTicks, smokerSpeed, needsLink, DEFAULT.asking, DEFAULT.requests);
    }

    /** Spelled out for a new config file. See {@link ConfigTemplate}. */
    JsonObject template() {
        JsonObject o = new JsonObject();
        o.addProperty("jobs", jobs);
        o.addProperty("smelt_ticks", smeltTicks);
        o.addProperty("cook_ticks", cookTicks);
        o.addProperty("smoker_speed", smokerSpeed);
        o.addProperty("needs_link", needsLink);
        o.addProperty("asking", asking);
        o.addProperty("requests", requests);
        return o;
    }
}
