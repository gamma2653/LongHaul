package net.longhaul.test;

import com.mojang.serialization.JsonOps;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.longhaul.camp.Land;
import net.longhaul.camp.Lands;
import net.longhaul.data.Settings;
import net.longhaul.keeper.Growing;
import net.longhaul.keeper.KeeperBusiness;
import net.longhaul.keeper.KeeperStore;
import net.longhaul.keeper.KeeperStore.Job;
import net.longhaul.keeper.Trade;
import net.longhaul.net.KeeperActionPayload;
import net.longhaul.net.KeeperActionPayload.Action;
import net.longhaul.road.Journey;
import net.longhaul.road.Outposts;
import net.longhaul.road.Outposts.Outpost;
import net.longhaul.road.Route;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** What keepers mind and sell. The time and the camp's stage are passed in, so nothing here has to wait. */
public class KeeperGameTest {
    private static final long NOW = 100_000;

    /** Somebody who has done business here. */
    private static ServerPlayer friend(GameTestHelper helper, Outpost here) {
        ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        player.setPos(helper.absoluteVec(new Vec3(4.5, 2, 4.5)));
        Journey.of(player).addStanding(here.id, 1).save(player);
        return player;
    }

    private static Outpost outpost(GameTestHelper helper) {
        return Outposts.get(helper.getLevel().getServer()).add("", "village.longhaul.0", helper.absolutePos(new BlockPos(4, 2, 4)), Route.NONE);
    }

    private static KeeperStore store(GameTestHelper helper) {
        return KeeperStore.get(helper.getLevel().getServer());
    }

    private static List<ItemStack> fire(ServerPlayer player, Outpost here, int stage, ItemStack... stacks) {
        return KeeperBusiness.leave(player, here, List.of(stacks), false, stage, NOW);
    }

