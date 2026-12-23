package net.longhaul.test;

import com.mojang.serialization.JsonOps;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.longhaul.camp.CampLayout;
import net.longhaul.camp.CampWorks;
import net.longhaul.camp.CampWorks.Station;
import net.longhaul.camp.Land;
import net.longhaul.camp.Lands;
import net.longhaul.camp.Meals;
import net.longhaul.camp.Names;
import net.longhaul.config.LongHaulConfig;
import net.longhaul.data.Settings;
import net.longhaul.road.Deliveries;
import net.longhaul.road.OutpostSystem;
import net.longhaul.road.Outposts;
import net.longhaul.road.Outposts.Outpost;
import net.longhaul.road.Route;
import net.longhaul.road.Stop;
import net.longhaul.works.BuiltBlocks;
import net.longhaul.works.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Workstations and stew in camps. The camps stand far from the other tests, which would not like the firelight. */
public class CampWorksGameTest {
    private static final int LONG_AFTER = 6001;
    private static final int PAD = 12;

    private static ServerPlayer player(GameTestHelper helper, BlockPos at) {
        ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        player.setPos(Vec3.atBottomCenterOf(at));
        return player;
    }

    private static Outposts outposts(GameTestHelper helper) {
        return Outposts.get(helper.getLevel().getServer());
    }

