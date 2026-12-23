package net.longhaul.client.render;

import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.longhaul.animal.AnimalLoad;
import net.longhaul.animal.AnimalSystem;
import net.longhaul.pack.PackAttachments;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.equine.Llama;
import net.minecraft.world.entity.animal.equine.Mule;
import net.minecraft.world.item.ItemStack;

/**
 * What to draw on one pack animal this frame.
 *
 * @param shape   where its back and sides are
 * @param ridden  whether somebody sits where the load would be
 */
public record AnimalBackLoad(List<BackLoad.Layer> left, List<BackLoad.Layer> top, List<BackLoad.Layer> right, List<ItemStackRenderState> tack,
                             Shape shape, boolean ridden, float balance) {
    public static final RenderStateDataKey<AnimalBackLoad> KEY = RenderStateDataKey.create(() -> "longhaul:animal_load");

    /**
     * In model space, in blocks: y points down and 1.5 is the ground.
     *
     * @param back  top of the back
     * @param side  outer face of a chest
     * @param chest middle of a chest
     * @param along where the chests are, towards the tail
     */
    public record Shape(float back, float side, float chest, float along) {
        static final Shape DONKEY = new Shape(0.36F, 0.44F, 0.6F, 0.27F);
        static final Shape MULE = new Shape(0.29F, 0.47F, 0.54F, 0.29F);
        static final Shape LLAMA = new Shape(0.12F, 0.54F, 0.44F, 0.13F);

        static Shape of(AbstractHorse animal) {
            return animal instanceof Llama ? LLAMA : animal instanceof Mule ? MULE : DONKEY;
        }
    }

    /** Null when there is nothing to draw. */
    public static AnimalBackLoad extract(LivingEntity entity, double distanceSqr) {
        if (!(entity instanceof AbstractHorse animal) || !BackLoad.isReady() || distanceSqr > BackLoad.MAX_DISTANCE_SQR || animal.isInvisible() || animal.isBaby()) {
            return null;
        }
        AnimalLoad load = animal.getAttached(AnimalSystem.LOAD);
        if (load == null || load.tack().isEmpty() && load.left().isEmpty() && load.top().isEmpty() && load.right().isEmpty()) {
            return null;
        }
        float balance = animal.getAttachedOrElse(PackAttachments.BALANCE, 0) / (float) PackAttachments.BALANCE_STEPS;
        return new AnimalBackLoad(layers(animal, load.left()), layers(animal, load.top()), layers(animal, load.right()),
                load.tack().stream().map(stack -> BackLoad.resolve(animal, stack)).toList(), Shape.of(animal), animal.isVehicle(), Math.clamp(balance, -1F, 1F));
    }

    private static List<BackLoad.Layer> layers(AbstractHorse animal, List<ItemStack> stacks) {
        return stacks.stream().map(stack -> new BackLoad.Layer(BackLoad.resolve(animal, stack), stack.getCount())).toList();
    }
}
