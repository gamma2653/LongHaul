package net.longhaul.client.screen;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.longhaul.client.PackKeys;
import net.longhaul.client.map.MapTiles;
import net.longhaul.map.Atlas;
import net.longhaul.map.MapRequestPayload;
import net.longhaul.map.MapView;
import net.longhaul.road.Haul;
import net.longhaul.road.Journey;
import net.longhaul.road.Route;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

/** Everywhere you have been: the land, what it's called, who lives there, the roads you've walked and what you've built. */
public class MapScreen extends Screen {
    private static final int EDGE = 12;
    private static final int FOOT = 26;
    private static final int UNKNOWN = 0xFF1A1510;
    /** Land by standing, from a stranger's to your own. */
    private static final int[] TIERS = {0xB08A78, 0xC9A35A, 0xB9C25A, 0x8FCB5A, 0x5ACBA0};
    private static final int WALKED = 0xFFE8B64C;
    private static final int STORY = 0xFFFFF0C0;
    private static final int ORDER = 0xFF6FB7E8;
    private static final int DETOUR = 0xFF9FDD70;
    private static final int RAIDERS = 0xFFD0453A;
    private static final int WORKS = 0xFFFF7ACB;
    /** How often to ask for news, in ticks. A big map comes in over several answers. */
    private static final int REFRESH = 20;
    /** Blocks of the Overworld to one of the Nether. */
    private static final int NETHER_SCALE = 8;
    /** Kept while the game runs, so the map opens as you left it. */
    private static float zoom = 0.5F;

    private double centreX;
    private double centreZ;
    private int ticks;

