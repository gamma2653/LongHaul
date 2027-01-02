package net.longhaul.client.screen;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.longhaul.data.Settings;
import net.longhaul.net.KeeperActionPayload;
import net.longhaul.net.OutpostActionPayload;
import net.longhaul.net.OutpostActionPayload.Action;
import net.longhaul.raider.Stolen;
import net.longhaul.road.Cargo;
import net.longhaul.road.Daylight;
import net.longhaul.road.Journey;
import net.longhaul.road.LoadCheck;
import net.longhaul.road.OutpostView;
import net.longhaul.road.OutpostView.Talk;
import net.longhaul.road.Stop;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Talking to a keeper or a village: the story, today's orders, and the locker. */
public class OutpostScreen extends Screen {
    private enum Tab {
        TALK, ORDERS, LOCKER
    }

    private static final int WIDTH = 320;
    private static final int HEIGHT = 200;
    private static final int PAD = 10;
    private static final int BODY = 32;
    private static final int ROW = 42;
    /** Where the list of outposts to send to starts. */
    private static final int COLUMN = 112;
    private static final int TARGETS_SHOWN = 4;
    /** Shipments listed below the button that opens the locker. */
    private static final int COMING_SHOWN = 4;

    /** A button that takes a load on, and what it says when the load fits. */
    private record Loader(Button button, List<Cargo> cargo, List<Stop.Reward> gifts, Tooltip tip) {
    }

    private final List<Loader> loaders = new ArrayList<>();
    private final OutpostView view;
    private final Stop stop;
    private Tab tab = Tab.TALK;
    private int page;
    private int targetPage;
    private int left;
    private int top;

    public OutpostScreen(OutpostView view) {
        super(title(view));
        this.view = view;
        this.stop = Settings.client().road().stream().filter(s -> s.id().equals(view.stop())).findFirst().orElse(null);
    }

