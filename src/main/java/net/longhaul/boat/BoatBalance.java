package net.longhaul.boat;

import net.longhaul.balance.BalanceModel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.Vec3;

/**
 * What a boat does to the balance of someone sitting in it. One of these follows each carrier.
 *
 * <p>The boat's moves come from the rower's client and don't arrive evenly, so speed is taken over a few ticks.
 */
public final class BoatBalance {
    private static final int SPAN = 5;
    /** Slower than this, in blocks per tick, a bank is only a nudge. */
    private static final float KNOCK = 0.1F;
    /** Coasting without oars keeps 0.59 of the speed over the span, so this is a real stop. */
    private static final float STOPPED = 0.35F;
    /** Further than this in one tick, in blocks, a boat was put somewhere else and didn't row there. */
    private static final double TELEPORT = 2;

    private final Vec3[] trail = new Vec3[2 * SPAN + 1];
    private int boatId = -1;
    private int length;
    private float yaw;
    private float turn;

    /** Call every tick, with null when not in a boat. */
    public void track(AbstractBoat boat) {
        if (boat == null) {
            boatId = -1;
            return;
        }
        if (boat.getId() != boatId || boat.position().distanceToSqr(trail[0]) > TELEPORT * TELEPORT) {
            boatId = boat.getId();
            length = 0;
            yaw = boat.getYRot();
        }
        turn = Mth.wrapDegrees(boat.getYRot() - yaw);
        yaw = boat.getYRot();
        System.arraycopy(trail, 0, trail, 1, trail.length - 1);
        trail[0] = boat.position();
        length = Math.min(length + 1, trail.length);
    }

    /** Blocks per tick between two points of the trail, counted back from now. */
    private float speed(int from, int to) {
        return to >= length ? 0 : (float) trail[from].subtract(trail[to]).horizontalDistance() / (to - from);
    }

    public BalanceModel.Input input(float instability, float roughness, int lean, float noise, float steady) {
        return new BalanceModel.Input(instability, 0, speed(0, Math.min(SPAN, Math.max(1, length - 1))), turn, roughness,
                lean, noise * roughness, steady);
    }

    /** How hard the load is thrown by running into something this tick, or 0. */
    public float shove(AbstractBoat boat, float instability, float bankShove) {
        float hit = knock(speed(SPAN, 2 * SPAN), speed(0, SPAN), instability, bankShove);
        if (hit == 0 || boat.level().noCollision(boat, boat.getBoundingBox().inflate(0.1, 0, 0.1))) {
            return 0;
        }
        length = 1; // One bump, one shove.
        return hit;
    }

    static float knock(float before, float after, float instability, float bankShove) {
        return before < KNOCK || after > before * STOPPED ? 0
                : bankShove * Math.min(before * 20 / BoatLoad.TOP_SPEED, 1) * Math.min(0.3F + instability, 1);
    }
}
