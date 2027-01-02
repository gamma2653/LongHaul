package net.longhaul.client.hud;

import java.util.ArrayList;
import java.util.List;
import net.longhaul.road.Haul;
import net.longhaul.road.Journey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

/** A strip along the top of the screen with where you are going, and a tick for the easiest way there. */
public final class WaymarkHud {
    private static final int STORY = 0xFFE8B64C;
    private static final int ORDER = 0xFF6FB7E8;
    private static final int NEXT = 0xFFDDDDDD;
    private static final int WAY = 0xFF6ABE30;
    private static final int HALF = 80;
    /** Degrees either side that the strip covers. */
    private static final float SPAN = 90;
    /** Points of the route to look ahead, so the tick doesn't jitter. */
    private static final int AHEAD = 2;

    /** Toggled in the journal. */
    public static boolean shown = true;

    private record Mark(String name, BlockPos pos, int color, Haul haul) {
    }

    private WaymarkHud() {
    }

    public static void extract(GuiGraphicsExtractor graphics) {
        Minecraft client = Minecraft.getInstance();
        LocalPlayer player = client.player;
        if (!shown || player == null || player.level().dimension() != Level.OVERWORLD) {
            return;
        }
        Journey journey = Journey.of(player);
        List<Mark> marks = new ArrayList<>();
        journey.story().ifPresent(h -> marks.add(new Mark(h.toName(), h.toPos(), STORY, h)));
        journey.order().ifPresent(h -> marks.add(new Mark(h.toName(), h.toPos(), ORDER, h)));
        Journey.Waymark next = player.getAttached(Journey.WAYMARK);
        if (marks.isEmpty() && next != null) {
            marks.add(new Mark(next.name(), next.pos(), NEXT, null));
        }
        if (marks.isEmpty()) {
            return;
        }

        int cx = graphics.guiWidth() / 2;
        graphics.fill(cx - HALF - 2, 5, cx + HALF + 2, 12, 0x80000000);
        graphics.fill(cx, 5, cx + 1, 12, 0x60FFFFFF);
        int textY = 15;
        for (Mark mark : marks) {
            if (mark.haul != null && !mark.haul.route().path().isEmpty()) {
                int x = cx + offset(player, waypoint(player, mark.haul.route().path()));
                graphics.fill(x - 1, 10, x + 2, 12, WAY);
            }
            int x = cx + offset(player, mark.pos);
            graphics.fill(x - 2, 6, x + 3, 11, 0xFF000000);
            graphics.fill(x - 1, 7, x + 2, 10, mark.color);

            int distance = (int) Math.hypot(mark.pos.getX() + 0.5 - player.getX(), mark.pos.getZ() + 0.5 - player.getZ());
            Component line = Component.translatable("screen.longhaul.waymark", Component.translatable(mark.name), distance);
            if (mark.haul != null && mark.haul.deadline() >= 0) {
                long now = player.level().getGameTime();
                line = mark.haul.isLate(now) ? Component.translatable("screen.longhaul.waymark_late", line)
                        : Component.translatable("screen.longhaul.waymark_timed", line, mark.haul.timeLeft(now));
            }
            graphics.centeredText(client.font, line, cx, textY, mark.color);
            textY += 10;
        }
    }

    private static int offset(LocalPlayer player, BlockPos to) {
        double yaw = Math.toDegrees(Math.atan2(-(to.getX() + 0.5 - player.getX()), to.getZ() + 0.5 - player.getZ()));
        float off = Mth.wrapDegrees((float) yaw - player.getYRot());
        return Math.round(Math.clamp(off / SPAN, -1F, 1F) * HALF);
    }

    /** The point of the route a little beyond the nearest one. */
    private static BlockPos waypoint(LocalPlayer player, List<BlockPos> path) {
        int nearest = 0;
        double best = Double.MAX_VALUE;
        for (int i = 0; i < path.size(); i++) {
            double d = Math.hypot(path.get(i).getX() - player.getX(), path.get(i).getZ() - player.getZ());
            if (d < best) {
                best = d;
                nearest = i;
            }
        }
        return path.get(Math.min(path.size() - 1, nearest + AHEAD));
    }
}