    public MapScreen() {
        super(Component.translatable("screen.longhaul.map"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        if (ticks == 0) {
            centre();
            request(true);
        }
        int y = height - EDGE - 20;
        addRenderableWidget(Button.builder(Component.translatable("button.longhaul.journal"), b -> minecraft.gui.setScreen(new JournalScreen()))
                .bounds(width - EDGE - 6 - 60, y, 60, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("button.longhaul.centre"), b -> centre())
                .bounds(width - EDGE - 6 - 124, y, 60, 18).build());
    }

    /** On the player, or from the Nether on where a portal would take them. */
    private void centre() {
        int scale = minecraft.player.level().dimension() == Level.NETHER ? NETHER_SCALE : 1;
        centreX = minecraft.player.getX() * scale;
        centreZ = minecraft.player.getZ() * scale;
    }

    private static void request(boolean all) {
        if (ClientPlayNetworking.canSend(MapRequestPayload.TYPE)) {
            ClientPlayNetworking.send(new MapRequestPayload(all));
        }
    }

    @Override
    public void tick() {
        if (++ticks % REFRESH == 0) {
            request(false);
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (PackKeys.MAP.matches(event)) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (super.mouseDragged(event, dx, dy)) {
            return true;
        }
        centreX -= dx / zoom;
        centreZ -= dy / zoom;
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (scrollY == 0) {
            return true; // Sideways.
        }
        float before = zoom;
        zoom = Math.clamp(zoom * (scrollY > 0 ? 1.25F : 0.8F), 0.06F, 4F);
        // Keep what is under the mouse where it is.
        double fromX = x - middleX();
        double fromY = y - middleY();
        centreX += fromX / before - fromX / zoom;
        centreZ += fromY / before - fromY / zoom;
        return true;
    }

    private double middleX() {
        return width / 2.0;
    }

    private double middleY() {
        return EDGE + (height - 2 * EDGE - FOOT) / 2.0;
    }

    private int x(double blockX) {
        return (int) Math.round(middleX() + (blockX - centreX) * zoom);
    }

    private int y(double blockZ) {
        return (int) Math.round(middleY() + (blockZ - centreZ) * zoom);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        Ui.panel(graphics, EDGE, EDGE, width - 2 * EDGE, height - 2 * EDGE);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        int left = EDGE + 3;
        int top = EDGE + 3;
        int right = width - EDGE - 3;
        int bottom = height - EDGE - FOOT;
        graphics.fill(left, top, right, bottom, UNKNOWN);

        graphics.enableScissor(left, top, right, bottom);
        tiles(graphics, left, top, right, bottom);
        MapView view = MapTiles.view();
        MapView.Place hovered = null;
        if (view != null) {
            hovered = overlay(graphics, view);
            // What is cut off at the edge isn't there to point at.
            if (mouse(true) < left || mouse(true) >= right || mouse(false) < top || mouse(false) >= bottom) {
                hovered = null;
            }
        }
        if (minecraft.player.level().dimension() == Level.OVERWORLD) {
            you(graphics);
        }
        graphics.disableScissor();

        if (MapTiles.isEmpty()) {
            Component empty = Component.translatable("screen.longhaul.map_empty");
            graphics.text(font, empty, (width - font.width(empty)) / 2, (top + bottom) / 2, Ui.DIM, false);
        }
        graphics.text(font, Component.translatable("screen.longhaul.map_help"), EDGE + 8, height - EDGE - 15, Ui.DIM, false);
        if (hovered != null) {
            describe(graphics, hovered);
        }
    }

    private void tiles(GuiGraphicsExtractor graphics, int left, int top, int right, int bottom) {
        int minX = Mth.floor((centreX + (left - middleX()) / zoom) / Atlas.SPAN);
        int maxX = Mth.floor((centreX + (right - middleX()) / zoom) / Atlas.SPAN);
        int minZ = Mth.floor((centreZ + (top - middleY()) / zoom) / Atlas.SPAN);
        int maxZ = Mth.floor((centreZ + (bottom - middleY()) / zoom) / Atlas.SPAN);
        for (int tx = minX; tx <= maxX; tx++) {
            for (int tz = minZ; tz <= maxZ; tz++) {
                Identifier texture = MapTiles.get(Atlas.key(tx, tz));
                if (texture != null) {
                    // Corners are rounded one by one, so that neighbours always meet.
                    int x0 = x(tx * (double) Atlas.SPAN);
                    int y0 = y(tz * (double) Atlas.SPAN);
                    graphics.blit(GuiPipeline.TEXTURED, texture, x0, y0, 0, 0, x((tx + 1.0) * Atlas.SPAN) - x0, y((tz + 1.0) * Atlas.SPAN) - y0,
                            Atlas.TILE, Atlas.TILE, Atlas.TILE, Atlas.TILE);
                }
            }
        }
    }

    private MapView.Place overlay(GuiGraphicsExtractor graphics, MapView view) {
        if (view.landRadius() >= 0) {
            for (MapView.Place place : view.places()) {
                if (place.tier() >= 0) {
                    int color = TIERS[Math.min(place.tier(), TIERS.length - 1)];
                    int x0 = x(((place.pos().getX() >> 4) - view.landRadius()) * 16);
                    int y0 = y(((place.pos().getZ() >> 4) - view.landRadius()) * 16);
                    int size = Math.round((2 * view.landRadius() + 1) * 16 * zoom);
                    graphics.fill(x0, y0, x0 + size, y0 + size, 0x38000000 | color);
                    graphics.outline(x0, y0, size, size, 0xA0000000 | color);
                }
            }
        }
        int dot = Math.max(1, Math.round(Atlas.SCALE * zoom));
        for (BlockPos work : view.works()) {
            graphics.fill(x(work.getX()), y(work.getZ()), x(work.getX()) + dot, y(work.getZ()) + dot, WORKS);
        }
        view.routes().forEach(route -> route(graphics, route, WALKED, false));
        Journey journey = Journey.of(minecraft.player);
        view.detours().forEach(route -> route(graphics, route, DETOUR, true));
        journey.story().map(Haul::route).ifPresent(route -> route(graphics, route.path(), STORY, true));
        journey.order().map(Haul::route).ifPresent(route -> route(graphics, route.path(), ORDER, true));
        journey.story().map(Haul::route).ifPresent(route -> route.works().forEach(work -> crossing(graphics, work)));

        for (BlockPos cairn : view.cairns()) {
            int cx = x(cairn.getX() + 0.5);
            int cy = y(cairn.getZ() + 0.5);
            graphics.fill(cx - 3, cy + 1, cx + 4, cy + 3, 0xFF000000);
            graphics.fill(cx - 2, cy - 2, cx + 3, cy + 1, 0xFF000000);
            graphics.fill(cx - 2, cy + 1, cx + 3, cy + 2, 0xFFD8D8D0);
            graphics.fill(cx - 1, cy - 1, cx + 2, cy + 1, 0xFFB0B0A8);
        }

        List<int[]> taken = new ArrayList<>();
        if (minecraft.player.level().dimension() == Level.OVERWORLD) {
            block(taken, x(minecraft.player.getX()), y(minecraft.player.getZ()));
        }
        view.places().forEach(place -> block(taken, x(place.pos().getX() + 0.5), y(place.pos().getZ() + 0.5)));
        MapView.Place hovered = null;
        for (MapView.Place place : view.places()) {
            int px = x(place.pos().getX() + 0.5);
            int py = y(place.pos().getZ() + 0.5);
            int color = switch (place.kind()) {
                case STATION -> WALKED;
                case CAMP -> 0xFFE07B39;
                case VILLAGE -> 0xFFDDDDDD;
                case RAIDERS -> RAIDERS;
            };
            graphics.fill(px - 3, py - 3, px + 4, py + 4, 0xFF000000);
            graphics.fill(px - 2, py - 2, px + 3, py + 3, color);
            if (Math.abs(mouse(true) - px) <= 5 && Math.abs(mouse(false) - py) <= 5) {
                hovered = place;
            }
            if (zoom >= 0.2F) {
                label(graphics, Component.translatable(place.name()), px, new int[] {py + 6, py - 14, py + 17}, 0xFFFFFFFF, taken);
            }
        }
        // The best known first, and any that would run into another left out.
        view.regions().stream().sorted((a, b) -> b.chunks() - a.chunks()).forEach(region -> {
            int middle = y(region.middle().getZ()) - 4;
            label(graphics, Component.literal(region.name()).withStyle(s -> s.withItalic(true)), x(region.middle().getX()),
                    new int[] {middle, middle - 14, middle + 14, middle - 28, middle + 28, middle - 42, middle + 42, middle - 56, middle + 56}, 0xFFFFE9B0, taken);
        });
        return hovered;
    }

    private double mouse(boolean across) {
        return across ? minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()) : minecraft.mouseHandler.getScaledYPos(minecraft.getWindow());
    }

    /** Keeps labels off a marker. */
    private static void block(List<int[]> taken, int x, int y) {
        taken.add(new int[] {x - 4, x + 4, y - 4});
    }

    /** Writes a name at the first of these heights where nothing is in the way, or not at all. */
    private void label(GuiGraphicsExtractor graphics, Component text, int x, int[] heights, int color, List<int[]> taken) {
        int half = font.width(text) / 2 + 2;
        for (int y : heights) {
            if (taken.stream().noneMatch(other -> x - half < other[1] && x + half > other[0] && y < other[2] + 9 && y + 9 > other[2])) {
                taken.add(new int[] {x - half, x + half, y});
                graphics.fill(x - half, y - 1, x + half, y + 9, 0x70000000);
                graphics.text(font, text, x - half + 2, y, color, false);
                return;
            }
        }
    }

    /** Where a road tool would shorten the way. */
    private void crossing(GuiGraphicsExtractor graphics, Route.Work work) {
        route(graphics, List.of(work.from(), work.to()), WORKS, false);
        int cx = x((work.from().getX() + work.to().getX()) / 2.0 + 0.5);
        int cy = y((work.from().getZ() + work.to().getZ()) / 2.0 + 0.5);
        graphics.outline(cx - 4, cy - 4, 9, 9, WORKS);
    }

    private void route(GuiGraphicsExtractor graphics, List<BlockPos> path, int color, boolean dashed) {
        for (int i = 1; i < path.size(); i++) {
            double x0 = middleX() + (path.get(i - 1).getX() - centreX) * zoom;
            double y0 = middleY() + (path.get(i - 1).getZ() - centreZ) * zoom;
            double x1 = middleX() + (path.get(i).getX() - centreX) * zoom;
            double y1 = middleY() + (path.get(i).getZ() - centreZ) * zoom;
            if (Math.max(x0, x1) < 0 || Math.min(x0, x1) > width || Math.max(y0, y1) < 0 || Math.min(y0, y1) > height) {
                continue;
            }
            int steps = Math.max(1, (int) Math.ceil(Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)) / 2));
            for (int s = 0; s < steps; s++) {
                if (!dashed || (i + s) % 3 != 0) {
                    int px = (int) Math.round(Mth.lerp(s / (double) steps, x0, x1));
                    int py = (int) Math.round(Mth.lerp(s / (double) steps, y0, y1));
                    graphics.fill(px - 1, py - 1, px + 1, py + 1, color);
                }
            }
        }
    }

