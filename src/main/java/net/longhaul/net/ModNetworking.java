package net.longhaul.net;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.longhaul.balance.BalanceSystem;
import net.longhaul.data.Settings;
import net.longhaul.item.WindVent;
import net.longhaul.keeper.KeeperBusiness;
import net.longhaul.keeper.KeeperView;
import net.longhaul.map.MapRequestPayload;
import net.longhaul.map.MapSystem;
import net.longhaul.map.MapTilePayload;
import net.longhaul.map.MapView;
import net.longhaul.menu.ModMenus;
import net.longhaul.road.Deliveries;
import net.longhaul.road.OutpostView;

public final class ModNetworking {
    private ModNetworking() {
    }

    public static void init() {
        PayloadTypeRegistry.clientboundPlay().register(SettingsPayload.TYPE, SettingsPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(OutpostView.TYPE, OutpostView.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(MapView.TYPE, MapView.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(MapTilePayload.TYPE, MapTilePayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(MapRequestPayload.TYPE, MapRequestPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(OutpostActionPayload.TYPE, OutpostActionPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(LeanPayload.TYPE, LeanPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(OpenPackPayload.TYPE, OpenPackPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(AttachmentPayload.TYPE, AttachmentPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(KeeperView.TYPE, KeeperView.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(KeeperActionPayload.TYPE, KeeperActionPayload.CODEC);

        ServerLifecycleEvents.SYNC_DATA_PACK_CONTENTS.register((player, joined) -> {
            if (ServerPlayNetworking.canSend(player, SettingsPayload.TYPE)) {
                ServerPlayNetworking.send(player, new SettingsPayload(Settings.server()));
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(LeanPayload.TYPE,
                (payload, context) -> BalanceSystem.setLean(context.player(), payload.direction()));
        ServerPlayNetworking.registerGlobalReceiver(OpenPackPayload.TYPE,
                (payload, context) -> ModMenus.openPack(context.player()));
        ServerPlayNetworking.registerGlobalReceiver(MapRequestPayload.TYPE,
                (payload, context) -> MapSystem.request(context.player(), payload.all()));
        ServerPlayNetworking.registerGlobalReceiver(OutpostActionPayload.TYPE,
                (payload, context) -> Deliveries.act(context.player(), payload));
        ServerPlayNetworking.registerGlobalReceiver(AttachmentPayload.TYPE, (payload, context) -> {
            switch (payload.action()) {
                case BLOW -> WindVent.blow(context.player());
                case CRAFT -> ModMenus.openCrafting(context.player());
                case SMELT -> ModMenus.openFurnace(context.player());
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(KeeperActionPayload.TYPE,
                (payload, context) -> KeeperBusiness.act(context.player(), payload));
    }
}
