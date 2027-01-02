package net.longhaul.test;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.longhaul.balance.Stumble;
import net.longhaul.data.Settings;
import net.longhaul.item.ModItems;
import net.longhaul.net.OutpostActionPayload;
import net.longhaul.pack.PackLoad;
import net.longhaul.pack.PackSystem;
import net.longhaul.road.Cargo;
import net.longhaul.road.Deliveries;
import net.longhaul.road.Haul;
import net.longhaul.road.Journey;
import net.longhaul.road.OutpostSystem;
import net.longhaul.road.OutpostView;
import net.longhaul.road.Outposts;
import net.longhaul.road.Outposts.Outpost;
import net.longhaul.road.Parcel;
import net.longhaul.road.Route;
import net.longhaul.road.Stop;
import net.longhaul.works.BridgeKitItem;
import net.longhaul.works.BuiltBlocks;
import net.longhaul.works.ModBlocks;
import net.longhaul.works.RoadPaverBlock;
import net.longhaul.works.RopeLadderBlock;
import net.longhaul.works.Thanks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public class RoadGameTest {
    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        player.setPos(helper.absoluteVec(new Vec3(4.5, 2, 4.5)));
        return player;
    }

    private static Outposts outposts(GameTestHelper helper) {
        return Outposts.get(helper.getLevel().getServer());
    }

    /** An outpost that isn't on the road, so tests don't get in each other's way. */
    private static Outpost village(GameTestHelper helper, int x, int z) {
        return outposts(helper).add("", "village.longhaul.0", helper.absolutePos(new BlockPos(x, 2, z)), Route.NONE);
    }

    private static InteractionResult use(ServerPlayer player, ItemStack stack, BlockPos on, Direction face) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        return stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(on), face, on, false)));
    }

    /** The stations of the whole road. The test world is kept between runs, and so are they. */
    private static List<Outpost> stations(GameTestHelper helper, BlockPos here) {
        List<Stop> road = Settings.server().road();
        Outposts outposts = outposts(helper);
        for (Stop stop : road.subList(Math.min(outposts.stations().size(), road.size()), road.size())) {
            outposts.add(stop.id(), stop.key("name"), here, Route.NONE);
        }
        return outposts.stations();
    }

    /** Plays the whole story, wearing only what the road hands out. */
    @GameTest
    public void theRoadCanBeFinishedWithWhatItGivesYou(GameTestHelper helper) {
        List<Stop> road = Settings.server().road();
        helper.assertValueEqual(road.size(), 13, "stops");
        ServerPlayer player = player(helper);
        List<Outpost> stations = stations(helper, player.blockPosition());
        List<ItemStack> frames = new ArrayList<>();

        for (int i = 1; i < road.size(); i++) {
            Stop stop = road.get(i);
            helper.assertTrue(Deliveries.accept(player, stations.get(i - 1)), "accept " + stop.id());
            helper.assertFalse(Deliveries.accept(player, stations.get(i - 1)), "only once");
            PackLoad load = PackLoad.of(player);
            helper.assertValueEqual(load.height(), Cargo.parcels(stop.cargo()), stop.id() + " height");
            helper.assertValueEqual(load.weight(), Cargo.weight(stop.cargo()), stop.id() + " weight");
            helper.assertTrue(load.ratio() <= 1, stop.id() + " overloads the frame: " + load.ratio());

            player.setPos(Vec3.atBottomCenterOf(stations.get(i).pos()));
            Deliveries.talk(player, stations.get(i));
            helper.assertValueEqual(Journey.of(player).done().size(), i, "deliveries after " + stop.id());
            helper.assertTrue(Parcel.find(player, i).isEmpty(), "parcels handed in");

            // Put on the best frame so far and leave everything else behind.
            for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
                ItemStack stack = player.getInventory().getItem(slot);
                if (Settings.server().isFrame(stack)) {
                    frames.add(stack.copy());
                }
            }
            player.getInventory().clearContent();
            frames.stream().max(java.util.Comparator.comparing(f -> Settings.server().frame(f).height()))
                    .ifPresent(best -> player.setItemSlot(EquipmentSlot.CHEST, best.copy()));
        }
        Journey journey = Journey.of(player);
        helper.assertValueEqual(journey.rank(Settings.server().config()), 4, "rank at the end");
        helper.assertFalse(Deliveries.accept(player, stations.get(road.size() - 1)), "nothing after the end");
        helper.succeed();
    }

    @GameTest
    public void keepersAndCargoExistInTheGame(GameTestHelper helper) {
        for (Stop stop : Settings.server().road()) {
            helper.assertTrue(BuiltInRegistries.ENTITY_TYPE.containsKey(stop.keeper().entity()), "entity " + stop.keeper().entity());
            stop.decor().forEach(id -> helper.assertTrue(BuiltInRegistries.BLOCK.containsKey(id), "block " + id));
            List<net.minecraft.resources.Identifier> items = new ArrayList<>();
            stop.cargo().forEach(c -> items.add(c.item()));
            List.of(stop.gifts(), stop.rewards(), stop.bonus()).forEach(l -> l.forEach(r -> items.add(r.item())));
            items.forEach(id -> helper.assertTrue(BuiltInRegistries.ITEM.containsKey(id), "item " + id));
        }
        Settings.server().orders().forEach(o -> helper.assertTrue(BuiltInRegistries.ITEM.containsKey(o.cargo().item()), "item " + o.cargo().item()));
        helper.succeed();
    }

    @GameTest
    public void ordersOfOneDayDiffer(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        Outpost here = village(helper, 1, 1);
        village(helper, 6, 6);
        var reasons = Deliveries.offers(player, here).stream().map(offer -> offer.reason()).toList();
        helper.assertValueEqual(reasons.size(), 3, "orders a day");
        helper.assertValueEqual(java.util.Set.copyOf(reasons).size(), 3, "different ones among " + reasons);
        helper.succeed();
    }

    private static Haul order(ServerPlayer player, Outpost from, Outpost to, long deadline) {
        Cargo cargo = new Cargo("cargo.longhaul.o_bread", Items.HAY_BLOCK.builtInRegistryHolder().key().identifier(), 20, 2, true);
        Haul haul = new Haul(Journey.of(player).runs() + 1, from.id, to.id, to.name, to.pos(), List.of(cargo), "order.longhaul.bread", 10, deadline, Route.NONE);
        Journey.of(player).withOrder(haul).save(player);
        Parcel.create(player, haul, 100).forEach(p -> Parcel.load(player, p));
        return haul;
    }

    @GameTest
    public void ordersPayAndRaiseStanding(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        Outpost from = village(helper, 1, 1);
        Outpost to = village(helper, 6, 6);
        order(player, from, to, -1);
        Deliveries.talk(player, to);
        helper.assertValueEqual(player.getInventory().countItem(Items.EMERALD), 10, "full pay");
        helper.assertValueEqual(Journey.of(player).standingAt(to.id), 12, "standing with the receiver");
        helper.assertValueEqual(Journey.of(player).standingAt(from.id), 6, "standing with the sender");

        // Late, and dropped on the way.
        player.getInventory().clearContent();
        Haul late = order(player, from, to, 0);
        for (int slot : Parcel.find(player, late.run())) {
            Parcel.wear(player.getInventory().getItem(slot), 50);
        }
        Deliveries.talk(player, to);
        helper.assertValueEqual(player.getInventory().countItem(Items.EMERALD), 3, "a quarter of the pay, rounded");
        helper.assertValueEqual(Journey.of(player).orders(), 2, "orders");
        helper.succeed();
    }

    @GameTest
    public void lostCargoHoldsUpTheDelivery(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        Outpost from = village(helper, 1, 1);
        Outpost to = village(helper, 6, 6);
        Haul haul = order(player, from, to, -1);
        player.getInventory().setItem(Parcel.find(player, haul.run()).getFirst(), ItemStack.EMPTY);
        Deliveries.talk(player, to);
        helper.assertTrue(Journey.of(player).order().isPresent(), "still on its way");

        Deliveries.dropOrder(player);
        helper.assertTrue(Parcel.find(player, haul.run()).isEmpty(), "leftover cargo is cleared");
        helper.succeed();
    }

    @GameTest
    public void anIncompleteOrderDoesNotHoldUpTheStory(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        List<Outpost> stations = stations(helper, player.blockPosition());
        helper.assertTrue(Deliveries.accept(player, stations.get(0)), "took on the first delivery");
        Haul order = order(player, village(helper, 1, 1), stations.get(1), -1);
        player.getInventory().setItem(Parcel.find(player, order.run()).getFirst(), ItemStack.EMPTY);

        player.setPos(Vec3.atBottomCenterOf(stations.get(1).pos()));
        Deliveries.talk(player, stations.get(1));
        helper.assertValueEqual(Journey.of(player).done().size(), 1, "story deliveries");
        helper.assertTrue(Journey.of(player).order().isPresent(), "the order is still on its way");
        helper.succeed();
    }

    @GameTest
    public void ordersAreTakenAsTheyWereShown(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(ModItems.REINFORCED_FRAME));
        Outpost here = village(helper, 1, 1);
        village(helper, 6, 6);
        OutpostView.Offer shown = Deliveries.offers(player, here).get(1);
        OutpostView.Offer yesterday = new OutpostView.Offer(shown.cargo(), shown.reason(), shown.to(), shown.toName(), shown.distance(),
                shown.pay() + 1, shown.minutes(), shown.raiders());

        Deliveries.act(player, new OutpostActionPayload(here.id, OutpostActionPayload.Action.TAKE_ORDER, yesterday.key()));
        helper.assertTrue(Journey.of(player).order().isEmpty(), "nothing is taken in place of an order that is gone");
        helper.assertTrue(PackLoad.of(player).isEmpty(), "and nothing loaded");

        Deliveries.act(player, new OutpostActionPayload(here.id, OutpostActionPayload.Action.TAKE_ORDER, shown.key()));
        Haul order = Journey.of(player).order().orElseThrow();
        helper.assertValueEqual(order.reason(), shown.reason(), "the order that was shown");
        helper.assertValueEqual(order.pay(), shown.pay(), "its pay");
        helper.succeed();
    }

    private static void ring(ServerLevel level, ServerPlayer player, BlockPos bell) {
        UseBlockCallback.EVENT.invoker().interact(player, level, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(bell), Direction.UP, bell, false));
    }

    @GameTest
    public void aVillageGoesWithItsBell(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Outposts outposts = outposts(helper);
        // Far from everybody else's outposts, also those of earlier runs.
        BlockPos old = new BlockPos(5000 + 80 * outposts.all().size(), 150, 9000);
        BlockPos other = old.east(12);
        BlockPos next = other.east(20);
        for (BlockPos bell : List.of(old, other, next)) {
            level.setBlockAndUpdate(bell.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(bell, Blocks.BELL.defaultBlockState());
        }
        Outpost village = outposts.add("", "village.longhaul.0", old, Route.NONE);
        ServerPlayer player = player(helper);
        player.setPos(Vec3.atBottomCenterOf(other.south()));

        ring(level, player, other);
        helper.assertValueEqual(village.pos(), old, "place of a village that has its bell");
        level.setBlockAndUpdate(old, Blocks.AIR.defaultBlockState());
        ring(level, player, other);
        helper.assertValueEqual(village.pos(), other, "place of a village with a new bell");

        // Now it is close to its neighbour, whose bell is not for the taking.
        Outpost neighbour = outposts.add("", "village.longhaul.0", next, Route.NONE);
        level.setBlockAndUpdate(other, Blocks.AIR.defaultBlockState());
        ring(level, player, next);
        helper.assertValueEqual(village.pos(), other, "place of a village without a bell, next to one that has its own");
        helper.assertValueEqual(neighbour.pos(), next, "place of the neighbour");
        helper.succeed();
    }

    @GameTest
    public void cargoRidesOnTheBackAndWears(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        Haul haul = order(player, village(helper, 1, 1), village(helper, 6, 6), -1);
        ItemStack parcel = player.getInventory().removeItemNoUpdate(PackLoad.FIRST_SLOT);
        player.getInventory().setItem(0, parcel);
        Parcel.tidy(player);
        helper.assertTrue(player.getInventory().getItem(0).isEmpty(), "not in the hands");
        helper.assertValueEqual(Parcel.find(player, haul.run()).size(), 2, "both still there");
        helper.assertFalse(parcel.getItem().canFitInsideContainerItems(), "no hiding it in a shulker box");

        Stumble.spill(player, 1);
        var dropped = helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                player.getBoundingBox().inflate(3), e -> Parcel.of(e.getItem()) != null && Parcel.of(e.getItem()).owner().equals(player.getUUID()));
        helper.assertFalse(dropped.isEmpty(), "it fell off");
        helper.assertValueEqual(Parcel.of(dropped.getFirst().getItem()).condition(), 76, "fragile cargo wears double");
        helper.succeed();
    }

    @GameTest
    public void lockersTravelBetweenLinkedOutposts(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        Outposts outposts = outposts(helper);
        Outpost from = village(helper, 1, 1);
        Outpost to = village(helper, 6, 6);
        var items = outposts.locker(from.id, player.getUUID());
        items.set(4, new ItemStack(Items.STONE, 64));
        outposts.setLocker(from.id, player.getUUID(), items);
        helper.assertFalse(Deliveries.sendLocker(player, from, to.id), "not linked yet");

        Journey.of(player).addStanding(from.id, 1).addStanding(to.id, 1).save(player);
        helper.assertTrue(Deliveries.sendLocker(player, from, to.id), "sent");
        helper.assertTrue(outposts.locker(from.id, player.getUUID()).stream().allMatch(ItemStack::isEmpty), "gone from here");
        helper.assertTrue(outposts.locker(to.id, player.getUUID()).stream().allMatch(ItemStack::isEmpty), "not there yet");
        helper.assertFalse(Deliveries.sendLocker(player, from, to.id), "nothing left to send");
        helper.assertValueEqual(Deliveries.coming(player), List.of(new OutpostView.Coming(to.name, 1, 1)), "what is on its way");
        helper.succeed();
    }

    @GameTest
    public void shipmentsArrive(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        Outposts outposts = outposts(helper);
        Outpost from = village(helper, 1, 1);
        Outpost to = village(helper, 6, 6);
        var items = outposts.locker(from.id, player.getUUID());
        items.set(4, new ItemStack(Items.STONE, 64));
        outposts.setLocker(from.id, player.getUUID(), items);
        helper.assertTrue(outposts.ship(player.getUUID(), from.id, to.id, helper.getLevel().getGameTime() + 5), "sent");
        OutpostSystem.deliverShipments(player, outposts);
        helper.assertTrue(outposts.locker(to.id, player.getUUID()).stream().allMatch(ItemStack::isEmpty), "still on its way");
        helper.runAfterDelay(6, () -> {
            OutpostSystem.deliverShipments(player, outposts);
            helper.assertValueEqual(outposts.locker(to.id, player.getUUID()).stream().mapToInt(ItemStack::getCount).sum(), 64, "stone arrived");
            helper.assertTrue(Deliveries.coming(player).isEmpty(), "nothing on its way any more");
            helper.succeed();
        });
    }

    @GameTest
    public void aFullLockerKeepsAShipmentWaiting(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        Outposts outposts = outposts(helper);
        Outpost from = village(helper, 1, 1);
        Outpost to = village(helper, 6, 6);
        outposts.setLocker(from.id, player.getUUID(), List.of(new ItemStack(Items.STONE, 64)));
        var full = outposts.locker(to.id, player.getUUID());
        full.replaceAll(stack -> new ItemStack(Items.DIRT));
        outposts.setLocker(to.id, player.getUUID(), full);
        helper.assertTrue(outposts.ship(player.getUUID(), from.id, to.id, helper.getLevel().getGameTime()), "sent");

        OutpostSystem.deliverShipments(player, outposts);
        helper.assertValueEqual(Deliveries.coming(player), List.of(new OutpostView.Coming(to.name, 1, 0)), "what waits for room");
        full.set(3, ItemStack.EMPTY);
        outposts.setLocker(to.id, player.getUUID(), full);
        OutpostSystem.deliverShipments(player, outposts);
        helper.assertTrue(Deliveries.coming(player).isEmpty(), "nothing waits any more");
        helper.assertTrue(outposts.locker(to.id, player.getUUID()).get(3).is(Items.STONE), "and it is in the locker");
        helper.succeed();
    }

    @GameTest
    public void standingDecidesHowMuchYouMayBuild(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        Outpost land = village(helper, 4, 4);
        BuiltBlocks built = BuiltBlocks.get(helper.getLevel().getServer());
        // Fill the allowance somewhere else on the same land.
        for (int i = 0; i < 31; i++) {
            built.add(player, land.pos().offset(0, 0, 0).above(20 + i), false);
            helper.getLevel().setBlockAndUpdate(land.pos().above(20 + i), Blocks.DIRT.defaultBlockState());
        }
        helper.setBlock(2, 1, 2, Blocks.STONE);
        helper.setBlock(3, 1, 2, Blocks.STONE);
        BlockPos a = helper.absolutePos(new BlockPos(2, 1, 2));
        BlockPos b = helper.absolutePos(new BlockPos(3, 1, 2));

        ItemStack dirt = new ItemStack(Items.DIRT, 10);
        helper.assertTrue(use(player, dirt, a, Direction.UP).consumesAction(), "the 32nd block");
        helper.assertFalse(use(player, dirt, b, Direction.UP).consumesAction(), "the 33rd is refused");
        helper.assertValueEqual(dirt.getCount(), 9, "and not used up");
        helper.assertTrue(use(player, new ItemStack(ModItems.ROAD), b, Direction.UP).consumesAction(), "roads are always welcome");
        helper.getLevel().removeBlock(b.above(), false);

        Journey.of(player).addStanding(land.id, 10).save(player);
        helper.assertValueEqual(Deliveries.land(player, land).limit(), 128, "allowance at 10");
        helper.assertTrue(use(player, dirt, b, Direction.UP).consumesAction(), "room again");
        Journey.of(player).addStanding(land.id, 90).save(player);
        helper.assertValueEqual(Deliveries.land(player, land).limit(), -1, "no limit at the top");

        // Blocks that are gone don't count for ever.
        Journey.of(player).addStanding(land.id, -100).save(player);
        for (int i = 0; i < 31; i++) {
            helper.getLevel().removeBlock(land.pos().above(20 + i), false);
        }
        helper.getLevel().removeBlock(b.above(), false);
        helper.assertTrue(use(player, dirt, b, Direction.UP).consumesAction(), "destroyed blocks give their room back");
        helper.assertValueEqual(built.countIn(player, land), 2, "blocks standing");
        helper.succeed();
    }

    @GameTest
    public void buildersAreThankedOnceADay(GameTestHelper helper) {
        ServerPlayer builder = player(helper);
        ServerPlayer walker = player(helper);
        BlockPos on = helper.absolutePos(new BlockPos(4, 1, 4));
        helper.getLevel().setBlockAndUpdate(on, ModBlocks.ROAD.defaultBlockState());
        BuiltBlocks.get(helper.getLevel().getServer()).add(builder, on, true);
        walker.setOnGround(true);
        helper.assertFalse(Thanks.thank(builder), "not yourself");
        helper.assertTrue(Thanks.thank(walker), "thanked");
        helper.assertFalse(Thanks.thank(walker), "once a day");
        int xp = builder.totalExperience;
        Thanks.hear(builder);
        helper.assertTrue(builder.totalExperience > xp, "the builder gets something out of it");
        helper.succeed();
    }

    @GameTest
    public void paverLaysRoadAndMovesOn(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                // Two steps up on the way, and planks somebody put there.
                helper.setBlock(x, 1, z, x == 5 && z == 4 ? Blocks.OAK_PLANKS : Blocks.GRASS_BLOCK);
                if (z >= 5) {
                    helper.setBlock(x, 2, z, Blocks.GRASS_BLOCK);
                }
            }
        }
        BlockPos paver = new BlockPos(4, 2, 1);
        Direction ahead = helper.getTestRotation().rotate(Direction.SOUTH);
        helper.setBlock(paver, ModBlocks.ROAD_PAVER.defaultBlockState().setValue(RoadPaverBlock.FACING, Direction.SOUTH));
        BlockPos at = helper.absolutePos(paver);
        helper.assertValueEqual(helper.getLevel().getBlockState(at).getValue(RoadPaverBlock.FACING), ahead, "facing");
        int rows = RoadPaverBlock.pave(helper.getLevel(), at, player);
        helper.assertTrue(rows >= 6, "rows laid: " + rows);
        helper.assertBlockPresent(ModBlocks.ROAD, new BlockPos(4, 1, 3));
        helper.assertBlockPresent(ModBlocks.ROAD, new BlockPos(3, 1, 3));
        helper.assertBlockPresent(ModBlocks.ROAD, new BlockPos(4, 2, 6));
        helper.assertBlockPresent(Blocks.OAK_PLANKS, new BlockPos(5, 1, 4));
        helper.assertBlockPresent(Blocks.AIR, paver);
        helper.succeed();
    }

    @GameTest
    public void roadsAreFasterToWalk(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        helper.setBlock(4, 1, 4, Blocks.STONE);
        player.setOnGround(true);
        PackSystem.tick(player);
        double before = player.getAttributeValue(Attributes.MOVEMENT_SPEED);
        helper.setBlock(4, 1, 4, ModBlocks.ROAD);
        PackSystem.tick(player);
        helper.assertTrue(player.getAttributeValue(Attributes.MOVEMENT_SPEED) > before * 1.1, "faster on a road");
        helper.succeed();
    }

    @GameTest
    public void ropeLadderUnrollsAndCarriesAnyLoad(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        for (int y = 1; y <= 6; y++) {
            helper.setBlock(4, y, 4, Blocks.STONE);
        }
        BlockPos edge = helper.absolutePos(new BlockPos(4, 6, 4));
        helper.assertTrue(use(player, new ItemStack(ModItems.ROPE_LADDER), edge, Direction.UP).consumesAction(), "goes over the side");
        Direction out = player.getDirection();
        BlockPos top = edge.relative(out);
        helper.assertTrue(helper.getLevel().getBlockState(top).is(ModBlocks.ROPE_LADDER), "top rung");
        helper.assertValueEqual(helper.getLevel().getBlockState(top).getValue(LadderBlock.FACING), out, "faces out");
        helper.assertTrue(helper.getLevel().getBlockState(top.below(4)).is(ModBlocks.ROPE_LADDER), "unrolled");
        helper.assertFalse(helper.getLevel().getBlockState(top.below(4)).getValue(RopeLadderBlock.TOP), "hangs from the top");

        for (int i = 0; i < 9; i++) {
            player.getInventory().setItem(PackLoad.FIRST_SLOT + i, new ItemStack(Items.ANVIL, 64));
        }
        player.setPos(Vec3.atBottomCenterOf(top.below(2)));
        helper.assertTrue(player.onClimbable(), "climbs a rope ladder overloaded");

        BuiltBlocks built = BuiltBlocks.get(helper.getLevel().getServer());
        helper.assertTrue(built.at(top.below(4)) != null, "its builder is known");
        helper.getLevel().destroyBlock(top, false);
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(helper.getLevel().getBlockState(top.below(4)).isAir(), "the rest falls with it");
            helper.assertTrue(built.at(top.below(4)) == null, "and nobody is thanked for it any more");
            helper.succeed();
        });
    }

    @GameTest
    public void bridgeSpansAGap(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        BlockPos bank = helper.absolutePos(new BlockPos(4, 3, 4));
        Direction ahead = player.getDirection();
        helper.getLevel().setBlockAndUpdate(bank, Blocks.STONE.defaultBlockState());
        for (int i = 1; i <= 4; i++) {
            helper.getLevel().setBlockAndUpdate(bank.relative(ahead, i), (i == 4 ? Blocks.STONE : Blocks.AIR).defaultBlockState());
        }
        helper.assertValueEqual(BridgeKitItem.gap(helper.getLevel(), bank, ahead), 3, "gap");
        ItemStack kits = new ItemStack(ModItems.BRIDGE_KIT, 2);
        helper.assertTrue(use(player, kits, bank, Direction.UP).consumesAction(), "built");
        helper.assertValueEqual(kits.getCount(), 1, "one kit used");
        for (int i = 1; i <= 3; i++) {
            helper.assertTrue(helper.getLevel().getBlockState(bank.relative(ahead, i)).is(ModBlocks.BRIDGE_DECK), "deck " + i);
        }
        helper.succeed();
    }

    @GameTest
    public void worksAreForgottenHoweverTheyGo(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer builder = player(helper);
        BuiltBlocks built = BuiltBlocks.get(level.getServer());
        BlockPos at = helper.absolutePos(new BlockPos(4, 4, 4));
        for (Block work : List.of(ModBlocks.ROAD, ModBlocks.ROAD_PAVER, ModBlocks.BRIDGE_DECK, ModBlocks.ZIPLINE_ANCHOR, ModBlocks.CAIRN)) {
            level.setBlockAndUpdate(at, work.defaultBlockState());
            built.add(builder, at, true);
            level.removeBlock(at, false);
            helper.assertTrue(built.at(at) == null, "nobody built a " + work + " that is gone");
        }

        level.setBlockAndUpdate(at, ModBlocks.BRIDGE_DECK.defaultBlockState());
        built.add(builder, at, true);
        Vec3 beside = Vec3.atCenterOf(at.above());
        level.explode(null, beside.x, beside.y, beside.z, 2, Level.ExplosionInteraction.TNT);
        helper.assertFalse(level.getBlockState(at).is(ModBlocks.BRIDGE_DECK), "the deck is blown up");
        helper.assertTrue(built.at(at) == null, "and off the record");
        helper.succeed();
    }

    @GameTest
    public void placedBlocksThatAreGoneAreForgotten(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer builder = player(helper);
        BuiltBlocks built = BuiltBlocks.get(level.getServer());
        BlockPos at = helper.absolutePos(new BlockPos(4, 4, 4));
        level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
        built.add(builder, at, false);
        built.prune(builder);
        helper.assertTrue(built.at(at) != null, "a block that stands is remembered");
        for (Block instead : List.of(Blocks.WATER, Blocks.AIR)) {
            built.add(builder, at, false);
            level.setBlockAndUpdate(at, instead.defaultBlockState());
            built.prune(builder);
            helper.assertTrue(built.at(at) == null, "forgotten with " + instead + " in its place");
        }
        helper.succeed();
    }

    @GameTest
    public void lockersCloseOutOfReach(GameTestHelper helper) {
        ServerPlayer player = BoatGameTest.player(helper, GameType.SURVIVAL);
        player.setPos(helper.absoluteVec(new Vec3(4.5, 2, 4.5)));
        Outpost here = village(helper, 4, 4);
        Journey.of(player).addStanding(here.id, 1).save(player);
        Deliveries.act(player, new OutpostActionPayload(here.id, OutpostActionPayload.Action.OPEN_LOCKER, 0));
        helper.assertTrue(player.containerMenu instanceof ChestMenu, "the locker is open");
        helper.assertTrue(player.containerMenu.stillValid(player), "and stays open");
        player.setPos(player.position().add(20, 0, 0));
        helper.assertFalse(player.containerMenu.stillValid(player), "until its owner goes away");
        helper.succeed();
    }

    @GameTest
    public void toolsHaveRecipes(GameTestHelper helper) {
        for (String name : List.of("road_paver", "rope_ladder", "bridge_kit", "zipline_anchor")) {
            var key = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE, net.longhaul.LongHaul.id(name));
            helper.assertTrue(helper.getLevel().getServer().getRecipeManager().byKey(key).isPresent(), name + " recipe");
        }
        for (String name : List.of("root", "chapter_1", "chapter_4", "pristine", "orders_10", "thanked")) {
            helper.assertTrue(helper.getLevel().getServer().getAdvancements().get(net.longhaul.LongHaul.id("road/" + name)) != null, name + " advancement");
        }
        helper.succeed();
    }
}
