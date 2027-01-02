package net.longhaul.test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.longhaul.LongHaul;
import net.longhaul.data.Settings;
import net.longhaul.item.ModItems;
import net.longhaul.map.MapSystem;
import net.longhaul.pack.PackLoad;
import net.longhaul.raider.Encounter.Phase;
import net.longhaul.raider.RaiderCamps;
import net.longhaul.raider.RaiderCamps.Camp;
import net.longhaul.raider.RaiderSystem;
import net.longhaul.road.Haul;
import net.longhaul.road.Journey;
import net.longhaul.road.Parcel;
import net.longhaul.road.Route;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.equine.Donkey;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.entity.monster.illager.Vindicator;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Raiders and what they want. Each test has a camp to itself far from the others, and goes through it all in one tick. */
public class RaiderGameTest {
    private static final AtomicInteger NEXT = new AtomicInteger();

    /** A manned camp and somebody with a load in front of it. Time is whatever the test says it is. */
    private static final class Scene {
        final GameTestHelper helper;
        final ServerLevel level;
        final RaiderCamps camps;
        final Camp camp;
        final ServerPlayer player;
        long now;

        Scene(GameTestHelper helper, BlockPos at, int size) {
            this.helper = helper;
            level = helper.getLevel();
            camps = RaiderCamps.get(level.getServer());
            camp = RaiderSystem.place(level, at, size);
            helper.assertTrue(camp != null, "there is a camp");
            player = BoatGameTest.player(helper, GameType.SURVIVAL);
            player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(ModItems.REINFORCED_FRAME));
            player.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 8.5);
            for (int i = 0; i < 100; i++) {
                player.connection.tickClientLoadTimeout(); // Nobody is hurt before their game has loaded.
            }
            now = level.getGameTime() / 10 * 10 + 10;
        }

        List<AbstractIllager> crew() {
            return RaiderSystem.crew(level, camp);
        }

        AbstractIllager snatcher() {
            return crew().stream().filter(Vindicator.class::isInstance).findFirst().orElseThrow();
        }

        AbstractIllager guard() {
            return crew().stream().filter(Pillager.class::isInstance).findFirst().orElseThrow();
        }

        void hit(AbstractIllager raider, ServerPlayer by, float damage) {
            raider.hurtServer(level, level.damageSources().playerAttack(by), damage);
        }

        /** Stands on the stash and breaks it, as far as the raiders can tell. */
        void breakStash() {
            BlockPos stash = camp.stash();
            player.setPos(stash.getX() + 0.5, stash.getY() + 1, stash.getZ() + 0.5);
            PlayerBlockBreakEvents.AFTER.invoker().afterBlockBreak(level, player, stash, level.getBlockState(stash), level.getBlockEntity(stash));
        }

        Phase phase() {
            return RaiderSystem.encounter(camp).phase();
        }

        void run(int ticks) {
            for (int i = 0; i < ticks; i++) {
                RaiderSystem.run(level, camp, List.of(player), now++);
            }
        }

        void runUntil(Phase phase, int most) {
            for (int i = 0; i < most && phase() != phase; i++) {
                run(1);
            }
            helper.assertValueEqual(phase(), phase, "what they are up to");
        }

        void load(int layer, Item item, int count) {
            player.getInventory().setItem(PackLoad.FIRST_SLOT + layer, new ItemStack(item, count));
        }

        void parcel(int layer) {
            ItemStack stack = new ItemStack(ModItems.PARCEL);
            stack.set(ModItems.PARCEL_DATA, new Parcel(player.getUUID(), 7, 20, true, 100));
            player.getInventory().setItem(PackLoad.FIRST_SLOT + layer, stack);
        }

        int chest(Item item) {
            return level.getBlockEntity(camp.stash()) instanceof ChestBlockEntity chest ? chest.countItem(item) : -1;
        }

        List<ItemStack> dropped(Item item) {
            return level.getEntitiesOfClass(ItemEntity.class, new AABB(camp.pos()).inflate(20), e -> e.getItem().is(item)).stream().map(ItemEntity::getItem).toList();
        }
    }

    /** Whether the camp's land is there, and the chunks around it: whoever comes past stands in the next one, and so do their animals. */
    private static boolean isReady(ServerLevel level, BlockPos at) {
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                BlockPos pos = at.offset(16 * x, 0, 16 * z);
                if (!level.isPositionEntityTicking(pos) || !level.areEntitiesLoaded(ChunkPos.pack(pos))) {
                    return false;
                }
            }
        }
        return true;
    }

    private static void atCamp(GameTestHelper helper, int size, Consumer<Scene> test) {
        ServerLevel level = helper.getLevel();
        // Not where a run before this one had its camp.
        BlockPos.MutableBlockPos free = new BlockPos.MutableBlockPos(20008 + 320 * NEXT.getAndIncrement(), 150, 9000);
        while (!level.getBlockState(free.below()).isAir()) {
            free.move(0, 0, 320);
        }
        BlockPos at = free.immutable();
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                level.setChunkForced((at.getX() >> 4) + x, (at.getZ() >> 4) + z, true);
                level.getChunk((at.getX() >> 4) + x, (at.getZ() >> 4) + z);
            }
        }
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-15, -1, -15), at.offset(15, -1, 15))) {
            level.setBlockAndUpdate(pos, Blocks.GRASS_BLOCK.defaultBlockState());
        }
        RuntimeException[] failed = new RuntimeException[1];
        helper.succeedWhen(() -> {
            if (failed[0] != null) {
                throw failed[0];
            }
            if (!isReady(level, at)) {
                LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
                helper.fail("The land hasn't loaded");
            }
            Scene scene = new Scene(helper, at, size);
            try {
                test.accept(scene);
            } catch (RuntimeException e) {
                failed[0] = e;
                throw e;
            } finally {
                RaiderSystem.remove(level, scene.camp);
            }
        });
    }

    @GameTest(maxTicks = 6000)
    public void aCampHasACrewAndAStash(GameTestHelper helper) {
        atCamp(helper, 4, s -> {
            helper.assertValueEqual(s.crew().size(), 4, "raiders");
            helper.assertValueEqual((int) s.crew().stream().filter(Vindicator.class::isInstance).count(), 2, "with their hands free");
            helper.assertTrue(s.level.getBlockState(s.camp.pos()).is(Blocks.CAMPFIRE), "a fire");
            RaiderSystem.tend(s.level, s.camps, s.camp, s.now);
            helper.assertTrue(s.chest(Items.EMERALD) > 0, "something in the stash");
            s.run(100);
            helper.assertValueEqual(s.phase(), Phase.WATCHING, "they look at anybody this close");
            s.run(200);
            helper.assertValueEqual(s.phase(), Phase.WATCHING, "but want nothing from an empty back");
        });
    }

    @GameTest(maxTicks = 6000)
    public void theTollBuysTheWayPast(GameTestHelper helper) {
        atCamp(helper, 3, s -> {
            for (int i = 0; i < 5; i++) {
                s.load(i, Items.IRON_INGOT, 64);
            }
            s.runUntil(Phase.THREATENING, 200);
            int toll = RaiderSystem.encounter(s.camp).toll();
            helper.assertTrue(toll >= 4, "a toll of " + toll);
            RaiderSystem.talk(s.crew().getFirst(), s.player);
            helper.assertValueEqual(s.phase(), Phase.THREATENING, "still waiting, without the money");
            s.player.getInventory().setItem(0, new ItemStack(Items.EMERALD, toll + 1));
            RaiderSystem.talk(s.crew().getFirst(), s.player);
            helper.assertValueEqual(s.phase(), Phase.LETTING_BY, "paid");
            helper.assertValueEqual(s.player.getInventory().countItem(Items.EMERALD), 1, "emeralds left");
            s.run(400);
            helper.assertValueEqual(s.phase(), Phase.CALM, "and they don't look again");
            helper.assertValueEqual(PackLoad.of(s.player).height(), 5, "load");
            RaiderSystem.tend(s.level, s.camps, s.camp, s.now);
            helper.assertTrue(s.chest(Items.EMERALD) >= toll, "the toll is in the stash");

            long now = s.level.getGameTime();
            long pass = Settings.server().config().raiders().passTicks();
            helper.assertValueEqual(s.camp.passLeft(s.player.getUUID(), now), pass, "ticks they let them by");
            helper.assertValueEqual(s.camp.passLeft(s.player.getUUID(), now + pass), 0L, "ticks left at the end");
            // On a delivery that leads past them, so that they are on the map.
            Journey.START.withStory(haul(1, s.camp.to)).save(s.player);
            int minutes = MapSystem.view(s.player).places().stream().filter(p -> p.pos().equals(s.camp.pos())).findFirst().orElseThrow().minutes();
            helper.assertValueEqual(minutes, Settings.server().config().raiders().passMinutes(), "minutes on the map");
        });
    }

    private static Haul haul(int run, int to) {
        return new Haul(run, -1, to, "Somewhere", BlockPos.ZERO, List.of(), "order.longhaul.bread", 0, -1, Route.NONE);
    }

    @GameTest(maxTicks = 6000)
    public void ownersHearOfTheirParcelsInABeatenCamp(GameTestHelper helper) {
        atCamp(helper, 3, s -> {
            List<Component> told = new ArrayList<>();
            ServerPlayer owner = ComingBackGameTest.join(helper, "Owner", Vec3.atBottomCenterOf(s.camp.pos().south(60)), told);
            try {
                Journey.START.withOrder(haul(7, -1)).save(owner);
                ItemStack parcel = new ItemStack(ModItems.PARCEL);
                parcel.set(ModItems.PARCEL_DATA, new Parcel(owner.getUUID(), 7, 20, true, 100));
                helper.assertTrue(s.level.getBlockEntity(s.camp.stash()) instanceof ChestBlockEntity, "there is a stash");
                ((ChestBlockEntity) s.level.getBlockEntity(s.camp.stash())).setItem(26, parcel);
                RaiderSystem.tend(s.level, s.camps, s.camp, s.now);
                RaiderSystem.tell(owner, List.of(s.camp));
                helper.assertValueEqual(ComingBackGameTest.count(told, "message.longhaul.raiders_stash"), 0, "times told while raiders are there");

                s.crew().forEach(raider -> s.hit(raider, s.player, 1000));
                helper.assertTrue(s.camp.crew().isEmpty(), "beaten");
                RaiderSystem.tell(owner, List.of(s.camp));
                helper.assertValueEqual(ComingBackGameTest.count(told, "message.longhaul.raiders_stash"), 1, "times told once they are beaten");
                RaiderSystem.tell(owner, List.of(s.camp));
                helper.assertValueEqual(ComingBackGameTest.count(told, "message.longhaul.raiders_stash"), 1, "times told after that");
            } finally {
                ComingBackGameTest.leave(owner);
            }
        });
    }

    @GameTest(maxTicks = 6000)
    public void whatTheyTakeEndsUpInTheStash(GameTestHelper helper) {
        atCamp(helper, 3, s -> {
            for (int i = 0; i < 4; i++) {
                s.parcel(i);
            }
            s.player.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 3));
            s.runUntil(Phase.THREATENING, 200);
            s.runUntil(Phase.CHASING, 1000);
            helper.assertValueEqual(PackLoad.of(s.player).height(), 4, "nothing taken yet");
            AbstractIllager raider = s.snatcher();
            raider.setPos(s.player.position().add(0.8, 0, 0));
            s.run(1);
            helper.assertValueEqual(PackLoad.of(s.player).height(), 3, "one each");
            ItemStack loot = s.camp.carriedBy(raider.getUUID());
            helper.assertTrue(loot.is(ModItems.PARCEL) && Parcel.of(loot).condition() < 100, "a parcel, a bit the worse for it");
            helper.assertTrue(s.player.isAlive() && s.player.getHealth() >= 17, "they are after the load, not the carrier");
            s.run(20);
            helper.assertValueEqual(PackLoad.of(s.player).height(), 3, "its hands are full");
            raider.setPos(s.camp.stash().getX() + 0.5, s.camp.stash().getY(), s.camp.stash().getZ() + 1.5);
            s.run(1);
            helper.assertTrue(s.camp.carriedBy(raider.getUUID()).isEmpty(), "put away");
            helper.assertValueEqual(s.chest(ModItems.PARCEL), 1, "parcels in the stash");
            RaiderSystem.tend(s.level, s.camps, s.camp, s.now);
            helper.assertValueEqual(s.camp.parcels(s.player.getUUID(), 7), 1, "and the camp knows whose");
            helper.assertValueEqual(s.player.getInventory().countItem(Items.DIAMOND), 3, "hands are left alone");
        });
    }

    @GameTest(maxTicks = 6000)
    public void theyFallForRubbishOnce(GameTestHelper helper) {
        atCamp(helper, 3, s -> {
            s.load(0, Items.GOLD_INGOT, 8);
            s.load(1, Items.DIRT, 5);
            s.load(2, Items.COBBLESTONE, 5);
            s.runUntil(Phase.CHASING, 1200);
            AbstractIllager raider = s.snatcher();
            raider.setPos(s.player.position().add(0.8, 0, 0));
            s.run(1);
            helper.assertTrue(s.camp.carriedBy(raider.getUUID()).isEmpty(), "threw it away");
            helper.assertValueEqual(s.dropped(Items.COBBLESTONE).size(), 1, "cobblestone on the ground");
            s.player.setHealth(2); // With so little left they only shove, so the last hit doesn't shield from the next.
            s.run(60);
            helper.assertTrue(s.camp.carriedBy(raider.getUUID()).is(Items.GOLD_INGOT), "and then looked for the good stuff");
            helper.assertTrue(s.player.getInventory().getItem(PackLoad.FIRST_SLOT + 1).is(Items.DIRT), "under the dirt");
        });
    }

    @GameTest(maxTicks = 6000)
    public void aHitMakesThemDropIt(GameTestHelper helper) {
        atCamp(helper, 3, s -> {
            s.load(0, Items.GOLD_INGOT, 8);
            s.load(1, Items.DIAMOND_BLOCK, 2);
            s.runUntil(Phase.CHASING, 1200);
            AbstractIllager raider = s.snatcher();
            raider.setPos(s.player.position().add(0.8, 0, 0));
            s.run(1);
            helper.assertTrue(s.camp.carriedBy(raider.getUUID()).is(Items.DIAMOND_BLOCK), "took the top one");
            raider.hurtServer(s.level, s.level.damageSources().playerAttack(s.player), 2);
            helper.assertTrue(s.camp.carriedBy(raider.getUUID()).isEmpty(), "let go");
            helper.assertValueEqual(s.dropped(Items.DIAMOND_BLOCK).stream().mapToInt(ItemStack::getCount).sum(), 2, "all of it");
        });
    }

    @GameTest(maxTicks = 6000)
    public void aThiefWithACrossbowRunsToo(GameTestHelper helper) {
        atCamp(helper, 3, s -> {
            for (int i = 0; i < 4; i++) {
                s.load(i, Items.GOLD_INGOT, 8);
            }
            s.hit(s.snatcher(), s.player, 1); // Now there are two things to take, and then nobody else to take them.
            s.crew().stream().filter(Vindicator.class::isInstance).forEach(r -> s.hit(r, s.player, 1000));
            helper.assertValueEqual(s.crew().size(), 1, "raiders left");
            AbstractIllager raider = s.guard();
            raider.setPos(s.player.position().add(0.8, 0, 0));
            s.run(1);
            helper.assertTrue(s.camp.carriedBy(raider.getUUID()).is(Items.GOLD_INGOT), "took something");
            s.run(1);
            helper.assertTrue(raider.getTarget() == null, "and stops shooting, or it would never run");
        });
    }

    @GameTest(maxTicks = 6000)
    public void crossbowsFollowTheFight(GameTestHelper helper) {
        atCamp(helper, 3, s -> {
            ServerPlayer other = BoatGameTest.player(helper, GameType.SURVIVAL);
            other.setPos(s.player.position().add(3, 0, 0));
            List<ServerPlayer> both = List.of(s.player, other);
            AbstractIllager guard = s.guard();
            s.hit(guard, s.player, 1);
            RaiderSystem.run(s.level, s.camp, both, s.now++);
            helper.assertTrue(guard.getTarget() == s.player, "aims at whoever started it");
            s.hit(guard, other, 4); // Harder, or the first hit would shield from it.
            RaiderSystem.run(s.level, s.camp, both, s.now++);
            helper.assertTrue(guard.getTarget() == other, "and then at whoever hit last");
        });
    }

    @GameTest(maxTicks = 6000)
    public void killingOneAtABlowIsAFightToo(GameTestHelper helper) {
        atCamp(helper, 3, s -> {
            s.load(0, Items.GOLD_INGOT, 8);
            s.hit(s.snatcher(), s.player, 1000);
            helper.assertValueEqual(s.crew().size(), 2, "raiders left");
            helper.assertValueEqual(s.phase(), Phase.CHASING, "what they are up to");
        });
    }

    @GameTest(maxTicks = 6000)
    public void breakingTheStashIsNoticed(GameTestHelper helper) {
        atCamp(helper, 3, s -> {
            s.load(0, Items.GOLD_INGOT, 8);
            s.breakStash();
            helper.assertValueEqual(s.phase(), Phase.CHASING, "what they are up to");
        });
    }

    @GameTest(maxTicks = 6000)
    public void emptyingTheStashIsNotGettingAway(GameTestHelper helper) {
        atCamp(helper, 3, s -> {
            s.breakStash();
            s.run(1);
            helper.assertValueEqual(s.phase(), Phase.CALM, "with nothing to take");
            s.load(0, Items.IRON_INGOT, 64);
            s.runUntil(Phase.THREATENING, 200); // Sooner than they would look again at somebody who got away.
        });
    }

    @GameTest(maxTicks = 6000)
    public void nobodyPaysMoreThanTheyWereTold(GameTestHelper helper) {
        atCamp(helper, 3, s -> {
            s.load(0, Items.IRON_INGOT, 1);
            s.player.getInventory().setItem(0, new ItemStack(Items.EMERALD, 64));
            AbstractIllager raider = s.crew().getFirst();
            RaiderSystem.talk(raider, s.player);
            for (int i = 1; i < 20; i++) {
                s.load(i, Items.IRON_INGOT, 64);
            }
            RaiderSystem.talk(raider, s.player);
            helper.assertValueEqual(s.player.getInventory().countItem(Items.EMERALD), 64, "emeralds while the price goes up");
            RaiderSystem.talk(raider, s.player);
            helper.assertTrue(s.player.getInventory().countItem(Items.EMERALD) < 64, "paid the new price");
            helper.assertValueEqual(s.phase(), Phase.LETTING_BY, "what they are up to");
        });
    }

    @GameTest(maxTicks = 6000)
    public void leavingIsNotGettingPast(GameTestHelper helper) {
        comeBackElsewhere(helper, s -> {
            for (int i = 0; i < 20; i++) {
                RaiderSystem.run(s.level, s.camp, List.of(), s.now++); // Out of the game, or in the Nether.
            }
        });
    }

    @GameTest(maxTicks = 6000)
    public void leavingTheLandUnloadedIsNotEither(GameTestHelper helper) {
        // With nobody else near, the camp's land goes when they do.
        comeBackElsewhere(helper, s -> RaiderSystem.encounter(s.camp).lookAway(List.of(), s.now));
    }

    /** Somebody comes close to a camp, is gone for a while, and then turns up on the other side of it. */
    private static void comeBackElsewhere(GameTestHelper helper, Consumer<Scene> leave) {
        atCamp(helper, 3, s -> {
            for (int i = 0; i < 9; i++) {
                s.load(i, Items.WOOL.white(), 1);
            }
            BlockPos at = s.camp.pos();
            s.player.setPos(at.getX() + 50.5, at.getY(), at.getZ() + 0.5); // Close enough to count, too far to be seen.
            s.run(20);
            helper.assertValueEqual(s.phase(), Phase.CALM, "what they are up to");
            leave.accept(s);
            s.player.setPos(at.getX() - 80, at.getY(), at.getZ() + 0.5);
            s.run(20);
            var unnoticed = s.level.getServer().getAdvancements().get(LongHaul.id("road/unnoticed"));
            helper.assertFalse(s.player.getAdvancements().getOrStartProgress(unnoticed).isDone(), "an advancement for coming back somewhere else");
        });
    }

    @GameTest(maxTicks = 6000)
    public void nothingIsLostWithARaider(GameTestHelper helper) {
        atCamp(helper, 3, s -> {
            s.load(0, Items.DIAMOND_BLOCK, 2);
            s.runUntil(Phase.CHASING, 1200);
            AbstractIllager raider = s.snatcher();
            raider.setPos(s.player.position().add(0.8, 0, 0));
            s.run(1);
            raider.discard(); // As on Peaceful, or with a command.
            RaiderSystem.tend(s.level, s.camps, s.camp, s.now);
            RaiderSystem.tend(s.level, s.camps, s.camp, s.now + 1000);
            helper.assertValueEqual(s.chest(Items.DIAMOND_BLOCK), 2, "in the stash after all");
        });
    }

    @GameTest(maxTicks = 6000)
    public void aBeatenCampStaysEmptyForAWhile(GameTestHelper helper) {
        atCamp(helper, 3, s -> {
            for (AbstractIllager raider : s.crew()) {
                raider.hurtServer(s.level, s.level.damageSources().playerAttack(s.player), 1000);
            }
            helper.assertTrue(s.camp.crew().isEmpty() && !s.camp.isManned(s.level.getServer()), "nobody left");
            RaiderSystem.tend(s.level, s.camps, s.camp, s.level.getGameTime() + 6 * 24000);
            helper.assertTrue(s.camp.crew().isEmpty(), "nor after six days");
            RaiderSystem.tend(s.level, s.camps, s.camp, s.level.getGameTime() + 7 * 24000 + 1);
            helper.assertValueEqual(s.camp.crew().size(), 3, "raiders after seven");
        });
    }

    @GameTest(maxTicks = 6000)
    public void aDonkeyIsRobbedFromItsHeavierSide(GameTestHelper helper) {
        atCamp(helper, 3, s -> {
            Donkey donkey = EntityTypes.DONKEY.create(s.level, EntitySpawnReason.COMMAND);
            donkey.snapTo(s.player.position().add(2, 0, 0));
            donkey.setTamed(true);
            donkey.getSlot(499).set(new ItemStack(Items.CHEST));
            donkey.getSlot(500).set(new ItemStack(Items.WOOL.white()));
            donkey.getSlot(500 + 10).set(new ItemStack(Items.IRON_BLOCK, 64));
            s.level.addFreshEntity(donkey);
            donkey.setLeashedTo(s.player, true);
            s.runUntil(Phase.CHASING, 1200);
            AbstractIllager raider = s.snatcher();
            raider.setPos(donkey.position().add(1, 0, 0));
            s.run(1);
            helper.assertTrue(s.camp.carriedBy(raider.getUUID()).is(Items.IRON_BLOCK), "the iron, not " + s.camp.carriedBy(raider.getUUID()));
            donkey.discard();
        });
    }

    @GameTest
    public void bothEndsOfTheRoadAreGrateful(GameTestHelper helper) {
        RaiderCamps camps = RaiderCamps.get(helper.getLevel().getServer());
        Camp camp = camps.add(new BlockPos(60000, 70, 60000), 901, 902, 3, List.of(), 0);
        ServerPlayer player = BoatGameTest.player(helper, GameType.SURVIVAL);
        Journey.START.addStanding(901, 1).save(player);
        RaiderSystem.beaten(player, camp);
        helper.assertValueEqual(Journey.of(player).standingAt(901), 11, "all of it from the one who knows them");
        helper.assertFalse(Journey.of(player).isLinked(902), "a stranger stays one");
        Journey.START.addStanding(901, 1).addStanding(902, 1).save(player);
        RaiderSystem.beaten(player, camp);
        helper.assertValueEqual(Journey.of(player).standingAt(901), 6, "or half each");
        helper.assertValueEqual(Journey.of(player).standingAt(902), 6, "or half each");
        camps.remove(camp);
        helper.succeed();
    }
}
