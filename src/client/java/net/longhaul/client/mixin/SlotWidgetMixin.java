package net.longhaul.client.mixin;

import net.longhaul.menu.PackSlot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Shades main inventory slots that the worn frame doesn't reach. */
@Mixin(SlotWidget.class)
abstract class SlotWidgetMixin extends AbstractWidget {
    @Shadow
    @Final
    private Slot slot;

    private SlotWidgetMixin(int x, int y, int width, int height, Component message) {
        super(x, y, width, height, message);
    }

    @Inject(method = "extractWidgetRenderState", at = @At("HEAD"))
    private void longhaul$shadeLocked(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        if (slot instanceof PackSlot pack && pack.isActive() && pack.isLocked()) {
            graphics.fill(getX() + 1, getY() + 1, getX() + 17, getY() + 17, pack.hasItem() ? 0x60B03020 : 0x90303030);
        }
    }
}
