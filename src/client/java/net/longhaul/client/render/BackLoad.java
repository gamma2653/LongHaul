package net.longhaul.client.render;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.longhaul.data.Settings;
import net.longhaul.item.Attachments;
import net.longhaul.pack.PackAttachments;
import net.longhaul.pack.PackLoad;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** What to draw on one player's back this frame. */
public record BackLoad(List<Layer> layers, ItemStackRenderState frame, List<ItemStackRenderState> attachments, float balance) {
    /** One pack slot, drawn as a few copies of its item. */
    public record Layer(ItemStackRenderState item, int copies) {
    }

    public static final RenderStateDataKey<BackLoad> KEY = RenderStateDataKey.create(() -> "longhaul:back_load");

    /** Past this distance the load is a few pixels, so skip it. */
    static final double MAX_DISTANCE_SQR = 64 * 64;
    private static final int MAX_LAYERS = 16;

    private static ItemModelResolver resolver;

    public static void setResolver(ItemModelResolver itemModelResolver) {
        resolver = itemModelResolver;
    }

    static boolean isReady() {
        return resolver != null;
    }

    /** Null when there is nothing to draw. */
    public static BackLoad extract(Player player, double distanceSqr) {
        if (resolver == null || distanceSqr > MAX_DISTANCE_SQR || player.isInvisible() || player.isSpectator()) {
            return null;
        }
        List<ItemStack> visible = player == Minecraft.getInstance().player
                ? PackLoad.of(player).items().stream().map(PackAttachments::toVisible).toList()
                : player.getAttachedOrElse(PackAttachments.VISIBLE_LOAD, List.of());
        ItemStack worn = player.getItemBySlot(EquipmentSlot.CHEST);
        boolean hasFrame = Settings.client().isFrame(worn);
        if (visible.isEmpty() && !hasFrame) {
            return null;
        }

        List<Layer> layers = new ArrayList<>();
        for (ItemStack stack : visible.subList(0, Math.min(visible.size(), MAX_LAYERS))) {
            layers.add(new Layer(resolve(player, stack), stack.getCount()));
        }
        List<ItemStackRenderState> attachments = hasFrame ? Attachments.fitted(worn).stream().map(stack -> resolve(player, stack)).toList() : List.of();
        float balance = player.getAttachedOrElse(PackAttachments.BALANCE, 0) / (float) PackAttachments.BALANCE_STEPS;
        return new BackLoad(layers, hasFrame ? resolve(player, worn) : null, attachments, Math.clamp(balance, -1F, 1F));
    }

    static ItemStackRenderState resolve(LivingEntity carrier, ItemStack stack) {
        ItemStackRenderState state = new ItemStackRenderState();
        resolver.updateForLiving(state, stack, ItemDisplayContext.FIXED, carrier);
        return state;
    }
}
