package net.longhaul.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** Draws a player's load on their back, stacked from the hips up and tilting with their balance. */
public class BackLoadLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
    // Model space: one unit is a block, y points down, +z is behind the player, and the body's origin is the neck.
    private static final float HIPS = 0.70F;
    private static final float BACK = 0.14F;
    private static final float PIECE = 0.17F;
    private static final float LAYER_HEIGHT = 0.175F;
    private static final float MAX_TILT = 22;
    private static final float SIDE = 0.45F;

    public BackLoadLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
        super(parent);
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
        BackLoad load = state.getData(BackLoad.KEY);
        if (load == null) {
            return;
        }
        pose.pushPose();
        getParentModel().body.translateAndRotate(pose);

        if (load.frame() != null) {
            pose.pushPose();
            pose.translate(0, 0.38F, BACK + 0.03F);
            pose.scale(0.72F, -0.72F, -0.72F);
            load.frame().submit(pose, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
            pose.popPose();
        }

        // One hangs from each side of the frame, clear of the arms and of the stack.
        for (int i = 0; i < load.attachments().size(); i++) {
            pose.pushPose();
            pose.translate(i == 0 ? SIDE : -SIDE, 0.46F, BACK + 0.2F);
            pose.scale(0.4F, -0.4F, -0.4F);
            load.attachments().get(i).submit(pose, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
            pose.popPose();
        }

        pose.translate(0, HIPS, BACK + 0.06F);
        pose.rotateDegrees(Axis.ZP, load.balance() * MAX_TILT);
        for (int i = 0; i < load.layers().size(); i++) {
            pose.pushPose();
            pose.translate(0, -i * LAYER_HEIGHT, 0);
            submitLayer(pose, collector, light, state.outlineColor, load.layers().get(i));
            pose.popPose();
        }
        pose.popPose();
    }

    private static void submitLayer(PoseStack pose, SubmitNodeCollector collector, int light, int outline, BackLoad.Layer layer) {
        ItemStackRenderState item = layer.item();
        if (item.isEmpty()) {
            return;
        }
        boolean block = item.usesBlockLight();
        for (int i = 0; i < layer.copies(); i++) {
            pose.pushPose();
            if (block) {
                // Two rows of up to four, each row centred.
                int row = i / 4;
                int inRow = Math.min(layer.copies() - row * 4, 4);
                pose.translate((i % 4 - (inRow - 1) / 2F) * PIECE, -PIECE / 2, PIECE / 2 + row * PIECE);
                pose.scale(PIECE * 2, -PIECE * 2, -PIECE * 2);
            } else {
                // Flat items lie down in two piles.
                float side = layer.copies() == 1 ? 0 : i % 2 == 0 ? -0.15F : 0.15F;
                pose.translate(side, -0.02F - i / 2 * 0.035F, 0.17F);
                pose.rotateDegrees(Axis.XP, 90);
                pose.scale(0.32F, 0.32F, 0.32F);
            }
            item.submit(pose, collector, light, OverlayTexture.NO_OVERLAY, outline);
            pose.popPose();
        }
    }
}
