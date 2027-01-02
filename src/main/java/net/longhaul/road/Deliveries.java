package net.longhaul.road;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.longhaul.LongHaul;
import net.longhaul.config.LongHaulConfig;
import net.longhaul.data.Settings;
import net.longhaul.keeper.Requests;
import net.longhaul.net.OutpostActionPayload;
import net.longhaul.raider.RaiderCamps;
import net.longhaul.raider.RaiderSites;
import net.longhaul.road.OutpostView.Talk;
import net.longhaul.road.Outposts.Outpost;
import net.longhaul.works.BuiltBlocks;
import net.longhaul.works.Thanks;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.ContainerUser;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/** What happens at an outpost: taking loads on, handing them in, orders, lockers and standing. */
public final class Deliveries {
    private static final double REACH = 10;
    private static final int OFFERS = 3;
    private static final int ORDER_RANGE = 4000;
    private static final int TICKS_PER_BLOCK_SHIPPED = 4;
    private static final int PRISTINE = 90;
    /** Condition of cargo that had to be handed out a second time. */
    private static final int REPACKED = 60;

    /** How many things keepers of wayside camps have to say. */
    private static final int CAMP_GREETINGS = 8;

    private static final int STORY_STANDING = 15;
    private static final int ORDER_STANDING = 12;
    private static final int SENDER_STANDING = 6;
    private static final int DROPPED_ORDER = -4;

    /** Recipes shown to a carrier on reaching each rank. */
    private static final List<List<String>> RANK_RECIPES = List.of(
            List.of("road_paver", "rope_ladder"), List.of("bridge_kit"), List.of("zipline_anchor"), List.of());

    private Deliveries() {
    }

    // Talking

    /** The player walked up and said hello. Anything they brought is handed in first. */
    public static void talk(ServerPlayer player, Outpost here) {
        if (here == null || !isNear(player, here)) {
            return;
        }
        Journey journey = Journey.of(player);

        Haul order = journey.order().orElse(null);
        if (order != null && order.to() == here.id) {
            List<Parcel.Place> parcels = Parcel.findAll(player, order.run());
            int missing = Cargo.parcels(order.cargo()) - parcels.size();
            if (missing <= 0) {
                show(player, here, Talk.ORDER_DONE, "", finishOrder(player, here, order, parcels));
                return;
            }
            if (!hasStory(player, here, journey)) {
                show(player, here, Talk.ORDER_MISSING, "", missing);
                return;
            }
            // The story doesn't wait for an order that may never be complete.
            tell(player, Component.translatable("screen.longhaul.talk.order_missing", missing));
        }
        if (here.isVillage()) {
            show(player, here, Talk.VILLAGE, "", 0);
            return;
        }

        if (!here.isStation()) {
            show(player, here, Talk.CAMP, "", 1 + Math.floorMod(here.id, CAMP_GREETINGS));
            return;
        }

        List<Stop> road = Settings.server().road();
        List<Outpost> stations = Outposts.get(player.level().getServer()).stations();
        int index = stations.indexOf(here);
        int at = journey.done().size();
        Haul story = journey.story().orElse(null);
        if (story != null && story.to() == here.id) {
            List<Parcel.Place> parcels = Parcel.findAll(player, story.run());
            int missing = Cargo.parcels(story.cargo()) - parcels.size();
            if (missing > 0) {
                show(player, here, Talk.MISSING, here.stop, missing);
            } else {
                show(player, here, Talk.DELIVERED, here.stop, finishStory(player, here, story, parcels));
            }
        } else if (index == at && story != null) {
            show(player, here, Talk.CARRYING, "", 0);
        } else if (index == at && at + 1 < road.size()) {
            boolean ready = at + 1 < stations.size();
            show(player, here, ready ? Talk.OFFER : Talk.SCOUTING, road.get(at + 1).id(), 0);
        } else {
            show(player, here, index <= at ? Talk.AFTER : Talk.STRANGER, here.stop, 0);
        }
    }