    /** Who you're talking to, and where. */
    private static Component title(OutpostView view) {
        if (view.other().isEmpty()) {
            return Component.translatable(view.name());
        }
        boolean wayside = view.stop().isEmpty() && Settings.client().road().stream().noneMatch(s -> s.key("name").equals(view.name()));
        Component name = Component.translatable(view.name());
        Component other = Component.translatable(view.other());
        return wayside ? Component.translatable("screen.longhaul.keeper_at", other, name) : Component.translatable("screen.longhaul.keeper_at", name, other);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** Pages of story before the summary. */
    private int storyPages() {
        if (stop == null) {
            return 0;
        }
        return switch (view.talk()) {
            case OFFER -> Ui.pages(stop.key("offer."));
            case DELIVERED -> Ui.pages(stop.key("arrive."));
            default -> 0;
        };
    }

    private void send(Action action, int argument) {
        ClientPlayNetworking.send(new OutpostActionPayload(view.outpost(), action, argument));
    }

    private Button button(String key, int x, int y, int width, Runnable action) {
        return addRenderableWidget(Button.builder(Component.translatable("button.longhaul." + key), b -> action.run()).bounds(x, y, width, 18).build());
    }

    private LoadCheck check(List<Cargo> cargo, List<Stop.Reward> gifts) {
        return LoadCheck.of(minecraft.player, cargo, gifts);
    }

    /** What's on your back can still change while you talk, and news of it can come after the keeper's. */
    private void checkLoads() {
        for (Loader loader : loaders) {
            LoadCheck check = check(loader.cargo, loader.gifts);
            if (loader.button.active != check.fits()) {
                loader.button.active = check.fits();
                loader.button.setTooltip(check.fits() ? loader.tip
                        : Tooltip.create(Component.translatable("message.longhaul.no_room", check.needed(), check.free())));
            }
        }
    }

    @Override
    public void tick() {
        super.tick();
        checkLoads();
    }

    /** Along the top of the panel, where there is room for {@value Ui#TABS}. */
    private Button tab(int index, String key, Runnable action) {
        return button(key, Ui.tabX(left, WIDTH, index), top - Ui.TAB_HEIGHT, Ui.tabWidth(WIDTH), action);
    }

    /** Villages have a bell, not a keeper. */
    private boolean hasKeeper() {
        return !view.other().isEmpty() || Settings.client().road().stream().anyMatch(s -> s.key("name").equals(view.name()));
    }

    private void show(Tab newTab) {
        tab = newTab;
        rebuildWidgets();
    }

    @Override
    protected void init() {
        left = (width - WIDTH) / 2;
        top = height - HEIGHT - 8;
        int y = top + HEIGHT - 24;
        int right = left + WIDTH - PAD;
        loaders.clear();

        tab(0, "talk", () -> show(Tab.TALK)).active = tab != Tab.TALK;
        tab(1, "orders", () -> show(Tab.ORDERS)).active = tab != Tab.ORDERS;
        tab(2, "locker", () -> show(Tab.LOCKER)).active = tab != Tab.LOCKER && view.land().linked();
        if (hasKeeper()) {
            tab(3, "keeper", () -> ClientPlayNetworking.send(new KeeperActionPayload(view.outpost(), KeeperActionPayload.Action.OPEN, 0)));
        }

        switch (tab) {
            case TALK -> talkButtons(right, y);
            case ORDERS -> {
                for (int i = 0; i < view.offers().size(); i++) {
                    OutpostView.Offer offer = view.offers().get(i);
                    Tooltip tip = Tooltip.create(Component.translatable(offer.reason()));
                    Button take = button("take", right - 40, top + BODY + i * ROW + 1, 40, () -> {
                        send(Action.TAKE_ORDER, offer.key());
                        onClose();
                    });
                    take.setTooltip(tip);
                    loaders.add(new Loader(take, offer.cargo(), List.of(), tip));
                }
                button("leave", right - 50, y, 50, this::onClose);
            }
            case LOCKER -> {
                button("open_locker", left + PAD, top + BODY + 24, 90, () -> send(Action.OPEN_LOCKER, 0));
                List<OutpostView.Target> targets = view.targets();
                for (int i = 0; i < TARGETS_SHOWN && targetPage * TARGETS_SHOWN + i < targets.size(); i++) {
                    OutpostView.Target target = targets.get(targetPage * TARGETS_SHOWN + i);
                    button("send", right - 40, top + BODY + 12 + i * 20, 40, () -> {
                        send(Action.SEND_LOCKER, target.outpost());
                        onClose();
                    }).active = view.lockerStacks() > 0;
                }
                if (targets.size() > TARGETS_SHOWN) {
                    button("more", right - 104, y, 50, () -> {
                        targetPage = (targetPage + 1) * TARGETS_SHOWN < targets.size() ? targetPage + 1 : 0;
                        rebuildWidgets();
                    });
                }
                button("leave", right - 50, y, 50, this::onClose);
            }
        }
        checkLoads();
    }

    /** Whether raiders have some of the delivery the player is on. */
    private boolean isRobbed() {
        return Journey.of(minecraft.player).story().filter(h -> Stolen.count(minecraft.player, h.run()) > 0).isPresent();
    }

    private void talkButtons(int right, int y) {
        boolean story = page < storyPages();
        if (story) {
            button("next", right - 50, y, 50, () -> {
                page++;
                rebuildWidgets();
            });
        } else if (view.talk() == Talk.OFFER) {
            Button accept = button("accept", right - 104, y, 50, () -> {
                send(Action.ACCEPT, 0);
                onClose();
            });
            loaders.add(new Loader(accept, stop.cargo(), stop.gifts(), null));
            button("leave", right - 50, y, 50, this::onClose);
        } else if (view.talk() == Talk.DELIVERED || view.talk() == Talk.ORDER_DONE) {
            button("continue", right - 60, y, 60, () -> send(Action.TALK, 0));
        } else {
            if (view.talk() == Talk.CARRYING) {
                button(isRobbed() ? "give_up" : "replace", right - 134, y, 80, () -> {
                    send(Action.REPLACE, 0);
                    onClose();
                });
            }
            button("leave", right - 50, y, 50, this::onClose);
        }
        if (page > 0) {
            button("back", right - 156, y, 48, () -> {
                page--;
                rebuildWidgets();
            });
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        Ui.panel(graphics, left, top, WIDTH, HEIGHT);
        graphics.fill(left + PAD, top + 27, left + WIDTH - PAD, top + 28, 0xFF6B4A2B);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        int x = left + PAD;
        int inner = WIDTH - 2 * PAD;
        graphics.text(font, title, x, top + 7, Ui.GOLD, false);
        graphics.text(font, landLine(), x, top + 17, Ui.DIM, false);

        int y = top + BODY + 2;
        switch (tab) {
            case TALK -> talk(graphics, x, y, inner);
            case ORDERS -> orders(graphics, x, y, inner);
            case LOCKER -> locker(graphics, x, y, inner);
        }
    }

    private Component landLine() {
        OutpostView.Land land = view.land();
        MutableComponent standing = Component.translatable("standing.longhaul." + Math.min(land.tier(), 4));
        Component points = land.next() < 0
                ? Component.translatable("screen.longhaul.standing_max", standing)
                : Component.translatable("screen.longhaul.standing", standing, land.standing(), land.next());
        return land.limit() < 0
                ? Component.translatable("screen.longhaul.land_free", points)
                : Component.translatable("screen.longhaul.land", points, land.used(), land.limit());
    }

    private void talk(GuiGraphicsExtractor graphics, int x, int y, int inner) {
        if (page < storyPages()) {
            String part = view.talk() == Talk.OFFER ? "offer." : "arrive.";
            Ui.text(graphics, font, Component.translatable(stop.key(part + (page + 1))), x, y, inner, Ui.TEXT);
            return;
        }
        switch (view.talk()) {
            case OFFER -> {
                graphics.text(font, Component.translatable("screen.longhaul.delivery", Component.translatable(stop.key("title")), Component.translatable(stop.key("name"))), x, y, Ui.GOLD, false);
                if (stop.cargo().stream().anyMatch(Cargo::fragile)) {
                    Component fragile = Component.translatable("screen.longhaul.fragile");
                    graphics.text(font, fragile, x + inner - font.width(fragile), y, Ui.BAD, false);
                }
                y = Ui.cargo(graphics, font, stop.cargo(), check(stop.cargo(), stop.gifts()), x, y + 12);
                y = Ui.route(graphics, font, view.route(), stop.cargo(), x, y + 2, inner);
                y = Ui.works(graphics, font, view.route(), x, y, inner);
                if (view.raiders() > 0) {
                    int harder = Math.round(view.detour() * Cargo.loadFactor(stop.cargo()));
                    y = Ui.text(graphics, font, Component.translatable("screen.longhaul.raiders_ahead", view.raiders(), harder), x, y, inner, Ui.BAD);
                }
                Daylight hour = Daylight.of(minecraft.level.getOverworldClockTime(), view.route().effort());
                if (hour != Daylight.FINE) {
                    Component warning = Component.translatable(hour == Daylight.NIGHT ? "screen.longhaul.hour_night" : "screen.longhaul.hour_late");
                    Ui.text(graphics, font, warning, x, y + 2, inner, Ui.WARN);
                }
            }
            case DELIVERED -> {
                y = Ui.text(graphics, font, Component.translatable("screen.longhaul.delivered", Component.translatable(stop.key("title")), view.value()), x, y, inner, Ui.GOLD);
                Ui.text(graphics, font, Component.translatable(stop.key("lesson")).withStyle(s -> s.withItalic(true)), x, y + 8, inner, Ui.TEXT);
            }
            case AFTER -> y = Ui.text(graphics, font, Component.translatable(stop.key("after")), x, y, inner, Ui.TEXT);
            case CAMP -> y = Ui.text(graphics, font, Component.translatable("screen.longhaul.talk.camp." + view.value()), x, y, inner, Ui.TEXT);
            default -> y = Ui.text(graphics, font, Component.translatable("screen.longhaul.talk." + view.talk().name().toLowerCase(java.util.Locale.ROOT), view.value()), x, y, inner, Ui.TEXT);
        }
        // An offer and a delivery fill the page. This can wait until they are dealt with.
        if (view.asks() && view.talk() != Talk.OFFER && view.talk() != Talk.DELIVERED) {
            Ui.text(graphics, font, Component.translatable("screen.longhaul.keeper_asks"), x, y + 8, inner, Ui.GOLD);
        }
    }

    private void orders(GuiGraphicsExtractor graphics, int x, int y, int inner) {
        if (view.offers().isEmpty()) {
            Ui.text(graphics, font, Component.translatable("screen.longhaul.no_orders"), x, y, inner, Ui.DIM);
            return;
        }
        for (OutpostView.Offer offer : view.offers()) {
            Cargo cargo = offer.cargo().getFirst();
            Component line = Component.translatable("screen.longhaul.order", cargo.count(), Component.translatable(cargo.name()), Component.translatable(offer.toName()));
            graphics.text(font, line, x, y, Ui.GOLD, false);
            Component terms = Component.translatable("screen.longhaul.order_terms", offer.distance(), offer.pay());
            if (offer.minutes() > 0) {
                terms = Component.translatable("screen.longhaul.order_timed", terms, offer.minutes());
            }
            graphics.text(font, terms, x, y + 10, Ui.TEXT, false);
            if (offer.raiders()) {
                graphics.text(font, Component.translatable("screen.longhaul.order_raiders"), x + font.width(terms) + 6, y + 10, Ui.BAD, false);
            }
            Ui.load(graphics, font, check(offer.cargo(), List.of()), x, y + 20);
            Ui.line(graphics, font, Component.translatable(offer.reason()), x, y + 30, inner, Ui.DIM);
            y += ROW;
        }
    }

    /** What is on its way to any of the player's lockers. */
    private void coming(GuiGraphicsExtractor graphics, int x, int y, int width) {
        List<OutpostView.Coming> coming = view.coming();
        if (coming.isEmpty()) {
            return;
        }
        graphics.text(font, Component.translatable("screen.longhaul.coming"), x, y, Ui.DIM, false);
        y += 12;
        for (OutpostView.Coming shipment : coming.subList(0, Math.min(COMING_SHOWN, coming.size()))) {
            boolean waits = shipment.minutes() == 0;
            Ui.line(graphics, font, Component.translatable(shipment.toName()), x, y, width, Ui.TEXT);
            Component when = waits ? Component.translatable("screen.longhaul.coming_waits", shipment.stacks())
                    : Component.translatable("screen.longhaul.coming_in", shipment.stacks(), shipment.minutes());
            Ui.line(graphics, font, when, x, y + 10, width, waits ? Ui.WARN : Ui.DIM);
            y += 20;
        }
        if (coming.size() > COMING_SHOWN) {
            graphics.text(font, Component.translatable("screen.longhaul.coming_more", coming.size() - COMING_SHOWN), x, y, Ui.DIM, false);
        }
    }

    private void locker(GuiGraphicsExtractor graphics, int x, int y, int inner) {
        Ui.text(graphics, font, Component.translatable("screen.longhaul.locker", view.lockerStacks()), x, y, COLUMN - 8, Ui.TEXT);
        coming(graphics, x, y + 46, COLUMN - 8);
        int column = x + COLUMN;
        if (view.targets().isEmpty()) {
            Ui.text(graphics, font, Component.translatable("screen.longhaul.no_targets"), column, y, inner - COLUMN, Ui.DIM);
            return;
        }
        graphics.text(font, Component.translatable("screen.longhaul.send_to"), column, y, Ui.DIM, false);
        for (int i = 0; i < TARGETS_SHOWN && targetPage * TARGETS_SHOWN + i < view.targets().size(); i++) {
            OutpostView.Target target = view.targets().get(targetPage * TARGETS_SHOWN + i);
            Component line = Component.translatable("screen.longhaul.target", Component.translatable(target.name()), target.minutes());
            Ui.line(graphics, font, line, column, y + 15 + i * 20, inner - COLUMN - 44, Ui.TEXT);
        }
    }
}
