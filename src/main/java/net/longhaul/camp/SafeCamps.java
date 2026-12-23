package net.longhaul.camp;

import java.util.EnumSet;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.longhaul.data.Settings;
import net.longhaul.road.OutpostSystem;
import net.longhaul.road.Outposts;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Monsters keep away from a camp's fire. None appear near it, none hunt anybody sitting at it, and any that stray in leave. */
public final class SafeCamps {
    /** Caves under a camp are as dangerous as any others. */
    private static final int VERTICAL = 16;
    /** Hit something from the firelight and it may hit back for this long. */
    private static final int PROVOKED_TICKS = 200;

    private SafeCamps() {
    }

    public static void init() {
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof PathfinderMob mob && entity instanceof Enemy && level.dimension() == Level.OVERWORLD
                    && !entity.hasAttached(OutpostSystem.KEEPER)) {
                mob.getGoalSelector().addGoal(0, new Leave(mob));
            }
        });
    }

    /** The camp whose firelight reaches here, or null. */
    public static Outposts.Outpost at(ServerLevel level, BlockPos pos) {
        int radius = Settings.server().config().camps().safeRadius();
        if (radius == 0 || level.dimension() != Level.OVERWORLD) {
            return null;
        }
        Outposts.Outpost camp = Outposts.get(level.getServer()).campWithin(pos, radius);
        return camp != null && Math.abs(camp.pos().getY() - pos.getY()) <= VERTICAL ? camp : null;
    }

    private static boolean fearless(Mob mob) {
        return mob instanceof WitherBoss || mob instanceof EnderDragon || mob instanceof Warden || mob instanceof Raider raider && raider.hasActiveRaid();
    }

    private static boolean isProvoked(Mob mob, Entity by) {
        return by != null && mob.getLastHurtByMob() == by && mob.tickCount - mob.getLastHurtByMobTimestamp() < PROVOKED_TICKS;
    }

    public static boolean keepsOut(Mob mob) {
        return mob instanceof Enemy && !fearless(mob) && mob.level() instanceof ServerLevel level && at(level, mob.blockPosition()) != null;
    }

    /** Whether a mob must leave somebody alone because they are at a fire. */
    public static boolean isSheltered(LivingEntity attacker, LivingEntity target) {
        return target instanceof Player && attacker instanceof Enemy && attacker instanceof Mob mob && mob.level() instanceof ServerLevel level
                && !fearless(mob) && !isProvoked(mob, target) && at(level, target.blockPosition()) != null;
    }

    private static final class Leave extends Goal {
        private static final int TRIES = 6;
        private final PathfinderMob mob;
        private Vec3 to;

        Leave(PathfinderMob mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        private Outposts.Outpost camp() {
            return fearless(mob) || isProvoked(mob, mob.getLastHurtByMob()) || !(mob.level() instanceof ServerLevel level) ? null : at(level, mob.blockPosition());
        }

        @Override
        public boolean canUse() {
            // By chance, not by the clock: goals are only looked at every other tick, on odd ones for half of all mobs.
            Outposts.Outpost camp = mob.getRandom().nextInt(reducedTickDelay(10)) == 0 ? camp() : null;
            to = null;
            if (camp != null) {
                // The furthest of a few, or it might only go round the fire.
                Vec3 fire = Vec3.atBottomCenterOf(camp.pos());
                for (int i = 0; i < TRIES; i++) {
                    Vec3 away = DefaultRandomPos.getPosAway(mob, 16, 7, fire);
                    if (away != null && (to == null || away.distanceToSqr(fire) > to.distanceToSqr(fire))) {
                        to = away;
                    }
                }
            }
            return to != null;
        }

        @Override
        public boolean canContinueToUse() {
            return !mob.getNavigation().isDone() && !isProvoked(mob, mob.getLastHurtByMob());
        }

        @Override
        public void start() {
            mob.getNavigation().moveTo(to.x, to.y, to.z, 1.1);
        }

        @Override
        public void stop() {
            mob.getNavigation().stop();
        }
    }
}