    /** Whether the player has a story delivery to hand in here, to take on here, or to have made up again. */
    private static boolean hasStory(ServerPlayer player, Outpost here, Journey journey) {
        if (!here.isStation()) {
            return false;
        }
        int at = journey.done().size();
        return journey.story().filter(h -> h.to() == here.id).isPresent()
                || Outposts.get(player.level().getServer()).stations().indexOf(here) == at && at + 1 < Settings.server().road().size();
    }

    /** Whether the player is close enough to an outpost to do business there. */
    public static boolean isNear(ServerPlayer player, Outpost here) {
        return player.level().dimension() == Level.OVERWORLD && player.position().distanceTo(net.minecraft.world.phys.Vec3.atCenterOf(here.pos())) <= REACH;
    }

    private static void show(ServerPlayer player, Outpost here, Talk talk, String stop, int value) {
        if (player.connection == null || !ServerPlayNetworking.canSend(player, OutpostView.TYPE)) {
            return;
        }
        Outposts outposts = Outposts.get(player.level().getServer());
        Journey journey = Journey.of(player);
        boolean linked = journey.isLinked(here.id);
        BuiltBlocks.get(player.level().getServer()).prune(player);

        List<OutpostView.Target> targets = new ArrayList<>();
        for (Outpost other : outposts.all()) {
            if (linked && other != here && journey.isLinked(other.id)) {
                targets.add(new OutpostView.Target(other.id, other.name, Math.max(1, distance(here, other) * TICKS_PER_BLOCK_SHIPPED / 1200)));
            }
        }
        Route route = Route.NONE;
        int raiders = 0;
        int detour = 0;
        if (talk == Talk.OFFER) {
            Outpost to = outposts.stations().get(journey.done().size() + 1);
            route = to.route;
            RaiderCamps.Camp camp = RaiderCamps.get(player.level().getServer()).onLegTo(to.id);
            if (camp != null && camp.isManned(player.level().getServer())) {
                raiders = Math.max(1, RaiderSites.along(route.path(), camp.pos()));
                detour = camp.extra;
            }
        }
        int stacks = (int) outposts.locker(here.id, player.getUUID()).stream().filter(s -> !s.isEmpty()).count();
        ServerPlayNetworking.send(player, new OutpostView(here.id, here.name, here.isStation() ? here.place() : here.person, talk, stop, value, land(player, here),
                journey.order().isPresent() ? List.of() : offers(player, here), targets, stacks, route,
                Requests.progress(player, here).open().isPresent(), raiders, detour, coming(player)));
    }

    public static OutpostView.Land land(ServerPlayer player, Outpost here) {
        LongHaulConfig.Territory rules = Settings.server().config().territory();
        Journey journey = Journey.of(player);
        int standing = journey.standingAt(here.id);
        int tier = rules.tier(standing);
        int next = tier + 1 < rules.tiers().size() ? rules.tiers().get(tier + 1).standing() : -1;
        int used = BuiltBlocks.get(player.level().getServer()).countIn(player, here);
        return new OutpostView.Land(journey.isLinked(here.id), standing, tier, used, rules.blocks(standing), next);
    }

    // Buttons

    public static void act(ServerPlayer player, OutpostActionPayload request) {
        if (!player.isAlive() || player.isSpectator()) {
            return;
        }
        switch (request.action()) {
            case THANK -> Thanks.thank(player);
            case DROP_ORDER -> dropOrder(player);
            default -> {
                Outpost here = Outposts.get(player.level().getServer()).byId(request.outpost());
                if (here == null || !isNear(player, here)) {
                    return;
                }
                switch (request.action()) {
                    case TALK -> talk(player, here);
                    case ACCEPT -> accept(player, here);
                    case REPLACE -> replace(player, here);
                    case TAKE_ORDER -> takeShown(player, here, request.argument());
                    case OPEN_LOCKER -> openLocker(player, here);
                    case SEND_LOCKER -> sendLocker(player, here, request.argument());
                    default -> {
                    }
                }
            }
        }
    }

