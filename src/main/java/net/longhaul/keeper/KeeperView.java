package net.longhaul.keeper;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.longhaul.LongHaul;
import net.longhaul.keeper.KeeperStore.Job;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStackTemplate;

/**
 * Server to client: what a keeper has of the player's, and what they sell.
 *
 * @param keeper who it is
 * @param place  what the camp is called
 * @param update only bring an open screen up to date, don't open one. The player may have closed it since
 */
public record KeeperView(int outpost, String keeper, String place, boolean update, Mind mind, Shop shop) implements CustomPacketPayload {
    /**
     * Things left with the keeper. The client works out what is ready from the game time, as the server does.
     *
     * @param open  whether the keeper minds things for this player at all
     * @param grows whether the camp has grown enough for seeds
     * @param limit how many jobs there can be
     */
    public record Mind(boolean open, boolean grows, int limit, List<Job> jobs) {
        static final Mind NONE = new Mind(false, false, 0, List.of());
        static final Codec<Mind> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.BOOL.optionalFieldOf("open", false).forGetter(Mind::open),
                Codec.BOOL.optionalFieldOf("grows", false).forGetter(Mind::grows),
                Codec.INT.optionalFieldOf("limit", 0).forGetter(Mind::limit),
                Job.CODEC.listOf().optionalFieldOf("jobs", List.of()).forGetter(Mind::jobs)
        ).apply(i, Mind::new));
    }

    /** One lot of something, and how many lots are left today. */
    public record Sale(ItemStackTemplate lot, int price, int left) {
        static final Codec<Sale> CODEC = RecordCodecBuilder.create(i -> i.group(
                ItemStackTemplate.CODEC.fieldOf("lot").forGetter(Sale::lot),
                Codec.INT.fieldOf("price").forGetter(Sale::price),
                Codec.INT.optionalFieldOf("left", 0).forGetter(Sale::left)
        ).apply(i, Sale::new));
    }

    public record Shop(List<Sale> goods) {
        static final Shop NONE = new Shop(List.of());
        static final Codec<Shop> CODEC = RecordCodecBuilder.create(i -> i.group(
                Sale.CODEC.listOf().optionalFieldOf("goods", List.of()).forGetter(Shop::goods)
        ).apply(i, Shop::new));
    }

    private static final Codec<KeeperView> DATA = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("outpost").forGetter(KeeperView::outpost),
            Codec.STRING.optionalFieldOf("keeper", "").forGetter(KeeperView::keeper),
            Codec.STRING.optionalFieldOf("place", "").forGetter(KeeperView::place),
            Codec.BOOL.optionalFieldOf("update", false).forGetter(KeeperView::update),
            Mind.CODEC.optionalFieldOf("mind", Mind.NONE).forGetter(KeeperView::mind),
            Shop.CODEC.optionalFieldOf("shop", Shop.NONE).forGetter(KeeperView::shop)
    ).apply(i, KeeperView::new));

    public static final Type<KeeperView> TYPE = new Type<>(LongHaul.id("keeper"));
    public static final StreamCodec<RegistryFriendlyByteBuf, KeeperView> CODEC = ByteBufCodecs.fromCodecWithRegistriesTrusted(DATA);

    @Override
    public Type<KeeperView> type() {
        return TYPE;
    }
}
