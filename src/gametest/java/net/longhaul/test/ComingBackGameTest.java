package net.longhaul.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.longhaul.road.Cargo;
import net.longhaul.road.Haul;
import net.longhaul.road.Journey;
import net.longhaul.road.Outposts;
import net.longhaul.road.Outposts.Outpost;
import net.longhaul.road.Route;
import net.longhaul.works.BuiltBlocks;
import net.longhaul.works.ModBlocks;
import net.longhaul.works.Thanks;
import net.longhaul.works.Ziplines;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.PlayerList;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.Vec3;

/** What is left of a player's doings when they leave the game and come back. Each test has its own place, far from the others. */
public class ComingBackGameTest {
    /** Somebody new every time: the test world is kept between runs, and so are its players. */
    private static ServerPlayer join(GameTestHelper helper, String name, Vec3 at) {
        ServerPlayer player = create(helper, new GameProfile(UUID.randomUUID(), name));
        player.setPos(at);
        enter(player);
        return player;
    }

    /** Leaves the game and joins it again, as a new player object with what was saved. */
    private static ServerPlayer comeBack(GameTestHelper helper, ServerPlayer player) {
        leave(player);
        ServerPlayer back = create(helper, player.getGameProfile());
        var saved = players(back).loadPlayerData(back.nameAndId()).orElseThrow();
        back.load(TagValueInput.create(ProblemReporter.DISCARDING, back.registryAccess(), saved));
        enter(back);
        return back;
    }

    private static ServerPlayer create(GameTestHelper helper, GameProfile who) {
        ServerLevel level = helper.getLevel();
        return new ServerPlayer(level.getServer(), level, who, CommonListenerCookie.createInitial(who, false).clientInformation());
    }

    private static void enter(ServerPlayer player) {
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        players(player).placeNewPlayer(connection, player, CommonListenerCookie.createInitial(player.getGameProfile(), false));
    }

    private static void leave(ServerPlayer player) {
        players(player).remove(player);
    }

    private static PlayerList players(ServerPlayer player) {
        return player.level().getServer().getPlayerList();
    }

    @GameTest(maxTicks = 200)
    public void leavingOnAZiplineSetsYouDown(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos high = new BlockPos(20000, 220, 12000);
        BlockPos low = high.offset(60, -30, 0);
        for (BlockPos anchor : List.of(high, low)) {
            level.setBlockAndUpdate(anchor.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(anchor, ModBlocks.ZIPLINE_ANCHOR.defaultBlockState());
        }
        ServerPlayer player = join(helper, "Rider", Vec3.atBottomCenterOf(high));
        ItemStack leads = new ItemStack(Items.LEAD);
        helper.assertTrue(!Ziplines.tie(player, high, leads) && Ziplines.tie(player, low, leads), "rope run");
        helper.assertTrue(Ziplines.ride(player, high), "off we go");

        helper.runAfterDelay(25, () -> {
            Vec3 foot = Vec3.atBottomCenterOf(low);
            helper.assertTrue(player.isPassenger() && player.position().distanceTo(foot) > 10, "in the middle of the ride");
            ServerPlayer back = comeBack(helper, player);
            double away = back.position().distanceTo(foot);
            leave(back);
            level.setBlockAndUpdate(high, Blocks.AIR.defaultBlockState()); // Takes the rope with it.
            helper.assertTrue(away < 2, "set down at the lower end, not " + away + " away from it");
            helper.succeed();
        });
    }

    @GameTest
    public void thanksCountOnceADayAlsoAfterComingBack(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos road = new BlockPos(21000, 200, 12000);
        level.setBlockAndUpdate(road, Blocks.STONE.defaultBlockState());
        Vec3 on = Vec3.atBottomCenterOf(road.above());
        ServerPlayer builder = join(helper, "Builder", on);
        BuiltBlocks.get(level.getServer()).add(builder, road, true);

        ServerPlayer player = join(helper, "Walker", on);
        helper.assertTrue(Thanks.thank(player), "thanked the builder");
        helper.assertFalse(Thanks.thank(player), "thanked twice");
        ServerPlayer back = comeBack(helper, player);
        boolean again = Thanks.thank(back);
        leave(back);
        leave(builder);
        helper.assertFalse(again, "thanked again after coming back");
        // A restart forgets everything else, so it has to be in the file.
        helper.assertTrue(players(back).loadPlayerData(back.nameAndId()).orElseThrow().toString().contains("longhaul:thanks_given"), "saved with the player");
        helper.succeed();
    }

    @GameTest(maxTicks = 1200)
    public void anOrderWithoutARouteGetsOneOnComingBack(GameTestHelper helper) {
        Outposts outposts = Outposts.get(helper.getLevel().getServer());
        BlockPos at = new BlockPos(24000, 100, 12000);
        Outpost from = outposts.add("", "village.longhaul.0", at, Route.NONE);
        Outpost to = outposts.add("", "village.longhaul.0", at.east(300), Route.NONE);
        ServerPlayer player = join(helper, "Carrier", Vec3.atBottomCenterOf(at));
        Cargo cargo = new Cargo("cargo.longhaul.o_bread", Items.HAY_BLOCK.builtInRegistryHolder().key().identifier(), 20, 2, true);
        Journey.of(player).withOrder(new Haul(1, from.id, to.id, to.name, to.pos(), List.of(cargo), "order.longhaul.bread", 10, -1, Route.NONE)).save(player);

        ServerPlayer back = comeBack(helper, player);
        helper.succeedWhen(() -> {
            helper.assertFalse(Journey.of(back).order().orElseThrow().route().path().isEmpty(), "no route yet");
            leave(back);
        });
    }
}
