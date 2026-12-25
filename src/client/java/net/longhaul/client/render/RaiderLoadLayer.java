package net.longhaul.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/** Draws what a raider took, on their back, so that you can see who has it. */
public class RaiderLoadLayer<S extends LivingEntityRenderState, M extends EntityModel<? super S>> extends RenderLayer<S, M> {
    private static final float WAIST = 0.62F;
    private static final float BACK = 0.24F;
    private static final float SIZE = 1.7F;

    public RaiderLoadLayer(RenderLayerParent<S, M> parent) {
        super(parent);
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector collector, int light, S state, float yRot, float xRot) {
        RaiderLook look = state.getData(RaiderLook.KEY);
        if (look == null || look.load() == null) {
            return;
        }
        pose.pushPose();
        getParentModel().root().translateAndRotate(pose);
        pose.translate(0, WAIST, BACK);
        pose.scale(SIZE, SIZE, SIZE);
        BackLoadLayer.submitLayer(pose, collector, light, state.outlineColor, look.load());
        pose.popPose();
    }
}
