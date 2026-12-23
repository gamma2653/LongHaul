package net.longhaul.pack;

import net.minecraft.world.entity.player.Player;

/** Something that keeps a player's cargo dry. Asked on both sides. */
public interface CargoCover {
    boolean covers(Player player);

    static void register(CargoCover cover) {
        Exposure.COVERS.add(cover);
    }

    static boolean isCovered(Player player) {
        return Exposure.COVERS.stream().anyMatch(cover -> cover.covers(player));
    }
}
