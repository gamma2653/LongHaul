package net.longhaul.balance;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.longhaul.boat.BoatBalance;
import net.longhaul.boat.BoatSystem;
import net.longhaul.data.Settings;
import net.longhaul.item.FramePower;
import net.longhaul.pack.PackAttachments;
import net.longhaul.pack.PackLoad;
import net.longhaul.pack.PackSlots;
import net.longhaul.works.ModBlocks;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.Vec3;

/** Runs {@link BalanceModel} for every loaded player on the server. Clients only send which way they lean. */
public final class BalanceSystem {
    private static final class Carrier {
        final BalanceModel.State state = new BalanceModel.State();
        final BoatBalance boat = new BoatBalance();
        Vec3 lastPos;
        float lastYaw;
        float noise;
        float noiseTarget;
        int lean;
        int grace;
    }

    private static final double TELEPORT = 2;
    /** Share of slope and sway felt on a road. */
    private static final float ON_ROAD = 0.4F;
    private static final Map<UUID, Carrier> CARRIERS = new ConcurrentHashMap<>();

    private BalanceSystem() {
    }

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(server -> server.getPlayerList().getPlayers().forEach(BalanceSystem::tick));
        ServerPlayerEvents.LEAVE.register(player -> CARRIERS.remove(player.getUUID()));
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> CARRIERS.remove(newPlayer.getUUID()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> CARRIERS.clear());
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
            if (entity instanceof ServerPlayer player && taken > 0) {
                hit(player, taken);
            }
        });
    }

    private static Carrier carrier(ServerPlayer player) {
        return CARRIERS.computeIfAbsent(player.getUUID(), id -> new Carrier());
    }

    public static void setLean(ServerPlayer player, int direction) {
        carrier(player).lean = Integer.signum(direction);
    }

    public static float balance(ServerPlayer player) {
        return carrier(player).state.balance;
    }

    /** Shoves the load, for example to test a stumble. */
    public static void push(ServerPlayer player, float velocity) {
        carrier(player).state.velocity += velocity;
    }

    private static void hit(ServerPlayer player, float damage) {
        float instability = PackLoad.of(player).instability();
        float shove = Settings.of(player).config().balance().hit() * Math.min(1 + damage / 4, 3) * Math.min(0.3F + instability, 1);
        push(player, player.getRandom().nextBoolean() ? shove : -shove);
    }

    /** Whether balance applies: carrying something, on foot, in a boat or on an animal, and not exempt. */
    private static boolean isBalancing(ServerPlayer player, PackLoad load) {
        return !load.isEmpty() && player.isAlive() && !PackSlots.isExempt(player)
                && (!player.isPassenger() || player.getVehicle() instanceof AbstractBoat || mount(player) != player) && !player.isSleeping() && !player.getAbilities().flying;
    }

    public static void tick(ServerPlayer player) {
        Carrier c = carrier(player);
        Vec3 pos = player.position();
        Vec3 moved = c.lastPos == null ? Vec3.ZERO : pos.subtract(c.lastPos);
        float turn = c.lastPos == null ? 0 : Mth.wrapDegrees(player.getYRot() - c.lastYaw);
        c.lastPos = pos;
        c.lastYaw = player.getYRot();

        AbstractBoat boat = player.getVehicle() instanceof AbstractBoat b ? b : null;
        c.boat.track(boat);

        PackLoad load = PackLoad.of(player);
        if (!isBalancing(player, load) || moved.lengthSqr() > TELEPORT * TELEPORT) {
            c.state.reset();
        } else if (c.grace > 0) {
            c.grace--;
            c.state.reset();
        } else {
            if (player.tickCount % 20 == 0) {
                c.noiseTarget = player.getRandom().nextFloat() * 2 - 1;
            }
            c.noise += (c.noiseTarget - c.noise) * 0.08F;

            float steady = FramePower.steadying(player, load, Math.abs(c.state.balance) > 0.05F);
            BalanceModel.Input input;
            if (boat != null) {
                input = c.boat.input(load.instability(), BoatSystem.roughness(boat), c.lean, c.noise, steady);
                float shove = c.boat.shove(boat, load.instability(), Settings.of(player).config().boats().sea().bankShove());
                c.state.velocity += shove != 0 && player.getRandom().nextBoolean() ? -shove : shove;
            } else {
                float speed = (float) moved.horizontalDistance();
                Entity feet = mount(player);
                boolean road = ModBlocks.onRoad(feet);
                float slope = feet.onGround() ? Terrain.sideSlope(feet) * (road ? ON_ROAD : 1) : 0;
                input = new BalanceModel.Input(load.instability(), slope, speed, turn, water(feet, speed), c.lean, c.noise * (road ? ON_ROAD : 1), steady);
            }
            BalanceModel.step(c.state, input, Settings.of(player).config().balance());
            if (c.state.fallen()) {
                float side = Math.signum(c.state.balance);
                c.state.reset();
                c.grace = Settings.of(player).config().stumble().graceTicks();
                Stumble.spill(player, side);
            }
        }

        int step = Math.round(c.state.balance * PackAttachments.BALANCE_STEPS);
        if (player.getAttachedOrElse(PackAttachments.BALANCE, 0) != step) {
            player.setAttached(PackAttachments.BALANCE, step);
        }
    }

    /** Whose feet a carrier goes on: a horse's or the like under a rider, or their own. */
    private static Entity mount(ServerPlayer player) {
        return player.getVehicle() instanceof AbstractHorse animal ? animal : player;
    }

    /** Still water only matters while wading; a current always pushes. */
    private static float water(Entity feet, float speed) {
        if (!feet.isInWater()) {
            return 0;
        }
        var fluid = feet.level().getFluidState(feet.blockPosition());
        double flow = fluid.getFlow(feet.level(), feet.blockPosition()).horizontalDistance();
        return (float) Math.clamp(flow + speed * 3, 0.0, 1.0);
    }
}
