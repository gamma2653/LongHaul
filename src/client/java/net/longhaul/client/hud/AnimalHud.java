package net.longhaul.client.hud;

import java.util.ArrayList;
import java.util.List;
import net.longhaul.animal.AnimalLoad;
import net.longhaul.animal.AnimalSystem;
import net.longhaul.pack.PackAttachments;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;

/** How the animals you lead or ride are bearing up: a few lines at the left edge, and labels beside their chests. */
public final class AnimalHud {
    private static final int MOST = 4;
    private static final int ROW = 24;
    private static final int BAR = 40;
    private static final int TEXT = 0xFFE8DCC8;
    private static final int WARN = 0xFFE0703C;
    private static final int BACKGROUND = 0x90000000;
    /** Size of the vanilla mount screen, and where its rows of chest slots are. */
    private static final int SCREEN_WIDTH = 176;
    private static final int SCREEN_HEIGHT = 166;
    private static final int SLOTS = 18;
    private static final int SLOT = 18;

    private AnimalHud() {
    }

    public static void extract(GuiGraphicsExtractor graphics) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            return;
        }
        List<AbstractHorse> led = new ArrayList<>(client.level.getEntitiesOfClass(AbstractHorse.class, client.player.getBoundingBox().inflate(16),
                a -> a.hasAttached(AnimalSystem.LOAD) && (a.getLeashHolder() == client.player || a.hasPassenger(client.player))));
        int y = graphics.guiHeight() / 2 - Math.min(led.size(), MOST) * ROW / 2;
        for (AbstractHorse animal : led.subList(0, Math.min(led.size(), MOST))) {
            AnimalLoad load = animal.getAttached(AnimalSystem.LOAD);
            if (load.weight() == 0) {
                continue;
            }
            Component name = animal.getDisplayName();
            Component weight = Component.translatable("screen.longhaul.animal_total", load.weight(), load.rating());
            Component hungry = Component.translatable("screen.longhaul.animal_hungry");
            Font font = client.font;
            int width = Math.max(font.width(name) + (load.hungry() ? font.width(hungry) + 6 : 0), font.width(weight) + 6 + BAR);
            graphics.fill(2, y - 2, 8 + width, y + ROW - 4, BACKGROUND);
            graphics.text(font, name, 5, y, TEXT, false);
            if (load.hungry()) {
                graphics.text(font, hungry, 5 + font.width(name) + 6, y, WARN, false);
            }
            graphics.text(font, weight, 5, y + 10, LoadHud.weightColor(load.ratio()), false);
            bar(graphics, 5 + font.width(weight) + 6, y + 13, animal.getAttachedOrElse(PackAttachments.BALANCE, 0) / (float) PackAttachments.BALANCE_STEPS);
            y += ROW;
        }
    }

    /** Which way the load leans. */
    private static void bar(GuiGraphicsExtractor graphics, int x, int y, float balance) {
        graphics.fill(x, y, x + BAR, y + 2, 0xFF6B4A2B);
        int at = x + Math.round((balance + 1) / 2 * (BAR - 3));
        graphics.fill(at, y - 2, at + 3, y + 4, BalanceHud.color(Math.abs(balance)));
    }

    /** Beside the chest slots of an animal's own screen. */
    public static void sides(GuiGraphicsExtractor graphics, LivingEntity mount) {
        AnimalLoad load = mount.getAttached(AnimalSystem.LOAD);
        if (load == null || load.left().isEmpty() && load.top().isEmpty() && load.right().isEmpty() && load.free() == 0) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        int x = (graphics.guiWidth() + SCREEN_WIDTH) / 2 + 4;
        int y = (graphics.guiHeight() - SCREEN_HEIGHT) / 2 + SLOTS;
        List<Component> lines = List.of(Component.translatable("screen.longhaul.animal_left", load.sides().get(0)),
                Component.translatable("screen.longhaul.animal_top", load.sides().get(1)),
                Component.translatable("screen.longhaul.animal_right", load.sides().get(2)),
                Component.translatable("screen.longhaul.animal_total", load.weight(), load.rating()));
        int width = lines.stream().mapToInt(font::width).max().orElse(0);
        graphics.fill(x - 3, y - 2, x + width + 3, y + lines.size() * SLOT - 2, BACKGROUND);
        for (int i = 0; i < lines.size(); i++) {
            graphics.text(font, lines.get(i), x, y + i * SLOT + 4, i == 3 ? LoadHud.weightColor(load.ratio()) : TEXT, false);
        }
    }
}
