package net.longhaul.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.longhaul.boat.BoatState;
import net.longhaul.boat.BoatSystem;
import net.longhaul.data.Settings;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** A loaded boat. Without a state from {@link BoatSystem} every one of these hands back what vanilla had. */
@Mixin(AbstractBoat.class)
abstract class AbstractBoatMixin {
    @Unique
    private BoatState longhaul$state() {
        return BoatSystem.state((AbstractBoat) (Object) this);
    }

    @WrapOperation(method = "controlBoat",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/vehicle/boat/AbstractBoat;addDeltaMovement(DDD)V"))
    private void longhaul$heavyOars(AbstractBoat boat, double x, double y, double z, Operation<Void> original) {
        BoatState state = longhaul$state();
        if (state == null) {
            original.call(boat, x, y, z);
        } else {
            original.call(boat, x * state.speed(), y, z * state.speed());
        }
    }

    @ModifyExpressionValue(method = "floatBoat",
            at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/vehicle/boat/AbstractBoat;waterLevel:D", opcode = Opcodes.GETFIELD))
    private double longhaul$lieDeeper(double level) {
        BoatState state = longhaul$state();
        return state == null || state.waterStep() == 0 ? level
                : level - state.water() * Settings.of((Player) ((AbstractBoat) (Object) this).getControllingPassenger()).config().boats().hull().sinkDepth();
    }

    @ModifyReturnValue(method = "getGroundFriction", at = @At("RETURN"))
    private float longhaul$noRacingOverIce(float friction) {
        BoatState state = longhaul$state();
        return state == null ? friction : Math.min(friction, state.friction());
    }

    /** Only drawing: the boat rocks in the waves, for whoever rows it. */
    @ModifyReturnValue(method = "getBubbleAngle", at = @At("RETURN"))
    private float longhaul$rock(float angle, float partialTicks) {
        BoatState state = longhaul$state();
        return state == null || state.roughnessStep() == 0 ? angle
                : angle + Mth.sin((((AbstractBoat) (Object) this).tickCount + partialTicks) * 0.12F) * 7 * state.roughness();
    }
}
