package net.longhaul.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.longhaul.balance.BalanceSystem;
import net.longhaul.balance.Stumble;
import net.longhaul.boat.BoatLoad;
import net.longhaul.boat.BoatState;
import net.longhaul.boat.BoatSystem;
import net.longhaul.boat.Flotsam;
import net.longhaul.config.BoatsConfig;
import net.longhaul.config.LongHaulConfig;
import net.longhaul.data.Settings;
import net.longhaul.item.Attachments;
import net.longhaul.item.ModItems;
import net.longhaul.pack.PackLoad;
import net.longhaul.road.Parcel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.vehicle.boat.AbstractChestBoat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public class BoatGameTest {
    private static final BoatsConfig.Hull HULL = BoatsConfig.Hull.DEFAULT;

    /** A floor of stone with something on it, two deep if it's water, inside a wall. */
    static void floor(GameTestHelper helper, Block block) {
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                boolean edge = x == 0 || z == 0 || x == 7 || z == 7;
                helper.setBlock(x, 0, z, Blocks.STONE);
                helper.setBlock(x, 1, z, edge ? Blocks.STONE : block);
                helper.setBlock(x, 2, z, edge ? Blocks.STONE : block == Blocks.WATER ? block : Blocks.AIR);
            }
        }
    }

    static <T extends AbstractBoat> T boat(GameTestHelper helper, EntityType<T> type, double y) {
        T boat = helper.spawn(type, new Vec3(4, y, 4));
        boat.setYRot(0);
        return boat;
    }

    /** Like the game's mock player, but with a connection to nowhere: sitting down sends a packet. */
    static ServerPlayer player(GameTestHelper helper, GameType mode) {
        return player(helper, mode, new ArrayList<>());
    }

    /** @param told gets every message shown above this player's hotbar */
    static ServerPlayer player(GameTestHelper helper, GameType mode, List<Component> told) {
        var server = helper.getLevel().getServer();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "test-rower"), false);
        ServerPlayer player = new ServerPlayer(server, helper.getLevel(), cookie.gameProfile(), cookie.clientInformation()) {
            @Override
            public GameType gameMode() {
                return mode;
            }

            @Override
            public boolean isClientAuthoritative() {
                return false; // So the server moves the boat.
            }

            @Override
            public void sendOverlayMessage(Component message) {
                told.add(message);
            }
        };
        mode.updatePlayerAbilities(player.getAbilities());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        new ServerGamePacketListenerImpl(server, connection, player, cookie);
        return player;
    }

    /** How often a player was told this. */
    static int count(List<Component> told, String key) {
        return (int) told.stream().filter(m -> m.getContents() instanceof TranslatableContents text && text.getKey().equals(key)).count();
    }

    /** Someone at the oars whose load is this share of what a wooden frame is rated for. */
    private static ServerPlayer rower(GameTestHelper helper, AbstractBoat boat, GameType mode, float ratio) {
        return rower(helper, boat, mode, ratio, new ArrayList<>());
    }

    static ServerPlayer rower(GameTestHelper helper, AbstractBoat boat, GameType mode, float ratio, List<Component> told) {
        ServerPlayer player = player(helper, mode, told);
        player.setPos(boat.position());
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(ModItems.WOODEN_FRAME));
        if (ratio > 0) {
            parcel(player, 0, PackLoad.of(player).frame().rating() * ratio, false);
        }
        helper.assertTrue(player.startRiding(boat, true, false), "sits in the boat");
        return player;
    }

    private static void parcel(ServerPlayer player, int layer, float weight, boolean fragile) {
        ItemStack stack = new ItemStack(ModItems.PARCEL);
        stack.set(ModItems.PARCEL_DATA, new Parcel(player.getUUID(), 1, weight, fragile, 100));
        player.getInventory().setItem(PackLoad.FIRST_SLOT + layer, stack);
    }

    private static int condition(ServerPlayer player, int layer) {
        return Parcel.of(player.getInventory().getItem(PackLoad.FIRST_SLOT + layer)).condition();
    }

    /** Runs something with other boat settings. Tests share a server, so this must not span ticks. */
    static void with(BoatsConfig boats, Runnable test) {
        Settings old = Settings.server();
        LongHaulConfig c = old.config();
        Settings.setServer(new Settings(new LongHaulConfig(c.blockMainInventory(), c.noFrame(), c.loadTiers(), c.balance(), c.stumble(),
                c.secondsPerRedstone(), c.road(), c.ranks(), c.territory(), c.camps(), c.mapRadius(), c.exposure(), c.campKit(),
                c.keepers(), boats, c.animals(), c.raiders()),
                old.weights(), old.frames(), old.road(), old.orders(), old.lands(), old.attachments(), old.animals(), old.tack()));
        try {
            test.run();
        } finally {
            Settings.setServer(old);
        }
    }

    /** Waves in a test's small pool. */
    static BoatsConfig rough() {
        return new BoatsConfig(HULL, new BoatsConfig.Sea(0, 2, 1, 0, 0, 0.1F, 0.5F, 1, 2), 30, BoatsConfig.Crossing.DEFAULT);
    }

    @GameTest
    public void aLoadGivesTheBoatAState(GameTestHelper helper) {
        floor(helper, Blocks.WATER);
        AbstractBoat boat = boat(helper, EntityTypes.OAK_BOAT, 2.5);
        ServerPlayer player = rower(helper, boat, GameType.SURVIVAL, 0.75F);
        BoatSystem.tick(player);
        BoatState state = BoatSystem.state(boat);
        helper.assertTrue(state != null, "there is a state");
        helper.assertTrue(Math.abs(state.speed() - BoatLoad.speed(0.75F, HULL)) < 0.011F, "speed " + state.speed());
        helper.assertValueEqual(state.waterStep(), 0, "water");
        helper.assertValueEqual(state.roughnessStep(), 0, "a pool is calm");

        player.stopRiding();
        BoatSystem.tick(player);
        helper.assertFalse(player.hasAttached(BoatSystem.STATE), "gone once out of the boat");
        helper.succeed();
    }

    @GameTest
    public void unloadedAndCreativeRowersAreVanilla(GameTestHelper helper) {
        floor(helper, Blocks.WATER);
        AbstractBoat boat = boat(helper, EntityTypes.OAK_BOAT, 2.5);
        ServerPlayer player = rower(helper, boat, GameType.SURVIVAL, 0);
        BoatSystem.tick(player);
        helper.assertTrue(BoatSystem.state(boat) == null, "an empty pack");
        player.stopRiding();
        ServerPlayer creative = rower(helper, boat, GameType.CREATIVE, 3);
        BoatSystem.tick(creative);
        helper.assertTrue(BoatSystem.state(boat) == null, "creative");
        helper.assertTrue(BoatSystem.water(boat) == 0, "and dry");
        helper.succeed();
    }

    @GameTest
    public void everyoneAndTheChestCount(GameTestHelper helper) {
        floor(helper, Blocks.WATER);
        AbstractBoat boat = boat(helper, EntityTypes.OAK_BOAT, 2.5);
        ServerPlayer player = rower(helper, boat, GameType.SURVIVAL, 0);
        ServerPlayer passenger = rower(helper, boat, GameType.SURVIVAL, 0.8F);
        BoatSystem.tick(player);
        helper.assertTrue(BoatSystem.state(boat).speed() < 1, "the passenger's load slows the boat");
        BoatSystem.tick(passenger);
        helper.assertFalse(passenger.hasAttached(BoatSystem.STATE), "only the rower gets a state");
        boat.discard();

        AbstractChestBoat chest = boat(helper, EntityTypes.OAK_CHEST_BOAT, 2.5);
        ServerPlayer trader = rower(helper, chest, GameType.SURVIVAL, 0);
        BoatSystem.tick(trader);
        helper.assertTrue(BoatSystem.state(chest) == null, "an empty chest is no load");
        for (int i = 0; i < 4; i++) {
            chest.setItem(i, new ItemStack(Items.STONE, 64));
        }
        BoatSystem.tick(trader);
        float ratio = 4 * 64 / PackLoad.of(trader).frame().rating();
        helper.assertTrue(Math.abs(BoatSystem.state(chest).speed() - BoatLoad.speed(ratio, HULL)) < 0.011F, "the hold counts");
        helper.succeed();
    }

    @GameTest
    public void anOverloadedBoatGoesDownAndDrains(GameTestHelper helper) {
        floor(helper, Blocks.WATER);
        AbstractBoat boat = boat(helper, EntityTypes.OAK_BOAT, 2.5);
        ServerPlayer player = rower(helper, boat, GameType.SURVIVAL, 2);
        int ticks = 0;
        while (player.isPassenger() && ticks < 2000) {
            BoatSystem.tick(player);
            ticks++;
            if (ticks == 300) {
                helper.assertTrue(BoatSystem.state(boat).water() == 0.5F, "half full: " + BoatSystem.state(boat).water());
            }
        }
        helper.assertTrue(Math.abs(ticks - HULL.fillSeconds() * 20) <= 2, "went down after " + ticks);
        helper.assertTrue(boat.getPassengers().isEmpty(), "everyone is out");
        helper.assertFalse(player.hasAttached(BoatSystem.STATE), "no state left");

        player.getInventory().clearContent();
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(ModItems.WOODEN_FRAME));
        parcel(player, 0, 10, false);
        player.startRiding(boat, true, false);
        BoatSystem.tick(player);
        helper.assertTrue(player.isPassenger(), "a lighter load can bail it out");
        for (int i = 0; i < HULL.drainSeconds() * 20; i++) {
            BoatSystem.tick(player);
        }
        helper.assertTrue(BoatSystem.water(boat) == 0, "dry again");
        helper.succeed();
    }

    /** The game moves this boat on the server, because its rower has no client. */
    @GameTest(maxTicks = 200)
    public void aFullBoatLiesDeeper(GameTestHelper helper) {
        floor(helper, Blocks.WATER);
        AbstractBoat boat = boat(helper, EntityTypes.OAK_BOAT, 2.5);
        ServerPlayer player = rower(helper, boat, GameType.SURVIVAL, 1);
        double[] dry = new double[1];
        helper.runAfterDelay(60, () -> {
            dry[0] = boat.getY();
            player.setAttached(BoatSystem.STATE, BoatState.of(1, 0.9F, 0, 0.9F));
        });
        helper.runAfterDelay(140, () -> {
            double lower = dry[0] - boat.getY();
            helper.assertTrue(Math.abs(lower - 0.9 * HULL.sinkDepth()) < 0.02, "lies deeper by " + lower);
            helper.assertFalse(boat.isUnderWater(), "but not under");
            helper.succeed();
        });
    }

    @GameTest
    public void balanceRunsInTheBoat(GameTestHelper helper) {
        floor(helper, Blocks.WATER);
        AbstractBoat boat = boat(helper, EntityTypes.OAK_BOAT, 2.5);
        ServerPlayer player = rower(helper, boat, GameType.SURVIVAL, 0);
        for (int i = 0; i < 6; i++) {
            parcel(player, i, 30, false);
        }
        Vec3 middle = boat.position();
        for (int i = 0; i < 20; i++) {
            BalanceSystem.tick(player);
        }
        helper.assertTrue(BalanceSystem.balance(player) == 0, "steady while moored in calm water");

        // Hard to starboard, at full speed.
        for (int i = 0; i < 12; i++) {
            boat.setPos(middle.add(0, 0, i * 0.4));
            boat.setYRot(boat.getYRot() + 10);
            BalanceSystem.tick(player);
        }
        float swung = BalanceSystem.balance(player);
        helper.assertTrue(swung < -0.05F, "a turn to the right swings the load left: " + swung);
        BalanceSystem.setLean(player, 1);
        for (int i = 12; i < 22; i++) {
            boat.setPos(middle.add(0, 0, i * 0.4));
            BalanceSystem.tick(player);
        }
        helper.assertTrue(BalanceSystem.balance(player) > swung, "leaning works");
        boat.setPos(middle);
        BalanceSystem.setLean(player, 0);
        helper.succeed();
    }

    @GameTest
    public void hittingTheBankThrowsTheLoad(GameTestHelper helper) {
        floor(helper, Blocks.WATER);
        AbstractBoat boat = boat(helper, EntityTypes.OAK_BOAT, 2.5);
        ServerPlayer player = rower(helper, boat, GameType.SURVIVAL, 0);
        for (int i = 0; i < 6; i++) {
            parcel(player, i, 30, false);
        }
        // The wall starts one block from the edge, and a boat is 1.375 wide.
        Vec3 bank = helper.absoluteVec(new Vec3(1 + 1.375 / 2 + 0.01, 2.5, 4));
        Vec3 out = helper.absoluteVec(new Vec3(5.5, 2.5, 4)).subtract(bank).normalize();
        for (int i = 10; i >= 0; i--) {
            boat.setPos(bank.add(out.scale(i * 0.35)));
            BalanceSystem.tick(player);
        }
        helper.assertTrue(BalanceSystem.balance(player) == 0, "steady until it hits: " + BalanceSystem.balance(player));
        for (int i = 0; i < 8; i++) {
            BalanceSystem.tick(player);
        }
        helper.assertTrue(Math.abs(BalanceSystem.balance(player)) > 0.05F, "thrown by " + BalanceSystem.balance(player));
        helper.succeed();
    }

    @GameTest(maxTicks = 200)
    public void whatFallsOverboardFloats(GameTestHelper helper) {
        floor(helper, Blocks.WATER);
        AbstractBoat boat = boat(helper, EntityTypes.OAK_BOAT, 2.5);
        ServerPlayer player = rower(helper, boat, GameType.SURVIVAL, 0);
        for (int i = 0; i < 3; i++) {
            player.getInventory().setItem(PackLoad.FIRST_SLOT + i, new ItemStack(Items.GLASS, 64));
        }
        int emptied = Stumble.spill(player, 1);
        List<ItemEntity> items = helper.getEntities(EntityTypes.ITEM);
        helper.assertValueEqual(items.stream().mapToInt(i -> i.getItem().getCount()).sum(), 64 * emptied, "glass, none of it broken");
        for (ItemEntity item : items) {
            helper.assertTrue(Flotsam.isAfloat(item), "marked");
            helper.assertTrue(item.getAge() <= -20_000, "lasts long: " + item.getAge());
            helper.assertFalse(item.isPushedByFluid(), "no current takes it");
        }

        parcel(player, 0, 10, false);
        for (int i = 1; i < 3; i++) {
            player.getInventory().setItem(PackLoad.FIRST_SLOT + i, ItemStack.EMPTY);
        }
        Stumble.spill(player, -1);
        ItemEntity parcel = helper.getEntities(EntityTypes.ITEM).stream().filter(i -> i.getItem().is(ModItems.PARCEL)).findFirst().orElseThrow();
        helper.assertTrue(Parcel.of(parcel.getItem()).condition() < 100, "a parcel still takes its knock");
        helper.assertValueEqual(parcel.getAge(), -32768, "and never goes away");

        helper.runAfterDelay(120, () -> {
            double surface = helper.absolutePos(new BlockPos(0, 2, 0)).getY() + 0.9;
            for (ItemEntity item : helper.getEntities(EntityTypes.ITEM)) {
                helper.assertTrue(Math.abs(item.getY() - surface) < 0.35, "at the surface: " + (item.getY() - surface));
            }
            helper.succeed();
        });
    }

    @GameTest
    public void onLandNothingChanges(GameTestHelper helper) {
        floor(helper, Blocks.STONE);
        ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        player.setPos(helper.absoluteVec(new Vec3(4, 2, 4)));
        player.getInventory().setItem(PackLoad.FIRST_SLOT, new ItemStack(Items.STONE, 5));
        Stumble.spill(player, 1);
        ItemEntity item = helper.getEntities(EntityTypes.ITEM).getFirst();
        helper.assertFalse(Flotsam.isAfloat(item), "not marked");
        helper.assertValueEqual(item.getAge(), 0, "age");
        helper.assertTrue(item.isPushedByFluid(), "drifts like any item");
        helper.succeed();
    }

    @GameTest
    public void sprayWearsFragileCargo(GameTestHelper helper) {
        floor(helper, Blocks.WATER);
        AbstractBoat boat = boat(helper, EntityTypes.OAK_BOAT, 2.5);
        ServerPlayer player = rower(helper, boat, GameType.SURVIVAL, 0);
        parcel(player, 0, 10, true);
        parcel(player, 1, 10, false);
        for (int i = 0; i < 100; i++) {
            BoatSystem.tick(player);
        }
        helper.assertValueEqual(condition(player, 0), 100, "calm water is harmless");
        with(rough(), () -> {
            for (int i = 0; i < 100; i++) {
                BoatSystem.tick(player);
            }
            helper.assertTrue(BoatSystem.roughness(boat) == 1, "rough");
            int worn = condition(player, 0);
            helper.assertTrue(worn <= 92 && worn >= 88, "fragile cargo at " + worn);
            helper.assertValueEqual(condition(player, 1), 100, "sturdy cargo");

            ItemStack frame = new ItemStack(ModItems.WOODEN_FRAME);
            Attachments.set(frame, 0, new ItemStack(ModItems.RAIN_COVER));
            player.setItemSlot(EquipmentSlot.CHEST, frame);
            for (int i = 0; i < 100; i++) {
                BoatSystem.tick(player);
            }
            helper.assertValueEqual(condition(player, 0), worn, "under a rain cover");
        });
        helper.succeed();
    }

    @GameTest
    public void everyoneOnBoardIsWarnedOfSpray(GameTestHelper helper) {
        floor(helper, Blocks.WATER);
        AbstractBoat boat = boat(helper, EntityTypes.OAK_BOAT, 2.5);
        List<Component> first = new ArrayList<>();
        List<Component> second = new ArrayList<>();
        ServerPlayer player = rower(helper, boat, GameType.SURVIVAL, 0, first);
        ServerPlayer passenger = rower(helper, boat, GameType.SURVIVAL, 0, second);
        parcel(player, 0, 10, true);
        parcel(passenger, 0, 10, true);
        with(rough(), () -> {
            for (int i = 0; i < 100; i++) {
                BoatSystem.tick(player);
            }
        });
        helper.assertValueEqual(count(first, "message.longhaul.spray"), 1, "warnings for the rower");
        helper.assertValueEqual(count(second, "message.longhaul.spray"), 1, "warnings for the passenger");
        helper.succeed();
    }

    @GameTest
    public void wavesGoByWhatTheBoatCarries(GameTestHelper helper) {
        floor(helper, Blocks.WATER);
        AbstractChestBoat chest = boat(helper, EntityTypes.OAK_CHEST_BOAT, 2.5);
        ServerPlayer trader = rower(helper, chest, GameType.SURVIVAL, 0);
        chest.setItem(0, new ItemStack(Items.STONE, 64));
        with(rough(), () -> BoatSystem.tick(trader));
        helper.assertTrue(BoatSystem.roughness(chest) == 1, "waves for a hold with something in it");
        chest.discard();

        AbstractBoat boat = boat(helper, EntityTypes.OAK_BOAT, 2.5);
        ServerPlayer creative = rower(helper, boat, GameType.CREATIVE, 0);
        rower(helper, boat, GameType.SURVIVAL, 0.5F);
        with(rough(), () -> BoatSystem.tick(creative));
        helper.assertTrue(BoatSystem.roughness(boat) == 0, "none for a boat rowed in creative");
        helper.succeed();
    }

    @GameTest
    public void aBoatOnLandIsNotFilling(GameTestHelper helper) {
        floor(helper, Blocks.WATER);
        AbstractBoat boat = boat(helper, EntityTypes.OAK_BOAT, 2.5);
        ServerPlayer player = rower(helper, boat, GameType.SURVIVAL, 2);
        for (int i = 0; i < 100; i++) {
            BoatSystem.tick(player);
        }
        player.stopRiding();
        BoatSystem.tick(player);

        floor(helper, Blocks.STONE);
        List<Component> told = new ArrayList<>();
        ServerPlayer next = rower(helper, boat, GameType.SURVIVAL, 2, told);
        BoatSystem.tick(next);
        helper.assertTrue(BoatSystem.water(boat) > 0, "still wet inside");
        helper.assertValueEqual(count(told, "message.longhaul.boat_filling"), 0, "warnings on land");

        floor(helper, Blocks.WATER);
        BoatSystem.tick(next);
        helper.assertValueEqual(count(told, "message.longhaul.boat_filling"), 1, "warnings back in the water");
        helper.succeed();
    }

    @GameTest
    public void whatFallsFromABoatOnIceIsNotOverboard(GameTestHelper helper) {
        floor(helper, Blocks.BLUE_ICE);
        AbstractBoat boat = boat(helper, EntityTypes.OAK_BOAT, 2);
        ServerPlayer player = rower(helper, boat, GameType.SURVIVAL, 0);
        player.getInventory().setItem(PackLoad.FIRST_SLOT, new ItemStack(Items.STONE, 5));
        Stumble.spill(player, 1);
        ItemEntity item = helper.getEntities(EntityTypes.ITEM).getFirst();
        helper.assertFalse(Flotsam.isAfloat(item), "not marked");
        helper.succeed();
    }

    @GameTest
    public void beingPutBesideABankIsNoBump(GameTestHelper helper) {
        floor(helper, Blocks.WATER);
        AbstractBoat boat = boat(helper, EntityTypes.OAK_BOAT, 2.5);
        ServerPlayer player = rower(helper, boat, GameType.SURVIVAL, 0);
        for (int i = 0; i < 6; i++) {
            parcel(player, i, 30, false);
        }
        // The same bank as in hittingTheBankThrowsTheLoad.
        Vec3 bank = helper.absoluteVec(new Vec3(1 + 1.375 / 2 + 0.01, 2.5, 4));
        Vec3 out = helper.absoluteVec(new Vec3(5.5, 2.5, 4)).subtract(bank).normalize();
        boat.setPos(bank.add(out.scale(6)));
        for (int i = 0; i < 12; i++) {
            BalanceSystem.tick(player);
        }
        boat.setPos(bank);
        for (int i = 0; i < 12; i++) {
            BalanceSystem.tick(player);
            helper.assertTrue(BalanceSystem.balance(player) == 0, "steady after " + i + ": " + BalanceSystem.balance(player));
        }
        helper.succeed();
    }

    @GameTest
    public void aLoadedBoatDoesNotRaceOverIce(GameTestHelper helper) {
        floor(helper, Blocks.BLUE_ICE);
        AbstractBoat boat = boat(helper, EntityTypes.OAK_BOAT, 2);
        float ice = boat.getGroundFriction();
        helper.assertTrue(ice > 0.98F, "friction " + ice);
        ServerPlayer player = rower(helper, boat, GameType.SURVIVAL, 0);
        BoatSystem.tick(player);
        helper.assertValueEqual(boat.getGroundFriction(), ice, "with nothing on board");
        parcel(player, 0, 50, false);
        BoatSystem.tick(player);
        helper.assertValueEqual(boat.getGroundFriction(), HULL.iceFriction(), "with a load");
        helper.succeed();
    }

    @GameTest
    public void aBoatThatIsTooFastIsPutBack(GameTestHelper helper) {
        floor(helper, Blocks.WATER);
        AbstractBoat boat = boat(helper, EntityTypes.OAK_BOAT, 2.5);
        ServerPlayer player = rower(helper, boat, GameType.SURVIVAL, 1);
        Vec3 start = boat.position();
        double fair = BoatLoad.TOP_SPEED * HULL.ratedSpeed() / 20;
        for (int i = 1; i <= 100; i++) {
            boat.setPos(start.add(0, 0, i * fair));
            BoatSystem.tick(player);
        }
        helper.assertValueEqual(BoatSystem.corrections(player), 0, "corrections at the right speed");

        // As fast as an empty boat: a client that ignores its load.
        double z = boat.getZ();
        for (int i = 1; i <= 60; i++) {
            boat.setPos(start.x, start.y, z + i * 0.4);
            BoatSystem.tick(player);
        }
        helper.assertValueEqual(BoatSystem.corrections(player), 1, "corrections when cheating");
        helper.assertTrue(boat.getZ() < z + 60 * 0.4 - 5, "put back by a second");
        boat.setPos(start);
        helper.succeed();
    }
}
