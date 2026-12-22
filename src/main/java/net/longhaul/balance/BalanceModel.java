package net.longhaul.balance;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * The balance simulation, free of any game classes so it can be tested by itself.
 *
 * <p>The load behaves like an upside-down pendulum. Balance runs from -1 (falling left) to +1 (falling right).
 * A tall, top-heavy load feeds its own lean ({@code topple}); ground friction and a good frame hold small leans
 * ({@code grip}). One step is one game tick.
 */
public final class BalanceModel {
    private BalanceModel() {
    }

    public record Params(float topple, float grip, float steady, float damping, float slope, float turn,
                         float sway, float water, float lean, float hit, float autoSteady) {
        public static final Params DEFAULT = new Params(
                0.012F, 0.006F, 0.03F, 0.15F, 0.012F, 0.02F, 0.004F, 0.006F, 0.02F, 0.03F, 1F);

        public static final Codec<Params> CODEC = RecordCodecBuilder.create(i -> i.group(
                field("topple", DEFAULT.topple).forGetter(Params::topple),
                field("grip", DEFAULT.grip).forGetter(Params::grip),
                field("steady", DEFAULT.steady).forGetter(Params::steady),
                field("damping", DEFAULT.damping).forGetter(Params::damping),
                field("slope", DEFAULT.slope).forGetter(Params::slope),
                field("turn", DEFAULT.turn).forGetter(Params::turn),
                field("sway", DEFAULT.sway).forGetter(Params::sway),
                field("water", DEFAULT.water).forGetter(Params::water),
                field("lean", DEFAULT.lean).forGetter(Params::lean),
                field("hit", DEFAULT.hit).forGetter(Params::hit),
                field("auto_steady", DEFAULT.autoSteady).forGetter(Params::autoSteady)
        ).apply(i, Params::new));

        private static com.mojang.serialization.MapCodec<Float> field(String name, float fallback) {
            return Codec.floatRange(0, 10).optionalFieldOf(name, fallback);
        }
    }

    /**
     * One tick of outside influence.
     *
     * @param instability how badly the load wants to fall, see {@link #instability}
     * @param slope       sideways slope, 1 for 45 degrees, positive when the ground drops to the right
     * @param speed       horizontal blocks per tick
     * @param turn        degrees turned this tick, positive to the right
     * @param water       0 on land to 1 in moving water
     * @param lean        -1 left, 0 none, +1 right
     * @param noise       slow random drift, -1 to 1
     * @param autoSteady  self-righting from a powered frame
     */
    public record Input(float instability, float slope, float speed, float turn, float water,
                        int lean, float noise, float autoSteady) {
    }

    public static final class State {
        public float balance;
        public float velocity;

        public void reset() {
            balance = 0;
            velocity = 0;
        }

        public boolean fallen() {
            return Math.abs(balance) >= 1;
        }
    }

    private static final float WALK_SPEED = 0.216F;
    private static final float STILL = 0.01F;

    public static void step(State s, Input in, Params p) {
        float pace = Math.min(in.speed / WALK_SPEED, 1.5F);
        boolean still = in.speed < STILL && in.water == 0;

        float force = s.balance * (p.topple * in.instability - p.grip);
        // A slope pulls even when standing, but walking across it is what throws you.
        force += in.slope * p.slope * in.instability * (still ? 0.25F : 0.4F + 0.6F * pace);
        // Turning right swings the load out to the left.
        force -= clamp(in.turn / 45F, 1) * pace * p.turn * in.instability;
        force += in.noise * p.sway * pace * in.instability;
        force += in.noise * p.water * in.water * (0.5F + in.instability);
        force += in.lean * p.lean;
        force -= s.balance * in.autoSteady * p.autoSteady;
        if (still) {
            force -= s.balance * p.steady;
        }

        s.velocity += force - s.velocity * p.damping;
        s.balance = clamp(s.balance + s.velocity, 1);
    }

    /**
     * How unstable a load is. 0 is no load; about 0.5 is where a load stops righting itself on flat ground
     * with default settings.
     *
     * @param height     occupied slots
     * @param centre     centre of mass, 0 at the bottom of the load to 1 at the top
     * @param stability  the frame's stability
     * @param weightLoad weight divided by the frame's rating
     */
    public static float instability(int height, float centre, float stability, float weightLoad) {
        if (height == 0) {
            return 0;
        }
        float tall = height / 10F;
        float topHeavy = 0.4F + 1.2F * centre;
        float frame = 1.3F - stability;
        float weight = 0.5F + 0.5F * Math.min(weightLoad, 1.5F);
        return Math.min(tall * topHeavy * frame * weight, 1.5F);
    }

    private static float clamp(float v, float limit) {
        return Math.max(-limit, Math.min(limit, v));
    }
}
