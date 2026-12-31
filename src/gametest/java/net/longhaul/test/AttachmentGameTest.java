package net.longhaul.test;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.longhaul.LongHaul;
import net.longhaul.data.Settings;
import net.longhaul.item.AttachmentSystem;
import net.longhaul.item.Attachments;
import net.longhaul.item.ModItems;
import net.longhaul.item.PackFurnace;
import net.longhaul.item.WindVent;
import net.longhaul.menu.BoardMenu;
import net.longhaul.menu.PackFurnaceMenu;
import net.longhaul.menu.PackMenu;
import net.longhaul.pack.CargoCover;
import net.longhaul.pack.Exposure;
import net.longhaul.pack.PackAttachments;
import net.longhaul.pack.PackLoad;
import net.longhaul.pack.PackSlots;
import net.longhaul.pack.Rain;
import net.longhaul.road.Parcel;
import net.longhaul.road.Stop;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.commands.FillBiomeCommand;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public class AttachmentGameTest {
    /** After the pack, the hotbar, the frame and the offhand. */
    private static final int FITTED = 38;

    private static ItemStack frame(Item frame, Item... attachments) {
        ItemStack stack = new ItemStack(frame);
        for (int i = 0; i < attachments.length; i++) {
            Attachments.set(stack, i, new ItemStack(attachments[i]));
        }
        return stack;
    }

    private static ServerPlayer player(GameTestHelper helper, Item frame, Item... attachments) {
        ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        player.setPos(helper.absoluteVec(new Vec3(4.5, 2, 4.5)));
        if (frame != null) {
            player.setItemSlot(EquipmentSlot.CHEST, frame(frame, attachments));
        }
        return player;
    }

    private static ItemStack parcel(ServerPlayer owner, boolean fragile) {
        ItemStack stack = new ItemStack(ModItems.PARCEL);
        stack.set(ModItems.PARCEL_DATA, new Parcel(owner.getUUID(), 1, 5, fragile, 100));
        return stack;
    }

    private static int condition(ServerPlayer player, int layer) {
        return Parcel.of(player.getInventory().getItem(PackLoad.FIRST_SLOT + layer)).condition();
    }

    private static void walk(ServerPlayer player, int ticks) {
        Vec3 start = player.position();
        for (int i = 1; i <= ticks; i++) {
            player.setPos(start.add(i % 2 * 0.2, 0, 0));
            AttachmentSystem.tick(player);
        }
    }

    @GameTest
    public void everyAttachmentHasStats(GameTestHelper helper) {
        helper.assertValueEqual(Settings.server().attachments().size(), 7, "attachments");
        for (Item item : ModItems.ATTACHMENTS) {
            helper.assertTrue(Settings.server().isAttachment(new ItemStack(item)), item + " has stats");
            helper.assertTrue(Settings.server().weights().weigh(new ItemStack(item)) == Settings.server().attachment(item).weight(), item + " weighs what its file says");
        }
        helper.succeed();
    }

    @GameTest
    public void slotsFollowTheFrame(GameTestHelper helper) {
        Map.of(ModItems.SACK, 1, ModItems.WOODEN_FRAME, 1, ModItems.REINFORCED_FRAME, 2, ModItems.REDSTONE_FRAME, 2).forEach((frame, slots) -> {
            PackMenu menu = new PackMenu(1, player(helper, frame).getInventory());
            for (int i = 0; i < 2; i++) {
                helper.assertValueEqual(menu.slots.get(FITTED + i).isActive(), i < slots, frame + " slot " + i);
                helper.assertValueEqual(menu.slots.get(FITTED + i).mayPlace(new ItemStack(ModItems.SPRING)), i < slots, frame + " takes one in " + i);
            }
        });
        for (Item worn : new Item[] {null, Items.IRON_CHESTPLATE}) {
            Slot slot = new PackMenu(1, player(helper, worn).getInventory()).slots.get(FITTED);
            helper.assertFalse(slot.isActive() || slot.mayPlace(new ItemStack(ModItems.SPRING)), "no frame, no slots");
        }
        helper.succeed();
    }

    @GameTest
    public void fittingWorksBothWays(GameTestHelper helper) {
        ServerPlayer player = player(helper, ModItems.REINFORCED_FRAME);
        PackMenu menu = new PackMenu(1, player.getInventory());
        player.getInventory().setItem(0, new ItemStack(ModItems.PACK_LANTERN));
        player.getInventory().setItem(1, new ItemStack(ModItems.PACK_LANTERN));
        player.getInventory().setItem(PackLoad.FIRST_SLOT, new ItemStack(ModItems.RAIN_COVER));
        menu.quickMoveStack(player, 27);
        helper.assertTrue(Attachments.has(player, ModItems.PACK_LANTERN), "fitted from the hotbar");
        menu.quickMoveStack(player, 28);
        helper.assertValueEqual(player.getInventory().countItem(ModItems.PACK_LANTERN), 1, "a second lantern is refused");
        helper.assertFalse(menu.slots.get(FITTED + 1).mayPlace(new ItemStack(ModItems.PACK_LANTERN)), "by hand too");
        helper.assertFalse(menu.slots.get(FITTED + 1).mayPlace(new ItemStack(Items.STONE)), "and so is anything else");
        menu.quickMoveStack(player, 0);
        helper.assertValueEqual(Attachments.fitted(player.getItemBySlot(EquipmentSlot.CHEST)).size(), 2, "fitted from the pack");

        menu.quickMoveStack(player, FITTED);
        helper.assertFalse(Attachments.has(player, ModItems.PACK_LANTERN), "taken off");
        helper.assertTrue(Attachments.has(player, ModItems.RAIN_COVER), "the other stays");
        ItemStack taken = menu.slots.get(FITTED + 1).safeTake(1, 1, player);
        helper.assertTrue(taken.is(ModItems.RAIN_COVER), "taken by hand");
        helper.assertFalse(player.getItemBySlot(EquipmentSlot.CHEST).has(ModItems.FITTED), "a bare frame is like any other");
        helper.succeed();
    }

    @GameTest
    public void attachmentsStayOnTheFrame(GameTestHelper helper) {
        ItemStack frame = frame(ModItems.REINFORCED_FRAME, ModItems.PACK_FURNACE, ModItems.SPRING);
        var ops = helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE);
        ItemStack back = ItemStack.CODEC.parse(ops, ItemStack.CODEC.encodeStart(ops, frame).getOrThrow()).getOrThrow();
        helper.assertTrue(ItemStack.matches(frame, back), "saving keeps them");
        helper.assertTrue(Attachments.fitted(new ItemStack(ModItems.SACK)).isEmpty(), "a plain frame has none");

        // Bought at a price: the old frame becomes part of the new one.
        ItemStack r = new ItemStack(Items.REDSTONE);
        ItemStack p = new ItemStack(Items.PISTON);
        var key = ResourceKey.create(Registries.RECIPE, LongHaul.id("redstone_frame"));
        CraftingRecipe recipe = (CraftingRecipe) helper.getLevel().getServer().getRecipeManager().byKey(key).orElseThrow().value();
        ItemStack better = recipe.assemble(CraftingInput.of(3, 3, List.of(r, p, r, r, frame, r, r, p, r)));
        helper.assertTrue(better.is(ModItems.REDSTONE_FRAME), "crafted");
        helper.assertValueEqual(Attachments.fitted(better).size(), 2, "attachments move to the better frame");

        ServerPlayer player = player(helper, null);
        player.setItemSlot(EquipmentSlot.CHEST, frame);
        player.getInventory().dropAll();
        var dropped = helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, player.getBoundingBox().inflate(3),
                e -> e.getItem().is(ModItems.REINFORCED_FRAME));
        helper.assertValueEqual(Attachments.fitted(dropped.getFirst().getItem()).size(), 2, "and drop with it");
        helper.succeed();
    }

    @GameTest
    public void attachmentsWeigh(GameTestHelper helper) {
        ServerPlayer player = player(helper, ModItems.REINFORCED_FRAME, ModItems.SPRING);
        float spring = Settings.server().attachment(ModItems.SPRING).weight();
        helper.assertValueEqual(PackLoad.of(player).weight(), spring, "fitted");
        helper.assertTrue(PackLoad.of(player).isEmpty(), "but not in the stack");
        ItemStack spare = frame(ModItems.SACK, ModItems.SPRING);
        helper.assertValueEqual(Settings.server().weights().weigh(spare), Settings.server().weights().weigh(new ItemStack(ModItems.SACK)) + spring, "carried on a spare frame");
        helper.succeed();
    }

    @GameTest
    public void sidePouchAddsRoom(GameTestHelper helper) {
        ServerPlayer player = player(helper, ModItems.SACK, ModItems.SIDE_POUCH);
        helper.assertValueEqual(PackSlots.capacity(player), 7, "with the pouch");
        for (int i = 0; i < 7; i++) {
            player.getInventory().setItem(PackLoad.FIRST_SLOT + i, new ItemStack(Items.STONE, 32));
        }
        PackMenu menu = new PackMenu(1, player.getInventory());
        menu.quickMoveStack(player, FITTED);
        helper.assertValueEqual(PackSlots.capacity(player), 4, "without it");
        helper.assertValueEqual(player.getInventory().countItem(Items.STONE), 7 * 32, "nothing lost");
        helper.assertTrue(menu.slots.get(6).mayPickup(player), "overflow can be taken");
        helper.assertFalse(menu.slots.get(6).mayPlace(new ItemStack(Items.STONE)), "but not added to");
        helper.succeed();
    }

    @GameTest
    public void springSoftensFalls(GameTestHelper helper) {
        ServerPlayer player = player(helper, ModItems.SACK);
        double damage = player.getAttributeValue(Attributes.FALL_DAMAGE_MULTIPLIER);
        double safe = player.getAttributeValue(Attributes.SAFE_FALL_DISTANCE);
        Attachments.set(player.getItemBySlot(EquipmentSlot.CHEST), 0, new ItemStack(ModItems.SPRING));
        AttachmentSystem.tick(player);
        helper.assertTrue(player.getAttributeValue(Attributes.FALL_DAMAGE_MULTIPLIER) < damage, "less damage");
        helper.assertTrue(player.getAttributeValue(Attributes.SAFE_FALL_DISTANCE) > safe, "longer safe falls");
        Attachments.set(player.getItemBySlot(EquipmentSlot.CHEST), 0, ItemStack.EMPTY);
        AttachmentSystem.tick(player);
        helper.assertValueEqual(player.getAttributeValue(Attributes.FALL_DAMAGE_MULTIPLIER), damage, "damage without it");
        helper.assertValueEqual(player.getAttributeValue(Attributes.SAFE_FALL_DISTANCE), safe, "safe fall without it");
        helper.succeed();
    }

    @GameTest
    public void lanternLightsTheWay(GameTestHelper helper) {
        ServerPlayer player = player(helper, ModItems.SACK, ModItems.PACK_LANTERN);
        BlockPos head = new BlockPos(4, 3, 4);
        AttachmentSystem.tick(player);
        helper.assertBlockPresent(Blocks.LIGHT, head);

        player.setPos(helper.absoluteVec(new Vec3(6.5, 2, 4.5)));
        AttachmentSystem.tick(player);
        helper.assertBlockPresent(Blocks.LIGHT, new BlockPos(6, 3, 4));
        helper.assertBlockPresent(Blocks.AIR, head);

        // Somewhere with no air at all: nothing is replaced.
        for (int y = 2; y <= 4; y++) {
            helper.setBlock(2, y, 2, Blocks.WATER);
        }
        player.setPos(helper.absoluteVec(new Vec3(2.5, 2, 2.5)));
        AttachmentSystem.tick(player);
        for (int y = 2; y <= 4; y++) {
            helper.assertBlockPresent(Blocks.WATER, new BlockPos(2, y, 2));
            helper.setBlock(2, y, 2, Blocks.AIR);
        }
        helper.assertBlockPresent(Blocks.AIR, new BlockPos(6, 3, 4));

        // Somebody else's light isn't touched, even when the lantern has been and gone.
        player.setPos(helper.absoluteVec(new Vec3(4.5, 2, 4.5)));
        helper.setBlock(head, Blocks.LIGHT);
        AttachmentSystem.tick(player);
        helper.assertBlockPresent(Blocks.LIGHT, head.above());
        player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
        AttachmentSystem.tick(player);
        helper.assertBlockPresent(Blocks.AIR, head.above());
        helper.assertBlockPresent(Blocks.LIGHT, head);
        helper.setBlock(head, Blocks.AIR);
        helper.succeed();
    }

    @GameTest
    public void lanternGoesOutWithItsCarrier(GameTestHelper helper) {
        ServerPlayer player = player(helper, ModItems.SACK, ModItems.PACK_LANTERN);
        AttachmentSystem.tick(player);
        helper.assertBlockPresent(Blocks.LIGHT, new BlockPos(4, 3, 4));
        player.setHealth(0);
        AttachmentSystem.tick(player);
        helper.assertBlockPresent(Blocks.AIR, new BlockPos(4, 3, 4));
        helper.succeed();
    }

    @GameTest
    public void rainWearsUncoveredFragileCargo(GameTestHelper helper) {
        ServerPlayer player = player(helper, ModItems.SACK);
        player.getInventory().setItem(PackLoad.FIRST_SLOT, parcel(player, true));
        player.getInventory().setItem(PackLoad.FIRST_SLOT + 1, parcel(player, false));
        var config = Settings.server().config().exposure();
        int ticks = config.rainSeconds() * 20;
        for (int i = 0; i < ticks; i++) {
            Rain.tick(player, false);
        }
        helper.assertValueEqual(condition(player, 0), 100, "dry weather");
        for (int i = 0; i < ticks; i++) {
            Rain.tick(player, true);
        }
        helper.assertValueEqual(condition(player, 0), 100 - config.rainWear(), "fragile in the rain");
        helper.assertValueEqual(condition(player, 1), 100, "sturdy in the rain");

        Attachments.set(player.getItemBySlot(EquipmentSlot.CHEST), 0, new ItemStack(ModItems.RAIN_COVER));
        for (int i = 0; i < ticks * 2; i++) {
            Rain.tick(player, true);
        }
        helper.assertValueEqual(condition(player, 0), 100 - config.rainWear(), "fragile under a cover");
        helper.succeed();
    }

    @GameTest
    public void rainIsNoticed(GameTestHelper helper) {
        ServerPlayer player = player(helper, null);
        player.setPos(player.getX(), helper.getLevel().getMaxY() - 5, player.getZ());
        // The test world is a desert, where it never rains.
        var plains = helper.getLevel().registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
        FillBiomeCommand.fill(helper.getLevel(), player.blockPosition().offset(-4, -4, -4), player.blockPosition().offset(4, 4, 4), plains);
        float before = helper.getLevel().getRainLevel(1);
        // Put back in the same tick, so no other test gets wet.
        helper.getLevel().setRainLevel(1);
        boolean open = Rain.isRainedOn(player);
        BlockPos roof = player.blockPosition().above(3);
        helper.getLevel().setBlockAndUpdate(roof, Blocks.STONE.defaultBlockState());
        boolean sheltered = !Rain.isRainedOn(player);
        helper.getLevel().removeBlock(roof, false);
        helper.getLevel().setRainLevel(before);
        helper.assertTrue(open, "rain in the open");
        helper.assertTrue(sheltered, "none under a roof");
        helper.succeed();
    }

    @GameTest
    public void coversKeepCargoDry(GameTestHelper helper) {
        ServerPlayer player = player(helper, ModItems.SACK);
        player.getInventory().setItem(PackLoad.FIRST_SLOT, parcel(player, true));
        helper.assertFalse(CargoCover.isCovered(player), "nothing covers it");
        helper.assertTrue(Exposure.wet(player, 4), "worn");
        helper.assertValueEqual(condition(player, 0), 96, "not doubled");

        Attachments.set(player.getItemBySlot(EquipmentSlot.CHEST), 0, new ItemStack(ModItems.RAIN_COVER));
        helper.assertTrue(CargoCover.isCovered(player), "the rain cover does");
        helper.assertFalse(Exposure.wet(player, 4), "not worn");
        helper.assertValueEqual(condition(player, 0), 96, "dry");

        // Others can have their own reasons. This one only knows this test's player.
        ServerPlayer other = player(helper, null);
        UUID id = other.getUUID();
        CargoCover.register((Player p) -> p.getUUID().equals(id));
        helper.assertTrue(CargoCover.isCovered(other), "a registered cover counts");
        helper.succeed();
    }

    @GameTest(maxTicks = 100)
    public void ventNeedsAChargeAndTime(GameTestHelper helper) {
        ServerPlayer player = player(helper, ModItems.SACK);
        player.getInventory().setItem(0, new ItemStack(Items.WIND_CHARGE, 3));
        helper.assertFalse(WindVent.blow(player), "no vent");
        Attachments.set(player.getItemBySlot(EquipmentSlot.CHEST), 0, new ItemStack(ModItems.WIND_VENT));
        player.getInventory().clearContent();
        player.setItemSlot(EquipmentSlot.CHEST, frame(ModItems.SACK, ModItems.WIND_VENT));
        helper.assertFalse(WindVent.blow(player), "no charge");

        player.getInventory().setItem(0, new ItemStack(Items.WIND_CHARGE, 3));
        player.setYRot(0);
        helper.assertTrue(WindVent.blow(player), "whoosh");
        Vec3 light = player.getDeltaMovement();
        helper.assertTrue(light.y > 0.4 && light.z > 0.4, "forward and up: " + light);
        helper.assertTrue(player.isIgnoringFallDamageFromCurrentImpulse(), "soft landing");
        helper.assertValueEqual(player.getInventory().countItem(Items.WIND_CHARGE), 2, "one charge used");
        helper.assertFalse(WindVent.blow(player), "not again so soon");
        helper.assertValueEqual(player.getInventory().countItem(Items.WIND_CHARGE), 2, "and nothing wasted");

        int cooldown = Settings.server().attachment(ModItems.WIND_VENT).boost().orElseThrow().cooldown();
        helper.runAfterDelay(cooldown + 1, () -> {
            player.getInventory().setItem(PackLoad.FIRST_SLOT, new ItemStack(Items.STONE, 64));
            helper.assertTrue(WindVent.blow(player), "ready again");
            helper.assertTrue(player.getDeltaMovement().y < light.y, "a load holds it down");
            helper.succeed();
        });
    }

    @GameTest
    public void boardWorksWhileItIsFitted(GameTestHelper helper) {
        ServerPlayer player = player(helper, ModItems.SACK, ModItems.CRAFTING_BOARD);
        BoardMenu menu = new BoardMenu(1, player.getInventory());
        helper.assertTrue(menu.stillValid(player), "open anywhere");
        Attachments.set(player.getItemBySlot(EquipmentSlot.CHEST), 0, ItemStack.EMPTY);
        helper.assertFalse(menu.stillValid(player), "closes once the board is gone");
        net.longhaul.menu.ModMenus.openCrafting(player);
        helper.assertTrue(player.containerMenu == player.inventoryMenu, "and won't open without it");
        helper.succeed();
    }

    @GameTest
    public void furnaceCooksOnTheMove(GameTestHelper helper) {
        ServerPlayer player = player(helper, ModItems.WOODEN_FRAME, ModItems.PACK_FURNACE);
        PackFurnaceMenu menu = new PackFurnaceMenu(1, player.getInventory(), PackFurnace.of(player));
        helper.assertFalse(menu.slots.get(0).mayPlace(new ItemStack(Items.SHULKER_BOX)), "only for smelting");
        helper.assertFalse(menu.slots.get(0).mayPlace(parcel(player, false)), "not for hiding cargo");
        player.getInventory().setItem(0, new ItemStack(Items.RAW_IRON, 3));
        player.getInventory().setItem(1, new ItemStack(Items.COAL, 2));
        menu.quickMoveStack(player, 30);
        menu.quickMoveStack(player, 31);

        for (int i = 0; i < 300; i++) {
            AttachmentSystem.tick(player);
        }
        helper.assertValueEqual(PackFurnace.of(player).getItem(1).getCount(), 2, "standing still burns nothing");

        walk(player, 120);
        helper.assertFalse(menu.stillValid(player), "a screen that missed something closes");
        // Take the frame off and put it on again halfway through.
        ItemStack frame = player.getItemBySlot(EquipmentSlot.CHEST).copy();
        player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
        walk(player, 200);
        player.setItemSlot(EquipmentSlot.CHEST, frame);
        PackFurnace half = PackFurnace.of(player);
        helper.assertTrue(half.getItem(2).isEmpty(), "not done yet");
        helper.assertValueEqual(half.getItem(1).getCount(), 1, "one coal burning");
        helper.assertValueEqual(half.get(2), 120, "progress is kept on the item");
        walk(player, 81);
        helper.assertValueEqual(PackFurnace.of(player).getItem(2).getCount(), 1, "one ingot after 200 steps");
        walk(player, 440);

        PackFurnaceMenu full = new PackFurnaceMenu(1, player.getInventory(), PackFurnace.of(player));
        helper.assertTrue(full.stillValid(player), "opens as it is");
        full.quickMoveStack(player, 2);
        helper.assertValueEqual(player.getInventory().countItem(Items.IRON_INGOT), 3, "all of it");
        helper.assertTrue(PackFurnace.of(player).getItem(2).isEmpty(), "and none left behind");
        helper.succeed();
    }

    @GameTest
    public void spentFuelLeavesItsContainer(GameTestHelper helper) {
        ServerPlayer player = player(helper, ModItems.SACK, ModItems.PACK_FURNACE);
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            player.getInventory().setItem(slot, new ItemStack(Items.DIRT, 64));
        }
        // Lava buckets don't stack by themselves, but a data pack or another mod can make them.
        ItemStack lava = new ItemStack(Items.LAVA_BUCKET);
        lava.set(DataComponents.MAX_STACK_SIZE, 2);
        lava.setCount(2);
        PackFurnace furnace = PackFurnace.of(player);
        furnace.setItem(0, new ItemStack(Items.RAW_IRON));
        furnace.setItem(1, lava);
        walk(player, 30);
        helper.assertValueEqual(PackFurnace.of(player).getItem(1).getCount(), 1, "one bucket of lava burning");
        helper.assertItemEntityPresent(Items.BUCKET);
        helper.succeed();
    }

    @GameTest
    public void othersDontSeeWhatIsInside(GameTestHelper helper) {
        ItemStack furnace = new ItemStack(ModItems.PACK_FURNACE);
        furnace.set(ModItems.FURNACE, new PackFurnace.State(ItemContainerContents.fromItems(List.of(new ItemStack(Items.RAW_IRON, 3))), 0, 0, 0, 1, 0));
        helper.assertFalse(PackAttachments.toVisible(furnace).has(ModItems.FURNACE), "what is in a furnace");
        helper.assertTrue(furnace.has(ModItems.FURNACE), "the real one keeps it");
        ItemStack spare = frame(ModItems.SACK, ModItems.PACK_LANTERN);
        helper.assertFalse(PackAttachments.toVisible(spare).has(ModItems.FITTED), "what is on a spare frame");
        helper.assertValueEqual(Attachments.fitted(spare).size(), 1, "the real one keeps that too");
        helper.succeed();
    }

    @GameTest
    public void theRoadHandsThemOut(GameTestHelper helper) {
        Map.of("oda", ModItems.CRAFTING_BOARD, "grusk", ModItems.PACK_FURNACE, "vesna", ModItems.SPRING, "sefa", ModItems.WIND_VENT).forEach((id, item) -> {
            Stop stop = Settings.server().road().stream().filter(s -> s.id().equals(id)).findFirst().orElseThrow();
            helper.assertTrue(stop.rewards().stream().anyMatch(r -> r.item().equals(BuiltInRegistries.ITEM.getKey(item))), id + " gives " + item);
        });
        for (String name : List.of("pack_lantern", "rain_cover", "side_pouch")) {
            var key = ResourceKey.create(Registries.RECIPE, LongHaul.id(name));
            helper.assertTrue(helper.getLevel().getServer().getRecipeManager().byKey(key).isPresent(), name + " recipe");
            helper.assertTrue(helper.getLevel().getServer().getAdvancements().get(LongHaul.id("recipes/" + name)) != null, name + " unlocks");
        }
        helper.succeed();
    }
}
