package net.longhaul.mixin;

import net.longhaul.boat.Flotsam;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cargo lost overboard stays where it can be found. */
@Mixin(ItemEntity.class)
abstract class ItemEntityMixin extends Entity {
    private ItemEntityMixin(EntityType<?> type, Level level) {
        super(type, level);
    }

    @Override
    public boolean isPushedByFluid() {
        return super.isPushedByFluid() && !Flotsam.isAfloat((ItemEntity) (Object) this);
    }

    @Inject(method = "setUnderwaterMovement", at = @At("HEAD"), cancellable = true)
    private void longhaul$float(CallbackInfo ci) {
        if (Flotsam.isAfloat((ItemEntity) (Object) this)) {
            setDeltaMovement(Flotsam.bob(getDeltaMovement(), getFluidHeight(FluidTags.WATER)));
            ci.cancel();
        }
    }
}
