package net.longhaul.item;

import com.mojang.serialization.Codec;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.longhaul.LongHaul;
import net.longhaul.kit.CampKitItem;
import net.longhaul.road.Parcel;
import net.longhaul.works.BridgeKitItem;
import net.longhaul.works.ModBlocks;
import net.longhaul.works.RopeLadderItem;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Block;

/** Pack frames and attachments, whose stats are data (see {@code data/longhaul/frames} and {@code attachments}), parcels and road tools. */
public final class ModItems {
    /** Seconds of power left in a frame. */
    public static final DataComponentType<Integer> CHARGE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, LongHaul.id("charge"),
            DataComponentType.<Integer>builder().persistent(Codec.intRange(0, Integer.MAX_VALUE)).networkSynchronized(ByteBufCodecs.VAR_INT).build());

    public static final Item SACK = frame("sack");
    public static final Item WOODEN_FRAME = frame("wooden_frame");
    public static final Item REINFORCED_FRAME = frame("reinforced_frame");
    public static final Item REDSTONE_FRAME = frame("redstone_frame");
    public static final List<Item> FRAMES = List.of(SACK, WOODEN_FRAME, REINFORCED_FRAME, REDSTONE_FRAME);

    /** What is fitted to a frame, by slot. See {@link Attachments}. */
    public static final DataComponentType<ItemContainerContents> FITTED = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, LongHaul.id("attachments"),
            DataComponentType.<ItemContainerContents>builder().persistent(ItemContainerContents.CODEC).networkSynchronized(ItemContainerContents.STREAM_CODEC).build());
    /** What is in a {@link #PACK_FURNACE} and how far along it is. */
    public static final DataComponentType<PackFurnace.State> FURNACE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, LongHaul.id("furnace"),
            DataComponentType.<PackFurnace.State>builder().persistent(PackFurnace.State.CODEC)
                    .networkSynchronized(ByteBufCodecs.fromCodecWithRegistriesTrusted(PackFurnace.State.CODEC)).build());

    public static final Item PACK_LANTERN = attachment("pack_lantern");
    public static final Item RAIN_COVER = attachment("rain_cover");
    public static final Item SIDE_POUCH = attachment("side_pouch");
    public static final Item SPRING = attachment("spring");
    public static final Item WIND_VENT = attachment("wind_vent");
    public static final Item CRAFTING_BOARD = attachment("crafting_board");
    public static final Item PACK_FURNACE = attachment("pack_furnace");
    public static final List<Item> ATTACHMENTS = List.of(PACK_LANTERN, RAIN_COVER, SIDE_POUCH, SPRING, WIND_VENT, CRAFTING_BOARD, PACK_FURNACE);

    /** Worn by pack animals. Their stats are data too, see {@code data/longhaul/tack}. */
    public static final Item PACK_SADDLE = tack("pack_saddle");
    public static final Item STURDY_PACK_SADDLE = tack("sturdy_pack_saddle");
    public static final Item PACK_SHEET = tack("pack_sheet");
    public static final Item TRAIL_HARNESS = tack("trail_harness");
    public static final Item REDSTONE_HARNESS = tack("redstone_harness");
    public static final List<Item> TACK = List.of(PACK_SADDLE, STURDY_PACK_SADDLE, PACK_SHEET, TRAIL_HARNESS, REDSTONE_HARNESS);

    /** What makes a {@link #PARCEL} somebody's cargo. */
    public static final DataComponentType<Parcel> PARCEL_DATA = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, LongHaul.id("parcel"),
            DataComponentType.<Parcel>builder().persistent(Parcel.CODEC).networkSynchronized(ByteBufCodecs.fromCodecTrusted(Parcel.CODEC)).build());
    public static final Item PARCEL = item("parcel", properties -> new Item(properties) {
        @Override
        public boolean canFitInsideContainerItems() {
            return false;
        }
    }, new Item.Properties().stacksTo(1).fireResistant());

    public static final Item ROAD = item("road", properties -> new BlockItem(ModBlocks.ROAD, properties), blockItem());
    public static final Item ROAD_PAVER = item("road_paver", properties -> new BlockItem(ModBlocks.ROAD_PAVER, properties), blockItem());
    public static final Item ROPE_LADDER = item("rope_ladder", RopeLadderItem::new, blockItem());
    public static final Item BRIDGE_KIT = item("bridge_kit", BridgeKitItem::new, new Item.Properties());
    public static final Item ZIPLINE_ANCHOR = item("zipline_anchor", properties -> new BlockItem(ModBlocks.ZIPLINE_ANCHOR, properties), blockItem());
    public static final Item CAIRN = block("cairn", ModBlocks.CAIRN);
    public static final List<Item> TOOLS = List.of(ROAD_PAVER, ROAD, ROPE_LADDER, BRIDGE_KIT, ZIPLINE_ANCHOR, CAIRN);

    public static final Item BEDROLL = item("bedroll", properties -> new BlockItem(ModBlocks.BEDROLL, properties), blockItem().stacksTo(1));
    public static final List<Item> CAMP = List.of(BEDROLL, block("crate", ModBlocks.CRATE),
            block("canvas", ModBlocks.CANVAS), block("canvas_stairs", ModBlocks.CANVAS_STAIRS), block("canvas_slab", ModBlocks.CANVAS_SLAB),
            block("red_canvas", ModBlocks.RED_CANVAS), block("red_canvas_stairs", ModBlocks.RED_CANVAS_STAIRS), block("red_canvas_slab", ModBlocks.RED_CANVAS_SLAB),
            block("blue_canvas", ModBlocks.BLUE_CANVAS), block("blue_canvas_stairs", ModBlocks.BLUE_CANVAS_STAIRS), block("blue_canvas_slab", ModBlocks.BLUE_CANVAS_SLAB));

    /** Fireproof, since it can come out of a fire: that of a bed in the Nether, for one. */
    public static final Item CAMP_KIT = item("camp_kit", CampKitItem::new, new Item.Properties().stacksTo(1).fireResistant());

    private ModItems() {
    }

    private static Item.Properties blockItem() {
        return new Item.Properties().useBlockDescriptionPrefix();
    }

    private static Item block(String name, Block block) {
        return item(name, properties -> new BlockItem(block, properties), blockItem());
    }

    private static Item item(String name, Function<Item.Properties, Item> factory, Item.Properties properties) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, LongHaul.id(name));
        return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(properties.setId(key)));
    }

    private static Item attachment(String name) {
        return item(name, Item::new, new Item.Properties().stacksTo(1));
    }

    private static Item tack(String name) {
        return item(name, Item::new, new Item.Properties().stacksTo(1));
    }

    private static Item frame(String name) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, LongHaul.id(name));
        return Registry.register(BuiltInRegistries.ITEM, key,
                new Item(new Item.Properties().setId(key).stacksTo(1).equippable(EquipmentSlot.CHEST)));
    }

    public static void init() {
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, LongHaul.id("main"), FabricCreativeModeTab.builder()
                .title(Component.translatable("itemGroup.longhaul"))
                .icon(() -> new ItemStack(WOODEN_FRAME))
                .displayItems((parameters, output) -> {
                    FRAMES.forEach(output::accept);
                    TOOLS.forEach(output::accept);
                    CAMP.forEach(output::accept);
                    ATTACHMENTS.forEach(output::accept);
                    TACK.forEach(output::accept);
                    output.accept(CAMP_KIT);
                })
                .build());
    }
}
