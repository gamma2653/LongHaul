package net.longhaul.client.mixin;

import java.util.Optional;
import net.longhaul.client.render.RaiderLook;
import net.longhaul.raider.RaiderSystem;
import net.minecraft.client.renderer.entity.IllagerRenderer;
import net.minecraft.client.renderer.entity.state.IllagerRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityAttachment;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.entity.monster.illager.AbstractIllager.IllagerArmPose;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(IllagerRenderer.class)
abstract class IllagerRendererMixin {
    /** What they say can be read from this far. */
    @Unique
    private static final double LONGHAUL_EARSHOT_SQR = 32 * 32;

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/monster/illager/AbstractIllager;Lnet/minecraft/client/renderer/entity/state/IllagerRenderState;F)V",
            at = @At("TAIL"))
    private void longhaul$extractLook(AbstractIllager entity, IllagerRenderState state, float partialTicks, CallbackInfo ci) {
        RaiderLook look = RaiderLook.extract(entity, partialTicks);
        state.setData(RaiderLook.KEY, look);
        if (look == null) {
            return;
        }
        boolean armed = !entity.getMainHandItem().isEmpty();
        state.armPose = switch (look.mood()) {
            case IDLE -> IllagerArmPose.CROSSED;
            case THREATENING -> armed ? IllagerArmPose.CROSSBOW_HOLD : IllagerArmPose.ATTACKING;
            case CHASING -> armed ? state.armPose : IllagerArmPose.ATTACKING;
            case CELEBRATING -> IllagerArmPose.CELEBRATING;
            default -> IllagerArmPose.NEUTRAL;
        };
        if (state.armPose == IllagerArmPose.CROSSED) {
            state.rightHandItemState.clear();
            state.leftHandItemState.clear();
        }
        Optional<Component> line = entity.getAttachedOrElse(RaiderSystem.MANNER, null).line();
        if (line.isPresent() && state.distanceToCameraSq <= LONGHAUL_EARSHOT_SQR) {
            state.nameTag = line.get();
            state.nameTagAttachment = entity.getAttachments().getNullable(EntityAttachment.NAME_TAG, 0, entity.getYRot(partialTicks));
        }
    }
}
