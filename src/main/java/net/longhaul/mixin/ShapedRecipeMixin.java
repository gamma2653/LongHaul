package net.longhaul.mixin;

import net.longhaul.data.Settings;
import net.longhaul.item.ModItems;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.ShapedRecipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Making a better frame out of an old one keeps what was fitted to it. */
@Mixin(ShapedRecipe.class)
abstract class ShapedRecipeMixin {
    @Inject(method = "assemble(Lnet/minecraft/world/item/crafting/CraftingInput;)Lnet/minecraft/world/item/ItemStack;", at = @At("RETURN"))
    private void longhaul$keepAttachments(CraftingInput input, CallbackInfoReturnable<ItemStack> cir) {
        for (ItemStack ingredient : input.items()) {
            if (ingredient.has(ModItems.FITTED) && Settings.server().isFrame(cir.getReturnValue())) {
                cir.getReturnValue().set(ModItems.FITTED, ingredient.get(ModItems.FITTED));
                return;
            }
        }
    }
}
