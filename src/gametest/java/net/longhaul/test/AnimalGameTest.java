package net.longhaul.test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.longhaul.animal.AnimalLoad;
import net.longhaul.animal.AnimalSystem;
import net.longhaul.animal.Companions;
import net.longhaul.balance.BalanceSystem;
import net.longhaul.boat.BoatSystem;
import net.longhaul.data.AnimalStats;
import net.longhaul.data.Settings;
import net.longhaul.item.ModItems;
import net.longhaul.pack.PackLoad;
import net.longhaul.road.Cargo;
import net.longhaul.road.Deliveries;
import net.longhaul.road.Haul;
import net.longhaul.road.Journey;
import net.longhaul.road.LoadCheck;
import net.longhaul.road.Outposts;
import net.longhaul.road.Outposts.Outpost;
import net.longhaul.road.Parcel;
import net.longhaul.road.Route;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntitySpawnRequest;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.AbstractChestedHorse;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

public class AnimalGameTest {
    private static final int CHEST = 499;
    private static final int FIRST = 500;
    /** Of a donkey: five to a side. */
    private static final int ROW = 5;

    private static ServerPlayer player(GameTestHelper helper) {
        return player(helper, new ArrayList<>());
    }

    private static ServerPlayer player(GameTestHelper helper, List<Component> told) {
        for (BlockPos pos : BlockPos.betweenClosed(0, 1, 0, 7, 1, 7)) {
            helper.setBlock(pos, Blocks.STONE);
        }
        ServerPlayer player = BoatGameTest.player(helper, GameType.SURVIVAL, told);
        player.setPos(helper.absoluteVec(new Vec3(4, 2, 4)));
        return player;
    }

    private static <T extends AbstractHorse> T animal(GameTestHelper helper, EntityType<T> type, ServerPlayer owner) {
        T animal = helper.spawn(type, new Vec3(4, 2, 4));
        // Gives a llama its strength, and with it its slots.
        animal.finalizeSpawn(helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(animal.blockPosition()), EntitySpawnReason.COMMAND, null);
        animal.setBaby(false);
        animal.setNoAi(true);
        animal.setTamed(true);
        animal.setOwner(owner);
        if (animal instanceof AbstractChestedHorse) {
            animal.getSlot(CHEST).set(new ItemStack(Items.CHEST));
        }
        return animal;
    }

    private static void put(AbstractHorse animal, int slot, ItemStack stack) {
        animal.getSlot(FIRST + slot).set(stack);
    }

    /** Enough ticks for everything that isn't done every tick. */
    private static void settle(AbstractHorse animal) {
        for (int i = 0; i < 5; i++) {
            animal.tickCount++;
            AnimalSystem.tick(animal);
        }
    }

    /** Leads it to and fro. Returns after how many ticks it lost something, or -1. */
    private static int lead(GameTestHelper helper, AbstractHorse animal, int ticks) {
        int free = animal.getAttached(AnimalSystem.LOAD).free();
        for (int i = 0; i < ticks; i++) {
            animal.setPos(helper.absoluteVec(new Vec3(4, 2, 4 + 2 * Math.sin(i / 10.0))));
            animal.setOnGround(true);
            animal.tickCount++;
            AnimalSystem.tick(animal);
            if (animal.getAttached(AnimalSystem.LOAD).free() > free) {
                return i;
            }
        }
        return -1;
    }