    /** In the inventory and on the ground around it, where things go that don't fit. */
    private static int count(ServerPlayer player, Item item) {
        return player.getInventory().countItem(item) + player.level().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(2),
                e -> e.getItem().is(item)).stream().mapToInt(e -> e.getItem().getCount()).sum();
    }

    @GameTest
    public void oreIsSmeltedInProportionToTheTime(GameTestHelper helper) {
        Outpost here = outpost(helper);
        ServerPlayer player = friend(helper, here);
        helper.assertTrue(fire(player, here, 0, new ItemStack(Items.RAW_IRON, 16)).isEmpty(), "the keeper takes it");
        Job job = store(helper).jobs(here.id, player.getUUID()).getFirst();

        helper.assertFalse(KeeperBusiness.collect(player, here, job.id(), NOW), "nothing at once");
        helper.assertTrue(KeeperBusiness.collect(player, here, job.id(), NOW + 1100), "some of it");
        helper.assertValueEqual(count(player, Items.IRON_INGOT), 5, "ingots after 1100 ticks");
        helper.assertFalse(KeeperBusiness.collect(player, here, job.id(), NOW + 1100), "not twice");
        helper.assertValueEqual(store(helper).jobs(here.id, player.getUUID()).size(), 1, "the rest is still there");

        helper.assertTrue(KeeperBusiness.collect(player, here, job.id(), NOW + 1_000_000), "the rest");
        helper.assertValueEqual(count(player, Items.IRON_INGOT), 16, "all of it, and no more");
        helper.assertTrue(store(helper).jobs(here.id, player.getUUID()).isEmpty(), "done");
        helper.assertFalse(KeeperBusiness.collect(player, here, job.id(), NOW + 1_000_000), "nothing left");
        helper.succeed();
    }

    @GameTest
    public void grownCampsCookFaster(GameTestHelper helper) {
        Outpost here = outpost(helper);
        ServerPlayer player = friend(helper, here);
        fire(player, here, 0, new ItemStack(Items.BEEF, 10));
        fire(player, here, 1, new ItemStack(Items.COD, 10));
        List<Job> jobs = store(helper).jobs(here.id, player.getUUID());
        jobs.forEach(job -> KeeperBusiness.collect(player, here, job.id(), NOW + 1000));
        helper.assertValueEqual(count(player, Items.COOKED_BEEF), 5, "beef over a young camp's fire");
        helper.assertValueEqual(count(player, Items.COOKED_COD), 10, "cod in a grown camp");
        helper.succeed();
    }

    @GameTest
    public void seedsNeedAGrownCamp(GameTestHelper helper) {
        Outpost here = outpost(helper);
        ServerPlayer player = friend(helper, here);
        List<ItemStack> seeds = List.of(new ItemStack(Items.CARROT, 4));
        helper.assertValueEqual(KeeperBusiness.leave(player, here, seeds, true, 0, NOW).size(), 1, "handed back by a young camp");
        helper.assertTrue(KeeperBusiness.leave(player, here, seeds, true, 1, NOW).isEmpty(), "taken by a grown one");
        Growing carrots = Growing.all().get(BuiltInRegistries.ITEM.getKey(Items.CARROT));
        Job job = store(helper).jobs(here.id, player.getUUID()).getFirst();
        KeeperBusiness.collect(player, here, job.id(), NOW + job.ticks() * 2L);
        helper.assertValueEqual(count(player, Items.CARROT), 2 * carrots.yield(), "two seeds' worth");
        helper.succeed();
    }

    /** A potato can be baked or planted: that's for the player to say. */
    @GameTest
    public void potatoesGoWhereTheyArePut(GameTestHelper helper) {
        Outpost here = outpost(helper);
        ServerPlayer player = friend(helper, here);
        fire(player, here, 1, new ItemStack(Items.POTATO, 1));
        KeeperBusiness.leave(player, here, List.of(new ItemStack(Items.POTATO, 1)), true, 1, NOW);
        List<Job> jobs = store(helper).jobs(here.id, player.getUUID());
        helper.assertTrue(jobs.get(0).result().create().is(Items.BAKED_POTATO), "baked");
        helper.assertTrue(jobs.get(1).result().create().is(Items.POTATO), "planted");
        helper.succeed();
    }

    @GameTest
    public void whatCannotBeMindedComesBack(GameTestHelper helper) {
        Outpost here = outpost(helper);
        ServerPlayer player = friend(helper, here);
        List<ItemStack> back = fire(player, here, 3, new ItemStack(Items.DIAMOND, 3), new ItemStack(Items.RAW_GOLD, 2), new ItemStack(Items.BREAD), ItemStack.EMPTY);
        helper.assertValueEqual(back.size(), 2, "diamonds and bread");
        helper.assertValueEqual(back.getFirst().getCount(), 3, "all the diamonds");
        helper.assertValueEqual(store(helper).jobs(here.id, player.getUUID()).size(), 1, "gold is minded");
        helper.assertValueEqual(KeeperBusiness.leave(player, here, List.of(new ItemStack(Items.RAW_GOLD)), true, 3, NOW).size(), 1, "gold doesn't grow");
        helper.succeed();
    }

    @GameTest
    public void thereIsALimitToTheJobs(GameTestHelper helper) {
        Outpost here = outpost(helper);
        ServerPlayer player = friend(helper, here);
        int limit = Settings.server().config().keepers().jobs();
        ItemStack[] stacks = new ItemStack[limit + 2];
        java.util.Arrays.setAll(stacks, i -> new ItemStack(Items.COBBLESTONE, i + 1));
        List<ItemStack> back = fire(player, here, 0, stacks);
        helper.assertValueEqual(store(helper).jobs(here.id, player.getUUID()).size(), limit, "jobs");
        helper.assertValueEqual(back.stream().mapToInt(ItemStack::getCount).sum(), limit + 1 + limit + 2, "the rest comes back");
        helper.succeed();
    }

    @GameTest
    public void nothingIsLostOrDoubled(GameTestHelper helper) {
        Outpost here = outpost(helper);
        ServerPlayer player = friend(helper, here);
        fire(player, here, 0, new ItemStack(Items.RAW_COPPER, 64));
        int id = store(helper).jobs(here.id, player.getUUID()).getFirst().id();
        KeeperBusiness.collect(player, here, id, NOW + 200 * 10);
        // The clock was set back meanwhile.
        helper.assertFalse(KeeperBusiness.collect(player, here, id, NOW + 200), "nothing new");
        helper.assertTrue(KeeperBusiness.takeBack(player, here, id, NOW + 200 * 25 + 50), "taken back");
        helper.assertFalse(KeeperBusiness.takeBack(player, here, id, NOW + 200 * 25 + 50), "once");
        helper.assertValueEqual(count(player, Items.COPPER_INGOT), 25, "smelted");
        helper.assertValueEqual(count(player, Items.RAW_COPPER), 39, "still raw");

        fire(player, here, 0, new ItemStack(Items.RAW_GOLD, 8));
        id = store(helper).jobs(here.id, player.getUUID()).getFirst().id();
        KeeperBusiness.collect(player, here, id, NOW + 200 * 4);
        KeeperBusiness.takeBack(player, here, id, NOW);
        helper.assertValueEqual(count(player, Items.GOLD_INGOT) + count(player, Items.RAW_GOLD), 8, "even if the clock ran backwards");
        helper.succeed();
    }

    @GameTest
    public void strangersAndFarAwayPeopleAreRefused(GameTestHelper helper) {
        Outpost here = outpost(helper);
        ServerPlayer player = friend(helper, here);
        Journey.START.save(player);
        helper.assertValueEqual(fire(player, here, 3, new ItemStack(Items.RAW_IRON)).size(), 1, "not from strangers");

        // Nobody keeps this outpost, so nothing asked of it from a screen may work.
        Journey.of(player).addStanding(here.id, 1).save(player);
        player.getInventory().add(new ItemStack(Items.EMERALD, 64));
        for (Action action : Action.values()) {
            KeeperBusiness.act(player, new KeeperActionPayload(here.id, action, 0));
        }
        helper.assertValueEqual(player.getInventory().countItem(Items.EMERALD), 64, "no trade without a keeper");
        helper.assertFalse(player.containerMenu instanceof ChestMenu, "and nowhere to put things");
        KeeperBusiness.act(player, new KeeperActionPayload(-1, Action.BUY, 0));
        helper.succeed();
    }

    @GameTest
    public void theStoreSurvivesSaving(GameTestHelper helper) {
        var ops = helper.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE);
        Outpost here = outpost(helper);
        ServerPlayer player = friend(helper, here);
        fire(player, here, 0, new ItemStack(Items.RAW_IRON, 16), new ItemStack(Items.BEEF, 3));
        player.getInventory().add(new ItemStack(Items.EMERALD, 64));
        helper.assertTrue(KeeperBusiness.buy(player, here, 0, NOW), "bought");

        KeeperStore copy = KeeperStore.CODEC.parse(ops, KeeperStore.CODEC.encodeStart(ops, store(helper)).getOrThrow()).getOrThrow();
        helper.assertTrue(copy.jobs(here.id, player.getUUID()).equals(store(helper).jobs(here.id, player.getUUID())), "the same jobs");
        helper.assertValueEqual(copy.jobs(here.id, player.getUUID()).size(), 2, "two of them");
        helper.assertValueEqual(copy.bought(here.id, player.getUUID(), KeeperBusiness.goods(here).getFirst().item(), Trade.day(NOW)), 1, "and what was bought");

        KeeperStore empty = KeeperStore.CODEC.parse(ops, new com.google.gson.JsonObject()).getOrThrow();
        helper.assertTrue(empty.jobs(here.id, player.getUUID()).isEmpty(), "an empty file is fine");
        helper.succeed();
    }

    @GameTest
    public void goodsCostEmeraldsAndRunOut(GameTestHelper helper) {
        Outpost here = outpost(helper);
        ServerPlayer player = friend(helper, here);
        Trade.Good good = KeeperBusiness.goods(here).getFirst();
        Item item = BuiltInRegistries.ITEM.getValue(good.item());
        helper.assertFalse(KeeperBusiness.buy(player, here, 0, NOW), "not for nothing");
        player.getInventory().add(new ItemStack(Items.EMERALD, good.price() * good.stock() + good.price()));
        for (int i = 1; i <= good.stock(); i++) {
            helper.assertTrue(KeeperBusiness.buy(player, here, 0, NOW), "lot " + i);
        }
        helper.assertValueEqual(count(player, item), good.count() * good.stock(), "goods");
        helper.assertValueEqual(player.getInventory().countItem(Items.EMERALD), good.price(), "emeralds left");
        helper.assertFalse(KeeperBusiness.buy(player, here, 0, NOW), "sold out for today");
        helper.assertValueEqual(player.getInventory().countItem(Items.EMERALD), good.price(), "and nothing is paid");
        helper.assertTrue(KeeperBusiness.buy(player, here, 0, NOW + 24000), "more tomorrow");
        helper.assertFalse(KeeperBusiness.buy(player, here, 99, NOW), "no such thing");
        helper.assertFalse(KeeperBusiness.buy(player, here, -1, NOW), "nor this");
        helper.succeed();
    }

    @GameTest
    public void everyLandHasGoodsAndEverySeedACrop(GameTestHelper helper) {
        Set<List<Trade.Good>> different = new HashSet<>();
        for (Land land : Settings.server().lands()) {
            helper.assertTrue(land.goods().size() >= 3, land.id() + " has goods");
            land.goods().forEach(good -> helper.assertTrue(BuiltInRegistries.ITEM.containsKey(good.item()), "item " + good.item()));
            for (int i = 0; i < 20; i++) {
                int offered = Trade.offered(land, new BlockPos(i * 311, 70, i * -97)).size();
                helper.assertTrue(offered == 3 || offered == 4, land.id() + " offers " + offered);
            }
            different.add(land.goods());
        }
        helper.assertValueEqual(different.size(), Settings.server().lands().size(), "lands with goods of their own");
        Set<List<Trade.Good>> camps = new HashSet<>();
        for (int i = 0; i < 20; i++) {
            camps.add(Trade.offered(Lands.byId("taiga"), new BlockPos(i * 311, 70, i * -97)));
        }
        helper.assertTrue(camps.size() > 5, "camps of one land differ");

        for (Item seed : List.of(Items.WHEAT_SEEDS, Items.BEETROOT_SEEDS, Items.CARROT, Items.POTATO, Items.MELON_SEEDS, Items.PUMPKIN_SEEDS,
                Items.NETHER_WART, Items.SWEET_BERRIES, Items.COCOA_BEANS, Items.TORCHFLOWER_SEEDS, Items.PITCHER_POD)) {
            helper.assertTrue(Growing.all().containsKey(BuiltInRegistries.ITEM.getKey(seed)), "grows " + seed);
        }
        Growing.all().values().forEach(g -> helper.assertTrue(BuiltInRegistries.ITEM.containsKey(g.crop()), "crop " + g.crop()));
        helper.succeed();
    }
}
