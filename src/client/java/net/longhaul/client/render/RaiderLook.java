package net.longhaul.client.render;

import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.longhaul.raider.Manner;
import net.longhaul.raider.Manner.Mood;
import net.longhaul.raider.RaiderSystem;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/**
 * How a raider holds themselves this frame.
 *
 * @param age  ticks since they started
 * @param load on their back, or null
 */
public record RaiderLook(Mood mood, float age, BackLoad.Layer load) {
    public static final RenderStateDataKey<RaiderLook> KEY = RenderStateDataKey.create(() -> "longhaul:raider_look");
    /** From the neck to the feet, in model units. */
    private static final float FEET = 24;

    /** Null for anybody who isn't one of the mod's raiders. */
    public static RaiderLook extract(LivingEntity entity, float partialTicks) {
        Manner manner = entity.getAttached(RaiderSystem.MANNER);
        if (manner == null) {
            return null;
        }
        float age = Math.max(0, entity.level().getGameTime() - manner.since() + partialTicks);
        boolean loaded = !manner.carries().isEmpty() && BackLoad.isReady();
        return new RaiderLook(manner.mood(), age, loaded ? new BackLoad.Layer(BackLoad.resolve(entity, manner.carries()), manner.carries().getCount()) : null);
    }

    /** From 0 to 1 over the first ticks of a mood, gently. */
    private float ease(float ticks) {
        return Mth.smoothstep(Math.min(1, age / ticks));
    }

    /** Bends the whole body about the feet, and keeps the eyes where they were. */
    private static void lean(ModelPart root, ModelPart head, float angle) {
        root.xRot += angle;
        root.z -= FEET * Mth.sin(angle);
        root.y += FEET * (1 - Mth.cos(angle));
        head.xRot -= angle;
    }

    public void pose(ModelPart root, ModelPart head, ModelPart leftArm, ModelPart rightArm, ModelPart leftLeg, ModelPart rightLeg) {
        switch (mood) {
            case WATCHING -> head.zRot += 0.06F * Mth.sin(age * 0.08F) * ease(10);
            case THREATENING -> {
                // Leans in until they are in your face, one foot forward, swaying a little.
                float in = ease(12);
                lean(root, head, in * (0.24F + 0.04F * Mth.sin(age * 0.12F)));
                leftLeg.xRot -= 0.45F * in;
                rightLeg.xRot += 0.2F * in;
                head.zRot += 0.14F * in;
            }
            case LOOMING -> {
                // Knocks a fist into the other hand.
                float up = ease(10);
                float knock = Math.max(0, Mth.sin(age * 0.35F));
                lean(root, head, 0.07F * up);
                rightArm.xRot = Mth.lerp(up, rightArm.xRot, -1.05F - 0.35F * knock);
                rightArm.yRot = -0.5F * up;
                leftArm.xRot = Mth.lerp(up, leftArm.xRot, -0.95F);
                leftArm.yRot = 0.6F * up;
            }
            case NODDING -> {
                lean(root, head, 0.24F * (1 - ease(12)));
                head.xRot += age > 10 && age < 34 ? 0.4F * Math.abs(Mth.sin((age - 10) * Mth.PI / 12)) : 0;
            }
            case STILL -> {
                // Straightens up and tilts their head. Nothing else moves.
                lean(root, head, 0.24F * (1 - ease(6)));
                head.zRot += 0.3F * ease(20);
            }
            case RUNNING -> {
                lean(root, head, 0.28F);
                // Both hands on the straps.
                rightArm.xRot = -0.9F;
                rightArm.yRot = -0.35F;
                leftArm.xRot = -0.9F;
                leftArm.yRot = 0.35F;
            }
            case CELEBRATING -> {
                root.y -= 2.5F * Math.abs(Mth.sin(age * 0.3F));
                root.yRot += 0.25F * Mth.sin(age * 0.15F);
            }
            default -> {
            }
        }
    }
}
