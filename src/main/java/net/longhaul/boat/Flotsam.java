package net.longhaul.boat;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.longhaul.LongHaul;
import net.longhaul.data.Settings;
import net.longhaul.mixin.ItemEntityAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.Vec3;

/** Cargo that went into the water: it floats where it fell, and waits a good while. */
public final class Flotsam {
    /** Clients move items themselves between updates, so they need to know too. */
    public static final AttachmentType<Boolean> AFLOAT = AttachmentRegistry.create(LongHaul.id("afloat"),
            b -> b.persistent(Codec.BOOL).syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

    private static final int VANILLA_LIFETIME = 6000;
    /** About where a load thrown off somebody's back comes down. */
    private static final double REACH = 2;
    private static final int DROP = 6;

    private Flotsam() {
    }

    public static void init() {
        // Loads the class, which registers the mark.
    }

    public static boolean isAfloat(ItemEntity item) {
        return item.hasAttached(AFLOAT);
    }

    /** Marks an item before it goes into the world. */
    public static void mark(ItemEntity item, int minutes) {
        item.setAttached(AFLOAT, true);
        ((ItemEntityAccessor) item).longhaul$setAge(VANILLA_LIFETIME - minutes * 60 * 20);
    }

    public static void mark(ServerPlayer player, ItemEntity item) {
        mark(item, Settings.of(player).config().boats().flotsamMinutes());
    }

    /** Whether what this player drops to one side lands in water: from a boat, while wading, or off a bank. */
    public static boolean overWater(ServerPlayer player, float side) {
        if (player.getVehicle() instanceof AbstractBoat || player.isInWater()) {
            return true;
        }
        float yaw = player.getYRot() * Mth.DEG_TO_RAD;
        BlockPos.MutableBlockPos pos = BlockPos.containing(player.position().add(-Mth.cos(yaw) * side * REACH, 0, -Mth.sin(yaw) * side * REACH)).mutable();
        for (int i = 0; i <= DROP; i++) {
            if (player.level().getFluidState(pos).is(FluidTags.WATER)) {
                return true;
            }
            if (!player.level().getBlockState(pos).getCollisionShape(player.level(), pos).isEmpty()) {
                return false;
            }
            pos.move(0, -1, 0);
        }
        return false;
    }

    /** One tick in the water: up to the surface, and no drifting off. */
    public static Vec3 bob(Vec3 movement, double depth) {
        return new Vec3(movement.x * 0.9, movement.y * 0.8 + Math.min(depth, 0.5) * 0.04, movement.z * 0.9);
    }
}
