package net.longhaul.test;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.longhaul.animal.AnimalLoad;
import net.longhaul.animal.AnimalSystem;
import net.longhaul.animal.Companions;
import net.longhaul.item.ModItems;
import net.minecraft.client.gui.screens.inventory.HorseInventoryScreen;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Leads a donkey and a llama with loads, through a real client. */
@SuppressWarnings("UnstableApiUsage")
public class AnimalClientGameTest implements FabricClientGameTest {
    private static final int Y = 150;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!System.getProperty("longhaul.clientTest", "features").equals("features")) {
            return; // Another run is doing this one.
        }
        Quiet.mute(context);
        try (TestSingleplayerContext game = context.worldBuilder().create()) {
            game.getServer().runCommand("gamemode survival @a");
            game.getServer().runCommand("time set noon");
            game.getServer().runCommand("weather clear");
            game.getServer().runCommand("fill -8 %d -8 8 %d 40 minecraft:grass_block".formatted(Y - 1, Y - 1));
            game.getServer().runCommand("tp @a 0.5 %d 0.5 0 15".formatted(Y));
            game.getServer().runCommand("summon minecraft:donkey -1.5 %d 4.5 {Tame:1b,ChestedHorse:1b,NoAI:1b,Rotation:[60f,0f]}".formatted(Y));
            game.getServer().runCommand("summon minecraft:llama 2.5 %d 4.5 {Tame:1b,ChestedHorse:1b,NoAI:1b,Strength:5,Variant:1,Rotation:[-60f,0f]}".formatted(Y));
            context.waitTicks(20);
            game.getConnection().waitForChunksRender();
            game.getServer().runOnServer(s -> {
                int n = 0;
                for (AbstractHorse animal : animals(s)) {
                    animal.setLeashedTo(player(s), true);
                    ItemStack[] load = {new ItemStack(Items.OAK_LOG, 64), new ItemStack(Items.HAY_BLOCK, 20), new ItemStack(Items.WOOL.white(), 32), new ItemStack(Items.IRON_INGOT, 40)};
                    for (int slot = 0; slot < 14; slot++) {
                        animal.getSlot(500 + slot).set(load[slot % load.length].copy());
                    }
                    if (n++ == 0) {
                        net.longhaul.animal.Tack.put(animal, new ItemStack(ModItems.STURDY_PACK_SADDLE));
                        net.longhaul.animal.Tack.put(animal, new ItemStack(ModItems.PACK_SHEET));
                    }
                }
            });
            context.waitTicks(15);
            int seen = context.computeOnClient(c -> c.level.getEntitiesOfClass(AbstractHorse.class, c.player.getBoundingBox().inflate(16)).stream()
                    .map(a -> a.<AnimalLoad>getAttached(AnimalSystem.LOAD)).filter(l -> l != null && l.weight() > 0).toList().size());
            check(seen == 2, "the client sees both loads, but saw " + seen);
            check(context.computeOnClient(c -> Companions.room(c.player)) == 2, "and one free slot on each");
            context.takeScreenshot("animals-led");

            game.getServer().runOnServer(s -> {
                animals(s).forEach(a -> AnimalSystem.setFedUntil(a, s.overworld().getGameTime()));
                animals(s).getFirst().openCustomInventoryScreen(player(s));
            });
            context.waitForScreen(HorseInventoryScreen.class);
            context.waitTicks(8);
            context.takeScreenshot("animals-chests");
            context.setScreen(() -> null);

            // From behind, on foot and in the saddle.
            game.getServer().runCommand("tp @a -3.5 %d 8.5 -150 15".formatted(Y));
            context.waitTicks(10);
            context.takeScreenshot("animals-behind");
            double empty = ride(context, game, 0);
            double full = ride(context, game, 64);
            check(full < empty * 0.75, "a donkey under a full load is slower for its rider: %.1f against %.1f blocks".formatted(full, empty));
        }
    }

    /** Rides a new donkey ahead for a while with this much stone in every slot. Returns how far it got. */
    private static double ride(ClientGameTestContext context, TestSingleplayerContext game, int stone) {
        game.getServer().runCommand("kill @e[type=!player]");
        game.getServer().runCommand("tp @a 0.5 %d 0.5 0 0".formatted(Y));
        game.getServer().runCommand("summon minecraft:donkey 0.5 %d 0.5 {Tame:1b,ChestedHorse:1b,equipment:{saddle:{id:\"minecraft:saddle\"}}}".formatted(Y));
        context.waitTicks(5);
        game.getServer().runOnServer(s -> {
            AbstractHorse donkey = animals(s).getFirst();
            for (int slot = 0; slot < 15 && stone > 0; slot++) {
                donkey.getSlot(500 + slot).set(new ItemStack(Items.STONE, stone));
            }
            player(s).startRiding(donkey, true, true);
        });
        context.waitTicks(10);
        double from = context.computeOnClient(c -> c.player.getZ());
        context.getInput().holdKey(options -> options.keyUp);
        context.waitTicks(60);
        if (stone > 0) {
            context.takeScreenshot("animals-ridden");
        }
        context.getInput().releaseKey(options -> options.keyUp);
        double to = context.computeOnClient(c -> c.player.getZ());
        game.getServer().runOnServer(s -> player(s).stopRiding());
        return to - from;
    }

    private static java.util.List<AbstractHorse> animals(MinecraftServer server) {
        return server.overworld().getEntitiesOfClass(AbstractHorse.class, player(server).getBoundingBox().inflate(16), AbstractHorse::isAlive)
                .stream().sorted(java.util.Comparator.comparingDouble(AbstractHorse::getX)).toList();
    }

    private static ServerPlayer player(MinecraftServer server) {
        return server.getPlayerList().getPlayers().getFirst();
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError("Expected: " + what);
        }
    }
}
