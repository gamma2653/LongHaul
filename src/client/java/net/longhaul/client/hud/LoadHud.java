package net.longhaul.client.hud;

import net.longhaul.pack.PackLoad;
import net.longhaul.pack.PackSlots;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;

/**
 * Your own load in first person, where you can't see your back: a small tower in the corner that tilts with your
 * balance, next to a weight bar.
 */
public final class LoadHud {
    private static final int LAYER = 7;
    private static final float ITEM_SCALE = 0.625F;
    private static final int MARGIN = 14;

    private LoadHud() {
    }

    public static void extract(GuiGraphicsExtractor graphics) {
        Minecraft client = Minecraft.getInstance();
        LocalPlayer player = client.player;
        if (player == null || !client.options.getCameraType().isFirstPerson() || PackSlots.isExempt(player)) {
            return;
        }
        PackLoad load = PackLoad.of(player);
        if (load.isEmpty()) {
            return;
        }

        int baseX = graphics.guiWidth() - MARGIN - 8;
        int baseY = graphics.guiHeight() - 8;
        graphics.pose().pushMatrix();
        graphics.pose().translate(baseX, baseY);
        graphics.pose().rotate(BalanceHud.smoothed() * 0.35F);
        graphics.fill(-7, 0, 7, 1, 0xFF6B4A2B);
        for (int i = 0; i < load.height(); i++) {
            graphics.pose().pushMatrix();
            graphics.pose().translate(-8 * ITEM_SCALE, -(i + 1) * LAYER - 2);
            graphics.pose().scale(ITEM_SCALE, ITEM_SCALE);
            graphics.item(load.items().get(i), 0, 0);
            graphics.pose().popMatrix();
        }
        graphics.pose().popMatrix();

        int barX = graphics.guiWidth() - 6;
        int barHeight = 40;
        int filled = Math.round(Math.min(load.ratio(), 1) * barHeight);
        graphics.fill(barX - 1, baseY - barHeight - 1, barX + 3, baseY + 1, 0x90000000);
        graphics.fill(barX, baseY - filled, barX + 2, baseY, weightColor(load.ratio()));
    }

    /** Green while the load costs nothing, red once it is over the frame's rating. */
    public static int weightColor(float ratio) {
        return BalanceHud.color(ratio <= 0.5F ? 0 : Math.min((ratio - 0.5F) * 2, 1));
    }
}
