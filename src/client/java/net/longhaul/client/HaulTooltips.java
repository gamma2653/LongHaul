package net.longhaul.client;

import java.util.List;
import java.util.Locale;
import net.longhaul.data.AttachmentStats;
import net.longhaul.data.FrameStats;
import net.longhaul.data.Settings;
import net.longhaul.data.TackStats;
import net.longhaul.item.Attachments;
import net.longhaul.item.ModItems;
import net.longhaul.item.PackFurnace;
import net.longhaul.road.Parcel;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/** Adds weights to every item, and stats to frames and attachments. */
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
        if (settings.isFrame(stack) && Attachments.slots(settings, stack) > 0) {
            List<ItemStack> fitted = Attachments.fitted(stack);
            add(lines, "tooltip.longhaul.frame_attachments", fitted.size(), Attachments.slots(settings, stack));
            fitted.forEach(attachment -> add(lines, "tooltip.longhaul.frame_fitted", attachment.getHoverName()));
        }
        if (settings.isAttachment(stack)) {
            attachment(settings.attachment(stack.getItem()), stack, lines);
        }
        if (settings.isTack(stack)) {
            tack(settings.tack(stack.getItem()), stack, lines);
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
        if (stack.is(ModItems.CAMP_KIT)) {
            add(lines, "tooltip.longhaul.camp_kit");
            add(lines, "tooltip.longhaul.camp_kit_unsafe");
        }
        float total = settings.weights().weigh(stack);
        if (stack.getCount() > 1) {
            add(lines, "tooltip.longhaul.weight_stack", number(total), number(total / stack.getCount()));
        } else {
            add(lines, "tooltip.longhaul.weight", number(total));
        }
    }

    private static void attachment(AttachmentStats stats, ItemStack stack, List<Component> lines) {
        if (stats.light() > 0) {
            add(lines, "tooltip.longhaul.attachment.light");
        }
        if (stats.covers()) {
            add(lines, "tooltip.longhaul.attachment.covers");
        }
        if (stats.extraHeight() > 0) {
            add(lines, "tooltip.longhaul.attachment.room", stats.extraHeight());
        }
        if (stats.fallDamage() < 0) {
            add(lines, "tooltip.longhaul.attachment.fall_damage", Math.round(-stats.fallDamage() * 100));
        }
        if (stats.safeFall() > 0) {
            add(lines, "tooltip.longhaul.attachment.safe_fall", number(stats.safeFall()));
        }
        if (stats.boost().isPresent()) {
            add(lines, "tooltip.longhaul.attachment.boost", Component.keybind("key.longhaul.vent"));
        }
        if (stats.crafting()) {
            add(lines, "tooltip.longhaul.attachment.crafting");
        }
        if (stats.smeltTicks() > 0) {
            add(lines, "tooltip.longhaul.attachment.smelting");
            stack.getOrDefault(ModItems.FURNACE, PackFurnace.State.EMPTY).items().nonEmptyItemCopyStream()
                    .forEach(inside -> add(lines, "item.container.item_count", inside.getHoverName(), inside.getCount()));
        }
        add(lines, "tooltip.longhaul.attachment.fits");
    }

    private static void tack(TackStats stats, ItemStack stack, List<Component> lines) {
        if (stats.rating() > 0) {
            add(lines, "tooltip.longhaul.tack.rating", Math.round(stats.rating() * 100));
        }
        if (stats.stability() > 0) {
            add(lines, "tooltip.longhaul.tack.stability");
        }
        if (stats.evens() > 0) {
            add(lines, "tooltip.longhaul.tack.evens", Math.round(stats.evens() * 100));
        }
        if (stats.footing() > 0) {
            add(lines, "tooltip.longhaul.tack.footing", Math.round(stats.footing() * 100));
        }
        if (stats.covers()) {
            add(lines, "tooltip.longhaul.tack.covers");
        }
        if (stats.autoSteady() > 0) {
            add(lines, "tooltip.longhaul.tack.steady");
            int charge = stack.getOrDefault(ModItems.CHARGE, 0);
            if (charge > 0) {
                add(lines, "tooltip.longhaul.frame_charge", charge);
            }
        }
        add(lines, "tooltip.longhaul.tack.fits");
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
