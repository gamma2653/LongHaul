package net.longhaul.test;

import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.longhaul.balance.Stumble;
import net.longhaul.balance.Terrain;
import net.longhaul.config.LongHaulConfig;
import net.longhaul.data.FrameStats;
import net.longhaul.data.Settings;
import net.longhaul.item.FramePower;
import net.longhaul.item.ModItems;
import net.longhaul.menu.PackMenu;
import net.longhaul.pack.PackLoad;
import net.longhaul.pack.PackSlots;
import net.longhaul.pack.PackSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public class LongHaulGameTest {
    private static ServerPlayer player(GameTestHelper helper, Item frame) {
        ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        player.setPos(helper.absoluteVec(new Vec3(4.5, 2, 4.5)));
        if (frame != null) {
            player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(frame));
        }
        return player;
    }

    private static void fillHotbar(ServerPlayer player) {
        for (int i = 0; i < 9; i++) {
            player.getInventory().setItem(i, new ItemStack(Items.DIAMOND_SWORD));
        }
    }

    private static void pack(ServerPlayer player, int layer, Item item, int count) {
        player.getInventory().setItem(PackLoad.FIRST_SLOT + layer, new ItemStack(item, count));
    }

    @GameTest
    public void dataIsLoaded(GameTestHelper helper) {
        Settings settings = Settings.server();
        helper.assertValueEqual(settings.frames().size(), 4, "frames");
        helper.assertValueEqual(settings.weights().weigh(new ItemStack(Items.STONE, 10)), 10F, "10 stone");
        helper.assertValueEqual(settings.weights().weigh(new ItemStack(Items.OAK_LOG, 10)), 6F, "10 logs (tag)");
        helper.assertValueEqual(settings.weights().weigh(new ItemStack(Items.ANVIL)), 20F, "anvil (item)");
        helper.assertValueEqual(settings.weights().weigh(new ItemStack(Items.IRON_BLOCK)), 4F, "iron block (first tag wins)");

        ItemStack box = new ItemStack(Items.SHULKER_BOX);
        float empty = settings.weights().weigh(box);
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.STONE, 64))));
        helper.assertValueEqual(settings.weights().weigh(box), empty + 64, "shulker box contents count");
        helper.succeed();
    }

    @GameTest
    public void frameHeightLimitsPickups(GameTestHelper helper) {
        ServerPlayer player = player(helper, ModItems.SACK);
        fillHotbar(player);
        for (int i = 0; i < 4; i++) {
            helper.assertTrue(player.getInventory().add(new ItemStack(Items.STONE, 64)), "stack " + i + " should fit");
        }
        ItemStack fifth = new ItemStack(Items.STONE, 64);
        helper.assertFalse(player.getInventory().add(fifth), "a sack only holds 4");
        helper.assertValueEqual(fifth.getCount(), 64, "refused items left untouched");
        helper.assertValueEqual(PackLoad.of(player).height(), 4, "height");

        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(ModItems.WOODEN_FRAME));
        helper.assertTrue(player.getInventory().add(fifth), "a wooden frame has room");
        helper.succeed();
    }

    @GameTest
    public void chestScreensRespectTheFrame(GameTestHelper helper) {
        ServerPlayer player = player(helper, ModItems.SACK);
        fillHotbar(player);
        var chest = new net.minecraft.world.SimpleContainer(27);
        for (int i = 0; i < 6; i++) {
            chest.setItem(i, new ItemStack(Items.STONE, 64));
        }
        ChestMenu menu = ChestMenu.threeRows(1, player.getInventory(), chest);
        for (int i = 0; i < 6; i++) {
            menu.quickMoveStack(player, i);
        }
        helper.assertValueEqual(PackLoad.of(player).height(), 4, "shift-clicked into the pack");
        helper.assertValueEqual(chest.countItem(Items.STONE), 128, "left in the chest");
        helper.succeed();
    }

    @GameTest
    public void overheightItemsCanBeTakenButNotAdded(GameTestHelper helper) {
        ServerPlayer player = player(helper, null);
        for (int i = 0; i < 5; i++) {
            pack(player, i, Items.STONE, 32);
        }
        PackMenu menu = new PackMenu(1, player.getInventory());
        var locked = menu.slots.get(4);
        helper.assertFalse(locked.mayPlace(new ItemStack(Items.STONE)), "locked slot takes nothing");
        helper.assertTrue(locked.mayPickup(player), "but gives back what it has");
        fillHotbar(player);
        player.getInventory().setItem(0, new ItemStack(Items.STONE, 64));
        menu.quickMoveStack(player, 27);
        helper.assertValueEqual(locked.getItem().getCount(), 32, "locked stack isn't topped up");
        helper.assertValueEqual(player.getInventory().countItem(Items.STONE), 5 * 32 + 64, "nothing lost");
        helper.succeed();
    }

    @GameTest
    public void stackSettlesInOrder(GameTestHelper helper) {
        ServerPlayer player = player(helper, ModItems.WOODEN_FRAME);
        pack(player, 1, Items.STONE, 1);
        pack(player, 5, Items.OAK_LOG, 2);
        pack(player, 20, Items.WOOL.white(), 3);
        PackSlots.settle(player.getInventory());
        helper.assertTrue(player.getInventory().getItem(9).is(Items.STONE), "bottom");
        helper.assertTrue(player.getInventory().getItem(10).is(Items.OAK_LOG), "middle");
        helper.assertValueEqual(player.getInventory().getItem(11).getCount(), 3, "top");
        helper.assertValueEqual(PackLoad.of(player).height(), 3, "height");
        helper.succeed();
    }

    @GameTest
    public void heavyLoadsSlowTheCarrier(GameTestHelper helper) {
        ServerPlayer player = player(helper, ModItems.SACK);
        double speed = player.getAttributeValue(Attributes.MOVEMENT_SPEED);

        pack(player, 0, Items.STONE, 60);
        PackSystem.tick(player);
        helper.assertValueEqual(player.getAttributeValue(Attributes.MOVEMENT_SPEED), speed, "speed at exactly half");

        pack(player, 1, Items.STONE, 50);
        PackSystem.tick(player);
        helper.assertTrue(player.getAttributeValue(Attributes.MOVEMENT_SPEED) < speed * 0.8, "speed above 80%");
        player.setSprinting(true);
        helper.assertFalse(player.isSprinting(), "no sprinting above 80%");

        pack(player, 2, Items.STONE, 64);
        PackSystem.tick(player);
        helper.assertValueEqual(player.getAttributeValue(Attributes.JUMP_STRENGTH), 0.0, "jump when overloaded");
        BlockPos feet = player.blockPosition();
        helper.getLevel().setBlockAndUpdate(feet, Blocks.VINE.defaultBlockState());
        helper.assertFalse(player.onClimbable(), "no climbing when overloaded");

        player.getInventory().clearContent();
        PackSystem.tick(player);
        helper.assertValueEqual(player.getAttributeValue(Attributes.MOVEMENT_SPEED), speed, "speed once unloaded");
        helper.assertTrue(player.onClimbable(), "climbs once unloaded");
        player.setSprinting(true);
        helper.assertTrue(player.isSprinting(), "sprints once unloaded");
        helper.succeed();
    }

    @GameTest
    public void creativeIsExempt(GameTestHelper helper) {
        ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayer(GameType.CREATIVE);
        helper.assertValueEqual(PackSlots.capacity(player), 27, "slots");
        for (int i = 0; i < 9; i++) {
            pack(player, i, Items.ANVIL, 64);
        }
        helper.assertTrue(PackSystem.tier(player).climb(), "no weight effects");
        helper.succeed();
    }

    @GameTest
    public void stumbleThrowsTheTopOff(GameTestHelper helper) {
        ServerPlayer player = player(helper, ModItems.WOODEN_FRAME);
        for (int i = 0; i < 6; i++) {
            pack(player, i, Items.STONE, 10 + i);
        }
        int emptied = Stumble.spill(player, 1);
        helper.assertTrue(emptied >= 1 && emptied <= 3, "slots lost: " + emptied);
        helper.assertValueEqual(PackLoad.of(player).height(), 6 - emptied, "height after");
        helper.assertValueEqual(player.getInventory().getItem(9).getCount(), 10, "bottom untouched");
        helper.assertEntityPresent(EntityTypes.ITEM);
        helper.succeed();
    }

    @GameTest
    public void deathDropsThePack(GameTestHelper helper) {
        ServerPlayer player = player(helper, ModItems.SACK);
        pack(player, 0, Items.STONE, 64);
        player.getInventory().dropAll();
        helper.assertTrue(PackLoad.of(player).isEmpty(), "pack empty");
        helper.assertItemEntityPresent(Items.STONE);
        helper.assertItemEntityPresent(ModItems.SACK);
        helper.succeed();
    }

    @GameTest
    public void slopesAreRead(GameTestHelper helper) {
        ServerPlayer player = player(helper, null);
        for (int x = 1; x <= 7; x++) {
            for (int z = 1; z <= 7; z++) {
                for (int y = 0; y <= 4; y++) {
                    helper.setBlock(x, y, z, y <= x - 3 ? Blocks.STONE : Blocks.AIR);
                }
            }
        }
        // Ground rises one block per block toward +x; at x=4 the surface is y=2.
        player.setPos(helper.absoluteVec(new Vec3(4.5, 2, 4.5)));
        player.setOnGround(true);
        Vec3 up = helper.absoluteVec(new Vec3(5.5, 2, 4.5)).subtract(player.position());
        float uphillYaw = (float) Math.toDegrees(Math.atan2(-up.x, up.z));

        player.setYRot(uphillYaw);
        helper.assertTrue(Terrain.isUphill(player), "facing uphill");
        helper.assertValueEqual(Terrain.sideSlope(player), 0F, "no side slope when facing uphill");
        player.setYRot(uphillYaw + 180);
        helper.assertFalse(Terrain.isUphill(player), "facing downhill");
        // Uphill on the left means the ground drops to the right.
        player.setYRot(uphillYaw + 90);
        helper.assertValueEqual(Terrain.sideSlope(player), 1F, "45 degrees, falling right");
        player.setYRot(uphillYaw - 90);
        helper.assertValueEqual(Terrain.sideSlope(player), -1F, "45 degrees, falling left");
        helper.succeed();
    }

    @GameTest
    public void redstoneFrameBurnsDust(GameTestHelper helper) {
        ServerPlayer player = player(helper, ModItems.REDSTONE_FRAME);
        pack(player, 0, Items.STONE, 1);
        helper.assertValueEqual(FramePower.steadying(player, PackLoad.of(player), true), 0F, "no dust, no power");
        player.getInventory().setItem(0, new ItemStack(Items.REDSTONE, 2));
        helper.assertValueEqual(FramePower.steadying(player, PackLoad.of(player), false), 0F, "idle costs nothing");
        helper.assertValueEqual(player.getInventory().getItem(0).getCount(), 2, "dust while idle");
        helper.assertTrue(FramePower.steadying(player, PackLoad.of(player), true) > 0, "powered");
        helper.assertValueEqual(player.getInventory().getItem(0).getCount(), 1, "dust after use");
        helper.succeed();
    }

    @GameTest
    public void onlyAFrameBurnsDust(GameTestHelper helper) {
        Settings old = Settings.server();
        LongHaulConfig c = old.config();
        FrameStats steady = new FrameStats(2, 48, 0.1F, 0.5F);
        // Put back in the same tick, so no other test notices.
        Settings.setServer(new Settings(new LongHaulConfig(c.blockMainInventory(), steady, c.loadTiers(), c.balance(), c.stumble(),
                c.secondsPerRedstone(), c.road(), c.ranks(), c.territory(), c.camps(), c.mapRadius(), c.exposure(), c.campKit(),
                c.keepers(), c.boats(), c.animals(), c.raiders()),
                old.weights(), old.frames(), old.road(), old.orders(), old.lands(), old.attachments(), old.animals(), old.tack()));
        try {
            for (Item worn : new Item[] {null, Items.IRON_CHESTPLATE}) {
                ServerPlayer player = player(helper, worn);
                pack(player, 0, Items.STONE, 1);
                player.getInventory().setItem(0, new ItemStack(Items.REDSTONE, 2));
                helper.assertValueEqual(FramePower.steadying(player, PackLoad.of(player), true), 0F, "no frame, no power");
                helper.assertValueEqual(player.getInventory().getItem(0).getCount(), 2, "dust without a frame");
                helper.assertFalse(player.getItemBySlot(EquipmentSlot.CHEST).has(ModItems.CHARGE), "nothing else is charged");
            }
        } finally {
            Settings.setServer(old);
        }
        helper.succeed();
    }

    @GameTest
    public void framesHaveRecipes(GameTestHelper helper) {
        for (String name : List.of("sack", "wooden_frame", "reinforced_frame", "redstone_frame")) {
            var key = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE, net.longhaul.LongHaul.id(name));
            helper.assertTrue(helper.getLevel().getServer().getRecipeManager().byKey(key).isPresent(), name + " recipe");
        }
        helper.succeed();
    }
}
