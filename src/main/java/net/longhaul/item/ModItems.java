package net.longhaul.item;

import com.mojang.serialization.Codec;
import java.util.List;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.longhaul.LongHaul;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Pack frames. Their stats are data: see {@code data/longhaul/frames}. */
public final class ModItems {
    /** Seconds of power left in a frame. */
    public static final DataComponentType<Integer> CHARGE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, LongHaul.id("charge"),
            DataComponentType.<Integer>builder().persistent(Codec.intRange(0, Integer.MAX_VALUE)).networkSynchronized(ByteBufCodecs.VAR_INT).build());

    public static final Item SACK = frame("sack");
    public static final Item WOODEN_FRAME = frame("wooden_frame");
    public static final Item REINFORCED_FRAME = frame("reinforced_frame");
    public static final Item REDSTONE_FRAME = frame("redstone_frame");
    public static final List<Item> FRAMES = List.of(SACK, WOODEN_FRAME, REINFORCED_FRAME, REDSTONE_FRAME);

    private ModItems() {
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
                .displayItems((parameters, output) -> FRAMES.forEach(output::accept))
                .build());
    }
}