    /** Open, level grass nobody has used. The test world is kept between runs, so this goes by how many outposts there are. */
    private static BlockPos pad(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos centre = new BlockPos(5000 + 80 * outposts(helper).all().size(), 150, 5000);
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                level.setChunkForced((centre.getX() >> 4) + x, (centre.getZ() >> 4) + z, true);
                level.getChunk((centre.getX() >> 4) + x, (centre.getZ() >> 4) + z);
            }
        }
        for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-PAD, -1, -PAD), centre.offset(PAD, -1, PAD))) {
            level.setBlockAndUpdate(pos, Blocks.GRASS_BLOCK.defaultBlockState());
        }
        return centre;
    }

    /** A camp as a world from before there were workstations has it saved. */
    static Outpost oldCamp(GameTestHelper helper, BlockPos at, int stage) {
        Outposts outposts = outposts(helper);
        String json = "{\"id\": %d, \"name\": \"Test\", \"person\": \"Tester\", \"land\": \"default\", \"built\": true, \"stage\": %d, \"deliveries\": %d, \"pos\": [%d, %d, %d]}"
                .formatted(outposts.all().size(), stage, List.of(0, 1, 3, 6).get(stage), at.getX(), at.getY(), at.getZ());
        Outpost camp = Outpost.CODEC.parse(JsonOps.INSTANCE, com.google.gson.JsonParser.parseString(json)).getOrThrow();
        helper.assertTrue(camp.works().isEmpty() && camp.beds().isEmpty(), "nothing is known about it");
        outposts.all().add(camp);
        outposts.changed();
        return camp;
    }

    private static void keep(GameTestHelper helper, Outpost camp, long later) {
        OutpostSystem.keepWorks(helper.getLevel(), outposts(helper), camp, helper.getLevel().getGameTime() + later);
    }

    private static void assertStations(GameTestHelper helper, Outpost camp, int stage) {
        for (Station station : Station.values()) {
            helper.assertValueEqual(CampWorks.has(camp, station), station.stage() <= stage, station + " at stage " + stage);
            if (CampWorks.has(camp, station)) {
                BlockPos at = camp.works().get(station.kind());
                helper.assertTrue(station.stands(helper.getLevel().getBlockState(at)), station + " stands at " + at);
                helper.assertTrue(Math.hypot(at.getX() - camp.pos().getX(), at.getZ() - camp.pos().getZ()) <= 9.5, station + " is near the keeper");
            }
        }
    }

    /** Where the layout has a station. These camps aren't turned. */
    private static BlockPos spot(GameTestHelper helper, Outpost camp, Station station) {
        long seed = Names.seed(helper.getLevel().getSeed(), camp.pos().getX(), camp.pos().getZ());
        return CampLayout.of(Lands.byId("default").look(), seed).stream().filter(p -> p.kind().equals(station.kind()))
                .map(p -> camp.pos().offset(p.parts().getFirst().at())).findFirst().orElseThrow();
    }

    @GameTest
    public void everyLayoutHasRoomForEveryStation(GameTestHelper helper) {
        Set<BlockPos> front = new HashSet<>(CampLayout.DECOR);
        front.addAll(List.of(BlockPos.ZERO, new BlockPos(0, 0, 1), new BlockPos(0, 0, 2)));
        for (int x = 3; x <= 7; x++) {
            front.add(new BlockPos(x, 0, 1));
            front.add(new BlockPos(-x, 0, 1));
        }
        for (Land land : Settings.server().lands()) {
            for (long seed = 0; seed < 200; seed++) {
                String where = land.id() + "/" + seed;
                List<CampLayout.Prop> props = CampLayout.of(land.look(), seed * 7919);
                Set<BlockPos> cells = new HashSet<>(front);
                for (CampLayout.Prop prop : props) {
                    for (CampLayout.Part part : prop.parts()) {
                        BlockPos at = part.at();
                        helper.assertTrue(cells.add(at), where + ": two things at " + at + ", one a " + prop.kind());
                        helper.assertTrue(at.getY() >= 0 && Math.abs(at.getX()) <= CampLayout.RADIUS && Math.abs(at.getZ()) <= CampLayout.RADIUS
                                && Math.abs(at.getX()) + Math.abs(at.getZ()) <= 12, where + ": " + prop.kind() + " off the ground at " + at);
                    }
                }
                for (Station station : Station.values()) {
                    List<CampLayout.Prop> found = props.stream().filter(p -> p.kind().equals(station.kind())).toList();
                    helper.assertValueEqual(found.size(), 1, where + ": " + station);
                    helper.assertValueEqual(found.getFirst().stage(), station.stage(), where + ": stage of " + station);
                    helper.assertTrue(station.stands(found.getFirst().parts().getFirst().state()), where + ": " + station + " is what it says");
                }
            }
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 400)
    public void oldCampsGetWhatTheyHaveGrownInto(GameTestHelper helper) {
        BlockPos at = pad(helper);
        Outpost camp = oldCamp(helper, at, 2);
        helper.succeedWhen(() -> {
            OutpostSystem.tend(helper.getLevel(), outposts(helper), camp);
            helper.assertTrue(camp.keeper() != null, "looked after");
            assertStations(helper, camp, 2);
            Outpost read = Outpost.CODEC.encodeStart(JsonOps.INSTANCE, camp).flatMap(j -> Outpost.CODEC.parse(JsonOps.INSTANCE, j)).getOrThrow();
            helper.assertValueEqual(read.works(), camp.works(), "works after saving");
            BlockPos garden = camp.works().get(Station.GARDEN.kind());
            for (Direction side : Direction.Plane.HORIZONTAL) {
                helper.assertTrue(helper.getLevel().getBlockState(garden.relative(side)).is(Blocks.FARMLAND), "soil around the water");
            }
        });
    }

    @GameTest
    public void troddenPathsWillDo(GameTestHelper helper) {
        BlockPos at = pad(helper);
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-PAD, -1, -PAD), at.offset(PAD, -1, PAD))) {
            helper.getLevel().setBlockAndUpdate(pos, Blocks.DIRT_PATH.defaultBlockState());
        }
        Outpost camp = oldCamp(helper, at, 3);
        keep(helper, camp, 0);
        assertStations(helper, camp, 3);
        helper.assertValueEqual(camp.works().get("table"), spot(helper, camp, Station.TABLE), "place of the table");
        helper.succeed();
    }

    @GameTest
    public void whatPlayersBuiltStaysAsItIs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Outpost camp = oldCamp(helper, pad(helper), 1);
        ServerPlayer player = player(helper, camp.pos());
        BlockPos table = spot(helper, camp, Station.TABLE);
        BlockPos furnace = spot(helper, camp, Station.FURNACE);
        BlockPos smoker = spot(helper, camp, Station.SMOKER);
        BlockPos garden = spot(helper, camp, Station.GARDEN).east();
        // A wall nobody wrote down, a furnace of one's own, a floor, and a chest in the vegetables.
        level.setBlockAndUpdate(table, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(furnace, Blocks.FURNACE.defaultBlockState());
        BuiltBlocks.get(level.getServer()).add(player, furnace, false);
        level.setBlockAndUpdate(smoker.below(), Blocks.OAK_PLANKS.defaultBlockState());
        BuiltBlocks.get(level.getServer()).add(player, smoker.below(), false);
        level.setBlockAndUpdate(garden, Blocks.CHEST.defaultBlockState());

        keep(helper, camp, 0);
        assertStations(helper, camp, 1);
        for (Map.Entry<BlockPos, Block> own : Map.of(table, Blocks.STONE, furnace, Blocks.FURNACE, smoker.below(), Blocks.OAK_PLANKS, garden, Blocks.CHEST).entrySet()) {
            helper.assertTrue(level.getBlockState(own.getKey()).is(own.getValue()), own.getValue() + " is still there");
            helper.assertFalse(camp.works().containsValue(own.getKey()), "and still somebody's");
            helper.assertTrue(level.getBlockState(own.getKey().above()).isAir(),
                    own.getValue() + " with nothing on top, but has " + level.getBlockState(own.getKey().above()) + ", works " + camp.works() + " around " + camp.pos());
        }
        helper.succeed();
    }

    /** Things on all sides of a wall don't make its top level ground. */
    @GameTest
    public void stationsStayOffWallsBetweenThings(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Outpost camp = oldCamp(helper, pad(helper), 0);
        ServerPlayer player = player(helper, camp.pos());
        BlockPos table = spot(helper, camp, Station.TABLE);
        level.setBlockAndUpdate(table, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(table.east(), Blocks.SMOKER.defaultBlockState());
        level.setBlockAndUpdate(table.west(), Blocks.SMOKER.defaultBlockState());
        level.setBlockAndUpdate(table.south(), Blocks.OAK_PLANKS.defaultBlockState());
        BuiltBlocks.get(level.getServer()).add(player, table.south(), false);
        keep(helper, camp, 0);
        assertStations(helper, camp, 0);
        helper.assertTrue(level.getBlockState(table.above()).isAir(), "nothing on the wall");
        helper.succeed();
    }

    @GameTest
    public void campsWithoutRoomGoWithout(GameTestHelper helper) {
        BlockPos at = pad(helper);
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-PAD, 0, -PAD), at.offset(PAD, 3, PAD))) {
            helper.getLevel().setBlockAndUpdate(pos, Blocks.GLASS.defaultBlockState());
        }
        Outpost camp = oldCamp(helper, at, 3);
        keep(helper, camp, 0);
        helper.assertTrue(camp.works().isEmpty(), "no room");
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-PAD, 0, -PAD), at.offset(PAD, 3, PAD))) {
            helper.assertTrue(helper.getLevel().getBlockState(pos).is(Blocks.GLASS), "glass is still at " + pos);
        }
        helper.succeed();
    }

    @GameTest
    public void lostStationsComeBack(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Outpost camp = oldCamp(helper, pad(helper), 1);
        keep(helper, camp, 0);
        Map<String, BlockPos> before = camp.works();
        BlockPos furnace = before.get("furnace");
        BlockPos garden = before.get("garden");
        BlockPos table = before.get("table");
        level.setBlockAndUpdate(furnace, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(garden, level.getBlockState(garden).getBlock().defaultBlockState());
        level.setBlockAndUpdate(table, Blocks.STONE.defaultBlockState());
        keep(helper, camp, 0);
        keep(helper, camp, LONG_AFTER - 100);
        helper.assertTrue(level.getBlockState(furnace).isAir(), "not at once");
        keep(helper, camp, LONG_AFTER);
        assertStations(helper, camp, 1);
        helper.assertValueEqual(camp.works().get("furnace"), furnace, "place of the furnace");
        helper.assertValueEqual(camp.works().get("garden"), garden, "place of the garden");
        helper.assertTrue(level.getBlockState(table).is(Blocks.STONE) && !camp.works().get("table").equals(table), "the table makes way");
        helper.succeed();
    }

    @GameTest
    public void aTrampledGardenIsDugOver(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Outpost camp = oldCamp(helper, pad(helper), 1);
        keep(helper, camp, 0);
        BlockPos garden = camp.works().get("garden");
        Block crop = level.getBlockState(garden.north().above()).getBlock();
        // One side trodden down, one blown away, one picked, and one that somebody put a chest on.
        level.setBlockAndUpdate(garden.north().above(), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(garden.north(), Blocks.DIRT.defaultBlockState());
        level.setBlockAndUpdate(garden.east().above(), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(garden.east(), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(garden.south().above(), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(garden.west().above(), Blocks.CHEST.defaultBlockState());
        level.setBlockAndUpdate(garden.west(), Blocks.DIRT.defaultBlockState());
        keep(helper, camp, 0);
        keep(helper, camp, LONG_AFTER - 100);
        helper.assertTrue(level.getBlockState(garden.north()).is(Blocks.DIRT), "not at once");
        keep(helper, camp, LONG_AFTER);
        for (Direction side : List.of(Direction.NORTH, Direction.EAST)) {
            helper.assertTrue(level.getBlockState(garden.relative(side)).is(Blocks.FARMLAND), "soil again, " + side);
            helper.assertTrue(level.getBlockState(garden.relative(side).above()).is(crop), "planted again, " + side);
        }
        helper.assertTrue(level.getBlockState(garden.south().above()).isAir(), "what was picked stays picked");
        helper.assertTrue(level.getBlockState(garden.west().above()).is(Blocks.CHEST), "the chest stays");
        helper.assertFalse(CampWorks.isTrampled(level, garden), "nothing left to do");
        helper.assertValueEqual(camp.works().get("garden"), garden, "place of the garden");
        helper.succeed();
    }

    @GameTest
    public void stationsAreForEverybody(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Outpost camp = oldCamp(helper, pad(helper), 3);
        keep(helper, camp, 0);
        ServerPlayer player = player(helper, camp.pos());
        for (BlockPos at : camp.works().values()) {
            helper.assertFalse(mayBreak(level, player, at), "broke the block at " + at);
        }
        BlockPos soil = camp.works().get("garden").north();
        helper.assertFalse(mayBreak(level, player, soil), "the soil stays");
        helper.assertTrue(mayBreak(level, player, soil.above()), "the crops are for picking");
        helper.assertTrue(mayBreak(level, player, soil.below()), "and the ground isn't part of it");
        helper.assertTrue(mayBreak(level, (ServerPlayer) helper.makeMockServerPlayer(GameType.CREATIVE), soil), "creative players may");
        helper.succeed();
    }

    private static boolean mayBreak(ServerLevel level, ServerPlayer player, BlockPos at) {
        return PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(level, player, at, level.getBlockState(at), level.getBlockEntity(at));
    }

    @GameTest(maxTicks = 400)
    public void promotingGrowsACampOnce(GameTestHelper helper) {
        Outposts outposts = outposts(helper);
        Outpost camp = oldCamp(helper, pad(helper), 0);
        int[] stage = {0};
        helper.succeedWhen(() -> {
            OutpostSystem.tend(helper.getLevel(), outposts, camp);
            helper.assertTrue(camp.keeper() != null, "looked after");
            assertStations(helper, camp, stage[0]);
            while (stage[0] < 3) {
                helper.assertTrue(outposts.promote(camp), "there is more to come after " + stage[0]);
                OutpostSystem.tend(helper.getLevel(), outposts, camp);
                helper.assertValueEqual(camp.stage(), ++stage[0], "stage");
                assertStations(helper, camp, stage[0]);
            }
            helper.assertFalse(outposts.promote(camp), "no further");
        });
    }

    @GameTest
    public void villagesAreNotPromoted(GameTestHelper helper) {
        BlockPos at = new BlockPos(5000 + 80 * outposts(helper).all().size(), 150, 5000);
        helper.assertFalse(outposts(helper).promote(outposts(helper).add("", "village.longhaul.0", at, Route.NONE)), "not a camp");
        helper.succeed();
    }

    @GameTest
    public void stewFeedsTheHungryOnceADay(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Outpost camp = oldCamp(helper, pad(helper), 0);
        keep(helper, camp, 0);
        LongHaulConfig.Camps rules = Settings.server().config().camps();
        BlockPos pot = camp.works().get("stew");
        ServerPlayer player = player(helper, camp.pos());

        use(level, player, pot);
        helper.assertValueEqual(Meals.eaten(player, camp.id), 0, "bowls for somebody who isn't hungry");
        for (int i = 0; i < rules.stewPerDay() + 1; i++) {
            player.getFoodData().setFoodLevel(4);
            use(level, player, pot);
            helper.assertValueEqual(player.getFoodData().getFoodLevel(), i < rules.stewPerDay() ? 4 + rules.stewFood() : 4, "hunger after bowl " + i);
        }
        ServerPlayer other = player(helper, camp.pos());
        other.getFoodData().setFoodLevel(4);
        use(level, other, pot);
        helper.assertValueEqual(other.getFoodData().getFoodLevel(), 4 + rules.stewFood(), "hunger of the next one");

        BlockPos lonely = camp.pos().offset(0, 0, 40);
        level.setBlockAndUpdate(lonely, ModBlocks.STEW_POT.defaultBlockState());
        ServerPlayer third = player(helper, lonely);
        third.getFoodData().setFoodLevel(4);
        use(level, third, lonely);
        helper.assertValueEqual(third.getFoodData().getFoodLevel(), 4, "hunger at a pot without a keeper");
        helper.succeed();
    }

    private static void use(ServerLevel level, ServerPlayer player, BlockPos pot) {
        level.getBlockState(pot).useWithoutItem(level, player, new BlockHitResult(Vec3.atCenterOf(pot), Direction.UP, pot, false));
    }

    @GameTest
    public void marenPacksAMealThatFitsInTheHand(GameTestHelper helper) {
        Stop stop = Settings.server().road().get(1);
        ServerPlayer player = player(helper, helper.absolutePos(new BlockPos(4, 2, 4)));
        stop.gifts().forEach(g -> player.getInventory().add(Deliveries.stack(g)));
        int food = 0;
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            var stack = player.getInventory().getItem(slot);
            helper.assertTrue(stack.isEmpty() || slot < Inventory.getSelectionSize(), "slot " + slot + " should be free for the load");
            food += stack.has(net.minecraft.core.component.DataComponents.FOOD) ? 1 : 0;
        }
        helper.assertTrue(food >= 3, "more than bread");
        helper.succeed();
    }
}
