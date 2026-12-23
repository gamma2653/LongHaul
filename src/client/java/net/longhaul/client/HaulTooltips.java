package net.longhaul.client;

import java.util.List;
import java.util.Locale;
import net.longhaul.data.FrameStats;
import net.longhaul.data.Settings;
import net.longhaul.item.ModItems;
import net.longhaul.road.Parcel;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/** Adds weights to every item, and stats to frames. */
public final class HaulTooltips {
    private HaulTooltips() {
    }

    public static void append(ItemStack stack, Item.TooltipContext context, TooltipFlag flag, List<Component> lines) {
        if (stack.isEmpty()) {
            return;
        }
        Settings settings = Settings.client();
        if (settings.isFrame(stack)) {
            FrameStats frame = settings.frame(stack);
            add(lines, "tooltip.longhaul.frame_height", frame.height());
            add(lines, "tooltip.longhaul.frame_rating", number(frame.rating()));
            add(lines, "tooltip.longhaul.frame_stability", Math.round(frame.stability() * 100));
            if (frame.autoSteady() > 0) {
                int charge = stack.getOrDefault(ModItems.CHARGE, 0);
                if (charge > 0) {
                    add(lines, "tooltip.longhaul.frame_charge", charge);
                } else {
                    add(lines, "tooltip.longhaul.frame_no_charge");
                }
            }
        }
        Parcel parcel = Parcel.of(stack);
        if (parcel != null) {
            add(lines, "tooltip.longhaul.parcel", parcel.condition());
            if (parcel.fragile()) {
                add(lines, "tooltip.longhaul.parcel_fragile");
            }
        }
        if (stack.is(ModItems.ROAD_PAVER)) {
            add(lines, "tooltip.longhaul.road_paver");
        } else if (stack.is(ModItems.ROPE_LADDER)) {
            add(lines, "tooltip.longhaul.rope_ladder");
        } else if (stack.is(ModItems.BRIDGE_KIT)) {
            add(lines, "tooltip.longhaul.bridge_kit");
        } else if (stack.is(ModItems.ZIPLINE_ANCHOR)) {
            add(lines, "tooltip.longhaul.zipline_anchor");
        }
        float total = settings.weights().weigh(stack);
        if (stack.getCount() > 1) {
            add(lines, "tooltip.longhaul.weight_stack", number(total), number(total / stack.getCount()));
        } else {
            add(lines, "tooltip.longhaul.weight", number(total));
        }
    }

    private static void add(List<Component> lines, String key, Object... args) {
        lines.add(Component.translatable(key, args).withStyle(ChatFormatting.GRAY));
    }

    /** Up to two decimals, without trailing zeros. */
    public static String number(float value) {
        String s = String.format(Locale.ROOT, value >= 100 ? "%.0f" : value >= 10 ? "%.1f" : "%.2f", value);
        return s.contains(".") ? s.replaceAll("0+$", "").replaceAll("\\.$", "") : s;
    }
}
