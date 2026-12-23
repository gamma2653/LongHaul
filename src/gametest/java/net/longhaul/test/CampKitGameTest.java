package net.longhaul.test;

import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.longhaul.LongHaul;
import net.longhaul.camp.SafeCamps;
import net.longhaul.data.Settings;
import net.longhaul.item.ModItems;
import net.longhaul.kit.CampKits;
import net.longhaul.road.Outposts;
import net.longhaul.road.Outposts.Outpost;
import net.longhaul.road.Route;
import net.longhaul.works.BuiltBlocks;
import net.longhaul.works.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractBedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** The camp kit: one item out, one item back, and nobody's camp but the owner's. */
public class CampKitGameTest {
    private static final BlockPos FIRE = new BlockPos(4, 2, 1);
    /** Fire, table, bedroll twice, four sides, two ridges and the back. */
    private static final int PIECES = 11;

    /** A stone floor with nothing on it, and no records left over from an earlier run in the same world. */
    private static void pad(GameTestHelper helper) {
        BuiltBlocks built = BuiltBlocks.get(helper.getLevel().getServer());
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(-6, -5, -6), new BlockPos(14, 10, 14))) {
            built.remove(helper.absolutePos(pos));
        }
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                helper.setBlock(x, 1, z, Blocks.STONE);
            }
        }
    }

    /** Stands before the fire's place, looking across the pad. */
    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        player.setPos(helper.absoluteVec(new Vec3(4.5, 2, 0.1)));
        player.setYRot(ahead(helper).toYRot());
        return player;
    }

    private static Direction ahead(GameTestHelper helper) {
        return helper.getTestRotation().rotate(Direction.SOUTH);
    }

    private static InteractionResult pitch(GameTestHelper helper, ServerPlayer player, ItemStack kit) {
        BlockPos on = helper.absolutePos(FIRE.below());
        player.setItemInHand(InteractionHand.MAIN_HAND, kit);
        return kit.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(on), Direction.UP, on, false)));
    }

    private static CampKits.Kit pitched(GameTestHelper helper, ServerPlayer player) {
        ItemStack kit = new ItemStack(ModItems.CAMP_KIT);
        helper.assertTrue(pitch(helper, player, kit).consumesAction(), "pitched");
        helper.assertTrue(kit.isEmpty(), "the item is used up");
        CampKits.Kit pitched = CampKits.get(helper.getLevel()).at(helper.absolutePos(FIRE));
        helper.assertTrue(pitched != null, "on record");
        return pitched;
    }

    private static InteractionResult sneakUse(ServerPlayer player, BlockPos pos) {
        player.setShiftKeyDown(true);
        InteractionResult result = UseBlockCallback.EVENT.invoker().interact(player, player.level(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
        player.setShiftKeyDown(false);
        return result;
    }

    /** What the game asks before a player's block breaks. Mock players have no connection to break one with. */
    private static void breakBlock(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.level();
        if (PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(level, player, pos, level.getBlockState(pos), level.getBlockEntity(pos))) {
            level.destroyBlock(pos, true, player);
        }
    }

    private static List<ItemStack> dropped(GameTestHelper helper) {
        AABB around = new AABB(helper.absolutePos(new BlockPos(4, 3, 4))).inflate(7);
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, around).stream().map(ItemEntity::getItem).toList();
    }

    private static int kits(GameTestHelper helper, ServerPlayer player) {
        return player.getInventory().countItem(ModItems.CAMP_KIT)
                + dropped(helper).stream().filter(s -> s.is(ModItems.CAMP_KIT)).mapToInt(ItemStack::getCount).sum();
    }

    private static long standing(ServerLevel level, CampKits.Kit kit) {
        return kit.pieces().stream().filter(p -> ModBlocks.isKitPiece(level.getBlockState(p))).count();
    }

    private static BlockPos piece(ServerLevel level, CampKits.Kit kit, Block block) {
        return kit.pieces().stream().filter(p -> level.getBlockState(p).is(block)).findFirst().orElseThrow();
    }

    private static List<BlockState> snapshot(GameTestHelper helper) {
        List<BlockState> states = new ArrayList<>();
        BlockPos.betweenClosed(BlockPos.ZERO, new BlockPos(7, 7, 7)).forEach(p -> states.add(helper.getBlockState(p)));
        return states;
    }

    private static void refused(GameTestHelper helper, ServerPlayer player, String why) {
        List<BlockState> before = snapshot(helper);
        ItemStack kit = new ItemStack(ModItems.CAMP_KIT);
        helper.assertFalse(pitch(helper, player, kit).consumesAction(), why);
        helper.assertValueEqual(kit.getCount(), 1, "kit kept: " + why);
        helper.assertTrue(before.equals(snapshot(helper)), "nothing changed: " + why);
    }

    @GameTest
    public void unfoldsIntoACampAndBack(GameTestHelper helper) {
        pad(helper);
        ServerLevel level = helper.getLevel();
        ServerPlayer player = player(helper);
        CampKits.Kit kit = pitched(helper, player);
        helper.assertValueEqual(kit.pieces().size(), PIECES, "pieces");
        helper.assertValueEqual(standing(level, kit), (long) PIECES, "all standing");
        helper.assertValueEqual(kit.pieces().stream().filter(p -> level.getBlockState(p).is(ModBlocks.KIT_BEDROLL)).count(), 2L, "both halves of the bedroll");
        BlockPos fire = helper.absolutePos(FIRE);
        helper.assertTrue(CampfireBlock.isLitCampfire(level.getBlockState(fire)), "the fire is lit");
        helper.assertTrue(SafeCamps.at(level, fire) == null, "and keeps nothing away");

        helper.assertTrue(level.getBlockEntity(fire) instanceof CampfireBlockEntity cooking
                && cooking.placeFood(level, player, new ItemStack(Items.BEEF)), "it cooks");

        BlockPos table = piece(level, kit, ModBlocks.KIT_CRAFTING_TABLE);
        player.setPos(Vec3.atBottomCenterOf(table).add(0, 1, 0));
        var menu = level.getBlockState(table).getMenuProvider(level, table).createMenu(1, player.getInventory(), player);
        helper.assertTrue(menu instanceof CraftingMenu && menu.stillValid(player), "the table's screen stays open");

        helper.assertTrue(sneakUse(player, table).consumesAction(), "packed");
        helper.assertFalse(menu.stillValid(player), "and closes with the table");
        helper.assertValueEqual(standing(level, kit), 0L, "nothing left standing");
        helper.assertValueEqual(player.getInventory().countItem(ModItems.CAMP_KIT), 1, "kit in the inventory");
        helper.assertValueEqual(kits(helper, player), 1, "and only one");
        helper.assertValueEqual(dropped(helper).stream().filter(s -> s.is(Items.BEEF)).count(), 1L, "the food is dropped");
        helper.assertValueEqual(dropped(helper).size(), 1, "and nothing else");
        helper.assertTrue(CampKits.get(level).at(fire) == null, "off the record");
        helper.succeed();
    }

    @GameTest
    public void theBedrollIsAPlaceToWakeUp(GameTestHelper helper) {
        pad(helper);
        ServerLevel level = helper.getLevel();
        ServerPlayer player = player(helper);
        CampKits.Kit kit = pitched(helper, player);
        BlockPos bed = piece(level, kit, ModBlocks.KIT_BEDROLL);
        BlockPos head = bed.relative(kit.facing());
        helper.assertTrue(level.getBlockState(bed).getBlock() instanceof AbstractBedBlock block
                && block.getBedRule(level, head).canSetSpawn(level), "sets the respawn point");
        helper.assertFalse(level.getBlockState(head.above()).isSuffocating(level, head.above()), "room to lie down");
        Vec3 up = AbstractBedBlock.findStandUpPosition(EntityTypes.PLAYER, level, head, kit.facing(), 0).orElse(null);
        helper.assertTrue(up != null, "somewhere to get up to");
        helper.assertFalse(level.getBlockState(BlockPos.containing(up)).is(ModBlocks.KIT_CAMPFIRE), "not into the fire");
        helper.succeed();
    }

    @GameTest
    public void tenNightsCostNothing(GameTestHelper helper) {
        pad(helper);
        ServerPlayer player = player(helper);
        ItemStack kit = new ItemStack(ModItems.CAMP_KIT);
        kit.set(DataComponents.CUSTOM_NAME, Component.literal("Home"));
        player.setItemInHand(InteractionHand.MAIN_HAND, kit);
        for (int i = 0; i < 10; i++) {
            helper.assertTrue(pitch(helper, player, player.getMainHandItem()).consumesAction(), "pitched " + i);
            helper.assertTrue(player.getInventory().isEmpty(), "used up " + i);
            // Both ways of packing up.
            if (i % 2 == 0) {
                sneakUse(player, helper.absolutePos(FIRE));
            } else {
                breakBlock(player, helper.absolutePos(FIRE));
            }
            helper.assertValueEqual(player.getMainHandItem().getHoverName().getString(), "Home", "the same kit " + i);
        }
        helper.assertValueEqual(kits(helper, player), 1, "kits");
        helper.assertTrue(dropped(helper).isEmpty(), "nothing dropped");
        helper.succeed();
    }

    @GameTest
    public void aFullPackLeavesTheKitOnTheGround(GameTestHelper helper) {
        pad(helper);
        ServerPlayer player = player(helper);
        pitched(helper, player);
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            player.getInventory().setItem(i, new ItemStack(Items.DIAMOND_SWORD));
        }
        sneakUse(player, helper.absolutePos(FIRE));
        helper.assertValueEqual(player.getInventory().countItem(ModItems.CAMP_KIT), 0, "no room");
        helper.assertValueEqual(kits(helper, player), 1, "so it lies there");
        helper.succeed();
    }

    @GameTest
    public void needsRoom(GameTestHelper helper) {
        pad(helper);
        ServerPlayer player = player(helper);
        BlockPos inTheTent = FIRE.offset(1, 0, 3);
        helper.setBlock(inTheTent, Blocks.OAK_PLANKS);
        helper.setBlock(inTheTent.above(), Blocks.OAK_PLANKS);
        refused(helper, player, "something in the way");
        helper.setBlock(inTheTent.above(), Blocks.AIR);
        helper.setBlock(inTheTent, Blocks.WATER);
        refused(helper, player, "water");
        helper.setBlock(inTheTent, Blocks.AIR);

        helper.setBlock(inTheTent.below(), Blocks.AIR);
        helper.setBlock(inTheTent.below(2), Blocks.AIR);
        refused(helper, player, "a hole");
        helper.setBlock(inTheTent.below(2), Blocks.STONE);
        CampKits.Kit kit = pitched(helper, player);
        helper.assertValueEqual(standing(helper.getLevel(), kit), (long) PIECES, "a dip of one block will do");
        sneakUse(player, helper.absolutePos(FIRE));
        helper.setBlock(inTheTent.below(), Blocks.STONE);

        var cow = helper.spawnWithNoFreeWill(EntityTypes.COW, FIRE.offset(0, 0, 3));
        refused(helper, player, "somebody standing there");
        cow.discard();
        pitched(helper, player);
        helper.succeed();
    }

    @GameTest
    public void keepsItsDistance(GameTestHelper helper) {
        pad(helper);
        ServerLevel level = helper.getLevel();
        ServerPlayer player = player(helper);
        BuiltBlocks built = BuiltBlocks.get(level.getServer());
        BlockPos wall = helper.absolutePos(FIRE.offset(-4, 0, 0));
        level.setBlockAndUpdate(wall, Blocks.OAK_PLANKS.defaultBlockState());
        built.add(player(helper), wall, false);
        refused(helper, player, "next to somebody's wall");
        built.add(player, wall, false);
        pitched(helper, player);
        sneakUse(player, helper.absolutePos(FIRE));
        built.remove(wall);
        helper.succeed();
    }

    /** The camp's middle is off the pad: being on the edge of its layout is enough. */
    @GameTest
    public void keepersCampsAreTaken(GameTestHelper helper) throws ReflectiveOperationException {
        pad(helper);
        ServerPlayer player = player(helper);
        Outposts outposts = Outposts.get(helper.getLevel().getServer());
        Outpost camp = outposts.addWayside("Test Camp", "Nobody", helper.absolutePos(FIRE.offset(7, 0, 7)));
        var built = Outpost.class.getDeclaredField("built");
        built.setAccessible(true);
        try {
            built.set(camp, true);
            reindex(helper, outposts);
            refused(helper, player, "in a keeper's camp");
        } finally {
            built.set(camp, false);
            outposts.all().remove(camp);
            reindex(helper, outposts);
        }
        pitched(helper, player);
        helper.succeed();
    }

    /** Adding an outpost makes the camps be looked up afresh. This one is far away and goes again at once. */
    private static void reindex(GameTestHelper helper, Outposts outposts) {
        outposts.all().remove(outposts.add("", "village.longhaul.0", helper.absolutePos(new BlockPos(20000, 2, 20000)), Route.NONE));
    }

    @GameTest
    public void onlyTheOwnerTakesItDown(GameTestHelper helper) {
        pad(helper);
        ServerLevel level = helper.getLevel();
        ServerPlayer owner = player(helper);
        ServerPlayer other = player(helper);
        CampKits.Kit kit = pitched(helper, owner);
        for (BlockPos pos : kit.pieces()) {
            breakBlock(other, pos);
            sneakUse(other, pos);
        }
        helper.assertValueEqual(standing(level, kit), (long) PIECES, "still standing");
        helper.assertValueEqual(kits(helper, other), 0, "and nothing for the visitor");

        ServerPlayer admin = (ServerPlayer) helper.makeMockServerPlayer(GameType.CREATIVE);
        breakBlock(admin, kit.pieces().getFirst());
        helper.assertValueEqual(standing(level, kit), 0L, "creative players can remove it");
        helper.assertValueEqual(kits(helper, owner), 1, "leaving the kit for its owner");
        helper.succeed();
    }

    @GameTest
    public void whateverHappensThereIsOneKit(GameTestHelper helper) {
        pad(helper);
        ServerLevel level = helper.getLevel();
        ServerPlayer player = player(helper);
        CampKits.Kit kit = pitched(helper, player);
        Vec3 middle = Vec3.atCenterOf(helper.absolutePos(FIRE.offset(0, 1, 2)));
        level.explode(null, middle.x, middle.y, middle.z, 4, Level.ExplosionInteraction.TNT);
        helper.assertValueEqual(standing(level, kit), (long) PIECES, "stands up to an explosion");
        for (BlockPos pos : kit.pieces()) {
            helper.assertValueEqual(level.getBlockState(pos).getPistonPushReaction(), net.minecraft.world.level.material.PushReaction.IMMOVEABLE, "pistons");
        }

        // Gone by other means, with drops asked for.
        level.destroyBlock(piece(level, kit, ModBlocks.KIT_BEDROLL), true);
        level.destroyBlock(piece(level, kit, ModBlocks.KIT_CRAFTING_TABLE), true);
        level.destroyBlock(piece(level, kit, ModBlocks.KIT_CANVAS_SLAB), true);
        helper.assertTrue(dropped(helper).stream().noneMatch(s -> !s.is(Items.STONE) && !s.is(Items.COBBLESTONE)), "pieces drop nothing");
        sneakUse(player, helper.absolutePos(FIRE));
        helper.assertValueEqual(player.getInventory().countItem(ModItems.CAMP_KIT), 1, "what is left packs into a whole kit");
        helper.assertValueEqual(kits(helper, player), 1, "one kit");
        helper.assertValueEqual(standing(level, kit), 0L, "all of it");
        player.getInventory().clearContent();

        pad(helper);
        CampKits.Kit second = pitched(helper, player);
        second.pieces().forEach(pos -> level.removeBlock(pos, false));
        helper.assertValueEqual(kits(helper, player), 1, "with every piece gone, the kit itself is left");
        helper.assertTrue(CampKits.get(level).at(helper.absolutePos(FIRE)) == null, "and off the record");
        helper.succeed();
    }

    @GameTest
    public void isNotABuilding(GameTestHelper helper) {
        pad(helper);
        ServerPlayer player = player(helper);
        Outposts outposts = Outposts.get(helper.getLevel().getServer());
        Outpost land = outposts.add("", "village.longhaul.0", helper.absolutePos(FIRE), Route.NONE);
        BuiltBlocks built = BuiltBlocks.get(helper.getLevel().getServer());
        int limit = Settings.server().config().territory().blocks(0);
        for (int i = 0; i < limit; i++) {
            built.add(player, land.pos().above(30 + i), false);
        }
        CampKits.Kit kit = pitched(helper, player);
        helper.assertValueEqual(built.countIn(player, land), limit, "allowance as it was, and used up");
        helper.assertTrue(kit.pieces().stream().allMatch(pos -> built.at(pos) == null), "no piece on record as built");
        for (int i = 0; i < limit; i++) {
            built.remove(land.pos().above(30 + i));
        }
        outposts.all().remove(land);
        helper.succeed();
    }

    @GameTest
    public void isRemembered(GameTestHelper helper) {
        pad(helper);
        ServerPlayer player = player(helper);
        CampKits.Kit kit = pitched(helper, player);
        var ops = RegistryOps.create(JsonOps.INSTANCE, helper.getLevel().registryAccess());
        var saved = CampKits.CODEC.encodeStart(ops, CampKits.get(helper.getLevel())).getOrThrow();
        CampKits loaded = CampKits.CODEC.parse(ops, saved).getOrThrow();
        for (BlockPos pos : kit.pieces()) {
            CampKits.Kit read = loaded.at(pos);
            helper.assertTrue(read != null, "every piece leads to its kit");
            helper.assertValueEqual(read.owner(), kit.owner(), "owner");
            helper.assertValueEqual(read.name(), kit.name(), "name");
            helper.assertValueEqual(read.facing(), kit.facing(), "facing");
            helper.assertValueEqual(read.pieces(), kit.pieces(), "pieces");
            helper.assertTrue(ItemStack.matches(read.item(), kit.item()), "item");
        }
        helper.succeed();
    }

    @GameTest
    public void isMadeAndWeighed(GameTestHelper helper) {
        var key = ResourceKey.create(Registries.RECIPE, LongHaul.id("camp_kit"));
        helper.assertTrue(helper.getLevel().getServer().getRecipeManager().byKey(key).isPresent(), "recipe");
        helper.assertTrue(helper.getLevel().getServer().getAdvancements().get(LongHaul.id("recipes/camp_kit")) != null, "unlocks");
        helper.assertValueEqual(Settings.server().weights().weigh(new ItemStack(ModItems.CAMP_KIT)), 40F, "weight");
        helper.succeed();
    }
}