    private static boolean hasRoom(ServerPlayer player, List<Cargo> cargo, List<Stop.Reward> gifts) {
        LoadCheck check = LoadCheck.of(player, cargo, gifts);
        if (!check.fits()) {
            tell(player, Component.translatable("message.longhaul.no_room", check.needed(), check.free()));
        }
        return check.fits();
    }

    /** Takes on the next story delivery. Returns whether it worked. */
    public static boolean accept(ServerPlayer player, Outpost here) {
        Journey journey = Journey.of(player);
        List<Stop> road = Settings.server().road();
        List<Outpost> stations = Outposts.get(player.level().getServer()).stations();
        int at = journey.done().size();
        if (stations.indexOf(here) != at || at + 1 >= Math.min(stations.size(), road.size()) || journey.story().isPresent()) {
            return false;
        }
        Stop stop = road.get(at + 1);
        if (!hasRoom(player, stop.cargo(), stop.gifts())) {
            return false;
        }
        Outpost to = stations.get(at + 1);
        Haul haul = new Haul(journey.runs() + 1, here.id, to.id, to.name, to.pos(), stop.cargo(), stop.key("reason"), 0, -1, to.route);
        journey.withStory(haul).addStanding(here.id, 0).save(player);
        // A frame first, to carry the load on. The rest last, so it doesn't take the load's place.
        List<ItemStack> gifts = new ArrayList<>(stop.gifts().stream().map(Deliveries::stack).toList());
        gifts.removeIf(stack -> {
            boolean wear = Settings.server().isFrame(stack) && player.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
            if (wear) {
                player.setItemSlot(EquipmentSlot.CHEST, stack);
            }
            return wear;
        });
        Parcel.create(player, haul, 100).forEach(parcel -> Parcel.load(player, parcel));
        gifts.forEach(stack -> give(player, stack));
        award(player, "root");
        sound(player, true);
        return true;
    }

    /** Hands out a delivery again after some of it was lost. The old parcels are void, and the new ones have been knocked about. */
    public static boolean replace(ServerPlayer player, Outpost here) {
        Journey journey = Journey.of(player);
        Haul story = journey.story().orElse(null);
        if (story == null || story.from() != here.id) {
            return false;
        }
        int have = Parcel.findAll(player, story.run()).size();
        int needed = Cargo.parcels(story.cargo());
        if (Parcel.room(player) + have < needed) {
            tell(player, Component.translatable("message.longhaul.no_room", needed, Parcel.room(player) + have));
            return false;
        }
        Haul again = story.withRun(journey.runs() + 1);
        journey.withStory(again).save(player);
        Parcel.tidy(player);
        Parcel.create(player, again, REPACKED).forEach(parcel -> Parcel.load(player, parcel));
        sound(player, true);
        return true;
    }

    // Handing in

    private static int unload(List<Parcel.Place> parcels) {
        int condition = 0;
        for (Parcel.Place parcel : parcels) {
            condition += Parcel.of(parcel.stack()).condition();
            parcel.in().setItem(parcel.slot(), ItemStack.EMPTY);
        }
        return parcels.isEmpty() ? 100 : condition / parcels.size();
    }

