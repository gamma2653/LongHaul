package net.longhaul.test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.longhaul.LongHaul;
import net.longhaul.animal.AnimalLoad;
import net.longhaul.animal.AnimalSystem;
import net.longhaul.balance.BalanceSystem;
import net.longhaul.balance.Stumble;
import net.longhaul.boat.BoatLoad;
import net.longhaul.boat.BoatState;
import net.longhaul.boat.BoatSystem;
import net.longhaul.client.PackKeys;
import net.longhaul.client.screen.OutpostScreen;
import net.longhaul.config.BoatsConfig;
import net.longhaul.item.ModItems;
import net.longhaul.pack.PackAttachments;
import net.longhaul.pack.PackLoad;
import net.longhaul.raider.RaiderCamps;
import net.longhaul.raider.RaiderCamps.Camp;
import net.longhaul.raider.RaiderSystem;
import net.longhaul.road.Journey;
import net.longhaul.road.Outposts;
import net.longhaul.road.Parcel;
import net.longhaul.works.BuiltBlocks;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.HorseInventoryScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;

/**
 * Two real clients in one world. They run as two games side by side: runTwoPlayersHostClientGameTest opens its world
 * to the other and says what happens, runTwoPlayersGuestClientGameTest joins it. They keep in step through files, one for each.
 */
@SuppressWarnings("UnstableApiUsage")
public class TwoPlayersClientGameTest implements FabricClientGameTest {
    private static final int PORT = 25623;
    private static final int Y = 200;
    private static final Path STEPS = Path.of("..", "twoPlayers");
    private static final long PATIENCE = 5 * 60_000;

    private ClientGameTestContext context;
    private String me;
    private String other;

    @Override
    public void runTest(ClientGameTestContext context) {
        String part = System.getProperty("longhaul.clientTest", "features");
        if (!part.equals("Host") && !part.equals("Guest")) {
            return; // Another run is doing this one.
        }
        this.context = context;
        me = part;
        other = part.equals("Host") ? "Guest" : "Host";
        Quiet.mute(context);
        try {
            Files.createDirectories(STEPS);
            say("0");
            if (part.equals("Host")) {
                Files.deleteIfExists(STEPS.resolve(other));
            }
            if (part.equals("Host")) {
                host();
            } else {
                guest();
            }
            say("99");
        } catch (IOException e) {
            throw new RuntimeException(e);
        } catch (RuntimeException | Error e) {
            say("failed");
            throw e;
        }
    }

    // Keeping in step

