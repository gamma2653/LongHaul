package net.longhaul.test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.longhaul.data.Settings;
import net.longhaul.item.ModItems;
import net.longhaul.keeper.KeeperStore;
import net.longhaul.keeper.Request;
import net.longhaul.keeper.Request.Kind;
import net.longhaul.keeper.Requests;
import net.longhaul.keeper.Requests.Progress;
import net.longhaul.road.Journey;
import net.longhaul.road.OutpostSystem;
import net.longhaul.road.Outposts;
import net.longhaul.road.Outposts.Outpost;
import net.longhaul.road.Parcel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** What keepers ask for. Most of these camps are only on paper: the outposts of the test world don't know them. */
public class RequestGameTest {
    private static int nextId = 1_000_000;

    private static Outpost camp(String extra, int stage, BlockPos at) {
        String json = "{\"id\": %d, \"name\": \"Test\", \"built\": true, \"stage\": %d, \"deliveries\": %d, \"pos\": [%d, %d, %d], %s}"
                .formatted(nextId++, stage, List.of(0, 1, 3, 6).get(stage), at.getX(), at.getY(), at.getZ(), extra);
        return Outpost.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    private static Outpost wayside(int stage, BlockPos at) {
        return camp("\"person\": \"Tester\", \"land\": \"default\"", stage, at);
    }

    private static BlockPos somewhere(int i) {
        return new BlockPos(i * 311, 70, i * -97);
    }

    /** A camp whose keeper starts with a request like this. */
    private static Outpost asking(int stage, Predicate<Request> first) {
        for (int i = 0; i < 2000; i++) {
            List<Request> asked = Requests.of(wayside(stage, somewhere(i)));
            if (!asked.isEmpty() && first.test(asked.getFirst())) {
                return wayside(stage, somewhere(i));
            }
        }
        throw new AssertionError("No keeper starts with that");
    }

    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        player.setPos(helper.absoluteVec(new Vec3(4.5, 2, 4.5)));
        return player;
    }

    private static Item wanted(Request request) {
        return request.want().tag() ? BuiltInRegistries.ITEM.getTagOrEmpty(request.tag()).iterator().next().value()
                : BuiltInRegistries.ITEM.getValue(request.want().id());
    }

    private static Item attachment(Request request) {
        return BuiltInRegistries.ITEM.getValue(request.pay().attachment().orElseThrow());
    }

