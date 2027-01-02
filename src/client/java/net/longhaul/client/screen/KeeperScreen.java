package net.longhaul.client.screen;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.longhaul.keeper.KeeperStore.Job;
import net.longhaul.keeper.KeeperView;
import net.longhaul.keeper.KeeperView.Sale;
import net.longhaul.keeper.Request;
import net.longhaul.net.KeeperActionPayload;
import net.longhaul.net.KeeperActionPayload.Action;
import net.longhaul.net.OutpostActionPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** A keeper's other business: what they are minding for you, what they sell, and what they ask for. */
public class KeeperScreen extends Screen {
    private enum Section {
        MIND("mind"), TRADE("trade"), ASKS("asks");

        /** Of its tab. */
        final String key;

        Section(String key) {
            this.key = key;
        }
    }

    private static final int WIDTH = 320;
    private static final int HEIGHT = 180;
    private static final int PAD = 10;
    private static final int BODY = 24;
    private static final int JOBS = BODY + 34;
    private static final int JOB_ROW = 24;
    private static final int JOBS_SHOWN = 3;
    private static final int GOODS = BODY + 16;
    private static final int GOOD_ROW = 26;

    private static final int WANTED = BODY + 48;
    private static final int PAY = WANTED + 34;

    private KeeperView view;
    private Section section = Section.MIND;
    private int jobPage;
    private int left;
    private int top;
    /** The screen shows the keeper's thanks until the player has read them. */
    private boolean thanked;
    private String thanks;
    private Button handOver;
    /** By job. They light up when something is done. */
    private final Map<Job, Button> collect = new HashMap<>();
    /** In the order of the goods. News of what is in your purse comes after the keeper's. */
    private final List<Button> buy = new ArrayList<>();

    public KeeperScreen(KeeperView view) {
        super(view.place().isEmpty() ? Component.translatable(view.keeper())
                : Component.translatable("screen.longhaul.keeper_at", Component.translatable(view.keeper()), Component.translatable(view.place())));
        this.view = view;
    }

