package net.longhaul.client.mixin;

import net.longhaul.client.hud.AnimalHud;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractMountInventoryScreen;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Says which row of chest slots hangs on which side, and what it weighs. */
@Mixin(AbstractMountInventoryScreen.class)
abstract class AbstractMountInventoryScreenMixin {
    @Shadow
    @Final
    protected LivingEntity mount;

    @Inject(method = "extractBackground", at = @At("TAIL"))
    private void longhaul$weighSides(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        AnimalHud.sides(graphics, mount);
    }
}
