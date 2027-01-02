package net.longhaul.works;

import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.longhaul.data.Settings;
import net.longhaul.pack.PackSlots;
import net.longhaul.road.Deliveries;
import net.longhaul.road.OutpostView;
import net.longhaul.road.Outposts;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

/**
 * Building on outpost land. How many blocks a player may have standing there depends on their standing with the people
 * who live there. Taking your own blocks away gives the room back. Long Haul's own structures are for everyone, so
 * they are always welcome.
 */
public final class Territories {
    private Territories() {
    }

    public static void init() {
        PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
            if (level.dimension() == Level.OVERWORLD && level.getServer() != null) {
                BuiltBlocks.get(level.getServer()).remove(pos);
            }
        });
    }

    private static Outposts.Outpost land(ServerPlayer player, BlockPos pos) {
        return player.level().dimension() == Level.OVERWORLD && Settings.server().config().territory().enabled()
                ? Outposts.get(player.level().getServer()).at(pos) : null;
    }

    /** Whether one more block may go here. Tells the player if not. */
    public static boolean mayPlace(ServerPlayer player, BlockPos pos, Block block) {
        if (PackSlots.isExempt(player) || ModBlocks.isWork(block)) {
            return true;
        }
        Outposts.Outpost land = land(player, pos);
        if (land == null) {
            return true;
        }
        OutpostView.Land here = Deliveries.land(player, land);
        if (here.limit() >= 0 && here.used() >= here.limit()) {
            BuiltBlocks.get(player.level().getServer()).prune(player);
            here = Deliveries.land(player, land);
        }
        if (here.limit() < 0 || here.used() < here.limit()) {
            return true;
        }
        if (player.connection != null) {
            // The top tier can have a limit too, and then there is nothing more to earn.
            player.sendOverlayMessage(here.next() < 0
                    ? Component.translatable("message.longhaul.land_full_top", Component.translatable(land.name), here.limit())
                    : Component.translatable("message.longhaul.land_full", Component.translatable(land.name), here.limit(), here.next()));
        }
        return false;
    }

    public static void placed(ServerPlayer player, BlockPos pos, Block block) {
        if (player.level().dimension() != Level.OVERWORLD) {
            return;
        }
        BuiltBlocks built = BuiltBlocks.get(player.level().getServer());
        if (block == ModBlocks.CAIRN) {
            built.addCairn(player, pos);
        } else if (ModBlocks.isWork(block)) {
            built.add(player, pos, true);
        } else if (land(player, pos) != null && !PackSlots.isExempt(player)) {
            built.add(player, pos, false);
        } else {
            built.remove(pos);
        }
    }
}
