package net.longhaul.config;

import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * Boats that carry weight. In the file {@code hull} and {@code sea} are written straight into the section.
 *
 * @param flotsamMinutes how long what falls into water stays afloat
 */
public record BoatsConfig(Hull hull, Sea sea, int flotsamMinutes, Crossing crossing) {
    /**
     * What a load does to a boat. Ratios are weight against the frame's rating.
     *
     * @param lightRatio     a load up to this costs no speed
     * @param ratedSpeed     share of a boat's speed left at the rating. 0.55 is about walking pace
     * @param minSpeed       share left at worst
     * @param fillSeconds    how long a boat at twice the rating takes to go down
     * @param drainSeconds   how long a full boat takes to drain once it's no longer overloaded
     * @param sinkDepth      blocks a full boat lies deeper
     * @param iceFriction    the most a loaded boat may slide. 0.9 is like water, ice is 0.98
     * @param speedTolerance how much faster than it should a boat may seem before the server puts it back
     */
    public record Hull(float lightRatio, float ratedSpeed, float minSpeed, int fillSeconds, int drainSeconds,
                       float sinkDepth, float iceFriction, float speedTolerance) {
        public static final Hull DEFAULT = new Hull(0.5F, 0.55F, 0.3F, 30, 60, 0.15F, 0.9F, 1.25F);
        static final MapCodec<Hull> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.floatRange(0, 0.95F).optionalFieldOf("light_ratio", DEFAULT.lightRatio).forGetter(Hull::lightRatio),
                Codec.floatRange(0.05F, 1).optionalFieldOf("rated_speed", DEFAULT.ratedSpeed).forGetter(Hull::ratedSpeed),
                Codec.floatRange(0.05F, 1).optionalFieldOf("min_speed", DEFAULT.minSpeed).forGetter(Hull::minSpeed),
                Codec.intRange(1, 86_400).optionalFieldOf("fill_seconds", DEFAULT.fillSeconds).forGetter(Hull::fillSeconds),
                Codec.intRange(1, 86_400).optionalFieldOf("drain_seconds", DEFAULT.drainSeconds).forGetter(Hull::drainSeconds),
                Codec.floatRange(0, 0.18F).optionalFieldOf("sink_depth", DEFAULT.sinkDepth).forGetter(Hull::sinkDepth),
                Codec.floatRange(0.1F, 1).optionalFieldOf("ice_friction", DEFAULT.iceFriction).forGetter(Hull::iceFriction),
                Codec.floatRange(1, 100).optionalFieldOf("speed_tolerance", DEFAULT.speedTolerance).forGetter(Hull::speedTolerance)
        ).apply(i, Hull::new));
    }

    /**
     * Waves and spray. Roughness runs from 0 to 1.
     *
     * @param nearShore      blocks from land where the water is still calm
     * @param farShore       blocks from land where waves are at their full height
     * @param openWaves      roughness out there in fair weather
     * @param rainWaves      added by rain
     * @param thunderWaves   added by thunder, on top of the rain
     * @param bankShove      how hard hitting the bank at full speed throws the load
     * @param sprayRoughness rougher water than this throws spray over the cargo
     * @param spraySeconds   seconds of spray for each bit of wear
     * @param sprayWear      points of condition fragile cargo loses each time
     */
    public record Sea(int nearShore, int farShore, float openWaves, float rainWaves, float thunderWaves, float bankShove,
                      float sprayRoughness, int spraySeconds, int sprayWear) {
        public static final Sea DEFAULT = new Sea(8, 48, 0.6F, 0.2F, 0.2F, 0.1F, 0.5F, 5, 1);
        static final MapCodec<Sea> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.intRange(0, 256).optionalFieldOf("near_shore", DEFAULT.nearShore).forGetter(Sea::nearShore),
                Codec.intRange(1, 256).optionalFieldOf("far_shore", DEFAULT.farShore).forGetter(Sea::farShore),
                Codec.floatRange(0, 1).optionalFieldOf("open_waves", DEFAULT.openWaves).forGetter(Sea::openWaves),
                Codec.floatRange(0, 1).optionalFieldOf("rain_waves", DEFAULT.rainWaves).forGetter(Sea::rainWaves),
                Codec.floatRange(0, 1).optionalFieldOf("thunder_waves", DEFAULT.thunderWaves).forGetter(Sea::thunderWaves),
                Codec.floatRange(0, 10).optionalFieldOf("bank_shove", DEFAULT.bankShove).forGetter(Sea::bankShove),
                Codec.floatRange(0, 1).optionalFieldOf("spray_roughness", DEFAULT.sprayRoughness).forGetter(Sea::sprayRoughness),
                Codec.intRange(1, 86_400).optionalFieldOf("spray_seconds", DEFAULT.spraySeconds).forGetter(Sea::spraySeconds),
                Codec.intRange(0, 100).optionalFieldOf("spray_wear", DEFAULT.sprayWear).forGetter(Sea::sprayWear)
        ).apply(i, Sea::new));
    }

    /**
     * How the road's planner rates water. Costs are against walking over flat ground.
     *
     * @param calmCost    a block of water next to land
     * @param openCost    a block of water {@code far_shore} from land
     * @param portageCost metres of walking that getting into or out of a boat is worth
     * @param minShare    the least part of a leg that's better done by boat
     * @param maxShare    the most of it, so that some carrying remains
     * @param shareWeight how much that matters when choosing where a leg goes
     */
    public record Crossing(float calmCost, float openCost, float portageCost, float minShare, float maxShare, float shareWeight) {
        public static final Crossing DEFAULT = new Crossing(0.6F, 2.5F, 24, 0.2F, 0.7F, 0.2F);
        static final Codec<Crossing> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.floatRange(0.1F, 100).optionalFieldOf("calm_cost", DEFAULT.calmCost).forGetter(Crossing::calmCost),
                Codec.floatRange(0.1F, 100).optionalFieldOf("open_cost", DEFAULT.openCost).forGetter(Crossing::openCost),
                Codec.floatRange(0, 10_000).optionalFieldOf("portage_cost", DEFAULT.portageCost).forGetter(Crossing::portageCost),
                Codec.floatRange(0, 1).optionalFieldOf("min_share", DEFAULT.minShare).forGetter(Crossing::minShare),
                Codec.floatRange(0, 1).optionalFieldOf("max_share", DEFAULT.maxShare).forGetter(Crossing::maxShare),
                Codec.floatRange(0, 10).optionalFieldOf("share_weight", DEFAULT.shareWeight).forGetter(Crossing::shareWeight)
        ).apply(i, Crossing::new));

        /** The least a block of any ground can cost. */
        public float cheapest() {
            return Math.min(1, Math.min(calmCost, openCost));
        }
    }

    public static final BoatsConfig DEFAULT = new BoatsConfig(Hull.DEFAULT, Sea.DEFAULT, 30, Crossing.DEFAULT);
    public static final Codec<BoatsConfig> CODEC = RecordCodecBuilder.create(i -> i.group(
            Hull.CODEC.forGetter(BoatsConfig::hull),
            Sea.CODEC.forGetter(BoatsConfig::sea),
            // An item's age is saved as a short, which leaves room for no more than this.
            Codec.intRange(5, 32).optionalFieldOf("flotsam_minutes", DEFAULT.flotsamMinutes).forGetter(BoatsConfig::flotsamMinutes),
            Crossing.CODEC.optionalFieldOf("route", DEFAULT.crossing).forGetter(BoatsConfig::crossing)
    ).apply(i, BoatsConfig::new));

    JsonObject write() {
        JsonObject json = new JsonObject();
        json.addProperty("light_ratio", hull.lightRatio);
        json.addProperty("rated_speed", hull.ratedSpeed);
        json.addProperty("min_speed", hull.minSpeed);
        json.addProperty("fill_seconds", hull.fillSeconds);
        json.addProperty("drain_seconds", hull.drainSeconds);
        json.addProperty("sink_depth", hull.sinkDepth);
        json.addProperty("ice_friction", hull.iceFriction);
        json.addProperty("speed_tolerance", hull.speedTolerance);
        json.addProperty("near_shore", sea.nearShore);
        json.addProperty("far_shore", sea.farShore);
        json.addProperty("open_waves", sea.openWaves);
        json.addProperty("rain_waves", sea.rainWaves);
        json.addProperty("thunder_waves", sea.thunderWaves);
        json.addProperty("bank_shove", sea.bankShove);
        json.addProperty("spray_roughness", sea.sprayRoughness);
        json.addProperty("spray_seconds", sea.spraySeconds);
        json.addProperty("spray_wear", sea.sprayWear);
        json.addProperty("flotsam_minutes", flotsamMinutes);
        JsonObject route = new JsonObject();
        route.addProperty("calm_cost", crossing.calmCost);
        route.addProperty("open_cost", crossing.openCost);
        route.addProperty("portage_cost", crossing.portageCost);
        route.addProperty("min_share", crossing.minShare);
        route.addProperty("max_share", crossing.maxShare);
        route.addProperty("share_weight", crossing.shareWeight);
        json.add("route", route);
        return json;
    }
}
