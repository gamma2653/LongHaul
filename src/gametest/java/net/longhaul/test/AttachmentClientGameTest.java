package net.longhaul.test;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.longhaul.client.PackKeys;
import net.longhaul.client.render.BackLoad;
import net.longhaul.client.screen.PackScreen;
import net.longhaul.item.Attachments;
import net.longhaul.item.ModItems;
import net.longhaul.pack.PackLoad;
import net.longhaul.pack.PackSlots;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.client.gui.screens.inventory.FurnaceScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Wears a frame with attachments in a real client, and uses the ones with a screen or a key. */
@SuppressWarnings("UnstableApiUsage")
public class AttachmentClientGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        if (!System.getProperty("longhaul.clientTest", "features").equals("features")) {
            return; // Another run is doing this one.
        }
        Quiet.mute(context);
        try (TestSingleplayerContext game = context.worldBuilder().create()) {
            game.getServer().runCommand("gamemode survival @a");
            game.getServer().runCommand("time set midnight");
            for (int i = 0; i < 5; i++) {
                game.getServer().runCommand("item replace entity @a inventory." + i + " with minecraft:oak_log 16");
            }
            wear(game, ModItems.PACK_LANTERN, ModItems.SIDE_POUCH);
            context.waitTicks(90); // The name of the land is out of the way by then.
            game.getConnection().waitForChunksRender();
            check(context.computeOnClient(c -> Attachments.has(c.player, ModItems.PACK_LANTERN)), "the client knows what is fitted");
            check(context.computeOnClient(c -> PackSlots.capacity(c.player)) == 15, "and how much fits");

            context.runOnClient(c -> c.options.setCameraType(CameraType.THIRD_PERSON_BACK));
            context.waitTicks(10);
            context.takeScreenshot("longhaul-attachments-back");
            context.runOnClient(c -> c.options.setCameraType(CameraType.FIRST_PERSON));

            tallPack(context, game);
            wear(game, ModItems.CRAFTING_BOARD, ModItems.PACK_FURNACE);
            context.waitTicks(5);
            openPack(context);
            context.takeScreenshot("longhaul-attachments-pack");
            click(context, "button.longhaul.craft");
            context.waitForScreen(CraftingScreen.class);
            context.setScreen(() -> null);
            context.waitTicks(3);
            openPack(context);
            click(context, "button.longhaul.smelt");
            context.waitForScreen(FurnaceScreen.class);
            context.setScreen(() -> null);
            context.waitTicks(3);
            openPack(context);
            click(context, "button.longhaul.inventory");
            context.waitForScreen(InventoryScreen.class);
            context.setScreen(() -> null);

            wear(game, ModItems.WIND_VENT);
            game.getServer().runOnServer(s -> player(s).getInventory().setItem(0, new ItemStack(Items.WIND_CHARGE, 2)));
            context.waitTicks(5);
            double ground = context.computeOnClient(c -> c.player.getY());
            context.getInput().pressKey(PackKeys.VENT);
            context.waitFor(c -> c.player.getY() > ground + 0.8, 40);
            context.waitTicks(5);
            check(context.computeOnClient(c -> c.player.getInventory().countItem(Items.WIND_CHARGE)) == 1, "the vent used a charge");
            openPack(context);
            context.takeScreenshot("longhaul-attachments-vent");
        }
    }

    /** The tallest frame with a pouch: every stack is drawn, up to the top one. */
    private static void tallPack(ClientGameTestContext context, TestSingleplayerContext game) {
        game.getServer().runOnServer(server -> {
            ItemStack frame = new ItemStack(ModItems.REDSTONE_FRAME);
            Attachments.set(frame, 0, new ItemStack(ModItems.SIDE_POUCH));
            player(server).setItemSlot(EquipmentSlot.CHEST, frame);
            for (int i = 0; i < 17; i++) {
                player(server).getInventory().setItem(PackLoad.FIRST_SLOT + i, new ItemStack(i == 16 ? Items.GOLD_BLOCK : Items.WOOL.white(), 4));
            }
        });
        context.waitTicks(10);
        check(context.computeOnClient(c -> PackSlots.capacity(c.player)) == 17, "a redstone frame and a pouch hold 17");
        check(context.computeOnClient(c -> BackLoad.extract(c.player, 0).layers().size()) == 17, "and all 17 are drawn");
        context.runOnClient(c -> c.options.setCameraType(CameraType.THIRD_PERSON_BACK));
        context.waitTicks(10);
        context.takeScreenshot("longhaul-tall-pack");
        context.runOnClient(c -> c.options.setCameraType(CameraType.FIRST_PERSON));
        game.getServer().runOnServer(server -> {
            for (int i = 0; i < 17; i++) {
                player(server).getInventory().setItem(PackLoad.FIRST_SLOT + i, i < 5 ? new ItemStack(Items.OAK_LOG, 16) : ItemStack.EMPTY);
            }
        });
    }

    /** With the mouse, unlike clickScreenButton, which also presses buttons that something else covers. */
    private static void click(ClientGameTestContext context, String button) {
        double[] at = context.computeOnClient(c -> {
            Component label = Component.translatable(button);
            AbstractWidget widget = c.gui.screen().children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
                    .filter(w -> w.isActive() && w.getMessage().equals(label)).findFirst().orElseThrow(() -> new AssertionError("No button " + button));
            double scale = c.getWindow().getGuiScale();
            return new double[] {(widget.getX() + widget.getWidth() / 2.0) * scale, (widget.getY() + widget.getHeight() / 2.0) * scale};
        });
        context.getInput().setCursorPos(at[0], at[1]);
        context.waitTick();
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
    }

    private static void openPack(ClientGameTestContext context) {
        context.getInput().pressKey(PackKeys.OPEN_PACK);
        context.waitForScreen(PackScreen.class);
        context.waitTicks(3);
    }

    private static void wear(TestSingleplayerContext game, Item... attachments) {
        game.getServer().runOnServer(server -> {
            ItemStack frame = new ItemStack(ModItems.REINFORCED_FRAME);
            for (int i = 0; i < attachments.length; i++) {
                Attachments.set(frame, i, new ItemStack(attachments[i]));
            }
            player(server).setItemSlot(EquipmentSlot.CHEST, frame);
        });
    }

    private static ServerPlayer player(net.minecraft.server.MinecraftServer server) {
        return server.getPlayerList().getPlayers().getFirst();
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError("Failed: " + what);
        }
    }
}
