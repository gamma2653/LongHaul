package net.longhaul.raider;

import java.util.EnumSet;
import net.longhaul.raider.RaiderCamps.Camp;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.entity.monster.illager.Vindicator;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Where a raider goes and looks. What they are up to is decided by the camp's {@link Encounter}. */
final class RaiderGoal extends Goal {
    private static final int REPATH = 5;
    private static final double STROLL = 0.45;
    private static final double STEP_UP = 0.8;
    private static final double CHASE = 1;
    /** With something light on their back, and how much slower the heaviest makes them. */
    private static final double FLEE = 0.9;
    private static final double SLOWEST = 0.5;
    private static final float HEAVY = 240;
    /** They stop this close to somebody they talk to. */
    private static final double IN_YOUR_FACE = 2.6;
    private static final double BEHIND = 7;
    private static final int CAMP = 6;
    private static final int NEAR_FIRE = 3;

    private final AbstractIllager raider;

    RaiderGoal(AbstractIllager raider) {
        this.raider = raider;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        // In a fight, those with crossbows do what they always do.
        return raider.getTarget() == null || raider instanceof Vindicator;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void stop() {
        raider.getNavigation().stop();
    }

    @Override
    public void tick() {
        ServerLevel level = (ServerLevel) raider.level();
        Camp camp = RaiderSystem.camp(raider);
        if (camp == null) {
            return;
        }
        Encounter encounter = RaiderSystem.encounter(camp);
        ServerPlayer mark = encounter.mark() != null && level.getPlayerByUUID(encounter.mark()) instanceof ServerPlayer p ? p : null;
        ItemStack loot = camp.carriedBy(raider.getUUID());
        if (!loot.isEmpty()) {
            go(encounter.home(), FLEE - (FLEE - SLOWEST) * Math.min(1, RaiderSystem.weigh(loot) / HEAVY));
            return;
        }
        if (mark != null) {
            raider.getLookControl().setLookAt(mark, 30, 30);
        }
        switch (encounter.phase()) {
            case CALM -> idle(level, camp);
            case THREATENING -> {
                if (mark != null) {
                    approach(mark, encounter.isSpokesman(raider) ? IN_YOUR_FACE : BEHIND);
                }
            }
            case CHASING -> chase(level, encounter, mark, camp);
            default -> raider.getNavigation().stop();
        }
    }

    private void go(BlockPos to, double speed) {
        if (raider.tickCount % REPATH == 0 || raider.getNavigation().isDone()) {
            raider.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 1, speed);
        }
    }

    private static BlockPos around(Camp camp, float turn, int distance) {
        double angle = Math.PI * 2 * turn;
        return camp.pos.offset((int) Math.round(Math.cos(angle) * distance), 0, (int) Math.round(Math.sin(angle) * distance));
    }

    /** Each has a place of their own by the fire, and nobody's is in it. */
    private BlockPos seat(Camp camp) {
        return around(camp, Math.max(0, camp.crew.indexOf(raider.getUUID())) / (float) camp.size, NEAR_FIRE);
    }

    private void idle(ServerLevel level, Camp camp) {
        if (!raider.blockPosition().closerThan(camp.pos, CAMP + 4)) {
            go(seat(camp), STEP_UP);
            return;
        }
        if (raider.getRandom().nextInt(240) == 0) {
            BlockPos stroll = around(camp, raider.getRandom().nextFloat(), NEAR_FIRE + raider.getRandom().nextInt(CAMP - NEAR_FIRE + 1));
            raider.getNavigation().moveTo(stroll.getX() + 0.5, stroll.getY(), stroll.getZ() + 0.5, STROLL);
        } else if (raider.getNavigation().isDone()) {
            Vec3 fire = Vec3.atCenterOf(camp.pos);
            raider.getLookControl().setLookAt(fire.x, fire.y + 0.8, fire.z);
        }
    }

    /** Up to somebody, and into their way if they keep walking. */
    private void approach(ServerPlayer player, double distance) {
        if (raider.distanceTo(player) <= distance) {
            raider.getNavigation().stop();
            return;
        }
        if (raider.tickCount % REPATH == 0) {
            Vec3 ahead = player.position().add(player.getKnownMovement().multiply(1, 0, 1).scale(10));
            raider.getNavigation().moveTo(ahead.x, ahead.y, ahead.z, 1, STEP_UP);
        }
    }

    /** Those who do the taking go all the way. The others stay behind them. */
    private void chase(ServerLevel level, Encounter encounter, ServerPlayer mark, Camp camp) {
        LivingEntity target = mark == null ? null : encounter.target(raider, mark);
        boolean snatches = Encounter.isSnatcher(raider, RaiderSystem.crew(level, camp));
        if (target == null) {
            go(seat(camp), STEP_UP);
        } else if (!encounter.isFree(raider, level.getGameTime())) {
            raider.getNavigation().stop();
        } else if (snatches || raider.distanceTo(target) > BEHIND) {
            raider.getLookControl().setLookAt(target, 30, 30);
            if (raider.tickCount % REPATH == 0) {
                raider.getNavigation().moveTo(target, snatches ? CHASE : STEP_UP);
            }
        } else {
            raider.getNavigation().stop();
        }
    }
}