    /** An arrow that points the way you face. */
    private void you(GuiGraphicsExtractor graphics) {
        double angle = Math.toRadians(minecraft.player.getYRot());
        double dx = -Math.sin(angle);
        double dz = Math.cos(angle);
        int cx = x(minecraft.player.getX());
        int cy = y(minecraft.player.getZ());
        graphics.fill(cx - 3, cy - 3, cx + 4, cy + 4, 0xFF000000);
        graphics.fill(cx - 2, cy - 2, cx + 3, cy + 3, 0xFFE0382C);
        for (int i = 3; i <= 8; i++) {
            int px = cx + (int) Math.round(dx * i);
            int py = cy + (int) Math.round(dz * i);
            graphics.fill(px - 1, py - 1, px + 2, py + 2, 0xFF000000);
            graphics.fill(px, py, px + 1, py + 1, 0xFFFFFFFF);
        }
    }

    private void describe(GuiGraphicsExtractor graphics, MapView.Place place) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable(place.name()).withColor(Ui.GOLD));
        if (place.kind() == MapView.Kind.RAIDERS) {
            lines.add(Component.translatable(place.keeper()));
            if (place.standing() > 0) {
                lines.add(Component.translatable("screen.longhaul.raiders_parcels", place.standing()).withColor(Ui.BAD));
            }
        } else if (!place.keeper().isEmpty()) {
            lines.add(Component.translatable("screen.longhaul.map_keeper", Component.translatable(place.keeper())));
        }
        if (place.kind() != MapView.Kind.RAIDERS) {
            lines.add(standing(place));
        }
        if (minecraft.player.level().dimension() == Level.OVERWORLD) {
            int distance = (int) Math.hypot(place.pos().getX() - minecraft.player.getX(), place.pos().getZ() - minecraft.player.getZ());
            lines.add(Component.translatable("screen.longhaul.map_distance", distance).withColor(Ui.DIM));
        }
        graphics.setComponentTooltipForNextFrame(font, lines, (int) mouse(true), (int) mouse(false));
    }

    private static Component standing(MapView.Place place) {
        return place.tier() < 0 ? Component.translatable("screen.longhaul.map_unlinked").withColor(Ui.DIM)
                : Component.translatable("screen.longhaul.map_standing", Component.translatable("standing.longhaul." + Math.min(place.tier(), 4)), place.standing());
    }
}
