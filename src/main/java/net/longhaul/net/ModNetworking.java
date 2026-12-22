package net.longhaul.net;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.longhaul.balance.BalanceSystem;
import net.longhaul.data.Settings;
import net.longhaul.menu.ModMenus;
import net.longhaul.road.Deliveries;
import net.longhaul.road.OutpostView;

public final class ModNetworking {
    private ModNetworking() {
    }

    public static void init() {
        PayloadTypeRegistry.clientboundPlay().register(SettingsPayload.TYPE, SettingsPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(OutpostView.TYPE, OutpostView.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(OutpostActionPayload.TYPE, OutpostActionPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(LeanPayload.TYPE, LeanPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(OpenPackPayload.TYPE, OpenPackPayload.CODEC);

        ServerLifecycleEvents.SYNC_DATA_PACK_CONTENTS.register((player, joined) -> {
            if (ServerPlayNetworking.canSend(player, SettingsPayload.TYPE)) {
                ServerPlayNetworking.send(player, new SettingsPayload(Settings.server()));
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(LeanPayload.TYPE,
                (payload, context) -> BalanceSystem.setLean(context.player(), payload.direction()));
        ServerPlayNetworking.registerGlobalReceiver(OpenPackPayload.TYPE,
                (payload, context) -> ModMenus.openPack(context.player()));
        ServerPlayNetworking.registerGlobalReceiver(OutpostActionPayload.TYPE,
                (payload, context) -> Deliveries.act(context.player(), payload));
    }
}
