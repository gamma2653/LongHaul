package net.longhaul.client.hud;

import net.longhaul.pack.PackAttachments;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;

/** An arc over the crosshair with a marker that slides toward the side you are falling. Hidden while steady. */
public final class BalanceHud {
    private static final float SHOW_FROM = 0.08F;
    private static final int RADIUS = 34;
    private static final float SPREAD = 60 * Mth.DEG_TO_RAD;
    private static final int GREEN = 0xFF6ABE30;
    private static final int YELLOW = 0xFFFBF236;
    private static final int RED = 0xFFD9322E;

    private static float shown;

    private BalanceHud() {
    }

    /** Last synced balance, -1 to 1. */
    public static float balance(LocalPlayer player) {
        return player.getAttachedOrElse(PackAttachments.BALANCE, 0) / (float) PackAttachments.BALANCE_STEPS;
    }

    /** The same, eased between the server's updates. */
    public static float smoothed() {
        return shown;
    }

    public static void extract(GuiGraphicsExtractor graphics) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            return;
        }
        shown += (balance(client.player) - shown) * Math.min(1, graphics.deltaTracker().getGameTimeDeltaTicks() * 0.5F);
        if (Math.abs(shown) < SHOW_FROM) {
            return;
        }
        int cx = graphics.guiWidth() / 2;
        int cy = graphics.guiHeight() / 2;
        for (int i = -24; i <= 24; i++) {
            float at = i / 24F;
            dot(graphics, cx, cy, at, 2, ARGB.color(200, color(Math.abs(at))));
        }
        dot(graphics, cx, cy, shown, 6, 0xFF000000);
        dot(graphics, cx, cy, shown, 4, color(Math.abs(shown)));
    }

    private static void dot(GuiGraphicsExtractor graphics, int cx, int cy, float at, int size, int color) {
        int x = cx + Math.round(Mth.sin(at * SPREAD) * RADIUS);
        int y = cy - Math.round(Mth.cos(at * SPREAD) * RADIUS);
        graphics.fill(x - size / 2, y - size / 2, x - size / 2 + size, y - size / 2 + size, color);
    }

    public static int color(float danger) {
        return danger < 0.5F
                ? ARGB.linearLerp(danger * 2, GREEN, YELLOW)
                : ARGB.linearLerp(Math.min(danger * 2 - 1, 1), YELLOW, RED);
    }
}
