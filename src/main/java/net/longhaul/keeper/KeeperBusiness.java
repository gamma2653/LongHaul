package net.longhaul.keeper;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.longhaul.camp.Lands;
import net.longhaul.config.Keepers;
import net.longhaul.data.Settings;
import net.longhaul.keeper.KeeperStore.Job;
import net.longhaul.net.KeeperActionPayload;
import net.longhaul.road.Deliveries;
import net.longhaul.road.Journey;
import net.longhaul.road.Outposts;
import net.longhaul.road.Outposts.Outpost;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.ContainerUser;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;

/** What keepers do besides deliveries: they mind things for people, sell what their land has, and some ask for things. */
public final class KeeperBusiness {
    private KeeperBusiness() {
    }

    /** A button on the keeper's screen. */
    public static void act(ServerPlayer player, KeeperActionPayload request) {
        Outpost here = Outposts.get(player.level().getServer()).byId(request.outpost());
        if (!isServed(player, here)) {
            return;
        }
        long now = player.level().getGameTime();
        switch (request.action()) {
            case OPEN -> show(player, here, false);
            case LEAVE -> openBox(player, here, request.argument() == KeeperActionPayload.GROUND);
            case COLLECT -> {
                collect(player, here, request.argument(), now);
                show(player, here, true);
            }
            case TAKE_BACK -> {
                takeBack(player, here, request.argument(), now);
                show(player, here, true);
            }
            case BUY -> {
                buy(player, here, request.argument(), now);
                show(player, here, true);
            }
            case HAND_IN -> show(player, here, true, Requests.handIn(player, here, request.argument()));
        }
    }

    /** Whether there is a keeper at this outpost, close enough to talk to. */
    private static boolean isServed(ServerPlayer player, Outpost here) {
        if (here == null || here.isVillage() || here.keeper() == null || !player.isAlive() || player.isSpectator() || !Deliveries.isNear(player, here)) {
            return false;
        }
        Entity keeper = player.level().getEntity(here.keeper());
        return keeper != null && keeper.isAlive();
    }

    /** @param update only bring the screen up to date if it is still open */
    public static void show(ServerPlayer player, Outpost here, boolean update) {
        show(player, here, update, null);
    }

    /** @param finished the request that was finished just now, or null */
    private static void show(ServerPlayer player, Outpost here, boolean update, Requests.Finished finished) {
        if (player.connection == null || !ServerPlayNetworking.canSend(player, KeeperView.TYPE)) {
            return;
        }
        KeeperStore store = KeeperStore.get(player.level().getServer());
        Keepers config = Settings.server().config().keepers();
        long day = Trade.day(player.level().getGameTime());
        KeeperView.Mind mind = new KeeperView.Mind(minds(player, here), Minding.canGrow(here.stage()), config.jobs(), store.jobs(here.id, player.getUUID()));
        List<KeeperView.Sale> goods = goods(here).stream().map(good -> new KeeperView.Sale(lot(good), good.price(),
                Math.max(0, good.stock() - store.bought(here.id, player.getUUID(), good.item(), day)))).toList();
        Requests.Progress asks = Requests.progress(player, here);
        ServerPlayNetworking.send(player, new KeeperView(here.id, here.isStation() ? here.name : here.person, here.isStation() ? here.place() : here.name,
                update, mind, new KeeperView.Shop(goods),
                new KeeperView.Asks(asks.open(), Outposts.get(player.level().getServer()).canGrow(here), asks.done(), asks.all(), Optional.ofNullable(finished).map(Requests.Finished::thanks))));
    }

    // Minding

    /** Keepers look after things for people they have done business with. */
    public static boolean minds(ServerPlayer player, Outpost here) {
        return !Settings.server().config().keepers().needsLink() || Journey.of(player).isLinked(here.id);
    }

