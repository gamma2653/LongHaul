package net.longhaul.keeper;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import net.longhaul.road.Parcel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.ExtraCodecs.TagOrElementLocation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Something a keeper needs that isn't on anybody's back yet. Loaded from {@code data/<namespace>/requests/*.json}.
 *
 * @param want  an item, or any item of a tag
 * @param lands ids of the lands it is asked in. Everywhere if empty
 * @param stage how far a camp must have grown to ask for it
 */
public record Request(String id, TagOrElementLocation want, int count, Kind kind, List<String> lands, int stage, Pay pay) {
    /** How it is come by. */
    public enum Kind implements StringRepresentable {
        MINE, FARM, HUNT;

        static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /**
     * What the player gets.
     *
     * @param camp       whether the camp grows, for everybody
     * @param attachment something for the player's frame. With {@code camp}, only if the camp can't grow any more
     */
    public record Pay(boolean camp, Optional<Identifier> attachment, int emeralds, int xp, int standing) {
        static final Codec<Pay> CODEC = RecordCodecBuilder.<Pay>create(i -> i.group(
                Codec.BOOL.optionalFieldOf("camp", false).forGetter(Pay::camp),
                Identifier.CODEC.optionalFieldOf("attachment").forGetter(Pay::attachment),
                Codec.intRange(0, 64).optionalFieldOf("emeralds", 0).forGetter(Pay::emeralds),
                Codec.intRange(0, 100_000).optionalFieldOf("xp", 0).forGetter(Pay::xp),
                Codec.intRange(0, 1000).optionalFieldOf("standing", 0).forGetter(Pay::standing)
        ).apply(i, Pay::new)).validate(pay -> pay.attachment.isPresent() || pay.camp && pay.emeralds > 0
                ? DataResult.success(pay) : DataResult.error(() -> "A request pays with an attachment, or with a camp upgrade and something for when the camp is fully grown"));
    }

    public static final Codec<Request> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("id", "").forGetter(Request::id),
            ExtraCodecs.TAG_OR_ELEMENT_ID.fieldOf("want").forGetter(Request::want),
            Codec.intRange(1, 2304).fieldOf("count").forGetter(Request::count),
            Kind.CODEC.fieldOf("kind").forGetter(Request::kind),
            Codec.STRING.listOf().optionalFieldOf("lands", List.of()).forGetter(Request::lands),
            Codec.intRange(0, 100).optionalFieldOf("stage", 0).forGetter(Request::stage),
            Pay.CODEC.fieldOf("pay").forGetter(Request::pay)
    ).apply(i, Request::new));

    public Request withId(String newId) {
        return new Request(newId, want, count, kind, lands, stage, pay);
    }

    public String key(String part) {
        return "request.longhaul." + id + "." + part;
    }

    public TagKey<net.minecraft.world.item.Item> tag() {
        return TagKey.create(Registries.ITEM, want.id());
    }

    /** Whether this will do. Somebody else's cargo never does, whatever it looks like. */
    public boolean accepts(ItemStack stack) {
        return !stack.isEmpty() && Parcel.of(stack) == null
                && (want.tag() ? stack.is(tag()) : BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(want.id()));
    }

    /** How much of it the player has in the hotbar and pack. */
    public int carried(Player player) {
        int found = 0;
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            found += accepts(stack) ? stack.getCount() : 0;
        }
        return found;
    }

    /** Takes what is wanted, from the top of the pack down and then from the hotbar. Check {@link #carried} first. */
    void take(Player player) {
        int left = count;
        for (int slot = Inventory.INVENTORY_SIZE - 1; slot >= 0 && left > 0; slot--) {
            if (accepts(player.getInventory().getItem(slot))) {
                left -= player.getInventory().removeItem(slot, left).getCount();
            }
        }
    }
}