    private static int finishStory(ServerPlayer player, Outpost here, Haul haul, List<Parcel.Place> parcels) {
        int condition = unload(parcels);
        LongHaulConfig config = Settings.server().config();
        Journey before = Journey.of(player);
        Journey after = before.finishStory(condition)
                .addStanding(here.id, STORY_STANDING)
                .addStanding(haul.from(), SENDER_STANDING);
        after.save(player);

        List<Stop> road = Settings.server().road();
        int index = after.done().size();
        Stop stop = road.get(index);
        stop.rewards().forEach(reward -> give(player, stack(reward)));
        if (condition >= PRISTINE) {
            stop.bonus().forEach(reward -> give(player, stack(reward)));
            award(player, "pristine");
        }
        Outposts.get(player.level().getServer()).delivered(here);
        player.giveExperiencePoints(stop.xp() * (50 + condition / 2) / 100);
        if (index + 1 >= road.size() || road.get(index + 1).chapter() != stop.chapter()) {
            award(player, "chapter_" + stop.chapter());
        }

        int rank = after.rank(config);
        if (rank > before.rank(config)) {
            tell(player, rankMessage(rank));
            if (rank <= RANK_RECIPES.size()) {
                recipes(player, RANK_RECIPES.get(rank - 1).stream()
                        .<ResourceKey<net.minecraft.world.item.crafting.Recipe<?>>>map(name -> ResourceKey.create(Registries.RECIPE, LongHaul.id(name))).toList());
            }
        }
        sound(player, false);
        return condition;
    }

    /** Names of the recipes that come with a rank. */
    public static List<String> learned(int rank) {
        return rank >= 1 && rank <= RANK_RECIPES.size() ? RANK_RECIPES.get(rank - 1) : List.of();
    }

    private static Component toolName(String recipe) {
        return new ItemStack(BuiltInRegistries.ITEM.getValue(LongHaul.id(recipe))).getHoverName();
    }

    /** What a carrier is told on reaching a rank, with the tools they can make from now on, if any. */
    static Component rankMessage(int rank, List<Component> tools) {
        MutableComponent message = Component.translatable("message.longhaul.rank", Component.translatable("rank.longhaul." + Math.min(rank, 4)));
        return tools.isEmpty() ? message
                : message.append("\n").append(Component.translatable("message.longhaul.rank_learned", ComponentUtils.formatList(tools, Component.literal(", "))));
    }

    /** The message for a rank, with the names of its tools. */
    public static Component rankMessage(int rank) {
        return rankMessage(rank, learned(rank).stream().map(Deliveries::toolName).toList());
    }

    private static void recipes(ServerPlayer player, List<ResourceKey<net.minecraft.world.item.crafting.Recipe<?>>> recipes) {
        if (player.connection != null) {
            player.awardRecipesByKey(recipes);
        }
    }

    private static int finishOrder(ServerPlayer player, Outpost here, Haul haul, List<Parcel.Place> parcels) {
        int condition = unload(parcels);
        boolean late = haul.isLate(player.level().getGameTime());
        float worth = (0.5F + condition / 200F) * (late ? 0.5F : 1);
        int pay = Math.max(1, Math.round(haul.pay() * worth));
        Journey after = Journey.of(player).finishOrder()
                .addStanding(here.id, Math.max(1, Math.round(ORDER_STANDING * worth)))
                .addStanding(haul.from(), Math.max(1, Math.round(SENDER_STANDING * worth)));
        after.save(player);
        Outposts.get(player.level().getServer()).delivered(here);
        give(player, new ItemStack(Items.EMERALD, Math.min(pay, 64)));
        player.giveExperiencePoints(pay * 3);
        if (condition >= PRISTINE) {
            award(player, "pristine");
        }
        if (after.orders() >= 10) {
            award(player, "orders_10");
        }
        sound(player, false);
        return pay;
    }

    // Orders

    static int distance(Outpost a, Outpost b) {
        return (int) Route.flat(a.pos(), b.pos());
    }