    private static int count(ServerPlayer player, Item item) {
        return player.getInventory().countItem(item) + player.level().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(2),
                e -> e.getItem().is(item)).stream().mapToInt(e -> e.getItem().getCount()).sum();
    }

    /** Puts this many in a slot of the inventory. */
    private static void put(ServerPlayer player, int slot, Item item, int count) {
        player.getInventory().setItem(slot, new ItemStack(item, count));
    }

    private static Request open(ServerPlayer player, Outpost here) {
        return Requests.progress(player, here).open().orElseThrow();
    }

    @GameTest
    public void someKeepersAskAndAlwaysForTheSame(GameTestHelper helper) {
        int asking = 0;
        Set<List<Request>> different = new HashSet<>();
        for (int i = 0; i < 600; i++) {
            List<Request> asked = Requests.of(wayside(0, somewhere(i)));
            helper.assertTrue(asked.equals(Requests.of(wayside(3, somewhere(i)))), "the same, however far the camp has grown");
            if (!asked.isEmpty()) {
                asking++;
                different.add(asked);
                helper.assertValueEqual(asked.size(), Settings.server().config().keepers().requests(), "requests of a keeper");
            }
        }
        helper.assertTrue(asking > 340 && asking < 460, "about two in three ask, not " + asking + " of 600");
        helper.assertTrue(different.size() > 100, "keepers differ");
        helper.succeed();
    }

    @GameTest
    public void someKeepersDoNotAsk(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        int i = 0;
        while (!Requests.of(wayside(0, somewhere(i))).isEmpty()) {
            i++;
        }
        Outpost quiet = wayside(0, somewhere(i));
        Outpost village = camp("\"land\": \"default\"", 0, somewhere(1));
        for (Outpost here : List.of(quiet, village)) {
            helper.assertValueEqual(Requests.progress(player, here).all(), 0, "requests");
            helper.assertTrue(Requests.progress(player, here).open().isEmpty(), "nothing open");
            helper.assertTrue(Requests.handIn(player, here, 0) == null, "nothing to hand in");
        }
        helper.succeed();
    }

    @GameTest
    public void storyKeepersAskOnceTheyKnowYou(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        String second = Settings.server().road().get(2).id();
        Outpost here = camp("\"stop\": \"%s\", \"land\": \"default\"".formatted(second), 0, somewhere(3));
        Journey.START.finishStory(100).save(player);
        helper.assertTrue(Requests.progress(player, here).open().isEmpty(), "not before the delivery");
        Journey.of(player).finishStory(100).save(player);
        helper.assertTrue(Requests.progress(player, here).open().isPresent(), "after it");
        helper.succeed();
    }

    @GameTest
    public void exactlyWhatIsWantedIsTaken(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        Outpost here = asking(0, r -> !r.pay().camp() && r.count() > 10);
        Request request = open(player, here);
        Item item = wanted(request);
        put(player, 3, item, request.count() - 5);
        put(player, 9, item, 4);
        // Cargo doesn't count, not even if it looks like it.
        ItemStack parcel = new ItemStack(item);
        parcel.set(ModItems.PARCEL_DATA, new Parcel(player.getUUID(), 1, 1, false, 100));
        player.getInventory().setItem(10, parcel);
        helper.assertValueEqual(request.carried(player), request.count() - 1, "one short");
        helper.assertTrue(Requests.handIn(player, here, 0) == null, "refused");
        helper.assertValueEqual(request.carried(player), request.count() - 1, "and nothing taken");
        helper.assertValueEqual(count(player, attachment(request)), 0, "or paid");

        put(player, 9, item, 12);
        helper.assertTrue(Requests.handIn(player, here, 1) == null, "that's not the open request");
        helper.assertTrue(new Requests.Finished(request, false).equals(Requests.handIn(player, here, 0)), "handed in");
        helper.assertValueEqual(request.carried(player), 7, "left over");
        helper.assertTrue(Parcel.of(player.getInventory().getItem(10)) != null, "the parcel is still there");
        helper.assertValueEqual(count(player, attachment(request)), 1, "attachments");
        helper.assertValueEqual(count(player, Items.EMERALD), request.pay().emeralds(), "emeralds");
        helper.assertValueEqual(Journey.of(player).standingAt(here.id), request.pay().standing(), "standing");
        helper.assertValueEqual(here.stage(), 0, "stage of the camp");

        Progress next = Requests.progress(player, here);
        helper.assertValueEqual(next.done(), 1, "done");
        helper.assertFalse(next.open().orElseThrow().equals(request), "the next one is open");
        helper.assertTrue(Requests.handIn(player, here, 0) == null, "a second click does nothing");
        ServerPlayer other = player(helper);
        helper.assertTrue(open(other, here).equals(request), "everybody has their own");
        helper.succeed();
    }

    @GameTest
    public void aFullPackStillGetsPaid(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        Outpost here = asking(0, r -> !r.pay().camp());
        Request request = open(player, here);
        for (int slot = 0; slot < 36; slot++) {
            put(player, slot, Items.COBBLESTONE, 64);
        }
        put(player, 0, wanted(request), wanted(request).getDefaultMaxStackSize());
        helper.assertTrue(Requests.handIn(player, here, 0) != null, "handed in");
        helper.assertValueEqual(count(player, attachment(request)), 1, "attachments, on the ground if need be");
        helper.succeed();
    }

    @GameTest
    public void anyItemOfATagWillDo(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        Outpost here = asking(0, r -> r.id().equals("wool"));
        Request request = open(player, here);
        put(player, 0, Items.WOOL.red(), 3);
        put(player, 12, Items.WOOL.lime(), request.count() - 3);
        helper.assertTrue(Requests.handIn(player, here, 0) != null, "patchwork is fine");
        helper.assertValueEqual(request.carried(player), 0, "wool left");
        helper.succeed();
    }

    /** A camp that really stands, so that it can grow. Its land has to load first, which takes real time and not ticks. */
    @GameTest(maxTicks = 6000)
    public void upgradesRaiseTheCampOnceAndNoFurtherThanTheTop(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Outposts outposts = Outposts.get(level.getServer());
        BlockPos at = null;
        for (int i = 0; at == null; i++) {
            // Not where a run before this one built its camp.
            BlockPos pos = new BlockPos(5000 + 80 * i, 150, 9000);
            List<Request> asked = Requests.of(wayside(0, pos));
            if (!asked.isEmpty() && asked.getFirst().pay().camp() && outposts.all().stream().noneMatch(o -> o.pos().closerThan(pos, 70))) {
                at = pos;
            }
        }
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                level.setChunkForced((at.getX() >> 4) + x, (at.getZ() >> 4) + z, true);
                level.getChunk((at.getX() >> 4) + x, (at.getZ() >> 4) + z);
            }
        }
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-12, -1, -12), at.offset(12, -1, 12))) {
            level.setBlockAndUpdate(pos, Blocks.GRASS_BLOCK.defaultBlockState());
        }
        Outpost here = wayside(0, at);
        outposts.all().add(here);
        outposts.changed();
        ServerPlayer player = player(helper);
        Request request = open(player, here);
        put(player, 0, wanted(request), request.count());
        helper.assertValueEqual(Requests.handIn(player, here, 0).thanks(), request.key("thanks"), "thanks");
        helper.assertValueEqual(count(player, attachment(request)), 0, "no stand-in while the camp can grow");
        helper.succeedWhen(() -> {
            if (!level.isPositionEntityTicking(here.pos()) || !level.areEntitiesLoaded(ChunkPos.pack(here.pos()))) {
                // Ticks run as fast as they can here, and a busy machine loads land slower than it runs through them all.
                LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
            }
            OutpostSystem.tend(level, outposts, here);
            helper.assertValueEqual(here.stage(), 1, "stage");
            OutpostSystem.tend(level, outposts, here);
            helper.assertValueEqual(here.stage(), 1, "stage, looked after again");
        });
    }

    @GameTest
    public void aGrownCampPaysSomethingElse(GameTestHelper helper) {
        Outposts outposts = Outposts.get(helper.getLevel().getServer());
        ServerPlayer player = player(helper);
        Outpost here = asking(3, r -> r.pay().camp());
        Request request = open(player, here);
        put(player, 0, wanted(request), request.count());
        helper.assertFalse(outposts.canGrow(here), "as big as it gets");
        helper.assertValueEqual(Requests.handIn(player, here, 0).thanks(), request.key("thanks_grown"), "thanks that promise no growth");
        helper.assertValueEqual(count(player, attachment(request)), 1, "attachments instead");
        helper.assertValueEqual(count(player, Items.EMERALD), request.pay().emeralds(), "and emeralds");
        helper.assertValueEqual(here.stage(), 3, "stage");
        helper.succeed();
    }

    @GameTest
    public void someRequestsWaitForTheCampToGrow(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        Outpost young = null;
        for (int i = 0; young == null; i++) {
            List<Request> asked = Requests.of(wayside(0, somewhere(i)));
            young = !asked.isEmpty() && asked.getLast().stage() == 1 ? wayside(0, somewhere(i)) : null;
        }
        List<Request> asked = Requests.of(young);
        while (Requests.progress(player, young).open().isPresent()) {
            Request request = open(player, young);
            put(player, 0, wanted(request), request.count());
            helper.assertTrue(Requests.handIn(player, young, Requests.progress(player, young).done()) != null, request.id());
        }
        int now = (int) asked.stream().filter(r -> r.stage() == 0).count();
        helper.assertValueEqual(Requests.progress(player, young).done(), now, "all that a young camp asks");
        // The same place after it has grown.
        JsonObject json = Outpost.CODEC.encodeStart(JsonOps.INSTANCE, young).getOrThrow().getAsJsonObject();
        json.addProperty("stage", 1);
        Outpost grown = Outpost.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        helper.assertTrue(open(player, grown).equals(asked.get(now)), "then the next in line");
        helper.succeed();
    }

    @GameTest
    public void progressSurvivesSaving(GameTestHelper helper) {
        var ops = helper.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE);
        KeeperStore store = KeeperStore.get(helper.getLevel().getServer());
        ServerPlayer player = player(helper);
        Outpost here = asking(0, r -> true);
        Request request = open(player, here);
        put(player, 0, wanted(request), request.count());
        Requests.handIn(player, here, 0);
        KeeperStore copy = KeeperStore.CODEC.parse(ops, KeeperStore.CODEC.encodeStart(ops, store).getOrThrow()).getOrThrow();
        helper.assertTrue(copy.requests(here.id, player.getUUID()).equals(List.of(request.id())), "finished requests");

        // As it was saved before keepers asked for anything.
        String old = "{\"accounts\": {\"7/%s\": {\"day\": 3, \"bought\": {\"minecraft:fern\": 2}}}}".formatted(player.getUUID());
        KeeperStore before = KeeperStore.CODEC.parse(ops, JsonParser.parseString(old)).getOrThrow();
        helper.assertTrue(before.requests(7, player.getUUID()).isEmpty(), "nothing done yet");
        helper.assertValueEqual(before.bought(7, player.getUUID(), BuiltInRegistries.ITEM.getKey(Items.FERN), 3), 2, "the rest is there");
        helper.succeed();
    }

    @GameTest
    public void everyRequestCanBeMetAndPaid(GameTestHelper helper) {
        Set<String> lands = new HashSet<>(Settings.server().lands().stream().map(l -> l.id()).toList());
        for (Request request : Requests.all()) {
            Item item = wanted(request);
            helper.assertTrue(item != Items.AIR && request.accepts(new ItemStack(item)), request.id() + " wants something real");
            helper.assertTrue(Settings.server().isAttachment(new ItemStack(attachment(request))), request.id() + " pays with an attachment");
            helper.assertTrue(lands.containsAll(request.lands()), request.id() + " is asked somewhere");
        }
        for (Kind kind : Kind.values()) {
            helper.assertTrue(Requests.all().stream().filter(r -> r.kind() == kind).count() >= 3, "three to " + kind);
        }
        helper.succeed();
    }
}
