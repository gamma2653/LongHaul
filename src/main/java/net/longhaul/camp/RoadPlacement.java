package net.longhaul.camp;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;

/**
 * Puts camps where the story road is going to stop, and raiders where they will wait beside it. The road is planned from
 * the terrain a few legs ahead of anybody, so by the time the land there is generated its camps can be part of it.
 *
 * @param raiders whether this is for raiders
 */
public record RoadPlacement(boolean raiders) implements StructurePlacement {
    public static final MapCodec<RoadPlacement> CODEC = Codec.BOOL.optionalFieldOf("raiders", false).xmap(RoadPlacement::new, RoadPlacement::raiders);
    /** Read by world generation threads. */
    private static final Set<Long> PLANNED = ConcurrentHashMap.newKeySet();
    private static final Set<Long> RAIDERS = ConcurrentHashMap.newKeySet();

    public static void plan(ChunkPos chunk) {
        PLANNED.add(chunk.pack());
    }

    public static void planRaiders(ChunkPos chunk) {
        RAIDERS.add(chunk.pack());
    }

    public static boolean isPlanned(ChunkPos chunk) {
        return PLANNED.contains(chunk.pack());
    }

    public static void clear() {
        PLANNED.clear();
        RAIDERS.clear();
    }

    @Override
    public boolean isStructureChunk(ChunkGeneratorStructureState state, int x, int z) {
        return (raiders ? RAIDERS : PLANNED).contains(ChunkPos.pack(x, z));
    }

    @Override
    public MapCodec<RoadPlacement> codec() {
        return CODEC;
    }
}
