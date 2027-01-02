package net.longhaul.client.screen;

import java.util.ArrayList;
import java.util.List;
import net.longhaul.road.Cargo;
import net.longhaul.road.LoadCheck;
import net.longhaul.road.Route;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

/** Drawing shared by the outpost, keeper and journal screens. */
final class Ui {
    static final int TEXT = 0xFFE8E0D0;
    static final int DIM = 0xFFA89E8C;
    static final int GOLD = 0xFFE8B64C;
    static final int GOOD = 0xFF8FCB5A;
    static final int WARN = 0xFFF0924A;
    static final int BAD = 0xFFE0705A;
    private static final int LINE = 10;
    /** Height of a route's profile with the gap below it. */
    private static final int PROFILE = 29;
    /** Width of a tooltip with a text that was cut short. */
    private static final int TOOLTIP = 200;
    /** How many tabs fit above a panel. */
    static final int TABS = 5;
    static final int TAB_HEIGHT = 20;

    private Ui() {
    }

    static int tabWidth(int panel) {
        return panel / TABS - 2;
    }

    static int tabX(int left, int panel, int index) {
        return left + 1 + index * (panel / TABS);
    }

    static void panel(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        graphics.fill(x, y, x + width, y + height, 0xE81C1712);
        graphics.outline(x, y, width, height, 0xFF6B4A2B);
        graphics.outline(x + 1, y + 1, width - 2, height - 2, 0xFF2E231A);
    }

    /** Draws wrapped text and returns the y below it. */
    static int text(GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, int width, int color) {
        for (FormattedCharSequence line : font.split(text, width)) {
            graphics.text(font, line, x, y, color, false);
            y += LINE;
        }
        return y;
    }

    /** How high {@link #text} gets. */
    static int height(Font font, Component text, int width) {
        return font.split(text, width).size() * LINE;
    }

    /** Like {@link #text}, but cut short with an ellipsis if it would get higher than this. Pointing at it then shows all of it. */
    static int textWithin(GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, int width, int height, int color) {
        List<FormattedCharSequence> lines = font.split(text, width);
        int shown = Math.max(1, height / LINE);
        if (lines.size() <= shown) {
            return text(graphics, font, text, x, y, width, color);
        }
        int top = y;
        for (FormattedCharSequence line : lines.subList(0, shown - 1)) {
            graphics.text(font, line, x, y, color, false);
            y += LINE;
        }
        String last = font.plainSubstrByWidth(string(lines.get(shown - 1)), width - font.width("...")).stripTrailing() + "...";
        graphics.text(font, last, x, y, color, false);
        y += LINE;

        Minecraft client = Minecraft.getInstance();
        int mouseX = (int) client.mouseHandler.getScaledXPos(client.getWindow());
        int mouseY = (int) client.mouseHandler.getScaledYPos(client.getWindow());
        if (mouseX >= x && mouseX < x + width && mouseY >= top && mouseY < y) {
            List<Component> all = new ArrayList<>();
            for (FormattedCharSequence line : font.split(text, TOOLTIP)) {
                all.add(Component.literal(string(line)));
            }
            graphics.setComponentTooltipForNextFrame(font, all, mouseX, mouseY);
        }
        return y;
    }

    private static String string(FormattedCharSequence line) {
        StringBuilder out = new StringBuilder();
        line.accept((index, style, codePoint) -> {
            out.appendCodePoint(codePoint);
            return true;
        });
        return out.toString();
    }

    /** One line, ending in an ellipsis if there is more. */
    static void line(GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, int width, int color) {
        String all = text.getString();
        String shown = font.width(all) <= width ? all : font.plainSubstrByWidth(all, width - font.width("...")).stripTrailing() + "...";
        graphics.text(font, Component.literal(shown), x, y, color, false);
    }

    /** How many numbered pages a text has: key.1, key.2 and so on. */
    static int pages(String key) {
        int count = 0;
        while (Language.getInstance().has(key + (count + 1))) {
            count++;
        }
        return count;
    }

    /** Icons with counts, slots and weight. Returns the y below. */
    static int cargo(GuiGraphicsExtractor graphics, Font font, List<Cargo> cargo, LoadCheck check, int x, int y) {
        int at = x;
        for (Cargo c : cargo) {
            graphics.item(new ItemStack(BuiltInRegistries.ITEM.getValue(c.item())), at, y);
            String count = "x" + c.count();
            graphics.text(font, count, at + 17, y + 5, TEXT, false);
            at += 21 + font.width(count);
            if (at > x + 270) {
                break;
            }
        }
        load(graphics, font, check, x, y + 19);
        return y + 19 + LINE;
    }

