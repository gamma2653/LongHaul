package net.longhaul.menu;

import net.longhaul.LongHaul;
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
}
