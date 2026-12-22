package net.longhaul.balance;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Reads the lie of the land around an entity. */
public final class Terrain {
    /** Anything higher than this above the feet is a wall, not a slope. */
    private static final double WALL = 1.1;
    private static final int DROP = 2;

    private Terrain() {
    }

    /** Sideways slope, 1 for 45 degrees, positive when the ground drops away to the entity's right. */
    public static float sideSlope(Entity entity) {
        float yaw = entity.getYRot() * Mth.DEG_TO_RAD;
        double rightX = -Mth.cos(yaw);
        double rightZ = -Mth.sin(yaw);
        double right = groundOffset(entity, rightX, rightZ);
        double left = groundOffset(entity, -rightX, -rightZ);
        return (float) Math.clamp((left - right) / 2, -1.5, 1.5);
    }

    /** True when the ground a step ahead is higher, in the direction the player faces. */
    public static boolean isUphill(Player player) {
        if (!player.onGround()) {
            return false;
        }
        float yaw = player.getYRot() * Mth.DEG_TO_RAD;
        return groundOffset(player, -Mth.sin(yaw), Mth.cos(yaw)) > 0.3;
    }

    /** Ground height at an offset from the entity, relative to its feet, between -{@value #DROP} and {@value #WALL}. */
    private static double groundOffset(Entity entity, double dx, double dz) {
        Vec3 pos = entity.position();
        double x = pos.x + dx;
        double z = pos.z + dz;
        int feet = Mth.floor(pos.y + 0.01);
        for (int y = feet + 1; y >= feet - DROP; y--) {
            BlockPos block = BlockPos.containing(x, y, z);
            VoxelShape shape = entity.level().getBlockState(block).getCollisionShape(entity.level(), block);
            if (!shape.isEmpty()) {
                double offset = y + shape.max(net.minecraft.core.Direction.Axis.Y) - pos.y;
                return offset > WALL ? 0 : Math.max(offset, -DROP);
            }
        }
        return -DROP;
    }
}
