package net.longhaul.raider;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.longhaul.LongHaul;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.entity.player.Player;

/** Which of a player's parcels raiders have, so that the journal can say so. */
public record Stolen(int run, int count, BlockPos camp) {
    private static final Codec<Stolen> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("run").forGetter(Stolen::run),
            Codec.INT.fieldOf("count").forGetter(Stolen::count),
            BlockPos.CODEC.fieldOf("camp").forGetter(Stolen::camp)
    ).apply(i, Stolen::new));
    public static final AttachmentType<List<Stolen>> TYPE = AttachmentRegistry.create(LongHaul.id("stolen"),
            b -> b.syncWith(ByteBufCodecs.fromCodecTrusted(CODEC.listOf()), AttachmentSyncPredicate.targetOnly()));

    static void init() {
        // Loads the class, which registers the type.
    }

    public static int count(Player player, int run) {
        return player.getAttachedOrElse(TYPE, List.of()).stream().filter(s -> s.run == run).mapToInt(Stolen::count).sum();
    }
}
