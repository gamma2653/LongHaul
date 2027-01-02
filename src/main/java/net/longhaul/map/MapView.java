package net.longhaul.map;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.longhaul.LongHaul;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server to client: what is drawn over the map.
 *
 * @param routes     finished story deliveries
 * @param works      your own roads, bridges and other works, to the nearest {@value Atlas#SCALE} blocks
 * @param cairns     everybody's
 * @param landRadius of an outpost, in chunks. Negative if land isn't used
 * @param detours    ways round raiders on the current story delivery
 */
public record MapView(List<Region> regions, List<Place> places, List<List<BlockPos>> routes, List<BlockPos> works, List<BlockPos> cairns,
                      int landRadius, List<List<BlockPos>> detours) implements CustomPacketPayload {
    public enum Kind {
        STATION, CAMP, VILLAGE,
        /** {@code keeper} is the key for what they are up to, and {@code standing} how many of the player's parcels they have. */
        RAIDERS;

        static final Codec<Kind> CODEC = Codec.intRange(0, values().length - 1).xmap(i -> values()[i], Kind::ordinal);
    }

    public record Region(String name, BlockPos middle, int chunks) {
        static final Codec<Region> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("name").forGetter(Region::name),
                BlockPos.CODEC.fieldOf("middle").forGetter(Region::middle),
                Codec.INT.fieldOf("chunks").forGetter(Region::chunks)
        ).apply(i, Region::new));
    }

    /**
     * @param name   of the place
     * @param keeper who keeps it, or empty
     * @param tier   of the player's standing, or -1 if they aren't linked
     * @param minutes how long raiders still leave the player alone, or 0
     */
    public record Place(String name, String keeper, Kind kind, BlockPos pos, int standing, int tier, int minutes) {
        static final Codec<Place> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("name").forGetter(Place::name),
                Codec.STRING.fieldOf("keeper").forGetter(Place::keeper),
                Kind.CODEC.fieldOf("kind").forGetter(Place::kind),
                BlockPos.CODEC.fieldOf("pos").forGetter(Place::pos),
                Codec.INT.fieldOf("standing").forGetter(Place::standing),
                Codec.INT.fieldOf("tier").forGetter(Place::tier),
                Codec.INT.optionalFieldOf("minutes", 0).forGetter(Place::minutes)
        ).apply(i, Place::new));
    }

    private static final Codec<MapView> DATA = RecordCodecBuilder.create(i -> i.group(
            Region.CODEC.listOf().fieldOf("regions").forGetter(MapView::regions),
            Place.CODEC.listOf().fieldOf("places").forGetter(MapView::places),
            BlockPos.CODEC.listOf().listOf().fieldOf("routes").forGetter(MapView::routes),
            BlockPos.CODEC.listOf().fieldOf("works").forGetter(MapView::works),
            BlockPos.CODEC.listOf().fieldOf("cairns").forGetter(MapView::cairns),
            Codec.INT.fieldOf("land").forGetter(MapView::landRadius),
            BlockPos.CODEC.listOf().listOf().optionalFieldOf("detours", List.of()).forGetter(MapView::detours)
    ).apply(i, MapView::new));

    public static final Type<MapView> TYPE = new Type<>(LongHaul.id("map"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MapView> CODEC = ByteBufCodecs.fromCodecTrusted(DATA).cast();

    @Override
    public Type<MapView> type() {
        return TYPE;
    }
}