    /** Today's orders. They depend only on the outpost, the day and which other outposts are known, so they hold still. */
    public static List<OutpostView.Offer> offers(ServerPlayer player, Outpost here) {
        List<OrderTemplate> templates = Settings.server().orders();
        List<Outpost> known = Outposts.get(player.level().getServer()).all().stream()
                .filter(o -> o != here && o.isBuilt() && distance(here, o) <= ORDER_RANGE).toList();
        if (templates.isEmpty() || known.isEmpty()) {
            return List.of();
        }
        Random random = new Random(here.id * 7919L + player.level().getGameTime() / 24000 * 104729L);
        RaiderCamps camps = RaiderCamps.get(player.level().getServer());
        List<OutpostView.Offer> out = new ArrayList<>();
        List<OrderTemplate> left = new ArrayList<>();
        for (int i = 0; i < OFFERS; i++) {
            if (left.isEmpty()) {
                left.addAll(templates);
            }
            OrderTemplate template = left.remove(random.nextInt(left.size())); // No two alike on one day.
            Outpost to = known.get(random.nextInt(known.size()));
            int count = template.min() + random.nextInt(Math.max(1, template.max() - template.min() + 1));
            List<Cargo> cargo = List.of(template.cargo().withCount(count));
            int distance = distance(here, to);
            float work = distance + 8 * Math.abs(to.pos().getY() - here.pos().getY());
            boolean raiders = camps.areBetween(player.level().getServer(), here.pos(), to.pos());
            float bonus = raiders ? 1 + Settings.server().config().raiders().orderBonus() : 1;
            int pay = Math.clamp(Math.round(template.pay() * work / 100 * Cargo.loadFactor(cargo) * bonus), 1, 64);
            int minutes = template.minutesPerKm() == 0 ? 0 : Math.max(3, Math.round(template.minutesPerKm() * distance / 1000));
            out.add(new OutpostView.Offer(cargo, template.reason(), to.id, to.name, distance, pay, minutes, raiders));
        }
        return out;
    }

    /** Takes the order a player saw, by its {@link OutpostView.Offer#key}. If it's gone by now, shows them what there is instead. */
    private static void takeShown(ServerPlayer player, Outpost here, int key) {
        if (Journey.of(player).order().isPresent()) {
            return;
        }
        List<OutpostView.Offer> offers = offers(player, here);
        for (int i = 0; i < offers.size(); i++) {
            if (offers.get(i).key() == key) {
                takeOrder(player, here, i);
                return;
            }
        }
        tell(player, Component.translatable("message.longhaul.orders_changed"));
        talk(player, here);
    }

    public static boolean takeOrder(ServerPlayer player, Outpost here, int index) {
        Journey journey = Journey.of(player);
        List<OutpostView.Offer> offers = offers(player, here);
        if (index < 0 || index >= offers.size() || journey.order().isPresent() || !hasRoom(player, offers.get(index).cargo(), List.of())) {
            return false;
        }
        OutpostView.Offer offer = offers.get(index);
        Outpost to = Outposts.get(player.level().getServer()).byId(offer.to());
        long deadline = offer.minutes() == 0 ? -1 : player.level().getGameTime() + offer.minutes() * 1200L;
        Haul haul = new Haul(journey.runs() + 1, here.id, to.id, to.name, to.pos(), offer.cargo(), offer.reason(), offer.pay(), deadline, Route.NONE);
        journey.withOrder(haul).save(player);
        Parcel.create(player, haul, 100).forEach(parcel -> Parcel.load(player, parcel));
        RoadPlanning.routeOrder(player, here, to, haul.run());
        sound(player, true);
        return true;
    }

    /** Gives up on an order, wherever the player is. The sender won't be pleased. */
    public static void dropOrder(ServerPlayer player) {
        Journey journey = Journey.of(player);
        journey.order().ifPresent(order -> {
            Journey after = journey.withOrder(null);
            (after.isLinked(order.from()) ? after.addStanding(order.from(), DROPPED_ORDER) : after).save(player);
            Parcel.tidy(player);
            tell(player, Component.translatable("message.longhaul.order_dropped"));
        });
    }

    // Lockers