    private void say(String step) {
        try {
            Files.writeString(STEPS.resolve(me), step);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private void done(int step) {
        LongHaul.LOGGER.info("TWO PLAYERS {} finished step {}", me, step);
        say("" + step);
    }

    private void waitForOther(int step) {
        waitUntil(() -> {
            try {
                String at = Files.readString(STEPS.resolve(other));
                check(!at.equals("failed") || step <= 1, other + " got this far"); // The first may be from an earlier run.
                return at.equals("99") ? step > 1 : at.matches("\\d+") && Integer.parseInt(at) >= step;
            } catch (IOException e) {
                return false;
            }
        }, other + " to finish step " + step);
    }

    /** By the clock, since the two games don't tick alike. */
    private void waitUntil(BooleanSupplier ready, String what) {
        long until = System.currentTimeMillis() + PATIENCE;
        while (!ready.getAsBoolean()) {
            check(System.currentTimeMillis() < until, "waited long enough for " + what);
            context.waitTicks(1);
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
        }
    }

    private void waitUntilClient(java.util.function.Predicate<net.minecraft.client.Minecraft> ready, String what) {
        waitUntil(() -> context.computeOnClient(ready::test), what);
    }

    // The host

    private void host() throws IOException {
        try (TestSingleplayerContext game = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(creator -> {
            creator.setSeed("longhaul");
            creator.setWorldType(new WorldCreationUiState.WorldTypeEntry(creator.getSettings().worldgenLoadContext()
                    .lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)));
        }).create()) {
            TestServerContext server = game.getServer();
            // Like opening to LAN, but only for this computer, since test players have no accounts.
            server.runOnServer(s -> {
                s.setUsesAuthentication(false);
                s.getConnection().startTcpServerListener(InetAddress.getLoopbackAddress(), PORT);
            });
            done(1);
            waitUntil(() -> server.computeOnServer(s -> s.getPlayerList().getPlayers().size()) == 2, "the guest");
            server.runCommand("gamemode survival @a");
            server.runCommand("difficulty peaceful");
            server.runCommand("time set noon");
            server.runCommand("weather clear");
            waitUntil(() -> server.computeOnServer(s -> Outposts.get(s).stations().size()) >= 3, "the road");

            bothTakeTheBell(server);
            theySeeEachOther(server);
            mixedUpParcels(server);
            sharedDonkey(server);
            sharedBoat(server);
            thanks(server);
            spilledLoad(server);
            raiders(server);
            done(10);
            waitForOther(10);
        }
    }

    private void visit(TestServerContext server, String who, int station) {
        BlockPos planned = server.computeOnServer(s -> Outposts.get(s).stations().get(station).pos());
        server.runCommand("effect give %s minecraft:slow_falling 60 0 true".formatted(who));
        server.runCommand("tp %s %d %d %d".formatted(who, planned.getX(), planned.getY() + 20, planned.getZ()));
        waitUntil(() -> server.computeOnServer(s -> Outposts.get(s).stations().get(station).keeper() != null), "keeper " + station);
        BlockPos pos = server.computeOnServer(s -> Outposts.get(s).stations().get(station).pos());
        server.runCommand("effect clear %s minecraft:slow_falling".formatted(who));
        server.runCommand("tp %s %.1f %d %.1f 180 15".formatted(who, pos.getX() + 0.5, pos.getY(), pos.getZ() + 2.7));
        context.waitTicks(40);
    }

    /** Both take the same delivery from the same keeper, each their own. */
    private void bothTakeTheBell(TestServerContext server) {
        visit(server, "Host", 0);
        takeTheBell();
        visit(server, "Guest", 0);
        server.runCommand("execute as Host at @s run tp @s ~2 ~ ~1.5 90 10");
        done(2);
        waitForOther(2);
        server.runOnServer(s -> {
            for (ServerPlayer player : s.getPlayerList().getPlayers()) {
                Journey journey = Journey.of(player);
                check(journey.story().isPresent(), player.getScoreboardName() + " has the delivery");
                check(Parcel.find(player, journey.story().get().run()).size() == 2, player.getScoreboardName() + " has two parcels");
            }
        });
    }

    private void takeTheBell() {
        context.getInput().pressKey(options -> options.keyUse);
        waitUntilClient(c -> c.gui.screen() instanceof OutpostScreen, "the keeper to talk to " + me);
        context.waitTicks(3);
        for (int i = 0; i < 5; i++) {
            context.clickScreenButton("button.longhaul.next");
            context.waitTicks(2);
        }
        context.clickScreenButton("button.longhaul.accept");
        waitUntilClient(c -> PackLoad.of(c.player).height() >= 2, me + "'s parcels");
        context.setScreen(() -> null);
    }

    /** On a platform high up: loads, their balance, and nothing about what is inside a box. */
    private void theySeeEachOther(TestServerContext server) {
        platform(server);
        server.runCommand("tp Host 0.5 %d 0.5 0 5".formatted(Y));
        server.runCommand("tp Guest 0.5 %d 4.5 0 5".formatted(Y));
        server.runOnServer(s -> {
            ItemStack box = new ItemStack(Items.SHULKER_BOX);
            box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND, 7))));
            host(s).getInventory().setItem(PackLoad.FIRST_SLOT + 2, box);
        });
        context.waitTicks(40);
        check(context.computeOnClient(c -> seen(other(c.player)).size()) == 2, "the host sees two parcels on the guest");
        context.takeScreenshot("two-host-sees-guest");
        done(3);
        for (int i = 0; i < 400 && !reached(3); i++) {
            server.runOnServer(s -> BalanceSystem.push(host(s), 0.02F));
            context.waitTicks(10);
        }
        waitForOther(3);
        server.runOnServer(s -> host(s).getInventory().setItem(PackLoad.FIRST_SLOT + 2, ItemStack.EMPTY));
    }

    private boolean reached(int step) {
        try {
            return Integer.parseInt(Files.readString(STEPS.resolve(other))) >= step;
        } catch (IOException | NumberFormatException e) {
            return false;
        }
    }

    /** The host carries one of the guest's parcels to Tobin. Only the guest can hand it in, and does so off the host's donkey. */
    private void mixedUpParcels(TestServerContext server) {
        server.runCommand("clear @a minecraft:diamond");
        server.runOnServer(s -> refill(host(s)));
        server.runOnServer(s -> {
            refill(guest(s));
            int slot = Parcel.find(guest(s), Journey.of(guest(s)).story().orElseThrow().run()).getLast();
            Parcel.load(host(s), guest(s).getInventory().removeItemNoUpdate(slot));
        });
        context.waitTicks(30);
        check(server.computeOnServer(s -> PackLoad.of(host(s)).height()) == 3, "the host carries three parcels");
        visit(server, "Host", 1);
        context.getInput().pressKey(options -> options.keyUse);
        waitUntilClient(c -> Journey.of(c.player).done().size() == 1, "the host's delivery");
        context.setScreen(() -> null);
        server.runOnServer(s -> {
            check(Journey.of(guest(s)).done().isEmpty(), "that was only the host's delivery");
            check(PackLoad.of(host(s)).items().stream().map(Parcel::of).filter(p -> p != null && p.owner().equals(guest(s).getUUID())).count() == 1,
                    "the guest's parcel stays on the host's back");
        });
        visit(server, "Guest", 1);
        server.runCommand("execute as Host at @s run tp @s ~2 ~ ~1.5 90 10");
        done(4);
        waitForOther(4);
        server.runOnServer(s -> {
            check(Journey.of(guest(s)).done().isEmpty(), "one parcel is missing");
            var donkey = net.minecraft.world.entity.EntityTypes.DONKEY.create(s.overworld(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            donkey.snapTo(guest(s).position().add(1.5, 0, 1));
            donkey.tameWithName(host(s));
            donkey.getSlot(499).set(new ItemStack(Items.CHEST));
            s.overworld().addFreshEntity(donkey);
            donkey.setLeashedTo(guest(s), true);
            for (int slot = PackLoad.FIRST_SLOT; slot < 36; slot++) {
                Parcel p = Parcel.of(host(s).getInventory().getItem(slot));
                if (p != null && p.owner().equals(guest(s).getUUID())) {
                    donkey.getSlot(500).set(host(s).getInventory().removeItemNoUpdate(slot));
                }
            }
        });
        context.waitTicks(20);
        done(5);
        waitForOther(5);
        server.runOnServer(s -> check(Journey.of(guest(s)).done().size() == 1, "handed in from the host's donkey, which the guest leads"));
    }

    /** One donkey: both look into its chests at once, then the guest rides it and the host watches. */
    private void sharedDonkey(TestServerContext server) {
        server.runCommand("kill @e[type=minecraft:donkey]");
        server.runCommand("clear @a");
        server.runCommand("tp Host 0.5 %d 0.5 0 5".formatted(Y));
        server.runCommand("tp Guest 2.5 %d 0.5 0 5".formatted(Y));
        server.runCommand("summon minecraft:donkey 1.5 %d 2.5 {Tame:1b,ChestedHorse:1b,NoAI:1b,equipment:{saddle:{id:\"minecraft:saddle\"}}}".formatted(Y));
        context.waitTicks(20);
        server.runOnServer(s -> {
            AbstractHorse donkey = donkey(s);
            donkey.getSlot(500).set(new ItemStack(Items.OAK_LOG, 32));
            donkey.openCustomInventoryScreen(host(s));
            donkey.openCustomInventoryScreen(guest(s));
        });
        waitUntilClient(c -> c.gui.screen() instanceof HorseInventoryScreen, "the donkey's chests");
        done(6);
        waitForOther(6);
        context.waitTicks(20);
        check(context.computeOnClient(c -> c.player.containerMenu.slots.stream().noneMatch(slot -> slot.getItem().is(Items.OAK_LOG))),
                "the host sees that the guest took the logs");
        server.runOnServer(s -> check(guest(s).getInventory().countItem(Items.OAK_LOG) == 32 && host(s).getInventory().countItem(Items.OAK_LOG) == 0,
                "32 logs, once"));
        context.setScreen(() -> null);
        server.runOnServer(s -> {
            host(s).closeContainer();
            guest(s).closeContainer();
            AbstractHorse donkey = donkey(s);
            donkey.setNoAi(false);
            for (int i = 0; i < 15; i++) {
                donkey.getSlot(500 + i).set(new ItemStack(Items.OAK_LOG, 40));
            }
            guest(s).startRiding(donkey, true, true);
        });
        context.waitTicks(20);
        AnimalLoad load = context.computeOnClient(c -> c.level.getEntitiesOfClass(AbstractHorse.class, c.player.getBoundingBox().inflate(40)).getFirst().getAttached(AnimalSystem.LOAD));
        check(load != null && load.weight() > 200, "the host sees its load: " + load);
        context.takeScreenshot("two-host-sees-donkey");
        done(7);
        waitForOther(7);
        context.waitTicks(20);
        Vec3 real = server.computeOnServer(s -> donkey(s).position());
        Vec3 seen = context.computeOnClient(c -> c.level.getEntitiesOfClass(AbstractHorse.class, c.player.getBoundingBox().inflate(60)).getFirst().position());
        check(real.z > 6, "the guest rode off, to " + real);
        check(real.distanceTo(seen) < 1, "and the host sees it there: " + seen + " for " + real);
        server.runOnServer(s -> guest(s).stopRiding());
        server.runCommand("kill @e[type=minecraft:donkey]");
        server.runCommand("clear @a");
    }

    /** The guest rows, with a load on both backs. */
    private void sharedBoat(TestServerContext server) {
        server.runCommand("fill 20 %d -4 28 %d 60 minecraft:stone".formatted(Y - 2, Y));
        server.runCommand("fill 21 %d -3 27 %d 59 minecraft:water".formatted(Y - 1, Y));
        server.runCommand("tp Host 24.5 %d 0.5 0 0".formatted(Y + 1));
        server.runCommand("tp Guest 24.5 %d 0.5 0 0".formatted(Y + 1));
        context.waitTicks(30);
        server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(player -> {
            player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(ModItems.WOODEN_FRAME));
            ItemStack load = new ItemStack(Items.STONE);
            load.set(ModItems.PARCEL_DATA, new Parcel(net.minecraft.util.Util.NIL_UUID, 1, PackLoad.of(player).frame().rating() * 0.45F, false, 100));
            player.getInventory().setItem(PackLoad.FIRST_SLOT, load);
        }));
        server.runCommand("summon minecraft:oak_boat 24.5 %d.6 0.5".formatted(Y));
        server.runCommand("ride Guest mount @e[type=minecraft:oak_boat,limit=1]");
        server.runCommand("ride Host mount @e[type=minecraft:oak_boat,limit=1]");
        waitUntilClient(c -> c.player.isPassenger(), "the boat");
        context.waitTicks(30);
        BoatState state = server.computeOnServer(s -> guest(s).getAttached(BoatSystem.STATE));
        check(state != null && Math.abs(state.speed() - BoatLoad.speed(0.9F, BoatsConfig.Hull.DEFAULT)) < 0.02F, "both packs slow the boat: " + state);
        check(server.computeOnServer(s -> host(s).getAttached(BoatSystem.STATE)) == null, "only the rower has a state");
        double from = context.computeOnClient(c -> c.player.getZ());
        done(8);
        waitForOther(8);
        context.waitTicks(20);
        double to = context.computeOnClient(c -> c.player.getZ());
        check(to - from > 4, "the host was rowed along, " + (to - from) + " blocks");
        check(server.computeOnServer(s -> BoatSystem.corrections(guest(s))) == 0, "without the boat being put back");
        context.takeScreenshot("two-boat");
        server.runCommand("ride Host dismount");
        server.runCommand("ride Guest dismount");
        server.runCommand("kill @e[type=minecraft:oak_boat]");
        server.runCommand("clear @a");
    }

    private void thanks(TestServerContext server) {
        platform(server);
        server.runCommand("tp Host 0.5 %d 0.5 0 5".formatted(Y));
        server.runOnServer(s -> BuiltBlocks.get(s).add(host(s), new BlockPos(0, Y - 1, 4), true));
        server.runCommand("tp Guest 0.5 %d 4.5 180 5".formatted(Y));
        context.waitTicks(20);
        int before = server.computeOnServer(s -> host(s).totalExperience);
        done(9);
        waitUntil(() -> server.computeOnServer(s -> host(s).totalExperience) > before, "the guest's thanks");
    }

    /** What the host loses, the guest can pick up, all of it and once. */
    private void spilledLoad(TestServerContext server) {
        server.runCommand("kill @e[type=minecraft:item]"); // What the donkey had.
        server.runCommand("clear @a");
        server.runOnServer(s -> {
            for (ServerPlayer player : s.getPlayerList().getPlayers()) {
                player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(ModItems.WOODEN_FRAME));
            }
            for (int i = 0; i < 4; i++) {
                host(s).getInventory().setItem(PackLoad.FIRST_SLOT + i, new ItemStack(Items.OAK_LOG, 16));
            }
            check(Stumble.spill(host(s), 1) > 0, "the host lost something");
        });
        server.runCommand("tp Host 0.5 %d -5.5".formatted(Y));
        context.waitTicks(60);
        server.runCommand("execute as @e[type=minecraft:item] run tp @s Guest");
        waitUntil(() -> server.computeOnServer(s -> host(s).getInventory().countItem(Items.OAK_LOG) + guest(s).getInventory().countItem(Items.OAK_LOG)) == 64,
                "the guest to pick it up");
        check(server.computeOnServer(s -> guest(s).getInventory().countItem(Items.OAK_LOG)) >= 16, "the guest has what fell");
        check(server.computeOnServer(s -> Journey.of(host(s)).done().size() == 1 && Journey.of(guest(s)).done().size() == 1), "and both have come one delivery far");
    }

    /** Raiders leave alone whoever paid, rob the other, and drop it when somebody else hits them. */
    private void raiders(TestServerContext server) {
        server.runCommand("clear @a");
        server.runCommand("difficulty easy");
        server.runCommand("fill -18 %d -8 18 %d 60 minecraft:grass_block".formatted(Y - 1, Y - 1));
        server.runCommand("tp Host 0.5 %d 0.5 0 5".formatted(Y));
        server.runCommand("tp Guest 1.5 %d 0.5 0 5".formatted(Y));
        BlockPos at = new BlockPos(0, Y, 44);
        server.runOnServer(s -> {
            for (ServerPlayer player : s.getPlayerList().getPlayers()) {
                player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(ModItems.WOODEN_FRAME));
                for (int i = 0; i < 4; i++) {
                    player.getInventory().setItem(PackLoad.FIRST_SLOT + i, new ItemStack(Items.OAK_LOG, 16));
                }
            }
            Camp camp = RaiderSystem.place(s.overworld(), at, 3);
            check(camp != null, "there are raiders");
            guest(s).getInventory().setItem(0, new ItemStack(Items.EMERALD, 64));
            RaiderSystem.talk(RaiderSystem.crew(s.overworld(), camp).getFirst(), guest(s));
            RaiderSystem.talk(RaiderSystem.crew(s.overworld(), camp).getFirst(), guest(s));
            check(camp.lets(guest(s).getUUID(), s.overworld().getGameTime()), "the guest paid");
        });
        server.runCommand("tp Host 0.5 %d 30.5 0 5".formatted(Y));
        server.runCommand("tp Guest 3.5 %d 30.5 0 5".formatted(Y));
        waitUntil(() -> server.computeOnServer(s -> PackLoad.of(host(s)).height()) == 3, "the host to be robbed");
        context.takeScreenshot("two-raiders");
        server.runOnServer(s -> {
            Camp camp = RaiderCamps.get(s).nearest(at, 16);
            AbstractIllager thief = RaiderSystem.crew(s.overworld(), camp).stream().filter(r -> !camp.carriedBy(r.getUUID()).isEmpty()).findFirst().orElseThrow();
            // Slow enough for the guest to have a look.
            thief.setNoAi(true);
        });
        waitForOther(9);
        server.runOnServer(s -> {
            Camp camp = RaiderCamps.get(s).nearest(at, 16);
            AbstractIllager thief = RaiderSystem.crew(s.overworld(), camp).stream().filter(r -> !camp.carriedBy(r.getUUID()).isEmpty()).findFirst().orElseThrow();
            thief.hurtServer(s.overworld(), s.overworld().damageSources().playerAttack(guest(s)), 2);
            check(camp.carriedBy(thief.getUUID()).isEmpty(), "the guest made them drop it");
            check(PackLoad.of(guest(s)).height() == 4, "the guest still has everything");
            RaiderSystem.remove(s.overworld(), camp);
        });
        server.runCommand("difficulty peaceful");
    }

    private void platform(TestServerContext server) {
        server.runCommand("forceload add -16 -16 32 64");
        context.waitTicks(20);
        server.runCommand("fill -8 %d -8 8 %d 60 minecraft:grass_block".formatted(Y - 1, Y - 1));
    }

    private static void refill(ServerPlayer player) {
        // Balance may have cost a parcel while the two looked at each other.
        int run = Journey.of(player).story().orElseThrow().run();
        if (Parcel.find(player, run).size() < 2) {
            Parcel.find(player, run).forEach(slot -> player.getInventory().removeItemNoUpdate(slot));
            Parcel.create(player, Journey.of(player).story().get(), 100).forEach(parcel -> Parcel.load(player, parcel));
        }
    }

    // The guest

    private void guest() {
        waitForOther(1);
        join();
        waitForOther(2);
        context.waitTicks(20);
        takeTheBell();
        done(2);

        waitForOther(3);
        waitUntilClient(c -> seen(other(c.player)).size() == 3, "the host's load");
        context.runOnClient(c -> check(!seen(other(c.player)).getLast().has(DataComponents.CONTAINER), "what's in the box stays the host's business"));
        waitUntilClient(c -> other(c.player).getAttachedOrElse(PackAttachments.BALANCE, 0) != 0, "the host to sway");
        context.runOnClient(c -> c.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
        context.waitTicks(5);
        context.takeScreenshot("two-guest-sees-host");
        context.runOnClient(c -> c.options.setCameraType(CameraType.FIRST_PERSON));
        done(3);

        waitForOther(4);
        context.waitTicks(20);
        context.getInput().pressKey(options -> options.keyUse);
        waitUntilClient(c -> c.gui.screen() instanceof OutpostScreen, "Tobin to say what is missing");
        context.takeScreenshot("two-guest-missing");
        context.setScreen(() -> null);
        done(4);
        waitForOther(5);
        context.waitTicks(20);
        context.getInput().pressKey(options -> options.keyUse);
        waitUntilClient(c -> Journey.of(c.player).done().size() == 1, "the guest's delivery");
        context.setScreen(() -> null);
        done(5);

        waitForOther(6);
        waitUntilClient(c -> c.gui.screen() instanceof HorseInventoryScreen, "the donkey's chests");
        context.runOnClient(c -> {
            var slot = c.player.containerMenu.slots.stream().filter(s -> s.getItem().is(Items.OAK_LOG)).findFirst().orElseThrow();
            c.gameMode.handleContainerInput(c.player.containerMenu.containerId, slot.index, 0, net.minecraft.world.inventory.ContainerInput.QUICK_MOVE, c.player);
        });
        context.waitTicks(20);
        done(6);
        waitForOther(7);
        waitUntilClient(c -> c.player.isPassenger(), "the donkey");
        context.runOnClient(c -> c.player.getVehicle().setYRot(0));
        context.getInput().lookAt(0, 5);
        context.getInput().holdKeyFor(options -> options.keyUp, 80);
        done(7);

        waitForOther(8);
        context.getInput().holdKeyFor(options -> options.keyUp, 80);
        context.waitTicks(10);
        done(8);
        waitForOther(9);
        context.waitTicks(10);
        context.getInput().pressKey(PackKeys.THANK);

        waitUntilClient(c -> c.level.getEntitiesOfClass(AbstractIllager.class, c.player.getBoundingBox().inflate(60)).stream()
                .map(r -> r.getAttachedOrElse(RaiderSystem.MANNER, null)).anyMatch(m -> m != null && !m.carries().isEmpty()), "somebody to run off with the host's logs");
        context.takeScreenshot("two-guest-sees-thief");
        done(9);

        waitForOther(10);
        // Leaving and coming back.
        leave();
        join();
        waitUntilClient(c -> Journey.of(c.player).done().size() == 1, "the guest's journey after coming back");
        waitUntilClient(c -> c.level.players().size() == 2 && !seen(other(c.player)).isEmpty(), "the host's load after coming back");
        done(10);
        leave();
    }

    private void leave() {
        context.runOnClient(c -> c.disconnectFromWorld(net.minecraft.network.chat.Component.literal("Leaving")));
        context.waitFor(c -> c.level == null);
        context.waitTicks(20);
        context.setScreen(TitleScreen::new);
    }

    private void join() {
        waitUntil(() -> {
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress("127.0.0.1", PORT), 200);
                return true;
            } catch (IOException e) {
                return false;
            }
        }, "the server");
        context.runOnClient(c -> ConnectScreen.startConnecting(c.gui.screen(), c, ServerAddress.parseString("127.0.0.1:" + PORT),
                new ServerData("Host", "127.0.0.1:" + PORT, ServerData.Type.OTHER), false, null));
        waitUntilClient(c -> c.player != null && c.level != null && c.gui.screen() == null, "joining");
        context.waitTicks(20);
    }

    // Helpers

    private static Player other(Player me) {
        return me.level().players().stream().filter(p -> p != me).findFirst().orElseThrow(() -> new AssertionError("Nobody else here"));
    }

    private static List<ItemStack> seen(Player player) {
        return player.getAttachedOrElse(PackAttachments.VISIBLE_LOAD, List.of());
    }

    private static AbstractHorse donkey(MinecraftServer server) {
        return server.overworld().getEntitiesOfClass(AbstractHorse.class, new net.minecraft.world.phys.AABB(-16, Y - 5, -16, 32, Y + 10, 64), AbstractHorse::isAlive).getFirst();
    }

    private static ServerPlayer host(MinecraftServer server) {
        return server.getPlayerList().getPlayerByName("Host");
    }

    private static ServerPlayer guest(MinecraftServer server) {
        return server.getPlayerList().getPlayerByName("Guest");
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError("Failed: " + what);
        }
    }
}
