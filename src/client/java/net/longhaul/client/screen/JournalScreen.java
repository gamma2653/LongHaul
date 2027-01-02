package net.longhaul.client.screen;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.longhaul.animal.Companions;
import net.longhaul.client.PackKeys;
import net.longhaul.client.hud.WaymarkHud;
import net.longhaul.data.Settings;
import net.longhaul.net.OutpostActionPayload;
import net.longhaul.raider.Stolen;
import net.longhaul.road.Haul;
import net.longhaul.road.Journey;
import net.longhaul.road.Parcel;
import net.longhaul.road.Stop;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** The road so far: every delivery, who it was for, why, and what came of it. */
public class JournalScreen extends Screen {
    private static final int WIDEST = 370;
    private static final int HEIGHT = 214;
    /** Where the buttons at the bottom begin. */
    private static final int BUTTONS = HEIGHT - 24;
    private static final int LIST = 142;
    private static final int PAD = 8;
    private static final int ROW = 10;
    /** Selection for the order rather than a stop. */
    private static final int ORDER = -1;

    private record Row(int stop, int y, Component text, int color) {
    }

    private final List<Row> rows = new ArrayList<>();
    private int selected = Integer.MIN_VALUE;
    private int panel;
    private int left;
    private int top;

    public JournalScreen() {
        super(Component.translatable("screen.longhaul.journal"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private Journey journey() {
        return Journey.of(minecraft.player);
    }

    @Override
    protected void init() {
        panel = Math.min(WIDEST, width - 8);
        left = (width - panel) / 2;
        top = (height - HEIGHT) / 2;
        Journey journey = journey();
        List<Stop> road = Settings.client().road();
        int at = journey.done().size();
        if (selected == Integer.MIN_VALUE) {
            selected = journey.story().isEmpty() && journey.order().isPresent() ? ORDER : Math.min(at + 1, road.size() - 1);
        }

        rows.clear();
        int y = top + 32;
        int chapter = 0;
        for (int i = 1; i < road.size(); i++) {
            Stop stop = road.get(i);
            if (stop.chapter() != chapter) {
                chapter = stop.chapter();
                rows.add(new Row(0, y, Component.translatable("chapter.longhaul." + chapter), Ui.DIM));
                y += ROW;
            }
            boolean known = i <= at || i == at + 1 && journey.story().isPresent();
            Component name = known ? Component.translatable(stop.key("title")) : Component.translatable("screen.longhaul.unknown");
            rows.add(new Row(i, y, name, i <= at ? Ui.GOOD : known ? Ui.GOLD : 0xFF6A6052));
            y += ROW;
        }
        if (journey.order().isPresent()) {
            rows.add(new Row(ORDER, top + HEIGHT - 16, Component.translatable("screen.longhaul.current_order"), 0xFF6FB7E8));
        }

        int right = left + panel - PAD;
        addRenderableWidget(Button.builder(Component.translatable(WaymarkHud.shown ? "button.longhaul.hide_way" : "button.longhaul.show_way"), b -> {
            WaymarkHud.shown = !WaymarkHud.shown;
            rebuildWidgets();
        }).bounds(right - 90, top + BUTTONS, 90, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("button.longhaul.map"), b -> minecraft.gui.setScreen(new MapScreen()))
                .bounds(right - 50, top + 6, 50, 18).build());
        if (selected == ORDER && journey.order().isPresent()) {
            addRenderableWidget(Button.builder(Component.translatable("button.longhaul.drop_order"), b -> {
                ClientPlayNetworking.send(new OutpostActionPayload(-1, OutpostActionPayload.Action.DROP_ORDER, 0));
                onClose();
            }).bounds(right - 170, top + BUTTONS, 76, 18).build());
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (PackKeys.JOURNAL.matches(event)) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        for (Row row : rows) {
            if (row.stop != 0 && event.x() >= left + PAD && event.x() < left + LIST && event.y() >= row.y - 1 && event.y() < row.y + ROW - 1) {
                selected = row.stop;
                rebuildWidgets();
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        Ui.panel(graphics, left, top, panel, HEIGHT);
        graphics.fill(left + LIST + 2, top + 30, left + LIST + 3, top + HEIGHT - 8, 0xFF6B4A2B);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        Journey journey = journey();
        int x = left + PAD;
        graphics.text(font, title, x, top + 8, Ui.GOLD, false);
        int rank = Math.min(journey.rank(Settings.client().config()), 4);
        Ui.line(graphics, font, Component.translatable("screen.longhaul.record", Component.translatable("rank.longhaul." + rank), journey.done().size(), journey.orders()),
                x, top + 19, panel - 2 * PAD - 56, Ui.DIM);

        for (Row row : rows) {
            if (row.stop == selected) {
                graphics.fill(x - 2, row.y - 1, left + LIST, row.y + ROW - 1, 0x40FFFFFF);
            }
            int indent = row.stop == 0 ? 0 : 6;
            Ui.line(graphics, font, row.text, x + indent, row.y, LIST - PAD - indent, row.color);
        }

        int dx = left + LIST + 10;
        int inner = panel - LIST - 10 - PAD;
        int y = top + 32;
        List<Stop> road = Settings.client().road();
        if (selected == ORDER) {
            journey.order().ifPresent(order -> haul(graphics, order, Component.translatable("screen.longhaul.current_order"), dx, y, inner));
        } else if (selected > 0 && selected < road.size()) {
            stop(graphics, journey, road, dx, y, inner);
        }
    }

    private void stop(GuiGraphicsExtractor graphics, Journey journey, List<Stop> road, int x, int y, int inner) {
        Stop stop = road.get(selected);
        int at = journey.done().size();
        if (selected <= at) {
            graphics.text(font, Component.translatable(stop.key("title")), x, y, Ui.GOLD, false);
            y = Ui.text(graphics, font, Component.translatable("screen.longhaul.delivered_to", Component.translatable(stop.key("name")), journey.done().get(selected - 1)), x, y + 11, inner, Ui.GOOD) + 4;
            Component lesson = Component.translatable(stop.key("lesson")).withStyle(s -> s.withItalic(true));
            y = Ui.textWithin(graphics, font, Component.translatable(stop.key("reason")), x, y, inner, room(y) - 6 - Ui.height(font, lesson, inner), Ui.TEXT) + 6;
            Ui.text(graphics, font, lesson, x, y, inner, Ui.GOLD);
        } else if (selected == at + 1 && journey.story().isPresent()) {
            haul(graphics, journey.story().get(), Component.translatable(stop.key("title")), x, y, inner);
        } else {
            Component text = selected == at + 1
                    ? Component.translatable("screen.longhaul.ask", Component.translatable(road.get(at).key("name")))
                    : Component.translatable("screen.longhaul.not_yet");
            Ui.text(graphics, font, text, x, y, inner, Ui.DIM);
        }
    }

    /** How high text from here on can get above the buttons. Letters are 2 lower than a line. */
    private int room(int y) {
        return top + BUTTONS + 2 - y;
    }

    private void haul(GuiGraphicsExtractor graphics, Haul haul, Component name, int x, int y, int inner) {
        graphics.text(font, name, x, y, Ui.GOLD, false);
        if (haul.deadline() >= 0) {
            // Beside the name, because there is no line to spare below when raiders have some of it.
            long now = minecraft.player.level().getGameTime();
            boolean late = haul.isLate(now);
            Component time = late ? Component.translatable("screen.longhaul.order_late") : Component.translatable("screen.longhaul.time_left", haul.timeLeft(now));
            graphics.text(font, time, x + inner - font.width(time), y, late ? Ui.BAD : Ui.TEXT, false);
        }
        Component to = Component.translatable(haul.toName());
        Component bound = haul.pay() > 0 ? Component.translatable("screen.longhaul.order_for", to, haul.pay()) : Component.translatable("screen.longhaul.bound_for", to);
        y = Ui.text(graphics, font, bound, x, y + 11, inner, Ui.TEXT) + 2;

        int held = 0;
        int condition = 0;
        for (int slot = 0; slot < minecraft.player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = minecraft.player.getInventory().getItem(slot);
            Parcel parcel = Parcel.of(stack);
            if (parcel != null && parcel.run() == haul.run() && parcel.owner().equals(minecraft.player.getUUID())) {
                held++;
                condition += parcel.condition();
            }
        }
        for (Parcel parcel : Companions.parcels(minecraft.player, haul.run())) {
            held++;
            condition += parcel.condition();
        }
        int total = haul.cargo().stream().mapToInt(c -> c.count()).sum();
        Component carrying = Component.translatable("screen.longhaul.carrying", held, total, held == 0 ? 0 : condition / held);
        int stolen = Stolen.count(minecraft.player, haul.run());
        // Only the story's keepers pack a delivery again.
        Component advice = Component.translatable(selected == ORDER ? "screen.longhaul.stolen_order" : "screen.longhaul.stolen", stolen);

        // The reason makes way for what you need to know now.
        int below = 4 + Ui.height(font, carrying, inner) + (stolen > 0 ? 3 + Ui.height(font, advice, inner) : 0);
        y = Ui.textWithin(graphics, font, Component.translatable(haul.reason()), x, y, inner, room(y) - below, Ui.DIM) + 4;
        y = Ui.text(graphics, font, carrying, x, y, inner, held == total ? Ui.GOOD : Ui.BAD) + 3;
        if (stolen > 0) {
            y = Ui.text(graphics, font, advice, x, y, inner, Ui.BAD) + 3;
        }
        if (!haul.route().path().isEmpty()) {
            // A long reason and what raiders have of it can take the room.
            Ui.routeWithin(graphics, font, haul.route(), haul.cargo(), x, y, inner, top + BUTTONS - y);
        }
    }
}