    private static void openLocker(ServerPlayer player, Outpost here) {
        if (!Journey.of(player).isLinked(here.id)) {
            return;
        }
        Outposts outposts = Outposts.get(player.level().getServer());
        NonNullList<ItemStack> items = outposts.locker(here.id, player.getUUID());
        SimpleContainer container = new SimpleContainer(items.toArray(ItemStack[]::new)) {
            @Override
            public boolean stillValid(Player user) {
                return player.isAlive() && isNear(player, here);
            }

            @Override
            public void setChanged() {
                super.setChanged();
                outposts.setLocker(here.id, player.getUUID(), getItems());
            }

            @Override
            public void stopOpen(ContainerUser user) {
                // Somebody is waiting for those.
                for (int i = 0; i < getContainerSize(); i++) {
                    if (Parcel.of(getItem(i)) != null) {
                        Parcel.load(player, removeItemNoUpdate(i));
                    }
                }
                setChanged();
            }
        };
        player.openMenu(new SimpleMenuProvider((id, inventory, p) -> ChestMenu.threeRows(id, inventory, container),
                Component.translatable("container.longhaul.locker", Component.translatable(here.name))));
    }

    /** Sends everything in the locker here to the locker at another linked outpost. It takes as long as someone walking. */
    public static boolean sendLocker(ServerPlayer player, Outpost here, int target) {
        Outposts outposts = Outposts.get(player.level().getServer());
        Outpost to = outposts.byId(target);
        Journey journey = Journey.of(player);
        if (to == null || to == here || !journey.isLinked(here.id) || !journey.isLinked(to.id)) {
            return false;
        }
        // An open locker would write its contents back afterwards.
        if (player.containerMenu != player.inventoryMenu) {
            player.closeContainer();
        }
        int ticks = Math.max(1200, distance(here, to) * TICKS_PER_BLOCK_SHIPPED);
        if (!outposts.ship(player.getUUID(), here.id, to.id, player.level().getGameTime() + ticks)) {
            tell(player, Component.translatable("message.longhaul.locker_empty"));
            return false;
        }
        tell(player, Component.translatable("message.longhaul.shipped", Component.translatable(to.name), ticks / 1200));
        return true;
    }

    /** What is on its way to any of a player's lockers, soonest first. */
    public static List<OutpostView.Coming> coming(ServerPlayer player) {
        Outposts outposts = Outposts.get(player.level().getServer());
        long now = player.level().getGameTime();
        List<OutpostView.Coming> out = new ArrayList<>();
        for (Outposts.Shipment shipment : outposts.shipments.stream().filter(s -> s.owner().equals(player.getUUID()))
                .sorted(Comparator.comparingLong(Outposts.Shipment::arrives)).toList()) {
            long left = shipment.arrives() - now;
            boolean waits = left <= 0 && outposts.locker(shipment.to(), shipment.owner()).stream().noneMatch(ItemStack::isEmpty);
            out.add(new OutpostView.Coming(outposts.byId(shipment.to()).name, shipment.items().size(), waits ? 0 : (int) Math.max(1, Math.round(left / 1200.0))));
        }
        return out;
    }

    // Helpers

    public static ItemStack stack(Stop.Reward reward) {
        return new ItemStack(BuiltInRegistries.ITEM.getValue(reward.item()), reward.count());
    }

    /** Into the inventory, or at the player's feet if it won't fit. */
    public static void give(ServerPlayer player, ItemStack stack) {
        player.getInventory().add(stack);
        if (!stack.isEmpty()) {
            ItemEntity item = player.createItemStackToDrop(stack, false, false);
            if (item != null) {
                player.level().addFreshEntity(item);
            }
        }
    }

    public static void award(ServerPlayer player, String advancement) {
        var holder = player.level().getServer().getAdvancements().get(LongHaul.id("road/" + advancement));
        if (holder != null) {
            player.getAdvancements().award(holder, "done");
        }
    }

    public static void tell(ServerPlayer player, Component message) {
        if (player.connection != null) {
            player.sendSystemMessage(message);
        }
    }

    private static void sound(ServerPlayer player, boolean loading) {
        player.level().playSound(null, player, loading ? SoundEvents.ARMOR_EQUIP_LEATHER.value() : SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8F, 1);
    }
}
