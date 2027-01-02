package net.longhaul.test;

import static net.longhaul.test.TestClient.check;
import static net.longhaul.test.TestClient.mute;
import static net.longhaul.test.TestClient.player;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.longhaul.client.screen.JournalScreen;
import net.longhaul.client.screen.MapScreen;
import net.longhaul.pack.PackLoad;
import net.longhaul.raider.Manner;
import net.longhaul.raider.Manner.Mood;
import net.longhaul.raider.RaiderCamps;
import net.longhaul.raider.RaiderCamps.Camp;
import net.longhaul.raider.RaiderSystem;
import net.longhaul.raider.Stolen;
import net.longhaul.road.Cargo;
import net.longhaul.road.Haul;
import net.longhaul.road.Journey;
import net.longhaul.road.Parcel;
import net.longhaul.road.Route;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Walks up to raiders in a real client, and lets them do everything they do. */
@SuppressWarnings("UnstableApiUsage")
public class RaiderClientGameTest implements FabricClientGameTest {
    private static final int Y = 150;

    private ClientGameTestContext context;
    private TestSingleplayerContext game;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!System.getProperty("longhaul.clientTest", "features").equals("raiders")) {
            return; // Another run is doing this one.
        }
        this.context = context;
        mute(context);
        TestWorldSave save;
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            game = world;
            command("gamemode survival @a");
            command("difficulty normal");
            command("time set noon");
            command("weather clear");
            for (int x = -50; x < 50; x += 50) {
                command("fill %d %d -50 %d %d 50 minecraft:grass_block".formatted(x, Y - 1, x + 49, Y - 1));
            }
            command("tp @a 0.5 %d 40.5 180 5".formatted(Y));
            context.waitTicks(20);
            command("execute positioned 0 %d 0 run longhaul raiders place 4".formatted(Y));
            context.waitTicks(40);
            game.getConnection().waitForChunksRender();
            for (int i = 0; i < 200 && crewSeen() < 4; i++) {
                context.waitTick();
            }
            check(crewSeen() == 4, "the client sees four raiders, but saw " + crewSeen());

            // Nothing on your back: they look, and that is all.
            stand(12);
            see(Mood.WATCHING, "raiders-nothing");
            stand(40);
            see(Mood.IDLE, "");
            command("execute as @a at @s run tp @s 7.5 %d 7.5 135 12".formatted(Y));
            command("gamemode spectator @a");
            context.waitTicks(80);
            see(Mood.IDLE, "raiders-camp");
            command("gamemode survival @a");
            stand(40);

            // Paying.
            load();
            stand(15);
            see(Mood.WATCHING, "raiders-watch");
            see(Mood.THREATENING, "");
            for (int i = 0; i < 200 && context.computeOnClient(c -> c.level.getEntitiesOfClass(AbstractIllager.class, c.player.getBoundingBox().inflate(2.2),
                    r -> priority(r) == 2).isEmpty()); i++) {
                context.waitTick();
            }
            context.waitTicks(10);
            look();
            context.takeScreenshot("raiders-threat");
            game.getServer().runOnServer(s -> player(s).getInventory().setItem(0, new ItemStack(Items.EMERALD, 64)));
            context.waitTicks(3);
            look();
            context.getInput().pressKey(options -> options.keyUse);
            see(Mood.NODDING, "raiders-paid");
            check(context.computeOnClient(c -> c.player.getInventory().countItem(Items.EMERALD)) < 64, "the toll was paid");
            context.waitTicks(120);
            check(moods(Mood.THREATENING) == 0 && moods(Mood.WATCHING) == 0, "they leave you alone");

            // Not paying, somebody else's turn as far as they know.
            startOver();
            stand(15);
            see(Mood.THREATENING, "");
            see(Mood.STILL, "raiders-still");
            see(Mood.CHASING, "raiders-chase");
            context.getInput().pressKey(options -> options.keyTogglePerspective);
            see(Mood.RUNNING, "raiders-robbed");
            context.runOnClient(c -> c.options.setCameraType(CameraType.FIRST_PERSON));
            context.waitTicks(8);
            look();
            context.takeScreenshot("raiders-thief");
            see(Mood.CELEBRATING, "raiders-celebrate");
            int left = context.computeOnClient(c -> PackLoad.of(c.player).height());
            check(left == 4, "two of six parcels are gone, but there are " + left);
            context.waitTicks(30);
            check(context.computeOnClient(c -> Stolen.count(c.player, 1)) == 2, "the journal knows about both");
            context.setScreen(JournalScreen::new);
            context.waitTicks(5);
            context.takeScreenshot("raiders-journal");
            // With one of the longest reasons there are, which has to stay clear of the buttons.
            game.getServer().runOnServer(s -> {
                Haul h = Journey.of(player(s)).story().orElseThrow();
                Haul wordy = new Haul(h.run(), h.from(), h.to(), h.toName(), h.toPos(), h.cargo(), "road.longhaul.halden.reason", h.pay(), h.deadline(), h.route());
                Journey.of(player(s)).withStory(wordy).save(player(s));
            });
            context.waitTicks(5);
            context.takeScreenshot("raiders-journal-long");
            context.setScreen(MapScreen::new);
            context.waitTicks(30);
            context.takeScreenshot("raiders-map");
            context.setScreen(() -> null);

            // Given up for lost: nobody is waiting for those any more.
            game.getServer().runOnServer(s -> Journey.of(player(s)).withStory(Journey.of(player(s)).story().orElseThrow().withRun(2)).save(player(s)));
            context.waitTicks(50);
            check(game.getServer().computeOnServer(s -> camp(s).parcels(player(s).getUUID(), 1)) == 0, "the camp holds no void parcels");
            check(context.computeOnClient(c -> Stolen.count(c.player, 1)) == 0, "and the journal has forgotten them");

            // Past them on tiptoe, on the far side of the platform.
            startOver();
            game.getServer().runOnServer(s -> {
                for (int i = 0; i < 9; i++) {
                    player(s).getInventory().setItem(PackLoad.FIRST_SLOT + i, new ItemStack(Items.WOOL.white(), 1));
                }
            });
            command("time set midnight");
            command("effect give @a minecraft:night_vision 600 0 true");
            context.getInput().holdKey(options -> options.keyShift);
            for (int z = 49; z >= -49; z -= 7) {
                command("tp @a 49.5 %d %d 180 0".formatted(Y, z));
                context.waitTicks(11);
            }
            context.getInput().releaseKey(options -> options.keyShift);
            command("fill 49 %d -75 49 %d -50 minecraft:grass_block".formatted(Y - 1, Y - 1));
            command("tp @a 49.5 %d -70 180 0".formatted(Y));
            context.waitTicks(25);
            check(game.getServer().computeOnServer(s -> player(s).getAdvancements()
                    .getOrStartProgress(s.getAdvancements().get(net.longhaul.LongHaul.id("road/unnoticed"))).isDone()), "getting by unnoticed is remembered");

            // Somebody alone with a crossbow has to come and take it themselves.
            command("time set noon");
            command("clear @a");
            stand(40);
            startOver(1);
            load();
            stand(15);
            see(Mood.RUNNING, "");

            // Leaving with a thief on the run.
            command("clear @a");
            stand(40);
            startOver();
            load();
            stand(15);
            see(Mood.RUNNING, "");
            save = world.getWorldSave();
        }
        try (TestSingleplayerContext world = save.open()) {
            game = world;
            context.waitTicks(60);
            check(crewSeen() == 4, "the same four raiders after coming back, but saw " + crewSeen());
            int parcels = -1;
            for (int i = 0; i < 40 && parcels != 6; i++) {
                context.waitTicks(20);
                parcels = game.getServer().computeOnServer(s -> camp(s).parcels(player(s).getUUID(), 1) + Parcel.find(player(s), 1).size());
            }
            check(parcels == 6, "every parcel on the back or in the camp, but found " + parcels);
            check(game.getServer().computeOnServer(s -> camp(s).parcels(player(s).getUUID(), 1)) > 0, "and at least one with the raiders");
        }
    }

    private void command(String command) {
        game.getServer().runCommand(command);
    }

    /** A new camp in the place of the old one, with nobody in it who knows the player. */
    private void startOver() {
        startOver(4);
    }

    private void startOver(int size) {
        game.getServer().runOnServer(s -> RaiderSystem.remove(s.overworld(), camp(s)));
        command("fill -9 %d -9 9 %d 9 minecraft:air".formatted(Y, Y + 6));
        command("kill @e[type=item]");
        command("execute positioned 0 %d 0 run longhaul raiders place %d".formatted(Y, size));
        context.waitTicks(10);
    }

    private void stand(int z) {
        command("tp @a 0.5 %d %d.5 180 5".formatted(Y, z));
        context.waitTicks(5);
    }

    /** Six parcels of a delivery that goes nowhere in particular. */
    private void load() {
        command("item replace entity @a armor.chest with longhaul:reinforced_frame");
        game.getServer().runOnServer(s -> {
            ServerPlayer player = player(s);
            Cargo cargo = new Cargo("cargo.longhaul.bell", Identifier.withDefaultNamespace("barrel"), 20, 6, false);
            Haul haul = new Haul(1, 0, 1, "Somewhere", new BlockPos(0, Y, -400), java.util.List.of(cargo), "road.longhaul.tobin.reason", 0, -1, Route.NONE);
            Journey.START.withStory(haul).save(player);
            Parcel.create(player, haul, 100).forEach(parcel -> Parcel.load(player, parcel));
        });
        context.waitTicks(5);
    }

    /** Turns to the raider who matters most. */
    private void look() {
        context.runOnClient(c -> c.level.getEntitiesOfClass(AbstractIllager.class, c.player.getBoundingBox().inflate(60)).stream()
                .max(java.util.Comparator.comparingInt((AbstractIllager r) -> priority(r)).thenComparingDouble(r -> -r.distanceTo(c.player)))
                .ifPresent(r -> c.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, r.getEyePosition())));
        context.waitTicks(1);
    }

    private static int priority(AbstractIllager raider) {
        Manner manner = raider.getAttached(RaiderSystem.MANNER);
        return manner == null ? 0 : switch (manner.mood()) {
            case THREATENING, NODDING, RUNNING -> 2;
            default -> manner.line().isPresent() ? 1 : 0;
        };
    }

    private int moods(Mood mood) {
        return context.computeOnClient(c -> (int) seen(c).filter(m -> m.mood() == mood).count());
    }

    private static java.util.stream.Stream<Manner> seen(Minecraft c) {
        return c.level.getEntitiesOfClass(AbstractIllager.class, c.player.getBoundingBox().inflate(80)).stream()
                .map(r -> r.<Manner>getAttached(RaiderSystem.MANNER)).filter(java.util.Objects::nonNull);
    }

    private int crewSeen() {
        return context.computeOnClient(c -> (int) seen(c).count());
    }

    /** Waits until one of them feels like this, and takes a picture unless the name is empty. */
    private void see(Mood mood, String picture) {
        int waited = 0;
        while (moods(mood) == 0) {
            check(waited++ < 900, "somebody to be " + mood + ", but they are " + context.computeOnClient(c -> seen(c).map(Manner::mood).toList()));
            context.waitTick();
        }
        if (!picture.isEmpty()) {
            context.waitTicks(12);
            look();
            context.takeScreenshot(picture);
        }
    }

    private static Camp camp(MinecraftServer server) {
        return RaiderCamps.get(server).nearest(new BlockPos(0, Y, 0), 64);
    }
}
