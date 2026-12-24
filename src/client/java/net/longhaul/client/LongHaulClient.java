package net.longhaul.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.longhaul.LongHaul;
import net.longhaul.client.hud.AnimalHud;
import net.longhaul.client.hud.BalanceHud;
import net.longhaul.client.hud.LoadHud;
import net.longhaul.client.hud.WaymarkHud;
import net.longhaul.client.map.MapTiles;
import net.longhaul.client.render.AnimalBackLoadLayer;
import net.longhaul.client.render.BackLoad;
import net.longhaul.client.render.BackLoadLayer;
import net.longhaul.client.render.RaiderLoadLayer;
import net.longhaul.client.screen.KeeperScreen;
import net.longhaul.client.screen.OutpostScreen;
import net.longhaul.client.screen.PackScreen;
import net.longhaul.data.Settings;
import net.longhaul.keeper.KeeperView;
import net.longhaul.map.MapTilePayload;
import net.longhaul.map.MapView;
import net.longhaul.menu.ModMenus;
import net.longhaul.net.SettingsPayload;
import net.longhaul.road.OutpostView;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.entity.DonkeyRenderer;
import net.minecraft.client.renderer.entity.IllagerRenderer;
import net.minecraft.client.renderer.entity.LlamaRenderer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.core.WritableRegistry;

/** Client entrypoint: keybinds, HUD, pack screen, back-load rendering. */
public class LongHaulClient implements ClientModInitializer {
    @Override
    @SuppressWarnings("unchecked")
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(SettingsPayload.TYPE,
                (payload, context) -> Settings.setClient(payload.settings()));
        ClientPlayNetworking.registerGlobalReceiver(OutpostView.TYPE,
                (payload, context) -> context.client().gui.setScreen(new OutpostScreen(payload)));
        ClientPlayNetworking.registerGlobalReceiver(KeeperView.TYPE, (payload, context) -> KeeperScreen.receive(context.client(), payload));

        ClientPlayNetworking.registerGlobalReceiver(MapView.TYPE, (payload, context) -> MapTiles.setView(payload));
        ClientPlayNetworking.registerGlobalReceiver(MapTilePayload.TYPE, (payload, context) -> MapTiles.set(payload.key(), payload.colors()));
        ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> client.execute(MapTiles::clear));

        PackKeys.init();
        LoadSounds.init();
        MenuScreens.register((WritableRegistry<MenuScreens.ScreenConstructor<?, ?>>) BuiltInClientRegistries.MENU_SCREEN,
                ModMenus.PACK, PackScreen::new);
        ItemTooltipCallback.EVENT.register(HaulTooltips::append);

        HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, LongHaul.id("balance"), BalanceHud::extract);
        HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, LongHaul.id("load"), LoadHud::extract);
        HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, LongHaul.id("animals"), AnimalHud::extract);
        HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, LongHaul.id("waymarks"), WaymarkHud::extract);

        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer instanceof AvatarRenderer<?> avatarRenderer) {
                BackLoad.setResolver(context.getItemModelResolver());
                helper.register(new BackLoadLayer(avatarRenderer));
            } else if (renderer instanceof DonkeyRenderer<?> donkeys) {
                helper.register(new AnimalBackLoadLayer<>(donkeys));
            } else if (renderer instanceof IllagerRenderer<?, ?> illagers) {
                helper.register(new RaiderLoadLayer<>(illagers));
            } else if (renderer instanceof LlamaRenderer llamas) {
                helper.register(new AnimalBackLoadLayer<>(llamas));
            }
        });
    }
}