    /** News from the server: brings the open screen up to date, or opens one. */
    public static void receive(Minecraft client, KeeperView view) {
        if (client.gui.screen() instanceof KeeperScreen open && open.view.outpost() == view.outpost()) {
            open.view = view;
            open.thanked |= view.asks().thanks().isPresent();
            open.thanks = view.asks().thanks().orElse(open.thanks);
            open.rebuildWidgets();
        } else if (!view.update()) {
            client.gui.setScreen(new KeeperScreen(view));
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void send(Action action, int argument) {
        ClientPlayNetworking.send(new KeeperActionPayload(view.outpost(), action, argument));
    }

    private Button button(String key, int x, int y, int width, Runnable action) {
        return addRenderableWidget(Button.builder(Component.translatable("button.longhaul." + key), b -> action.run()).bounds(x, y, width, 18).build());
    }

    private long now() {
        return minecraft.level.getGameTime();
    }

    private int emeralds() {
        return minecraft.player.getInventory().countItem(Items.EMERALD);
    }

    private List<Job> shownJobs() {
        List<Job> jobs = view.mind().jobs();
        jobPage = Math.clamp(jobPage, 0, Math.max(0, (jobs.size() - 1) / JOBS_SHOWN));
        return jobs.subList(jobPage * JOBS_SHOWN, Math.min(jobs.size(), (jobPage + 1) * JOBS_SHOWN));
    }

    @Override
    protected void init() {
        left = (width - WIDTH) / 2;
        top = height - HEIGHT - 8;
        int y = top + HEIGHT - 24;
        int right = left + WIDTH - PAD;
        collect.clear();
        buy.clear();
        handOver = null;

        for (Section s : Section.values()) {
            if (s == Section.ASKS && view.asks().all() == 0) {
                continue; // Not every keeper does.
            }
            button(s.key, Ui.tabX(left, WIDTH, s.ordinal()), top - Ui.TAB_HEIGHT, Ui.tabWidth(WIDTH), () -> {
                section = s;
                rebuildWidgets();
            }).active = s != section;
        }
        button("talk", right - 93, y, 40, () -> ClientPlayNetworking.send(new OutpostActionPayload(view.outpost(), OutpostActionPayload.Action.TALK, 0)));
        button("leave", right - 50, y, 50, this::onClose);
        switch (section) {
            case MIND -> mindButtons(right, y);
            case TRADE -> tradeButtons(right);
            case ASKS -> askButtons(y);
        }
        tick();
    }

    private void mindButtons(int right, int y) {
        KeeperView.Mind mind = view.mind();
        boolean room = mind.open() && mind.jobs().size() < mind.limit();
        Button fire = button("leave_fire", left + PAD, y, 72, () -> send(Action.LEAVE, KeeperActionPayload.FIRE));
        fire.active = room;
        fire.setTooltip(Tooltip.create(Component.translatable("tooltip.longhaul.leave_fire", mind.limit())));
        Button seeds = button("leave_seeds", left + PAD + 75, y, 46, () -> send(Action.LEAVE, KeeperActionPayload.GROUND));
        seeds.active = room && mind.grows();
        seeds.setTooltip(Tooltip.create(Component.translatable("tooltip.longhaul.leave_seeds")));
        if (mind.jobs().size() > JOBS_SHOWN) {
            button("more", right - 136, y, 40, () -> {
                jobPage = (jobPage + 1) * JOBS_SHOWN < view.mind().jobs().size() ? jobPage + 1 : 0;
                rebuildWidgets();
            });
        }
        int row = top + JOBS;
        for (Job job : shownJobs()) {
            collect.put(job, button("collect", right - 108, row, 48, () -> send(Action.COLLECT, job.id())));
            button("take_back", right - 58, row, 58, () -> send(Action.TAKE_BACK, job.id()))
                    .setTooltip(Tooltip.create(Component.translatable("tooltip.longhaul.take_back")));
            row += JOB_ROW;
        }
    }

    private void tradeButtons(int right) {
        List<Sale> goods = view.shop().goods();
        for (int i = 0; i < goods.size(); i++) {
            int index = i;
            buy.add(button("buy", right - 40, top + GOODS + i * GOOD_ROW, 40, () -> send(Action.BUY, index)));
        }
    }

    private void askButtons(int y) {
        if (thanked) {
            button("continue", left + PAD, y, 60, () -> {
                thanked = false;
                rebuildWidgets();
            });
        } else if (view.asks().open().isPresent()) {
            handOver = button("hand_over", left + PAD, y, 72, () -> send(Action.HAND_IN, view.asks().done()));
        }
    }

    @Override
    public void tick() {
        if (handOver != null) {
            handOver.active = view.asks().open().filter(r -> r.carried(minecraft.player) >= r.count()).isPresent();
        }
        collect.forEach((job, button) -> button.active = job.ready(now()) > 0);
        for (int i = 0; i < buy.size(); i++) {
            Sale sale = view.shop().goods().get(i);
            buy.get(i).active = sale.left() > 0 && emeralds() >= sale.price();
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        Ui.panel(graphics, left, top, WIDTH, HEIGHT);
        graphics.fill(left + PAD, top + 18, left + WIDTH - PAD, top + 19, 0xFF6B4A2B);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        int x = left + PAD;
        int inner = WIDTH - 2 * PAD;
        graphics.text(font, title, x, top + 7, Ui.GOLD, false);
        switch (section) {
            case MIND -> mind(graphics, x, inner);
            case TRADE -> trade(graphics, x, inner);
            case ASKS -> asks(graphics, x, inner);
        }
    }

    private void mind(GuiGraphicsExtractor graphics, int x, int inner) {
        KeeperView.Mind mind = view.mind();
        String line = !mind.open() ? "screen.longhaul.keeper_stranger" : mind.grows() ? "screen.longhaul.keeper_grown" : "screen.longhaul.keeper_young";
        Ui.text(graphics, font, Component.translatable(line), x, top + BODY, inner, Ui.TEXT);
        int y = top + JOBS;
        if (mind.jobs().isEmpty()) {
            graphics.text(font, Component.translatable("screen.longhaul.keeper_empty"), x, y + 5, Ui.DIM, false);
        }
        long now = now();
        for (Job job : shownJobs()) {
            int unfinished = job.unfinished(now);
            int ready = job.ready(now) * job.result().count();
            stack(graphics, job.input().withCount(job.input().count() - job.taken()).create(), x, y + 1);
            graphics.text(font, ">", x + 21, y + 5, Ui.DIM, false);
            graphics.item(job.result().withCount(1).create(), x + 30, y + 1);
            if (unfinished == 0) {
                graphics.text(font, Component.translatable("screen.longhaul.keeper_done", ready), x + 52, y + 5, Ui.GOOD, false);
            } else {
                graphics.text(font, Component.translatable("screen.longhaul.keeper_ready", ready, unfinished), x + 52, y, ready > 0 ? Ui.GOOD : Ui.TEXT, false);
                long minutes = Math.max(1, Math.round(job.ticksLeft(now) / 1200.0));
                graphics.text(font, Component.translatable("screen.longhaul.keeper_left", minutes), x + 52, y + 10, Ui.DIM, false);
            }
            y += JOB_ROW;
        }
    }

    private void trade(GuiGraphicsExtractor graphics, int x, int inner) {
        List<Sale> goods = view.shop().goods();
        Component purse = goods.isEmpty() ? Component.translatable("screen.longhaul.keeper_nothing")
                : Component.translatable("screen.longhaul.keeper_purse", emeralds());
        graphics.text(font, purse, x, top + BODY, Ui.TEXT, false);
        int y = top + GOODS;
        for (Sale sale : goods) {
            ItemStack lot = sale.lot().create();
            stack(graphics, lot, x, y + 1);
            Ui.line(graphics, font, Component.translatable("screen.longhaul.keeper_good", lot.getCount(), lot.getHoverName()), x + 24, y, inner - 70, Ui.GOLD);
            graphics.text(font, Component.translatable("screen.longhaul.keeper_price", sale.price(), sale.left()), x + 24, y + 10,
                    sale.left() > 0 ? Ui.TEXT : Ui.DIM, false);
            y += GOOD_ROW;
        }
    }

    private void asks(GuiGraphicsExtractor graphics, int x, int inner) {
        if (thanked) {
            Ui.text(graphics, font, Component.translatable(thanks), x, top + BODY, inner, Ui.TEXT);
            return;
        }
        KeeperView.Asks asks = view.asks();
        Request request = asks.open().orElse(null);
        if (request == null) {
            Ui.text(graphics, font, Component.translatable(asks.done() < asks.all() ? "screen.longhaul.keeper_asks_later" : "screen.longhaul.keeper_asks_none"),
                    x, top + BODY, inner, Ui.TEXT);
            return;
        }
        Ui.text(graphics, font, Component.translatable(request.key("ask")), x, top + BODY, inner, Ui.TEXT);

        int y = top + WANTED;
        graphics.text(font, Component.translatable("screen.longhaul.keeper_wants." + request.kind().getSerializedName()), x, y, Ui.DIM, false);
        ItemStack icon = icon(request);
        graphics.item(icon, x, y + 12);
        Component name = request.want().tag() ? Component.translatable(request.key("want")) : icon.getHoverName();
        Ui.line(graphics, font, Component.translatable("screen.longhaul.keeper_good", request.count(), name), x + 24, y + 11, inner - 24, Ui.GOLD);
        int carried = request.carried(minecraft.player);
        graphics.text(font, Component.translatable("screen.longhaul.keeper_carried", Math.min(carried, request.count()), request.count()), x + 24, y + 21,
                carried >= request.count() ? Ui.GOOD : Ui.TEXT, false);

        y = top + PAY;
        graphics.text(font, Component.translatable("screen.longhaul.keeper_pays"), x, y, Ui.DIM, false);
        Request.Pay pay = request.pay();
        int at = x;
        if (pay.camp() && asks.grows()) {
            at = pay(graphics, new ItemStack(Items.CAMPFIRE), Component.translatable("screen.longhaul.keeper_pays_camp"), at, y + 11);
        } else if (pay.attachment().isPresent()) {
            ItemStack item = new ItemStack(BuiltInRegistries.ITEM.getValue(pay.attachment().get()));
            at = pay(graphics, item, item.getHoverName(), at, y + 11);
        }
        if (pay.emeralds() > 0) {
            pay(graphics, new ItemStack(Items.EMERALD), Component.translatable("screen.longhaul.keeper_pays_emeralds", pay.emeralds()), at, y + 11);
        }
    }

    /** Returns where the next one goes. */
    private int pay(GuiGraphicsExtractor graphics, ItemStack icon, Component text, int x, int y) {
        graphics.item(icon, x, y);
        graphics.text(font, text, x + 20, y + 5, Ui.GOLD, false);
        return x + 32 + font.width(text);
    }

    /** The items of a tag take turns, a second each. */
    private ItemStack icon(Request request) {
        if (!request.want().tag()) {
            return new ItemStack(BuiltInRegistries.ITEM.getValue(request.want().id()));
        }
        List<ItemStack> any = new ArrayList<>();
        BuiltInRegistries.ITEM.getTagOrEmpty(request.tag()).forEach(item -> any.add(new ItemStack(item)));
        return any.isEmpty() ? ItemStack.EMPTY : any.get((int) (now() / 20 % any.size()));
    }

    private void stack(GuiGraphicsExtractor graphics, ItemStack stack, int x, int y) {
        graphics.item(stack, x, y);
        graphics.itemDecorations(font, stack, x, y);
    }
}
