package net.longhaul.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.List;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** Draws a pack animal's load: a stack on its back that tilts with its balance, and what hangs outside its chests. */
public class AnimalBackLoadLayer<S extends LivingEntityRenderState, M extends EntityModel<? super S>> extends RenderLayer<S, M> {
    private static final float LAYER_HEIGHT = 0.175F;
    private static final float MAX_TILT = 22;
    private static final float HUNG = 0.3F;
    /** Behind a rider. */
    private static final float PILLION = 0.35F;

    public AnimalBackLoadLayer(RenderLayerParent<S, M> parent) {
        super(parent);
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector collector, int light, S state, float yRot, float xRot) {
        AnimalBackLoad load = state.getData(AnimalBackLoad.KEY);
        if (load == null) {
            return;
        }
        AnimalBackLoad.Shape shape = load.shape();
        pose.pushPose();
        // The whole load slides over the back, sides and all.
        pose.translate(0, shape.back(), 0);
        pose.rotateDegrees(Axis.ZP, load.balance() * MAX_TILT);

        for (int i = 0; i < load.top().size(); i++) {
            pose.pushPose();
            pose.translate(0, -i * LAYER_HEIGHT, load.ridden() ? PILLION : 0);
            BackLoadLayer.submitLayer(pose, collector, light, state.outlineColor, load.top().get(i));
            pose.popPose();
        }
        // An animal's left is on the +x side of its model.
        hang(pose, collector, light, state, load.left(), shape, 1);
        hang(pose, collector, light, state, load.right(), shape, -1);

        for (int i = 0; i < load.tack().size(); i++) {
            pose.pushPose();
            pose.translate(shape.side() - 0.08F, shape.chest() - shape.back() - 0.12F, shape.along() - 0.45F - i * 0.02F);
            pose.rotateDegrees(Axis.YP, 90);
            pose.scale(0.45F, -0.45F, -0.45F);
            load.tack().get(i).submit(pose, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
            pose.popPose();
        }
        pose.popPose();
    }

    /** Up to four pictures in two rows, flat against a chest. */
    private static void hang(PoseStack pose, SubmitNodeCollector collector, int light, LivingEntityRenderState state, List<BackLoad.Layer> layers,
                             AnimalBackLoad.Shape shape, int side) {
        for (int i = 0; i < Math.min(layers.size(), 4); i++) {
            pose.pushPose();
            pose.translate(side * (shape.side() + 0.06F), shape.chest() - shape.back() + (i / 2 - 0.5F) * HUNG * 0.8F, shape.along() + (i % 2 - 0.5F) * HUNG * 0.8F);
            pose.rotateDegrees(Axis.YP, side * 90);
            pose.scale(HUNG, -HUNG, -HUNG);
            layers.get(i).item().submit(pose, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
            pose.popPose();
        }
    }
}
