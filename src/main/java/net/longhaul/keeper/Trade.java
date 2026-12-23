package net.longhaul.keeper;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import net.longhaul.camp.Land;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

/** What keepers sell. A land has a list of goods, and each of its keepers has some of them. */
public final class Trade {
    private static final int TICKS_PER_DAY = 24000;
    private static final int FEWEST = 3;
    private static final int MOST = 4;

    /**
     * Something that is sold in a land.
     *
     * @param count how many are in one lot
     * @param price emeralds for a lot
     * @param stock how many lots a day each player can have from one keeper
     */
    public record Good(Identifier item, int count, int price, int stock) {
        public static final Codec<Good> CODEC = RecordCodecBuilder.create(i -> i.group(
                Identifier.CODEC.fieldOf("item").forGetter(Good::item),
                Codec.intRange(1, 64).optionalFieldOf("count", 1).forGetter(Good::count),
                Codec.intRange(1, 64).fieldOf("price").forGetter(Good::price),
                Codec.intRange(1, 1000).optionalFieldOf("stock", 1).forGetter(Good::stock)
        ).apply(i, Good::new));
    }

    private Trade() {
    }

    /** What the keeper at this place sells. It depends on nothing else, so it never changes. */
    public static List<Good> offered(Land land, BlockPos pos) {
        List<Good> goods = new ArrayList<>(land.goods());
        goods.removeIf(good -> !BuiltInRegistries.ITEM.containsKey(good.item()));
        Random random = new Random(pos.asLong() * 31 + 17);
        int count = random.nextInt(FEWEST, MOST + 1);
        Collections.shuffle(goods, random);
        return List.copyOf(goods.subList(0, Math.min(count, goods.size())));
    }

    /** Stocks are filled up when this changes. */
    public static long day(long gameTime) {
        return Math.floorDiv(gameTime, (long) TICKS_PER_DAY);
    }
}
