package net.longhaul.camp;

import com.mojang.serialization.MapCodec;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;

/**
 * Puts camps where the story road is going to stop. The road is planned from the terrain a few legs ahead of anybody,
 * so by the time the land there is generated its camp can be part of it.
 */
public final class RoadPlacement implements StructurePlacement {
    public static final MapCodec<RoadPlacement> CODEC = MapCodec.unit(RoadPlacement::new);
    /** Read by world generation threads. */
    private static final Set<Long> PLANNED = ConcurrentHashMap.newKeySet();

    public static void plan(ChunkPos chunk) {
        PLANNED.add(chunk.pack());
    }

    public static boolean isPlanned(ChunkPos chunk) {
        return PLANNED.contains(chunk.pack());
    }

    public static void clear() {
        PLANNED.clear();
    }

    @Override
    public boolean isStructureChunk(ChunkGeneratorStructureState state, int x, int z) {
        return PLANNED.contains(ChunkPos.pack(x, z));
    }

    @Override
    public MapCodec<RoadPlacement> codec() {
        return CODEC;
    }
}