    private static InteractionResult use(ServerPlayer player, AbstractHorse animal, ItemStack stack) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        return UseEntityCallback.EVENT.invoker().interact(player, player.level(), InteractionHand.MAIN_HAND, animal, new EntityHitResult(animal));
    }

    @GameTest
    public void weightSlowsAnAnimal(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        AbstractHorse donkey = animal(helper, EntityTypes.DONKEY, player);
        settle(donkey);
        double empty = donkey.getAttributeValue(Attributes.MOVEMENT_SPEED);
        for (int slot = 0; slot < 15; slot++) {
            put(donkey, slot, new ItemStack(Items.STONE, 64));
        }
        settle(donkey);
        AnimalLoad load = donkey.getAttached(AnimalSystem.LOAD);
        helper.assertValueEqual(load.weight(), 960, "weight");
        helper.assertValueEqual(load.rating(), 480, "rating");
        helper.assertValueEqual(load.sides(), List.of(320, 320, 320), "sides");
        helper.assertValueEqual(load.free(), 0, "free slots");
        double full = donkey.getAttributeValue(Attributes.MOVEMENT_SPEED);
        helper.assertTrue(Math.abs(full / empty - 0.5) < 0.01, "speed " + full / empty);
        for (int slot = 0; slot < 15; slot++) {
            put(donkey, slot, ItemStack.EMPTY);
        }
        settle(donkey);
        helper.assertTrue(donkey.getAttributeValue(Attributes.MOVEMENT_SPEED) == empty, "as fast as before");
        helper.succeed();
    }

    @GameTest
    public void ridersWithAPackWeighAndOthersDoNot(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        AbstractHorse horse = animal(helper, EntityTypes.HORSE, player);
        settle(horse);
        double speed = horse.getAttributeValue(Attributes.MOVEMENT_SPEED);
        player.startRiding(horse, true, false);
        settle(horse);
        helper.assertTrue(!horse.hasAttached(AnimalSystem.LOAD) && horse.getAttributeValue(Attributes.MOVEMENT_SPEED) == speed, "a plain rider is vanilla");
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(ModItems.WOODEN_FRAME));
        for (int i = 0; i < 4; i++) {
            player.getInventory().setItem(PackLoad.FIRST_SLOT + i, new ItemStack(Items.STONE, 64));
        }
        settle(horse);
        helper.assertValueEqual(horse.getAttached(AnimalSystem.LOAD).weight(), 256 + 80, "pack and rider");
        helper.assertTrue(horse.getAttributeValue(Attributes.MOVEMENT_SPEED) < speed, "slower");
        player.stopRiding();
        helper.succeed();
    }

    @GameTest
    public void aLopsidedLoadSlidesOffAndAnEvenOneStays(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        AbstractHorse donkey = animal(helper, EntityTypes.DONKEY, player);
        for (int slot = 0; slot < 4; slot++) {
            put(donkey, slot, new ItemStack(Items.IRON_BLOCK, 48));
        }
        settle(donkey);
        helper.assertValueEqual(lead(helper, donkey, 600), -1, "nothing happens while nobody leads it");
        donkey.setLeashedTo(player, true);
        helper.assertTrue(lead(helper, donkey, 1200) >= 0, "it slides off");
        helper.assertTrue(!helper.getEntities(EntityTypes.ITEM).isEmpty(), "and lies there");
        helper.getEntities(EntityTypes.ITEM).forEach(ItemEntity::discard);

        for (int slot = 0; slot < 15; slot++) {
            put(donkey, slot, slot % ROW < 3 ? new ItemStack(Items.STONE, 48) : ItemStack.EMPTY);
        }
        settle(donkey);
        helper.assertValueEqual(lead(helper, donkey, 1200), -1, "evenly packed");
        helper.succeed();
    }

    @GameTest
    public void tackGoesOnAndComesOff(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        AbstractHorse donkey = animal(helper, EntityTypes.DONKEY, player);
        helper.assertValueEqual(use(player, donkey, new ItemStack(ModItems.PACK_SADDLE)), InteractionResult.SUCCESS, "saddle");
        helper.assertTrue(player.getMainHandItem().isEmpty(), "out of the hand");
        helper.assertValueEqual(donkey.getAttached(AnimalSystem.LOAD).rating(), 600, "rating");
        use(player, donkey, new ItemStack(ModItems.STURDY_PACK_SADDLE));
        helper.assertValueEqual(donkey.getAttached(AnimalSystem.LOAD).rating(), 768, "a better one takes its place");
        helper.assertTrue(player.getInventory().hasAnyMatching(s -> s.is(ModItems.PACK_SADDLE)), "and the old one comes back");
        use(player, donkey, new ItemStack(ModItems.PACK_SHEET));
        helper.assertValueEqual(donkey.getAttached(AnimalSystem.LOAD).tack().size(), 2, "pieces");
        use(player, donkey, new ItemStack(Items.SHEARS));
        use(player, donkey, new ItemStack(Items.SHEARS));
        helper.assertTrue(donkey.getAttached(AnimalSystem.LOAD).tack().isEmpty(), "bare again");
        helper.assertValueEqual(use(player, donkey, new ItemStack(Items.SHEARS)), InteractionResult.PASS, "nothing left to take off");

        use(player, donkey, new ItemStack(ModItems.TRAIL_HARNESS));
        donkey.kill(helper.getLevel());
        helper.assertTrue(helper.getEntities(EntityTypes.ITEM).stream().anyMatch(i -> i.getItem().is(ModItems.TRAIL_HARNESS)), "dropped when it dies");

        AbstractHorse wild = animal(helper, EntityTypes.DONKEY, player);
        wild.setTamed(false);
        helper.assertValueEqual(use(player, wild, new ItemStack(ModItems.PACK_SADDLE)), InteractionResult.PASS, "not on a wild one");
        helper.succeed();
    }

    @GameTest
    public void aHungryAnimalCarriesLessUntilItIsFed(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        AbstractHorse donkey = animal(helper, EntityTypes.DONKEY, player);
        put(donkey, 0, new ItemStack(Items.STONE));
        settle(donkey);
        helper.assertFalse(donkey.getAttached(AnimalSystem.LOAD).hungry(), "starts out fed");
        ItemStack wheat = new ItemStack(Items.WHEAT, 5);
        donkey.fedFood(player, wheat);
        // A tame animal's temper still rises a little with food in vanilla, so go by hunger alone from here.
        AnimalSystem.setFedUntil(donkey, helper.getLevel().getGameTime());
        settle(donkey);
        helper.assertTrue(donkey.getAttached(AnimalSystem.LOAD).hungry(), "hungry");
        helper.assertValueEqual(donkey.getAttached(AnimalSystem.LOAD).rating(), 360, "rating when hungry");
        ItemStack hay = new ItemStack(Items.HAY_BLOCK, 5);
        donkey.fedFood(player, hay);
        helper.assertValueEqual(hay.getCount(), 4, "hay left");
        settle(donkey);
        helper.assertValueEqual(donkey.getAttached(AnimalSystem.LOAD).rating(), 480, "rating when fed");
        donkey.fedFood(player, hay);
        helper.assertValueEqual(hay.getCount(), 4, "it doesn't eat more than it wants");
        helper.succeed();
    }

    @GameTest
    public void whoeverTakesAHungryAnimalAlongIsTold(GameTestHelper helper) {
        List<Component> told = new ArrayList<>();
        ServerPlayer player = player(helper, told);
        AbstractHorse donkey = animal(helper, EntityTypes.DONKEY, player);
        put(donkey, 0, new ItemStack(Items.STONE));
        settle(donkey);
        AnimalSystem.setFedUntil(donkey, helper.getLevel().getGameTime());
        settle(donkey);
        helper.assertValueEqual(BoatGameTest.count(told, "message.longhaul.animal_hungry"), 0, "messages while it stands alone");
        donkey.setLeashedTo(player, true);
        settle(donkey);
        settle(donkey);
        helper.assertValueEqual(BoatGameTest.count(told, "message.longhaul.animal_hungry"), 1, "messages once it is led");
        helper.succeed();
    }

    /** Where entities don't tick, an animal's age stands still, but the server still goes over it every tick. */
    @GameTest
    public void nothingHappensToAnAnimalThatStandsStillInTime(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        AbstractHorse donkey = animal(helper, EntityTypes.DONKEY, player);
        settle(donkey);
        // An age at which its load is looked at.
        while ((donkey.tickCount + donkey.getId()) % 5 != 0) {
            donkey.tickCount++;
        }
        AnimalSystem.tick(donkey);
        put(donkey, 0, new ItemStack(Items.STONE));
        for (int i = 0; i < 5; i++) {
            AnimalSystem.tick(donkey);
        }
        helper.assertValueEqual(donkey.getAttached(AnimalSystem.LOAD).weight(), 0, "weight while time stands still");
        settle(donkey);
        helper.assertValueEqual(donkey.getAttached(AnimalSystem.LOAD).weight(), 1, "weight when it goes on");
        helper.succeed();
    }

    @GameTest
    public void anAnimalTakenOutOfTheDataIsVanillaAgain(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        AbstractHorse donkey = animal(helper, EntityTypes.DONKEY, player);
        settle(donkey);
        double empty = donkey.getAttributeValue(Attributes.MOVEMENT_SPEED);
        for (int slot = 0; slot < 15; slot++) {
            put(donkey, slot, new ItemStack(Items.STONE, 64));
        }
        settle(donkey);
        helper.assertTrue(donkey.getAttributeValue(Attributes.MOVEMENT_SPEED) < empty, "slowed");
        // Tests share a server, so this must not span ticks.
        Settings old = Settings.server();
        Settings.setServer(new Settings(old.config(), old.weights(), old.frames(), old.road(), old.orders(), old.lands(), old.attachments(), Map.of(), old.tack()));
        try {
            settle(donkey);
            helper.assertTrue(donkey.getAttributeValue(Attributes.MOVEMENT_SPEED) == empty, "as fast as before");
            helper.assertFalse(donkey.hasAttached(AnimalSystem.LOAD), "no load to see");
            ItemStack parcel = new ItemStack(ModItems.PARCEL);
            parcel.set(ModItems.PARCEL_DATA, new Parcel(player.getUUID(), 1, 10, true, 100));
            put(donkey, 0, parcel);
            helper.assertFalse(AnimalSystem.wet(donkey, 5), "spray leaves it alone");
        } finally {
            Settings.setServer(old);
        }
        helper.succeed();
    }

    @GameTest
    public void theRowerHearsOfSprayInALlamasLoad(GameTestHelper helper) {
        BoatGameTest.floor(helper, Blocks.WATER);
        List<Component> told = new ArrayList<>();
        AbstractBoat boat = BoatGameTest.boat(helper, EntityTypes.OAK_BOAT, 2.5);
        ServerPlayer player = BoatGameTest.rower(helper, boat, GameType.SURVIVAL, 0, told);
        AbstractHorse llama = animal(helper, EntityTypes.LLAMA, player);
        ItemStack parcel = new ItemStack(ModItems.PARCEL);
        parcel.set(ModItems.PARCEL_DATA, new Parcel(player.getUUID(), 1, 10, true, 100));
        put(llama, 0, parcel);
        helper.assertTrue(llama.startRiding(boat, true, false), "aboard");
        BoatGameTest.with(BoatGameTest.rough(), () -> {
            for (int i = 0; i < 100; i++) {
                BoatSystem.tick(player);
            }
        });
        helper.assertTrue(Parcel.of(llama.getSlot(FIRST).get()).condition() < 100, "worn");
        helper.assertValueEqual(BoatGameTest.count(told, "message.longhaul.animal_spray"), 1, "warnings");
        helper.succeed();
    }

    /** A load too big for the back goes on the donkey, on both sides, and is handed in from there. */
    @GameTest
    public void animalsCarryDeliveries(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        AbstractHorse donkey = animal(helper, EntityTypes.DONKEY, player);
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(ModItems.SACK));
        List<Cargo> cargo = List.of(new Cargo("cargo.longhaul.o_bread", Items.HAY_BLOCK.builtInRegistryHolder().key().identifier(), 20, 8, true));
        helper.assertValueEqual(Companions.room(player), 15, "room on the donkey");
        LoadCheck check = LoadCheck.of(player, cargo, List.of());
        helper.assertTrue(check.fits(), "fits");
        helper.assertValueEqual(check.aside(), 4, "on the donkey");
        helper.assertValueEqual(check.total(), 80F, "on the back");

        Outpost to = Outposts.get(helper.getLevel().getServer()).add("", "village.longhaul.0", helper.absolutePos(new BlockPos(4, 2, 4)), Route.NONE);
        Haul haul = new Haul(Journey.of(player).runs() + 1, to.id, to.id, to.name, to.pos(), cargo, "order.longhaul.bread", 10, -1, Route.NONE);
        Journey.of(player).withOrder(haul).save(player);
        Parcel.create(player, haul, 100).forEach(p -> Parcel.load(player, p));
        helper.assertValueEqual(Parcel.find(player, haul.run()).size(), 4, "on the back");
        helper.assertValueEqual(donkey.getAttached(AnimalSystem.LOAD).sides(), List.of(40, 0, 40), "both sides alike");
        helper.assertValueEqual(Companions.parcels(player, haul.run()).size(), 4, "parcels the journal counts on the donkey");
        helper.assertValueEqual(Companions.parcels(player, haul.run() + 1).size(), 0, "parcels of another delivery");

        ServerPlayer stranger = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        stranger.setPos(player.position());
        helper.assertValueEqual(Companions.room(stranger), 0, "somebody else's donkey");

        Deliveries.talk(player, to);
        helper.assertTrue(Journey.of(player).order().isEmpty(), "handed in");
        helper.assertValueEqual(Companions.room(player), 15, "the donkey is empty again");
        helper.succeed();
    }

    @GameTest
    public void parcelsNobodyWaitsForLeaveTheDonkey(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        AbstractHorse donkey = animal(helper, EntityTypes.DONKEY, player);
        ItemStack old = new ItemStack(ModItems.PARCEL);
        old.set(ModItems.PARCEL_DATA, new Parcel(player.getUUID(), 99, 10, false, 100));
        put(donkey, 0, old);
        put(donkey, 1, new ItemStack(Items.BREAD));
        Parcel.tidy(player);
        helper.assertTrue(donkey.getSlot(FIRST).get().isEmpty(), "cleared away");
        helper.assertTrue(donkey.getSlot(FIRST + 1).get().is(Items.BREAD), "bread isn't cargo");
        helper.succeed();
    }

    @GameTest
    public void sprayGetsIntoALoadWithoutASheet(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        AbstractHorse llama = animal(helper, EntityTypes.LLAMA, player);
        ItemStack parcel = new ItemStack(ModItems.PARCEL);
        parcel.set(ModItems.PARCEL_DATA, new Parcel(player.getUUID(), 1, 10, true, 100));
        put(llama, 0, parcel);
        AnimalSystem.wet(llama, 5);
        helper.assertValueEqual(Parcel.of(llama.getSlot(FIRST).get()).condition(), 95, "condition");
        use(player, llama, new ItemStack(ModItems.PACK_SHEET));
        AnimalSystem.wet(llama, 5);
        helper.assertValueEqual(Parcel.of(llama.getSlot(FIRST).get()).condition(), 95, "condition under a sheet");
        helper.assertTrue(AnimalSystem.cargo(llama) == 10, "weight for a boat");
        helper.succeed();
    }

    @GameTest
    public void aRedstoneHarnessRightsTheLoadAndBurnsDust(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        AbstractHorse donkey = animal(helper, EntityTypes.DONKEY, player);
        for (int slot = 0; slot < 4; slot++) {
            put(donkey, slot, new ItemStack(Items.IRON_BLOCK, 48));
        }
        put(donkey, 4, new ItemStack(Items.REDSTONE, 10));
        use(player, donkey, new ItemStack(ModItems.REDSTONE_HARNESS));
        donkey.setLeashedTo(player, true);
        settle(donkey);
        helper.assertValueEqual(lead(helper, donkey, 1200), -1, "holds a load that slides off without it");
        int left = donkey.getSlot(FIRST + 4).get().getCount();
        helper.assertTrue(left < 10 && left >= 8, "burns a little dust, left " + left);
        helper.succeed();
    }

    @GameTest
    public void tackAndHungerAreSaved(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        AbstractHorse mule = animal(helper, EntityTypes.MULE, player);
        put(mule, 0, new ItemStack(Items.STONE, 10));
        use(player, mule, new ItemStack(ModItems.STURDY_PACK_SADDLE));
        AnimalSystem.setFedUntil(mule, helper.getLevel().getGameTime());
        TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
        helper.assertTrue(mule.saveAsPassenger(output), "saves");
        mule.discard();
        AbstractHorse read = (AbstractHorse) EntityType.loadEntityRecursive(output.buildResult(), helper.getLevel(), new EntitySpawnRequest(EntitySpawnReason.LOAD, false), e -> e);
        settle(read);
        AnimalLoad load = read.getAttached(AnimalSystem.LOAD);
        helper.assertTrue(load.tack().size() == 1 && load.tack().getFirst().is(ModItems.STURDY_PACK_SADDLE), "still saddled");
        helper.assertTrue(load.hungry(), "still hungry");
        helper.assertValueEqual(load.rating(), Math.round(620 * 1.6F * 0.75F), "rating");
        helper.succeed();
    }

    @GameTest
    public void keepersFeedWhatIsHitched(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        Outposts outposts = Outposts.get(helper.getLevel().getServer());
        Outpost camp = CampWorksGameTest.oldCamp(helper, helper.absolutePos(new BlockPos(2, 2, 2)), 0);
        AbstractHorse donkey = animal(helper, EntityTypes.DONKEY, player);
        put(donkey, 0, new ItemStack(Items.STONE));
        settle(donkey);
        AnimalSystem.setFedUntil(donkey, helper.getLevel().getGameTime());
        settle(donkey);
        helper.assertTrue(AnimalSystem.isHungry(donkey), "standing around isn't enough");
        BlockPos post = new BlockPos(6, 2, 6);
        helper.setBlock(post, Blocks.OAK_FENCE);
        donkey.setLeashedTo(LeashFenceKnotEntity.getOrCreateKnot(helper.getLevel(), helper.absolutePos(post)), true);
        settle(donkey);
        boolean fed = !AnimalSystem.isHungry(donkey);
        // Nobody should come to build this camp up among the other tests.
        outposts.all().remove(camp);
        outposts.changed();
        helper.assertTrue(fed, "fed at the post");
        helper.succeed();
    }

    @GameTest
    public void ridersStillBalanceTheirPack(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        AbstractHorse horse = animal(helper, EntityTypes.HORSE, player);
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(ModItems.WOODEN_FRAME));
        for (int i = 0; i < 6; i++) {
            player.getInventory().setItem(PackLoad.FIRST_SLOT + i, new ItemStack(Items.STONE, 32));
        }
        player.startRiding(horse, true, false);
        BalanceSystem.push(player, 0.1F);
        BalanceSystem.tick(player);
        helper.assertTrue(BalanceSystem.balance(player) > 0, "sways in the saddle");
        player.stopRiding();
        helper.succeed();
    }

    @GameTest
    public void aLlamaWeighsOnABoat(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        AbstractBoat boat = helper.spawn(EntityTypes.OAK_BOAT, new Vec3(4, 2, 4));
        AbstractHorse llama = animal(helper, EntityTypes.LLAMA, player);
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(ModItems.WOODEN_FRAME));
        helper.assertTrue(player.startRiding(boat, true, false) && llama.startRiding(boat, true, false), "both aboard");
        helper.assertTrue(BoatSystem.load(player, boat) == 0, "nothing on board");
        put(llama, 0, new ItemStack(Items.STONE, 64));
        float ratio = BoatSystem.load(player, boat);
        helper.assertTrue(Math.abs(ratio - 64 / 280F) < 1e-3, "ratio " + ratio);
        player.stopRiding();
        helper.succeed();
    }

    @GameTest
    public void everyKindIsKnown(GameTestHelper helper) {
        for (EntityType<?> type : List.of(EntityTypes.DONKEY, EntityTypes.MULE, EntityTypes.LLAMA, EntityTypes.TRADER_LLAMA, EntityTypes.HORSE, EntityTypes.CAMEL)) {
            AnimalStats stats = Settings.server().animal(type);
            helper.assertTrue(stats != null, "stats of " + type);
        }
        ModItems.TACK.forEach(item -> helper.assertTrue(Settings.server().isTack(new ItemStack(item)), "stats of " + item));
        helper.succeed();
    }
}
