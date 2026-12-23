package net.longhaul.test;

import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.longhaul.data.Settings;
import net.longhaul.item.ModItems;
import net.longhaul.pack.PackLoad;
import net.longhaul.pack.PackSlots;
import net.longhaul.road.Cargo;
import net.longhaul.road.Crossings;
import net.longhaul.road.Deliveries;
import net.longhaul.road.Journey;
import net.longhaul.road.LoadCheck;
import net.longhaul.road.Outposts;
import net.longhaul.road.Outposts.Outpost;
import net.longhaul.road.Route;
import net.longhaul.road.Stop;
import net.longhaul.works.BridgeKitItem;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** Keepers hand over the road tools, and nobody takes on more than they have room for. */
public class StoryToolsGameTest {
    private static Stop stop(String id) {
        return Settings.server().road().stream().filter(s -> s.id().equals(id)).findFirst().orElseThrow();
    }

    /** Somebody who has done everything up to this stop, and wears a frame. */
    private static ServerPlayer carrier(GameTestHelper helper, Stop next) {
        ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        player.setPos(helper.absoluteVec(new Vec3(4.5, 2, 4.5)));
        List<Stop> road = Settings.server().road();
        Outposts outposts = Outposts.get(helper.getLevel().getServer());
        for (Stop stop : road.subList(Math.min(outposts.stations().size(), road.size()), road.size())) {
            outposts.add(stop.id(), stop.key("name"), player.blockPosition(), Route.NONE);
        }
        Journey journey = Journey.START;
        for (int i = 1; i < next.order(); i++) {
            journey = journey.finishStory(100);
        }
        journey.save(player);
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(ModItems.REINFORCED_FRAME));
        return player;
    }

    private static Outpost giver(GameTestHelper helper, Stop next) {
        return Outposts.get(helper.getLevel().getServer()).stations().get(next.order() - 1);
    }

    private static void handsOver(GameTestHelper helper, String id, Crossings.Kind crossing, Item item, int count) {
        Stop stop = stop(id);
        helper.assertValueEqual(stop.crossing().orElse(null), crossing, "crossing before " + id);
        ServerPlayer player = carrier(helper, stop);
        helper.assertTrue(Deliveries.accept(player, giver(helper, stop)), "accept " + id);
        helper.assertValueEqual(player.getInventory().countItem(item), count, "tools for " + id);
        helper.assertValueEqual(PackLoad.of(player).height(), Cargo.parcels(stop.cargo()), "the tools stay off the back");
    }

    @GameTest
    public void keepersHandOverTheTools(GameTestHelper helper) {
        handsOver(helper, "ilse", Crossings.Kind.CLIFF, ModItems.ROPE_LADDER, 2);
        handsOver(helper, "ilse", Crossings.Kind.CLIFF, ModItems.ROAD_PAVER, 1);
        handsOver(helper, "vesna", Crossings.Kind.CANYON, ModItems.BRIDGE_KIT, BridgeKitItem.LONGEST / BridgeKitItem.SPAN);
        handsOver(helper, "sefa", Crossings.Kind.DROP, ModItems.ZIPLINE_ANCHOR, 2);
        handsOver(helper, "sefa", Crossings.Kind.DROP, Items.LEAD, 1);
        helper.succeed();
    }

    @GameTest
    public void ranksNameTheirTools(GameTestHelper helper) {
        List<List<Item>> tools = List.of(List.of(ModItems.ROAD_PAVER, ModItems.ROPE_LADDER), List.of(ModItems.BRIDGE_KIT), List.of(ModItems.ZIPLINE_ANCHOR));
        for (int rank = 1; rank <= tools.size(); rank++) {
            TranslatableContents learned = (TranslatableContents) Deliveries.rankMessage(rank).getSiblings().getLast().getContents();
            String names = ((Component) learned.getArgs()[0]).getString();
            for (Item tool : tools.get(rank - 1)) {
                helper.assertTrue(names.contains(new ItemStack(tool).getHoverName().getString()), "rank " + rank + " names " + tool + ": " + names);
            }
        }
        helper.assertTrue(Deliveries.rankMessage(4).getSiblings().isEmpty(), "the last rank teaches nothing");
        helper.succeed();
    }

    @GameTest
    public void aLoadThatDoesNotFitChangesNothing(GameTestHelper helper) {
        Stop halden = stop("halden");
        ServerPlayer player = carrier(helper, halden);
        for (int i = 0; i < 7; i++) {
            player.getInventory().setItem(PackLoad.FIRST_SLOT + i, new ItemStack(Items.STONE, 64));
        }
        Journey before = Journey.of(player);
        LoadCheck check = LoadCheck.of(player, halden.cargo(), halden.gifts());
        helper.assertValueEqual(check.needed(), 11, "slots needed");
        helper.assertValueEqual(check.free(), 5, "slots free");
        helper.assertFalse(Deliveries.accept(player, giver(helper, halden)), "refused");
        helper.assertValueEqual(Journey.of(player), before, "journey");
        helper.assertValueEqual(PackLoad.of(player).height(), 7, "pack");

        for (int i = 0; i < 6; i++) {
            player.getInventory().setItem(PackLoad.FIRST_SLOT + i, ItemStack.EMPTY);
        }
        PackSlots.settle(player.getInventory());
        helper.assertTrue(LoadCheck.of(player, halden.cargo(), halden.gifts()).fits(), "with room it fits");
        helper.assertTrue(Deliveries.accept(player, giver(helper, halden)), "and is accepted");
        helper.succeed();
    }

    @GameTest
    public void theFirstSackCountsBeforeItIsWorn(GameTestHelper helper) {
        Stop tobin = stop("tobin");
        ServerPlayer player = carrier(helper, tobin);
        player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
        LoadCheck check = LoadCheck.of(player, tobin.cargo(), tobin.gifts());
        helper.assertValueEqual(check.free(), 4, "slots in the sack");
        helper.assertValueEqual(check.rating(), 120F, "rating of the sack");
        helper.assertValueEqual(LoadCheck.of(player, tobin.cargo(), List.of()).free(), 2, "slots without it");
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        helper.assertValueEqual(LoadCheck.of(player, tobin.cargo(), tobin.gifts()).free(), 2, "it isn't put on over armour");
        helper.succeed();
    }
}
