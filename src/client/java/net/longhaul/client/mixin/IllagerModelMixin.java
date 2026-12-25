package net.longhaul.client.mixin;

import net.longhaul.client.render.RaiderLook;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.monster.illager.IllagerModel;
import net.minecraft.client.renderer.entity.state.IllagerRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(IllagerModel.class)
abstract class IllagerModelMixin {
    @Shadow
    @Final
    private ModelPart head;
    @Shadow
    @Final
    private ModelPart leftArm;
    @Shadow
    @Final
    private ModelPart rightArm;
    @Shadow
    @Final
    private ModelPart leftLeg;
    @Shadow
    @Final
    private ModelPart rightLeg;

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/IllagerRenderState;)V", at = @At("TAIL"))
    private void longhaul$holdThemselves(IllagerRenderState state, CallbackInfo ci) {
        RaiderLook look = state.getData(RaiderLook.KEY);
        if (look != null) {
            look.pose(((IllagerModel<?>) (Object) this).root(), head, leftArm, rightArm, leftLeg, rightLeg);
        }
    }
}
