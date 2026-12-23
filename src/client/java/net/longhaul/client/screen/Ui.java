package net.longhaul.client.screen;

import java.util.List;
import net.longhaul.road.Cargo;
import net.longhaul.road.Route;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

/** Drawing shared by the outpost and journal screens. */
final class Ui {
    static final int TEXT = 0xFFE8E0D0;
    static final int DIM = 0xFFA89E8C;
    static final int GOLD = 0xFFE8B64C;
    static final int GOOD = 0xFF8FCB5A;
    static final int WARN = 0xFFF0924A;
    static final int BAD = 0xFFE0705A;
    private static final int LINE = 10;

    private Ui() {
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

    /** Icons with counts, weight and height. Returns the y below. */
    static int cargo(GuiGraphicsExtractor graphics, Font font, List<Cargo> cargo, int x, int y) {
        int at = x;
        boolean fragile = false;
        for (Cargo c : cargo) {
            graphics.item(new ItemStack(BuiltInRegistries.ITEM.getValue(c.item())), at, y);
            String count = "x" + c.count();
            graphics.text(font, count, at + 17, y + 5, TEXT, false);
            at += 21 + font.width(count);
            fragile |= c.fragile();
            if (at > x + 270) {
                break;
            }
        }
        y += 19;
        Component line = Component.translatable("screen.longhaul.cargo", Cargo.parcels(cargo), Math.round(Cargo.weight(cargo)));
        graphics.text(font, line, x, y, DIM, false);
        if (fragile) {
            graphics.text(font, Component.translatable("screen.longhaul.fragile"), x + font.width(line) + 6, y, BAD, false);
        }
        return y + LINE;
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

    static int route(GuiGraphicsExtractor graphics, Font font, Route route, List<Cargo> cargo, int x, int y, int width) {
        profile(graphics, route, x, y, width, 26);
        y += 29;
        y = text(graphics, font, Component.translatable("screen.longhaul.route", route.distance(), route.climb(), route.grade(), route.steepest()), x, y, width, TEXT);
        return text(graphics, font, Component.translatable("screen.longhaul.difficulty", Math.round(route.effort() * Cargo.loadFactor(cargo))), x, y, width, GOLD);
    }
}
