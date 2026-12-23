package net.longhaul.menu;

import net.longhaul.LongHaul;
import net.longhaul.item.Attachments;
import net.longhaul.item.PackFurnace;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;

public final class ModMenus {
    public static final MenuType<PackMenu> PACK = Registry.register(BuiltInRegistries.MENU, LongHaul.id("pack"),
            new MenuType<>(PackMenu::new, FeatureFlags.VANILLA_SET));

    private ModMenus() {
    }

    public static void init() {
        // Loads the class, which registers the menu.
    }

    public static void openPack(ServerPlayer player) {
        if (player.isAlive() && !player.isSpectator()) {
            player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new PackMenu(id, inventory),
                    Component.translatable("container.longhaul.pack")));
        }
    }

    public static void openCrafting(ServerPlayer player) {
        if (player.isAlive() && !player.isSpectator() && Attachments.stats(player).crafting()) {
            player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new BoardMenu(id, inventory), Component.translatable("container.longhaul.crafting_board")));
        }
    }

    public static void openFurnace(ServerPlayer player) {
        // Looked up when the menu is made: closing the last one can still change what is in it.
        if (player.isAlive() && !player.isSpectator() && Attachments.stats(player).smeltTicks() > 0) {
            player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new PackFurnaceMenu(id, inventory, PackFurnace.of(player)),
                    Component.translatable("container.longhaul.pack_furnace")));
        }
    }
}