    private static void openBox(ServerPlayer player, Outpost here, boolean ground) {
        if (!minds(player, here) || ground && !Minding.canGrow(here.stage())) {
            return;
        }
        SimpleContainer box = new SimpleContainer(9) {
            @Override
            public boolean stillValid(Player user) {
                return isServed(player, here);
            }

            @Override
            public void stopOpen(ContainerUser user) {
                List<ItemStack> stacks = removeAllItems();
                handOver(player, here, stacks, ground);
            }
        };
        player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new ChestMenu(MenuType.GENERIC_9x1, id, inventory, box, 1),
                Component.translatable(ground ? "container.longhaul.keeper_ground" : "container.longhaul.keeper_fire")));
    }

    /** The box was closed, for whatever reason: the player may be dead, gone or far away by now. */
    private static void handOver(ServerPlayer player, Outpost here, List<ItemStack> stacks, boolean ground) {
        boolean served = isServed(player, here);
        // Somebody whose connection broke was standing here a moment ago.
        List<ItemStack> back = served || player.hasDisconnected() ? leave(player, here, stacks, ground, here.stage(), player.level().getGameTime()) : stacks;
        Keepers config = Settings.server().config().keepers();
        if (served && !back.isEmpty()) {
            long good = back.stream().filter(s -> Minding.plan(player.level(), s, ground, here.stage(), config).isPresent()).count();
            if (good > 0) {
                Deliveries.tell(player, Component.translatable("message.longhaul.keeper_full", config.jobs()));
            }
            if (good < back.size()) {
                Deliveries.tell(player, Component.translatable("message.longhaul.keeper_useless"));
            }
        }
        back.forEach(stack -> giveBack(player, stack));
        if (served) {
            show(player, here, false);
        }
    }

    /**
     * Leaves stacks with the keeper.
     *
     * @param ground whether to plant them, instead of putting them on the fire
     * @param stage  how far the camp has grown
     * @return what the keeper won't take
     */
    public static List<ItemStack> leave(ServerPlayer player, Outpost here, List<ItemStack> stacks, boolean ground, int stage, long now) {
        KeeperStore store = KeeperStore.get(player.level().getServer());
        Keepers config = Settings.server().config().keepers();
        List<ItemStack> back = new ArrayList<>();
        for (ItemStack stack : stacks) {
            if (stack.isEmpty()) {
                continue;
            }
            Minding.Plan plan = minds(player, here) && store.jobs(here.id, player.getUUID()).size() < config.jobs()
                    ? Minding.plan(player.level(), stack, ground, stage, config).orElse(null) : null;
            if (plan == null) {
                back.add(stack);
            } else {
                store.addJob(here.id, player.getUUID(), plan, ItemStackTemplate.fromNonEmptyStack(stack), now);
            }
        }
        return back;
    }

    /** Hands over what is ready of a job. Returns whether there was anything. */
    public static boolean collect(ServerPlayer player, Outpost here, int id, long now) {
        return settle(player, here, id, now, false);
    }

    /** Ends a job: hands over what is ready, and the rest as it was. */
    public static boolean takeBack(ServerPlayer player, Outpost here, int id, long now) {
        return settle(player, here, id, now, true);
    }

    private static boolean settle(ServerPlayer player, Outpost here, int id, long now, boolean all) {
        KeeperStore store = KeeperStore.get(player.level().getServer());
        List<Job> jobs = new ArrayList<>(store.jobs(here.id, player.getUUID()));
        Job job = jobs.stream().filter(j -> j.id() == id).findFirst().orElse(null);
        if (job == null) {
            return false;
        }
        int ready = job.ready(now);
        int unfinished = job.unfinished(now);
        if (ready == 0 && !all) {
            return false;
        }
        if (all || unfinished == 0) {
            jobs.remove(job);
        } else {
            jobs.set(jobs.indexOf(job), job.withTaken(job.taken() + ready));
        }
        store.setJobs(here.id, player.getUUID(), jobs);
        give(player, job.result(), ready * job.result().count());
        if (all) {
            give(player, job.input(), unfinished);
        }
        return true;
    }

    // Trade

    /** What this keeper sells. */
    public static List<Trade.Good> goods(Outpost here) {
        return Trade.offered(Lands.byId(here.land()), here.pos());
    }

    private static ItemStackTemplate lot(Trade.Good good) {
        return new ItemStackTemplate(BuiltInRegistries.ITEM.getValue(good.item()), good.count());
    }

    /** Buys one lot of a good. Returns whether it worked. */
    public static boolean buy(ServerPlayer player, Outpost here, int index, long now) {
        List<Trade.Good> goods = goods(here);
        if (index < 0 || index >= goods.size()) {
            return false;
        }
        Trade.Good good = goods.get(index);
        KeeperStore store = KeeperStore.get(player.level().getServer());
        long day = Trade.day(now);
        if (store.bought(here.id, player.getUUID(), good.item(), day) >= good.stock() || player.getInventory().countItem(Items.EMERALD) < good.price()) {
            return false;
        }
        player.getInventory().clearOrCountMatchingItems(s -> s.is(Items.EMERALD), false, good.price(), new SimpleContainer(0));
        store.addBought(here.id, player.getUUID(), good.item(), day);
        give(player, lot(good), good.count());
        return true;
    }

    // Helpers

    private static void give(ServerPlayer player, ItemStackTemplate what, int count) {
        while (count > 0) {
            ItemStack stack = what.withCount(1).create();
            stack.setCount(Math.min(count, stack.getMaxStackSize()));
            count -= stack.getCount();
            giveBack(player, stack);
        }
    }

    /** Into the inventory, or on the ground if it won't fit or the player has gone and been saved already. */
    private static void giveBack(ServerPlayer player, ItemStack stack) {
        if (!player.isRemoved() && !player.hasDisconnected() && player.isAlive()) {
            Deliveries.give(player, stack);
            return;
        }
        ItemEntity item = player.createItemStackToDrop(stack, false, false);
        if (item != null) {
            player.level().addFreshEntity(item);
        }
    }
}
