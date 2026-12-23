package net.longhaul.animal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

/**
 * What players can see of a pack animal: its load, as pictures, and how it bears it.
 *
 * @param left   what hangs on each side and lies on top. See {@link net.longhaul.pack.PackAttachments#toVisible}
 * @param tack   what it wears
 * @param weight of everything, riders included
 * @param sides  weight on the left, on top and on the right
 * @param free   empty slots
 * @param owner  whoever tamed it
 */
public record AnimalLoad(List<ItemStack> left, List<ItemStack> top, List<ItemStack> right, List<ItemStack> tack,
                         int weight, int rating, List<Integer> sides, int free, boolean hungry, Optional<UUID> owner) {
    public static final StreamCodec<RegistryFriendlyByteBuf, AnimalLoad> STREAM_CODEC = StreamCodec.composite(
            ItemStack.OPTIONAL_LIST_STREAM_CODEC, AnimalLoad::left,
            ItemStack.OPTIONAL_LIST_STREAM_CODEC, AnimalLoad::top,
            ItemStack.OPTIONAL_LIST_STREAM_CODEC, AnimalLoad::right,
            ItemStack.OPTIONAL_LIST_STREAM_CODEC, AnimalLoad::tack,
            ByteBufCodecs.VAR_INT, AnimalLoad::weight,
            ByteBufCodecs.VAR_INT, AnimalLoad::rating,
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(3)), AnimalLoad::sides,
            ByteBufCodecs.VAR_INT, AnimalLoad::free,
            ByteBufCodecs.BOOL, AnimalLoad::hungry,
            ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), AnimalLoad::owner,
            AnimalLoad::new);

    public float ratio() {
        return weight / (float) Math.max(1, rating);
    }

    /** Stacks don't compare by what they hold, so records of them don't either. */
    boolean matches(AnimalLoad other) {
        return other != null && weight == other.weight && rating == other.rating && sides.equals(other.sides) && free == other.free
                && hungry == other.hungry && owner.equals(other.owner) && ItemStack.listMatches(left, other.left)
                && ItemStack.listMatches(top, other.top) && ItemStack.listMatches(right, other.right) && ItemStack.listMatches(tack, other.tack);
    }
}