    /** Slots and weight of a load against what the carrier has for it, each a warning if it's too much. */
    static void load(GuiGraphicsExtractor graphics, Font font, LoadCheck check, int x, int y) {
        Component slots = Component.translatable("screen.longhaul.slots", check.needed(), check.free());
        graphics.text(font, slots, x, y, check.fits() ? DIM : WARN, false);
        x += font.width(slots) + 4;
        Component weight = Component.translatable("screen.longhaul.load", Math.round(check.load()), Math.round(check.total()), Math.round(check.rating()));
        graphics.text(font, weight, x, y, check.overloads() ? WARN : DIM, false);
        if (check.aside() > 0) {
            graphics.text(font, Component.translatable("screen.longhaul.on_animals", check.aside()), x + font.width(weight) + 4, y, DIM, false);
        }
    }

    /** What a road tool could do for this route. Returns the y below. */
    static int works(GuiGraphicsExtractor graphics, Font font, Route route, int x, int y, int width) {
        for (Route.Work work : route.works()) {
            BlockPos start = route.path().getFirst();
            int dx = work.from().getX() - start.getX();
            int dz = work.from().getZ() - start.getZ();
            // As for a player's yaw: south is 0, and west comes next.
            int direction = Math.floorMod(Math.round(Math.toDegrees(Math.atan2(-dx, dz)) / 45), 8);
            y = text(graphics, font, Component.translatable("screen.longhaul.crossing." + work.kind().getSerializedName(), Math.round(Math.hypot(dx, dz)),
                    Component.translatable("screen.longhaul.direction." + direction), work.size(), work.saves()), x, y, width, GOOD);
        }
        return y;
    }

    /** The lie of the land along a route, start on the left. */
    static void profile(GuiGraphicsExtractor graphics, Route route, int x, int y, int width, int height) {
        List<BlockPos> path = route.path();
        graphics.fill(x, y, x + width, y + height, 0xFF120E0A);
        if (path.size() < 2) {
            return;
        }
        int low = path.stream().mapToInt(BlockPos::getY).min().orElse(0);
        // At least 32 blocks from top to bottom, so gentle ground looks gentle.
        int span = Math.max(32, path.stream().mapToInt(BlockPos::getY).max().orElse(0) - low);
        for (int i = 0; i < width; i++) {
            float at = i * (path.size() - 1) / (width - 1F);
            int index = Math.min((int) at, path.size() - 2);
            float ground = path.get(index).getY() + (path.get(index + 1).getY() - path.get(index).getY()) * (at - index);
            int top = y + height - 2 - Math.round((ground - low) / span * (height - 5));
            graphics.fill(x + i, top, x + i + 1, y + height, 0xFF4A3A28);
            graphics.fill(x + i, top, x + i + 1, top + 1, GOLD);
        }
    }

    /** The lie of the land with the route in words below. Returns the y below. */
    static int route(GuiGraphicsExtractor graphics, Font font, Route route, List<Cargo> cargo, int x, int y, int width) {
        profile(graphics, route, x, y, width, PROFILE - 3);
        return routeText(graphics, font, route, cargo, x, y + PROFILE, width);
    }

    /** As much of {@link #route} as there is room for: all of it, only the words, or nothing. */
    static void routeWithin(GuiGraphicsExtractor graphics, Font font, Route route, List<Cargo> cargo, int x, int y, int width, int height) {
        // Letters are 2 lower than a line.
        int words = (font.split(way(route), width).size() + font.split(difficulty(route, cargo), width).size()) * LINE - 2;
        if (PROFILE + words <= height) {
            route(graphics, font, route, cargo, x, y, width);
        } else if (words <= height) {
            routeText(graphics, font, route, cargo, x, y, width);
        }
    }

    private static int routeText(GuiGraphicsExtractor graphics, Font font, Route route, List<Cargo> cargo, int x, int y, int width) {
        y = text(graphics, font, way(route), x, y, width, TEXT);
        return text(graphics, font, difficulty(route, cargo), x, y, width, GOLD);
    }

    private static Component way(Route route) {
        return Component.translatable("screen.longhaul.route", route.distance(), route.climb(), route.grade(), route.steepest());
    }

    /** On one line, because the offer has none to spare. */
    private static Component difficulty(Route route, List<Cargo> cargo) {
        int difficulty = Math.round(route.effort() * Cargo.loadFactor(cargo));
        return route.water() == 0 ? Component.translatable("screen.longhaul.difficulty", difficulty)
                : Component.translatable("screen.longhaul.difficulty_water", difficulty, route.water());
    }
}
